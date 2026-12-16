package com.alameeere.m3u;

import org.json.JSONException;
import org.json.JSONObject;

public class Playlist {
    public static final String M3U = "m3u", XTREAM = "xtream", STALKER = "stalker", LINK = "url", PY = "py";
    public String id;
    public String name;
    public String url;
    public String type = M3U;
    public String user = "", pass = "", mac = "";

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("url", url);
        o.put("type", type);
        o.put("user", user);
        o.put("pass", pass);
        o.put("mac", mac);
        return o;
    }

    static Playlist fromJson(JSONObject o) {
        Playlist p = new Playlist();
        p.id = o.optString("id");
        p.name = o.optString("name");
        p.url = o.optString("url");
        p.type = o.optString("type", M3U);
        if (p.type.length() == 0) p.type = M3U;
        p.user = o.optString("user");
        p.pass = o.optString("pass");
        p.mac = o.optString("mac");
        return p;
    }

    boolean isLocal() {
        return M3U.equals(type) && (url.startsWith("file:") || url.startsWith("/") || url.startsWith("content:"));
    }

    String typeLabel() {
        if (XTREAM.equals(type)) return "XTREAM";
        if (STALKER.equals(type)) return "STALKER";
        if (LINK.equals(type)) return "رابط";
        if (PY.equals(type)) return "PYTHON";
        return "M3U";
    }

    String subtitle() {
        if (XTREAM.equals(type)) return url + "  ·  " + user;
        if (STALKER.equals(type)) return url + "  ·  " + mac;
        if (isLocal()) return "ملف محلي من الجهاز";
        if (PY.equals(type) && !url.startsWith("http")) return "ملف بايثون من الجهاز";
        return url;
    }

    /** Text copied by "نسخ الرابط". */
    String shareText() {
        if (XTREAM.equals(type)) return Xtream.base(url) + "/get.php?username=" + user + "&password=" + pass + "&type=m3u_plus&output=ts";
        if (STALKER.equals(type)) return url + "\nMAC: " + mac;
        return url;
    }
}
