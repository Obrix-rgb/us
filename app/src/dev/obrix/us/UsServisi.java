package dev.obrix.us;

import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/**
 * Ön planda çalışan sunucu servisi.
 *
 * Kural: yalnız Wi-Fi (ayar açıksa) + internet doğrulanmışken Xray çalışır.
 * Bağlantı koparsa süreç durdurulur, "bekliyor" durumuna geçilir ve internet gelene kadar
 * 1,5 saniyede bir yeniden denenir. Süreç çökerse üstel geri çekilmeyle (en çok 30 sn) yeniden başlatılır.
 */
public final class UsServisi extends Service {
    public static final String ACTION_BASLAT = "dev.obrix.us.BASLAT";
    public static final String ACTION_DURDUR = "dev.obrix.us.DURDUR";

    public static volatile String durum = "kapali";   // kapali | wifi-bekliyor | internet-bekliyor | baslatiliyor | calisiyor | hata
    public static volatile String mesaj = "";
    public static volatile long sonDegisim = 0L;
    /** Son DNS tanılamasının özeti (arayüzde gösterilir, günlüğe de yazılır). */
    public static volatile String dnsRapor = "";

    /** Arayüz tarafı: durum her değiştiğinde çağrılır (aynı süreçte, ana iş parçacığına post edilir). */
    public interface Dinleyici {
        void durumDegisti();
    }

    public static volatile Dinleyici dinleyici;

    private volatile boolean ayakta = true;
    private Thread isci;
    private long sonBaslama = 0L;
    private long sonPortKontrol = 0L;
    private int ardilHata = 0;
    private String sonBildirimMetni = "";
    private boolean sonCalisiyor = false;

    // ------------------------------------------------------------ yaşam döngüsü

    @Override
    public void onCreate() {
        super.onCreate();
        Bildirim.kanalOlustur(this);
        Ag.izle(this);
        isci = new Thread(new Runnable() {
            @Override
            public void run() {
                dongu();
            }
        }, "us-servis");
        isci.setDaemon(true);
        isci.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (ACTION_DURDUR.equals(a)) {
            Ayarlar.al(this).calismaIstek(false);
            durum = "kapali";
            mesaj = "Durduruldu";
            sonDegisim = System.currentTimeMillis();
            Xray.durdur();
            Ag.wifiyeBagla(false);
            bildir();
            durdurKendini();
            return START_NOT_STICKY;
        }
        // ACTION_BASLAT (veya sistem yeniden başlattıysa null)
        if (ACTION_BASLAT.equals(a) || Ayarlar.al(this).calismaIstek()) {
            Ayarlar.al(this).calismaIstek(true);
        }
        // Ön plan bildirimi (servis türü specialUse)
        try {
            startForeground(Bildirim.ID, Bildirim.yap(this, false, "Üs · hazırlanıyor", ""));
        } catch (Throwable ignored) {
        }
        return START_STICKY;
    }

    private void durdurKendini() {
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        ayakta = false;
        stopSelf();
    }

