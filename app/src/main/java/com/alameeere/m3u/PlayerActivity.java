package com.alameeere.m3u;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.Util;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.rtmp.RtmpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.dash.DashMediaSource;
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.rtsp.RtspMediaSource;
import androidx.media3.exoplayer.smoothstreaming.SsMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class PlayerActivity extends Activity {
    static final int T_HLS = 0, T_DASH = 1, T_SS = 2, T_RTSP = 3, T_RTSP_TCP = 4, T_RTMP = 5, T_PROG = 6;
    static final int[] MODES = {AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_FILL, AspectRatioFrameLayout.RESIZE_MODE_ZOOM};
    static final String[] MODE_NAMES = {"ملاءمة", "تمديد كامل", "تكبير"};
    static final int TS_FLAGS = DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS;

    private ExoPlayer player;
    private PlayerView pv;
    private View top, bottom, panel, loading, wm;
    private TextView name, sub, badge, status, pTitle;
    private ListView pList;
    private Button bResize, bList;
    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;

    private Channel cur;
    private int[] plan = {T_PROG};
    private int attempt, retries, mode;
    private boolean errorShown;

    private int panelMode;
    private List<Playlist> panelPls = new ArrayList<>();
    private final List<String> panelKeys = new ArrayList<>();
    private TextAdapter tAdapter;
    private ChannelAdapter cAdapter;

    private final Runnable hideRun = new Runnable() { public void run() { hideControls(); } };
    private final Runnable retryRun = new Runnable() { public void run() { start(); } };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setContentView(R.layout.activity_player);
        pv = (PlayerView) findViewById(R.id.pv);
        top = findViewById(R.id.top);
        bottom = findViewById(R.id.bottom);
        panel = findViewById(R.id.panel);
        loading = findViewById(R.id.loading);
        wm = findViewById(R.id.wm);
        name = (TextView) findViewById(R.id.name);
        sub = (TextView) findViewById(R.id.sub);
        badge = (TextView) findViewById(R.id.badge);
        status = (TextView) findViewById(R.id.status);
        pTitle = (TextView) findViewById(R.id.pTitle);
        pList = (ListView) findViewById(R.id.pList);
        bResize = (Button) findViewById(R.id.bResize);
        bList = (Button) findViewById(R.id.bList);

        prefs = getSharedPreferences("set", MODE_PRIVATE);
        mode = Math.max(0, Math.min(MODES.length - 1, prefs.getInt("resize", 0)));
        pv.setResizeMode(MODES[mode]);
        bResize.setText("تمديد: " + MODE_NAMES[mode]);

        pv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (panel.getVisibility() == View.VISIBLE) hidePanel();
                else if (controlsVisible()) hideControls(); else showControls();
            }
        });
        click(R.id.bPrev, new Runnable() { public void run() { playIndex(Repo.playIndex - 1); } });
        click(R.id.bNext, new Runnable() { public void run() { playIndex(Repo.playIndex + 1); } });
        click(R.id.bList, new Runnable() { public void run() { openPanel(); } });
        click(R.id.bQuality, new Runnable() { public void run() { qualityDialog(); } });
        click(R.id.bResize, new Runnable() { public void run() { cycleResize(); } });
        click(R.id.bCopy, new Runnable() { public void run() { if (cur != null) com.alameeere.m3u.Util.copyChannel(PlayerActivity.this, cur); } });
        click(R.id.pPlaylists, new Runnable() { public void run() { showPlaylists(); } });
        click(R.id.pGroups, new Runnable() { public void run() { showGroups(); } });

        tAdapter = new TextAdapter(this);
        cAdapter = new ChannelAdapter(this);
        pList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { panelClick(pos); }
        });

        if (Repo.playList == null || Repo.playList.isEmpty()) { finish(); return; }
        initPlayer();
        playIndex(Repo.playIndex);
    }

    private void click(int id, final Runnable r) {
        findViewById(id).setOnClickListener(new View.OnClickListener() { public void onClick(View v) { r.run(); } });
    }

    private void initPlayer() {
        DefaultTrackSelector selector = new DefaultTrackSelector(this);
        DefaultLoadControl lc = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(10000, 30000, 1000, 2000)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();
        DefaultRenderersFactory rf = new DefaultRenderersFactory(this).setEnableDecoderFallback(true);
        player = new ExoPlayer.Builder(this, rf).setTrackSelector(selector).setLoadControl(lc).build();
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                loading.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) {
                    retries = 0;
                    errorShown = false;
                    status.setVisibility(View.GONE);
                    updateBadge();
                } else if (state == Player.STATE_ENDED) {
                    // live stream dropped: reconnect
                    h.postDelayed(retryRun, 800);
                }
            }
            @Override public void onIsPlayingChanged(boolean playing) {
                wm.animate().alpha(playing ? 0f : 0.35f).setDuration(playing ? 900 : 300).start();
            }
            @Override public void onVideoSizeChanged(VideoSize vs) { updateBadge(); }
            @Override public void onTracksChanged(Tracks t) { updateBadge(); }
            @Override public void onPlayerError(PlaybackException e) { handleError(e); }
        });
        pv.setPlayer(player);
    }

    private void playIndex(int i) {
        List<Channel> l = Repo.playList;
        if (l == null || l.isEmpty()) return;
        if (i < 0) i = l.size() - 1;
        if (i >= l.size()) i = 0;
        Repo.playIndex = i;
        cur = l.get(i);
        name.setText(cur.name);
        sub.setText((i + 1) + " / " + l.size() + "   ·   " + (cur.group != null ? cur.group : Repo.playTitle));
        attempt = 0;
        retries = 0;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO).setForceLowestBitrate(lowQ()).build());
        showControls();
        if (Stalker.is(cur.url)) {
            final Channel target = cur;
            player.stop();
            target.play = null;
            badge.setText("جاري تجهيز الرابط…");
            loading.setVisibility(View.VISIBLE);
            new Thread(new Runnable() {
                public void run() {
                    String u;
                    try { u = Stalker.resolve(PlayerActivity.this, target.url); } catch (Exception e) { u = null; }
                    final String res = u;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (isFinishing() || cur != target) return;
                            if (res == null || res.length() == 0) {
                                loading.setVisibility(View.GONE);
                                showStatus("تعذر تجهيز رابط القناة من البورتال");
                                return;
                            }
                            target.play = res;
                            plan = plan(res);
                            start();
                        }
                    });
                }
            }).start();
            return;
        }
        cur.play = null;
        plan = plan(cur.url);
        start();
    }

    private void start() {
        h.removeCallbacks(retryRun);
        if (cur == null || player == null) return;
        if (Stalker.is(cur.url) && cur.play == null) return;
        errorShown = false;
        status.setVisibility(View.GONE);
        badge.setText("جاري التحميل…");
        loading.setVisibility(View.VISIBLE);
        wm.animate().cancel();
        wm.setAlpha(0.35f);
        player.setMediaSource(build(cur, plan[attempt]));
        player.prepare();
        player.setPlayWhenReady(true);
    }

    private static int guess(String url) {
        String l = url.toLowerCase(Locale.US);
        if (l.startsWith("rtmp")) return T_RTMP;
        if (l.startsWith("rtsp")) return T_RTSP;
        int t = Util.inferContentType(Uri.parse(url));
        if (t == C.CONTENT_TYPE_HLS) return T_HLS;
        if (t == C.CONTENT_TYPE_DASH) return T_DASH;
        if (t == C.CONTENT_TYPE_SS) return T_SS;
        if (l.contains("m3u8") || l.contains("/hls/") || l.contains("type=hls")) return T_HLS;
        if (l.contains(".mpd")) return T_DASH;
        return T_PROG;
    }

    private static int[] plan(String url) {
        switch (guess(url)) {
            case T_HLS: return new int[]{T_HLS, T_PROG};
            case T_DASH: return new int[]{T_DASH, T_PROG};
            case T_SS: return new int[]{T_SS, T_PROG};
            case T_RTSP: return new int[]{T_RTSP, T_RTSP_TCP};
            case T_RTMP: return new int[]{T_RTMP};
            default: return new int[]{T_PROG, T_HLS};
        }
    }

    private DefaultExtractorsFactory extractors() {
        return new DefaultExtractorsFactory().setTsExtractorFlags(TS_FLAGS).setConstantBitrateSeekingEnabled(true);
    }

    private MediaSource build(Channel c, int type) {
        Map<String, String> hd = new HashMap<>();
        if (c.ref != null && c.ref.length() > 0) hd.put("Referer", c.ref);
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(c.ua != null && c.ua.length() > 0 ? c.ua : App.UA)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(12000)
                .setReadTimeoutMs(20000)
                .setDefaultRequestProperties(hd);
        DataSource.Factory ds = new DefaultDataSource.Factory(this, http);
        MediaItem item = MediaItem.fromUri(Uri.parse(c.playUrl()));
        switch (type) {
            case T_HLS:
                return new HlsMediaSource.Factory(ds)
                        .setExtractorFactory(new DefaultHlsExtractorFactory(TS_FLAGS, true))
                        .setAllowChunklessPreparation(true)
                        .createMediaSource(item);
            case T_DASH: return new DashMediaSource.Factory(ds).createMediaSource(item);
            case T_SS: return new SsMediaSource.Factory(ds).createMediaSource(item);
            case T_RTSP: return new RtspMediaSource.Factory().createMediaSource(item);
            case T_RTSP_TCP: return new RtspMediaSource.Factory().setForceUseRtpTcp(true).createMediaSource(item);
            case T_RTMP: return new ProgressiveMediaSource.Factory(new RtmpDataSource.Factory(), extractors()).createMediaSource(item);
            default: return new ProgressiveMediaSource.Factory(ds, extractors()).createMediaSource(item);
        }
    }

    private void handleError(PlaybackException e) {
        int code = e.errorCode;
        if (code == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }
        boolean parsing = code >= 3000 && code < 4000;
        boolean network = code >= 2000 && code < 3000;
        if (parsing && attempt < plan.length - 1) { attempt++; start(); return; }
        if (network && code != PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && retries < 5) {
            retries++;
            showStatus("انقطع الاتصال… إعادة المحاولة " + retries);
            h.postDelayed(retryRun, 1200L * retries);
            return;
        }
        if (attempt < plan.length - 1) { attempt++; start(); return; }
        loading.setVisibility(View.GONE);
        String msg;
        if (code >= 4000 && code < 5000) msg = "جهازك ما يدعم ترميز هذي القناة";
        else if (code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) msg = "السيرفر رفض الاتصال (الرابط منتهي أو محظور)";
        else if (network) msg = "تعذر الاتصال بالسيرفر";
        else msg = "تعذر تشغيل القناة";
        errorShown = true;
        badge.setText("—");
        showStatus(msg + "\n" + e.getErrorCodeName() + "\nاضغط OK لإعادة المحاولة");
    }

    private void showStatus(String s) {
        status.setText(s);
        status.setVisibility(View.VISIBLE);
    }

    // ---------- quality badge ----------
    private static String qname(int w, int hh) {
        if (w >= 3800 || hh >= 2100) return "4K UHD";
        if (w >= 2500 || hh >= 1400) return "2K QHD";
        if (w >= 1900 || hh >= 1000) return "FHD 1080p";
        if (w >= 1260 || hh >= 700) return "HD 720p";
        return "SD " + hh + "p";
    }

    private static String codec(Format f) {
        String m = f.sampleMimeType;
        if (m == null) return null;
        if (m.contains("avc")) return "H.264";
        if (m.contains("hevc")) return "H.265";
        if (m.contains("av01")) return "AV1";
        if (m.contains("vp9")) return "VP9";
        if (m.contains("mpeg2")) return "MPEG-2";
        if (m.contains("mp4v")) return "MPEG-4";
        return null;
    }

    private static int bitrate(Format f) {
        if (f.bitrate > 0) return f.bitrate;
        if (f.peakBitrate > 0) return f.peakBitrate;
        return f.averageBitrate;
    }

    private void updateBadge() {
        if (player == null) return;
        Format f = player.getVideoFormat();
        VideoSize vs = player.getVideoSize();
        int w = vs.width > 0 ? vs.width : (f != null ? f.width : 0);
        int hh = vs.height > 0 ? vs.height : (f != null ? f.height : 0);
        if (w <= 0 || hh <= 0) {
            if (player.getPlaybackState() == Player.STATE_READY)
                badge.setText(player.getAudioFormat() != null ? "صوت فقط" : "…");
            return;
        }
        StringBuilder s = new StringBuilder(qname(w, hh)).append("  ·  ").append(w).append("×").append(hh);
        if (f != null) {
            if (f.frameRate > 0) s.append("  ·  ").append(Math.round(f.frameRate)).append("fps");
            int br = bitrate(f);
            if (br > 0) s.append("  ·  ").append(String.format(Locale.US, "%.1f Mbps", br / 1e6));
            String cd = codec(f);
            if (cd != null) s.append("  ·  ").append(cd);
        }
        badge.setText(s);
    }

    // ---------- quality menu ----------
    /** Plays the lowest quality by default (fastest start, least buffering). */
    private boolean lowQ() { return prefs == null || prefs.getBoolean("lowq", true); }

    private void qualityDialog() {
        final List<Tracks.Group> gs = new ArrayList<>();
        final List<Integer> idx = new ArrayList<>();
        final List<Format> fs = new ArrayList<>();
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_VIDEO) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                gs.add(g); idx.add(i); fs.add(g.getTrackFormat(i));
            }
        }
        if (fs.size() <= 1) {
            com.alameeere.m3u.Util.toast(this, "هذي القناة لها جودة وحدة فقط: " + badge.getText());
            return;
        }
        final List<Integer> order = new ArrayList<>();
        for (int i = 0; i < fs.size(); i++) order.add(i);
        Collections.sort(order, new Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                int d = fs.get(b).height - fs.get(a).height;
                return d != 0 ? d : bitrate(fs.get(b)) - bitrate(fs.get(a));
            }
        });
        Format curF = player.getVideoFormat();
        final boolean low = lowQ();
        String[] labels = new String[order.size() + 2];
        labels[0] = "أقل جودة دائماً" + (low ? "   ✓" : "");
        labels[1] = "تلقائي (حسب سرعة النت)" + (low ? "" : "   ✓");
        for (int k = 0; k < order.size(); k++) {
            Format f = fs.get(order.get(k));
            String l = f.width > 0 ? qname(f.width, f.height) + "   " + f.width + "×" + f.height : "جودة " + (k + 1);
            int br = bitrate(f);
            if (br > 0) l += "   " + String.format(Locale.US, "%.1f Mbps", br / 1e6);
            if (curF != null && curF.width == f.width && curF.height == f.height && bitrate(curF) == br) l += "   (الحالية)";
            labels[k + 2] = l;
        }
        new AlertDialog.Builder(this, com.alameeere.m3u.Util.DLG).setTitle("اختيار الجودة")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        TrackSelectionParameters.Builder pb = player.getTrackSelectionParameters().buildUpon();
                        if (w <= 1) {
                            prefs.edit().putBoolean("lowq", w == 0).apply();
                            pb.clearOverridesOfType(C.TRACK_TYPE_VIDEO).setForceLowestBitrate(w == 0);
                        } else {
                            pb.setForceLowestBitrate(false);
                            int i = order.get(w - 2);
                            pb.setOverrideForType(new TrackSelectionOverride(gs.get(i).getMediaTrackGroup(), idx.get(i)));
                        }
                        player.setTrackSelectionParameters(pb.build());
                    }
                }).show();
    }

    private void cycleResize() {
        mode = (mode + 1) % MODES.length;
        pv.setResizeMode(MODES[mode]);
        bResize.setText("تمديد: " + MODE_NAMES[mode]);
        prefs.edit().putInt("resize", mode).apply();
    }

    // ---------- controls ----------
    private boolean controlsVisible() { return bottom.getVisibility() == View.VISIBLE; }

    private void showControls() {
        top.setVisibility(View.VISIBLE);
        bottom.setVisibility(View.VISIBLE);
        h.removeCallbacks(hideRun);
        h.postDelayed(hideRun, 5000);
    }

    private void hideControls() {
        h.removeCallbacks(hideRun);
        top.setVisibility(View.GONE);
        bottom.setVisibility(View.GONE);
    }

    // ---------- side panel: playlists / groups / channels ----------
    private void openPanel() {
        hideControls();
        panel.setVisibility(View.VISIBLE);
        showChannels(Repo.playList, Repo.playTitle, Repo.playIndex);
    }

    private void hidePanel() { panel.setVisibility(View.GONE); }

    private void showPlaylists() {
        panelMode = 0;
        panelPls = Store.load(this);
        List<String> l = new ArrayList<>();
        int curIdx = -1;
        for (int i = 0; i < panelPls.size(); i++) {
            Playlist p = panelPls.get(i);
            l.add((i + 1) + ".  " + p.name);
            if (Repo.playlist != null && p.id.equals(Repo.playlist.id)) curIdx = i;
        }
        tAdapter.current = curIdx;
        tAdapter.set(l);
        pList.setAdapter(tAdapter);
        pTitle.setText("قوائمي (" + panelPls.size() + ")");
        if (curIdx >= 0) pList.setSelection(curIdx);
        pList.requestFocus();
    }

    private void showGroups() {
        Loader.Result r = Repo.result;
        if (r == null) { showPlaylists(); return; }
        panelMode = 1;
        panelKeys.clear();
        List<String> labels = new ArrayList<>();
        panelKeys.add(null);
        labels.add("الكل (" + r.all.size() + ")");
        int curIdx = -1;
        for (Map.Entry<String, List<Channel>> e : r.groups.entrySet()) {
            if (cur != null && e.getKey().equals(cur.group)) curIdx = panelKeys.size();
            panelKeys.add(e.getKey());
            labels.add(e.getKey() + " (" + e.getValue().size() + ")");
        }
        tAdapter.current = curIdx;
        tAdapter.set(labels);
        pList.setAdapter(tAdapter);
        pTitle.setText(Repo.playlist != null ? Repo.playlist.name : "المجموعات");
        if (curIdx >= 0) pList.setSelection(curIdx);
        pList.requestFocus();
    }

    private void showChannels(List<Channel> l, String title, int sel) {
        panelMode = 2;
        cAdapter.current = cur != null ? cur.url : null;
        cAdapter.set(l);
        pList.setAdapter(cAdapter);
        pTitle.setText(title);
        pList.setSelection(Math.max(0, sel));
        pList.requestFocus();
    }

    private void panelClick(int pos) {
        if (panelMode == 0) {
            loadPlaylist(panelPls.get(pos));
        } else if (panelMode == 1) {
            String k = panelKeys.get(pos);
            List<Channel> l = k == null ? Repo.result.all : Repo.result.groups.get(k);
            showChannels(l, k == null ? "كل القنوات" : k, 0);
        } else {
            Repo.playList = cAdapter.list();
            Repo.playTitle = pTitle.getText().toString();
            hidePanel();
            playIndex(pos);
        }
    }

    private void loadPlaylist(final Playlist p) {
        pTitle.setText("جاري تحميل " + p.name + "…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final Loader.Result r = Loader.load(PlayerActivity.this, p, false);
                    runOnUiThread(new Runnable() {
                        public void run() { Repo.playlist = p; Repo.result = r; showGroups(); }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            pTitle.setText("قوائم M3U");
                            com.alameeere.m3u.Util.toast(PlayerActivity.this, "تعذر تحميل القائمة: " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    // ---------- remote keys ----------
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            int k = e.getKeyCode();
            if (panel.getVisibility() == View.VISIBLE) {
                if (k == KeyEvent.KEYCODE_MENU) { hidePanel(); return true; }
            } else if (controlsVisible()) {
                h.removeCallbacks(hideRun);
                h.postDelayed(hideRun, 6000);
                if (k == KeyEvent.KEYCODE_CHANNEL_UP) { playIndex(Repo.playIndex - 1); return true; }
                if (k == KeyEvent.KEYCODE_CHANNEL_DOWN) { playIndex(Repo.playIndex + 1); return true; }
                if (k == KeyEvent.KEYCODE_MENU) { openPanel(); return true; }
            } else {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                    case KeyEvent.KEYCODE_CHANNEL_UP:
                        playIndex(Repo.playIndex - 1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                    case KeyEvent.KEYCODE_CHANNEL_DOWN:
                        playIndex(Repo.playIndex + 1); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER:
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_NUMPAD_ENTER:
                        if (errorShown) { if (Stalker.is(cur.url)) playIndex(Repo.playIndex); else { attempt = 0; retries = 0; start(); } }
                        else { showControls(); bList.requestFocus(); }
                        return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                    case KeyEvent.KEYCODE_MENU:
                        openPanel(); return true;
                    case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                        player.setPlayWhenReady(!player.getPlayWhenReady()); return true;
                }
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (panel.getVisibility() == View.VISIBLE) {
            if (panelMode == 2) showGroups();
            else if (panelMode == 1) showPlaylists();
            else hidePanel();
        } else if (controlsVisible()) hideControls();
        else super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        pv.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LOW_PROFILE | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override
    protected void onStop() {
        super.onStop();
        h.removeCallbacks(retryRun);
        if (player != null) player.stop();
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        start();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (player != null) { player.release(); player = null; }
        super.onDestroy();
    }
}
