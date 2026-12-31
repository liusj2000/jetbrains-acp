package com.agentport.jetbrains;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Resolve before setting the project cwd. Never search a checkout for executables. */
final class AgentCommand {
    private static final boolean WINDOWS = File.separatorChar == '\\';

    static Path resolve(String configured, String path, boolean windows) throws IOException {
        String name = unquote(configured.trim());
        if (!name.isEmpty()) {
            Path file = Path.of(name);
            if (!file.isAbsolute() || !usable(file, windows))
                throw new IOException("Select an absolute path to the OpenCode executable: " + name);
            return file;
        }
        List<String> names = windows
                ? List.of("opencode2.exe", "opencode2.cmd", "opencode2.bat",
                          "opencode.exe", "opencode.cmd", "opencode.bat")
                : List.of("opencode2", "opencode");
        String[] dirs = path == null ? new String[0] : path.split(Pattern.quote(windows ? ";" : ":"));
        for (String candidate : names) {
            for (String raw : dirs) {
                Path dir;
                try { dir = Path.of(unquote(raw.trim())); }
                catch (java.nio.file.InvalidPathException ignored) { continue; }
                if (!dir.isAbsolute()) continue;
                Path file = dir.resolve(candidate);
                if (usable(file, windows)) return file;
            }
        }
        throw new IOException("OpenCode not on PATH. Select the OpenCode 2 executable.");
    }

    private static String unquote(String value) {
        return value.length() > 1 && value.startsWith("\"") && value.endsWith("\"")
                ? value.substring(1, value.length() - 1) : value;
    }

    private static boolean usable(Path file, boolean windows) {
        return Files.isRegularFile(file) && (windows || Files.isExecutable(file));
    }

    static List<String> command(Path file, boolean windows, String systemRoot) throws IOException {
        String executable = file.toString();
        String lower = executable.toLowerCase(Locale.ROOT);
        if (!windows || lower.endsWith(".exe")) return List.of(executable, "acp");
        if (!lower.endsWith(".cmd") && !lower.endsWith(".bat"))
            throw new IOException("Expected .exe, .cmd or .bat");
        // Only a fixed argument may enter cmd. ProcessBuilder quotes paths containing spaces.
        if (Pattern.compile("[\"%&|<>!^\\r\\n()]").matcher(executable).find())
            throw new IOException("Use a direct .exe or a batch path without shell characters");
        if (systemRoot == null || !Path.of(systemRoot).isAbsolute())
            throw new IOException("Missing SystemRoot");
        return List.of(Path.of(systemRoot, "System32", "cmd.exe").toString(),
                "/d", "/v:off", "/c", executable, "acp");
    }

    static ProcessBuilder builder(String configured, Path cwd) throws IOException {
        Path file = resolve(configured, System.getenv("PATH"), WINDOWS);
        ProcessBuilder builder = new ProcessBuilder(command(file, WINDOWS, System.getenv("SystemRoot")));
        builder.directory(cwd.toFile());
        builder.environment().put("NO_COLOR", "1");
        return builder.redirectErrorStream(false);
    }
}