    @Override
    public void onDestroy() {
        ayakta = false;
        Xray.durdur();
        Ag.wifiyeBagla(false);
        if (Thread.currentThread() != isci) {
            try {
                isci.join(500);
            } catch (Throwable ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ------------------------------------------------------------ ana döngü

    private void dongu() {
        while (ayakta) {
            try {
                degerlendir();
            } catch (Throwable e) {
                durum = "hata";
                mesaj = e.getClass().getSimpleName() + ": " + e.getMessage();
                sonDegisim = System.currentTimeMillis();
                bildir();
            }
            try {
                Thread.sleep(1500L);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void degerlendir() {
        if (!Ayarlar.al(this).calismaIstek()) {
            Xray.durdur();
            Ag.wifiyeBagla(false);
            ayarla("kapali", "Durduruldu", false);
            return;
        }
        boolean sadeceWifi = Ayarlar.al(this).sadeceWifi();
        if (!Ag.internetHazir(sadeceWifi)) {
            if (Xray.calisiyor()) Xray.durdur();
            Ag.wifiyeBagla(false);
            ayarla(sadeceWifi ? "wifi-bekliyor" : "internet-bekliyor", Ag.durumMetni(sadeceWifi), false);
            return;
        }
        if (sadeceWifi) Ag.wifiyeBagla(true);

        if (Xray.calisiyor()) {
            Depo.Profil p = Depo.aktif(this);
            long simdi = System.currentTimeMillis();
            // Portu her turda değil, yalnız başlangıçta ve 10 saniyede bir yokla (gereksiz bağlantı açmayalım)
            boolean yokla = !"calisiyor".equals(durum) || simdi - sonPortKontrol > 10000L;
            if (yokla) {
                sonPortKontrol = simdi;
                if (!Xray.dinliyorMu(p.port)) {
                    if (simdi - sonBaslama < 8000) {
                        ayarla("baslatiliyor", "Başlatılıyor…", false);
                    } else {
                        Xray.durdur();
                        ardilHata++;
                    }
                    return;
                }
            }
            ardilHata = 0;
            ayarla("calisiyor", "Port " + p.port + " · hedef " + p.dest, true);
            return;
        }

        // Yeniden başlatma geri çekilmesi
        long bekle = Math.min(30000L, 1500L << Math.min(ardilHata, 4));
        if (System.currentTimeMillis() - sonBaslama < bekle) {
            return;
        }
        Depo.Profil p = Depo.aktif(this);
        if (!p.hazir()) {
            // İlk kurulum: anahtarları xray x25519 ile üret
            ayarla("baslatiliyor", "Anahtarlar üretiliyor…", false);
            String[] k = Xray.anahtarUret(this);
            if (k == null) {
                ayarla("hata", "Anahtar üretilemedi: " + Xray.sonHata(), false);
                ardilHata++;
                sonBaslama = System.currentTimeMillis();
                return;
            }
            p.ozel = k[0];
            p.acik = k[1];
            if (p.uuid.isEmpty()) p.uuid = java.util.UUID.randomUUID().toString();
            if (p.sid.isEmpty()) p.sid = Depo.rastgeleHex(4);
            Depo.kaydet(this, p);
        }
        if (p.port < 1024 || p.port > 65535) {
            ayarla("hata", "Port 1024–65535 arasında olmalı (root yok)", false);
            return;
        }
        if (p.dest == null || p.dest.trim().isEmpty()) {
            ayarla("hata", "Hedef (SNI) sitesi boş", false);
            return;
        }
        ayarla("baslatiliyor", "Başlatılıyor…", false);
        sonBaslama = System.currentTimeMillis();
        java.util.List<String> dns = dnsSec(this);
        if (Xray.basla(this, p, dns)) {
            // portun gerçekten açılmasını kısa süre bekle
            for (int i = 0; i < 20 && ayakta; i++) {
                if (Xray.dinliyorMu(p.port)) {
                    ardilHata = 0;
                    ayarla("calisiyor", "Port " + p.port + " · hedef " + p.dest, true);
                    return;
                }
                if (!Xray.calisiyor()) break;
                try {
                    Thread.sleep(250L);
                } catch (InterruptedException e) {
                    return;
                }
            }
            if (!Xray.dinliyorMu(p.port)) {
                ayarla("baslatiliyor", "Başlatılıyor…", false);
            }
        } else {
            ardilHata++;
            ayarla("hata", Xray.sonHata(), false);
        }
    }

    // ------------------------------------------------------------ DNS tanılama

    private static java.util.List<String> dnsOnbellek;
    private static long dnsOnbellekZaman = 0L;

    /**
     * Çalışan DNS sunucularını döner (60 sn önbellek). İstemciden gelen sorgular bunlarla
     * yanıtlanır; hiçbiri çalışmazsa DnsTani varsayılan DoH listesine düşer.
     */
    static synchronized java.util.List<String> dnsSec(Context c) {
        long simdi = System.currentTimeMillis();
        if (dnsOnbellek != null && simdi - dnsOnbellekZaman < 60000L) return dnsOnbellek;
        java.util.List<String> agDns = new java.util.ArrayList<>(Ag.dnsSunuculari());
        String gw = Ag.gatewayIp();                      // bazı cihazlarda LinkProperties DNS vermez
        if (!gw.isEmpty() && !agDns.contains(gw)) agDns.add(gw);
        DnsTani.Sonuc s = DnsTani.tani(DnsTani.duzAdaylar(agDns), DnsTani.dohAdaylar(), 5000);
        dnsOnbellek = DnsTani.sec(s);
        dnsOnbellekZaman = simdi;
        dnsRapor = s.metin();
        Xray.not("— DNS: " + dnsRapor + " —");
        return dnsOnbellek;
    }

    /** Arayüzdeki "DNS'i test et" düğmesi: yeniden dener; Xray açıksa yeni listeyle yeniden başlatır. */
    public static synchronized String dnsTestYap(Context c) {
        dnsOnbellek = null;
        dnsOnbellekZaman = 0L;
        dnsSec(c);
        if (Xray.calisiyor()) Xray.durdur();   // servis döngüsü 1,5 sn içinde yeni DNS ile başlatır
        return dnsRapor;
    }

    // ------------------------------------------------------------ durum + bildirim

    private void ayarla(String yeniDurum, String yeniMesaj, boolean calisiyorMu) {
        boolean degisti = !yeniDurum.equals(durum) || !yeniMesaj.equals(mesaj);
        durum = yeniDurum;
        mesaj = yeniMesaj == null ? "" : yeniMesaj;
        if (degisti) {
            sonDegisim = System.currentTimeMillis();
        }
        String baslik;
        String metin = mesaj;
        switch (yeniDurum) {
            case "calisiyor":
                baslik = "Üs · çalışıyor";
                break;
            case "wifi-bekliyor":
                baslik = "Üs · Wi-Fi bekleniyor";
                break;
            case "internet-bekliyor":
                baslik = "Üs · internet bekleniyor";
                break;
            case "baslatiliyor":
                baslik = "Üs · başlatılıyor";
                break;
            case "hata":
                baslik = "Üs · hata";
                break;
            default:
                baslik = "Üs · kapalı";
        }
        // Bildirimi yalnız metin/durum değişince güncelle (pil tasarrufu)
        String imza = baslik + "|" + metin + "|" + calisiyorMu;
        if (!imza.equals(sonBildirimMetni)) {
            sonBildirimMetni = imza;
            sonCalisiyor = calisiyorMu;
            try {
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.notify(Bildirim.ID, Bildirim.yap(this, calisiyorMu, baslik, metin));
            } catch (Throwable ignored) {
            }
        }
        if (degisti) bildir();
    }

    private void bildir() {
        final Dinleyici d = dinleyici;
        if (d == null) return;
        try {
            d.durumDegisti();
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ yardımcılar

    /** Servisi başlat (uygulama ön plandayken / boot'ta). */
    public static void baslat(Context c) {
        Intent i = new Intent(c, UsServisi.class);
        i.setAction(ACTION_BASLAT);
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable ignored) {
        }
    }

    public static void durdur(Context c) {
        Intent i = new Intent(c, UsServisi.class);
        i.setAction(ACTION_DURDUR);
        try {
            c.startService(i);
        } catch (Throwable ignored) {
            // servis yoksa yalnız süreci kapat
            Xray.durdur();
        }
    }
}
