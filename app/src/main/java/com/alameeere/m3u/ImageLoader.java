package com.alameeere.m3u;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.net.HttpURLConnection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tiny logo loader: 2 threads, small decoded bitmaps, memory cache only. */
public class ImageLoader {
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(
            (int) Math.min(Runtime.getRuntime().maxMemory() / 16, 12L * 1024 * 1024)) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final Set<String> FAILED = Collections.synchronizedSet(new HashSet<String>());
    private static final ExecutorService EX = Executors.newFixedThreadPool(2);
    private static final Handler UI = new Handler(Looper.getMainLooper());

    public static void load(final ImageView iv, final String url) {
        iv.setTag(url);
        if (url == null || url.length() == 0 || FAILED.contains(url)) { iv.setImageDrawable(null); return; }
        Bitmap b = CACHE.get(url);
        if (b != null) { iv.setImageBitmap(b); return; }
        iv.setImageDrawable(null);
        EX.execute(new Runnable() {
            public void run() {
                if (!url.equals(iv.getTag())) return;
                final Bitmap bm = fetch(url);
                if (bm == null) { FAILED.add(url); return; }
                CACHE.put(url, bm);
                UI.post(new Runnable() {
                    public void run() { if (url.equals(iv.getTag())) iv.setImageBitmap(bm); }
                });
            }
        });
    }

    private static Bitmap fetch(String url) {
        try {
            HttpURLConnection c = Net.open(url, null, null);
            if (c.getResponseCode() >= 400) return null;
            byte[] data = Net.readAll(c.getInputStream(), 3 * 1024 * 1024);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int s = 1;
            while (o.outWidth / (s * 2) >= 96 && o.outHeight / (s * 2) >= 64) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        } catch (Throwable t) {
            return null;
        }
    }
}
