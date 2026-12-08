package panelcontrol;

import java.util.StringTokenizer;
import java.util.Vector;

/** Pure UI helpers (no Swing, no I/O), checked by UiLogicCheck. Java 1.4 source. */
public class UiLogic {
    /** Config screen limits, shared with the UI and the check: wrap width in characters and number of rows. */
    public static final int CONFIG_WIDTH = 44, CONFIG_ROWS = 12;
    public static final long STALE_SECS = 180; // same threshold as bin/status.sh

    /** First launch or broken config: open on Settings. */
    public static boolean startOnSettings(Config c) { return c.validate() != null; }

    /** Path prefilled in Settings when the stored url has none (new device): the user only types the device id. */
    public static final String DEFAULT_PATH = "/api/panel_control/";

    /** Config url to {base, path}: the path starts at the first '/' after "scheme://", else it is empty. */
    public static String[] splitUrl(String u) {
        int s = u.indexOf("://");
        int p = u.indexOf('/', s < 0 ? 0 : s + 3);
        return p < 0 ? new String[] { u, "" } : new String[] { u.substring(0, p), u.substring(p) };
    }

    /** Settings fields back to one url: base without trailing '/', path with a leading '/' when not empty. */
    public static String joinUrl(String base, String path) {
        base = base.trim();
        path = path.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (path.length() > 0 && !path.startsWith("/")) path = "/" + path;
        return base + path;
    }

    /** Mistakes the URL fields allow but Config.validate cannot see: a path in the base field, a path without the device id. Null when fine. */
    public static String urlProblem(String base, String path) {
        String b = base.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (splitUrl(b)[1].length() > 0) return "Home Assistant: only http://IP:port, the rest goes into Path";
        if (joinUrl("", path).endsWith(DEFAULT_PATH)) return "Path: add the device id after " + DEFAULT_PATH;
        return null;
    }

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

    /** bin/status.sh output for the booklet: drops the "Panel Control: " prefix KUAL needs, says "running" once, capitalises each line. */
    public static String[] statusView(String[] ls) {
        String[] r = new String[ls.length];
        for (int i = 0; i < ls.length; i++) {
            String s = ls[i];
            if (i == 0 && s.startsWith("Panel Control: ")) s = s.substring(15);
            if (i == 0 && s.startsWith("running, state=")) {
                String st = s.substring(15);
                s = st.equals("running") ? "running" : "running (" + st + ")";
            }
            r[i] = s.length() == 0 ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }
        return r;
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

    /** Hard-wraps each line at width (a long error must not be cut off). */
    public static String[] wrap(String[] ls, int width) {
        Vector v = new Vector();
        for (int i = 0; i < ls.length; i++) {
            String l = ls[i];
            while (l.length() > width) { v.addElement(l.substring(0, width)); l = "  " + l.substring(width); }
            v.addElement(l);
        }
        String[] r = new String[v.size()];
        v.copyInto(r);
        return r;
    }

    /** Message after Save and restart: status summary first (so the error is never the dropped line), then the script output; at most max rows. "Done" when both are empty. */
    public static String[] afterRestart(String[] status, String[] scriptOut, int max, int width) {
        String[] all = new String[status.length + scriptOut.length];
        System.arraycopy(status, 0, all, 0, status.length);
        System.arraycopy(scriptOut, 0, all, status.length, scriptOut.length);
        String[] w = wrap(all, width);
        if (w.length == 0) return new String[] { "Done" };
        if (w.length <= max) return w;
        String[] r = new String[max];
        System.arraycopy(w, 0, r, 0, max);
        return r;
    }

    /** Script output lines, plus a note when the script did not finish in time. */
    public static String[] runResult(String[] out, boolean timedOut, int secs) {
        if (!timedOut) return out;
        String[] r = new String[out.length + 1];
        System.arraycopy(out, 0, r, 0, out.length);
        r[out.length] = "Timed out after " + secs + " s";
        return r;
    }

    /** Config file content for the Output area: key lines only, long values wrapped without indent or loss (the user verifies the token here). */
    public static String[] configView(String content, int width) {
        String[] ls = lines(content);
        Vector v = new Vector();
        for (int i = 0; i < ls.length; i++) {
            String l = ls[i];
            if (l.startsWith("#")) continue;
            while (l.length() > width) { v.addElement(l.substring(0, width)); l = l.substring(width); }
            v.addElement(l);
        }
        if (v.size() == 0) return new String[] { "Config file is empty" };
        String[] r = new String[v.size()];
        v.copyInto(r);
        return r;
    }
}
