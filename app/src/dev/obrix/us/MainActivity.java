package dev.obrix.us;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;
import java.util.Map;

/** Arayüz kabuğu: WebView + 127.0.0.1'deki yerel arayüz sunucusu + köprü. */
public final class MainActivity extends Activity implements Kopru.Yuva {
    private static WeakReference<MainActivity> acik = new WeakReference<>(null);
    private static final int ISTEK_VPN = 43;
    private static final int ISTEK_KAMERA = 42;

    private WebView web;
    private FrameLayout kok;
    private FrameLayout qrKutu;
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
        kok = new FrameLayout(this);
        kok.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        qrKutu = new FrameLayout(this);
        qrKutu.setBackgroundColor(0xFF000000);
        qrKutu.setVisibility(View.GONE);
        kok.addView(qrKutu, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(kok);

        VpnServisi.dinleyici = new VpnServisi.Dinleyici() {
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
        VpnServisi.dinleyici = null;
        try {
            Qr.durdur();
        } catch (Throwable ignored) {
        }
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

    // ------------------------------------------------------------ köprüden çağrılar

    public static void vpnIzniAc() {
        MainActivity m = acik.get();
        if (m != null) m.vpnIzniIste();
    }

    public static void qrAc() {
        MainActivity m = acik.get();
        if (m != null) m.qrBaslat();
    }

    public static void qrKapat() {
        MainActivity m = acik.get();
        if (m != null) m.qrDurdur();
    }

    // ------------------------------------------------------------ VPN izni

    /** VpnService.prepare ekranını açar; sonuç onActivityResult'ta işlenir. */
    void vpnIzniIste() {
        ana.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent i = VpnService.prepare(MainActivity.this);
                    if (i == null) {
                        VpnServisi.bagla(MainActivity.this);
                        return;
                    }
                    startActivityForResult(i, ISTEK_VPN);
                } catch (Throwable e) {
                    if (kopru != null) kopru.olay("vpn", Json.nesne("ok", false, "hata", e.getMessage()));
                }
            }
        });
    }

    @Override
    protected void onActivityResult(int istek, int sonuc, Intent veri) {
        super.onActivityResult(istek, sonuc, veri);
        if (istek == ISTEK_VPN) {
            boolean izin = sonuc == RESULT_OK;
            if (izin) VpnServisi.bagla(this);
            if (kopru != null) {
                kopru.olay("vpn", Json.nesne("ok", izin, "hata", izin ? "" : "VPN izni verilmedi"));
            }
        }
    }

    // ------------------------------------------------------------ QR okuma

    void qrBaslat() {
        ana.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (Build.VERSION.SDK_INT >= 23
                            && checkSelfPermission(Manifest.permission.CAMERA)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{Manifest.permission.CAMERA}, ISTEK_KAMERA);
                        return;
                    }
                    qrAcInternal();
                } catch (Throwable e) {
                    if (kopru != null) kopru.olay("qrHata", e.getMessage());
                }
            }
        });
    }

    private void qrAcInternal() {
        qrKutu.setVisibility(View.VISIBLE);
        int h = getResources().getDisplayMetrics().heightPixels;
        Qr.basla(this, qrKutu, h, new Qr.Dinleyici() {
            @Override
            public void bulundu(final String metin) {
                ana.post(new Runnable() {
                    @Override
                    public void run() {
                        qrKutu.setVisibility(View.GONE);
                        if (kopru != null) kopru.olay("qr", metin);
                    }
                });
            }

            @Override
            public void hata(final String mesaj) {
                ana.post(new Runnable() {
                    @Override
                    public void run() {
                        qrKutu.setVisibility(View.GONE);
                        if (kopru != null) kopru.olay("qrHata", mesaj);
                    }
                });
            }
        });
    }

    void qrDurdur() {
        ana.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Qr.durdur();
                } catch (Throwable ignored) {
                }
                if (qrKutu != null) qrKutu.setVisibility(View.GONE);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int istek, String[] izinler, int[] sonuclar) {
        super.onRequestPermissionsResult(istek, izinler, sonuclar);
        if (istek == ISTEK_KAMERA) {
            boolean verildi = sonuclar != null && sonuclar.length > 0
                    && sonuclar[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (verildi) qrAcInternal();
            else if (kopru != null) kopru.olay("qrHata", "Kamera izni verilmedi");
        }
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
