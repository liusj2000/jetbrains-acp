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
        AgentPortPanel panel = new AgentPortPanel(project.getBasePath(), () -> {
            VirtualFile[] selected = FileEditorManager.getInstance(project).getSelectedFiles();
            return selected.length == 0 ? "" : selected[0].getPath();
        }, (batch, tool, kinds, active, log) ->
                new ReviewDialog(project, batch, tool, kinds, active, log).review());
        ContentManager manager = window.getContentManager();
        Content content = manager.getFactory().createContent(panel, "", false);
        content.setDisposer(panel::disconnect);
        manager.addContent(content);
    }
}
