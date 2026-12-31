package com.agentport.jetbrains;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import static com.agentport.jetbrains.AcpClient.*;

public final class ProtocolCheck implements AcpClient.Listener {
    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> failures = new LinkedBlockingQueue<>();
    private static final String MODEL = "local/qwen";
    private static final String SESSION = "session-测试";
    private static final String TEXT = "中文\nHello 🌊";

    @Override public void update(JsonObject update) {
        if ("completed".equals(str(update, "status"))) {
            events.add("completed/" + ReviewChange.parse(update).changes.get(0).path);
            return;
        }
        events.add(str(update, "sessionUpdate") + "/" + str(update, "title") +
                (update.has("content") ? str(update.getAsJsonObject("content"), "text") : ""));
    }
    @Override public void permission(JsonObject tool, List<String> kinds, List<String> labels, Consumer<Integer> answer) {
        String description = tool.toString();
        check(kinds.get(0).equals("allow_once"), "permission type");
        check(labels.get(0).contains("allow_once") && description.contains("edit"), "permission details");
        if (tool.has("content")) {
            ReviewChange c = ReviewChange.parse(tool).changes.get(0);
            check(c.before.equals("before") && c.after.equals("after"), "diff preview");
            answer.accept(ReviewChange.decision(kinds, false, true));
        } else answer.accept(description.contains("allow-test") ? 0 : -1);
    }
    @Override public void disconnected(String reason) { failures.add(reason); }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            if ("fixture".equals(args[0])) fixture(args[1]);
            else throw new IllegalArgumentException("Unexpected test mode");
            return;
        }
        Path tmp = Files.createTempDirectory("AgentPort 中文 ");
        try {
            ReviewCheck.run(tmp);
            checkLauncher(tmp);
            System.out.println("PASS A01 command resolution, absolute override, shell guards");
            new ProtocolCheck().conversation(tmp);
            System.out.println("PASS A02 handshake, UTF-8, stderr, model, session isolation, permissions, cancel, cleanup");
            System.out.println("PASS A03 ACP diff preview rejected and completed update received");
            for (String failure : List.of("timeout", "crash", "v1", "error"))
                new ProtocolCheck().failedHandshake(tmp, failure);
            System.out.println("PASS A04 timeout, exit, v1 and JSON-RPC error");
            SwingUtilities.invokeAndWait(() -> new AgentPortPanel(tmp.toString(), () -> "", null).disconnect());
            System.out.println("PASS A05 headless Swing panel initialized and disconnected");
        } finally {
            Files.deleteIfExists(tmp.resolve("opencode2.cmd"));
            Files.deleteIfExists(tmp.resolve("opencode.exe"));
            Files.deleteIfExists(tmp);
        }
    }

    private static void checkLauncher(Path tmp) throws Exception {
        Path exe = Files.createFile(tmp.resolve("opencode.exe"));
        Path cmd = Files.createFile(tmp.resolve("opencode2.cmd"));
        check(AgentCommand.resolve("", "\""+tmp+"\"", true).equals(cmd), "prefer explicit v2 name");
        check(AgentCommand.resolve("\""+exe+"\"", "", true).equals(exe), "manual override");
        check(AgentCommand.command(exe, true, null).equals(List.of(exe.toString(), "acp")), "direct exe");
        List<String> batch = AgentCommand.command(cmd, true, tmp.toString());
        check(batch.subList(1, batch.size()).equals(List.of("/d", "/v:off", "/c", cmd.toString(), "acp")), "cmd");
        try {
            AgentCommand.command(tmp.resolve("a&b.cmd"), true, tmp.toString());
            throw new AssertionError("unsafe batch path");
        } catch (IOException expected) { }
        try {
            AgentCommand.resolve("opencode.exe", tmp.toString(), true);
            throw new AssertionError("relative override");
        } catch (IOException expected) { }
        if (File.separatorChar == '\\') {
            Files.writeString(cmd, "@echo off\r\n@echo %1\r\n", StandardCharsets.US_ASCII);
            Process p = AgentCommand.builder(cmd.toString(), tmp).start();
            check(p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0 &&
                    "acp".equals(new String(p.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).trim()),
                    "actual cmd shim");
        }
    }

    private static Process launch(String mode) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        return new ProcessBuilder(java, "-Dfile.encoding=UTF-8", "-cp", System.getProperty("java.class.path"),
                ProtocolCheck.class.getName(), "fixture", mode).start();
    }

    private void conversation(Path tmp) throws Exception {
        Process process = launch("normal");
        try (AcpClient client = new AcpClient(process, this, 10)) {
            JsonObject session = client.start(tmp).get(15, TimeUnit.SECONDS);
            check("OpenCode 2.7.0".equals(client.agentInfo()), "agent version");
            Models choices = client.models(session);
            check(choices.names.containsKey(MODEL), "model config");
            client.setModel(MODEL).get(10, TimeUnit.SECONDS);
            CompletableFuture<JsonObject> reply = client.prompt(TEXT);
            check(("agent_message_chunk/" + TEXT).equals(events.poll(10, TimeUnit.SECONDS)), "UTF-8 chunk");
            check("tool_call/edit".equals(events.poll(10, TimeUnit.SECONDS)), "tool update");
            check("completed/Radio.java".equals(events.poll(10, TimeUnit.SECONDS)), "completed snapshot");
            client.cancel();
            check("cancelled".equals(str(reply.get(10, TimeUnit.SECONDS), "stopReason")), "cancel");
            check("end_turn".equals(str(client.prompt("again").get(10, TimeUnit.SECONDS), "stopReason")), "reuse");
            check(events.isEmpty(), "cross-session leak");
        }
        check(process.waitFor(5, TimeUnit.SECONDS), "process cleanup");
    }

    private void failedHandshake(Path tmp, String mode) throws Exception {
        Process process = launch(mode);
        try (AcpClient client = new AcpClient(process, this, mode.equals("timeout") ? 1 : 10)) {
            try {
                client.start(tmp).get(15, TimeUnit.SECONDS);
                throw new AssertionError("unexpected session " + mode);
            } catch (ExecutionException expected) {
                String reason = failures.poll(5, TimeUnit.SECONDS);
                check(reason != null && reason.contains(Map.of("timeout", "timed out", "crash", "closed stdout",
                        "v1", "OpenCode 1", "error", "bad config").get(mode)), mode + " " + reason);
            }
        }
        check(process.waitFor(5, TimeUnit.SECONDS), "leaked " + mode);
    }

    // A real subprocess speaks line-delimited JSON over two independent, blocking pipes.
    private static final BufferedReader IN = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    private static JsonObject receive(String method) throws Exception {
        JsonObject msg = JsonParser.parseString(IN.readLine()).getAsJsonObject();
        check("2.0".equals(str(msg, "jsonrpc")) && method.equals(str(msg, "method")), method);
        if (method.startsWith("session/") && !"session/new".equals(method))
            check(SESSION.equals(str(msg.getAsJsonObject("params"), "sessionId")), "session ID");
        return msg;
    }
    private static void emit(JsonObject msg) throws IOException {
        msg.addProperty("jsonrpc", "2.0");
        System.out.write((msg + "\r\n").getBytes(StandardCharsets.UTF_8));
        System.out.flush();
    }
    private static void respond(JsonObject request, JsonObject result) throws IOException {
        emit(obj("id", request.get("id"), "result", result));
    }

    private static void fixture(String mode) throws Exception {
        JsonObject hello = receive("initialize");
        check("1".equals(str(hello.getAsJsonObject("params"), "protocolVersion")), "protocol");
        if (mode.equals("timeout")) { Thread.sleep(30000); return; }
        if (mode.equals("crash")) { System.err.println("exit"); return; }
        if (mode.equals("error")) {
            emit(obj("id", hello.get("id"), "error", obj("code", -32602, "message", "bad config")));
            IN.readLine();
            return;
        }
        System.err.print("e".repeat(131072));
        respond(hello, obj("protocolVersion", 1, "agentInfo",
                obj("name", "OpenCode", "version", mode.equals("v1") ? "1.19.0" : "2.7.0")));
        if (mode.equals("v1")) { IN.readLine(); return; }
        JsonObject start = receive("session/new");
        JsonObject params = start.getAsJsonObject("params");
        check(str(params, "cwd").contains("中文") && params.getAsJsonArray("mcpServers").size() == 0, "cwd");
        JsonArray options = new JsonArray();
        options.add(obj("name", "Qwen", "value", MODEL));
        JsonArray configs = new JsonArray();
        configs.add(obj("id", "model", "category", "model", "type", "select", "options", options, "currentValue", MODEL));
        respond(start, obj("sessionId", SESSION, "configOptions", configs));
        JsonObject model = receive("session/set_config_option");
        check(MODEL.equals(str(model.getAsJsonObject("params"), "value")), "model");
        respond(model, obj("configOptions", configs));
        JsonObject prompt = receive("session/prompt");
        JsonElement block = prompt.getAsJsonObject("params").getAsJsonArray("prompt").get(0);
        check(TEXT.equals(str(block.getAsJsonObject(), "text")), "prompt text");
        for (String sid : List.of("wrong", SESSION))
            emit(obj("method", "session/update", "params", obj("sessionId", sid, "update",
                    obj("sessionUpdate", "agent_message_chunk", "content", block))));
        JsonArray choices = new JsonArray();
        choices.add(obj("name", "Allow once", "kind", "allow_once", "optionId", "once"));
        emit(obj("method", "session/request_permission", "id", "p", "params",
                obj("sessionId", SESSION, "toolCall", obj("title", "edit"), "options", choices)));
        JsonObject answer = receive("");
        check("p".equals(str(answer, "id")) &&
                "cancelled".equals(str(answer.getAsJsonObject("result").getAsJsonObject("outcome"), "outcome")),
                "cancelled permission");
        emit(obj("method", "session/request_permission", "id", 42, "params",
                obj("sessionId", SESSION, "toolCall", obj("title", "edit allow-test"), "options", choices)));
        JsonObject allowed = receive("");
        JsonObject result = allowed.getAsJsonObject("result").getAsJsonObject("outcome");
        check(allowed.get("id").getAsInt() == 42 && "selected".equals(str(result, "outcome"))
                && "once".equals(str(result, "optionId")), "selected permission");
        emit(obj("method", "fs/read_text_file", "id", 43, "params", obj("sessionId", SESSION)));
        check(receive("").getAsJsonObject("error").get("code").getAsInt() == -32601, "unsupported capability");
        emit(obj("method", "session/update", "params", obj("sessionId", SESSION, "update",
                obj("sessionUpdate", "tool_call", "title", "edit"))));
        choices.add(obj("name", "Reject", "kind", "reject_once", "optionId", "reject"));
        JsonObject preview = ReviewCheck.tool("Radio.java", "before", "after");
        emit(obj("method", "session/request_permission", "id", 44, "params",
                obj("sessionId", SESSION, "toolCall", preview, "options", choices)));
        JsonObject denied = receive("");
        JsonObject rejection = denied.getAsJsonObject("result").getAsJsonObject("outcome");
        check(denied.get("id").getAsInt() == 44 && "selected".equals(str(rejection, "outcome"))
                && "reject".equals(str(rejection, "optionId")), "original diff request rejected");
        emit(obj("method", "session/update", "params", obj("sessionId", SESSION, "update",
                obj("sessionUpdate", "tool_call_update", "status", "completed", "toolCallId", "second-call",
                        "content", preview.get("content")))));
        check(!receive("session/cancel").has("id"), "notification should have no id");
        respond(prompt, obj("stopReason", "cancelled"));
        respond(receive("session/prompt"), obj("stopReason", "end_turn"));
        IN.readLine();
    }
}
