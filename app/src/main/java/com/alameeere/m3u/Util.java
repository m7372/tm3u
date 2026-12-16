package com.alameeere.m3u;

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
}
