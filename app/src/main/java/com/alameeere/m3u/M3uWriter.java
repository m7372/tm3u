package com.alameeere.m3u;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;

/** Writes generated channel lists (Xtream / Stalker) as a cached M3U file. */
public class M3uWriter {
    private final Writer w;
    public int count;

    public M3uWriter(File f) throws IOException {
        w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f), "UTF-8"), 65536);
        w.write("#EXTM3U\n");
    }

    private static String clean(String s) {
        if (s == null) return "";
        return s.replace('"', '\'').replace('\n', ' ').replace('\r', ' ').trim();
    }

    public void add(String name, String group, String logo, String url, String ua) throws IOException {
        add(name, group, logo, url, ua, null);
    }

    public void add(String name, String group, String logo, String url, String ua, String kind) throws IOException {
        if (url == null || url.length() == 0) return;
        w.write("#EXTINF:-1");
        if (kind != null) w.write(" tvg-type=\"" + kind + "\"");
        if (logo != null && logo.startsWith("http")) w.write(" tvg-logo=\"" + clean(logo) + "\"");
        w.write(" group-title=\"" + clean(group) + "\"," + clean(name).replace(',', ' ') + "\n");
        if (ua != null) w.write("#EXTVLCOPT:http-user-agent=" + ua + "\n");
        w.write(url.replace('\n', ' ').trim() + "\n");
        count++;
    }

    public void close() throws IOException { w.close(); }
}
