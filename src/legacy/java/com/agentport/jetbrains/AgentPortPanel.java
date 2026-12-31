package com.agentport.jetbrains;

import com.google.gson.JsonObject;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.prefs.Preferences;

import static com.agentport.jetbrains.AcpClient.str;

/** All view state, including the current connection, belongs to the Swing EDT. */
final class AgentPortPanel extends JPanel {
    interface Reviewer {
        int review(ReviewChange.Batch batch, JsonObject tool, List<String> kinds,
                   java.util.function.BooleanSupplier active, Consumer<String> log);
    }

    private final Reviewer reviewer;
    private final JButton review = new JButton("变更 (0)");
    private final java.util.Deque<ReviewChange> completed = new java.util.ArrayDeque<>();
    private final java.util.Queue<Runnable> permissions = new java.util.ArrayDeque<>();
    private boolean reviewing;
    private final String cwd;
    private final Supplier<String> currentFile;
    private final Preferences prefs = Preferences.userNodeForPackage(AgentPortPanel.class);
    private final JTextField executable = new JTextField();
    private final JButton browse = new JButton("…");
    private final JButton connect = new JButton("连接");
    private final JButton send = new JButton("发送");
    private final JButton stop = new JButton("停止");
    private final JLabel state = new JLabel();
    private final JTextArea history = area(0, false);
    private final JTextArea prompt = area(4, true);
    private final JCheckBox context = new JCheckBox("附上当前文件路径", true);
    private final JComboBox<String> models = new JComboBox<>();
    private List<String> modelIds = List.of();
    private int selectedModel = -1;
    private boolean populating;
    private int generation;
    private AcpClient client;

