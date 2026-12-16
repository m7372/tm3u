package com.alameeere.m3u;

import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Xtream Codes: logs in with player_api.php and builds a list split into live, movies and series. */
public class Xtream {
    public static String base(String s) {
        s = s.trim();
        if (!s.contains("://")) s = "http://" + s;
        try {
            URL u = new URL(s);
            return u.getProtocol() + "://" + u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : "");
        } catch (Exception e) {
            return s;
        }
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private static String api(Playlist p, String action) {
        return base(p.url) + "/player_api.php?username=" + enc(p.user) + "&password=" + enc(p.pass)
                + (action != null ? "&action=" + action : "");
    }

    private static HttpURLConnection get(String url) throws IOException {
        HttpURLConnection c = Net.open(url, null, null);
        int code = c.getResponseCode();
        if (code >= 400) throw new IOException("السيرفر رد بخطأ " + code);
        return c;
    }

    public static void write(Playlist p, File dest) throws Exception {
        String base = base(p.url);
        String info = Net.readText(get(api(p, null)));
        JSONObject o;
        try { o = new JSONObject(info); } catch (Exception e) { throw new IOException("الرابط مو سيرفر إكستريم"); }
        JSONObject ui = o.optJSONObject("user_info");
        if (ui == null || ui.optInt("auth", 0) != 1) throw new IOException("اليوزر أو الباسورد غلط");
        String st = ui.optString("status", "Active");
        if (!"Active".equalsIgnoreCase(st)) throw new IOException("الاشتراك " + st);

        String u = enc(p.user), pw = enc(p.pass);
        M3uWriter w = new M3uWriter(dest);
        try {
            Map<String, String> cats = cats(api(p, "get_live_categories"));
            streams(api(p, "get_live_streams"), cats, Channel.LIVE, "stream_id", "stream_icon",
                    base + "/live/" + u + "/" + pw + "/", ".ts", w);
            try {
                Map<String, String> vc = cats(api(p, "get_vod_categories"));
                streams(api(p, "get_vod_streams"), vc, Channel.MOVIE, "stream_id", "stream_icon",
                        base + "/movie/" + u + "/" + pw + "/", null, w);
            } catch (Exception ignored) { }
            try {
                Map<String, String> sc = cats(api(p, "get_series_categories"));
                streams(api(p, "get_series"), sc, Channel.SERIES, "series_id", "cover",
                        Media.XSERIES + p.id + "/", "", w);
            } catch (Exception ignored) { }
        } finally {
            w.close();
        }
        if (w.count == 0) throw new IOException("ما فيه قنوات بهذا الاشتراك");
    }

    private static Map<String, String> cats(String url) throws IOException {
        Map<String, String> m = new HashMap<>();
        JsonReader r = new JsonReader(new InputStreamReader(get(url).getInputStream(), "UTF-8"));
        try {
            if (r.peek() != JsonToken.BEGIN_ARRAY) { r.skipValue(); return m; }
            r.beginArray();
            while (r.hasNext()) {
                String id = null, name = null;
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if (r.peek() == JsonToken.NULL) { r.skipValue(); continue; }
                    if (k.equals("category_id")) id = str(r);
                    else if (k.equals("category_name")) name = str(r);
                    else r.skipValue();
                }
                r.endObject();
                if (id != null) m.put(id, name);
            }
            r.endArray();
        } finally { r.close(); }
        return m;
    }

    private static String str(JsonReader r) throws IOException {
        JsonToken t = r.peek();
        if (t == JsonToken.STRING || t == JsonToken.NUMBER) return r.nextString();
        if (t == JsonToken.BOOLEAN) return String.valueOf(r.nextBoolean());
        r.skipValue();
        return null;
    }

    private static void streams(String url, Map<String, String> cats, String kind, String idKey, String iconKey,
                                String pathBase, String fixedExt, M3uWriter w) throws IOException {
        JsonReader r = new JsonReader(new InputStreamReader(get(url).getInputStream(), "UTF-8"));
        try {
            if (r.peek() != JsonToken.BEGIN_ARRAY) { r.skipValue(); return; }
            r.beginArray();
            while (r.hasNext()) {
                String name = null, id = null, icon = null, cat = null, ext = null;
                r.beginObject();
                while (r.hasNext()) {
                    String k = r.nextName();
                    if (r.peek() == JsonToken.NULL) { r.skipValue(); continue; }
                    if (k.equals("name")) name = str(r);
                    else if (k.equals(idKey)) id = str(r);
                    else if (k.equals(iconKey)) icon = str(r);
                    else if (k.equals("category_id")) cat = str(r);
                    else if (k.equals("container_extension")) ext = str(r);
                    else r.skipValue();
                }
                r.endObject();
                if (id == null) continue;
                String g = cat != null ? cats.get(cat) : null;
                if (g == null || g.length() == 0) g = Loader.NO_GROUP;
                String e = fixedExt != null ? fixedExt : "." + (ext != null && ext.length() > 0 ? ext : "mp4");
                w.add(name != null ? name : id, g, icon, pathBase + id + e, null, kind);
            }
            r.endArray();
        } finally { r.close(); }
    }

    /** Episodes of one series (get_series_info), grouped by season. */
    public static List<Channel> episodes(Playlist p, String seriesId, Channel series) throws Exception {
        JSONObject o = new JSONObject(Net.readText(get(api(p, "get_series_info") + "&series_id=" + enc(seriesId))));
        String base = base(p.url) + "/series/" + enc(p.user) + "/" + enc(p.pass) + "/";
        List<Channel> out = new ArrayList<>();
        Object eps = o.opt("episodes");
        List<JSONArray> seasons = new ArrayList<>();
        if (eps instanceof JSONObject) {
            JSONObject e = (JSONObject) eps;
            List<String> keys = new ArrayList<>();
            for (Iterator<String> it = e.keys(); it.hasNext(); ) keys.add(it.next());
            java.util.Collections.sort(keys, new java.util.Comparator<String>() {
                public int compare(String a, String b) { return num(a) - num(b); }
            });
            for (String k : keys) { JSONArray a = e.optJSONArray(k); if (a != null) seasons.add(a); }
        } else if (eps instanceof JSONArray) {
            JSONArray a = (JSONArray) eps;
            for (int i = 0; i < a.length(); i++) {
                Object x = a.opt(i);
                if (x instanceof JSONArray) seasons.add((JSONArray) x);
            }
            if (seasons.isEmpty()) seasons.add(a);
        }
        for (JSONArray a : seasons) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject ep = a.optJSONObject(i);
                if (ep == null) continue;
                String id = ep.optString("id");
                if (id.length() == 0) continue;
                String season = ep.optString("season", "1");
                String n = ep.optString("episode_num", String.valueOf(i + 1));
                String ext = ep.optString("container_extension", "mp4");
                if (ext.length() == 0) ext = "mp4";
                Channel c = new Channel();
                c.kind = Channel.SERIES;
                c.group = "الموسم " + season;
                String t = ep.optString("title");
                c.name = "م" + season + " - الحلقة " + n + (t.length() > 0 ? "  ·  " + t : "");
                JSONObject info = ep.optJSONObject("info");
                String img = info != null ? info.optString("movie_image") : "";
                c.logo = img.startsWith("http") ? img : series.logo;
                c.url = base + id + "." + ext;
                out.add(c);
            }
        }
        if (out.isEmpty()) throw new IOException("ما فيه حلقات لهذا المسلسل");
        return out;
    }

    private static int num(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; }
    }
}
