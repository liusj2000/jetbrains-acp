package qa;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.StartupActivity;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.openapi.wm.WindowManager;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.fileEditor.FileEditorManager;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.*;
import javax.imageio.ImageIO;
import javax.swing.*;

public final class Scenario implements StartupActivity.DumbAware {
    static final Path out = Path.of(System.getenv("RADIO_EVIDENCE"));
    static final Path projectDir = Path.of(System.getenv("RADIO_PROJECT"));
    ToolWindow window;
    JFrame frame;
    Robot robot;
    Object panel;
    Project project;

    static void log(String msg) {
        try { Files.writeString(out.resolve("events.txt"), msg+"\n", StandardOpenOption.APPEND, StandardOpenOption.CREATE); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    static <T> T edt(Callable<T> fn) throws Exception {
        FutureTask<T> t = new FutureTask<>(fn);
        SwingUtilities.invokeLater(t);
        return t.get(20, TimeUnit.SECONDS);
    }

    static void until(String what, int seconds, Callable<Boolean> fn) throws Exception {
        long deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
        while (!edt(fn)) {
            if (System.nanoTime() > deadline) throw new AssertionError(what);
            Thread.sleep(200);
        }
    }

    static Object field(Object o,String name) {
        try {
            var f=o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch(Exception e) { throw new IllegalStateException(name,e); }
    }
    Object f(String name) { return field(panel,name); }
    JButton b(String name) { return (JButton)f(name); }
    JTextArea prompt() { return (JTextArea)f("prompt"); }
    String history() { return ((JTextArea)f("history")).getText(); }
    void shot(String name) throws Exception {
        Thread.sleep(400);
        Rectangle area=edt(() -> frame.getBounds().intersection(new Rectangle(Toolkit.getDefaultToolkit().getScreenSize())));
        if (area.isEmpty()) return;
        ImageIO.write(robot.createScreenCapture(area), "png", out.resolve(name+".png").toFile());
    }
    static void check(boolean ok,String message) {
        if(!ok) throw new AssertionError(message);
        log("PASS "+message);
    }
    void activate() throws Exception {
        until("IDEA main frame and tool window registration",60,()-> {
            frame = WindowManager.getInstance().getFrame(project);
            window = ToolWindowManager.getInstance(project).getToolWindow("AgentPort");
            return frame!=null && frame.isShowing() && window!=null;
        });
        edt(()->{
            frame.setExtendedState(Frame.MAXIMIZED_BOTH);
            frame.toFront();
            var file=LocalFileSystem.getInstance().findFileByIoFile(projectDir.resolve("Radio.java").toFile());
            if(file!=null) FileEditorManager.getInstance(project).openFile(file,true);
            window.activate(null);
            return null;
        });
        until("visible AgentPort",30,()->{
            var c=window.getContentManager().getSelectedContent();
            if(c==null) return false;
            panel=c.getComponent();
            return ((Component)panel).isShowing() && b("connect").isShowing();
        });
        check(true,"real IDEA frame and AgentPort visible");
    }
    void connect() throws Exception {
        edt(()->{
            ((JTextField)f("executable")).setText(System.getenv("RADIO_EXE"));
            ((JCheckBox)f("context")).setSelected(false);
            b("connect").doClick();
            return null;
        });
        until("session/new",55,()->b("send").isEnabled() || ((JTextField)f("executable")).isEnabled());
        check(edt(()->b("send").isEnabled()),"connected to real OpenCode 2");
        log("MODEL "+edt(()->((JComboBox<?>)f("models")).getToolTipText()));
    }
    int count() {return ((DefaultListModel<?>)field(f("attachments"),"items")).size();}
    static BufferedImage draw(String digits) {
        BufferedImage im=new BufferedImage(640,320,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=im.createGraphics();
        g.setColor(Color.WHITE); g.fillRect(0,0,640,320);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.BLACK); g.setFont(new Font("Arial",Font.BOLD,50)); g.drawString("Timeout (ms)",135,80);
        g.setFont(new Font("Arial",Font.BOLD,165));g.drawString(digits,130,250); g.dispose();
        return im;
    }
    void ctrl(int code) {
        robot.keyPress(KeyEvent.VK_CONTROL); robot.keyPress(code); robot.keyRelease(code); robot.keyRelease(KeyEvent.VK_CONTROL);
    }
    void paste(BufferedImage image) throws Exception {
        edt(()->{
            frame.toFront();prompt().requestFocusInWindow();
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new Transferable(){
                public DataFlavor[] getTransferDataFlavors(){return new DataFlavor[]{DataFlavor.imageFlavor};}
                public boolean isDataFlavorSupported(DataFlavor f){return DataFlavor.imageFlavor.equals(f);}
                public Object getTransferData(DataFlavor f){return image;}
            },null);
            return null;
        });
        for (int attempt=0;attempt<18;attempt++) {
            Point pt=edt(()->{
                if(!prompt().isShowing() || prompt().getWidth()<40){window.activate(null);return null;}
                try {
                    Point loc=prompt().getLocationOnScreen();loc.translate(35,20);return loc;
                } catch(IllegalComponentStateException pendingLayout) { return null; }
            });
            if(pt==null){Thread.sleep(500);continue;}
            robot.mouseMove(pt.x,pt.y);
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
            Thread.sleep(380);
            if(edt(()->prompt().isFocusOwner()))break;
            edt(()->{frame.toFront();window.activate(()->prompt().requestFocusInWindow());return null;});
        }
        log("TEST focused "+edt(()->prompt().isFocusOwner())+" "+edt(()->frame.isActive()));
        until("prompt focus",5,()->prompt().isFocusOwner());
        ctrl(KeyEvent.VK_V);
        until("native Ctrl+V image preview",8,()->count()==1);
        check(true,"native Ctrl+V image");
    }
    void send(String msg) throws Exception {
        edt(()->{ prompt().setText(msg); b("send").doClick();return null; });
    }
    String reply() throws Exception {
        until("agent reply",155,()->b("send").isEnabled()||((JTextField)f("executable")).isEnabled());
        String all=edt(this::history);
        String answer=all.substring(Math.min(all.length(),all.lastIndexOf("\nOpenCode  ")+11)).trim();
        log("REPLY "+answer.substring(0,Math.min(500,answer.length())));
        return answer;
    }
    public void runActivity(Project p) {
        if (p.getBasePath()==null || !projectDir.equals(Path.of(p.getBasePath()))) return;
        project=p;
        Thread worker=new Thread(()->{
            String result="FAIL";
            try {
                String build = com.intellij.openapi.application.ApplicationInfo.getInstance().getBuild().asString();
                log("IDE runtime " + build + " Java " + Runtime.version() + " " + System.getProperty("java.vendor"));
                check(build.startsWith("IC-"+System.getenv("RADIO_BUILD")+".") &&
                    Integer.toString(Runtime.version().feature()).equals(System.getenv("RADIO_JAVA")),
                    "expected Community Edition and IDE Java runtime");
                log("IDE project opened "+p.getName()+" "+Toolkit.getDefaultToolkit().getScreenSize());
                robot=new Robot();
                robot.setAutoDelay(100);
                activate();
                until("Radio.java loaded",55,()->FileEditorManager.getInstance(project).getSelectedTextEditor()!=null);
                Thread.sleep(2400);
                edt(()->{window.activate(null);return null;});
                until("composer layout",20,()->prompt().isShowing() && prompt().getWidth()>40);
                connect();
                shot("01-connected");
                scenario();
                result="OK";
            } catch(Throwable ex) {
                StringWriter s=new StringWriter();ex.printStackTrace(new PrintWriter(s));log("FAIL "+s);
                try {
                    if(panel!=null) {String h=edt(this::history);log(h.substring(Math.max(0,h.length()-950)));}
                    log(edt(()->java.util.Arrays.stream(Window.getWindows()).filter(Window::isShowing)
                        .map(w->w instanceof Dialog ? ((Dialog)w).getTitle() : w.getClass().getSimpleName()).collect(java.util.stream.Collectors.toList()).toString()));
                    if(frame!=null) shot("failure");
                } catch(Throwable ignored) {}
            } finally {
                try { Files.writeString(out.resolve("result.txt"),result); } catch(Exception ignored){}
            }
        },"RadioScenario");
        worker.setDaemon(true);
        worker.start();
    }

    static <T> T find(Component root, Class<T> cls, Predicate<T> filter) {
        if(root==null) return null;
        if(cls.isInstance(root) && filter.test(cls.cast(root))) return cls.cast(root);
        if(root instanceof Container) for(Component child:((Container)root).getComponents()) {
            T hit=find(child,cls,filter);
            if(hit!=null) return hit;
        }
        return null;
    }
    static <T> T visible(Class<T> type, Predicate<T> filter) {
        for(Window w:Window.getWindows()) if(w.isShowing()) {
            T hit=find(w,type,c->((Component)c).isShowing()&&filter.test(c));
            if(hit!=null)return hit;
        }
        return null;
    }
    static AbstractButton button(String name) {
        return visible(AbstractButton.class,x->name.equals(x.getText()));
    }
    static void click(AbstractButton b) {
        if (b==null || !b.isEnabled()) throw new AssertionError("button unavailable "+b);
        SwingUtilities.invokeLater(()->b.doClick(0));
    }
    void menu(String label) throws Exception {
        log("TEST menu "+label);
        edt(()->{b("more").doClick(0);return null;});
        until(label,6,()->button(label)!=null);
        edt(()->{AbstractButton item=button(label); MenuSelectionManager.defaultManager().clearSelectedPath();click(item);return null;});
    }
    String id() {return (String)field(f("client"),"session");}
    List<?> ids() { return (List<?>)f("sessionIds"); }
    void switchTo(String target) throws Exception {
        until("session present",12,()->ids().contains(target));
        edt(()->{((JComboBox<?>)f("sessions")).setSelectedIndex(ids().indexOf(target));return null;});
        until("history reloaded",25,()->b("send").isEnabled()&&target.equals(id()));
    }
    void fresh() throws Exception {
        String old = edt(this::id);
        edt(()->{
            if(count()>0) {
                log("TEST clearing retained test draft after failed provider call");
                if(!history().contains("请求失败")) throw new AssertionError("unexpected pending attachments");
                while(count()>0) find((Component)f("attachments"),JButton.class,x->"移除".equals(x.getText())).doClick(0);
                prompt().setText("");
            }
            b("create").doClick();return null;
        });
        until("new session",30,()->b("send").isEnabled()&&!old.equals(id()));
    }
    static JOptionPane option() {return visible(JOptionPane.class, p->true);}
    static void confirm(Object value) throws Exception {
        until("dialog",10,()->option()!=null);
        JOptionPane pane=edt(Scenario::option);
        edt(()->{pane.setValue(value);return null;});
        until("dialog closed",8,()->!pane.isShowing());
    }
    void addFiles() throws Exception {
        edt(()->{click((JButton)field(f("attachments"),"add"));return null;});
        until("chooser",20,()->visible(JFileChooser.class,c->true)!=null);
        edt(()->{
            JFileChooser ch=visible(JFileChooser.class,c->true);
            ch.setCurrentDirectory(projectDir.toFile());
            ch.setSelectedFiles(new File[]{projectDir.resolve("Radio.java").toFile(),projectDir.resolve("故障记录.txt").toFile(),
                projectDir.resolve("spec.pdf").toFile(),projectDir.resolve("trace.png").toFile()});
            ch.approveSelection();
            return null;
        });
        until("file selection",15,()->count()==5);
        check(edt(()->{
            DefaultListModel<?> items=(DefaultListModel<?>)field(f("attachments"),"items");
            int icons=0;
            for(int n=0;n<items.size();n++)if(field(items.get(n),"preview")!=null) icons++;
            return icons==2;
        }),"screenshot and PNG thumbnails plus Java, Chinese text and PDF");
        shot("04-attachments");
        edt(()->{
            JButton remove=find((Component)f("attachments"),JButton.class,x->"移除".equals(x.getText()));
            remove.doClick(0);
            return null;
        });
        check(edt(()->count()==4),"removed only extra screenshot");
    }
    void rename(String name) throws Exception {
        menu("重命名（本机）");
        until("rename",8,()->option()!=null);
        edt(()->{option().setInputValue(name);option().setValue(JOptionPane.OK_OPTION);return null;});
        until("alias",10,()->((JComboBox<?>)f("sessions")).getSelectedItem().toString().contains(name));
        check(true,"local alias visible");
    }
    void historyCases() throws Exception {
        String first=edt(this::id);
        rename("Radio-QA");
        shot("05-alias");
        menu("从当前会话分叉");
        until("fork",30,()->b("send").isEnabled()&&!first.equals(id()));
        String fork=edt(this::id);
        check(edt(()->history().contains("Radio.java")&&history().contains("FILES_OK")),"forked transcript");
        fresh();
        check(edt(()->!history().contains("FILES_OK")),"new session isolation");
        switchTo(first);
        check(edt(()->history().contains("FILES_OK")&&((JComboBox<?>)f("sessions")).getSelectedItem().toString().contains("Radio-QA")),"history and local alias restored");
        until("fork listed",12,()->ids().contains(fork));
        menu("删除其他会话…");
        until("delete dialog",10,()->option()!=null);
        edt(()->{
            Object choice=java.util.Arrays.stream(option().getSelectionValues()).filter(x->x.toString().endsWith("  "+fork)).findFirst().orElseThrow();
            option().setInputValue(choice);option().setValue(JOptionPane.OK_OPTION);return null;
        });
        until("only confirm removal of test fork",10,()->option()!=null && option().getMessage().toString().contains(fork));
        confirm(JOptionPane.YES_OPTION);
        until("delete",20,()->!ids().contains(fork)&&ids().contains(first)&&b("send").isEnabled());
        check(true,"only disposable fork deleted");
        edt(()->{b("connect").doClick();return null;});
        connect();
        until("history refresh",25,()->ids().contains(first));
        switchTo(first);
        check(edt(()->history().contains("FILES_OK")&&!ids().contains(fork)&&((JComboBox<?>)f("sessions")).getSelectedItem().toString().contains("Radio-QA")),"replay and alias survive OpenCode restart");
    }
    void parallel() throws Exception {
        Object a=panel;
        menu("并行新标签");
        until("tab B",25,()->window.getContentManager().getContentCount()==2&&window.getContentManager().getSelectedContent().getComponent()!=a);
        panel=edt(()->window.getContentManager().getSelectedContent().getComponent());
        until("connect B",50,()->b("send").isEnabled());
        Object second=panel;
        edt(()->{window.getContentManager().setSelectedContent(window.getContentManager().getContent(0));return null;});
        panel=a;
        send("ACP_CASE_CANCEL wait for the long trace");
        until("A streaming",25,()->history().contains("WAIT") && b("stop").isEnabled());
        edt(()->{window.getContentManager().setSelectedContent(window.getContentManager().getContent(1));return null;});
        panel=second;
        send("ACP_CASE_HELLO parallel diagnostics");
        check(reply().contains("你好，电台") && edt(()->!history().contains("WAIT")&&((JButton)field(a,"stop")).isEnabled()),"parallel B replies while A streams");
        shot("06-parallel");
        edt(()->{((JButton)field(a,"stop")).doClick();return null;});
        until("A cancelled",20,()->((JButton)field(a,"send")).isEnabled());
        send("ACP_CASE_MEMORY check B");
        check(reply().contains("HISTORY_OK") && edt(()->!history().contains("已取消")),"cancel A keeps B history");
        edt(()->{window.getContentManager().removeContent(window.getContentManager().getContent(1),true);return null;});
        panel=a;
    }

    void choose(String field, String label) throws Exception {
        edt(()->{
            JComboBox<?> box=(JComboBox<?>)f(field);
            for(int i=0;i<box.getItemCount();i++) {
                if(box.getItemAt(i).toString().trim().equalsIgnoreCase(label)) {
                    box.setSelectedIndex(i);
                    return null;
                }
            }
            throw new AssertionError("option missing: "+label);
        });
        until("choose "+label,25,()->b("send").isEnabled() &&
            label.equalsIgnoreCase(((JComboBox<?>)f(field)).getToolTipText()));
    }

    void preferencesAndQueue() throws Exception {
        check(selectModel("lab/second"),"second test model");
        choose("modes","Plan");
        choose("modes","Build");
        choose("efforts","High");
        send("ACP_CASE_EFFORT");
        check(reply().contains("EFFORT_OK"),"Plan, Build, second model and high effort at endpoint");
        shot("07-options");
        String saved=edt(this::id);
        fresh();
        switchTo(saved);
        check(edt(()->"high".equals(((JComboBox<?>)f("efforts")).getToolTipText())
            &&"lab/second".equals(((JComboBox<?>)f("models")).getToolTipText())),"restore model and effort");
        edt(()->{
            prompt().setText("ACP_CASE_HELLO");
            b("send").doClick(0);
            prompt().setText("ACP_CASE_QUEUE");
            b("queue").doClick(0);
            check(!prompt().isEditable()&&!((JComboBox<?>)f("sessions")).isEnabled(),"queue locks session switch");
            return null;
        });
        until("queued",40,()->b("send").isEnabled()&&history().contains("QUEUED_OK"));
        edt(()->{
            prompt().setText("ACP_CASE_HELLO");
            b("send").doClick(0);
            prompt().setText("WITHDRAW_DRAFT");
            b("queue").doClick(0);
            b("queue").doClick(0);
            return null;
        });
        until("withdraw",35,()->b("send").isEnabled());
        edt(()->{
            check(prompt().getText().equals("WITHDRAW_DRAFT")&&!history().contains("WITHDRAW_DRAFT"),
                "queued follow-up sent in order, withdrawn draft retained");
            prompt().setText("");
            return null;
        });
    }
    void clickDiff(String label) throws Exception {
        Point pos=edt(()->{
            AbstractButton target=button(label);
            if(target==null || !target.isEnabled()) throw new AssertionError("Cannot click "+label);
            Point location=target.getLocationOnScreen();
            location.translate(target.getWidth()/2,target.getHeight()/2);
            return location;
        });
        robot.mouseMove(pos.x,pos.y);
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        robot.waitForIdle();
    }
    void verifyUndo(String before, String after) throws Exception {
        FutureTask<Void> changes=new FutureTask<>(()->{
            var file=LocalFileSystem.getInstance().findFileByIoFile(projectDir.resolve("Radio.java").toFile());
            var editor=FileEditorManager.getInstance(project).getSelectedEditor(file);
            var docs=com.intellij.openapi.fileEditor.FileDocumentManager.getInstance();
            var doc=docs.getDocument(file);
            var manager=com.intellij.openapi.command.undo.UndoManager.getInstance(project);
            check(editor!=null && doc!=null && manager.isUndoAvailable(editor),"IDE undo available");
            manager.undo(editor);
            check(doc.getText().trim().equals(before.trim()),"undo restored original editor text");
            manager.redo(editor);
            check(doc.getText().trim().equals(after.trim()),"redo restored new value");
            docs.saveDocument(doc);
            return null;
        });
        com.intellij.openapi.application.ApplicationManager.getApplication().invokeLater(changes,
            com.intellij.openapi.application.ModalityState.nonModal());
        changes.get(20,TimeUnit.SECONDS);
    }

    boolean selectModel(String model) throws Exception {
        List<?> ids=edt(()->(List<?>)f("modelIds"));
        int index=ids.indexOf(model);
        if(index<0) {
            log("MODEL unavailable "+model+"; free options "+ids.stream().filter(m->m.toString().endsWith("free")).limit(16).collect(java.util.stream.Collectors.toList()));
            return false;
        }
        edt(()->{((JComboBox<?>)f("models")).setSelectedIndex(index);return null;});
        until("set model",25,()->b("send").isEnabled());
        String current=edt(()->((JComboBox<?>)f("models")).getToolTipText());
        log("MODEL active "+current);
        return model.equals(current);
    }
    static Dialog diffDialog() {
        for(Window w:Window.getWindows()) if(w instanceof Dialog && w.isShowing()) {
            Dialog d=(Dialog)w;
            if(d.getTitle()!=null && d.getTitle().contains("写入前审查")) return d;
        }
        return null;
    }
    void review(boolean accept, String digits) throws Exception {
        until("real ACP edit tool requested",120,()->diffDialog()!=null||b("send").isEnabled());
        check(edt(()->diffDialog()!=null),"IDEA native diff opened");
        Thread.sleep(1000);
        shot(accept?"09-approve":"08-reject");
        Path file=projectDir.resolve("Radio.java");
        String old=Files.readString(file);
        check(old.contains("TIMEOUT_MS = 1000"),"file unchanged before decision");
        if(!accept) {
            edt(()->{click(button("拒绝本次"));return null;});
            reply();
            check(Files.readString(file).equals(old),"denied OpenCode change preserved file");
            return;
        }
        // Restrict even the automated confirmation to this exact fixture and one expected draft.
        String expected=old.replace("TIMEOUT_MS = 1000","TIMEOUT_MS = "+digits).trim();
        var doc=edt(()->{
            Dialog d=diffDialog();
            JComboBox<?> list=find(d,JComboBox.class,box->box.getItemCount()==1 && box.getItemAt(0).toString().endsWith("Radio.java"));
            if(list==null)throw new AssertionError("unverified target");
            var all=com.intellij.openapi.editor.EditorFactory.getInstance().getAllEditors();
            var reviewed=java.util.Arrays.stream(all).filter(e->e.getComponent().isShowing()
                && SwingUtilities.getWindowAncestor(e.getComponent())==d && e.getDocument().getText().trim().equals(expected)).findFirst().orElseThrow(()->new AssertionError("Unexpected edit draft"));
            log("PASS reviewed exactly one expected timeout replacement");
            return reviewed.getDocument();
        });
        if(File.separatorChar=='/') {
            clickDiff("还原此段");
            until("restore hunk",8,()->doc.getText().trim().equals(old.trim()));
            log("PASS restore hunk in preview");
            clickDiff("采用此段");
            until("reapply hunk",8,()->doc.getText().trim().equals(expected));
            log("PASS reapply hunk in preview");
            check(Files.readString(file).equals(old),"preview did not change source");
            clickDiff("IDEA 写入并拒绝原请求");
        } else edt(()->{ click(button("IDEA 写入并拒绝原请求"));return null; });
        until("verified confirmation",12,()->button("确认")!=null && visible(JTextArea.class,t->t.getText().contains("由 IDEA 写入")&&t.getText().contains("Radio.java"))!=null);
        if(File.separatorChar=='/') clickDiff("确认");
        else edt(()->{click(button("确认"));return null;});
        until("write through IDEA",25,()->diffDialog()==null && b("send").isEnabled());
        check(Files.readString(file).trim().equals(old.replace("TIMEOUT_MS = 1000","TIMEOUT_MS = "+digits).trim()),"IDEA saved exactly expected patch");
        shot("10-saved");
        if(File.separatorChar=='/') verifyUndo(old,Files.readString(file));
    }
    void scenario() throws Exception {
        String digits=Integer.toString(ThreadLocalRandom.current().nextInt(3200,8900));
        BufferedImage image=draw(digits);
        ImageIO.write(image,"png",out.resolve("challenge.png").toFile());
        ImageIO.write(draw("1000"),"png",projectDir.resolve("trace.png").toFile());
        check(selectModel("lab/replay"),"isolated attachment observer");
        paste(draw("1000"));
        addFiles();
        send("ACP_CASE_RADIO Check Radio.java against log and spec.pdf");
        check(reply().contains("FILES_OK")&&edt(()->count()==0),"model endpoint verified PNG, Java, UTF-8 and valid PDF; no duplicate screenshot");
        historyCases();
        parallel();
        fresh();
        if(File.separatorChar=='/') {
            preferencesAndQueue();
            fresh();
        }
        boolean recognized=false;
        String observed="";
        int attempt=0;
        for(String model : List.of("opencode/mimo-v2.6-flash-free",System.getenv("RADIO_MODEL"),"cpu/qwen3-vl")){
            if(attempt++>0) fresh();
            if(model.startsWith("cpu/")){
                if(File.separatorChar=='/') break;
                until("local vision fallback",170,()->Files.exists(out.resolve("cpu-ready.txt"))||Files.exists(out.resolve("cpu-failed.txt")));
                if(!Files.exists(out.resolve("cpu-ready.txt")))break;
            }
            if(!selectModel(model))continue;
            paste(image);
            shot("02-clipboard-"+attempt);
            send("What four digits are shown on this image? Respond with exactly four digits, no explanation. Do not call any tools.");
            String answer=reply().split("\\[Token\\]")[0].trim();
            log("TEST expected="+digits+" model="+model);
            shot("03-reply-"+attempt);
            if(answer.matches("[0-9]{4}")&&answer.equals(digits)){
                recognized=true;
                observed=answer;
                log("PASS blind OCR "+model+" "+answer);
                break;
            }
        }
        check(recognized,"blind OCR");
        Files.writeString(out.resolve("target.txt"),observed);
        fresh();
        check(selectModel("lab/replay"),"isolated edit rejection fixture");
        send("ACP_CASE_PATCH propose changing timeout per display");
        review(false,digits);
        fresh();
        check(selectModel("opencode/deepseek-v4.1-flash-free"),"real coding model selected");
        send("Use the edit tool now to change exactly 'TIMEOUT_MS = 1000' to 'TIMEOUT_MS = "+observed+"' in Radio.java in the current project. Read Radio.java first if needed. Do not run any commands. Keep all other bytes unchanged.");
        review(true,digits);

    }
}
