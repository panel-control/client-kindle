package panelcontrol;

import com.amazon.kindle.kindlet.AbstractKindlet;
import com.amazon.kindle.kindlet.KindletContext;
import ixtab.jailbreak.Jailbreak;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.GridLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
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
    static final int LINES = 4, CLIP = 64; // rows of the Status/Output/message areas; the config screen uses UiLogic.CONFIG_ROWS/CONFIG_WIDTH

    private Container root;
    private boolean writable = true;
    private JPanel mainPanel, settingsPanel, configPanel;
    private LinesView cfgView;
    private JLabel diag;
    private LinesView status, mainMsg, setMsg;
    private JButton[] actions, saveButtons; // disabled when the jailbreak failed
    private JTextField url, token, device;
    private JPanel tokenHolder;
    private JLabel tokenMask;
    private JButton showBtn, serialBtn;
    private int busyCount = 0;
    private boolean tokenShown = false, serial = false;

    /** A few fixed text rows (a JLabel is one line). */
    static class LinesView extends JPanel {
        private final JLabel[] rows;
        LinesView(int n) {
            super(new BorderLayout());
            rows = new JLabel[n];
            JPanel inner = new JPanel(new BorderLayout());
            JPanel cur = inner;
            for (int i = 0; i < rows.length; i++) {
                rows[i] = new JLabel(" ");
                cur.add(rows[i], BorderLayout.NORTH);
                if (i < rows.length - 1) {
                    JPanel next = new JPanel(new BorderLayout());
                    cur.add(next, BorderLayout.CENTER);
                    cur = next;
                }
            }
            add(inner, BorderLayout.NORTH);
        }
        void set(String[] ls) {
            for (int i = 0; i < rows.length; i++) rows[i].setText(i < ls.length ? UiLogic.clip(ls[i], CLIP) : " ");
        }
        void set(String s) { set(new String[] { s }); }
        int rowCount() { return rows.length; }
    }

    /** Never throws out: a failure while building shows only the exception class on screen. */
    public void create(KindletContext ctx) {
        try {
            createUi(ctx);
        } catch (Throwable t) {
            try {
                Container r = ctx.getRootContainer();
                r.removeAll();
                r.setLayout(new BorderLayout());
                r.add(new JLabel("UI error: " + t.getClass().getName()), BorderLayout.NORTH);
                r.validate();
            } catch (Throwable ignore) { }
        }
    }

    private void createUi(KindletContext ctx) {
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
        diag = new JLabel("ui ?");
        root.addComponentListener(new ComponentAdapter() {
            public void componentResized(ComponentEvent e) { updateDiag(); }
        });
        buildMain();
        buildSettings();
        buildConfig();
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
        updateDiag();
    }

    /** Shows the real size of the Kindlet root container, to tune the layout from the device value. */
    private void updateDiag() {
        String t = "ui " + root.getWidth() + "x" + root.getHeight();
        if (!t.equals(diag.getText())) diag.setText(t);
    }

    private static JButton big(String text, final Runnable r) {
        JButton b = new JButton(text);
        b.setPreferredSize(new Dimension(300, 58));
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
        l.setPreferredSize(new Dimension(130, 40));
        p.add(l, BorderLayout.WEST);
        p.add(field, BorderLayout.CENTER);
        return p;
    }

    /** Buttons in two equal columns (java.awt.GridLayout exists since AWT 1.0); an odd last cell stays empty. */
    private static JPanel grid(Component[] cs) {
        try {
            JPanel p = new JPanel(new GridLayout((cs.length + 1) / 2, 2, 6, 6));
            for (int i = 0; i < cs.length; i++) p.add(cs[i]);
            if (cs.length % 2 == 1) p.add(new JLabel(" "));
            return p;
        } catch (Throwable t) { // GridLayout missing on the device: fall back to the proven vertical stack
            return stack(cs);
        }
    }

    /*
     * Height budget, main screen (the Kindlet root may be only ~600 px high, so everything is compact):
     *   4 button rows x 58 px + 3 gaps x 6 px = 250
     *   "Status" label 28 + 4 rows x 28 = 140
     *   "Output" label 28 + 4 rows x 28 = 140
     *   diagnostic "ui WxH" label 28
     *   total 558 (label rows assumed 28 px). Settings: 28 + 3 x 40 + 3 button rows (3 x 58 + 12) + 4 x 28 = about 450.
     *   Config screen: 28 + 12 x 28 + 58 = 422.
     */
    private void buildMain() {
        status = new LinesView(LINES);
        mainMsg = new LinesView(LINES);
        JButton start = big("Start", new Runnable() { public void run() { runScripts(new String[] { "start.sh" }, mainMsg, false); } });
        JButton stop = big("Stop", new Runnable() { public void run() { runScripts(new String[] { "stop.sh" }, mainMsg, false); } });
        JButton st = big("Status", new Runnable() { public void run() { refreshStatus(); } });
        JButton on = big("Status on screen ON", new Runnable() { public void run() { runScripts(new String[] { "display-on.sh" }, mainMsg, false); } });
        JButton off = big("Status on screen OFF", new Runnable() { public void run() { runScripts(new String[] { "display-off.sh" }, mainMsg, false); } });
        JButton config = big("Show config", new Runnable() { public void run() { showConfig(); } });
        JButton settings = big("Settings", new Runnable() {
            public void run() { loadFields(Config.load(CONFIG)); setMsg.set(" "); show(settingsPanel); }
        });
        actions = new JButton[] { start, stop, st, on, off };
        mainPanel = stack(new Component[] { grid(new Component[] { start, stop, st, settings, on, off, config }),
            new JLabel("Status"), status, new JLabel("Output"), mainMsg, diag });
    }

    private void buildConfig() {
        cfgView = new LinesView(UiLogic.CONFIG_ROWS);
        JButton back = big("Back", new Runnable() { public void run() { cfgView.set(" "); show(mainPanel); } }); // token only held while viewed
        configPanel = stack(new Component[] { new JLabel("Config"), cfgView, back });
    }

    /**
     * Shows the config file on its own screen. This and the Settings token field are the only places the token is displayed
     * (plain text on purpose, like the KUAL "Show config": trusted local device); it never goes to a log or to the status area.
     */
    private void showConfig() {
        cfgView.set("Reading...");
        show(configPanel);
        new Thread() {
            public void run() {
                String[] ls0;
                try {
                    ls0 = UiLogic.configView(readFile(CONFIG.getPath()), UiLogic.CONFIG_WIDTH);
                } catch (SecurityException e) {
                    ls0 = new String[] { "No permission (read-only)" };
                } catch (IOException e) {
                    ls0 = new String[] { "No config: " + UiLogic.clip(String.valueOf(e.getMessage()), CLIP - 11) };
                } catch (Throwable t) { // class name only: never echo file content
                    ls0 = new String[] { UiLogic.clip("error: " + t.getClass().getName(), CLIP) };
                }
                final String[] ls = ls0;
                EventQueue.invokeLater(new Runnable() { public void run() { cfgView.set(ls); } });
            }
        }.start();
    }

    private void buildSettings() {
        setMsg = new LinesView(LINES);
        url = new JTextField(20);
        token = new JTextField(20);
        device = new JTextField(20);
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
            grid(new Component[] { showBtn, serialBtn, save, saveRestart, back }),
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
                            out.append(nl(exec(BIN + scripts[i]))).append('\n');
                        } catch (Exception e) {
                            out.append(scripts[i] + " failed: " + e).append('\n');
                        }
                    }
                    shown0 = UiLogic.afterRestart(thenStatusFile ? statusFromFile() : new String[0], UiLogic.lines(out.toString()), msg.rowCount(), CLIP);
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
    private void busy(boolean b) { // event thread only; counter so overlapping runs cannot re-enable early
        busyCount += b ? 1 : -1;
        boolean idle = busyCount <= 0;
        if (idle) busyCount = 0;
        for (int i = 0; i < actions.length; i++) actions[i].setEnabled(idle && writable);
        for (int i = 0; i < saveButtons.length; i++) saveButtons[i].setEnabled(idle && writable);
    }

    private void refreshStatus() {
        status.set("Checking...");
        busy(true);
        new Thread() {
            public void run() {
                String[] cur0;
                try {
                    cur0 = currentStatus();
                } catch (Throwable t) {
                    cur0 = new String[] { UiLogic.clip("error: " + t, CLIP) };
                }
                final String[] cur = cur0;
                EventQueue.invokeLater(new Runnable() {
                    public void run() {
                        try { status.set(cur); } finally { busy(false); }
                    }
                });
            }
        }.start();
    }

    /** Same logic as the KUAL menu: the output of bin/status.sh. */
    private static String[] currentStatus() {
        try {
            String[] ls = exec(BIN + "status.sh");
            return ls.length == 0 ? new String[] { "status.sh printed nothing" } : ls;
        } catch (Exception e) {
            return new String[] { "status failed: " + e };
        }
    }

    private static String nl(String[] a) {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < a.length; i++) b.append(a[i]).append('\n');
        return b.toString();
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

    private static final Object EXEC_LOCK = new Object();
    private static final String OUT = "/tmp/panel-booklet.out"; // script output only (the scripts never print the token)
    static final int EXEC_TIMEOUT_MS = 20000;

    /**
     * Runs a script and returns its output lines. Root cause of the earlier hang: start.sh leaves a forked subshell that keeps
     * a copy of our stdout pipe (ash saves fds 11/12) for as long as the agent runs, so reading the pipe to EOF never ends.
     * So the output goes to a file, stdin is /dev/null, we wait only for the shell itself (polling, 20 s limit), and
     * close the Process streams. Blocking: never call on the event thread.
     */
    private static String[] exec(String script) throws Exception {
        synchronized (EXEC_LOCK) {
            Process p = Runtime.getRuntime().exec(new String[] { "/bin/sh", "-c", "sh \"$0\" >" + OUT + " 2>&1 </dev/null", script });
            boolean done = false;
            try {
                long end = System.currentTimeMillis() + EXEC_TIMEOUT_MS;
                while (!done && System.currentTimeMillis() < end) {
                    try {
                        p.exitValue();
                        done = true;
                    } catch (IllegalThreadStateException e) {
                        Thread.sleep(100);
                    }
                }
            } finally {
                try { p.getOutputStream().close(); } catch (IOException e) { }
                try { p.getInputStream().close(); } catch (IOException e) { }
                try { p.getErrorStream().close(); } catch (IOException e) { }
                if (!done) p.destroy();
            }
            String out = "";
            try { out = readFile(OUT); } catch (IOException e) { }
            new File(OUT).delete();
            return UiLogic.runResult(UiLogic.lines(out), !done, EXEC_TIMEOUT_MS / 1000);
        }
    }
}
