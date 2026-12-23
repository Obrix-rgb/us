package dev.obrix.us;

import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;

import java.io.FileDescriptor;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * İstemci modu: cihazın tüm trafiğini VpnService TUN'undan geçirip gömülü Xray'in
 * tun inbound'una verir; Xray bunu uzak sunucuya VLESS-REALITY ile gönderir.
 *
 * Akış:  Builder.establish() → fd → Xray (xray.tun.fd ortam değişkeni) → VPN çalışır.
 * Uygulamanın kendi trafiği VPN dışında bırakılır (addDisallowedApplication) ki
 * Xray'in sunucuya giden bağlantısı TUN'a geri dönüp döngü yapmasın.
 */
public final class VpnServisi extends VpnService {
    public static final String ACTION_BAGLAN = "dev.obrix.us.VPN_BAGLAN";
    public static final String ACTION_KES = "dev.obrix.us.VPN_KES";

    public static volatile String durum = "kapali"; // kapali | izin-bekliyor | baglaniyor | bagli | hata
    public static volatile String mesaj = "";
    public static volatile String kullanilanAdres = "";

    public interface Dinleyici {
        void durumDegisti();
    }

    public static volatile Dinleyici dinleyici;

    private ParcelFileDescriptor pfd;
    private int tunFd = -1;
    private Thread isci;
    private volatile boolean ayakta = true;

    // ------------------------------------------------------------ yardımcılar

    /** VPN izni gerekiyor mu (VpnService.prepare null değilse izin sorulmalı). */
    public static boolean izinGerek(Context c) {
        try {
            return VpnService.prepare(c) != null;
        } catch (Throwable e) {
            return false;
        }
    }

    public static void bagla(Context c) {
        Intent i = new Intent(c, VpnServisi.class);
        i.setAction(ACTION_BAGLAN);
        try {
            c.startService(i);
        } catch (Throwable ignored) {
            durum = "hata";
            mesaj = "VPN servisi başlatılamadı";
            bildir();
        }
    }

    public static void kes(Context c) {
        Intent i = new Intent(c, VpnServisi.class);
        i.setAction(ACTION_KES);
        try {
            c.startService(i);
        } catch (Throwable ignored) {
            Xray.durdur();
        }
    }

