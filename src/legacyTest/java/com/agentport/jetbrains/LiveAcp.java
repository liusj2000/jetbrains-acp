package com.agentport.jetbrains;

import com.google.gson.JsonObject;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static com.agentport.jetbrains.AcpClient.str;

/** Only run via scripts/test_opencode.py in its isolated temporary workspace. */
public final class LiveAcp implements AcpClient.Listener {
    private final Path cwd = Path.of("").toAbsolutePath();
    private final Path sample = cwd.resolve("Radio.txt");
    private final StringBuilder output = new StringBuilder();
    private volatile boolean approved, previewed, completed, tool, addition, manual;
    private volatile String failure = "";
    private final CountDownLatch partial = new CountDownLatch(1);

    public void update(JsonObject msg) {
        String type = str(msg, "sessionUpdate");
        if ("agent_message_chunk".equals(type)) {
            String chunk = str(msg.getAsJsonObject("content"), "text");
            output.append(chunk);
            if (output.toString().contains("WAIT")) partial.countDown();
        }
        if ("tool_call".equals(type)) tool = true;
        if ("tool_call_update".equals(type) && "completed".equals(str(msg, "status"))) {
            for (ReviewChange c : ReviewChange.parse(msg).changes)
                if (matches(c)) completed = true;
        }
    }

    private boolean matches(ReviewChange c) {
        return Path.of(c.path).toAbsolutePath().normalize().equals(sample)
                && "timeout=1000\n".equals(c.before) && "timeout=3000\n".equals(c.after);
    }

    public void permission(JsonObject call, List<String> kinds, List<String> labels, Consumer<Integer> answer) {
        ReviewChange.Batch batch = ReviewChange.parse(call);
        if (batch.changes.size() == 1 && batch.skipped == 0) {
            ReviewChange c = batch.changes.get(0);
            Path path = Path.of(c.path).toAbsolutePath().normalize();
            if (path.equals(cwd.resolve("New.txt")) && c.added && c.after.equals("new content\n")) {
                addition = true;
                answer.accept(-1);
                return;
            }
            if (path.equals(sample) && c.before.equals("timeout=3000\n") && c.after.equals("timeout=5000\n")) {
                try {
                    // Simulate the IDE's local edit on a disposable test file, then refuse the original.
                    c.verify(cwd, sample, false, c.before, false, true, java.nio.charset.StandardCharsets.UTF_8, "timeout=2000\n");
                    Files.writeString(sample, "timeout=2000\n");
                    manual = true;
                } catch (java.io.IOException e) { throw new IllegalStateException(e); }
                answer.accept(ReviewChange.decision(kinds, false, true));
                return;
            }
        }
        boolean valid = batch.changes.size() == 1 && batch.skipped == 0 && matches(batch.changes.get(0));
        if (valid) previewed = true;
        System.err.println("permission kinds=" + kinds + " matching edit=" + valid + " approve=" + approved);
        answer.accept(ReviewChange.decision(kinds, valid && approved, false));
    }
    public void disconnected(String reason) { failure = reason; }

