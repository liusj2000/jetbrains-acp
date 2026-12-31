package com.agentport.jetbrains;

import javax.swing.*;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** Exercise the real Swing event handlers. Only the modal decision is scripted. */
public final class PanelAcp {
    private static <T> T edt(Callable<T> task) throws Exception {
        FutureTask<T> call = new FutureTask<>(task);
        SwingUtilities.invokeAndWait(call);
        return call.get();
    }
    private static void waitFor(String what, BooleanSupplier predicate) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(50);
        while (!edt(predicate::getAsBoolean)) {
            if (System.nanoTime() > deadline) throw new AssertionError(what);
            Thread.sleep(50);
        }
    }
    private static <T> T field(AgentPortPanel panel, String name, Class<T> type) throws Exception {
        java.lang.reflect.Field f = AgentPortPanel.class.getDeclaredField(name);
        f.setAccessible(true);
        return type.cast(f.get(panel));
    }
    private static void click(JButton b) { if (!b.isEnabled()) throw new AssertionError(b.getText()); b.doClick(0); }
    private static void send(JTextArea prompt, JButton send, String text) throws Exception {
        edt(() -> { prompt.setText(text); click(send); return null; });
    }
    private static void check(String id, boolean pass, String label) {
        if (!pass) throw new AssertionError(id + " " + label);
        System.out.println("PASS " + id + " " + label);
    }

    public static void main(String[] args) throws Exception {
        Path dir = Path.of("").toAbsolutePath();
        if (!Files.exists(dir.resolve(".agentport-fixture"))
                || !TestPreferences.class.getName().equals(System.getProperty("java.util.prefs.PreferencesFactory"))
                || !Path.of(System.getProperty("java.util.prefs.userRoot")).startsWith(dir.getParent()))
            throw new IllegalStateException("Run using the isolated test fixture only");
        Path sample = dir.resolve("Radio.txt");
        Files.writeString(sample, "timeout=1000\n", StandardOpenOption.CREATE_NEW);
        AtomicInteger decisions = new AtomicInteger();
        AgentPortPanel panel = edt(() -> new AgentPortPanel(dir.toString(), sample::toString,
                (changes, tool, kinds, active, log) -> {
                    if (!active.getAsBoolean() || changes.changes.size() != 1) return -1;
                    ReviewChange c = changes.changes.get(0);
                    if (!sample.equals(Path.of(c.path)) || !"timeout=1000\n".equals(c.before)
                            || !"timeout=3000\n".equals(c.after)) return -1;
                    if (tool == null) { decisions.incrementAndGet(); return -1; }
                    return ReviewChange.decision(kinds, decisions.getAndIncrement() == 1, false);
                }));
        try {
            JTextField exe = field(panel, "executable", JTextField.class);
            JButton connect = field(panel, "connect", JButton.class);
            JButton send = field(panel, "send", JButton.class);
            JButton stop = field(panel, "stop", JButton.class);
            JButton review = field(panel, "review", JButton.class);
            JTextArea prompt = field(panel, "prompt", JTextArea.class);
            JTextArea history = field(panel, "history", JTextArea.class);
            JComboBox<?> models = field(panel, "models", JComboBox.class);
            edt(() -> { exe.setText(args[0]); click(connect); return null; });
            waitFor("connection", send::isEnabled);
            check("S01", edt(() -> history.getText().contains("会话已建立") && models.isVisible()), "connected and models visible");
            send(prompt, send, "ACP_CASE_HELLO 中文");
            waitFor("reply", send::isEnabled);
            check("S02", edt(() -> history.getText().contains("你好，电台 🌊") && prompt.getText().isEmpty()), "UTF-8 rendered in panel");
            List<?> ids = field(panel, "modelIds", List.class);
            edt(() -> { models.setSelectedIndex(ids.indexOf("test/second")); return null; });
            waitFor("model", send::isEnabled);
            send(prompt, send, "ACP_CASE_MODEL");
            waitFor("model reply", send::isEnabled);
            check("S03", edt(() -> history.getText().contains("MODEL_OK")), "combo box changed provider model");
            send(prompt, send, "ACP_CASE_READ");
            waitFor("read", send::isEnabled);
            check("S04", edt(() -> history.getText().contains("[工具]") && history.getText().contains("READ_OK")), "tool title and result rendered");
            send(prompt, send, "ACP_CASE_DENY");
            waitFor("deny", send::isEnabled);
            check("S05", decisions.get() == 1 && Files.readString(sample).equals("timeout=1000\n"), "review callback refused original");
            send(prompt, send, "ACP_CASE_APPROVE");
            waitFor("allow", send::isEnabled);
            edt(() -> { click(review); return null; });
            check("S06", decisions.get() == 3 && Files.readString(sample).equals("timeout=3000\n"), "allow once and open completed change");
            send(prompt, send, "ACP_CASE_CANCEL");
            waitFor("stream", () -> history.getText().contains("WAIT") && stop.isEnabled());
            edt(() -> { click(stop); return null; });
            waitFor("cancel", send::isEnabled);
            check("S07", edt(() -> !stop.isEnabled() && history.getText().contains("[已取消]")), "stop restored input");
            edt(() -> { click(connect); return null; });
            check("S08", edt(() -> exe.isEnabled() && !send.isEnabled()), "disconnect restored controls");
        } finally { edt(() -> { panel.disconnect(); return null; }); }
    }
}
