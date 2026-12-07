package panelcontrol;

import java.io.*;

/** Self-check for Config, run by "sh build.sh test": java panelcontrol.ConfigCheck <config-fixtures dir>. Not part of the jar. */
public class ConfigCheck {
    static int checks = 0;

    static void eq(String what, String exp, String act) {
        checks++;
        if (exp == null ? act != null : !exp.equals(act)) throw new RuntimeException("FAIL " + what + ": expected [" + exp + "] got [" + act + "]");
    }

    static void ok(String what, boolean c) { checks++; if (!c) throw new RuntimeException("FAIL " + what); }

    static String read(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    static String describe(Config c) {
        if (c.validate() != null) return "invalid";
        return "url=" + c.getUrl() + "\ntoken=" + c.getToken() + "\ndevice_name=" + c.getDeviceName() + "\nsend_serial=" + (c.getSendSerial() ? "1" : "0");
    }

    static void write(File f, String s) throws IOException {
        OutputStream o = new FileOutputStream(f);
        o.write(s.getBytes("UTF-8"));
        o.close();
    }

    static Config valid() {
        Config c = new Config();
        c.setUrl("http://h/x"); c.setToken("t");
        return c;
    }

    public static void main(String[] args) throws Exception {
        File fixDir = new File(args[0]);
        File[] all = fixDir.listFiles();
        int fixtures = 0;
        for (int i = 0; i < all.length; i++) {
            String n = all[i].getName();
            if (!n.endsWith(".conf")) continue;
            String base = n.substring(0, n.length() - 5);
            String exp = read(new File(fixDir, base + ".expected"));
            if (exp.endsWith("\n")) exp = exp.substring(0, exp.length() - 1);
            eq("fixture " + base, exp, describe(Config.load(all[i])));
            fixtures++;
        }
        ok("fixtures found", fixtures > 0);

        File dir = File.createTempFile("cfgcheck", "");
        dir.delete(); dir.mkdir();
        File f = new File(dir, "config");

        // missing file: empty config, no exception
        Config m = Config.load(f);
        eq("missing url", "", m.getUrl());
        ok("missing invalid", m.validate() != null);

        // special characters round-trip
        String[] tokens = { "a=b==c", "q\"uote", "#hash", "sp ace", " lead and trail ", "\"wrapped\"", "\"", "ümlaut€" };
        for (int i = 0; i < tokens.length; i++) {
            Config c = valid();
            c.setToken(tokens[i]); c.setDeviceName(tokens[i]); c.setSendSerial(true);
            c.save(f);
            Config r = Config.load(f);
            eq("roundtrip token " + i, tokens[i], r.getToken());
            eq("roundtrip name " + i, tokens[i], r.getDeviceName());
            ok("roundtrip serial " + i, r.getSendSerial());
            eq("roundtrip valid " + i, null, r.validate());
        }
        // CR/LF cannot be stored in a one-line value
        Config nl = valid(); nl.setToken("a\r\nb");
        eq("newline stripped", "ab", nl.getToken());

        // comment, unknown key and other line preservation; keys edited in place; missing keys created
        write(f, "﻿# my config\r\nfoo = bar\r\nurl=http://old\r\n\r\njunk line\r\ntoken=old\r\n# trailing\r\n");
        Config c = Config.load(f);
        c.setUrl("http://new/"); c.setToken("n=1");
        c.save(f);
        eq("preserve", "# my config\nfoo = bar\nurl=http://new/\n\njunk line\ntoken=n=1\n# trailing\ndevice_name=\nsend_serial=0\n", read(f));
        eq("trailing slash on load", "http://new", Config.load(f).getUrl());
        ok("no temp files left", dir.listFiles().length == 1);

        // serial off really turns it off, even with duplicates
        write(f, "url=http://h\ntoken=t\nsend_serial=1\nsend_serial=1\n");
        Config s = Config.load(f); s.setSendSerial(false); s.save(f);
        ok("serial off", !Config.load(f).getSendSerial());

        // validate
        Config v = new Config();
        ok("empty invalid", v.validate() != null);
        v.setUrl("http://"); v.setToken("t"); ok("scheme only invalid", v.validate() != null);
        v.setUrl("ftp://x"); ok("ftp invalid", v.validate() != null);
        v.setUrl("https://x/"); ok("https ok", v.validate() == null);
        v.setToken(""); ok("empty token invalid", v.validate() != null);

        // unwritable target: IOException, old file untouched (skipped when running as root, which ignores modes)
        write(f, "url=http://keep\ntoken=keep\n");
        String before = read(f);
        dir.setReadOnly();
        File probe = new File(dir, "probe");
        boolean canWrite;
        try { canWrite = probe.createNewFile(); probe.delete(); } catch (IOException e) { canWrite = false; }
        if (!canWrite) {
            boolean threw = false;
            try { valid().save(f); } catch (IOException e) { threw = true; }
            ok("unwritable throws IOException", threw);
            eq("old file untouched", before, read(f));
        } else System.out.println("note: directory stays writable (root?), unwritable case skipped");
        // cleanup (dir may be read-only)
        try { Runtime.getRuntime().exec(new String[] { "chmod", "-R", "u+rwx", dir.getPath() }).waitFor(); } catch (Exception e) { }
        File[] rest = dir.listFiles();
        for (int i = 0; i < rest.length; i++) rest[i].delete();
        dir.delete();
        System.out.println("ConfigCheck: " + checks + " checks, " + fixtures + " fixtures OK");
    }
}
