package dev.obrix.us;

import android.Manifest;
import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.ConsoleMessage;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.lang.ref.WeakReference;
import java.util.Map;

/** Arayüz kabuğu: WebView + 127.0.0.1'deki yerel arayüz sunucusu + köprü. */
public final class MainActivity extends Activity implements Kopru.Yuva {
    private static WeakReference<MainActivity> acik = new WeakReference<>(null);

    private WebView web;
    private YerelSunucu sunucu;
    private Kopru kopru;
    private final Handler ana = new Handler(Looper.getMainLooper());
    private String yerelKok;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        acik = new WeakReference<>(this);
        getWindow().setStatusBarColor(0xFF0B1020);
        getWindow().setNavigationBarColor(0xFF0B1020);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        kopru = new Kopru(this, this);
        Guncelleme.dinleyici = new Guncelleme.Dinleyici() {
            @Override
            public void olay(String ad, Object veri) {
                if (kopru != null) kopru.olay(ad, veri);
            }
        };
        UsServisi.dinleyici = new UsServisi.Dinleyici() {
            @Override
            public void durumDegisti() {
                final Kopru k = kopru;
                if (k == null) return;
                ana.post(new Runnable() {
                    @Override
                    public void run() {
                        k.olay("durum", null);
                    }
                });
            }
        };

        web = new WebView(this);
        web.setBackgroundColor(0xFF0B1020);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(false);
        s.setDatabaseEnabled(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setTextZoom(100);
        s.setSafeBrowsingEnabled(false);
        web.setLongClickable(false);
        web.setHapticFeedbackEnabled(false);
        web.addJavascriptInterface(kopru, "Android");
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r == null || r.getUrl() == null ? "" : r.getUrl().toString();
                return yerelKok == null || !u.startsWith(yerelKok);
            }
        });
        setContentView(web);

        sunucu = new YerelSunucu(this);
        try {
            sunucu.basla();
            yerelKok = sunucu.url();
            web.loadUrl(yerelKok);
        } catch (Exception e) {
            web.loadData("<h3 style='color:#fff;font-family:sans-serif'>Arayüz yüklenemedi</h3>",
                    "text/html", "utf-8");
        }

        // Çalışma isteği hatırlanıyorsa servisi tazele (uygulama süreç içinde kapandıysa)
        if (Ayarlar.al(this).calismaIstek()) {
            UsServisi.baslat(this);
        }

        bildirimIzniIste();
        guncellemeDenetle(false);
    }

    private void bildirimIzniIste() {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 41);
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        UsServisi.dinleyici = null;
        if (sunucu != null) sunucu.dur();
        if (kopru != null) kopru = null;
        super.onDestroy();
    }

    // ------------------------------------------------------------ güncelleme

    private void guncellemeDenetle(final boolean sessiz) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                Map<String, Object> r = Guncelleme.kontrol(MainActivity.this);
                Ayarlar.al(MainActivity.this).sonDenetimZamani(System.currentTimeMillis());
                if (!Json.alBool(r, "guncel", true) && kopru != null) {
                    kopru.olay("guncelleme", r);
                } else if (!sessiz && kopru != null) {
                    kopru.olay("guncelleme", r);
                }
            }
        }, "us-guncelleme");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------ köprü yuvası

    @Override
    public void jsCalistir(final String kod) {
        if (kod == null) return;
        ana.post(new Runnable() {
            @Override
            public void run() {
                WebView w = web;
                if (w == null) return;
                try {
                    w.evaluateJavascript(kod, null);
                } catch (Throwable ignored) {
                }
            }
        });
    }
}
