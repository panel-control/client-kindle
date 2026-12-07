package panelcontrol;

import com.amazon.kindle.kindlet.AbstractKindlet;
import com.amazon.kindle.kindlet.KindletContext;
import ixtab.jailbreak.Jailbreak;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.AllPermission;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Panel Control booklet: start/stop the Control agent and edit its config. Java 1.4 API only.
 * It only runs the bin/ scripts, reads the status file and writes the config file; no timers (e-ink).
 */
public class PanelControl extends AbstractKindlet {
    static final String DIR = "/mnt/us/extensions/panel-control/";
    static final String BIN = DIR + "bin/";
    static final File CONFIG = new File(DIR + "config");
    static final String STATUS_FILE = "/tmp/panel-control.status";
    static final int LINES = 6, CLIP = 64;

    private Container root;
    private boolean writable = true;
    private JPanel mainPanel, settingsPanel;
    private LinesView status, mainMsg, setMsg;
    private JButton[] actions, saveButtons; // disabled when the jailbreak failed
    private JTextField url, token, device;
    private JPanel tokenHolder;
    private JLabel tokenMask;
    private JButton showBtn, serialBtn;
    private boolean tokenShown = false, serial = false;

    /** A few fixed text rows (a JLabel is one line). */
    static class LinesView extends JPanel {
        private final JLabel[] rows = new JLabel[LINES];
        LinesView() {
            super(new BorderLayout());
            JPanel inner = new JPanel(new BorderLayout());
            JPanel cur = inner;
            for (int i = 0; i < LINES; i++) {
                rows[i] = new JLabel(" ");
                cur.add(rows[i], BorderLayout.NORTH);
                if (i < LINES - 1) {
                    JPanel next = new JPanel(new BorderLayout());
                    cur.add(next, BorderLayout.CENTER);
                    cur = next;
                }
            }
            add(inner, BorderLayout.NORTH);
        }
        void set(String[] ls) {
            for (int i = 0; i < LINES; i++) rows[i].setText(i < ls.length ? UiLogic.clip(ls[i], CLIP) : " ");
        }
        void set(String s) { set(new String[] { s }); }
    }

    public void create(KindletContext ctx) {
        String jb = null;
        try {
            Jailbreak j = new Jailbreak();
            if (!j.isAvailable()) jb = "back-end not available";
            else if (!j.enable()) jb = "enable() returned false";
            else if (!j.getContext().requestPermission(new AllPermission())) jb = "AllPermission refused";
        } catch (Throwable t) {
            jb = t.getClass().getName() + ": " + t.getMessage();
        }
        writable = jb == null;
        root = ctx.getRootContainer();
        root.setLayout(new BorderLayout());
        buildMain();
        buildSettings();
        if (!writable) {
            mainMsg.set("No permissions (read-only): " + jb);
            setMsg.set("No permissions (read-only): " + jb);
            for (int i = 0; i < actions.length; i++) actions[i].setEnabled(false);
        }
        Config c = Config.load(CONFIG);
        loadFields(c);
        if (UiLogic.startOnSettings(c)) show(settingsPanel); else show(mainPanel);
        refreshStatus();
    }

    // ---------- layout helpers

    private void show(JPanel p) {
        root.removeAll();
        root.add(p, BorderLayout.NORTH);
        root.validate();
        root.repaint();
    }

