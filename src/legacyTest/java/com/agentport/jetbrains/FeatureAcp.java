package com.agentport.jetbrains;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import static com.agentport.jetbrains.PanelAcp.*;

/** Real Swing and OpenCode. Only dedicated hosted CI desktops may replace the system clipboard. */
public final class FeatureAcp {
    static final boolean desktop = !GraphicsEnvironment.isHeadless();

    private static void paste(JTextArea prompt, Transferable data) throws Exception {
        edt(() -> {
            if (desktop) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(data, null);
                prompt.paste();
            } else if (!prompt.getTransferHandler().importData(prompt, data)) throw new AssertionError("paste");
            return null;
        });
    }

    private static <T> T find(Container root, Class<T> type) {
        for (Component c : root.getComponents()) {
            if (type.isInstance(c)) return type.cast(c);
            if (c instanceof Container) {
                T child = find((Container)c, type);
                if (child != null) return child;
            }
        }
        return null;
    }

    static void choose(AttachmentBar bar, List<File> files) throws Exception {
        edt(() -> {
            if (!desktop) bar.files(files);
            else {
                Throwable[] failure = new Throwable[1];
                Timer timer = new Timer(300, null);
                timer.addActionListener(e -> {
                    for (Window w : Window.getWindows()) {
                        if (!w.isShowing()) continue;
                        JFileChooser chooser = find(w, JFileChooser.class);
                        if (chooser == null) continue;
                        timer.stop();
                        try {
                            chooser.setCurrentDirectory(files.get(0).getParentFile());
                            chooser.setSelectedFiles(files.toArray(new File[0]));
                            chooser.approveSelection();
                        } catch (RuntimeException | Error ex) {
                            failure[0] = ex;
                            chooser.cancelSelection();
                            w.dispose();
                        }
                        break;
                    }
                });
                timer.start();
                Timer timeout = new Timer(15000, e -> {
                    failure[0] = new AssertionError("File chooser did not respond");
                    for (Window w : Window.getWindows()) if (w.isShowing()) w.dispose();
                });
                timeout.setRepeats(false);
                timeout.start();
                try { click(bar.add); } finally { timer.stop(); timeout.stop(); }
                if (failure[0] != null) throw new AssertionError("File chooser failed", failure[0]);
            }
            return null;
        });
        waitFor("attachment batch", () -> !bar.loading());
    }

    private static void select(JComboBox<?> box, String label, JButton send) throws Exception {
        edt(() -> {
            for (int i = 0; i < box.getItemCount(); ++i) {
                if (box.getItemAt(i).toString().trim().equalsIgnoreCase(label)) {
                    box.setSelectedIndex(i);
                    return null;
                }
            }
            throw new AssertionError("missing option " + label);
        });
        waitFor(label, send::isEnabled);
    }

    private static void reopen(AgentPortPanel panel, JComboBox<?> sessions, String id, JButton send) throws Exception {
        edt(() -> {
            List<?> ids = field(panel, "sessionIds", List.class);
            if (!ids.contains(id)) throw new AssertionError("history missing " + id + " in " + ids);
            sessions.setSelectedIndex(ids.indexOf(id));
            return null;
        });
        waitFor("load", send::isEnabled);
    }

    private static boolean blocked(Path file) {
        try { Attachment.file(file); return false; } catch (IOException ok) { return true; }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Path.of("").toAbsolutePath();
        if (!Files.exists(dir.resolve(".agentport-fixture"))
                || !TestPreferences.class.getName().equals(System.getProperty("java.util.prefs.PreferencesFactory"))
                || !Path.of(System.getProperty("java.util.prefs.userRoot")).startsWith(dir.getParent()))
            throw new IllegalStateException("Use the isolated test launcher");
        Path png = dir.resolve("图片 1.png"), pdf = dir.resolve("doc.pdf"), txt = dir.resolve("中文 例.txt");
        ImageIO.write(new BufferedImage(11, 9, BufferedImage.TYPE_INT_RGB), "png", png.toFile());
        Files.writeString(txt, "RADIO_数据_782");
        Files.writeString(pdf, "%PDF-1.4\n%fixture\n%%EOF");
        AgentPortPanel panel = edt(() -> new AgentPortPanel(dir.toString(), () -> "", (a,b,c,d,e) -> -1));
        JTextArea history = field(panel, "history", JTextArea.class);
        try {
            JTextField exe = field(panel, "executable", JTextField.class);
            JTextArea prompt = field(panel, "prompt", JTextArea.class);
            JButton connect = field(panel, "connect", JButton.class), send = field(panel, "send", JButton.class);
            JButton create = field(panel, "create", JButton.class);
            AttachmentBar bar = field(panel, "attachments", AttachmentBar.class);
            JComboBox<?> models = field(panel, "models", JComboBox.class), modes = field(panel, "modes", JComboBox.class);
            JComboBox<?> efforts = field(panel, "efforts", JComboBox.class), sessions = field(panel, "sessions", JComboBox.class);
            Map<?, ?> commands = field(panel, "commands", Map.class);
            paste(prompt, new StringSelection("普通粘贴"));
            check("F01", edt(() -> prompt.getText().equals("普通粘贴")), (desktop ? "system" : "fixture") + " clipboard text");
            BufferedImage shot = new BufferedImage(7, 5, BufferedImage.TYPE_INT_RGB);
            shot.setRGB(1, 2, Color.MAGENTA.getRGB());
            paste(prompt, new Transferable() {
                public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.imageFlavor}; }
                public boolean isDataFlavorSupported(DataFlavor f) { return DataFlavor.imageFlavor.equals(f); }
                public Object getTransferData(DataFlavor f) { return shot; }
            });
            waitFor("screenshot", () -> !bar.loading());
            check("F02", edt(() -> bar.items.size() == 1 && bar.items.get(0).preview != null
                    && prompt.getText().equals("普通粘贴")), "image paste, preview, preserve draft");
            choose(bar, List.of(txt.toFile(), png.toFile(), pdf.toFile()));
            check("F03", edt(() -> bar.items.size() == 4 && bar.snapshot().stream().noneMatch(a -> a.block.toString().contains("project"))),
                    (desktop ? "Swing multi-file chooser" : "multiple files") + " Chinese name, no parent path");
            edt(() -> { click(find(bar, JButton.class)); return null; });
            check("F04", edt(() -> bar.items.size() == 3), "remove one attachment");
            paste(prompt, new Transferable() {
                public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.imageFlavor}; }
                public boolean isDataFlavorSupported(DataFlavor f) { return DataFlavor.imageFlavor.equals(f); }
                public Object getTransferData(DataFlavor f) { return shot; }
            });
            waitFor("second paste", () -> !bar.loading());
            Path binary = Files.write(dir.resolve("bad.bin"), new byte[]{0, -1});
            Path big = Files.write(dir.resolve("big.txt"), new byte[Attachment.MAX_TEXT + 1]);
            Path utf16 = Files.writeString(dir.resolve("utf16.txt"), "电台", StandardCharsets.UTF_16);
            check("F05", blocked(binary) && blocked(dir) && blocked(big)
                    && Attachment.file(utf16).block.toString().contains("电台"), "binary, directory, oversize refused and UTF-16 BOM");
            edt(() -> { bar.files(List.of(txt.toFile(), binary.toFile())); return null; });
            waitFor("bad batch", () -> !bar.loading());
            check("F06", edt(() -> bar.items.size() == 4 && history.getText().contains("未添加")), "invalid batch kept original queue");
            edt(() -> { exe.setText(args[0]); click(connect); return null; });
            waitFor("connected", send::isEnabled);
            AcpClient c = field(panel, "client", AcpClient.class);
            String first = c.sessionId();
            check("F07", c.supports("image") && c.supports("embeddedContext") && c.supports("loadSession"), "OpenCode capabilities");
            edt(() -> { click(create); return null; });
            check("F08", edt(() -> c.sessionId().equals(first) && bar.items.size() == 4), "no draft leakage to another session");
            send(prompt, send, "ACP_CASE_FILES");
            waitFor("upload", send::isEnabled);
            check("F09", edt(() -> history.getText().contains("FILES_OK") && bar.items.isEmpty()
                    && c.used("image") && c.used("embeddedContext")), "provider got two PNGs, text and PDF bytes via OpenCode");
            send(prompt, send, "ACP_CASE_CLEAN");
            waitFor("clean", send::isEnabled);
            check("F10", edt(() -> history.getText().contains("CLEAN_OK")), "no duplicated attachments on next turn");
            check("F11", edt(() -> commands.containsKey("review")), "advertised slash commands");
            select(modes, "Plan", send);
            check("F12", edt(() -> "plan".equals(modes.getToolTipText())), "mode switched to plan");
            select(modes, "Build", send);
            List<?> modelIds = field(panel, "modelIds", List.class);
            edt(() -> { models.setSelectedIndex(modelIds.indexOf("test/second")); return null; });
            waitFor("second model", send::isEnabled);
            select(efforts, "High", send);
            send(prompt, send, "ACP_CASE_EFFORT");
            waitFor("effort", send::isEnabled);
            check("F13", edt(() -> history.getText().contains("EFFORT_OK")), "provider received model second and high reasoning effort");
            send(prompt, send, "ACP_CASE_HELLO");
            waitFor("hello", send::isEnabled);
            edt(() -> { click(create); return null; });
            waitFor("new session", () -> send.isEnabled() && sessions.getItemCount() > 1);
            String second = c.sessionId();
            check("F14", edt(() -> !first.equals(second) && !history.getText().contains("EFFORT_OK")), "new session isolated");
            reopen(panel, sessions, first, send);
            check("F15", edt(() -> first.equals(c.sessionId()) && history.getText().contains("ACP_CASE_HELLO")
                    && history.getText().contains("你好，电台") && history.getText().contains("FILES_OK")), "load user and assistant history");
            check("F16", edt(() -> "high".equals(efforts.getToolTipText()) && "test/second".equals(models.getToolTipText())),
                    "per-session model and effort restored");
            send(prompt, send, "ACP_CASE_MEMORY");
            waitFor("memory", send::isEnabled);
            check("F17", edt(() -> history.getText().contains("HISTORY_OK")), "continue restored session");
            edt(() -> { panel.changeSession("#fork"); return null; });
            waitFor("fork", send::isEnabled);
            String fork = c.sessionId();
            check("F18", edt(() -> !fork.equals(first) && c.used("fork") && history.getText().contains("HISTORY_OK")), "fork and replay");
            waitFor("sessions", () -> sessions.getItemCount() >= 2);
            reopen(panel, sessions, first, send);
            c.deleteSession(fork).get(20, TimeUnit.SECONDS);
            check("F19", c.used("delete") && !c.listSessions("").get(20, TimeUnit.SECONDS).toString().contains(fork)
                    && first.equals(c.sessionId()), "delete disposable fork, retain source");
            edt(() -> { click(connect); click(connect); return null; });
            waitFor("reconnect", () -> send.isEnabled() && sessions.getItemCount() >= 2);
            reopen(panel, sessions, first, send);
            check("F20", edt(() -> history.getText().contains("HISTORY_OK")), "history survived OpenCode process restart");
            JButton queue = field(panel, "queue", JButton.class);
            edt(() -> {
                prompt.setText("ACP_CASE_HELLO");
                click(send);
                prompt.setText("ACP_CASE_QUEUE");
                click(queue);
                if (prompt.isEditable() || sessions.isEnabled()) throw new AssertionError("queued controls");
                return null;
            });
            waitFor("queue", send::isEnabled);
            check("F21", edt(() -> history.getText().contains("QUEUED_OK") && prompt.isEditable()), "queued follow-up ran after reply");
            edt(() -> {
                prompt.setText("ACP_CASE_HELLO");
                click(send);
                prompt.setText("do not submit");
                click(queue);
                click(queue);
                return null;
            });
            waitFor("withdraw", send::isEnabled);
            check("F22", edt(() -> prompt.getText().equals("do not submit") && !history.getText().contains("do not submit")),
                    "withdrawn follow-up stayed in editor");
            Path single = Files.writeString(dir.resolve("only.txt"), "ACP_CASE_SINGLE");
            edt(() -> {
                prompt.setText("");
                bar.files(List.of(single.toFile()));
                return null;
            });
            waitFor("one file", () -> !bar.loading());
            send(prompt, send, "");
            waitFor("attachment only", send::isEnabled);
            check("F23", edt(() -> history.getText().contains("SINGLE_OK") && bar.items.isEmpty()), "attachment-only turn");
            edt(() -> { bar.files(java.util.Collections.nCopies(9, single.toFile())); return null; });
            check("F24", edt(() -> bar.items.isEmpty() && history.getText().contains("最多 8")), "reject too many files");
            paste(prompt, new Transferable() {
                public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.javaFileListFlavor}; }
                public boolean isDataFlavorSupported(DataFlavor f) { return f.equals(DataFlavor.javaFileListFlavor); }
                public Object getTransferData(DataFlavor f) { return List.of(txt.toFile()); }
            });
            waitFor("file paste", () -> !bar.loading());
            check("F25", edt(() -> bar.items.size() == 1 && bar.items.get(0).name.equals("中文 例.txt")), "paste file list");
            JButton stop = field(panel, "stop", JButton.class);
            edt(() -> { bar.clear(); return null; });
            for (JButton action : List.of(stop, connect)) {
                send(prompt, send, "ACP_CASE_CANCEL");
                waitFor("stream", () -> history.getText().contains("WAIT") && stop.isEnabled());
                edt(() -> {
                    prompt.setText("never auto-submit");
                    click(queue);
                    click(action);
                    return null;
                });
                if (action == stop) waitFor("stop", send::isEnabled);
                check(action == stop ? "F26" : "F27", edt(() -> prompt.getText().equals("never auto-submit")
                        && prompt.isEditable() && !history.getText().contains("never auto-submit")),
                        "preserve unsent draft on " + (action == stop ? "cancel" : "disconnect"));
            }
        } catch (Throwable failure) {
            String diagnostic = edt(history::getText);
            System.err.println(diagnostic);
            throw failure;
        } finally { edt(() -> { panel.disconnect(); return null; }); }
    }
}
