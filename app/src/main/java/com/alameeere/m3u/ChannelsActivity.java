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
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class ChannelsActivity extends Activity {
    private Playlist pl;
    private ListView groupsLv, chLv;
    private TextView status, hint;
    private View prog, tabs;
    private Button tabLive, tabMovies, tabSeries;
    private EditText search;
    private TextAdapter gAdapter;
    private ChannelAdapter cAdapter;
    private final List<String> groupKeys = new ArrayList<>();
    private String shownTitle = "";
    private final Handler h = new Handler();
    private int pendingGroup = -1;

    /** Current section: القنوات / الأفلام / المسلسلات. */
    private String kind = Channel.LIVE;
    private Loader.Section sec;
    private final Set<String> loadingGroups = new HashSet<>();

    /** Episodes of an opened series are shown in place of the series list. */
    private boolean inEpisodes;
    private List<Channel> backList;
    private int backPos;
    private String backTitle;
    private Channel openingSeries;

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
        hint = (TextView) findViewById(R.id.hint);
        prog = findViewById(R.id.prog);
        tabs = findViewById(R.id.tabs);
        tabLive = (Button) findViewById(R.id.tabLive);
        tabMovies = (Button) findViewById(R.id.tabMovies);
        tabSeries = (Button) findViewById(R.id.tabSeries);
        search = (EditText) findViewById(R.id.search);
        gAdapter = new TextAdapter(this);
        cAdapter = new ChannelAdapter(this);
        groupsLv.setAdapter(gAdapter);
        chLv.setAdapter(cAdapter);

        tab(tabLive, Channel.LIVE);
        tab(tabMovies, Channel.MOVIE);
        tab(tabSeries, Channel.SERIES);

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

    private void tab(Button b, final String k) {
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showSection(k, true); }
        });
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
                            if (e instanceof Py.Output) MainActivity.showOutput(ChannelsActivity.this, pl.name, ((Py.Output) e).text);
                        }
                    });
                }
            }
        }).start();
    }

    private void show(Loader.Result r) {
        prog.setVisibility(View.GONE);
        loadingGroups.clear();
        tabLive.setVisibility(r.live.isEmpty() ? View.GONE : View.VISIBLE);
        tabMovies.setVisibility(r.movies.isEmpty() ? View.GONE : View.VISIBLE);
        tabSeries.setVisibility(r.series.isEmpty() ? View.GONE : View.VISIBLE);
        int n = (r.live.isEmpty() ? 0 : 1) + (r.movies.isEmpty() ? 0 : 1) + (r.series.isEmpty() ? 0 : 1);
        tabs.setVisibility(n > 1 ? View.VISIBLE : View.GONE);
        String k = kind;
        if (r.get(k).isEmpty()) k = !r.live.isEmpty() ? Channel.LIVE : !r.movies.isEmpty() ? Channel.MOVIE : Channel.SERIES;
        showSection(k, false);
    }

    private static String noun(String k) {
        if (Channel.MOVIE.equals(k)) return "فيلم";
        if (Channel.SERIES.equals(k)) return "مسلسل";
        return "قناة";
    }

    private void markTab(Button b, boolean on) {
        b.setBackgroundResource(on ? R.drawable.btn_gold : R.drawable.btn);
        b.setTextColor(on ? 0xFF000000 : 0xFFFFFFFF);
    }

    private void showSection(String k, boolean focusGroups) {
        Loader.Result r = Repo.result;
        if (r == null) return;
        kind = k;
        sec = r.get(k);
        inEpisodes = false;
        markTab(tabLive, Channel.LIVE.equals(k));
        markTab(tabMovies, Channel.MOVIE.equals(k));
        markTab(tabSeries, Channel.SERIES.equals(k));
        search.setText("");
        search.setHint("بحث عن " + noun(k) + "…");
        hint.setText(Channel.SERIES.equals(k) ? "اضغط على المسلسل لعرض الحلقات  ·  رجوع = قائمة المسلسلات"
                : "ضغطة مطوّلة على " + (Channel.LIVE.equals(k) ? "القناة" : "الفيلم") + " = نسخ الرابط");

        groupKeys.clear();
        List<String> labels = new ArrayList<>();
        boolean hasAll = !sec.all.isEmpty();
        if (hasAll) {
            groupKeys.add(null);
            labels.add("الكل (" + sec.all.size() + ")");
        }
        for (Map.Entry<String, List<Channel>> e : sec.groups.entrySet()) {
            groupKeys.add(e.getKey());
            boolean lazy = sec.lazy.containsKey(e.getKey());
            labels.add(lazy ? e.getKey() : e.getKey() + " (" + e.getValue().size() + ")");
        }
        gAdapter.current = -1;
        gAdapter.set(labels);
        status.setText(sec.lazy.isEmpty() ? sec.all.size() + " " + noun(k) + "  ·  " + sec.groups.size() + " مجموعة"
                : sec.groups.size() + " مجموعة");
        int start = hasAll && sec.groups.size() > 0 ? 1 : 0;
        cAdapter.set(new ArrayList<Channel>());
        if (!groupKeys.isEmpty()) {
            selectGroup(start);
            groupsLv.setSelection(start);
        }
        if (focusGroups || tabs.getVisibility() != View.VISIBLE) groupsLv.requestFocus();
    }

    private void selectGroup(final int pos) {
        Loader.Result r = Repo.result;
        if (r == null || sec == null || pos < 0 || pos >= groupKeys.size()) return;
        inEpisodes = false;
        final String k = groupKeys.get(pos);
        List<Channel> l = k == null ? sec.all : sec.groups.get(k);
        shownTitle = k == null ? "الكل" : k;
        gAdapter.current = pos;
        groupsLv.setItemChecked(pos, true);
        gAdapter.notifyDataSetChanged();
        cAdapter.set(l);
        chLv.setSelection(0);
        if (k != null && sec.lazy.containsKey(k)) loadGroup(sec, k);
    }

    /** Stalker movies / series: fetch a category's items the first time it is opened. */
    private void loadGroup(final Loader.Section s, final String k) {
        final String url = s.lazy.get(k);
        if (url == null || !loadingGroups.add(url)) return;
        prog.setVisibility(View.VISIBLE);
        status.setText("جاري تحميل " + k + "…");
        new Thread(new Runnable() {
            public void run() {
                List<Channel> items = null;
                String err = null;
                try { items = Stalker.category(ChannelsActivity.this, url, k); } catch (Exception e) { err = e.getMessage(); }
                final List<Channel> res = items;
                final String fail = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loadingGroups.remove(url);
                        if (isFinishing()) return;
                        prog.setVisibility(View.GONE);
                        if (res == null) { status.setText("تعذر تحميل " + k + (fail != null ? ": " + fail : "")); return; }
                        List<Channel> g = s.groups.get(k);
                        if (g == null) return;
                        g.clear();
                        g.addAll(res);
                        s.all.addAll(res);
                        s.lazy.remove(k);
                        if (s != sec) return;
                        int idx = groupKeys.indexOf(k);
                        if (idx >= 0) {
                            List<String> labels = new ArrayList<>();
                            for (int i = 0; i < gAdapter.getCount(); i++) labels.add((String) gAdapter.getItem(i));
                            labels.set(idx, k + " (" + res.size() + ")");
                            gAdapter.set(labels);
                        }
                        status.setText(k + ": " + res.size() + " " + noun(kind));
                        if (!inEpisodes && idx == gAdapter.current) { cAdapter.set(g); chLv.setSelection(0); }
                    }
                });
            }
        }).start();
    }

    private void doSearch() {
        Loader.Result r = Repo.result;
        if (r == null || sec == null) return;
        String q = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        if (q.length() == 0) { if (!inEpisodes) selectGroup(gAdapter.current < 0 ? 0 : gAdapter.current); return; }
        inEpisodes = false;
        List<Channel> out = new ArrayList<>();
        for (Channel c : sec.all) if (c.name != null && c.name.toLowerCase(Locale.getDefault()).contains(q)) out.add(c);
        shownTitle = "بحث: " + q;
        cAdapter.set(out);
        status.setText("نتائج البحث: " + out.size());
    }

    private void play(int pos) {
        Channel c = cAdapter.list().get(pos);
        if (Media.isSeries(c.url)) { openSeries(c, pos); return; }
        Repo.playList = cAdapter.list();
        Repo.playIndex = pos;
        Repo.playTitle = shownTitle;
        startActivity(new Intent(this, PlayerActivity.class));
    }

    private void openSeries(final Channel c, final int pos) {
        if (openingSeries != null) return;
        openingSeries = c;
        prog.setVisibility(View.VISIBLE);
        status.setText("جاري تحميل حلقات " + c.name + "…");
        new Thread(new Runnable() {
            public void run() {
                List<Channel> eps = null;
                String err = null;
                try { eps = Media.episodes(ChannelsActivity.this, c); } catch (Exception e) { err = e.getMessage(); }
                final List<Channel> res = eps;
                final String fail = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        openingSeries = null;
                        if (isFinishing()) return;
                        prog.setVisibility(View.GONE);
                        if (res == null) { status.setText("تعذر تحميل الحلقات" + (fail != null ? ": " + fail : "")); return; }
                        backList = cAdapter.list();
                        backPos = pos;
                        backTitle = shownTitle;
                        inEpisodes = true;
                        shownTitle = c.name;
                        cAdapter.set(res);
                        chLv.setSelection(0);
                        chLv.requestFocus();
                        status.setText(c.name + "  ·  " + res.size() + " حلقة  — رجوع = قائمة المسلسلات");
                    }
                });
            }
        }).start();
    }

    private void chOptions(final int pos) {
        final Channel c = cAdapter.list().get(pos);
        if (Media.isSeries(c.url)) { openSeries(c, pos); return; }
        new AlertDialog.Builder(this, Util.DLG).setTitle(c.name)
                .setItems(new String[]{"تشغيل", "نسخ الرابط"}, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (w == 0) play(pos); else Util.copyChannel(ChannelsActivity.this, c);
                    }
                }).show();
    }

    @Override
    public void onBackPressed() {
        if (inEpisodes && backList != null) {
            inEpisodes = false;
            shownTitle = backTitle;
            cAdapter.set(backList);
            chLv.setSelection(backPos);
            chLv.requestFocus();
            status.setText(backList.size() + " " + noun(kind));
            return;
        }
        super.onBackPressed();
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
