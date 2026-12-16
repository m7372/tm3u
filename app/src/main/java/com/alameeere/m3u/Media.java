package com.alameeere.m3u;

import android.content.Context;

import java.util.List;

/** Movies / series helpers shared by Xtream and Stalker. */
public class Media {
    public static final String XSERIES = "xseries://";

    public static boolean isSeries(String u) {
        return u != null && (u.startsWith(XSERIES) || Stalker.isSeries(u));
    }

    /** Loads the episodes of a series item (runs on a background thread). */
    public static List<Channel> episodes(Context ctx, Channel c) throws Exception {
        if (c.url.startsWith(XSERIES)) {
            String rest = c.url.substring(XSERIES.length());
            int sl = rest.indexOf('/');
            Playlist p = Store.find(ctx, rest.substring(0, sl));
            if (p == null) throw new Exception("الحساب محذوف");
            return Xtream.episodes(p, rest.substring(sl + 1), c);
        }
        return Stalker.episodes(ctx, c);
    }
}
