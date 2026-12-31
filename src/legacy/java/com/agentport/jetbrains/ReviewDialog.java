package com.agentport.jetbrains;

import com.google.gson.JsonObject;
import com.intellij.diff.*;
import com.intellij.diff.contents.DocumentContent;
import com.intellij.diff.requests.SimpleDiffRequest;
import com.intellij.diff.util.DiffUserDataKeys;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Never bind the diff editor to a live project document. Its right side is a private draft. */
final class ReviewDialog extends DialogWrapper {
    private final Project project;
    private final Path root;
    private final ReviewChange.Batch batch;
    private final JsonObject tool;
    private final List<String> kinds;
    private final BooleanSupplier active;
    private final Consumer<String> log;
    private final boolean completed;
    private final Map<Integer, Draft> visited = new LinkedHashMap<>();
    private final JComboBox<String> files = new JComboBox<>();
    private final JComboBox<LineEdits.Block> blocks = new JComboBox<>();
    private final JLabel note = new JLabel();
    private final JPanel center = new JPanel(new BorderLayout(4, 5));
    private DiffRequestPanel diff;
    private Draft current;
    private int response = -1;
    private VirtualFile jump;
    private int jumpLine;

    ReviewDialog(Project project, ReviewChange.Batch batch, JsonObject tool, List<String> kinds,
                 BooleanSupplier active, Consumer<String> log) {
        super(project, true);
        this.project = project;
        this.root = Path.of(Objects.requireNonNull(project.getBasePath()));
        this.batch = batch;
        this.tool = tool;
        this.kinds = kinds;
        this.active = active;
        this.log = log;
        completed = tool == null;
        setTitle(completed ? "AgentPort · 事后审查（OpenCode 已执行）" : "AgentPort · 写入前审查");
        setCancelButtonText(completed ? "关闭" : "取消请求");
        init();
        if (!batch.changes.isEmpty()) select();
    }

    int review() {
        show();
        if (jump != null && active.getAsBoolean()) {
            new OpenFileDescriptor(project, jump, jumpLine, 0).navigate(true);
        }
        return response;
    }

    @Override protected void doOKAction() { /* Enter must never approve an agent. */ }

    private Action action(String label, Runnable fn) {
        return new AbstractAction(label) {
            @Override public void actionPerformed(ActionEvent e) {
                try {
                    if (!active.getAsBoolean()) throw new IOException("连接已失效，请关闭窗口");
                    fn.run();
                } catch (Exception ex) { problem(ex); }
            }
        };
    }

    @Override protected Action[] createActions() {
        List<Action> actions = new ArrayList<>();
        if (!completed) {
            if (kinds.contains("reject_once")) actions.add(action("拒绝本次", () -> finish(false)));
            if (batch.skipped == 0 && kinds.contains("allow_once"))
                actions.add(action("原样允许 OpenCode 执行一次", () -> finish(true)));
        }
        if (!batch.changes.isEmpty()) actions.add(action(completed ? "IDEA 应用审查结果" : "IDEA 写入并拒绝原请求", this::apply));
        actions.add(getCancelAction());
        return actions.toArray(new Action[0]);
    }

    private void finish(boolean allow) {
        boolean modified = visited.values().stream().anyMatch(d -> !d.text().equals(d.change.after));
        if (allow && modified) {
            problem(new IOException("右侧已有取舍。请使用 IDEA 写入，或先恢复全部建议。"));
            return;
        }
        if (allow && !confirm("允许 OpenCode 自行执行整个工具调用，可能包括预览以外的操作。\n" +
                "这条路径不进入 IDEA 撤销栈。已查看 " + visited.size() + " / " + batch.changes.size() + " 个文件。")) return;
        if (allow) {
            try {
                for (ReviewChange c : batch.changes) {
                    if (!c.added && !c.after.isEmpty()) new Target(c, c.after).validate();
                }
            } catch (Exception ex) { problem(ex); return; }
        }
        if (!active.getAsBoolean()) return;
        response = ReviewChange.decision(kinds, allow, modified);
        close(CANCEL_EXIT_CODE);
    }

