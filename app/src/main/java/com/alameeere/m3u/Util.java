package com.alameeere.m3u;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;

public class Util {
    public static final int DLG = android.R.style.Theme_Material_Dialog_Alert;

    public static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }

    public static void copy(Context c, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("link", text));
            toast(c, "تم نسخ الرابط");
        } catch (Exception e) {
            toast(c, "تعذر النسخ");
        }
    }

    /** Copies a channel link; Stalker channels are resolved to a real link first. */
    public static void copyChannel(final Activity a, final Channel c) {
        if (!Stalker.is(c.url)) { copy(a, c.url); return; }
        if (c.play != null) { copy(a, c.play); return; }
        toast(a, "جاري تجهيز الرابط…");
        new Thread(new Runnable() {
            public void run() {
                String u;
                try { u = Stalker.resolve(a, c.url); } catch (Exception e) { u = null; }
                final String r = u;
                a.runOnUiThread(new Runnable() {
                    public void run() { if (r != null) copy(a, r); else toast(a, "تعذر تجهيز الرابط"); }
                });
            }
        }).start();
    }
}