    AgentPortPanel(String cwd, Supplier<String> currentFile, Reviewer reviewer) {
        super(new BorderLayout(4, 6));
        this.reviewer = reviewer;
        this.cwd = cwd;
        this.currentFile = currentFile;
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        executable.setText(prefs.get("opencode2", ""));
        executable.setToolTipText("OpenCode 2 可执行文件的完整路径，留空从 PATH 查找，不填 acp 参数");
        browse.setToolTipText("选择 OpenCode 2 可执行文件");
        JPanel top = new JPanel(new BorderLayout(4, 4));
        JPanel path = new JPanel(new BorderLayout(3, 0));
        path.add(new JLabel("OpenCode 2"), BorderLayout.WEST);
        path.add(executable, BorderLayout.CENTER);
        path.add(browse, BorderLayout.EAST);
        top.add(path, BorderLayout.NORTH);
        JPanel status = new JPanel(new BorderLayout(5, 0));
        status.add(state, BorderLayout.CENTER);
        status.add(connect, BorderLayout.EAST);
        top.add(status, BorderLayout.CENTER);
        models.setVisible(false);
        top.add(models, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        add(new JScrollPane(history), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(4, 4));
        JPanel tools = new JPanel(new BorderLayout());
        tools.add(context, BorderLayout.CENTER);
        tools.add(review, BorderLayout.EAST);
        review.setEnabled(false);
        review.setToolTipText("审查 OpenCode 已执行并通过 ACP 报告的变更，最近 16 个文件快照");
        review.addActionListener(e -> {
            ReviewChange.Batch batch = new ReviewChange.Batch();
            batch.changes.addAll(completed);
            int id = generation;
            try { reviewer.review(batch, null, List.of(), () -> id == generation, this::append); }
            catch (RuntimeException | LinkageError error) { append("无法打开差异窗口  " + error + "\n"); }
        });
        bottom.add(tools, BorderLayout.NORTH);
        bottom.add(new JScrollPane(prompt), BorderLayout.CENTER);
        JPanel actions = new JPanel(new BorderLayout());
        JButton clear = new JButton("清屏");
        actions.add(clear, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 0));
        right.add(stop);
        right.add(send);
        actions.add(right, BorderLayout.EAST);
        bottom.add(actions, BorderLayout.SOUTH);
        add(bottom, BorderLayout.SOUTH);

        browse.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
                executable.setText(chooser.getSelectedFile().getAbsolutePath());
        });
        connect.addActionListener(e -> {
            if (executable.isEnabled()) connect();
            else disconnect();
        });
        clear.addActionListener(e -> {
            history.setText("");
            completed.clear();
            refreshReview();
        });
        send.addActionListener(e -> send());
        stop.addActionListener(e -> {
            if (client == null) return;
            stop.setEnabled(false);
            state.setText("取消中…");
            client.cancel();
        });
        models.addActionListener(e -> selectModel());
        prompt.setToolTipText("Ctrl+Enter 发送，Enter 换行");
        prompt.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "submit");
        prompt.getActionMap().put("submit", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { send(); }
        });
        idle();
        append("选择已启用 VxKex 的 OpenCode 2 程序，或留空从 PATH 查找。\n" +
                "仅连接可信项目。OpenCode 将以当前用户身份在项目目录运行。\n");
    }

    private static JTextArea area(int rows, boolean editable) {
        JTextArea area = new JTextArea(rows, 0);
        area.setEditable(editable);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        return area;
    }

    private void append(String text) {
        history.append(text);
        history.setCaretPosition(history.getDocument().getLength());
    }

    private void idle() {
        executable.setEnabled(true);
        browse.setEnabled(true);
        connect.setText("连接");
        state.setText("未连接");
        models.setVisible(false);
        send.setEnabled(false);
        stop.setEnabled(false);
        refreshReview();
    }

    private void ready() {
        state.setText("已连接");
        send.setEnabled(true);
        models.setEnabled(true);
        stop.setEnabled(false);
        refreshReview();
    }

    private void later(int id, Runnable task) {
        SwingUtilities.invokeLater(() -> { if (id == generation) task.run(); });
    }

    void disconnect() {
        ++generation;
        permissions.clear();
        if (client != null) client.close();
        client = null;
        idle();
    }

    private void connect() {
        if (cwd == null || cwd.isBlank()) {
            append("请先打开本地项目。\n");
            return;
        }
        int id = ++generation;
        String path = executable.getText().trim();
        review.setEnabled(false);
        executable.setEnabled(false);
        browse.setEnabled(false);
        connect.setText("断开");
        state.setText("连接中…");
        AcpClient.Listener events = new AcpClient.Listener() {
            public void update(JsonObject update) { later(id, () -> render(update)); }
            public void disconnected(String reason) {
                later(id, () -> {
                    append("\n断开连接  " + reason + "\n");
                    disconnect();
                });
            }
            public void permission(JsonObject tool, List<String> kinds, List<String> labels, Consumer<Integer> reply) {
                later(id, () -> {
                    permissions.add(() -> {
                        int response = -1;
                        try {
                            ReviewChange.Batch batch = ReviewChange.parse(tool);
                            if (!batch.changes.isEmpty() || batch.skipped > 0) {
                                response = reviewer.review(batch, tool, kinds,
                                        () -> id == generation && client != null && client.isOpen(), AgentPortPanel.this::append);
                            } else {
                                JTextArea details = area(10, false);
                                details.setColumns(52);
                                details.setText(tool.toString());
                                details.setCaretPosition(0);
                                Object[] choices = new Object[labels.size() + 1];
                                choices[0] = "取消";
                                for (int i = 0; i < labels.size(); i++) choices[i + 1] = (i + 1) + ". " + labels.get(i);
                                response = JOptionPane.showOptionDialog(AgentPortPanel.this, new JScrollPane(details),
                                        "OpenCode 请求权限（未提供差异）", JOptionPane.DEFAULT_OPTION,
                                        JOptionPane.QUESTION_MESSAGE, null, choices, choices[0]) - 1;
                            }
                        } catch (RuntimeException | LinkageError error) {
                            append("审查失败，已取消操作  " + error + "\n");
                        } finally {
                            if (id == generation) reply.accept(response);
                        }
                    });
                    if (reviewing) return;
                    reviewing = true;
                    try { while (!permissions.isEmpty()) permissions.remove().run(); }
                    finally { reviewing = false; }
                });
            }
        };
        CompletableFuture.runAsync(() -> {
            try {
                Path root = Path.of(cwd).toAbsolutePath();
                ProcessBuilder builder = AgentCommand.builder(path, root);
                Process process = builder.start();
                SwingUtilities.invokeLater(() -> {
                    AcpClient connection = new AcpClient(process, events, 45);
                    if (id != generation) { connection.close(); return; }
                    client = connection;
                    append("\n启动  " + String.join(" ", builder.command()) + "\n项目  " + root + "\n");
                    connection.start(root).thenAccept(result -> later(id, () -> {
                        ready();
                        append("ACP v1  ·  " + connection.agentInfo() + "  ·  会话已建立\n");
                        showModels(result);
                        prefs.put("opencode2", path);
                        prompt.requestFocusInWindow();
                    }));
                });
            } catch (Exception ex) { events.disconnected(AcpClient.message(ex)); }
        });
    }

    private void showModels(JsonObject result) {
        AcpClient.Models choices = client.models(result);
        if (choices.names.isEmpty()) return;
        populating = true;
        try {
            modelIds = List.copyOf(choices.names.keySet());
            selectedModel = modelIds.indexOf(choices.current);
            models.setModel(new DefaultComboBoxModel<>(choices.names.values().toArray(new String[0])));
            models.setSelectedIndex(selectedModel);
            models.setVisible(true);
        } finally { populating = false; }
    }

    private void selectModel() {
        int index = models.getSelectedIndex();
        if (populating || client == null || !send.isEnabled() || index < 0 || index == selectedModel) return;
        int id = generation;
        send.setEnabled(false);
        models.setEnabled(false);
        state.setText("切换模型…");
        client.setModel(modelIds.get(index)).whenComplete((result, error) -> later(id, () -> {
            if (error == null) {
                selectedModel = index;
                showModels(result);
            } else {
                append("\n模型切换失败  " + AcpClient.message(error) + "\n");
                models.setSelectedIndex(selectedModel);
            }
            ready();
        }));
    }

    private void refreshReview() {
        review.setText("变更 (" + completed.size() + ")");
        review.setEnabled(!completed.isEmpty() && !stop.isEnabled() && (client == null || send.isEnabled()));
    }

    private void render(JsonObject update) {
        switch (str(update, "sessionUpdate")) {
            case "agent_message_chunk":
                state.setText("回复中…");
                if (update.has("content") && update.get("content").isJsonObject())
                    append(str(update.getAsJsonObject("content"), "text"));
                break;
            case "agent_thought_chunk": state.setText("思考中…"); break;
            case "tool_call":
            case "tool_call_update":
                if ("completed".equals(str(update, "status"))) {
                    ReviewChange.Batch batch = ReviewChange.parse(update);
                    for (ReviewChange change : batch.changes) {
                        completed.addFirst(change);
                        if (completed.size() > 16) completed.removeLast();
                        append("\n[已执行] " + change.path + "  ·  可在变更中审查\n");
                    }
                    if (batch.skipped > 0) append("[未显示的差异] " + batch.skipped + "\n");
                    refreshReview();
                }
                String title = str(update, "title");
                if (!title.isBlank()) append("\n[工具] " + title + "\n");
                break;
            case "config_option_update": showModels(update); break;
            default: break;
        }
    }

    private void send() {
        String text = prompt.getText().trim();
        if (client == null || !send.isEnabled() || text.isEmpty()) return;
        String file = context.isSelected() ? currentFile.get() : "";
        int id = generation;
        send.setEnabled(false);
        models.setEnabled(false);
        stop.setEnabled(true);
        refreshReview();
        state.setText("等待回复…");
        prompt.setText("");
        append("\n我  " + text + "\n\nOpenCode  ");
        client.prompt(file.isEmpty() ? text : "Current file: " + file + "\n\n" + text)
                .whenComplete((result, error) -> later(id, () -> {
                    if (error != null) append("\n请求失败  " + AcpClient.message(error));
                    else if ("cancelled".equals(str(result, "stopReason"))) append("\n[已取消]");
                    append("\n");
                    ready();
                }));
    }
}