    @Override protected JComponent createCenterPanel() {
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        center.setPreferredSize(new Dimension(Math.min(1180, screen.width - 100), Math.min(700, screen.height - 170)));
        JPanel top = new JPanel(new BorderLayout(4, 3));
        if (tool != null) {
            JButton details = new JButton("工具详情");
            details.addActionListener(e -> {
                JTextArea raw = new JTextArea(tool.toString(), 18, 70);
                raw.setLineWrap(true);
                raw.setEditable(false);
                raw.setCaretPosition(0);
                JOptionPane.showMessageDialog(center, new JScrollPane(raw), "完整请求", JOptionPane.PLAIN_MESSAGE);
            });
            top.add(details, BorderLayout.EAST);
        }
        if (batch.skipped > 0) top.add(new JLabel("有 " + batch.skipped + " 项差异过大或无效，已禁用整次放行。"), BorderLayout.NORTH);
        int i = 0;
        for (ReviewChange change : batch.changes) files.addItem(++i + ". " + change.path);
        files.addActionListener(e -> select());
        top.add(files, BorderLayout.CENTER);
        center.add(top, BorderLayout.NORTH);
        if (batch.changes.isEmpty()) {
            center.add(new JLabel("无法显示差异。请拒绝或取消本次操作。", SwingConstants.CENTER));
            return center;
        }
        diff = DiffManager.getInstance().createRequestPanel(project, getDisposable(), getWindow());
        center.add(diff.getComponent(), BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        bar.add(blocks);
        bar.add(new JButton(action("采用此段", () -> toggle(true, false))));
        bar.add(new JButton(action("还原此段", () -> toggle(false, false))));
        bar.add(new JButton(action("采用整篇", () -> toggle(true, true))));
        bar.add(new JButton(action("还原整篇", () -> toggle(false, true))));
        bar.add(new JButton(action("关闭并定位源码", this::jumpToSource)));
        bottom.add(bar, BorderLayout.NORTH);
        bottom.add(note, BorderLayout.SOUTH);
        center.add(bottom, BorderLayout.SOUTH);
        return center;
    }

    private final class Draft {
        final ReviewChange change;
        final LineEdits edits;
        final DocumentContent old, right;
        final VirtualFile file;

        Draft(ReviewChange change) {
            this.change = change;
            VirtualFile local = null;
            try { local = LocalFileSystem.getInstance().findFileByNioFile(change.localFile(root)); }
            catch (IOException | IllegalArgumentException ignored) { /* preview only */ }
            file = local;
            edits = new LineEdits(change.before, change.after);
            DiffContentFactory factory = DiffContentFactory.getInstance();
            old = factory.create(project, change.before, file);
            right = factory.createEditable(project, change.after, file == null ? null : file.getFileType());
        }
        String text() { return right.getDocument().getText(); }
    }

    private void select() {
        int index = files.getSelectedIndex();
        if (index < 0) return;
        current = visited.computeIfAbsent(index, i -> new Draft(batch.changes.get(i)));
        blocks.setModel(new DefaultComboBoxModel<>(current.edits.blocks.toArray(new LineEdits.Block[0])));
        SimpleDiffRequest request = new SimpleDiffRequest(current.change.path, current.old, current.right,
                "修改前 · 只读", completed ? "已执行结果 · 可编辑草稿" : "OpenCode 建议 · 可编辑草稿");
        request.putUserData(DiffUserDataKeys.FORCE_READ_ONLY_CONTENTS, new boolean[]{true, false});
        request.putUserData(DiffUserDataKeys.DO_NOT_IGNORE_WHITESPACES, true);
        diff.setRequest(request);
        note.setText(current.change.added || current.change.after.isEmpty() || current.file == null
                ? "新增、删除、清空或未找到的文件仅供预览。"
                : "右侧可直接编辑。IDEA 只写入浏览过且与当前文件不同的草稿，确认前不会修改项目。");
    }

    private void toggle(boolean accept, boolean all) {
        LineEdits edits = current.edits;
        int i = blocks.getSelectedIndex();
        if (!all && i < 0) return;
        if (!current.text().equals(edits.result()) &&
                !confirm("重新按原始分段生成会丢弃这个文件右侧的手工编辑。是否继续？")) return;
        if (all) edits.accepted.set(0, edits.blocks.size(), accept);
        else edits.accepted.set(i, accept);
        String next = edits.result();
        Document scratch = current.right.getDocument();
        WriteCommandAction.runWriteCommandAction(project, (Runnable) () -> scratch.setText(next));
        note.setText("已采用 " + edits.accepted.cardinality() + " / " + edits.blocks.size() +
                " 段。可以继续编辑右侧草稿，确认写入前不会修改项目。");
    }

    private void jumpToSource() {
        if (current.file == null) { problem(new IOException("项目中找不到此文件")); return; }
        if (!confirm("关闭并丢弃所有未应用的草稿。" + (completed ? "" : "当前权限请求将被取消。"))) return;
        jump = current.file;
        LineEdits.Block block = (LineEdits.Block) blocks.getSelectedItem();
        jumpLine = block == null ? 0 : block.line;
        close(CANCEL_EXIT_CODE);
    }

    private final class Target implements ReviewTransaction.Edit {
        final ReviewChange change;
        final Path path;
        final VirtualFile file;
        final Document document;
        final String next;

        Target(ReviewChange change, String next) throws IOException {
            this.change = change;
            this.next = next;
            path = change.localFile(root);
            file = LocalFileSystem.getInstance().findFileByNioFile(path);
            if (file == null) throw new IOException("请先刷新项目文件 " + path);
            FileDocumentManager manager = FileDocumentManager.getInstance();
            Document cached = manager.getCachedDocument(file);
            if (cached != null && manager.isDocumentUnsaved(cached)) throw new IOException("存在未保存的编辑 " + path);
            file.refresh(false, false);
            document = manager.getDocument(file);
            if (document == null) throw new IOException("无法加载文本文件 " + path);
        }

        public Path path() { return path; }
        public String text() { return document.getText(); }
        public String replacement() { return next; }
        public void replace(String value) { document.setText(value); }
        public void validate() throws IOException {
            change.verify(root, path, completed, document.getText(),
                    FileDocumentManager.getInstance().isDocumentUnsaved(document),
                    file.isValid() && file.isWritable() && document.isWritable(), file.getCharset(), next);
        }
    }

    private void apply() {
        try {
            List<Target> targets = new ArrayList<>();
            Set<Path> paths = new HashSet<>();
            StringBuilder summary = new StringBuilder(completed ? "写入以下审查结果，可在编辑器中撤销。\n" :
                    "由 IDEA 写入以下文件，并拒绝 OpenCode 的整次原请求。未列出的文件不会写入。\n");
            for (Draft draft : visited.values()) {
                ReviewChange c = draft.change;
                String next = draft.text();
                if (next.equals(c.expected(completed)) || c.added || c.after.isEmpty()) continue;
                Target target = new Target(c, next);
                if (!paths.add(target.path)) throw new IOException("同一路径有多份不同快照，不能批量写入");
                target.validate();
                targets.add(target);
                summary.append("\n").append(target.path);
                if (next.isEmpty()) summary.append("（将清空文本）");
            }
            if (targets.isEmpty()) throw new IOException("没有可写入的变更。新增、删除和清空提案仅供预览。");
            if (!confirm(summary.toString()) || !active.getAsBoolean()) return;
            // Recheck the whole set after the modal confirmation, before touching any document.
            WriteCommandAction.runWriteCommandAction(project, (Runnable) () -> ReviewTransaction.apply(targets));
            response = ReviewChange.decision(kinds, false, true);
            FileDocumentManager manager = FileDocumentManager.getInstance();
            for (Target t : targets) {
                try { manager.saveDocument(t.document); }
                catch (RuntimeException error) {
                    log.accept("\n[IDEA] 保存失败，请检查编辑器中的变更  " + t.path + "  " + error + "\n");
                    continue;
                }
                log.accept("\n[IDEA] " + t.path + (manager.isDocumentUnsaved(t.document)
                        ? "  写入编辑器但未保存，请检查文件。\n" : "  已保存，可在编辑器中撤销。\n"));
            }
            close(CANCEL_EXIT_CODE);
        } catch (Exception ex) { problem(ex); }
    }

    private boolean confirm(String message) {
        JTextArea area = new JTextArea(message, Math.min(12, 2 + message.split("\n").length), 56);
        area.setLineWrap(true);
        area.setEditable(false);
        area.setCaretPosition(0);
        Object[] choices = {"返回审查", "确认"};
        return JOptionPane.showOptionDialog(center, new JScrollPane(area), "确认操作",
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, choices, choices[0]) == 1;
    }

    private void problem(Throwable error) {
        JOptionPane.showMessageDialog(center, "操作未完成  " + AcpClient.message(error), "AgentPort", JOptionPane.WARNING_MESSAGE);
    }
}
