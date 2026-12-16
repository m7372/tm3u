package com.alameeere.m3u;

import org.json.JSONException;
import org.json.JSONObject;

public class Playlist {
    public String id;
    public String name;
    public String url;

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("url", url);
        return o;
    }

    static Playlist fromJson(JSONObject o) {
        Playlist p = new Playlist();
        p.id = o.optString("id");
        p.name = o.optString("name");
        p.url = o.optString("url");
        return p;
    }

    boolean isLocal() {
        return url.startsWith("file:") || url.startsWith("/") || url.startsWith("content:");
    }
}
