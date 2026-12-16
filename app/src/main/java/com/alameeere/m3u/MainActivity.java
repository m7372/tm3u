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
    private EditText dlgName, dlgUrl;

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
        findViewById(R.id.btnAdd).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { edit(null); }
        });
        findViewById(R.id.btnUpdate).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { Updater.check(MainActivity.this, false); }
        });
        Updater.autoCheck(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
        if (items.isEmpty()) findViewById(R.id.btnAdd).requestFocus();
        else list.requestFocus();
    }

    private void reload() {
        items = Store.load(this);
        adapter.notifyDataSetChanged();
        count.setText("قوائمي (" + items.size() + " / " + Store.MAX + ")");
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_MENU) {
            int pos = list.getSelectedItemPosition();
            if (pos >= 0 && pos < items.size()) { options(pos); return true; }
        }
        return super.onKeyDown(k, e);
    }

    private void open(Playlist p) {
        startActivity(new Intent(this, ChannelsActivity.class).putExtra("id", p.id));
    }

    private void options(final int pos) {
        final Playlist p = items.get(pos);
        String[] o = {"فتح", "تعديل الاسم / الرابط", "نسخ الرابط", "تحديث القائمة من السيرفر", "حذف"};
        new AlertDialog.Builder(this, Util.DLG).setTitle(p.name).setItems(o, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                if (w == 0) open(p);
                else if (w == 1) edit(p);
                else if (w == 2) Util.copy(MainActivity.this, p.url);
                else if (w == 3) { Loader.cacheFile(MainActivity.this, p).delete(); if (Repo.playlist != null && p.id.equals(Repo.playlist.id)) Repo.result = null; open(p); }
                else confirmDelete(pos);
            }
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
                        if (Repo.playlist != null && p.id.equals(Repo.playlist.id)) { Repo.playlist = null; Repo.result = null; }
                        reload();
                    }
                }).setNegativeButton("إلغاء", null).show();
    }

    private void deleteLocalCopy(String url) {
        String prefix = "file://" + getFilesDir().getAbsolutePath();
        if (url != null && url.startsWith(prefix)) new File(Uri.parse(url).getPath()).delete();
    }

    private void edit(final Playlist p) {
        if (p == null && items.size() >= Store.MAX) { Util.toast(this, "وصلت الحد الأقصى (" + Store.MAX + " قائمة)"); return; }
        View v = LayoutInflater.from(this).inflate(R.layout.dialog_edit, null);
        dlgName = (EditText) v.findViewById(R.id.dName);
        dlgUrl = (EditText) v.findViewById(R.id.dUrl);
        if (p != null) { dlgName.setText(p.name); dlgUrl.setText(p.url); }
        v.findViewById(R.id.dPick).setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { pick(); }
        });
        final AlertDialog d = new AlertDialog.Builder(this, Util.DLG)
                .setTitle(p == null ? "إضافة قائمة جديدة" : "تعديل القائمة").setView(v)
                .setPositiveButton("حفظ", null).setNegativeButton("إلغاء", null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View x) { if (save(p)) d.dismiss(); }
                });
            }
        });
        d.show();
    }

    private boolean save(Playlist p) {
        String name = dlgName.getText().toString().trim();
        String url = dlgUrl.getText().toString().trim();
        if (url.length() == 0) { Util.toast(this, "حط رابط القائمة أو اختر ملف"); return false; }
        if (!url.contains("://") && !url.startsWith("/")) url = "http://" + url;
        if (name.length() == 0) name = "قائمة " + (items.size() + (p == null ? 1 : 0));
        if (p == null) {
            p = new Playlist();
            p.id = String.valueOf(System.currentTimeMillis());
            items.add(p);
        } else {
            for (Playlist x : items) if (x.id.equals(p.id)) p = x;
            if (!url.equals(p.url)) {
                Loader.cacheFile(this, p).delete();
                if (Repo.playlist != null && p.id.equals(Repo.playlist.id)) Repo.result = null;
            }
        }
        p.name = name;
        p.url = url;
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
            startActivityForResult(Intent.createChooser(i, "اختر ملف M3U"), REQ_PICK);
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
            File f = new File(getFilesDir(), "local_" + System.currentTimeMillis() + ".m3u");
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
            ((TextView) cv.findViewById(R.id.sub)).setText(p.isLocal() ? "ملف محلي من الجهاز" : p.url);
            return cv;
        }
    }
}
