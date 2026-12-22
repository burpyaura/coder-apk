package com.aissistant.app;

import android.content.Context;
import android.system.Os;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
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
 * In-app Alpine Linux environment for Coder Mode.
 * Ships Termux proot + loader as lib*.so in nativeLibraryDir, extracts the official
 * Alpine aarch64 minirootfs into app private storage and runs commands under proot.
 * targetSdkVersion stays 30.
 */
public final class CoderLinux {

    static final String TAG = "CoderLinux";
    static final String ALPINE_URL =
            "https://dl-cdn.alpinelinux.org/alpine/v3.25/releases/aarch64/alpine-minirootfs-3.25.1-aarch64.tar.gz";
    static final String ALPINE_SHA =
            "ec3045bc27d4fdb0a6f4405f7f8a71058477832225c03f853f062e949d442964";
    static final String ALPINE_NAME = "alpine-minirootfs-3.25.1-aarch64.tar.gz";
    static final String PACKAGES =
            "python3 py3-pip nodejs npm git openssh-client ca-certificates";
    static final String[] NATIVE_LIBS = {
            "libproot.so", "libproot_loader.so", "libtalloc.so", "libandroid-shmem.so"};

    public interface Progress {
        void status(String text, int percent);
        void log(String line);
    }

    public interface RunListener {
        void output(String line);
    }

    public final Context ctx;
    public final File baseDir;
    public final File rootfsDir;
    public final File archiveFile;
    public final File tmpDir;
    public final File l2sDir;
    public final File sessionsDir;
    public final File projectsHostDir;
    public final String nativeLibDir;

    public CoderLinux(Context c) {
        ctx = c.getApplicationContext();
        baseDir = new File(ctx.getFilesDir(), "coder");
        rootfsDir = new File(baseDir, "rootfs");
        archiveFile = new File(baseDir, ALPINE_NAME);
        tmpDir = new File(baseDir, "proot-tmp");
        l2sDir = new File(baseDir, "l2s");
        sessionsDir = new File(baseDir, "sessions");
        projectsHostDir = new File(rootfsDir, "root/projects");
        nativeLibDir = ctx.getApplicationInfo().nativeLibraryDir;
        baseDir.mkdirs();
        tmpDir.mkdirs();
        l2sDir.mkdirs();
        sessionsDir.mkdirs();
    }

    // ------------------------------------------------------------- state

    public boolean isReady() {
        return new File(rootfsDir, ".coder_ready").isFile()
                && new File(rootfsDir, "bin/sh").isFile();
    }

    public void markReady() throws IOException {
        projectsHostDir.mkdirs();
        File ok = new File(rootfsDir, ".coder_ready");
        if (!ok.isFile()) {
            ok.createNewFile();
        }
    }

    public String missingNativeLib() {
        for (String n : NATIVE_LIBS) {
            if (!new File(nativeLibDir, n).isFile()) {
                return n;
            }
        }
        return null;
    }

    // --------------------------------------------------------- projects

