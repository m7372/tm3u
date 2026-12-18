package com.alameeere.m3u;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONTokener;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Opens a Python file that starts its own web page (http.server, Flask…) inside the app:
 * runs it in the background, shows its page full screen, blocks ads and pop-ups,
 * and sends any video it finds to the app's player (with quality selection).
 */
public class WebActivity extends Activity {
    private static final String[] AD_HOSTS = {
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
            "google-analytics.com", "googletagmanager.com", "googletagservices.com", "amazon-adsystem.com",
            "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "adsterra.com", "adsterratech.com",
            "exoclick.com", "exosrv.com", "juicyads.com", "trafficjunky.net", "trafficstars.com", "tsyndicate.com",
            "adnxs.com", "taboola.com", "outbrain.com", "mgid.com", "revcontent.com", "onclickads.net", "onclkds.com",
            "a-ads.com", "adcash.com", "hilltopads.net", "clickadu.com", "highperformanceformat.com",
            "profitabledisplaynetwork.com", "effectivegatecpm.com", "effectiveratecpm.com", "displayvertising.com",
            "an.yandex.ru", "mc.yandex.ru", "criteo.com", "criteo.net", "pubmatic.com", "rubiconproject.com",
            "openx.net", "adform.net", "smartadserver.com", "zedo.com", "bidvertiser.com", "ad-maven.com", "admaven.com",
            "realsrv.com", "acint.net", "dtscout.com", "histats.com", "yandexadexchange.net", "adskeeper.com",
            "adskeeper.co.uk", "vidoomy.com", "aniview.com", "ads.yahoo.com", "advertising.com", "zeropark.com",
            "richpush.co", "pushame.com", "onesignal.com", "push.express", "monetag.com", "galaksion.com",
            "admitad.com", "clickaine.com", "adspyglass.com", "bebi.com", "whos.amung.us", "cloudfrontads.com",
            "imasdk.googleapis.com", "s.click.aliexpress.com", "betterads.co", "adbro.me", "pemsrv.com", "magsrv.com"
    };
    private static final String[] AD_WORDS = {"popads", "popunder", "popcash", "adserver", "adsystem", "doubleclick",
            "propeller", "adsterra", "exoclick", "onclick", "clickadu", "hilltop", "trafficjunky", "adnetwork"};
    private static final Pattern Q = Pattern.compile("(?<![0-9])(2160|1440|1080|720|576|480|360|240|144)p?(?![0-9])");

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<String, String> media = new LinkedHashMap<>();
    private Playlist pl;
    private WebView web;
    private FrameLayout root;
    private TextView loading;
    private Button bPlay;
    private View fullView;
    private WebChromeClient.CustomViewCallback fullCb;
    private boolean started;
    private int blocked;

