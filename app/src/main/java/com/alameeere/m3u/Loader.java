package com.alameeere.m3u;

import android.content.Context;
import android.net.Uri;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Loader {
    public static final String NO_GROUP = "بدون مجموعة";
    private static final long CACHE_MS = 6L * 3600 * 1000;
    private static final Pattern ATTR = Pattern.compile("([A-Za-z0-9_-]+)=\"([^\"]*)\"");

    /** One section: القنوات, الأفلام or المسلسلات. */
    public static class Section {
        public final List<Channel> all = new ArrayList<>();
        public final LinkedHashMap<String, List<Channel>> groups = new LinkedHashMap<>();
        /** Groups whose items are fetched only when opened (Stalker movies / series categories). */
        public final HashMap<String, String> lazy = new HashMap<>();

        public boolean isEmpty() { return groups.isEmpty(); }
    }

    public static class Result {
        public final Section live = new Section(), movies = new Section(), series = new Section();
        /** Live channels (used by the player's side panel). */
        public final List<Channel> all = live.all;
        public final LinkedHashMap<String, List<Channel>> groups = live.groups;

        public Section get(String kind) {
            if (Channel.MOVIE.equals(kind)) return movies;
            if (Channel.SERIES.equals(kind)) return series;
            return live;
        }
    }

    private static String kindOf(Channel c) {
        if (Channel.MOVIE.equals(c.kind) || Channel.SERIES.equals(c.kind)) return c.kind;
        String u = c.url != null ? c.url.toLowerCase(Locale.US) : "";
        if (u.startsWith(Media.XSERIES) || u.contains("/series/")) return Channel.SERIES;
        if (u.contains("/movie/")) return Channel.MOVIE;
        return Channel.LIVE;
    }

    public static File cacheFile(Context ctx, Playlist p) {
        return new File(ctx.getFilesDir(), "pl2_" + p.id + ".m3u");
    }

    public static Result load(Context ctx, Playlist p, boolean force) throws Exception {
        if (Playlist.LINK.equals(p.type)) {
            Result r = new Result();
            Channel c = new Channel();
            c.name = p.name;
            c.group = p.name;
            c.url = p.url;
            r.all.add(c);
            List<Channel> g = new ArrayList<>();
            g.add(c);
            r.groups.put(c.group, g);
            return r;
        }
        if (p.isLocal()) {
            InputStream in;
            if (p.url.startsWith("content:")) in = ctx.getContentResolver().openInputStream(Uri.parse(p.url));
            else if (p.url.startsWith("file://")) in = new FileInputStream(new File(Uri.parse(p.url).getPath()));
            else in = new FileInputStream(new File(p.url));
            try { return parse(in); } finally { in.close(); }
        }
        File cache = cacheFile(ctx, p);
        boolean fresh = cache.exists() && cache.length() > 0
                && System.currentTimeMillis() - cache.lastModified() < CACHE_MS;
        if (force || !fresh) {
            try {
                if (Playlist.XTREAM.equals(p.type)) generate(p, cache, true);
                else if (Playlist.STALKER.equals(p.type)) generate(p, cache, false);
                else if (Playlist.PY.equals(p.type)) Py.generate(ctx, p, cache);
                else download(p.url, cache);
            } catch (Exception e) {
                if (e instanceof Py.Output || !cache.exists() || cache.length() == 0) throw e;
            }
        }
        InputStream in = new FileInputStream(cache);
        try { return parse(in); } finally { in.close(); }
    }

    private static void generate(Playlist p, File dest, boolean xtream) throws Exception {
        File tmp = new File(dest.getPath() + ".tmp");
        try {
            if (xtream) Xtream.write(p, tmp); else Stalker.write(p, tmp);
        } catch (Exception e) {
            tmp.delete();
            throw e;
        }
        dest.delete();
        if (!tmp.renameTo(dest)) throw new IOException("تعذر حفظ القائمة");
    }

    private static void download(String url, File dest) throws IOException {
        HttpURLConnection c = Net.open(url, null, null);
        int code = c.getResponseCode();
        if (code >= 400) throw new IOException("السيرفر رد بخطأ " + code);
        File tmp = new File(dest.getPath() + ".tmp");
        InputStream in = c.getInputStream();
        OutputStream out = new FileOutputStream(tmp);
        byte[] buf = new byte[65536];
        int n;
        long total = 0;
        while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); total += n; }
        out.close();
        in.close();
        if (total == 0) { tmp.delete(); throw new IOException("القائمة فاضية"); }
        dest.delete();
        if (!tmp.renameTo(dest)) throw new IOException("تعذر حفظ القائمة");
    }

    public static Result parse(InputStream is) throws IOException {
        Result r = new Result();
        BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"), 65536);
        String line;
        Channel pending = null;
        String ua = null, ref = null, grp = null;
        boolean first = true;
        while ((line = br.readLine()) != null) {
            if (first) {
                if (line.startsWith("\uFEFF")) line = line.substring(1);
                first = false;
            }
            line = line.trim();
            if (line.length() == 0) continue;
            if (line.charAt(0) == '#') {
                String up = line.toUpperCase(Locale.US);
                if (up.startsWith("#EXTINF")) {
                    pending = new Channel();
                    parseInf(line, pending);
                } else if (up.startsWith("#EXTGRP:")) {
                    grp = line.substring(8).trim();
                } else if (up.startsWith("#EXTVLCOPT:")) {
                    String o = line.substring(11).trim();
                    int eq = o.indexOf('=');
                    if (eq > 0) {
                        String k = o.substring(0, eq).trim().toLowerCase(Locale.US);
                        String v = o.substring(eq + 1).trim();
                        if (k.equals("http-user-agent")) ua = v;
                        else if (k.equals("http-referrer") || k.equals("http-referer")) ref = v;
                    }
                }
                continue;
            }
            Channel c = pending != null ? pending : new Channel();
            String url = line;
            int bar = url.indexOf('|');
            if (bar > 0) {
                String opts = url.substring(bar + 1);
                url = url.substring(0, bar);
                for (String kv : opts.split("&")) {
                    int eq = kv.indexOf('=');
                    if (eq <= 0) continue;
                    String k = kv.substring(0, eq).trim().toLowerCase(Locale.US);
                    String v = decode(kv.substring(eq + 1));
                    if (k.equals("user-agent")) c.ua = v;
                    else if (k.equals("referer") || k.equals("referrer")) c.ref = v;
                }
            }
            c.url = url.trim();
            if (c.ua == null) c.ua = ua;
            if (c.ref == null) c.ref = ref;
            if (c.name == null || c.name.length() == 0) c.name = tail(c.url);
            if (c.group == null || c.group.length() == 0) c.group = (grp != null && grp.length() > 0) ? grp : NO_GROUP;
            c.kind = kindOf(c);
            Section sec = r.get(c.kind);
            List<Channel> g = sec.groups.get(c.group);
            if (g == null) { g = new ArrayList<>(); sec.groups.put(c.group, g); }
            if (Stalker.isCategory(c.url)) sec.lazy.put(c.group, c.url);
            else { sec.all.add(c); g.add(c); }
            pending = null; ua = null; ref = null; grp = null;
        }
        return r;
    }

    private static void parseInf(String line, Channel c) {
        int start = line.indexOf(':') + 1;
        if (start <= 0) start = 7;
        boolean q = false;
        int comma = -1;
        for (int i = start; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') q = !q;
            else if (ch == ',' && !q) { comma = i; break; }
        }
        String attrs = comma >= 0 ? line.substring(start, comma) : line.substring(Math.min(start, line.length()));
        c.name = comma >= 0 ? line.substring(comma + 1).trim() : "";
        Matcher m = ATTR.matcher(attrs);
        while (m.find()) {
            String k = m.group(1).toLowerCase(Locale.US);
            String v = m.group(2).trim();
            if (k.equals("group-title")) c.group = v;
            else if (k.equals("tvg-logo") || k.equals("logo")) c.logo = v;
            else if (k.equals("tvg-type")) c.kind = v.toLowerCase(Locale.US);
            else if (k.equals("tvg-name")) { if (c.name.length() == 0) c.name = v; }
            else if (k.equals("user-agent") || k.equals("http-user-agent")) c.ua = v;
            else if (k.equals("referer") || k.equals("http-referrer") || k.equals("http-referer")) c.ref = v;
        }
    }

    private static String decode(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private static String tail(String url) {
        String s = url;
        int q = s.indexOf('?');
        if (q > 0) s = s.substring(0, q);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        int i = s.lastIndexOf('/');
        return i >= 0 && i < s.length() - 1 ? s.substring(i + 1) : url;
    }
}
