package com.agentport.jetbrains;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** One stdio process and one active ACP session per connection. Swing never waits on a pipe. */
final class AcpClient implements AutoCloseable {
    interface Listener {
        void update(JsonObject update);
        void permission(JsonObject tool, List<String> kinds, List<String> options, Consumer<Integer> answer);
        void disconnected(String reason);
    }

    private final Listener listener;
    private final Process process;
    private final BufferedWriter writer;
    private final AtomicInteger sequence = new AtomicInteger();
    private final Map<Integer, CompletableFuture<JsonObject>> pending = new ConcurrentHashMap<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final ExecutorService output = Executors.newSingleThreadExecutor(r -> daemon("writer", r));
    private final StringBuilder diagnostics = new StringBuilder();
    private volatile String session;
    private volatile String agent = "ACP";

    boolean isOpen() { return !closed.get(); }
    String agentInfo() { return agent; }
    private volatile String modelConfig;
    private Path root;
    private JsonObject capabilities = obj();
    private final Set<String> used = ConcurrentHashMap.newKeySet();

    static JsonObject child(JsonObject value, String name) {
        return value.has(name) && value.get(name).isJsonObject() ? value.getAsJsonObject(name) : obj();
    }

    boolean supports(String name) {
        switch (name) {
            case "loadSession": return "true".equals(str(capabilities, name));
            case "image":
            case "embeddedContext": return "true".equals(str(child(capabilities, "promptCapabilities"), name));
            default: return child(capabilities, "sessionCapabilities").has(name);
        }
    }

    String sessionId() { return session; }
    boolean used(String name) { return used.contains(name); }
    private final long timeout;

    AcpClient(Process process, Listener listener, long timeoutSeconds) {
        this.process = process;
        this.listener = listener;
        this.timeout = timeoutSeconds;
        writer = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        daemon("stderr", this::drain).start();
        daemon("reader", this::read).start();
    }

    private static Thread daemon(String name, Runnable task) {
        Thread thread = new Thread(task, "AgentPort " + name);
        thread.setDaemon(true);
        return thread;
    }

    static JsonObject obj(Object... pairs) {
        JsonObject value = new JsonObject();
        for (int i = 0; i < pairs.length; i += 2) {
            String key = (String) pairs[i];
            Object item = pairs[i + 1];
            if (item instanceof JsonElement) value.add(key, (JsonElement) item);
            else if (item instanceof Number) value.addProperty(key, (Number) item);
            else value.addProperty(key, (String) item);
        }
        return value;
    }

    static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    CompletableFuture<JsonObject> start(Path cwd) {
        // No IDE filesystem/terminal capabilities. OpenCode operates its own tools.
        JsonObject hello = obj("protocolVersion", 1, "clientCapabilities", obj(),
                "clientInfo", obj("name", "AgentPort", "version", "0.4.4"));
        return request("initialize", hello).thenCompose(result -> {
            if (!"1".equals(str(result, "protocolVersion")))
                throw new IllegalStateException("Unsupported ACP protocol version");
            if (result.has("agentInfo") && result.get("agentInfo").isJsonObject()) {
                JsonObject info = result.getAsJsonObject("agentInfo");
                String version = str(info, "version");
                agent = (str(info, "name") + " " + version).trim();
                if (str(info, "name").equalsIgnoreCase("OpenCode") && version.matches("v?1[.].*"))
                    throw new IllegalStateException("OpenCode 1 detected. Select the OpenCode 2 executable.");
            }
            root = cwd.toAbsolutePath().normalize();
            capabilities = child(result, "agentCapabilities");
            return newSession();
        }).whenComplete((v, failure) -> {
            if (failure != null) stop("ACP handshake failed: " + message(failure));
        });
    }

    private JsonObject projectParams() {
        return obj("cwd", root.toString(), "mcpServers", new JsonArray());
    }

    CompletableFuture<JsonObject> newSession() {
        return request("session/new", projectParams()).thenApply(result -> {
            session = requireId(result);
            return result;
        });
    }

    private static String requireId(JsonObject result) {
        String id = str(result, "sessionId");
        if (id.isBlank()) throw new IllegalStateException("Missing ACP sessionId");
        return id;
    }

    CompletableFuture<JsonObject> loadSession(String target) {
        JsonObject params = projectParams();
        params.addProperty("sessionId", target);
        // OpenCode replays history BEFORE replying to session/load.
        String previous = session;
        session = target;
        return request("session/load", params).whenComplete((v, failure) -> {
            if (failure != null) session = previous;
            else used.add("loadSession");
        });
    }

