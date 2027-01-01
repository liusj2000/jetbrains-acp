package com.agentport.jetbrains;

import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import java.util.Map;
import java.util.LinkedHashMap;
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
    private final Consumer<Runnable> permissionDispatcher;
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
    private final JButton queue = new JButton("排队");
    private String queuedPath;
    private final JButton stop = new JButton("停止");
    private final JLabel state = new JLabel();
    private final JTextArea history = area(0, false);
    private final JTextArea prompt = area(4, true);
    private final JCheckBox context = new JCheckBox("附上当前文件路径", true);
    private final JComboBox<String> models = new JComboBox<>();
    private List<String> modelIds = List.of();

    private final AttachmentBar attachments = new AttachmentBar(prompt, this::append);
    private final JPanel controls = new JPanel(new GridLayout(0, 1, 0, 3));
    private final JComboBox<String> sessions = new JComboBox<>(), efforts = new JComboBox<>(), modes = new JComboBox<>();
    private final JButton create = new JButton("新建"), more = new JButton("更多"), extras = new JButton("插入");
    private final Map<String, String> titles = new LinkedHashMap<>();
    private final Map<String, String> commands = new LinkedHashMap<>();
    private final Map<JComboBox<String>, AcpClient.Models> settings = new LinkedHashMap<>();
    private List<String> sessionIds = List.of();
    private String cursor = "", replayRole = "";
    private StringBuilder replay;
    private int listing;
    private Supplier<String> selection = () -> "", editors = () -> "";
    private Runnable parallel;
    private Consumer<String> activity = status -> {};

    void onActivity(Consumer<String> listener) {
        activity = listener;
    }

    void editorActions(Supplier<String> selection, Supplier<String> editors, Runnable parallel) {
        this.selection = selection;
        this.editors = editors;
        this.parallel = parallel;
    }

    private static JPanel labelled(String title, JComponent component) {
        JPanel row = new JPanel(new BorderLayout(3, 0));
        row.add(new JLabel(title), BorderLayout.WEST);
        row.add(component);
        return row;
    }

    private boolean populating;
    private int generation;
    private AcpClient client;

    AgentPortPanel(String cwd, Supplier<String> currentFile, Reviewer reviewer) {
        this(cwd, currentFile, reviewer, SwingUtilities::invokeLater);
    }

    AgentPortPanel(String cwd, Supplier<String> currentFile, Reviewer reviewer,
                   Consumer<Runnable> permissionDispatcher) {
        super(new BorderLayout(4, 6));
        this.reviewer = reviewer;
        this.permissionDispatcher = permissionDispatcher;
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

        JPanel sessionRow = labelled("会话", sessions);
        JPanel buttons = new JPanel(new GridLayout(1, 2, 2, 0));
        buttons.add(create);
        buttons.add(more);
        sessionRow.add(buttons, BorderLayout.EAST);
        controls.add(sessionRow);
        controls.add(labelled("模型", models));
        JPanel options = new JPanel(new GridLayout(1, 2, 4, 0));
        options.add(labelled("模式", modes));
        options.add(labelled("思考深度", efforts));
        controls.add(options);
        top.add(controls, BorderLayout.SOUTH);
        sessions.setPrototypeDisplayValue("当前项目的会话");
        sessions.addActionListener(e -> {
            int index = sessions.getSelectedIndex();
            if (!populating && index >= 0 && index < sessionIds.size()) changeSession(sessionIds.get(index));
        });
        create.addActionListener(e -> changeSession(""));
        more.addActionListener(e -> sessionMenu());
        extras.addActionListener(e -> insertMenu());
        for (JComboBox<String> box : List.of(models, efforts, modes)) {
            box.setPrototypeDisplayValue("OpenCode");
            box.addActionListener(e -> selectOption(box));
        }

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
        JPanel composer = new JPanel(new BorderLayout());
        composer.add(attachments, BorderLayout.NORTH);
        composer.add(new JScrollPane(prompt));
        bottom.add(composer, BorderLayout.CENTER);
        JPanel actions = new JPanel(new BorderLayout());
        JButton clear = new JButton("清屏");
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        left.add(attachments.add);
        left.add(extras);
        left.add(clear);
        actions.add(left, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 0));
        right.add(queue);
        queue.setToolTipText("当前轮正常结束后自动发送下一条纯文本，最多排队一条");
        queue.addActionListener(e -> {
            if (queuedPath != null) { unqueue(); return; }
            if (prompt.getText().isBlank() || attachments.loading() || !attachments.items.isEmpty()) {
                append("\n请输入下一条纯文本。附件需单独确认发送。\n");
                return;
            }
            queuedPath = context.isSelected() && !prompt.getText().trim().startsWith("/") ? currentFile.get() : "";
            prompt.setEditable(false);
            attachments.lock(true);
            extras.setEnabled(false);
            queue.setText("撤回排队");
        });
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
            if (queuedPath != null) unqueue();
            queue.setVisible(false);
            state.setText("取消中…");
            client.cancel();
        });
        prompt.addKeyListener(new KeyAdapter() {
            @Override public void keyReleased(KeyEvent e) {
                if (e.getKeyChar() == '/' && prompt.getText().equals("/") && !commands.isEmpty()
                        && extras.isEnabled() && extras.isShowing()) insertMenu();
            }
        });
        prompt.setToolTipText("Ctrl+V 粘贴图片或文件，Ctrl+Enter 发送，Enter 换行");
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

    private void unqueue() {
        queuedPath = null;
        queue.setText("排队");
        extras.setEnabled(true);
        attachments.lock(false);
        prompt.setEditable(true);
    }

    private void idle() {
        unqueue();
        queue.setVisible(false);
        executable.setEnabled(true);
        browse.setEnabled(true);
        connect.setText("连接");
        state.setText("未连接");
        activity.accept("");
        controls.setVisible(false);
        replay = null;
        commands.clear();
        titles.clear();
        cursor = "";
        send.setEnabled(false);
        stop.setEnabled(false);
        refreshReview();
    }

    private void ready() {
        queue.setVisible(false);
        state.setText("已连接");
        activity.accept("");
        send.setEnabled(true);
        controls.setVisible(true);
        sessions.setEnabled(client.supports("loadSession"));
        create.setEnabled(true);
        extras.setEnabled(true);
        settings.forEach((box, choices) -> box.setEnabled(!choices.names.isEmpty()));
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

    JTextArea composer() { return prompt; }

    String executablePath() { return executable.getText(); }

    void openParallel(String path) {
        executable.setText(path);
        connect();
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
                permissionDispatcher.accept(() -> {
                    if (id != generation || client == null || !client.isOpen()) return;
                    permissions.add(() -> {
                        activity.accept(" · 待确认");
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
                            if (id == generation) { activity.accept(" · 运行中"); reply.accept(response); }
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
                        completed.clear();
                        showModels(result);
                        ready();
                        refreshSessions("");
                        append("ACP 协议 1  ·  " + connection.agentInfo() + "  ·  会话已建立\n");
                        prefs.put("opencode2", path);
                        prompt.requestFocusInWindow();
                    }));
                });
            } catch (Exception ex) { events.disconnected(AcpClient.message(ex)); }
        });
    }


    private void busy(String text) {
        state.setText(text);
        send.setEnabled(false);
        sessions.setEnabled(false);
        create.setEnabled(false);
        for (JComboBox<String> box : settings.keySet()) box.setEnabled(false);
        review.setEnabled(false);
    }

    private void showModels(JsonObject result) {
        if (!result.has("configOptions") && !result.has("models")) return;
        populating = true;
        try {
            settings.put(models, client.models(result));
            settings.put(efforts, AcpClient.choices(result, "thought_level"));
            settings.put(modes, AcpClient.choices(result, "mode"));
            modelIds = List.copyOf(settings.get(models).names.keySet());
            settings.forEach((box, choices) -> {
                List<String> keys = List.copyOf(choices.names.keySet());
                String[] labels = choices.names.values().stream().map(n -> " " + n).toArray(String[]::new);
                if (keys.isEmpty()) labels = new String[]{"不可用"};
                box.setModel(new DefaultComboBoxModel<>(labels));
                box.setSelectedIndex(keys.isEmpty() ? 0 : keys.indexOf(choices.current));
                box.setToolTipText(keys.isEmpty() ? "当前配置未提供此选项" : choices.current);
                box.setEnabled(send.isEnabled() && !keys.isEmpty());
            });
        } finally { populating = false; }
    }

    private void selectOption(JComboBox<String> box) {
        int index = box.getSelectedIndex();
        if (populating || client == null || !send.isEnabled() || index < 0) return;
        AcpClient.Models option = settings.get(box);
        if (option == null || option.names.isEmpty()) return;
        List<String> keys = List.copyOf(option.names.keySet());
        String value = keys.get(index);
        if (option.current.equals(value)) return;
        int id = generation;
        busy("切换中…");
        (box == models ? client.setModel(value) : client.configure(option.configId, value))
                .whenComplete((result, error) -> later(id, () -> {
                    if (error == null) showModels(result);
                    else {
                        append("\n切换失败  " + AcpClient.message(error) + "\n");
                        box.setSelectedIndex(keys.indexOf(option.current));
                    }
                    ready();
                }));
    }

    private static String aliasKey(String id) {
        return "session-" + java.util.UUID.nameUUIDFromBytes(id.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String title(String id) {
        String name = prefs.get(aliasKey(id), titles.getOrDefault(id, "新会话"));
        return " " + (name.isBlank() ? "未命名" : name.replaceAll("\\s+", " ")) + " · "
                + id.substring(Math.max(0, id.length() - 6));
    }

    private void displaySessions() {
        populating = true;
        try {
            titles.putIfAbsent(client.sessionId(), "新会话");
            sessionIds = List.copyOf(titles.keySet());
            sessions.setModel(new DefaultComboBoxModel<>(sessionIds.stream().map(this::title).toArray(String[]::new)));
            sessions.setSelectedIndex(sessionIds.indexOf(client.sessionId()));
            sessions.setToolTipText(title(client.sessionId()));
        } finally { populating = false; }
    }

    private void refreshSessions(String page) {
        displaySessions();
        if (!client.supports("list")) return;
        int id = generation, token = ++listing;
        client.listSessions(page).whenComplete((r, error) -> later(id, () -> {
            if (token != listing) return;
            if (error != null) { append("\n刷新失败  " + AcpClient.message(error) + "\n"); return; }
            if (page.isEmpty()) titles.clear();
            for (JsonElement item : r.getAsJsonArray("sessions")) {
                JsonObject entry = item.getAsJsonObject();
                String key = str(entry, "sessionId");
                if (!key.isBlank() && client.sameProject(entry)) titles.put(key, str(entry, "title"));
            }
            cursor = str(r, "nextCursor");
            displaySessions();
        }));
    }

    void changeSession(String target) {
        if (client == null || !send.isEnabled() || client.sessionId().equals(target)) return;
        if (attachments.loading() || !attachments.items.isEmpty() || !prompt.getText().isEmpty()) {
            append("\n请先发送或清空当前草稿和附件，再切换会话。\n");
            displaySessions();
            return;
        }
        int id = generation;
        ++listing;
        busy("打开会话…");
        extras.setEnabled(false);
        prompt.setEditable(false);
        attachments.lock(true);
        replay = new StringBuilder();
        replayRole = "";
        Map<String, String> oldCommands = new LinkedHashMap<>(commands);
        commands.clear();
        CompletableFuture<JsonObject> operation = target.isEmpty() ? client.newSession()
                : target.equals("#fork") ? client.forkSession() : client.loadSession(target);
        operation.whenComplete((result, error) -> later(id, () -> {
            if (error == null) {
                completed.clear();
                history.setText(replay.toString());
                append("\n会话已建立  " + client.sessionId() + "\n");
                showModels(result);
            } else {
                commands.clear();
                commands.putAll(oldCommands);
                append("\n打开失败  " + AcpClient.message(error) + "\n");
            }
            replay = null;
            prompt.setEditable(true);
            attachments.lock(false);
            ready();
            refreshSessions("");
        }));
    }

    private static void item(JPopupMenu menu, String label, boolean enabled, Runnable action) {
        JMenuItem item = menu.add(label);
        item.setEnabled(enabled);
        item.addActionListener(e -> action.run());
    }

    private void sessionMenu() {
        JPopupMenu menu = new JPopupMenu();
        boolean free = send.isEnabled();
        item(menu, "并行新标签", parallel != null, parallel);
        item(menu, "刷新历史", free && client.supports("list"), () -> refreshSessions(""));
        item(menu, "加载更早的记录", free && !cursor.isEmpty(), () -> refreshSessions(cursor));
        item(menu, "从当前会话分叉", free && client.supports("fork") && client.supports("loadSession"),
                () -> changeSession("#fork"));
        item(menu, "重命名（本机）", free, () -> {
            String id = client.sessionId();
            String name = JOptionPane.showInputDialog(this, "本机别名，留空恢复原标题", prefs.get(aliasKey(id), ""));
            if (name == null || client == null || !id.equals(client.sessionId())) return;
            if (name.isBlank()) prefs.remove(aliasKey(id));
            else prefs.put(aliasKey(id), name.substring(0, Math.min(120, name.length())));
            displaySessions();
        });
        item(menu, "删除其他会话…", free && client.supports("delete") && titles.size() > 1, this::deleteOther);
        item(menu, "连接能力", true, () -> JOptionPane.showMessageDialog(this, capabilities()));
        menu.show(more, 0, more.getHeight());
    }

    private String capabilities() {
        StringBuilder report = new StringBuilder(client.agentInfo()).append("\n本连接 · 已声明 / 已完成请求\n");
        for (String option : List.of("list", "loadSession", "fork", "delete", "image", "embeddedContext"))
            report.append(option).append("    ").append(client.supports(option) ? "是" : "否")
                    .append(" / ").append(client.used(option) ? "是" : "否").append("\n");
        return report + "附件请求完成不保证所选模型能解读图片或 PDF。";
    }

    private void deleteOther() {
        int id = generation;
        Map<String, String> choices = new LinkedHashMap<>();
        for (String key : sessionIds)
            if (!key.equals(client.sessionId())) choices.put(title(key) + "  " + key, key);
        Object label = JOptionPane.showInputDialog(this, "选择要永久删除的历史会话（不会删除项目文件）",
                "删除会话", JOptionPane.WARNING_MESSAGE, null, choices.keySet().toArray(), null);
        if (label == null || JOptionPane.showConfirmDialog(this, "永久删除以下 OpenCode 会话？\n" + label,
                "无法撤销", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION
                || generation != id) return;
        String key = choices.get(label);
        busy("删除中…");
        client.deleteSession(key).whenComplete((r, error) -> later(id, () -> {
            if (error != null) append("\n删除失败  " + AcpClient.message(error) + "\n");
            else prefs.remove(aliasKey(key));
            ready();
            refreshSessions("");
        }));
    }

    private void insertMenu() {
        JPopupMenu menu = new JPopupMenu();
        item(menu, "编辑器选区", true, () -> insert(selection.get()));
        item(menu, "已打开的文件路径", true, () -> insert(editors.get()));
        item(menu, "@ 引用项目文件路径", cwd != null, () -> {
            JFileChooser chooser = new JFileChooser(cwd);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
                insert("@\"" + chooser.getSelectedFile().getAbsolutePath() + "\" ");
        });
        menu.addSeparator();
        commands.forEach((key, help) -> item(menu, "/" + key + "  " + help, true,
                () -> prompt.setText("/" + key + " " + prompt.getText().replaceFirst("^/", ""))));
        menu.show(extras, 0, -menu.getPreferredSize().height);
    }

    private void insert(String text) {
        if (text.isBlank()) { append("\n没有可插入的内容。\n"); return; }
        prompt.replaceSelection(text);
        prompt.requestFocusInWindow();
    }

    private void refreshReview() {
        review.setText("变更 (" + completed.size() + ")");
        review.setEnabled(!completed.isEmpty() && !stop.isEnabled() && (client == null || send.isEnabled()));
    }

    private void render(JsonObject update) {

        String type = str(update, "sessionUpdate");
        if (type.equals("available_commands_update") && update.has("availableCommands")) {
            commands.clear();
            for (JsonElement entry : update.getAsJsonArray("availableCommands")) {
                JsonObject cmd = entry.getAsJsonObject();
                commands.put(str(cmd, "name"), str(cmd, "description"));
            }
            return;
        }
        if (replay != null) {
            if (type.equals("user_message_chunk") || type.equals("agent_message_chunk")) {
                String role = type.startsWith("user") ? "我" : "OpenCode";
                if (!replayRole.equals(role)) replay.append("\n\n").append(role).append("  ");
                replayRole = role;
                JsonObject content = AcpClient.child(update, "content");
                replay.append("text".equals(str(content, "type")) ? str(content, "text")
                        : "[" + str(content, "type") + " 附件]");
            } else if (type.equals("tool_call")) replay.append("\n[历史工具] ").append(str(update, "title")).append("\n");
            return;
        }
        switch (type) {
            case "plan":
                append("\n[任务计划]\n");
                for (JsonElement element : update.getAsJsonArray("entries")) {
                    JsonObject entry = element.getAsJsonObject();
                    append("  " + str(entry, "status") + "  " + str(entry, "content") + "\n");
                }
                break;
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


    private void send() { send(null); }

    private void send(String fixedPath) {
        String draft = prompt.getText();
        String text = draft.trim();
        if (client == null || !send.isEnabled()) return;
        if (attachments.loading()) { append("\n正在读取附件，请稍后发送。\n"); return; }
        List<Attachment> files = attachments.snapshot();
        if (text.isEmpty() && files.isEmpty()) return;
        for (Attachment item : files) {
            if (!client.supports(item.image ? "image" : "embeddedContext")) {
                append("\nOpenCode 未声明此类附件支持，未发送  " + item.name + "\n");
                return;
            }
        }
        if (text.isEmpty()) text = "请查看附件。";
        String file = fixedPath != null ? fixedPath : context.isSelected() && !text.startsWith("/") ? currentFile.get() : "";
        int id = generation;
        busy("等待回复…");
        activity.accept(" · 运行中");
        stop.setEnabled(true);
        queue.setVisible(files.isEmpty());
        if (!files.isEmpty()) {
            attachments.lock(true);
            extras.setEnabled(false);
            prompt.setEditable(false);
        }
        if (files.isEmpty()) prompt.setText("");
        append("\n我  " + text + "\n");
        for (Attachment item : files) append("[附件] " + item + "\n");
        append("\nOpenCode  ");
        client.prompt(file.isEmpty() ? text : "Current file: " + file + "\n\n" + text, files)
                .whenComplete((result, error) -> later(id, () -> {
                    if (error != null) {
                        append("\n请求失败  " + AcpClient.message(error));
                        if (prompt.getText().isEmpty()) prompt.setText(draft);
                    } else {
                        if (!files.isEmpty()) { attachments.clear(); prompt.setText(""); }
                        if ("cancelled".equals(str(result, "stopReason"))) append("\n[已取消]");
                        JsonObject usage = AcpClient.child(result, "usage");
                        if (usage.has("inputTokens")) append("\n[Token] 输入 " + str(usage, "inputTokens")
                                + " · 输出 " + str(usage, "outputTokens"));
                    }
                    String next = queuedPath;
                    unqueue();
                    append("\n");
                    ready();
                    refreshSessions("");
                    if (next != null && error == null && "end_turn".equals(str(result, "stopReason"))) send(next);
                }));
    }
}
