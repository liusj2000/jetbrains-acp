package com.agentport.jetbrains;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Standalone diagnostic uses the plugin transport. It never submits a prompt. */
public final class OpenCodeProbe {
    public static void main(String[] args) throws Exception {
        String executable = args.length > 0 ? args[0] : "";
        Path cwd = Path.of("").toAbsolutePath();
        ProcessBuilder pb = AgentCommand.builder(executable, cwd);
        System.out.println(pb.command());
        AcpClient.Listener probe = new AcpClient.Listener() {
            public void update(JsonObject update) { }
            public void permission(JsonObject tool, List<String> kinds, List<String> labels, Consumer<Integer> reply) { reply.accept(-1); }
            public void disconnected(String reason) { if (!reason.startsWith("Disconnected")) System.err.println(reason); }
        };
        try (AcpClient client = new AcpClient(pb.start(), probe, 45)) {
            JsonObject result = client.start(cwd).get(95, TimeUnit.SECONDS);
            System.out.println("ACP initialize + session/new OK, " + client.agentInfo()
                    + ", models=" + client.models(result).names.size());
        }
    }
}
