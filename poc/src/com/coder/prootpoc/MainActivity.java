package com.coder.prootpoc;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

/**
 * Small proof of concept: ship Termux proot + loader as lib*.so in nativeLibraryDir,
 * extract Alpine minirootfs into app private storage, run programs under proot and
 * install a package with apk add. targetSdkVersion 30.
 */
public class MainActivity extends Activity {

    static final String TAG = "ProotPoc";
    static final String ALPINE_URL =
            "https://dl-cdn.alpinelinux.org/alpine/v3.25/releases/aarch64/alpine-minirootfs-3.25.1-aarch64.tar.gz";
    static final String ALPINE_SHA =
            "ec3045bc27d4fdb0a6f4405f7f8a71058477832225c03f853f062e949d442964";
    static final String ALPINE_NAME = "alpine-minirootfs-3.25.1-aarch64.tar.gz";

    static final StringBuffer LOG = new StringBuffer();
    static volatile boolean RUNNING = false;

    Handler ui = new Handler(Looper.getMainLooper());
    TextView logView;
    TextView statusView;
    ScrollView scroll;
    Button runBtn;
    Button copyBtn;

    File baseDir, rootfsDir, archiveFile, tmpDir, l2sDir;
    String nativeLibDir;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        baseDir = new File(getFilesDir(), "poc");
        rootfsDir = new File(baseDir, "rootfs");
        archiveFile = new File(baseDir, ALPINE_NAME);
        tmpDir = new File(baseDir, "proot-tmp");
        l2sDir = new File(baseDir, "l2s");
        nativeLibDir = getApplicationInfo().nativeLibraryDir;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF121212);
        int p = dp(16);
        root.setPadding(p, dp(24), p, p);

        TextView title = new TextView(this);
        title.setText("Coder Linux PoC");
        title.setTextColor(0xFFF1F0EA);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        statusView = new TextView(this);
        statusView.setText("targetSdk " + getApplicationInfo().targetSdkVersion
                + " | Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")");
        statusView.setTextColor(0xFF98978F);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusView.setPadding(0, dp(4), 0, dp(10));
        root.addView(statusView);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        runBtn = new Button(this);
        runBtn.setText("Run full test");
        runBtn.setAllCaps(false);
        runBtn.setTextColor(0xFF000000);
        runBtn.setBackground(round(0xFF3EE6B0, 10));
        runBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startTest();
            }
        });
        row.addView(runBtn, new LinearLayout.LayoutParams(0, dp(48), 1f));

        copyBtn = new Button(this);
        copyBtn.setText("Copy log");
        copyBtn.setAllCaps(false);
        copyBtn.setTextColor(0xFFF1F0EA);
        copyBtn.setBackground(round(0xFF262626, 10));
        copyBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                copyLog();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        clp.leftMargin = dp(8);
        row.addView(copyBtn, clp);
        root.addView(row);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        logView = new TextView(this);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextColor(0xFFD8D6CE);
        logView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        logView.setTextIsSelectable(true);
        logView.setPadding(dp(10), dp(10), dp(10), dp(10));
        logView.setBackground(round(0xFF1B1B1B, 10));
        scroll.addView(logView, new ScrollView.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        slp.topMargin = dp(12);
        root.addView(scroll, slp);

        setContentView(root);
        logView.setText(LOG.toString());
        scrollToBottom();
    }

    int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    void scrollToBottom() {
        scroll.post(new Runnable() {
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    // ---------------------------------------------------------------- logging

    void append(final String s) {
        synchronized (LOG) {
            LOG.append(s);
            if (LOG.length() > 300000) {
                LOG.delete(0, LOG.length() - 250000);
            }
        }
        ui.post(new Runnable() {
            public void run() {
                logView.append(s);
                scrollToBottom();
            }
        });
    }

    void line(String s) {
        append(s + "\n");
        Log.i(TAG, s);
    }

    void clearLog() {
        synchronized (LOG) {
            LOG.setLength(0);
        }
        ui.post(new Runnable() {
            public void run() {
                logView.setText("");
            }
        });
    }

    void copyLog() {
        String all;
        synchronized (LOG) {
            all = LOG.toString();
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("ProotPoc log", all));
        Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show();
    }

    void setStatus(final String s) {
        ui.post(new Runnable() {
            public void run() {
                statusView.setText(s);
            }
        });
    }

    // ------------------------------------------------------------------- test

    void startTest() {
        if (RUNNING) {
            Toast.makeText(this, "Test is already running", Toast.LENGTH_SHORT).show();
            return;
        }
        RUNNING = true;
        clearLog();
        ui.post(new Runnable() {
            public void run() {
                runBtn.setEnabled(false);
                runBtn.setText("Running...");
            }
        });
        Thread t = new Thread(new Runnable() {
            public void run() {
                String result = "FAIL";
                try {
                    result = runAll();
                } catch (Throwable e) {
                    line("EXCEPTION: " + e);
                    for (StackTraceElement el : e.getStackTrace()) {
                        line("  at " + el);
                    }
                }
                final String res = result;
                RUNNING = false;
                line("==== RESULT: " + res + " ====");
                Log.i(TAG, "RESULT " + res);
                ui.post(new Runnable() {
                    public void run() {
                        runBtn.setEnabled(true);
                        runBtn.setText("Run full test");
                        setStatus("Finished: " + res + " | targetSdk "
                                + getApplicationInfo().targetSdkVersion);
                    }
                });
            }
        }, "poc-test");
        t.start();
    }

    void info(String s) {
        setStatus(s);
        line("### " + s);
    }

    String runAll() throws Exception {
        line("=== Coder proot PoC ===");
        line("manufacturer=" + Build.MANUFACTURER + " model=" + Build.MODEL);
        line("android=" + Build.VERSION.RELEASE + " sdk=" + Build.VERSION.SDK_INT
                + " abis=" + join(Build.SUPPORTED_ABIS));
        line("targetSdk=" + getApplicationInfo().targetSdkVersion
                + " minSdk=" + getApplicationInfo().minSdkVersion
                + " extractNativeLibs=" + ((getApplicationInfo().flags & 0x10000000) != 0));
        line("nativeLibraryDir=" + nativeLibDir);
        line("filesDir=" + getFilesDir().getAbsolutePath());
        line("dataDir writable=" + getFilesDir().canWrite());
        File nld = new File(nativeLibDir);
        File[] libs = nld.listFiles();
        if (libs != null) {
            List<String> names = new ArrayList<String>();
            for (File f : libs) {
                names.add(f.getName() + "(" + f.length() + ",x=" + f.canExecute() + ")");
            }
            Collections.sort(names);
            line("libs=" + names);
        }
        for (String need : new String[]{"libproot.so", "libproot_loader.so",
                "libtalloc.so", "libandroid-shmem.so"}) {
            File f = new File(nld, need);
            if (!f.exists()) {
                line("MISSING native lib: " + need);
                return "FAIL (missing " + need + ")";
            }
        }
        baseDir.mkdirs();
        tmpDir.mkdirs();
        l2sDir.mkdirs();

        // 1. Alpine archive: download + verify sha256
        info("Step 1/5: Alpine minirootfs download + SHA-256");
        if (!archiveFile.exists()) {
            File part = new File(baseDir, ALPINE_NAME + ".part");
            URL url = new URL(ALPINE_URL);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setInstanceFollowRedirects(true);
            conn.connect();
            int code = conn.getResponseCode();
            long total = conn.getContentLengthLong();
            line("HTTP " + code + " length=" + total);
            if (code != 200) {
                return "FAIL (download HTTP " + code + ")";
            }
            InputStream in = conn.getInputStream();
            OutputStream out = new FileOutputStream(part);
            byte[] buf = new byte[16384];
            long done = 0;
            int lastPct = -1;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (total > 0) {
                    int pct = (int) (done * 100 / total);
                    if (pct / 10 != lastPct / 10) {
                        lastPct = pct;
                        String m = "download " + pct + "% (" + (done / 1024) + "/" + (total / 1024) + " KB)";
                        setStatus(m);
                        Log.i(TAG, m);
                    }
                }
            }
            out.close();
            in.close();
            if (!part.renameTo(archiveFile)) {
                return "FAIL (cannot rename download)";
            }
            line("downloaded bytes=" + done);
        } else {
            line("archive already present bytes=" + archiveFile.length());
        }
        String sha = sha256(archiveFile);
        line("sha256=" + sha);
        if (!ALPINE_SHA.equalsIgnoreCase(sha)) {
            line("expected=" + ALPINE_SHA);
            archiveFile.delete();
            return "FAIL (SHA-256 mismatch)";
        }
        line("SHA-256 OK");

        // 2. Extract
        info("Step 2/5: extract Alpine rootfs");
        File ok = new File(rootfsDir, ".extracted_ok");
        if (!ok.exists()) {
            deleteTree(rootfsDir);
            rootfsDir.mkdirs();
            final int[] count = {0};
            extractTarGz(archiveFile, rootfsDir, count);
            line("extracted entries=" + count[0]);
            new File(rootfsDir, "etc").mkdirs();
            ok.createNewFile();
        } else {
            line("rootfs already extracted");
        }
        writeResolvConf();

        // 3. proot smoke test
        info("Step 3/5: proot: Alpine shell + uname + id");
        Res r1 = runProot("echo PROOT_OK; cat /etc/alpine-release; uname -m; id", 60);
        line("exit=" + r1.code + " timedOut=" + r1.timedOut);
        boolean ok1 = r1.code == 0 && r1.output.contains("PROOT_OK");
        if (!ok1) {
            return "FAIL (proot smoke test, exit " + r1.code + ")";
        }

        // 4. apk add python3
        info("Step 4/5: apk add python3");
        Res r2 = runProot("apk add python3", 300);
        line("exit=" + r2.code + " timedOut=" + r2.timedOut);
        if (r2.code != 0) {
            return "FAIL (apk add python3, exit " + r2.code + ")";
        }

        // 5. run installed program
        info("Step 5/5: python3 --version");
        Res r3 = runProot("python3 --version; echo EXIT=$?", 60);
        line("exit=" + r3.code + " timedOut=" + r3.timedOut);
        if (r3.code != 0 || !r3.output.contains("Python 3")) {
            return "FAIL (python3 --version, exit " + r3.code + ")";
        }
        return "PASS";
    }

    void writeResolvConf() throws IOException {
        File etc = new File(rootfsDir, "etc");
        etc.mkdirs();
        File f = new File(etc, "resolv.conf");
        FileOutputStream o = new FileOutputStream(f);
        o.write("nameserver 1.1.1.1\nnameserver 8.8.8.8\n".getBytes(StandardCharsets.UTF_8));
        o.close();
        line("wrote /etc/resolv.conf");
    }

    String join(String[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(a[i]);
        }
        return sb.toString();
    }

    String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(f);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) {
            md.update(buf, 0, n);
        }
        in.close();
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : d) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------- proot run

    static class Res {
        int code;
        boolean timedOut;
        String output;
    }

    Res runProot(String shellCmd, int timeoutSec) throws Exception {
        List<String> cmd = new ArrayList<String>();
        cmd.add(new File(nativeLibDir, "libproot.so").getAbsolutePath());
        cmd.add("-r");
        cmd.add(rootfsDir.getAbsolutePath());
        cmd.add("-0");
        cmd.add("--link2symlink");
        cmd.add("--kill-on-exit");
        cmd.add("-b");
        cmd.add("/dev");
        cmd.add("-b");
        cmd.add("/proc");
        cmd.add("-b");
        cmd.add("/sys");
        cmd.add("-w");
        cmd.add("/root");
        cmd.add("/usr/bin/env");
        cmd.add("-i");
        cmd.add("HOME=/root");
        cmd.add("PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin");
        cmd.add("TERM=dumb");
        cmd.add("LANG=C.UTF-8");
        cmd.add("LD_LIBRARY_PATH=" + nativeLibDir);
        cmd.add("PROOT_LOADER=" + new File(nativeLibDir, "libproot_loader.so").getAbsolutePath());
        cmd.add("PROOT_TMP_DIR=" + tmpDir.getAbsolutePath());
        cmd.add("/bin/sh");
        cmd.add("-c");
        cmd.add(shellCmd);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(baseDir);
        pb.redirectErrorStream(true);
        Map<String, String> env = pb.environment();
        env.remove("LD_PRELOAD");
        env.put("PROOT_TMP_DIR", tmpDir.getAbsolutePath());
        env.put("PROOT_LOADER", new File(nativeLibDir, "libproot_loader.so").getAbsolutePath());
        env.put("PROOT_L2S_DIR", l2sDir.getAbsolutePath());
        env.put("LD_LIBRARY_PATH", nativeLibDir);
        line("$ " + shellCmd);
        final Res res = new Res();
        final StringBuffer out = new StringBuffer();
        final Process proc;
        try {
            proc = pb.start();
        } catch (Throwable e) {
            line("START FAILED: " + e);
            res.code = -999;
            res.output = "";
            return res;
        }
        Thread reader = new Thread(new Runnable() {
            public void run() {
                try {
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8));
                    String l;
                    while ((l = br.readLine()) != null) {
                        out.append(l).append('\n');
                        if (out.length() > 200000) {
                            out.delete(0, 100000);
                        }
                        append("  " + l + "\n");
                        Log.i(TAG, "out: " + l);
                    }
                } catch (Throwable e) {
                    line("reader error: " + e);
                }
            }
        }, "poc-out");
        reader.start();
        boolean finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS);
        if (!finished) {
            res.timedOut = true;
            line("TIMEOUT after " + timeoutSec + "s, stopping proot");
            // SIGQUIT makes proot kill every guest process, then exit.
            try {
                android.os.Process.sendSignal((int) proc.pid(), 3);
            } catch (Throwable ignored) {
            }
            if (!proc.waitFor(4, TimeUnit.SECONDS)) {
                killTree(proc.pid());
                proc.destroyForcibly();
                proc.waitFor(3, TimeUnit.SECONDS);
            }
            res.code = -1;
        } else {
            res.code = proc.exitValue();
        }
        reader.join(3000);
        res.output = out.toString();
        return res;
    }

    void killTree(long rootPid) {
        try {
            Map<Long, List<Long>> children = new HashMap<Long, List<Long>>();
            File proc = new File("/proc");
            File[] dirs = proc.listFiles();
            if (dirs != null) {
                for (File d : dirs) {
                    if (!d.isDirectory()) {
                        continue;
                    }
                    long pid;
                    try {
                        pid = Long.parseLong(d.getName());
                    } catch (Exception e) {
                        continue;
                    }
                    try {
                        byte[] b = Files.readAllBytes(new File(d, "stat").toPath());
                        String s = new String(b, StandardCharsets.US_ASCII);
                        int close = s.lastIndexOf(')');
                        if (close < 0) {
                            continue;
                        }
                        String[] rest = s.substring(close + 2).split(" ");
                        long ppid = Long.parseLong(rest[1]);
                        List<Long> list = children.get(ppid);
                        if (list == null) {
                            list = new ArrayList<Long>();
                            children.put(ppid, list);
                        }
                        list.add(pid);
                    } catch (Throwable ignored) {
                    }
                }
            }
            List<Long> all = new ArrayList<Long>();
            collect(rootPid, children, all);
            for (Long pid : all) {
                try {
                    android.os.Process.sendSignal(pid.intValue(), 9);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable e) {
            line("killTree error: " + e);
        }
    }

    void collect(long pid, Map<Long, List<Long>> map, List<Long> out) {
        List<Long> c = map.get(pid);
        if (c != null) {
            for (Long k : c) {
                collect(k.longValue(), map, out);
            }
        }
        out.add(pid);
    }

    // ------------------------------------------------------- tar.gz extraction

    static String cstr(byte[] b, int off, int len) {
        int end = off;
        while (end < off + len && b[end] != 0) {
            end++;
        }
        return new String(b, off, end - off, StandardCharsets.UTF_8);
    }

    static long parseNum(byte[] b, int off, int len) {
        if ((b[off] & 0x80) != 0) {
            long v = 0;
            for (int i = 1; i < len; i++) {
                v = (v << 8) | (b[off + i] & 0xff);
            }
            return v;
        }
        String s = cstr(b, off, len).trim();
        if (s.length() == 0) {
            return 0;
        }
        try {
            return Long.parseLong(s, 8);
        } catch (Exception e) {
            return 0;
        }
    }

    static Map<String, String> parsePax(byte[] data) {
        Map<String, String> m = new HashMap<String, String>();
        int i = 0;
        while (i < data.length) {
            int sp = i;
            while (sp < data.length && data[sp] != ' ') {
                sp++;
            }
            if (sp >= data.length) {
                break;
            }
            int recLen;
            try {
                recLen = Integer.parseInt(new String(data, i, sp - i, StandardCharsets.US_ASCII));
            } catch (Exception e) {
                break;
            }
            if (recLen <= 0) {
                break;
            }
            int end = Math.min(data.length, i + recLen);
            String rec = new String(data, sp + 1, Math.max(0, end - sp - 2), StandardCharsets.UTF_8);
            int eq = rec.indexOf('=');
            if (eq > 0) {
                m.put(rec.substring(0, eq), rec.substring(eq + 1));
            }
            i += recLen;
        }
        return m;
    }

    static void chmod(File f, int mode) {
        try {
            Os.chmod(f.getAbsolutePath(), mode);
        } catch (Throwable ignored) {
        }
    }

    void extractTarGz(File archive, File dest, int[] counter) throws IOException {
        InputStream raw = new FileInputStream(archive);
        GZIPInputStream gz = new GZIPInputStream(new BufferedInputStream(raw, 65536));
        byte[] hdr = new byte[512];
        String paxPath = null;
        String paxLink = null;
        int entries = 0;
        while (true) {
            if (!readFully(gz, hdr, 512)) {
                break;
            }
            boolean zero = true;
            for (int i = 0; i < 512; i++) {
                if (hdr[i] != 0) {
                    zero = false;
                    break;
                }
            }
            if (zero) {
                break;
            }
            String name = cstr(hdr, 0, 100);
            int mode = (int) parseNum(hdr, 100, 8);
            long size = parseNum(hdr, 124, 12);
            char type = (char) (hdr[156] & 0xff);
            String link = cstr(hdr, 157, 100);
            String prefix = cstr(hdr, 345, 155);
            if (prefix.length() > 0) {
                name = prefix + "/" + name;
            }
            if (type == 'x' || type == 'g' || type == 'L' || type == 'K') {
                byte[] data = readData(gz, size);
                if (type == 'x' || type == 'g') {
                    Map<String, String> pax = parsePax(data);
                    if (pax.containsKey("path")) {
                        paxPath = pax.get("path");
                    }
                    if (pax.containsKey("linkpath")) {
                        paxLink = pax.get("linkpath");
                    }
                } else if (type == 'L') {
                    paxPath = new String(data, StandardCharsets.UTF_8).trim();
                } else {
                    paxLink = new String(data, StandardCharsets.UTF_8).trim();
                }
                continue;
            }
            if (paxPath != null) {
                name = paxPath;
                paxPath = null;
            }
            if (paxLink != null) {
                link = paxLink;
                paxLink = null;
            }
            entries++;
            if ((entries % 500) == 0) {
                final String m = "extracting " + entries + " entries (" + name + ")";
                setStatus(m);
                Log.i(TAG, m);
            }
            String rel = name;
            while (rel.startsWith("/")) {
                rel = rel.substring(1);
            }
            while (rel.startsWith("./")) {
                rel = rel.substring(2);
            }
            if (rel.length() == 0 || rel.equals(".")) {
                skip(gz, size);
                continue;
            }
            File target = safeChild(dest, rel);
            if (target == null) {
                line("skip unsafe path: " + name);
                skip(gz, size);
                continue;
            }
            if (type == '5') {
                target.mkdirs();
                chmod(target, 0755);
                skip(gz, size);
            } else if (type == '0' || type == 0) {
                File parent = target.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                target.delete();
                OutputStream out = new FileOutputStream(target);
                copyN(gz, out, size);
                out.close();
                chmod(target, (mode & 0111) != 0 ? 0755 : 0644);
            } else if (type == '2') {
                File parent = target.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                target.delete();
                try {
                    Path lp = target.toPath();
                    Files.createSymbolicLink(lp, lp.getFileSystem().getPath(link));
                } catch (Throwable e) {
                    line("symlink failed " + name + " -> " + link + ": " + e);
                }
                skip(gz, size);
            } else if (type == '1') {
                String lrel = link;
                while (lrel.startsWith("/")) {
                    lrel = lrel.substring(1);
                }
                File srcFile = safeChild(dest, lrel);
                File parent = target.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                target.delete();
                if (srcFile != null && srcFile.exists()) {
                    try {
                        Files.createLink(target.toPath(), srcFile.toPath());
                    } catch (Throwable e) {
                        copyFile(srcFile, target);
                    }
                }
                skip(gz, size);
            } else {
                skip(gz, size);
            }
        }
        gz.close();
        counter[0] = entries;
    }

    File safeChild(File root, String rel) throws IOException {
        File f = new File(root, rel);
        String rp = root.getCanonicalPath();
        String cp = f.getCanonicalPath();
        if (!cp.startsWith(rp + File.separator) && !cp.equals(rp)) {
            return null;
        }
        return f;
    }

    static boolean readFully(InputStream in, byte[] b, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = in.read(b, off, len - off);
            if (n < 0) {
                return false;
            }
            off += n;
        }
        return true;
    }

    static byte[] readData(InputStream in, long size) throws IOException {
        if (size > 1048576) {
            skip(in, size);
            return new byte[0];
        }
        byte[] data = new byte[(int) size];
        readFully(in, data, data.length);
        skip(in, padding(size));
        return data;
    }

    static void skip(InputStream in, long size) throws IOException {
        skipRaw(in, size + padding(size));
    }

    static void skipRaw(InputStream in, long len) throws IOException {
        long remaining = len;
        byte[] buf = new byte[4096];
        while (remaining > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, remaining));
            if (n < 0) {
                break;
            }
            remaining -= n;
        }
    }

    static long padding(long size) {
        long rem = size % 512;
        return rem == 0 ? 0 : 512 - rem;
    }

    static void copyN(InputStream in, OutputStream out, long size) throws IOException {
        byte[] buf = new byte[16384];
        long remaining = size;
        while (remaining > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, remaining));
            if (n < 0) {
                break;
            }
            out.write(buf, 0, n);
            remaining -= n;
        }
        skipRaw(in, padding(size));
    }

    static void copyFile(File src, File dst) {
        try {
            InputStream in = new FileInputStream(src);
            OutputStream out = new FileOutputStream(dst);
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) {
                out.write(b, 0, n);
            }
            in.close();
            out.close();
        } catch (Throwable ignored) {
        }
    }

    static void deleteTree(File f) {
        if (f == null || !f.exists()) {
            return;
        }
        if (f.isDirectory() && !Files.isSymbolicLink(f.toPath())) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) {
                    deleteTree(k);
                }
            }
        }
        f.delete();
    }
}
