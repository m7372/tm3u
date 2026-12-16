package com.alameeere.m3u;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Stalker / Ministra portal (MAG): portal URL + MAC address. */
public class Stalker {
    public static final String UA = "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3";
    private static final String PREFIX = "stalker://";
    private static final int B64 = Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING;
    private static final Map<String, String[]> sessions = new HashMap<>();

    public static String normMac(String m) {
        String hex = m.toUpperCase(Locale.US).replaceAll("[^0-9A-F]", "");
        if (hex.length() != 12) return m.trim().toUpperCase(Locale.US);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 12; i += 2) { if (i > 0) sb.append(':'); sb.append(hex, i, i + 2); }
        return sb.toString();
    }

    private static String origin(String portal) throws Exception {
        String s = portal.trim();
        if (!s.contains("://")) s = "http://" + s;
        URL u = new URL(s);
        return u.getProtocol() + "://" + u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : "");
    }

    private static List<String> candidates(String portal) throws Exception {
        String s = portal.trim();
        if (!s.contains("://")) s = "http://" + s;
        int q = s.indexOf('?');
        if (q > 0) s = s.substring(0, q);
        String o = origin(s);
        List<String> l = new ArrayList<>();
        if (s.endsWith(".php")) l.add(s);
        if (s.contains("/stalker_portal")) l.add(o + "/stalker_portal/server/load.php");
        l.add(o + "/portal.php");
        l.add(o + "/stalker_portal/server/load.php");
        l.add(o + "/c/portal.php");
        List<String> out = new ArrayList<>();
        for (String x : l) if (!out.contains(x)) out.add(x);
        return out;
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private static String hash(String alg, String s) {
        try {
            byte[] d = MessageDigest.getInstance(alg).digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.US, "%02X", b));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    private static JSONObject req(String api, String mac, String token, String query) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(api + "?" + query + "&JsHttpRequest=1-xml").openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("X-User-Agent", "Model: MAG250; Link: WiFi");
        c.setRequestProperty("Cookie", "mac=" + enc(mac) + "; stb_lang=en; timezone=GMT");
        c.setRequestProperty("Referer", origin(api) + "/c/");
        c.setRequestProperty("Accept", "*/*");
        if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
        int code = c.getResponseCode();
        if (code >= 400) throw new IOException("البورتال رد بخطأ " + code);
        String t = new String(Net.readAll(c.getInputStream(), 48 * 1024 * 1024), "UTF-8").trim();
        return new JSONObject(t);
    }

    private static synchronized String[] session(Playlist p, boolean renew) throws Exception {
        String[] s = sessions.get(p.id);
        if (s != null && !renew) return s;
        String mac = normMac(p.mac);
        String sn = hash("MD5", mac).substring(0, 13);
        String dev = hash("SHA-256", mac);
        Exception last = null;
        for (String api : candidates(p.url)) {
            try {
                JSONObject o = req(api, mac, null, "type=stb&action=handshake&token=&prehash=0");
                String tok = o.getJSONObject("js").getString("token");
                try {
                    JSONObject pr = req(api, mac, tok, "type=stb&action=get_profile&hd=1&ver=ImageDescription%3A%200.2.18-r23-250%3B&num_banks=2&sn=" + sn
                            + "&stb_type=MAG250&image_version=218&video_out=hdmi&device_id=" + dev + "&device_id2=" + dev
                            + "&signature=&auth_second_step=1&hw_version=1.7-BD-00&not_valid_token=0&api_signature=262&prehash=");
                    JSONObject js = pr.optJSONObject("js");
                    if (js != null && js.optInt("status", 0) == 1 && js.optString("msg").length() > 0)
                        throw new IOException(js.optString("msg"));
                } catch (IOException e) {
                    if (e.getMessage() != null && !e.getMessage().startsWith("البورتال")) throw e;
                } catch (Exception ignored) { }
                s = new String[]{api, tok, mac};
                sessions.put(p.id, s);
                return s;
            } catch (Exception e) { last = e; }
        }
        throw new IOException("تعذر الدخول للبورتال — تأكد من الرابط والماك" + (last instanceof IOException && last.getMessage() != null ? " (" + last.getMessage() + ")" : ""));
    }

    public static void write(Playlist p, File dest) throws Exception {
        String[] s = session(p, true);
        Map<String, String> genres = new HashMap<>();
        try {
            Object js = req(s[0], s[2], s[1], "type=itv&action=get_genres").opt("js");
            if (js instanceof JSONArray) {
                JSONArray a = (JSONArray) js;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject g = a.optJSONObject(i);
                    if (g != null) genres.put(g.optString("id"), g.optString("title"));
                }
            }
        } catch (Exception ignored) { }

        M3uWriter w = new M3uWriter(dest);
        try {
            JSONArray data = null;
            try {
                JSONObject js = req(s[0], s[2], s[1], "type=itv&action=get_all_channels").optJSONObject("js");
                if (js != null) data = js.optJSONArray("data");
            } catch (Exception ignored) { }
            if (data != null && data.length() > 0) {
                add(p, data, genres, w);
            } else {
                for (int page = 1; page <= 500; page++) {
                    JSONObject js = req(s[0], s[2], s[1], "type=itv&action=get_ordered_list&genre=*&force_ch_link_check=&fav=0&sortby=number&hd=0&p=" + page).optJSONObject("js");
                    if (js == null) break;
                    JSONArray d = js.optJSONArray("data");
                    if (d == null || d.length() == 0) break;
                    add(p, d, genres, w);
                    int total = js.optInt("total_items", 0), per = js.optInt("max_page_items", d.length());
                    if (per <= 0 || page * per >= total) break;
                }
            }
        } finally {
            w.close();
        }
        if (w.count == 0) throw new IOException("ما فيه قنوات بهذا البورتال (يمكن الماك غير مفعّل)");
    }

    private static void add(Playlist p, JSONArray a, Map<String, String> genres, M3uWriter w) throws Exception {
        for (int i = 0; i < a.length(); i++) {
            JSONObject c = a.optJSONObject(i);
            if (c == null) continue;
            String cmd = c.optString("cmd");
            if (cmd.length() == 0) continue;
            String g = genres.get(c.optString("tv_genre_id"));
            if (g == null || g.length() == 0) g = Loader.NO_GROUP;
            String url = PREFIX + p.id + "/" + Base64.encodeToString(cmd.getBytes("UTF-8"), B64);
            w.add(c.optString("name", "قناة"), g, c.optString("logo"), url, UA);
        }
    }

    public static boolean is(String url) { return url != null && url.startsWith(PREFIX); }

    private static String strip(String cmd) {
        String s = cmd.trim();
        int sp = s.indexOf(' ');
        if (sp > 0 && !s.substring(0, sp).contains("://")) s = s.substring(sp + 1).trim();
        return s;
    }

    /** Turns an internal stalker:// channel into a real stream link (runs on a background thread). */
    public static String resolve(Context ctx, String url) throws Exception {
        String rest = url.substring(PREFIX.length());
        int sl = rest.indexOf('/');
        String id = rest.substring(0, sl);
        String cmd = new String(Base64.decode(rest.substring(sl + 1), B64), "UTF-8");
        Playlist p = Store.find(ctx, id);
        if (p == null) return strip(cmd);
        for (int i = 0; i < 2; i++) {
            try {
                String[] s = session(p, i > 0);
                JSONObject js = req(s[0], s[2], s[1], "type=itv&action=create_link&cmd=" + enc(cmd)
                        + "&series=&forced_storage=undefined&disable_ad=0&download=0").optJSONObject("js");
                if (js != null && js.optString("cmd").length() > 0) return strip(js.optString("cmd"));
            } catch (Exception ignored) { }
        }
        return strip(cmd);
    }
}
