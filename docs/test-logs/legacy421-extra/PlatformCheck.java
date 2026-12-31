package com.agentport.jetbrains;
import com.intellij.diff.*;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.ui.content.ContentFactory;
import com.intellij.ui.content.ContentManager;
import java.lang.reflect.Proxy;
import com.intellij.diff.contents.DocumentContent;
import com.intellij.diff.requests.SimpleDiffRequest;
import com.intellij.diff.util.DiffUserDataKeys;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.command.undo.UndoManager;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.*;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
public class PlatformCheck extends BasePlatformTestCase {
 private Object field(AgentPortPanel panel, String name) throws Exception {
    var f = AgentPortPanel.class.getDeclaredField(name);
    f.setAccessible(true);
    return f.get(panel);
 }
 public void testPlatform() throws Exception {
    myFixture.configureByText("Radio.txt","timeout=1000\n");
    Document live=myFixture.getEditor().getDocument();
    VirtualFile file=myFixture.getFile().getVirtualFile();
    DiffContentFactory factory=DiffContentFactory.getInstance();
    DocumentContent old=factory.create(getProject(),live.getText(),file);
    DocumentContent right=factory.createEditable(getProject(),"timeout=3000\n",file.getFileType());
    SimpleDiffRequest request=new SimpleDiffRequest("Radio",old,right,"before","after");
    request.putUserData(DiffUserDataKeys.FORCE_READ_ONLY_CONTENTS,new boolean[]{true,false});
    request.putUserData(DiffUserDataKeys.DO_NOT_IGNORE_WHITESPACES,true);
    DiffRequestPanel panel=DiffManager.getInstance().createRequestPanel(getProject(),getTestRootDisposable(),null);
    panel.setRequest(request);
    assertNotNull(panel.getComponent());
    assertTrue(right.getDocument().isWritable());
    WriteCommandAction.runWriteCommandAction(getProject(),(Runnable)()->right.getDocument().setText("timeout=2000\n"));
    assertEquals("timeout=1000\n",live.getText());
    System.out.println("PASS I01 native diff and editable draft isolated");
    WriteCommandAction.runWriteCommandAction(getProject(),(Runnable)()->live.setText(right.getDocument().getText()));
    assertEquals("timeout=2000\n",live.getText());
    FileEditor editor=FileEditorManager.getInstance(getProject()).getSelectedEditor(file);
    assertNotNull(editor);
    UndoManager manager=UndoManager.getInstance(getProject());
    assertTrue(manager.isUndoAvailable(editor));
    manager.undo(editor);
    assertEquals("timeout=1000\n",live.getText());
    System.out.println("PASS I02 IDEA document command + native undo");
    ContentManager contents = ApplicationManager.getApplication().getService(ContentFactory.class)
            .createContentManager(true, getProject());
    try {
        ToolWindow host = (ToolWindow) Proxy.newProxyInstance(ToolWindow.class.getClassLoader(),
                new Class<?>[] {ToolWindow.class}, (proxy, method, args) -> {
                    if ("getContentManager".equals(method.getName())) return contents;
                    throw new UnsupportedOperationException(method.getName());
                });
        new AgentPortWindowFactory().createToolWindowContent(getProject(), host);
        assertEquals(1, contents.getContentCount());
        assertTrue(contents.getContent(0).getComponent() instanceof AgentPortPanel);
        AgentPortPanel a = (AgentPortPanel)contents.getContent(0).getComponent();
        myFixture.getEditor().getSelectionModel().setSelection(0,7);
        assertTrue(((java.util.function.Supplier<?>)field(a, "selection")).get().toString().contains("timeout"));
        assertTrue(((java.util.function.Supplier<?>)field(a, "editors")).get().toString().contains("Radio.txt"));
        System.out.println("PASS E01 editor selection and open files");
        ((javax.swing.JTextField)field(a,"executable")).setText("/nonexistent/agentport-fixture");
        ((Runnable)field(a, "parallel")).run();
        assertEquals(2,contents.getContentCount());
        assertTrue(contents.getContent(1).isCloseable());
        assertSame(contents.getContent(1), contents.getSelectedContent());
        AgentPortPanel b = (AgentPortPanel)contents.getContent(1).getComponent();
        assertNotSame(field(a,"attachments"), field(b,"attachments"));
        assertNotSame(field(a,"history"), field(b,"history"));
        assertTrue(contents.removeContent(contents.getContent(1), true));
        assertEquals(1,contents.getContentCount());
        System.out.println("PASS E02 another tab, separate composer and history, disposal");
    } finally {
        Disposer.dispose(contents);
    }
    System.out.println("PASS I03 AgentPortWindowFactory attached panel to real ContentManager with ToolWindow proxy");
 }
}
