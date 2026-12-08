package panelcontrol;

import java.io.*;
import java.util.Vector;

/** Reader/writer for the device config file, see contract/config-file.md. Java 1.4 source. */
public class Config {
    private String url = "", token = "", deviceName = "";
    private boolean sendSerial = false;

    public String getUrl() { return url; }
    public String getToken() { return token; }
    public String getDeviceName() { return deviceName; }
    public boolean getSendSerial() { return sendSerial; }
    public void setUrl(String v) { url = clean(v); }
    public void setToken(String v) { token = clean(v); }
    public void setDeviceName(String v) { deviceName = clean(v); }
    public void setSendSerial(boolean v) { sendSerial = v; }

    // a value is one line; CR/LF would corrupt the file
    private static String clean(String v) {
        if (v == null) return "";
        StringBuffer b = new StringBuffer();
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c != '\r' && c != '\n') b.append(c);
        }
        return b.toString();
    }

    private static boolean ws(char c) { return c == ' ' || c == '\t' || c == '\u000b' || c == '\f'; }

    private static String trim(String s) {
        int a = 0, b = s.length();
        while (a < b && ws(s.charAt(a))) a++;
        while (b > a && ws(s.charAt(b - 1))) b--;
        return s.substring(a, b);
    }

    /** Key of a config line, or null for comments, empty lines and lines without '='. */
    private static String keyOf(String line) {
        String t = trim(line);
        if (t.length() == 0 || t.charAt(0) == '#') return null;
        int eq = t.indexOf('=');
        return eq < 0 ? null : trim(t.substring(0, eq));
    }

    private static String valueOf(String line) {
        String t = trim(line);
        String v = trim(t.substring(t.indexOf('=') + 1));
        if (v.length() >= 2 && v.charAt(0) == '"' && v.charAt(v.length() - 1) == '"') v = v.substring(1, v.length() - 1);
        return v;
    }

    /** Lines of the file (BOM and CR removed); empty when the file is missing. */
    private static Vector readLines(File f) throws IOException {
        Vector lines = new Vector();
        if (!f.exists()) return lines;
        InputStream in = new FileInputStream(f);
        StringBuffer sb = new StringBuffer();
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            sb.append(new String(bo.toByteArray(), "UTF-8"));
        } finally { in.close(); }
        if (sb.length() > 0 && sb.charAt(0) == '﻿') sb.deleteCharAt(0);
        String all = sb.toString();
        StringBuffer cur = new StringBuffer();
        for (int i = 0; i < all.length(); i++) {
            char c = all.charAt(i);
            if (c == '\r') continue;
            if (c == '\n') { lines.addElement(cur.toString()); cur.setLength(0); } else cur.append(c);
        }
        if (cur.length() > 0) lines.addElement(cur.toString());
        return lines;
    }

    /** Missing or unreadable file gives an empty Config. */
    public static Config load(File f) {
        Config c = new Config();
        Vector lines;
        try { lines = readLines(f); } catch (IOException e) { return c; }
        for (int i = 0; i < lines.size(); i++) {
            String line = (String) lines.elementAt(i);
            String k = keyOf(line);
            if (k == null) continue;
            String v = valueOf(line);
            if (k.equals("url")) c.url = v;
            else if (k.equals("token")) c.token = v;
            else if (k.equals("device_name")) c.deviceName = v;
            else if (k.equals("send_serial") && v.equals("1")) c.sendSerial = true; // sticky, like load_config
        }
        c.url = baseUrl(c.url);
        return c;
    }

    /** Trailing '/' removed, then a v1 suffix /api/panel_control/<x> stripped (config-file.md rule 6). */
    static String baseUrl(String u) {
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        int last = u.lastIndexOf('/');
        String suffix = "/api/panel_control";
        if (last >= suffix.length() && u.substring(0, last).endsWith(suffix)) u = u.substring(0, last - suffix.length());
        return u;
    }

    /** null when valid, else the reason (same rules as load_config). */
    public String validate() {
        String u = baseUrl(url);
        boolean ok = (u.startsWith("http://") && u.length() > 7) || (u.startsWith("https://") && u.length() > 8);
        if (!ok) return "URL must start with http:// or https://";
        if (token.length() == 0) return "Token must not be empty";
        return null;
    }

    // keep the value readable back: quote when trim or quote stripping would change it
    private static String enc(String v) {
        boolean q = v.length() > 0 && (ws(v.charAt(0)) || ws(v.charAt(v.length() - 1)))
            || v.length() >= 2 && v.charAt(0) == '"' && v.charAt(v.length() - 1) == '"';
        return q ? "\"" + v + "\"" : v;
    }

    /** Rewrites the known keys in place (all occurrences, so the result is unambiguous), keeps every other line, appends missing keys. */
    public void save(File f) throws IOException {
        String[] keys = { "url", "token", "device_name", "send_serial" };
        String[] vals = { enc(url), enc(token), enc(deviceName), sendSerial ? "1" : "0" };
        Vector lines = readLines(f);
        boolean[] seen = new boolean[keys.length];
        for (int i = 0; i < lines.size(); i++) {
            String k = keyOf((String) lines.elementAt(i));
            for (int j = 0; k != null && j < keys.length; j++) {
                if (k.equals(keys[j])) { lines.setElementAt(keys[j] + "=" + vals[j], i); seen[j] = true; }
            }
        }
        for (int j = 0; j < keys.length; j++) if (!seen[j]) lines.addElement(keys[j] + "=" + vals[j]);
        StringBuffer out = new StringBuffer();
        for (int i = 0; i < lines.size(); i++) out.append((String) lines.elementAt(i)).append('\n');

        File dir = f.getAbsoluteFile().getParentFile();
        File tmp = File.createTempFile("config", ".tmp", dir);
        boolean done = false;
        try {
            OutputStream os = new FileOutputStream(tmp);
            try { os.write(out.toString().getBytes("UTF-8")); os.flush(); } finally { os.close(); }
            if (!tmp.renameTo(f)) throw new IOException("cannot rename to " + f);
            done = true;
        } finally { if (!done) tmp.delete(); }
    }
}
