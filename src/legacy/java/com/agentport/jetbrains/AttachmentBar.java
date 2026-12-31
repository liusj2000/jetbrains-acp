package com.agentport.jetbrains;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.event.InputEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/** The draft owns its snapshots until the user explicitly submits them. */
final class AttachmentBar extends JPanel {
    final JButton add = new JButton("附件…");
    final DefaultListModel<Attachment> items = new DefaultListModel<>();
    private final Consumer<String> log;
    private final JPanel rows = new JPanel();
    private final JScrollPane scroll = new JScrollPane(rows);
    private boolean loading, locked;
    private int counter;

    AttachmentBar(JTextArea prompt, Consumer<String> log) {
        super(new BorderLayout());
        this.log = log;
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        scroll.setPreferredSize(new Dimension(100, 86));
        add(scroll);
        setVisible(false);
        add.setToolTipText("选择图片、UTF-8 源码或文本、PDF。发送时将内容交给 OpenCode 和模型服务");
        add.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setMultiSelectionEnabled(true);
            chooser.setDialogTitle("添加附件，发送前请检查敏感信息");
            if (chooser.showOpenDialog(prompt) == JFileChooser.APPROVE_OPTION)
                files(List.of(chooser.getSelectedFiles()));
        });
        TransferHandler original = prompt.getTransferHandler();
        prompt.setTransferHandler(new TransferHandler() {
            @Override public int getSourceActions(JComponent c) { return original.getSourceActions(c); }
            @Override public void exportToClipboard(JComponent c, Clipboard cb, int action) {
                original.exportToClipboard(c, cb, action);
            }
            @Override public void exportAsDrag(JComponent c, InputEvent e, int action) {
                original.exportAsDrag(c, e, action);
            }
            @Override public boolean canImport(TransferSupport s) {
                return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                        || s.isDataFlavorSupported(DataFlavor.imageFlavor) || original.canImport(s);
            }
            @Override public boolean importData(TransferSupport s) {
                if (!s.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                        && !s.isDataFlavorSupported(DataFlavor.imageFlavor)) return original.importData(s);
                return importData(prompt, s.getTransferable());
            }
            @Override public boolean importData(JComponent c, Transferable data) {
                try {
                    if (data.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                        List<File> entries = new ArrayList<>();
                        for (Object f : (List<?>) data.getTransferData(DataFlavor.javaFileListFlavor))
                            entries.add((File) f);
                        files(entries);
                    } else if (data.isDataFlavorSupported(DataFlavor.imageFlavor)) {
                        Image image = (Image) data.getTransferData(DataFlavor.imageFlavor);
                        String name = "截图-" + (++counter) + ".png";
                        load(List.of(() -> Attachment.clipboard(image, name)));
                    } else return original.importData(c, data);
                    return true;
                } catch (Exception error) {
                    log.accept("\n粘贴失败  " + AcpClient.message(error) + "\n");
                    return false;
                }
            }
        });
    }

    void files(List<File> files) {
        List<Callable<Attachment>> jobs = new ArrayList<>();
        for (File file : files) jobs.add(() -> Attachment.file(file.toPath()));
        load(jobs);
    }

    void lock(boolean value) {
        locked = value;
        add.setEnabled(!locked && !loading);
    }

    boolean loading() { return loading; }

    private void load(List<Callable<Attachment>> jobs) {
        if (loading || locked) { log.accept("\n请稍后再添加附件。\n"); return; }
        if (items.size() + jobs.size() > Attachment.MAX_FILES) {
            log.accept("\n每条消息最多 8 个附件。\n");
            return;
        }
        int initial = snapshot().stream().mapToInt(a -> a.bytes).sum();
        loading = true;
        add.setEnabled(false);
        add.setText("读取中…");
        new SwingWorker<List<Attachment>, Void>() {
            @Override protected List<Attachment> doInBackground() throws Exception {
                int total = initial;
                List<Attachment> result = new ArrayList<>();
                for (Callable<Attachment> job : jobs) {
                    Attachment next = job.call();
                    total += next.bytes;
                    if (total > Attachment.MAX_TOTAL) throw new IOException("附件合计不能超过 12 MiB");
                    result.add(next);
                }
                return result;
            }
            @Override protected void done() {
                try { items.addAll(get()); refresh(); }
                catch (Exception ex) {
                    log.accept("\n本批附件未添加  " + AcpClient.message(ex.getCause() == null ? ex : ex.getCause()) + "\n");
                } finally {
                    loading = false;
                    add.setText("附件…");
                    add.setEnabled(!locked);
                }
            }
        }.execute();
    }

    List<Attachment> snapshot() { return java.util.Collections.list(items.elements()); }
    void clear() { items.clear(); refresh(); }

    private void refresh() {
        rows.removeAll();
        for (Attachment item : snapshot()) {
            JPanel row = new JPanel(new BorderLayout(4, 0));
            JLabel name = new JLabel("  " + item, item.preview, JLabel.LEFT);
            row.add(name);
            JButton remove = new JButton("移除");
            remove.addActionListener(e -> { if (!locked) { items.removeElement(item); refresh(); } });
            row.add(remove, BorderLayout.EAST);
            rows.add(row);
        }
        scroll.setPreferredSize(new Dimension(100, items.size() == 1 ? 48 : 92));
        setVisible(!items.isEmpty());
        revalidate();
        repaint();
    }
}
