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
        until("prompt focus",12,()->prompt().isFocusOwner());
        ctrl(KeyEvent.VK_V);
        until("native Ctrl+V image preview",10,()->count()==1);
        check(true,"Ctrl+V pasted screenshot into IDEA");
    }
    void send(String msg) throws Exception {
        edt(()->{ prompt().setText(msg); b("send").doClick();return null; });
    }
    String reply() throws Exception {
        until("agent reply",120,()->b("send").isEnabled()||((JTextField)f("executable")).isEnabled());
        String all=edt(this::history);
        String answer=all.substring(all.lastIndexOf("\nOpenCode  ")+11).trim();
        log("REPLY "+answer.substring(0,Math.min(500,answer.length())));
        return answer;
    }
    public void runActivity(Project p) {
        if (!projectDir.equals(Path.of(p.getBasePath()))) return;
        project=p;
        Thread worker=new Thread(()->{
            String result="FAIL";
            try {
                log("IDE project opened "+p.getName()+" "+Toolkit.getDefaultToolkit().getScreenSize());
                robot=new Robot();
                robot.setAutoDelay(100);
                activate();
                connect();
                shot("01-connected");
                scenario();
                result="OK";
            } catch(Throwable ex) {
                StringWriter s=new StringWriter();ex.printStackTrace(new PrintWriter(s));log("FAIL "+s);
                try {
                    if(panel!=null) {String h=edt(this::history);log(h.substring(Math.max(0,h.length()-950)));}
                    log(edt(()->java.util.Arrays.stream(Window.getWindows()).filter(Window::isShowing)
                        .map(w->w instanceof Dialog ? ((Dialog)w).getTitle() : w.getClass().getSimpleName()).toList().toString()));
                    if(frame!=null) shot("failure");
                } catch(Throwable ignored) {}
            } finally {
                try { Files.writeString(out.resolve("result.txt"),result); } catch(Exception ignored){}
            }
        },"RadioScenario");
        worker.setDaemon(true);
        worker.start();
    }
    void scenario() throws Exception {
        String digits=Integer.toString(ThreadLocalRandom.current().nextInt(2200,9000));
        BufferedImage image=draw(digits);
        ImageIO.write(image,"png",out.resolve("challenge.png").toFile());
        paste(image);
        shot("02-clipboard");
        send("Read the timeout value from this screenshot. Reply with the four digits only. Do not call tools.");
        String response=reply();
        log("TEST expected="+digits);
        shot("03-reply");
        check(response.contains(digits),"blind OCR");
    }
}