    private static JButton big(String text, final Runnable r) {
        JButton b = new JButton(text);
        b.setPreferredSize(new Dimension(340, 80));
        b.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { r.run(); }
        });
        return b;
    }

    /** Components one under the other (nested BorderLayouts; GridLayout is not known to exist on the device). */
    private static JPanel stack(Component[] rows) {
        JPanel top = new JPanel(new BorderLayout());
        JPanel cur = top;
        for (int i = 0; i < rows.length; i++) {
            cur.add(rows[i], BorderLayout.NORTH);
            if (i < rows.length - 1) {
                JPanel next = new JPanel(new BorderLayout());
                cur.add(next, BorderLayout.CENTER);
                cur = next;
            }
        }
        return top;
    }

    private static JPanel row(String label, Component field) {
        JPanel p = new JPanel(new BorderLayout());
        JLabel l = new JLabel(label);
        l.setPreferredSize(new Dimension(130, 50));
        p.add(l, BorderLayout.WEST);
        p.add(field, BorderLayout.CENTER);
        return p;
    }

    private static JPanel flow(Component[] cs) {
        JPanel p = new JPanel(new FlowLayout());
        for (int i = 0; i < cs.length; i++) p.add(cs[i]);
        return p;
    }

    private void buildMain() {
        status = new LinesView();
        mainMsg = new LinesView();
        JButton start = big("Start", new Runnable() { public void run() { runScripts(new String[] { "start.sh" }, mainMsg, false); } });
        JButton stop = big("Stop", new Runnable() { public void run() { runScripts(new String[] { "stop.sh" }, mainMsg, false); } });
        JButton on = big("Status on screen ON", new Runnable() { public void run() { runScripts(new String[] { "display-on.sh" }, mainMsg, false); } });
        JButton off = big("Status on screen OFF", new Runnable() { public void run() { runScripts(new String[] { "display-off.sh" }, mainMsg, false); } });
        JButton refresh = big("Refresh", new Runnable() { public void run() { refreshStatus(); } });
        JButton settings = big("Settings", new Runnable() {
            public void run() { loadFields(Config.load(CONFIG)); setMsg.set(" "); show(settingsPanel); }
        });
        actions = new JButton[] { start, stop, on, off };
        JLabel title = new JLabel("Panel Control");
        mainPanel = stack(new Component[] { title, status, flow(new Component[] { start, stop, on, off, refresh, settings }), mainMsg });
    }

    private void buildSettings() {
        setMsg = new LinesView();
        url = new JTextField(40);
        token = new JTextField(40);
        device = new JTextField(40);
        tokenMask = new JLabel(" ");
        tokenHolder = new JPanel(new BorderLayout());
        showBtn = big("Show", new Runnable() { public void run() { tokenShown = !tokenShown; syncToken(); } });
        serialBtn = big("Send serial: OFF", new Runnable() { public void run() { serial = !serial; syncSerial(); } });
        JButton save = big("Save", new Runnable() { public void run() { save(false); } });
        JButton saveRestart = big("Save and restart", new Runnable() { public void run() { save(true); } });
        JButton back = big("Back", new Runnable() {
            public void run() { mainMsg.set(" "); show(mainPanel); refreshStatus(); }
        });
        JPanel tokenRow = new JPanel(new BorderLayout());
        tokenRow.add(tokenHolder, BorderLayout.CENTER);
        settingsPanel = stack(new Component[] {
            new JLabel("Settings"),
            row("URL", url), row("Token", tokenRow), row("Device name", device),
            flow(new Component[] { showBtn, serialBtn, save, saveRestart, back }),
            setMsg });
        saveButtons = new JButton[] { save, saveRestart }; // enabled only with permissions
    }

    private void syncToken() {
        tokenHolder.removeAll();
        if (tokenShown) {
            tokenHolder.add(token, BorderLayout.CENTER);
        } else {
            StringBuffer m = new StringBuffer();
            for (int i = 0; i < token.getText().length() && i < 24; i++) m.append('*');
            tokenMask.setText(m.length() == 0 ? "(empty)" : m.toString());
            tokenHolder.add(tokenMask, BorderLayout.CENTER);
        }
        showBtn.setText(tokenShown ? "Hide" : "Show");
        tokenHolder.validate();
        tokenHolder.repaint();
        settingsPanel.validate();
        settingsPanel.repaint();
    }

    private void syncSerial() { serialBtn.setText("Send serial: " + (serial ? "ON" : "OFF")); }

    private void loadFields(Config c) {
        url.setText(c.getUrl());
        token.setText(c.getToken());
        device.setText(c.getDeviceName());
        serial = c.getSendSerial();
        tokenShown = false;
        syncSerial();
        syncToken();
        if (saveButtons != null) for (int i = 0; i < saveButtons.length; i++) saveButtons[i].setEnabled(writable);
    }

    // ---------- actions

    /** Runs bin/ scripts one after the other off the event thread; shows their output in msg; optionally then the status-file summary. */
    private void runScripts(final String[] scripts, final LinesView msg, final boolean thenStatusFile) {
        msg.set("Working...");
        busy(true);
        // no exec timeout: the scripts are bounded (start.sh waits at most ~3 s, stop.sh ~3 s)
        new Thread() {
            public void run() {
                String[] shown0, cur0 = null;
                try {
                    StringBuffer out = new StringBuffer();
                    for (int i = 0; i < scripts.length; i++) {
                        try {
                            out.append(exec(BIN + scripts[i])).append('\n');
                        } catch (Exception e) {
                            out.append(scripts[i] + " failed: " + e).append('\n');
                        }
                    }
                    shown0 = UiLogic.afterRestart(thenStatusFile ? statusFromFile() : new String[0], UiLogic.lines(out.toString()), LINES, CLIP);
                    cur0 = currentStatus();
                } catch (Throwable t) { // never die silently: the buttons must come back
                    shown0 = new String[] { UiLogic.clip("error: " + t, CLIP) };
                }
                final String[] shown = shown0, cur = cur0;
                EventQueue.invokeLater(new Runnable() {
                    public void run() {
                        try {
                            msg.set(shown);
                            if (cur != null) status.set(cur);
                        } finally {
                            busy(false);
                        }
                    }
                });
            }
        }.start();
    }

    /** Disables all buttons that start a script while one runs (no concurrent runs). */
    private void busy(boolean b) {
        for (int i = 0; i < actions.length; i++) actions[i].setEnabled(!b && writable);
        for (int i = 0; i < saveButtons.length; i++) saveButtons[i].setEnabled(!b && writable);
    }

    private void refreshStatus() {
        status.set("Checking...");
        new Thread() {
            public void run() {
                final String[] cur = currentStatus();
                EventQueue.invokeLater(new Runnable() { public void run() { status.set(cur); } });
            }
        }.start();
    }

    /** Same logic as the KUAL menu: the output of bin/status.sh. */
    private static String[] currentStatus() {
        try {
            String[] ls = UiLogic.lines(exec(BIN + "status.sh"));
            return ls.length == 0 ? new String[] { "status.sh printed nothing" } : ls;
        } catch (Exception e) {
            return new String[] { "status failed: " + e };
        }
    }

    private static String[] statusFromFile() {
        try {
            return UiLogic.statusLines(readFile(STATUS_FILE), System.currentTimeMillis() / 1000);
        } catch (IOException e) {
            return UiLogic.statusLines(null, 0);
        }
    }

    private void save(boolean restart) {
        Config c = new Config();
        c.setUrl(url.getText());
        c.setToken(token.getText());
        c.setDeviceName(device.getText());
        c.setSendSerial(serial);
        String bad = c.validate();
        if (bad != null) { setMsg.set(bad); return; }
        try {
            c.save(CONFIG);
        } catch (IOException e) {
            setMsg.set(new String[] { "Save failed, old config kept:", String.valueOf(e.getMessage()) });
            return;
        }
        if (restart) runScripts(new String[] { "stop.sh", "start.sh" }, setMsg, true);
        else setMsg.set("Saved. Restart the agent to apply (agent reads config only at start)");
    }

    // ---------- I/O

    private static String readFile(String path) throws IOException {
        InputStream in = new FileInputStream(path);
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[1024];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            return new String(bo.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }

    /** Runs a script with stderr merged into stdout and returns its output. Blocking: never call on the event thread. */
    private static String exec(String script) throws Exception {
        Process p = Runtime.getRuntime().exec(new String[] { "/bin/sh", "-c", "/bin/sh \"$0\" 2>&1", script });
        InputStream in = p.getInputStream();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[512];
        int n;
        while ((n = in.read(b)) != -1) buf.write(b, 0, n);
        p.waitFor();
        return new String(buf.toByteArray(), "UTF-8");
    }
}
