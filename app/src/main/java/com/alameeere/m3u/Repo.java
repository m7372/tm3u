package com.alameeere.m3u;

import java.util.List;

/** In-memory state shared between screens (avoids passing big lists in intents). */
public class Repo {
    public static Playlist playlist;
    public static Loader.Result result;
    public static List<Channel> playList;
    public static int playIndex;
    public static String playTitle = "";
}