    CompletableFuture<JsonObject> forkSession() {
        JsonObject params = projectParams();
        params.addProperty("sessionId", session);
        return request("session/fork", params).thenCompose(result -> {
            used.add("fork");
            return loadSession(requireId(result));
        });
    }

    CompletableFuture<JsonObject> deleteSession(String target) {
        if (target.equals(session)) throw new IllegalArgumentException("不能删除当前会话");
        return request("session/delete", obj("sessionId", target)).thenApply(result -> {
            used.add("delete");
            return result;
        });
    }

    CompletableFuture<JsonObject> listSessions(String cursor) {
        JsonObject params = obj("cwd", root.toString());
        if (!cursor.isEmpty()) params.addProperty("cursor", cursor);
        return request("session/list", params).thenApply(result -> {
            used.add("list");
            return result;
        });
    }

    boolean sameProject(JsonObject entry) {
        try { return root.equals(Path.of(str(entry, "cwd")).normalize()); }
        catch (java.nio.file.InvalidPathException ignored) { return false; }
    }

    CompletableFuture<JsonObject> prompt(String text) { return prompt(text, List.of()); }

    CompletableFuture<JsonObject> prompt(String text, List<Attachment> attachments) {
        JsonArray prompt = new JsonArray();
        prompt.add(obj("type", "text", "text", text));
        for (Attachment item : attachments) prompt.add(item.block);
        return request("session/prompt", obj("sessionId", session, "prompt", prompt)).thenApply(result -> {
            if ("end_turn".equals(str(result, "stopReason")))
                for (Attachment item : attachments) used.add(item.image ? "image" : "embeddedContext");
            return result;
        });
    }

    void cancel() {
        if (session != null) send(obj("jsonrpc", "2.0", "method", "session/cancel",
                "params", obj("sessionId", session)));
    }

    static final class Models {
        final Map<String, String> names = new LinkedHashMap<>();
        String current = "", configId = "";
        void add(JsonArray options, String key) {
            if (options == null) return;
            for (JsonElement element : options) {
                if (!element.isJsonObject()) continue;
                JsonObject option = element.getAsJsonObject();
                if (option.has("options") && option.get("options").isJsonArray())
                    add(option.getAsJsonArray("options"), key);
                String id = str(option, key);
                String name = str(option, "name");
                if (!id.isBlank()) names.put(id, name.isEmpty() ? id : name);
            }
        }
    }

    static Models choices(JsonObject state, String category) {
        Models result = new Models();
        if (state.has("configOptions") && state.get("configOptions").isJsonArray()) {
            for (JsonElement e : state.getAsJsonArray("configOptions")) {
                JsonObject config = e.getAsJsonObject();
                String key = str(config, "id");
                if (key.isEmpty() || !(category.equals(str(config, "category")) || key.equals(category)
                        || category.equals("thought_level") && key.equals("effort"))) continue;
                if (!"select".equals(str(config, "type"))) continue;
                result.add(config.getAsJsonArray("options"), "value");
                if (!result.names.isEmpty()) {
                    result.current = str(config, "currentValue");
                    result.configId = key;
                    return result;
                }
            }
        }
        return result;
    }

    Models models(JsonObject state) {
        Models result = choices(state, "model");
        if (!result.names.isEmpty()) {
            modelConfig = result.configId;
            return result;
        }
        if (state.has("models") && state.get("models").isJsonObject()) {
            JsonObject legacy = state.getAsJsonObject("models");
            result.current = str(legacy, "currentModelId");
            result.add(legacy.getAsJsonArray("availableModels"), "modelId");
            modelConfig = null;
        }
        return result;
    }

    CompletableFuture<JsonObject> setModel(String id) {
        String config = modelConfig;
        return config == null
            ? request("session/set_model", obj("sessionId", session, "modelId", id))
            : configure(config, id);
    }

    CompletableFuture<JsonObject> configure(String config, String id) {
        return request("session/set_config_option", obj("sessionId", session, "configId", config, "value", id));
    }

    private CompletableFuture<JsonObject> request(String method, JsonObject params) {
        int id = sequence.incrementAndGet();
        CompletableFuture<JsonObject> future = new CompletableFuture<>();
        pending.put(id, future);
        future.whenComplete((result, error) -> pending.remove(id));
        if (closed.get()) future.completeExceptionally(new IOException("Disconnected"));
        else {
            send(obj("jsonrpc", "2.0", "id", id, "method", method, "params", params));
            if (!"session/prompt".equals(method)) future.orTimeout(timeout, TimeUnit.SECONDS);
        }
        return future;
    }

