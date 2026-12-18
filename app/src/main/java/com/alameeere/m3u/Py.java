package com.alameeere.m3u;

import android.content.Context;
import android.net.Uri;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.util.Locale;

/** Runs a Python file (from a link or the device) and turns what it prints into a playlist. */
public class Py {
    /** The script ran but printed no playable links: carries its full output so it can be shown. */
    public static class Output extends IOException {
        public final String text;
        public Output(String text) { super("ملف بايثون اشتغل بس ما طلع منه روابط"); this.text = text; }
    }

    public static File scriptFile(Context ctx, Playlist p) throws IOException {
        String u = p.url;
        if (u.startsWith("file://")) return new File(Uri.parse(u).getPath());
        if (u.startsWith("/")) return new File(u);
        File f = new File(ctx.getFilesDir(), "py_" + p.id + ".py");
        if (u.startsWith("content:")) {
            copy(ctx.getContentResolver().openInputStream(Uri.parse(u)), f);
            return f;
        }
        HttpURLConnection c = Net.open(u, null, null);
        int code = c.getResponseCode();
        if (code >= 400) throw new IOException("تعذر تنزيل ملف بايثون (خطأ " + code + ")");
        copy(c.getInputStream(), f);
        return f;
    }

    private static void copy(InputStream in, File f) throws IOException {
        if (in == null) throw new IOException("تعذر قراءة ملف بايثون");
        OutputStream out = new FileOutputStream(f);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally { out.close(); in.close(); }
    }

    private static void clear(File dir) {
        File[] l = dir.listFiles();
        if (l == null) return;
        for (File f : l) { if (f.isDirectory()) clear(f); f.delete(); }
    }

    /** Runs the script and returns what it printed. */
    public static synchronized String run(Context ctx, Playlist p, File work) throws Exception {
        File script = scriptFile(ctx, p);
        if (!script.exists()) throw new IOException("ملف بايثون مو موجود");
        work.mkdirs();
        clear(work);
        if (!Python.isStarted()) Python.start(new AndroidPlatform(ctx.getApplicationContext()));
        PyObject r = Python.getInstance().getModule("runner").callAttr("run", script.getAbsolutePath(), work.getAbsolutePath());
        return r != null ? r.toString() : "";
    }

    /** True when the script starts its own web page instead of printing links. */
    public static boolean isServer(File script) {
        try {
            byte[] b = new byte[(int) Math.min(script.length(), 2_000_000)];
            FileInputStream in = new FileInputStream(script);
            int off = 0, n;
            try { while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n; } finally { in.close(); }
            String s = new String(b, 0, off, "UTF-8");
            return s.contains("serve_forever") || s.contains("HTTPServer(") || s.contains("TCPServer(")
                    || s.contains("app.run(") || s.contains("make_server(");
        } catch (Exception e) { return false; }
    }

    private static PyObject runner(Context ctx) {
        if (!Python.isStarted()) Python.start(new AndroidPlatform(ctx.getApplicationContext()));
        return Python.getInstance().getModule("runner");
    }

    /** Starts a web-page script in the background and returns its address (or null with the output). */
    public static synchronized String serve(Context ctx, File script, File work) throws Exception {
        work.mkdirs();
        PyObject r = runner(ctx);
        r.callAttr("serve", script.getAbsolutePath(), work.getAbsolutePath());
        String u = r.callAttr("wait_url", 25).toString();
        if (u.length() == 0) {
            String out = r.callAttr("output").toString();
            r.callAttr("stop");
            throw new Output(out);
        }
        return u;
    }

    public static String output(Context ctx) {
        try { return runner(ctx).callAttr("output").toString(); } catch (Throwable e) { return ""; }
    }

    public static synchronized void stop(Context ctx) {
        try { if (Python.isStarted()) runner(ctx).callAttr("stop"); } catch (Throwable ignored) { }
    }

    public static File workDir(Context ctx, Playlist p) { return new File(ctx.getFilesDir(), "pywork_" + p.id); }

    /** Runs the script and writes the resulting playlist to dest. */
    public static void generate(Context ctx, Playlist p, File dest) throws Exception {
        File work = workDir(ctx, p);
        if (isServer(scriptFile(ctx, p))) throw new IOException("هذا الملف يشغّل صفحة خاصة فيه، افتحه من الشاشة الرئيسية");
        String out = run(ctx, p, work);
        File tmp = new File(dest.getPath() + ".tmp");

        // 1) The script saved an .m3u / .m3u8 file.
        File best = null;
        File[] files = work.listFiles();
        if (files != null) for (File f : files) {
            String n = f.getName().toLowerCase(Locale.US);
            if ((n.endsWith(".m3u") || n.endsWith(".m3u8")) && (best == null || f.length() > best.length())) best = f;
        }
        if (best != null && best.length() > 0) {
            copy(new FileInputStream(best), tmp);
            replace(tmp, dest);
            return;
        }
        // 2) The script printed an M3U playlist.
        if (out.contains("#EXTINF")) {
            write(out.substring(Math.max(0, out.indexOf("#EXTM3U"))), tmp);
            replace(tmp, dest);
            return;
        }
        // 3) The script printed links: one per line, the line before a link is used as its name.
        String[] lines = out.split("\\r?\\n");
        StringBuilder m3u = new StringBuilder("#EXTM3U\n");
        int count = 0;
        String lastText = null, onlyLink = null;
        for (String raw : lines) {
            String l = raw.trim();
            if (l.length() == 0) continue;
            int at = l.indexOf("://");
            if (at > 0 && l.substring(0, at).matches("[A-Za-z][A-Za-z0-9+.-]*")) {
                String link = l.split("\\s+")[0];
                String name = lastText != null ? lastText : "رابط " + (count + 1);
                m3u.append("#EXTINF:-1 group-title=\"").append(p.name.replace('"', '\'')).append("\",")
                        .append(name.replace(',', ' ')).append('\n').append(link).append('\n');
                count++;
                onlyLink = link;
                lastText = null;
            } else {
                int s = l.indexOf("http");
                if (s > 0 && l.indexOf("://", s) > 0) {
                    String link = l.substring(s).split("\\s+")[0];
                    String name = l.substring(0, s).replaceAll("[:=|\\-–]+\\s*$", "").trim();
                    if (name.length() == 0) name = "رابط " + (count + 1);
                    m3u.append("#EXTINF:-1 group-title=\"").append(p.name.replace('"', '\'')).append("\",")
                            .append(name.replace(',', ' ')).append('\n').append(link).append('\n');
                    count++;
                    onlyLink = link;
                    lastText = null;
                } else lastText = l.length() > 80 ? l.substring(0, 80) : l;
            }
        }
        if (count == 0) throw new Output(out);
        String ol = onlyLink.toLowerCase(Locale.US);
        if (count == 1 && (ol.contains(".m3u") && !ol.contains(".m3u8") || ol.contains("get.php"))) {
            // A single link to a playlist: download that playlist.
            HttpURLConnection c = Net.open(onlyLink, null, null);
            if (c.getResponseCode() < 400) {
                copy(c.getInputStream(), tmp);
                if (tmp.length() > 0) { replace(tmp, dest); return; }
            }
        }
        write(m3u.toString(), tmp);
        replace(tmp, dest);
    }

    private static void write(String s, File f) throws IOException {
        Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
        try { w.write(s); } finally { w.close(); }
    }

    private static void replace(File tmp, File dest) throws IOException {
        dest.delete();
        if (!tmp.renameTo(dest)) throw new IOException("تعذر حفظ القائمة");
    }
}
