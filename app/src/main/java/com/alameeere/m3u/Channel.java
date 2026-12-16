package com.alameeere.m3u;

public class Channel {
    public static final String LIVE = "live", MOVIE = "movie", SERIES = "series";
    public String name;
    public String group;
    public String logo;
    public String url;
    public String ua;
    public String ref;
    /** live / movie / series — decides which section (القنوات / الأفلام / المسلسلات) the item shows in. */
    public String kind = LIVE;
    /** Resolved playable link (Stalker channels get it right before playing). */
    public transient String play;

    public String playUrl() { return play != null ? play : url; }
}
