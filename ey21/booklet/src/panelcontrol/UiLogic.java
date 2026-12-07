package panelcontrol;

import java.util.StringTokenizer;
import java.util.Vector;

/** Pure UI helpers (no Swing, no I/O), checked by UiLogicCheck. Java 1.4 source. */
public class UiLogic {
    public static final long STALE_SECS = 180; // same threshold as bin/status.sh

    /** First launch or broken config: open on Settings. */
    public static boolean startOnSettings(Config c) { return c.validate() != null; }

    /** Non-empty lines of s. */
    public static String[] lines(String s) {
        Vector v = new Vector();
        StringTokenizer t = new StringTokenizer(s == null ? "" : s, "\r\n");
        while (t.hasMoreTokens()) {
            String l = t.nextToken().trim();
            if (l.length() > 0) v.addElement(l);
        }
        String[] r = new String[v.size()];
        v.copyInto(r);
        return r;
    }

    public static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    private static String get(String[] ls, String key) {
        for (int i = 0; i < ls.length; i++) {
            if (ls[i].startsWith(key + "=")) return ls[i].substring(key.length() + 1);
        }
        return "";
    }

    private static boolean digits(String s) {
        if (s.length() == 0 || s.length() > 12) return false;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return true;
    }

    /** Status lines from the contents of /tmp/panel-control.status (null or empty: agent gone) and the current epoch seconds. */
    public static String[] statusLines(String content, long nowSec) {
        String[] ls = lines(content);
        if (ls.length == 0) return new String[] { "Not running (no status file)" };
        String st = get(ls, "state"), lc = get(ls, "last_contact"), err = get(ls, "last_error");
        Vector v = new Vector();
        v.addElement("State: " + (st.length() == 0 ? "unknown" : st));
        if (digits(lc)) {
            long age = Math.max(0, nowSec - Long.parseLong(lc));
            v.addElement("Last contact " + age + " s ago" + (age > STALE_SECS ? " (STALE: agent may be stuck)" : ""));
        } else {
            v.addElement("No contact yet");
        }
        if (err.length() > 0) v.addElement("Error: " + err);
        String[] r = new String[v.size()];
        v.copyInto(r);
        return r;
    }
}
