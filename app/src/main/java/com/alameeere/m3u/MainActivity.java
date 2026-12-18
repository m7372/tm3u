package com.alameeere.m3u;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 11;
    private ListView list;
    private TextView count;
    private List<Playlist> items = new ArrayList<>();
    private final PlAdapter adapter = new PlAdapter();
    private EditText dlgName, dlgUrl, dlgUser, dlgPass, dlgMac;
    private String dlgType = Playlist.M3U;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        list = (ListView) findViewById(R.id.list);
        count = (TextView) findViewById(R.id.count);
        ((TextView) findViewById(R.id.ver)).setText("الإصدار " + BuildConfig.VERSION_NAME);
        list.setAdapter(adapter);
        list.setEmptyView(findViewById(R.id.empty));
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { open(items.get(pos)); }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) { options(pos); return true; }
        });
        addTile(R.id.tM3u, Playlist.M3U);
        addTile(R.id.tXtream, Playlist.XTREAM);
        addTile(R.id.tStalker, Playlist.STALKER);
        addTile(R.id.tLink, Playlist.LINK);
        addTile(R.id.tPy, Playlist.PY);
        findViewById(R.id.btnUpdate).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { Updater.check(MainActivity.this, false); }
        });
        Updater.autoCheck(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
        if (items.isEmpty()) findViewById(R.id.tM3u).requestFocus();
        else list.requestFocus();
    }

    private void reload() {
        items = Store.load(this);
        adapter.notifyDataSetChanged();
        count.setText(items.size() + " / " + Store.MAX);
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_MENU) {
            int pos = list.getSelectedItemPosition();
            if (pos >= 0 && pos < items.size()) { options(pos); return true; }
        }
        return super.onKeyDown(k, e);
    }

    private void addTile(int id, final String type) {
        findViewById(id).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { edit(null, type); }
        });
    }

    private void open(Playlist p) {
        if (Playlist.LINK.equals(p.type)) {
            try {
                Loader.Result r = Loader.load(this, p, false);
                Repo.playlist = p;
                Repo.result = r;
                Repo.playList = r.all;
                Repo.playIndex = 0;
                Repo.playTitle = p.name;
                startActivity(new Intent(this, PlayerActivity.class));
            } catch (Exception e) { Util.toast(this, "تعذر فتح الرابط"); }
            return;
        }
        if (Playlist.PY.equals(p.type)) { openPy(p); return; }
        startActivity(new Intent(this, ChannelsActivity.class).putExtra("id", p.id));
    }

    /** Python files that start their own web page open inside the app; the rest become channel lists. */
    private void openPy(final Playlist p) {
        new Thread(new Runnable() {
            public void run() {
                boolean server;
                try { server = Py.isServer(Py.scriptFile(MainActivity.this, p)); } catch (Exception e) { server = false; }
                final boolean s = server;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing()) return;
                        if (s) startActivity(new Intent(MainActivity.this, WebActivity.class).putExtra("id", p.id));
                        else startActivity(new Intent(MainActivity.this, ChannelsActivity.class).putExtra("id", p.id));
                    }
                });
            }
        }).start();
    }

    private void options(final int pos) {
        final Playlist p = items.get(pos);
        final boolean py = Playlist.PY.equals(p.type);
        String[] o = py ? new String[]{"فتح", "تعديل", "نسخ الرابط", "تشغيل الملف من جديد", "حذف", "تشغيل وعرض الناتج"}
                : new String[]{"فتح", "تعديل", "نسخ الرابط", "تحديث القائمة من السيرفر", "حذف"};
        new AlertDialog.Builder(this, Util.DLG).setTitle(p.name).setItems(o, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                if (w == 5) runPy(p);
                else if (w == 0) open(p);
                else if (w == 1) edit(p, p.type);
                else if (w == 2) Util.copy(MainActivity.this, p.shareText());
                else if (w == 3) { Loader.cacheFile(MainActivity.this, p).delete(); if (Repo.playlist != null && p.id.equals(Repo.playlist.id)) Repo.result = null; open(p); }
                else confirmDelete(pos);
            }
        }).show();
    }

    /** Runs a Python playlist and shows everything it printed. */
    private void runPy(final Playlist p) {
        final AlertDialog wait = new AlertDialog.Builder(this, Util.DLG).setTitle(p.name)
                .setMessage("جاري تشغيل ملف بايثون…").setCancelable(false).show();
        new Thread(new Runnable() {
            public void run() {
                String out;
                try { out = Py.run(MainActivity.this, p, Py.workDir(MainActivity.this, p)); }
                catch (Throwable e) { out = "خطأ: " + e; }
                final String text = out;
                runOnUiThread(new Runnable() {
                    public void run() {
                        try { wait.dismiss(); } catch (Exception ignored) { }
                        if (!isFinishing()) showOutput(MainActivity.this, p.name, text);
                    }
                });
            }
        }).start();
    }

    public static void showOutput(final Activity a, String title, final String text) {
        final String t = text == null || text.trim().length() == 0 ? "(الملف ما طبع أي شي)" : text;
        TextView tv = new TextView(a);
        tv.setText(t);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(13);
        tv.setTextIsSelectable(true);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextDirection(View.TEXT_DIRECTION_LTR);
        int pad = (int) (16 * a.getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad, pad, pad);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(tv);
        new AlertDialog.Builder(a, Util.DLG).setTitle("ناتج بايثون: " + title).setView(sv)
                .setPositiveButton("إغلاق", null)
                .setNeutralButton("نسخ", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { Util.copy(a, t); }
                }).show();
    }

    private void confirmDelete(final int pos) {
        final Playlist p = items.get(pos);
        new AlertDialog.Builder(this, Util.DLG).setTitle("حذف القائمة").setMessage("متأكد تبي تحذف \"" + p.name + "\"؟")
                .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        items.remove(pos);
                        Store.save(MainActivity.this, items);
                        Loader.cacheFile(MainActivity.this, p).delete();
                        deleteLocalCopy(p.url);
                        new File(getFilesDir(), "py_" + p.id + ".py").delete();
                        if (Repo.playlist != null && p.id.equals(Repo.playlist.id)) { Repo.playlist = null; Repo.result = null; }
                        reload();
                    }
                }).setNegativeButton("إلغاء", null).show();
    }

    private void deleteLocalCopy(String url) {
        String prefix = "file://" + getFilesDir().getAbsolutePath();
        if (url != null && url.startsWith(prefix)) new File(Uri.parse(url).getPath()).delete();
    }

    private void edit(final Playlist p, final String type) {
        if (p == null && items.size() >= Store.MAX) { Util.toast(this, "وصلت الحد الأقصى (" + Store.MAX + " قائمة)"); return; }
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_edit, null);
        dlgName = (EditText) v.findViewById(R.id.dName);
        dlgUrl = (EditText) v.findViewById(R.id.dUrl);
        dlgUser = (EditText) v.findViewById(R.id.dUser);
        dlgPass = (EditText) v.findViewById(R.id.dPass);
        dlgMac = (EditText) v.findViewById(R.id.dMac);
        TextView lUrl = (TextView) v.findViewById(R.id.lUrl);
        dlgType = type;
        boolean x = Playlist.XTREAM.equals(type), st = Playlist.STALKER.equals(type), ln = Playlist.LINK.equals(type);
        boolean py = Playlist.PY.equals(type);
        String title;
        if (x) { title = "اشتراك Xtream"; lUrl.setText("رابط السيرفر (مع البورت)"); dlgUrl.setHint("http://server.com:8080"); }
        else if (st) { title = "بورتال Stalker"; lUrl.setText("رابط البورتال"); dlgUrl.setHint("http://portal.com:8080/c/"); }
        else if (py) { title = "ملف بايثون"; lUrl.setText("رابط ملف بايثون (.py) أو ملف من الجهاز"); dlgUrl.setHint("http://.../script.py"); }
        else if (ln) { title = "رابط بث مباشر"; lUrl.setText("رابط القناة / الفيديو"); dlgUrl.setHint("http://.../live.m3u8"); }
        else { title = "قائمة M3U"; lUrl.setText("رابط M3U أو ملف من الجهاز"); }
        int ux = x ? View.VISIBLE : View.GONE, um = st ? View.VISIBLE : View.GONE;
        v.findViewById(R.id.lUser).setVisibility(ux); dlgUser.setVisibility(ux);
        v.findViewById(R.id.lPass).setVisibility(ux); dlgPass.setVisibility(ux);
        v.findViewById(R.id.lMac).setVisibility(um); dlgMac.setVisibility(um);
        View pickBtn = v.findViewById(R.id.dPick);
        pickBtn.setVisibility(Playlist.M3U.equals(type) || py ? View.VISIBLE : View.GONE);
        if (py) ((TextView) pickBtn).setText("اختيار ملف بايثون من الجهاز");
        if (p != null) {
            dlgName.setText(p.name); dlgUrl.setText(p.url);
            dlgUser.setText(p.user); dlgPass.setText(p.pass); dlgMac.setText(p.mac);
        } else if (st) dlgMac.setText("00:1A:79:");
        pickBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View z) { pick(); }
        });
        final AlertDialog d = new AlertDialog.Builder(this, Util.DLG)
                .setTitle((p == null ? "إضافة " : "تعديل ") + title).setView(v)
                .setPositiveButton("حفظ", null).setNegativeButton("إلغاء", null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View z) { if (save(p, type)) d.dismiss(); }
                });
            }
        });
        d.show();
    }

    /** Fills Xtream fields when the user pastes a full get.php / player_api.php link. */
    private static String[] parseXtream(String url) {
        try {
            Uri u = Uri.parse(url);
            String us = u.getQueryParameter("username"), pw = u.getQueryParameter("password");
            if (us != null && pw != null) return new String[]{Xtream.base(url), us, pw};
        } catch (Exception ignored) { }
        return null;
    }

    private boolean save(Playlist p, String type) {
        String name = dlgName.getText().toString().trim();
        String url = dlgUrl.getText().toString().trim();
        String user = dlgUser.getText().toString().trim();
        String pass = dlgPass.getText().toString().trim();
        String mac = dlgMac.getText().toString().trim();
        if (url.length() == 0) { Util.toast(this, Playlist.M3U.equals(type) || Playlist.PY.equals(type) ? "حط الرابط أو اختر ملف" : "حط الرابط"); return false; }
        if (!url.contains("://") && !url.startsWith("/")) url = "http://" + url;
        if (Playlist.XTREAM.equals(type)) {
            String[] px = parseXtream(url);
            if (px != null) { url = px[0]; if (user.length() == 0) user = px[1]; if (pass.length() == 0) pass = px[2]; }
            else url = Xtream.base(url);
            if (user.length() == 0 || pass.length() == 0) { Util.toast(this, "حط اسم المستخدم وكلمة المرور"); return false; }
        } else if (Playlist.STALKER.equals(type)) {
            mac = Stalker.normMac(mac);
            if (!mac.matches("([0-9A-F]{2}:){5}[0-9A-F]{2}")) { Util.toast(this, "عنوان الماك غير صحيح"); return false; }
        }
        if (name.length() == 0) name = (Playlist.LINK.equals(type) ? "رابط " : Playlist.PY.equals(type) ? "بايثون " : "قائمة ") + (items.size() + (p == null ? 1 : 0));
        if (p == null) {
            p = new Playlist();
            p.id = String.valueOf(System.currentTimeMillis());
            items.add(p);
        } else {
            for (Playlist x : items) if (x.id.equals(p.id)) p = x;
            if (!url.equals(p.url) || !user.equals(p.user) || !pass.equals(p.pass) || !mac.equals(p.mac)) {
                Loader.cacheFile(this, p).delete();
                if (Repo.playlist != null && p.id.equals(Repo.playlist.id)) Repo.result = null;
            }
        }
        p.type = type;
        p.name = name;
        p.url = url;
        p.user = Playlist.XTREAM.equals(type) ? user : "";
        p.pass = Playlist.XTREAM.equals(type) ? pass : "";
        p.mac = Playlist.STALKER.equals(type) ? mac : "";
        Store.save(this, items);
        reload();
        if (url.startsWith("/") && Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 5);
        }
        Util.toast(this, "تم الحفظ");
        return true;
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(i, Playlist.PY.equals(dlgType) ? "اختر ملف بايثون" : "اختر ملف M3U"), REQ_PICK);
        } catch (Exception e) {
            Util.toast(this, "ما فيه مدير ملفات بالجهاز، اكتب مسار الملف يدوياً مثل /sdcard/list.m3u");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null || dlgUrl == null) return;
        Uri uri = data.getData();
        try {
            File f = new File(getFilesDir(), "local_" + System.currentTimeMillis() + (Playlist.PY.equals(dlgType) ? ".py" : ".m3u"));
            InputStream in = getContentResolver().openInputStream(uri);
            OutputStream out = new FileOutputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close();
            in.close();
            dlgUrl.setText("file://" + f.getAbsolutePath());
            if (dlgName.getText().toString().trim().length() == 0) {
                String dn = displayName(uri);
                if (dn != null) {
                    int dot = dn.lastIndexOf('.');
                    dlgName.setText(dot > 0 ? dn.substring(0, dot) : dn);
                }
            }
            Util.toast(this, "تم اختيار الملف");
        } catch (Exception e) {
            Util.toast(this, "تعذر قراءة الملف");
        }
    }

    private String displayName(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
        return uri.getLastPathSegment();
    }

    private class PlAdapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int p) { return items.get(p); }
        @Override public long getItemId(int p) { return p; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            if (cv == null) cv = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_playlist, parent, false);
            Playlist p = items.get(pos);
            ((TextView) cv.findViewById(R.id.num)).setText(String.valueOf(pos + 1));
            ((TextView) cv.findViewById(R.id.title)).setText(p.name);
            ((TextView) cv.findViewById(R.id.sub)).setText(p.subtitle());
            ((TextView) cv.findViewById(R.id.type)).setText(p.typeLabel());
            return cv;
        }
    }
}
