package com.agentport.jetbrains;

import javax.swing.*;
import java.nio.file.*;
import static com.agentport.jetbrains.PanelAcp.*;

public final class ParallelAcp {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of("").toAbsolutePath();
        if (!Files.exists(dir.resolve(".agentport-fixture"))
                || !TestPreferences.class.getName().equals(System.getProperty("java.util.prefs.PreferencesFactory")))
            throw new IllegalStateException();
        AgentPortPanel a = edt(() -> new AgentPortPanel(dir.toString(), () -> "", (q,w,e,r,t) -> -1));
        AgentPortPanel b = edt(() -> new AgentPortPanel(dir.toString(), () -> "", (q,w,e,r,t) -> -1));
        try {
            JTextArea p1 = field(a, "prompt", JTextArea.class), p2 = field(b, "prompt", JTextArea.class);
            JTextArea h1 = field(a, "history", JTextArea.class), h2 = field(b, "history", JTextArea.class);
            JButton s1 = field(a, "send", JButton.class), s2 = field(b, "send", JButton.class);
            JButton stop = field(a, "stop", JButton.class);
            edt(() -> { a.openParallel(args[0]); return null; });
            waitFor("first", s1::isEnabled);
            edt(() -> { b.openParallel(args[0]); return null; });
            waitFor("second", s2::isEnabled);
            send(p1, s1, "ACP_CASE_CANCEL");
            waitFor("stream", () -> h1.getText().contains("WAIT"));
            send(p2, s2, "ACP_CASE_HELLO");
            waitFor("B", s2::isEnabled);
            check("E03", edt(() -> h2.getText().contains("你好，电台") && !h2.getText().contains("WAIT")
                    && !h1.getText().contains("你好，电台") && stop.isEnabled()), "concurrent replies, separate histories");
            edt(() -> { click(stop); return null; });
            waitFor("A", s1::isEnabled);
            send(p2, s2, "ACP_CASE_MEMORY");
            waitFor("B2", s2::isEnabled);
            check("E04", edt(() -> h1.getText().contains("已取消") && h2.getText().contains("HISTORY_OK")
                    && !h2.getText().contains("已取消")), "cancel A leaves B running and remembers B history");
        } finally { edt(() -> { a.disconnect(); b.disconnect(); return null; }); }
    }
}
