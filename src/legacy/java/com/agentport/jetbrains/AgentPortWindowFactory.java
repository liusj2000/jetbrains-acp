package com.agentport.jetbrains;

import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentManager;

public final class AgentPortWindowFactory implements ToolWindowFactory {
    @Override public void createToolWindowContent(Project project, ToolWindow window) {
        addTab(project, window, "");
    }

    private void addTab(Project project, ToolWindow window, String executable) {
        AgentPortPanel panel = new AgentPortPanel(project.getBasePath(), () -> {
            VirtualFile[] selected = FileEditorManager.getInstance(project).getSelectedFiles();
            return selected.length == 0 ? "" : selected[0].getPath();
        }, (batch, tool, kinds, active, log) ->
                new ReviewDialog(project, batch, tool, kinds, active, log).review());
        panel.editorActions(() -> {
            com.intellij.openapi.editor.Editor editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
            if (editor == null) return "";
            String value = editor.getSelectionModel().getSelectedText();
            return value == null ? "" : "\n```\n" + value + "\n```\n";
        }, () -> java.util.Arrays.stream(FileEditorManager.getInstance(project).getOpenFiles())
                .map(VirtualFile::getPath).collect(java.util.stream.Collectors.joining("\n")),
                () -> addTab(project, window, panel.executablePath()));
        ContentManager manager = window.getContentManager();
        int index = 1;
        while (manager.findContent("会话 " + index) != null || manager.findContent("会话 " + index + " · 运行中") != null
                || manager.findContent("会话 " + index + " · 待确认") != null) index++;
        String label = "会话 " + index;
        Content content = manager.getFactory().createContent(panel, label, false);
        content.setCloseable(manager.getContentCount() > 0);
        panel.onActivity(status -> content.setDisplayName(label + status));
        content.setDisposer(() -> {
            panel.onActivity(status -> {});
            panel.disconnect();
        });
        manager.addContent(content);
        manager.setSelectedContent(content);
        if (manager.getContentCount() > 1) panel.openParallel(executable);
    }
}