    private static void bildir() {
        Dinleyici d = dinleyici;
        if (d != null) {
            try {
                d.durumDegisti();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 1,2 sn içinde TCP bağlanabiliyor mu (erken seçim için). */
    private static boolean erisilebilir(String host, int port) {
        if (host == null || host.isEmpty()) return false;
        Socket s = null;
        try {
            s = new Socket();
            s.connect(new InetSocketAddress(host, port), 1200);
            return true;
        } catch (Throwable e) {
            return false;
        } finally {
            if (s != null) try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Sunucu adresi seçimi: önce aynı ağ adresi (yerel), sonra dış adres.
     * İkisi de yoksa boş döner.
     */
    private static String adresSec(Istemciler.Istemci i) {
        if (i.yerel != null && !i.yerel.isEmpty() && erisilebilir(i.yerel, i.port)) return i.yerel;
        if (i.adres != null && !i.adres.isEmpty() && erisilebilir(i.adres, i.port)) return i.adres;
        return "";
    }

    /** Seçilecek adres yoksa kullanıcıya ne söyleneceğini kurar (teşhis). */
    private static String erisilemezMesaji(Istemciler.Istemci i) {
        StringBuilder sb = new StringBuilder("Sunucuya ulaşılamıyor");
        if (i.yerel != null && !i.yerel.isEmpty()) {
            sb.append(" · yerel ").append(i.yerel).append(":").append(i.port).append(" kapalı");
        }
        if (i.adres != null && !i.adres.isEmpty()) {
            sb.append(" · dış ").append(i.adres).append(":").append(i.port).append(" kapalı");
        }
        sb.append(" — sunucu telefonda 'Başlat'a bastın mı? Dışarıdan bağlanıyorsan modemde ")
          .append("port yönlendirme (TCP ").append(i.port).append(") yapılmalı.");
        return sb.toString();
    }

    // ------------------------------------------------------------ yaşam döngüsü

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (ACTION_KES.equals(a)) {
            kes();
            return START_NOT_STICKY;
        }
        if (!ayakta) return START_NOT_STICKY;
        try {
            startForeground(Bildirim.ID, Bildirim.yap(this, true, "Üs · VPN bağlanıyor", ""));
        } catch (Throwable ignored) {
        }
        final Istemciler.Istemci i = Istemciler.aktif(this);
        if (i == null) {
            durum = "hata";
            mesaj = "İstemci profili yok: QR okut ya da kodu yapıştır";
            bildir();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (i.uuid.isEmpty() || i.acik.isEmpty() || i.sid.isEmpty() || i.dest.isEmpty()
                || (i.adres.isEmpty() && i.yerel.isEmpty())) {
            durum = "hata";
            mesaj = "Profil eksik (adres / uuid / açık anahtar / sni / sid)";
            bildir();
            stopSelf();
            return START_NOT_STICKY;
        }
        isci = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    baslat(i);
                } catch (Throwable e) {
                    durum = "hata";
                    mesaj = e.getClass().getSimpleName() + ": " + e.getMessage();
                    bildir();
                }
            }
        }, "us-vpn");
        isci.setDaemon(true);
        isci.start();
        return START_STICKY;
    }

    private void baslat(Istemciler.Istemci i) {
        durum = "baglaniyor";
        mesaj = "Sunucuya ulaşılıyor…";
        bildir();

        String host = adresSec(i);
        kullanilanAdres = host;
        if (host.isEmpty()) {
            durum = "hata";
            mesaj = erisilemezMesaji(i);
            Xray.not("— istemci: " + mesaj + " —");
            bildir();
            return;
        }
        Xray.not("— istemci: sunucu erişilebilir → " + host + ":" + i.port + " —");

        Builder b = new Builder();
        b.setSession("Üs");
        b.setMtu(1500);
        b.addAddress("10.10.0.2", 24);
        b.addRoute("0.0.0.0", 0);
        try {
            b.addAddress("fd00::2", 64);
            b.addRoute("::", 0);
        } catch (Throwable ignored) {
        }
        b.addDnsServer("1.1.1.1");
        b.addDnsServer("8.8.8.8");
        try {
            b.addDisallowedApplication(getPackageName());
        } catch (Throwable ignored) {
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) b.setMetered(false);
        } catch (Throwable ignored) {
        }
        try {
            pfd = b.establish();
        } catch (Throwable e) {
            durum = "hata";
            mesaj = "VPN kurulamadı: " + e.getMessage();
            bildir();
            return;
        }
        if (pfd == null) {
            durum = "hata";
            mesaj = "VPN izni verilmemiş";
            bildir();
            return;
        }
        try {
            // ÖNEMLİ: Android'in ProcessImpl'i fork sonrası 4 ve üstündeki TÜM fd'leri kapatır
            // (closeDescriptors). Bu yüzden TUN'u 0 (stdin) üzerine kopyalıyoruz: 0,1,2 korunur
            // ve ProcessBuilder.Redirect.INHERIT ile alt sürece devredilir.
            Os.dup2(pfd.getFileDescriptor(), 0);
            tunFd = 0;
        } catch (Throwable e) {
            durum = "hata";
            mesaj = "TUN fd alınamadı: " + e.getMessage();
            bildir();
            closeTun();
            return;
        }
        boolean oldu = Xray.baslaTun(this, i, host, tunFd);
        if (!oldu) {
            durum = "hata";
            mesaj = "Xray başlatılamadı: " + Xray.sonHata();
            bildir();
            closeTun();
            return;
        }
        durum = "bagli";
        mesaj = "VPN açık · " + host + ":" + i.port;
        bildir();
        try {
            startForeground(Bildirim.ID, Bildirim.yap(this, true, "Üs · VPN açık", host + ":" + i.port));
        } catch (Throwable ignored) {
        }
        // Xray ölürse VPN'i de kapat
        while (ayakta) {
            try {
                Thread.sleep(1000L);
            } catch (InterruptedException e) {
                break;
            }
            if (ayakta && !Xray.calisiyor()) {
                durum = "hata";
                mesaj = "Bağlantı kapandı (kod " + Xray.sonCikisKodu() + ")" + sonNg(Xray.gunluk());
                bildir();
                closeTun();
                stopSelf();
                return;
            }
        }
    }

    /** Günlükteki son anlamlı satırı " · ..." olarak ekler (hata teşhisi için). */
    private static String sonNg(java.util.List<String> gunluk) {
        if (gunluk == null) return "";
        for (int k = gunluk.size() - 1; k >= 0; k--) {
            String t = gunluk.get(k);
            if (t == null) continue;
            String x = t.trim();
            if (x.isEmpty() || x.startsWith("—")) continue;
            if (x.length() > 160) x = x.substring(0, 160);
            return " · " + x;
        }
        return "";
    }

    private void kes() {
        ayakta = false;
        Xray.durdur();
        closeTun();
        durum = "kapali";
        mesaj = "VPN kapatıldı";
        bildir();
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        stopSelf();
    }

    private void closeTun() {
        if (tunFd >= 0) {
            try {
                // fd 0 artık TUN'un kopyası: kapat (stdin'i boş bırakır, zararsız)
                ParcelFileDescriptor.adoptFd(tunFd).close();
            } catch (Throwable ignored) {
            }
            tunFd = -1;
        }
        if (pfd != null) {
            try {
                pfd.close();
            } catch (Throwable ignored) {
            }
            pfd = null;
        }
    }

    @Override
    public void onDestroy() {
        ayakta = false;
        Xray.durdur();
        closeTun();
        if ("bagli".equals(durum) || "baglaniyor".equals(durum)) {
            durum = "kapali";
            mesaj = "VPN kapatıldı";
            bildir();
        }
        super.onDestroy();
    }
}
