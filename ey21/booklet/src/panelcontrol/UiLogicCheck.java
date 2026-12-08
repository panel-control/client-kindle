package panelcontrol;

import java.io.File;

/** Self-check for UiLogic, run by "sh build.sh test". Not part of the jar. */
public class UiLogicCheck {
    static void eq(String what, String exp, String act) {
        if (!exp.equals(act)) throw new RuntimeException("FAIL " + what + ": expected [" + exp + "] got [" + act + "]");
    }

    static String join(String[] a) {
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < a.length; i++) b.append(i == 0 ? "" : "|").append(a[i]);
        return b.toString();
    }

    static String join(String[] a, int from, int to) {
        String[] r = new String[to - from];
        System.arraycopy(a, from, r, 0, r.length);
        return join(r);
    }

    public static void main(String[] args) throws Exception {
        eq("view running", "Running|Last contact 5 s ago", join(UiLogic.statusView(new String[] { "Panel Control: running, state=running", "last contact 5 s ago" })));
        eq("view backoff", "Running (backoff)|No contact yet|Error: x", join(UiLogic.statusView(new String[] { "Panel Control: running, state=backoff", "no contact yet", "error: x" })));
        eq("view stopped", "Not running", join(UiLogic.statusView(new String[] { "Panel Control: not running" })));
        eq("view other", "Checking...|", join(UiLogic.statusView(new String[] { "Checking...", "" })));
        eq("empty", "Not running (no status file)", join(UiLogic.statusLines("", 100)));
        eq("null", "Not running (no status file)", join(UiLogic.statusLines(null, 100)));
        eq("ok", "State: ok|Last contact 12 s ago", join(UiLogic.statusLines("state=ok\nlast_contact=88\nlast_error=\n", 100)));
        eq("error", "State: runner rejected|Last contact 0 s ago|Error: HTTP 401",
            join(UiLogic.statusLines("state=runner rejected\r\nlast_contact=100\r\nlast_error=HTTP 401\r\n", 100)));
        eq("clock skew", "State: ok|Last contact 0 s ago", join(UiLogic.statusLines("state=ok\nlast_contact=500\n", 100)));
        eq("stale", "State: ok|Last contact 181 s ago (STALE: agent may be stuck)", join(UiLogic.statusLines("state=ok\nlast_contact=10\n", 191)));
        eq("no contact", "State: starting|No contact yet", join(UiLogic.statusLines("state=starting\nlast_contact=abc\n", 100)));
        eq("no state", "State: unknown|No contact yet", join(UiLogic.statusLines("foo=bar\n", 100)));
        eq("lines", "a|b", join(UiLogic.lines("a\n\n  b \r\n")));
        eq("clip", "abcdefg...", UiLogic.clip("abcdefghijklmnop", 10));
        eq("clip short", "abc", UiLogic.clip("abc", 10));
        String err = "unauthorized (check token) while talking to the runner at http://192.168.178.20:8123/api/panel_control/kitchen";
        String[] msg = UiLogic.afterRestart(UiLogic.statusLines("state=rejected\nlast_contact=99\nlast_error=" + err + "\n", 100),
            new String[] { "Panel Control stopped", "Panel Control started: rejected" }, 6, 64);
        if (msg.length > 6) throw new RuntimeException("FAIL too many rows");
        eq("error visible", "Error: " + err, join(msg, 2, 4).replaceAll("\\|  ", ""));
        eq("empty done", "Done", join(UiLogic.afterRestart(new String[0], new String[0], 6, 64)));
        eq("run ok", "a|b", join(UiLogic.runResult(new String[] { "a", "b" }, false, 20)));
        eq("run timeout", "a|Timed out after 20 s", join(UiLogic.runResult(new String[] { "a" }, true, 20)));
        eq("config view", "url=http://h|token=t", join(UiLogic.configView("# c\nurl=http://h\n\ntoken=t\n", 64)));
        eq("config empty", "Config file is empty", join(UiLogic.configView("# only\n", 64)));
        StringBuffer tk = new StringBuffer();
        for (int i = 0; i < 180; i++) tk.append((char) ('a' + i % 26));
        String[] cv = UiLogic.configView("url=http://h\ntoken=" + tk + "\ndevice_name=k\nsend_serial=0\n", UiLogic.CONFIG_WIDTH);
        if (cv.length > UiLogic.CONFIG_ROWS) throw new RuntimeException("FAIL config view too tall: " + cv.length);
        String all = "";
        for (int i = 0; i < cv.length; i++) { if (cv[i].length() > UiLogic.CONFIG_WIDTH) throw new RuntimeException("FAIL wide row"); all += cv[i]; }
        if (all.indexOf("token=" + tk + "device_name=k") < 0) throw new RuntimeException("FAIL token not fully visible");
        String u = "http://192.168.1.10:8123/api/panel_control/kitchen";
        eq("split", "http://192.168.1.10:8123|/api/panel_control/kitchen", join(UiLogic.splitUrl(u)));
        eq("round trip", u, UiLogic.joinUrl(UiLogic.splitUrl(u)[0], UiLogic.splitUrl(u)[1]));
        eq("split no path", "http://h:8123|", join(UiLogic.splitUrl("http://h:8123")));
        eq("split https", "https://ha.example.org|/api/panel_control/k", join(UiLogic.splitUrl("https://ha.example.org/api/panel_control/k")));
        eq("split ipv6", "http://[::1]:8123|/api/x", join(UiLogic.splitUrl("http://[::1]:8123/api/x")));
        eq("split empty", "|", join(UiLogic.splitUrl("")));
        eq("join no path", "http://h:8123", UiLogic.joinUrl("http://h:8123", ""));
        eq("join trailing slash", "http://h:8123/api/x", UiLogic.joinUrl("http://h:8123//", "/api/x"));
        eq("join missing slash", "http://h:8123/api/x", UiLogic.joinUrl("http://h:8123", "api/x"));
        eq("join ipv6", "http://[::1]:8123/api/x", UiLogic.joinUrl("http://[::1]:8123/", "api/x"));
        if (UiLogic.urlProblem("http://h:8123/", "/api/panel_control/k") != null) throw new RuntimeException("FAIL urlProblem ok case");
        if (UiLogic.urlProblem("http://h:8123/api/panel_control/k", "") == null) throw new RuntimeException("FAIL urlProblem path in base");
        if (UiLogic.urlProblem("http://h:8123", UiLogic.DEFAULT_PATH) == null) throw new RuntimeException("FAIL urlProblem no device id");
        if (UiLogic.urlProblem("http://h:8123", "api/panel_control/") == null) throw new RuntimeException("FAIL urlProblem no device id, no slash");
        Config c = new Config();
        if (!UiLogic.startOnSettings(c)) throw new RuntimeException("FAIL empty config opens main");
        c.setUrl("http://h:8123/x");
        c.setToken("t");
        if (UiLogic.startOnSettings(c)) throw new RuntimeException("FAIL valid config opens settings");
        if (!UiLogic.startOnSettings(Config.load(new File("/nonexistent/config")))) throw new RuntimeException("FAIL missing file opens main");
        System.out.println("UiLogicCheck ok");
    }
}