    private final Runnable scan = new Runnable() {
        public void run() {
            if (web == null) return;
            web.evaluateJavascript("(function(){var a=[];document.querySelectorAll('video,video source,audio').forEach(function(v){"
                    + "var s=v.currentSrc||v.src;if(s&&s.indexOf('blob:')!==0&&s.indexOf('data:')!==0)a.push(s)});return a.join('\\n')})()",
                    new android.webkit.ValueCallback<String>() {
                        public void onReceiveValue(String v) {
                            try {
                                Object o = new JSONTokener(v).nextValue();
                                if (o instanceof String) for (String s : ((String) o).split("\n")) addMedia(s.trim(), web.getUrl());
                            } catch (Exception ignored) { }
                        }
                    });
            h.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        pl = Store.find(this, getIntent().getStringExtra("id"));
        if (pl == null) { finish(); return; }

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        loading = new TextView(this);
        loading.setText("جاري تشغيل ملف بايثون…\n" + pl.name);
        loading.setTextColor(Color.WHITE);
        loading.setTextSize(18);
        loading.setGravity(Gravity.CENTER);
        loading.setBackgroundColor(Color.BLACK);
        root.addView(loading, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.LEFT);
        int m = dp(10);
        blp.setMargins(m, m, m, m);
        bPlay = btn("▶ المشغل", 0xFFE53935);
        bPlay.setVisibility(View.GONE);
        bPlay.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { chooseMedia(); } });
        Button bOut = btn("الناتج", 0xCC222222);
        bOut.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { MainActivity.showOutput(WebActivity.this, pl.name, Py.output(WebActivity.this)); }
        });
        Button bStop = btn("✕ إيقاف", 0xCC222222);
        bStop.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        bar.addView(bPlay);
        bar.addView(bOut);
        bar.addView(bStop);
        root.addView(bar, blp);
        setContentView(root);

        setupWeb();
        start();
    }

    private Button btn(String t, int color) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(14), dp(6), dp(14), dp(6));
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(18));
        g.setStroke(dp(1), 0x55FFFFFF);
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(38));
        lp.setMargins(dp(4), 0, dp(4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void setupWeb() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        android.webkit.CookieManager.getInstance().setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView v, boolean dialog, boolean user, android.os.Message msg) {
                countBlocked();
                return false; // pop-up windows are ads: never open them
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback cb) {
                if (fullView != null) { cb.onCustomViewHidden(); return; }
                fullView = view;
                fullCb = cb;
                root.addView(view, new FrameLayout.LayoutParams(-1, -1));
            }

            @Override
            public void onHideCustomView() { hideFull(); }
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (isAd(u.getHost())) { countBlocked(); return empty(); }
                if (isMedia(u)) {
                    Map<String, String> hd = r.getRequestHeaders();
                    String ref = hd != null ? hd.get("Referer") : null;
                    if (ref == null && hd != null) ref = hd.get("referer");
                    final String url = u.toString(), rf = ref;
                    h.post(new Runnable() { public void run() { addMedia(url, rf); } });
                }
                return null;
            }

            @TargetApi(24)
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return block(r.getUrl(), r.isForMainFrame());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return block(Uri.parse(url), true);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                loading.setVisibility(View.GONE);
            }
        });
    }

    /** Keeps the page on the script's own address; anything that drags the page elsewhere is blocked. */
    private boolean block(Uri u, boolean main) {
        if (isAd(u.getHost())) { countBlocked(); return true; }
        String sc = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.US);
        if (!sc.equals("http") && !sc.equals("https")) { countBlocked(); return true; }
        if (!main) return false;
        if (isLocal(u.getHost())) return false;
        if (isMedia(u)) { addMedia(u.toString(), web.getUrl()); play(sorted().indexOf(u.toString())); return true; }
        countBlocked();
        return true;
    }

    private void countBlocked() {
        blocked++;
        h.post(new Runnable() {
            public void run() { if (blocked == 1 || blocked % 10 == 0) Util.toast(WebActivity.this, "انحجب إعلان (" + blocked + ")"); }
        });
    }

    private static WebResourceResponse empty() {
        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
    }

    private static boolean isLocal(String host) {
        return host != null && (host.equals("127.0.0.1") || host.equals("localhost") || host.equals("0.0.0.0") || host.equals("::1"));
    }

    static boolean isAd(String host) {
        if (host == null) return false;
        host = host.toLowerCase(Locale.US);
        if (isLocal(host)) return false;
        for (String a : AD_HOSTS) if (host.equals(a) || host.endsWith("." + a)) return true;
        for (String w : AD_WORDS) if (host.contains(w)) return true;
        return host.startsWith("ads.") || host.startsWith("ad.") || host.startsWith("adserver.") || host.startsWith("pop.");
    }

    private static boolean isMedia(Uri u) {
        String p = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.US);
        return p.endsWith(".m3u8") || p.endsWith(".mp4") || p.endsWith(".mpd") || p.endsWith(".mkv") || p.endsWith(".webm")
                || p.endsWith(".m4v") || p.endsWith(".mov");
    }

    private void addMedia(String url, String ref) {
        if (url == null || url.length() == 0 || !url.startsWith("http")) return;
        if (media.containsKey(url) || media.size() >= 40) return;
        media.put(url, ref == null ? "" : ref);
        bPlay.setText("▶ المشغل (" + media.size() + ")");
        if (bPlay.getVisibility() != View.VISIBLE) {
            bPlay.setVisibility(View.VISIBLE);
            Util.toast(this, "لقيت فيديو — اضغط ▶ المشغل لتشغيله بدون إعلانات واختيار الجودة");
        }
    }

    private static String label(String url, int i) {
        Uri u = Uri.parse(url);
        String host = u.getHost() == null ? "" : u.getHost();
        String p = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.US);
        String type = p.endsWith(".m3u8") ? "HLS · جودات متعددة" : p.endsWith(".mpd") ? "DASH · جودات متعددة"
                : p.substring(p.lastIndexOf('.') + 1).toUpperCase(Locale.US);
        Matcher m = Q.matcher(url);
        String q = m.find() ? m.group(1) + "p" : null;
        return (q != null ? "جودة " + q : "رابط " + (i + 1)) + "  —  " + type + "  ·  " + host;
    }

    private static int qOf(String url) {
        Matcher m = Q.matcher(url);
        return m.find() ? Integer.parseInt(m.group(1)) : 100000;
    }

    /** Found videos, lowest quality first. */
    private List<String> sorted() {
        List<String> l = new ArrayList<>(media.keySet());
        java.util.Collections.sort(l, new java.util.Comparator<String>() {
            public int compare(String a, String b) { return qOf(a) - qOf(b); }
        });
        return l;
    }

    private void chooseMedia() {
        final List<String> l = sorted();
        if (l.isEmpty()) return;
        if (l.size() == 1) { play(0); return; }
        String[] names = new String[l.size()];
        for (int i = 0; i < l.size(); i++) names[i] = label(l.get(i), i) + (i == 0 && qOf(l.get(0)) < 100000 ? "   (الأقل)" : "");
        new AlertDialog.Builder(this, Util.DLG).setTitle("اختر الفيديو / الجودة")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { play(w); }
                }).setNegativeButton("إغلاق", null).show();
    }

    private void play(int idx) {
        List<String> l = sorted();
        if (l.isEmpty()) return;
        if (idx < 0 || idx >= l.size()) idx = l.size() - 1;
        String title = web.getTitle() == null || web.getTitle().length() == 0 ? pl.name : web.getTitle();
        String ua = web.getSettings().getUserAgentString();
        List<Channel> list = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) {
            Channel c = new Channel();
            c.url = l.get(i);
            c.name = title + " — " + label(c.url, i);
            c.group = pl.name;
            c.ref = media.get(c.url);
            c.ua = ua;
            c.kind = Channel.MOVIE;
            list.add(c);
        }
        web.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(v){try{v.pause()}catch(e){}})", null);
        Repo.playList = list;
        Repo.playIndex = idx;
        Repo.playTitle = pl.name;
        startActivity(new Intent(this, PlayerActivity.class));
    }

    private void start() {
        if (started) return;
        started = true;
        new Thread(new Runnable() {
            public void run() {
                String url = null, err = null, out = null;
                try {
                    File script = Py.scriptFile(WebActivity.this, pl);
                    url = Py.serve(WebActivity.this, script, Py.workDir(WebActivity.this, pl));
                } catch (Py.Output o) { out = o.text; }
                catch (Throwable e) { err = String.valueOf(e.getMessage() != null ? e.getMessage() : e); }
                final String fu = url, fe = err, fo = out;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing() || web == null) return;
                        if (fu != null) { web.loadUrl(fu); h.postDelayed(scan, 3000); return; }
                        String text = fo != null ? "الملف توقف قبل ما يفتح صفحته.\n\n" + fo : "خطأ: " + fe;
                        loading.setText(text.length() > 4000 ? text.substring(0, 4000) : text);
                        loading.setTextSize(13);
                        loading.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
                        loading.setPadding(dp(16), dp(16), dp(16), dp(16));
                        loading.setTextIsSelectable(true);
                    }
                });
            }
        }).start();
    }

    private void hideFull() {
        if (fullView == null) return;
        root.removeView(fullView);
        fullView = null;
        if (fullCb != null) fullCb.onCustomViewHidden();
        fullCb = null;
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_BACK) {
            if (fullView != null) { hideFull(); return true; }
            if (web != null && web.canGoBack()) { web.goBack(); return true; }
        }
        return super.onKeyDown(k, e);
    }

    @Override
    protected void onPause() { super.onPause(); if (web != null) web.onPause(); }

    @Override
    protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (web != null) {
            ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        final android.content.Context app = getApplicationContext();
        new Thread(new Runnable() { public void run() { Py.stop(app); } }).start();
        super.onDestroy();
    }
}