    private void send(JsonObject msg) {
        if (closed.get()) return;
        try {
            output.execute(() -> {
                try {
                    writer.write(msg.toString());
                    writer.write('\n');
                    writer.flush();
                } catch (IOException ex) { stop(message(ex)); }
            });
        } catch (RejectedExecutionException ignored) { /* disconnected */ }
    }

    private void drain() {
        try (Reader err = new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8)) {
            char[] buffer = new char[1024];
            int n;
            while ((n = err.read(buffer)) >= 0) {
                synchronized (diagnostics) {
                    diagnostics.append(buffer, 0, n);
                    if (diagnostics.length() > 2048) diagnostics.delete(0, diagnostics.length() - 2048);
                }
            }
        } catch (IOException ignored) { /* process stopped */ }
    }

    private void read() {
        try (BufferedReader input = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = input.readLine()) != null && !closed.get()) {
                if (line.isBlank()) continue;
                if (line.charAt(0) == '\ufeff') line = line.substring(1);
                dispatch(JsonParser.parseString(line).getAsJsonObject());
            }
            stop("OpenCode closed stdout" + (process.isAlive() ? "" : " (exit " + process.exitValue() + ")"));
        } catch (Exception ex) { stop("ACP input: " + message(ex)); }
    }

    private void dispatch(JsonObject msg) {
        JsonElement id = msg.get("id");
        if (!msg.has("method")) {
            if (id == null || !id.isJsonPrimitive()) return;
            CompletableFuture<JsonObject> future = pending.remove(id.getAsInt());
            if (future == null) return;
            if (msg.has("error") && msg.get("error").isJsonObject())
                future.completeExceptionally(new IOException(str(msg.getAsJsonObject("error"), "message")));
            else if (msg.has("result") && msg.get("result").isJsonObject())
                future.complete(msg.getAsJsonObject("result"));
            else future.complete(obj());
            return;
        }
        String method = str(msg, "method");
        JsonObject params = msg.has("params") && msg.get("params").isJsonObject()
                ? msg.getAsJsonObject("params") : obj();
        boolean sameSession = session != null && session.equals(str(params, "sessionId"));
        if (id == null) {
            if (sameSession && method.equals("session/update") && params.has("update"))
                listener.update(params.getAsJsonObject("update"));
            return;
        }
        if (!method.equals("session/request_permission")) {
            send(obj("jsonrpc", "2.0", "id", id, "error", obj("code", -32601, "message", "Method not supported")));
            return;
        }
        List<String> labels = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        if (sameSession && params.has("options") && params.get("options").isJsonArray()) {
            for (JsonElement option : params.getAsJsonArray("options")) {
                JsonObject o = option.getAsJsonObject();
                if (str(o, "optionId").isEmpty()) continue;
                kinds.add(str(o, "kind"));
                labels.add(str(o, "name") + " (" + str(o, "kind") + ")");
                keys.add(str(o, "optionId"));
            }
        }
        Consumer<Integer> reply = index -> {
            JsonObject outcome = index >= 0 && index < keys.size()
                    ? obj("outcome", "selected", "optionId", keys.get(index)) : obj("outcome", "cancelled");
            send(obj("jsonrpc", "2.0", "id", id, "result", obj("outcome", outcome)));
        };
        if (labels.isEmpty() || !params.has("toolCall") || !params.get("toolCall").isJsonObject()) reply.accept(-1);
        else listener.permission(params.getAsJsonObject("toolCall"), kinds, labels, reply);
    }

    static String message(Throwable ex) {
        while (ex instanceof CompletionException && ex.getCause() != null) ex = ex.getCause();
        if (ex instanceof TimeoutException) return "ACP request timed out";
        return ex.getMessage() == null ? ex.toString() : ex.getMessage();
    }

    private void stop(String reason) {
        if (!closed.compareAndSet(false, true)) return;
        output.shutdownNow();
        daemon("cleanup", () -> {
            try {
                process.descendants().forEach(child -> {
                    try { child.destroyForcibly(); } catch (RuntimeException ignored) { }
                });
            } finally { if (process.isAlive()) process.destroyForcibly(); }
        }).start();
        synchronized (diagnostics) {
            if (diagnostics.length() > 0) reason += "\n" + diagnostics.toString().trim();
        }
        listener.disconnected(reason);
        for (CompletableFuture<JsonObject> f : pending.values()) f.completeExceptionally(new IOException(reason));
    }

    @Override public void close() { stop("Disconnected"); }
}