    private static void expect(String id, boolean ok, String description) {
        if (!ok) throw new AssertionError(id + " " + description);
        System.out.println("PASS " + id + " " + description);
    }
    private String ask(AcpClient c, String text) throws Exception {
        output.setLength(0);
        JsonObject result = c.prompt(text).get(40, TimeUnit.SECONDS);
        if (!"end_turn".equals(str(result, "stopReason"))) throw new AssertionError(text + " " + result);
        return output.toString();
    }
    private void run(String exe) throws Exception {
        if (!Files.isRegularFile(cwd.resolve(".agentport-fixture")) || Files.exists(sample))
            throw new IllegalStateException("Use the isolated test launcher");
        Files.writeString(sample, "timeout=1000\n", StandardOpenOption.CREATE_NEW);
        String sessionId;
        Process p = AgentCommand.builder(exe, cwd).start();
        try (AcpClient c = new AcpClient(p, this, 30)) {
            JsonObject state = c.start(cwd).get(60, TimeUnit.SECONDS);
            sessionId = str(state, "sessionId");
            expect("L01", !sessionId.isEmpty() && c.agentInfo().toLowerCase(Locale.ROOT).contains("opencode 2."),
                    c.agentInfo() + " initialize + session/new");
            AcpClient.Models models = c.models(state);
            expect("L02", models.names.keySet().containsAll(List.of("test/first", "test/second")),
                    "model presets " + models.names.keySet());
            String hello = ask(c, "ACP_CASE_HELLO 中文");
            expect("L03", hello.contains("你好，电台 🌊"), "UTF-8 reply " + hello);
            expect("L04", ask(c, "ACP_CASE_MEMORY").contains("HISTORY_OK"), "two turns in same session");
            AcpClient.Models switched = c.models(c.setModel("test/second").get(15, TimeUnit.SECONDS));
            expect("L05", "test/second".equals(switched.current) && ask(c, "ACP_CASE_MODEL").contains("MODEL_OK"),
                    "session/set_config_option test/second + provider check");
            try {
                c.setModel("test/missing").get(15, TimeUnit.SECONDS);
                throw new AssertionError("invalid model accepted");
            } catch (ExecutionException expected) {
                expect("L06", c.isOpen() && ask(c, "ACP_CASE_MODEL").contains("MODEL_OK"),
                        "invalid model rejected, previous model usable");
            }
            ask(c, "ACP_CASE_READ");
            expect("L07", tool && output.toString().contains("READ_OK"), "read tool returned temporary file");
            JsonObject refused = c.prompt("ACP_CASE_DENY").get(40, TimeUnit.SECONDS);
            expect("L08a", "cancelled".equals(str(refused, "stopReason")),
                    "rejected prompt stopReason=" + str(refused, "stopReason"));
            expect("L08", previewed && Files.readString(sample).equals("timeout=1000\n"), "edit diff + reject_once left file unchanged");
            approved = true;
            previewed = false;
            ask(c, "ACP_CASE_APPROVE");
            expect("L09", previewed && Files.readString(sample).equals("timeout=3000\n"), "allow_once changed only fixture");
            expect("L10", completed, "completed diff matches before and after");
            approved = false;
            c.prompt("ACP_CASE_ADD").get(40, TimeUnit.SECONDS);
            expect("L15", addition && Files.notExists(cwd.resolve("New.txt")), "new file diff cancelled, no file created");
            c.prompt("ACP_CASE_MANUAL").get(40, TimeUnit.SECONDS);
            expect("L16", manual && Files.readString(sample).equals("timeout=2000\n"),
                    "local draft persisted, rejected original 5000 not replayed");
            output.setLength(0);
            CompletableFuture<JsonObject> pending = c.prompt("ACP_CASE_CANCEL");
            if (!partial.await(15, TimeUnit.SECONDS)) throw new AssertionError("no streaming prefix: " + output);
            c.cancel();
            expect("L11", "cancelled".equals(str(pending.get(15, TimeUnit.SECONDS), "stopReason")), "cancel during stream");
            expect("L12", ask(c, "ACP_CASE_RESUME").contains("RESUMED"), "prompt after cancellation");
            expect("L17", Files.readString(sample).equals("timeout=2000\n"), "local draft stable after further turns");
        } catch (Throwable e) {
            System.err.println("Partial output: " + output + " " + failure);
            throw e;
        }
        expect("L13", p.waitFor(10, TimeUnit.SECONDS), "ACP process closed");
        Process restarted = AgentCommand.builder(exe, cwd).start();
        try (AcpClient second = new AcpClient(restarted, this, 30)) {
            JsonObject next = second.start(cwd).get(60, TimeUnit.SECONDS);
            expect("L14", !sessionId.equals(str(next, "sessionId")) && ask(second, "ACP_CASE_RESUME").contains("RESUMED"),
                    "fresh process + new session");
        }
        // close() dispatches cleanup to a daemon. Keep the test JVM alive until
        // the second CLI exits so Windows can release its mapped runtime DLL.
        if (!restarted.waitFor(10, TimeUnit.SECONDS)) {
            restarted.destroyForcibly();
            throw new AssertionError("restarted ACP process did not exit");
        }
        System.out.println("Reconnected ACP process exited");
    }
    public static void main(String[] args) throws Exception { new LiveAcp().run(args[0]); }
}