    public static boolean validProjectName(String s) {
        if (s == null) {
            return false;
        }
        s = s.trim();
        if (s.length() == 0 || s.length() > 40) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.';
            if (!ok) {
                return false;
            }
        }
        return s.charAt(0) != '.' && s.charAt(0) != '-';
    }

    public List<String> listProjects() {
        List<String> out = new ArrayList<String>();
        projectsHostDir.mkdirs();
        File[] kids = projectsHostDir.listFiles();
        if (kids != null) {
            for (File f : kids) {
                if (f.isDirectory() && validProjectName(f.getName())) {
                    out.add(f.getName());
                }
            }
        }
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    public boolean createProject(String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        if (!validProjectName(name)) {
            return false;
        }
        File dir = new File(projectsHostDir, name);
        if (dir.exists()) {
            return false;
        }
        return dir.mkdirs();
    }

    // -------------------------------------------------------- setup steps

    public void prepareDirs() {
        baseDir.mkdirs();
        tmpDir.mkdirs();
        l2sDir.mkdirs();
        sessionsDir.mkdirs();
        projectsHostDir.mkdirs();
    }

    public void downloadArchive(Progress p) throws Exception {
        prepareDirs();
        if (archiveFile.isFile() && archiveFile.length() > 0) {
            p.log("Alpine archive already downloaded (" + archiveFile.length() + " bytes)");
            p.status("Checking Alpine archive...", 0);
        } else {
            File part = new File(baseDir, ALPINE_NAME + ".part");
            if (part.exists()) {
                part.delete();
            }
            p.status("Downloading Alpine Linux... 0%", 0);
            URL url = new URL(ALPINE_URL);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setInstanceFollowRedirects(true);
            conn.connect();
            int code = conn.getResponseCode();
            if (code != 200) {
                throw new IOException("Download HTTP " + code);
            }
            long total = conn.getContentLengthLong();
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
                    if (pct / 5 != lastPct / 5) {
                        lastPct = pct;
                        p.status("Downloading Alpine Linux... " + pct + "%", pct);
                    }
                }
            }
            out.close();
            in.close();
            if (!part.renameTo(archiveFile)) {
                throw new IOException("Cannot save Alpine archive");
            }
            p.log("Downloaded " + done + " bytes");
        }
        p.status("Verifying Alpine archive...", 100);
        String sha = sha256(archiveFile);
        if (!ALPINE_SHA.equalsIgnoreCase(sha)) {
            archiveFile.delete();
            throw new IOException("SHA-256 mismatch (got " + sha + ")");
        }
        p.log("SHA-256 OK");
    }

    public void writeResolvConf() throws IOException {
        File etc = new File(rootfsDir, "etc");
        etc.mkdirs();
        File f = new File(etc, "resolv.conf");
        FileOutputStream o = new FileOutputStream(f);
        o.write("nameserver 1.1.1.1\nnameserver 8.8.8.8\n".getBytes(StandardCharsets.UTF_8));
        o.close();
    }

    public void extractRootfs(Progress p) throws IOException {
        File ok = new File(rootfsDir, ".extracted_ok");
        if (ok.isFile() && new File(rootfsDir, "bin/sh").exists()) {
            p.log("Root filesystem already extracted");
            return;
        }
        p.status("Extracting Alpine Linux...", 0);
        deleteTree(rootfsDir);
        rootfsDir.mkdirs();
        final int[] count = {0};
        extractTarGz(archiveFile, rootfsDir, count, p);
        new File(rootfsDir, "etc").mkdirs();
        new File(rootfsDir, "root").mkdirs();
        ok.createNewFile();
        p.log("Extracted entries: " + count[0]);
        p.status("Extracted Alpine Linux", 100);
    }

    public int installPackages(Progress p, long timeoutSec) throws Exception {
        p.status("Installing packages (Python, Node.js, Git)...", 0);
        final Progress fp = p;
        RunHandle h = start("apk add " + PACKAGES, "/root",
                new RunListener() {
                    public void output(String line) {
                        fp.log(line);
                        String t = line == null ? "" : line.trim();
                        if (t.length() > 0) {
                            fp.status("Installing: " + t, -1);
                        }
                    }
                });
        if (h == null) {
            throw new IOException("Cannot start proot");
        }
        h.await(timeoutSec);
        if (h.timedOut) {
            p.log("Package install timed out");
            return -1;
        }
        return h.exitCode();
    }

    // ------------------------------------------------------- proot runner

    public static final class RunHandle {
        final Process proc;
        Thread reader;
        final StringBuffer output = new StringBuffer();
        volatile boolean stopped = false;
        volatile boolean timedOut = false;

        RunHandle(Process p) {
            proc = p;
        }

        public boolean await(long timeoutSec) throws InterruptedException {
            boolean finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!finished) {
                timedOut = true;
                endProcess();
                try {
                    proc.waitFor(3, TimeUnit.SECONDS);
                } catch (Throwable ignored) {
                }
            }
            if (reader != null) {
                reader.join(3000);
            }
            return finished;
        }

        public void stop() {
            stopped = true;
            try {
                android.os.Process.sendSignal((int) proc.pid(), 3);
            } catch (Throwable ignored) {
            }
            Thread t = new Thread(new Runnable() {
                public void run() {
                    try {
                        if (!proc.waitFor(4, TimeUnit.SECONDS)) {
                            killTree(proc.pid());
                            proc.destroyForcibly();
                            proc.waitFor(2, TimeUnit.SECONDS);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }, "coder-stop");
            t.start();
        }

        private void endProcess() {
            try {
                android.os.Process.sendSignal((int) proc.pid(), 3);
            } catch (Throwable ignored) {
            }
            try {
                if (!proc.waitFor(4, TimeUnit.SECONDS)) {
                    killTree(proc.pid());
                    proc.destroyForcibly();
                    proc.waitFor(2, TimeUnit.SECONDS);
                }
            } catch (Throwable ignored) {
            }
        }

        public int exitCode() {
            try {
                return proc.exitValue();
            } catch (Throwable e) {
                return -1;
            }
        }

        public boolean stopped() {
            return stopped;
        }

        public String output() {
            return output.toString();
        }
    }

    public RunHandle start(String shellCmd, String guestCwd, RunListener listener) {
        try {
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
            cmd.add(guestCwd == null ? "/root" : guestCwd);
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
            final Process proc = pb.start();
            final RunHandle handle = new RunHandle(proc);
            final RunListener fl = listener;
            Thread reader = new Thread(new Runnable() {
                public void run() {
                    try {
                        BufferedReader br = new BufferedReader(
                                new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8));
                        String l;
                        while ((l = br.readLine()) != null) {
                            handle.output.append(l).append('\n');
                            if (handle.output.length() > 200000) {
                                handle.output.delete(0, 100000);
                            }
                            if (fl != null) {
                                try {
                                    fl.output(l);
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                    } catch (Throwable e) {
                        Log.w(TAG, "reader error: " + e);
                    }
                }
            }, "coder-out");
            handle.reader = reader;
            reader.start();
            return handle;
        } catch (Throwable e) {
            Log.w(TAG, "start failed: " + e);
            return null;
        }
    }

    static void killTree(long rootPid) {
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
            Log.w(TAG, "killTree error: " + e);
        }
    }

    static void collect(long pid, Map<Long, List<Long>> map, List<Long> out) {
        List<Long> c = map.get(pid);
        if (c != null) {
            for (Long k : c) {
                collect(k.longValue(), map, out);
            }
        }
        out.add(pid);
    }

    // ------------------------------------------------------ tar.gz extract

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

    static void extractTarGz(File archive, File dest, int[] counter, Progress p)
            throws IOException {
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
            if ((entries % 500) == 0 && p != null) {
                p.status("Extracting Alpine Linux... " + entries + " files", -1);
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
                } catch (Throwable ignored) {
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

    static File safeChild(File root, String rel) throws IOException {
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

    static String sha256(File f) throws Exception {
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
}
