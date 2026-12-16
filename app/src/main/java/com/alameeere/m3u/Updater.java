package com.alameeere.m3u;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In-app updates from the GitHub releases of the repository. */
public class Updater {

    public static void autoCheck(Activity a) {
        SharedPreferences p = a.getSharedPreferences("set", Activity.MODE_PRIVATE);
        long last = p.getLong("lastCheck", 0);
        if (System.currentTimeMillis() - last < 3L * 3600 * 1000) return;
        p.edit().putLong("lastCheck", System.currentTimeMillis()).apply();
        check(a, true);
    }

    static int parseCode(String tag) {
        Matcher m = Pattern.compile("(\\d+)\\D*$").matcher(tag == null ? "" : tag);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    public static void check(final Activity a, final boolean silent) {
        if (!silent) com.alameeere.m3u.Util.toast(a, "جاري البحث عن تحديث…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    HttpURLConnection c = Net.open("https://api.github.com/repos/" + BuildConfig.UPDATE_REPO + "/releases/latest", "AlameeereM3U", null);
                    if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                    JSONObject j = new JSONObject(Net.readText(c));
                    final String tag = j.optString("tag_name");
                    final int code = parseCode(tag);
                    final String notes = j.optString("body", "");
                    String apk = null;
                    JSONArray as = j.optJSONArray("assets");
                    if (as != null) for (int i = 0; i < as.length(); i++) {
                        JSONObject o = as.getJSONObject(i);
                        if (o.optString("name").toLowerCase().endsWith(".apk")) { apk = o.optString("browser_download_url"); break; }
                    }
                    final String fApk = apk;
                    a.runOnUiThread(new Runnable() {
                        public void run() {
                            if (a.isFinishing()) return;
                            if (code > BuildConfig.VERSION_CODE && fApk != null) {
                                new AlertDialog.Builder(a, com.alameeere.m3u.Util.DLG).setTitle("تحديث جديد متوفر")
                                        .setMessage("الإصدار " + tag + "\nإصدارك الحالي " + BuildConfig.VERSION_NAME + (notes.length() > 0 ? "\n\n" + notes : ""))
                                        .setPositiveButton("تحديث الآن", new DialogInterface.OnClickListener() {
                                            public void onClick(DialogInterface d, int w) { download(a, fApk); }
                                        })
                                        .setNegativeButton("لاحقاً", null).show();
                            } else if (!silent) {
                                com.alameeere.m3u.Util.toast(a, "أنت على آخر إصدار (" + BuildConfig.VERSION_NAME + ")");
                            }
                        }
                    });
                } catch (final Exception e) {
                    if (!silent) a.runOnUiThread(new Runnable() {
                        public void run() { com.alameeere.m3u.Util.toast(a, "تعذر البحث عن تحديث: " + e.getMessage()); }
                    });
                }
            }
        }).start();
    }

    static void download(final Activity a, final String url) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a, com.alameeere.m3u.Util.DLG).setTitle("السماح بالتحديث")
                    .setMessage("فعّل خيار (السماح من هذا المصدر) للتطبيق، وبعدها ارجع واضغط تحديث مرة ثانية.")
                    .setPositiveButton("فتح الإعدادات", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            try {
                                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
                            } catch (Exception ignored) { }
                        }
                    }).setNegativeButton("إلغاء", null).show();
            return;
        }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * a.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        final ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        final TextView tv = new TextView(a);
        tv.setText("0%");
        tv.setTextColor(0xFFFFFFFF);
        box.addView(pb);
        box.addView(tv);
        final AlertDialog d = new AlertDialog.Builder(a, com.alameeere.m3u.Util.DLG)
                .setTitle("جاري تنزيل التحديث").setView(box).setCancelable(false).show();
        new Thread(new Runnable() {
            public void run() {
                try {
                    File dir = a.getExternalCacheDir();
                    if (dir == null) dir = a.getCacheDir();
                    final File f = new File(dir, "update.apk");
                    HttpURLConnection c = Net.open(url, "AlameeereM3U", null);
                    if (c.getResponseCode() >= 400) throw new Exception("HTTP " + c.getResponseCode());
                    long total = c.getContentLength();
                    InputStream in = c.getInputStream();
                    OutputStream out = new FileOutputStream(f);
                    byte[] buf = new byte[32768];
                    long done = 0;
                    int n, last = -1;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            final int pct = (int) (done * 100 / total);
                            if (pct != last) {
                                last = pct;
                                a.runOnUiThread(new Runnable() {
                                    public void run() { pb.setProgress(pct); tv.setText(pct + "%"); }
                                });
                            }
                        }
                    }
                    out.close();
                    in.close();
                    a.runOnUiThread(new Runnable() {
                        public void run() { d.dismiss(); install(a, f); }
                    });
                } catch (final Exception e) {
                    a.runOnUiThread(new Runnable() {
                        public void run() { d.dismiss(); com.alameeere.m3u.Util.toast(a, "فشل تنزيل التحديث: " + e.getMessage()); }
                    });
                }
            }
        }).start();
    }

    static void install(Activity a, File f) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            Uri u;
            if (Build.VERSION.SDK_INT >= 24) {
                u = FileProvider.getUriForFile(a, a.getPackageName() + ".files", f);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                f.setReadable(true, false);
                u = Uri.fromFile(f);
            }
            i.setDataAndType(u, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            com.alameeere.m3u.Util.toast(a, "تعذر فتح ملف التحديث");
        }
    }
}
