package com.alameeere.m3u;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

public class Store {
    public static final int MAX = 100;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("store", Context.MODE_PRIVATE);
    }

    public static List<Playlist> load(Context c) {
        List<Playlist> list = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("playlists", "[]"));
            for (int i = 0; i < a.length(); i++) list.add(Playlist.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        return list;
    }

    public static void save(Context c, List<Playlist> list) {
        try {
            JSONArray a = new JSONArray();
            for (Playlist p : list) a.put(p.toJson());
            prefs(c).edit().putString("playlists", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static Playlist find(Context c, String id) {
        if (id == null) return null;
        for (Playlist p : load(c)) if (id.equals(p.id)) return p;
        return null;
    }
}
