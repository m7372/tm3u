package com.alameeere.m3u;

public class Channel {
    public String name;
    public String group;
    public String logo;
    public String url;
    public String ua;
    public String ref;
    /** Resolved playable link (Stalker channels get it right before playing). */
    public transient String play;

    public String playUrl() { return play != null ? play : url; }
}
