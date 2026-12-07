package spike;

import com.amazon.kindle.kindlet.AbstractKindlet;
import com.amazon.kindle.kindlet.KindletContext;
import java.awt.BorderLayout;
import java.awt.Container;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.AllPermission;
import ixtab.jailbreak.Jailbreak;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** THROWAWAY SPIKE (Java 1.4 API only): text field, Write and Status buttons. Deleted after the on-device spike. */
public class SpikeKindlet extends AbstractKindlet {
    private static final String DIR = "/mnt/us/extensions/panel-control/";
    private JTextField field;
    private JLabel out;

    public void create(KindletContext ctx) {
        String jb;
        try {
            Jailbreak j = new Jailbreak();
            if (!j.isAvailable()) {
                jb = "jailbreak: back-end not available";
            } else if (!j.enable()) {
                jb = "jailbreak: enable() false";
            } else {
                jb = "jailbreak: " + (j.getContext().requestPermission(new AllPermission()) ? "OK" : "AllPermission refused");
            }
        } catch (Throwable t) {
            jb = "jailbreak: " + t.getClass().getName() + ": " + t.getMessage();
        }
        if (jb.length() > 120) {
            jb = jb.substring(0, 120);
        }
        field = new JTextField(30);
        out = new JLabel(jb);
        JButton write = new JButton("Write");
        JButton status = new JButton("Status");
        write.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { doWrite(); }
        });
        status.addActionListener(new ActionListener() {
            public void actionPerformed(ActionEvent e) { doStatus(); }
        });
        JPanel buttons = new JPanel(new FlowLayout());
        buttons.add(write);
        buttons.add(status);
        JPanel top = new JPanel(new BorderLayout());
        top.add(field, BorderLayout.NORTH);
        top.add(buttons, BorderLayout.CENTER);
        top.add(out, BorderLayout.SOUTH);
        Container root = ctx.getRootContainer();
        root.setLayout(new BorderLayout());
        root.add(top, BorderLayout.NORTH);
    }

    private void doWrite() {
        try {
            OutputStream os = new FileOutputStream(DIR + "spike.txt");
            try {
                os.write(field.getText().getBytes("UTF-8"));
            } finally {
                os.close();
            }
            out.setText("written");
        } catch (Exception ex) {
            out.setText("write failed: " + ex);
        }
    }

    private void doStatus() {
        try {
            Process p = Runtime.getRuntime().exec(new String[] { "/bin/sh", DIR + "bin/status.sh" });
            InputStream in = p.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[512];
            int n;
            while ((n = in.read(b)) != -1) {
                buf.write(b, 0, n);
            }
            p.waitFor();
            String s = new String(buf.toByteArray(), "UTF-8").trim();
            out.setText(s.length() == 0 ? "(no output)" : s.replace('\n', ' '));
        } catch (Exception ex) {
            out.setText("status failed: " + ex);
        }
    }
}
