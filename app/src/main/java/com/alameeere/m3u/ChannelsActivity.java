package com.alameeere.m3u;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ChannelsActivity extends Activity {
    private Playlist pl;
    private ListView groupsLv, chLv;
    private TextView status;
    private View prog;
    private EditText search;
    private TextAdapter gAdapter;
    private ChannelAdapter cAdapter;
    private final List<String> groupKeys = new ArrayList<>();
    private String shownTitle = "";
    private final Handler h = new Handler();
    private int pendingGroup = -1;
    private final Runnable groupRun = new Runnable() {
        public void run() { if (pendingGroup >= 0) selectGroup(pendingGroup); }
    };
    private final Runnable searchRun = new Runnable() {
        public void run() { doSearch(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_channels);
        pl = Store.find(this, getIntent().getStringExtra("id"));
        if (pl == null) { finish(); return; }
        ((TextView) findViewById(R.id.title)).setText(pl.name);
        groupsLv = (ListView) findViewById(R.id.groups);
        chLv = (ListView) findViewById(R.id.channels);
        status = (TextView) findViewById(R.id.status);
        prog = findViewById(R.id.prog);
        search = (EditText) findViewById(R.id.search);
        gAdapter = new TextAdapter(this);
        cAdapter = new ChannelAdapter(this);
        groupsLv.setAdapter(gAdapter);
        chLv.setAdapter(cAdapter);

        groupsLv.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                pendingGroup = pos;
                h.removeCallbacks(groupRun);
                h.postDelayed(groupRun, 220);
            }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        groupsLv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                h.removeCallbacks(groupRun);
                selectGroup(pos);
                chLv.requestFocus();
            }
        });
        chLv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { play(pos); }
        });
        chLv.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) { chOptions(pos); return true; }
        });
        findViewById(R.id.btnRefresh).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { load(true); }
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            public void onTextChanged(CharSequence s, int a, int b2, int c) { }
            public void afterTextChanged(Editable s) { h.removeCallbacks(searchRun); h.postDelayed(searchRun, 350); }
        });

        if (Repo.playlist != null && Repo.playlist.id.equals(pl.id) && Repo.result != null) show(Repo.result);
        else load(false);
    }

    private void load(final boolean force) {
        prog.setVisibility(View.VISIBLE);
        status.setText(force ? "جاري تحديث القائمة من السيرفر…" : "جاري تحميل القائمة…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final Loader.Result r = Loader.load(ChannelsActivity.this, pl, force);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (isFinishing()) return;
                            Repo.playlist = pl;
                            Repo.result = r;
                            show(r);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            prog.setVisibility(View.GONE);
                            status.setText("تعذر تحميل القائمة: " + e.getMessage() + "  — تأكد من الرابط واضغط (تحديث القائمة)");
                        }
                    });
                }
            }
        }).start();
    }

    private void show(Loader.Result r) {
        prog.setVisibility(View.GONE);
        groupKeys.clear();
        List<String> labels = new ArrayList<>();
        groupKeys.add(null);
        labels.add("الكل (" + r.all.size() + ")");
        for (Map.Entry<String, List<Channel>> e : r.groups.entrySet()) {
            groupKeys.add(e.getKey());
            labels.add(e.getKey() + " (" + e.getValue().size() + ")");
        }
        gAdapter.set(labels);
        status.setText(r.all.size() + " قناة  ·  " + r.groups.size() + " مجموعة");
        int start = r.groups.size() > 0 ? 1 : 0;
        selectGroup(start);
        groupsLv.setSelection(start);
        groupsLv.requestFocus();
    }

    private void selectGroup(int pos) {
        Loader.Result r = Repo.result;
        if (r == null || pos < 0 || pos >= groupKeys.size()) return;
        String k = groupKeys.get(pos);
        List<Channel> l = k == null ? r.all : r.groups.get(k);
        shownTitle = k == null ? "كل القنوات" : k;
        gAdapter.current = pos;
        groupsLv.setItemChecked(pos, true);
        gAdapter.notifyDataSetChanged();
        cAdapter.set(l);
        chLv.setSelection(0);
    }

    private void doSearch() {
        Loader.Result r = Repo.result;
        if (r == null) return;
        String q = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        if (q.length() == 0) { selectGroup(gAdapter.current < 0 ? 0 : gAdapter.current); return; }
        List<Channel> out = new ArrayList<>();
        for (Channel c : r.all) if (c.name != null && c.name.toLowerCase(Locale.getDefault()).contains(q)) out.add(c);
        shownTitle = "بحث: " + q;
        cAdapter.set(out);
        status.setText("نتائج البحث: " + out.size());
    }

    private void play(int pos) {
        Repo.playList = cAdapter.list();
        Repo.playIndex = pos;
        Repo.playTitle = shownTitle;
        startActivity(new Intent(this, PlayerActivity.class));
    }

    private void chOptions(final int pos) {
        final Channel c = cAdapter.list().get(pos);
        new AlertDialog.Builder(this, Util.DLG).setTitle(c.name)
                .setItems(new String[]{"تشغيل", "نسخ الرابط"}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (w == 0) play(pos); else Util.copyChannel(ChannelsActivity.this, c);
                    }
                }).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Repo.playList != null && Repo.playList == cAdapter.list() && Repo.playIndex < cAdapter.getCount()) {
            Channel c = Repo.playList.get(Repo.playIndex);
            cAdapter.current = c.url;
            cAdapter.notifyDataSetChanged();
            chLv.setSelection(Repo.playIndex);
        }
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
