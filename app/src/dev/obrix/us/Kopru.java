package dev.obrix.us;

import android.content.Context;
import android.webkit.JavascriptInterface;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * WebView ↔ Java köprüsü:
 *   Android.cagir(metot, argsJson, cbId)  ->  window.__cevap(cbId, sonuc)
 * Java olayları: window.__olay({olay:"...", veri:...})
 *
 * Güncelleme engeli açıkken (Guncelleme.engel) yalnız güncelleme metotları çalışır.
 */
public final class Kopru {
    public interface Yuva {
        void jsCalistir(String kod);
    }

    private final Context ctx;
    private final Yuva yuva;
    private final ExecutorService havuz = Executors.newFixedThreadPool(2);

    public Kopru(Context ctx, Yuva yuva) {
        this.ctx = ctx.getApplicationContext();
        this.yuva = yuva;
    }

    @JavascriptInterface
    public void cagir(String metot, String argsJson, String cbId) {
        havuz.execute(new Runnable() {
            @Override
            public void run() {
                Map<String, Object> sonuc;
                try {
                    sonuc = isle(metot, Json.nesneOku(argsJson));
                } catch (Throwable e) {
                    sonuc = Sonuc.hata(e.getClass().getSimpleName() + ": " + e.getMessage());
                }
                cevap(cbId, sonuc);
            }
        });
    }

    public void cevap(String cbId, Map<String, Object> sonuc) {
        yuva.jsCalistir("window.__cevap(" + Json.yaz(cbId) + "," + Json.yaz(sonuc) + ")");
    }

    public void olay(String ad, Object veri) {
        yuva.jsCalistir("window.__olay(" + Json.yaz(Json.nesne("olay", ad, "veri", veri)) + ")");
    }

    private static boolean guncellemeIzni(String metot) {
        return "durum".equals(metot) || "uygulamaBilgi".equals(metot)
                || "guncellemeKontrol".equals(metot) || "guncellemeIndir".equals(metot)
                || "guncellemeKur".equals(metot) || "guncellemeAc".equals(metot)
                || "playProtect".equals(metot);
    }

    private Map<String, Object> isle(String metot, Map<String, Object> a) {
        if (Guncelleme.engel && !guncellemeIzni(metot)) {
            return Sonuc.hata("Güncelleme gerekli: uygulamayı güncellemeden kullanılamaz");
        }
        String s1 = Json.al(a, "a", "");
        String s2 = Json.al(a, "b", "");
        switch (metot) {
            case "durum":
                return durumHaritasi();
            case "baslat":
                Ayarlar.al(ctx).calismaIstek(true);
                UsServisi.baslat(ctx);
                return durumHaritasi();
            case "durdur":
                Ayarlar.al(ctx).calismaIstek(false);
                UsServisi.durdur(ctx);
                return durumHaritasi();
            case "profiller":
                return profillerHaritasi();
            case "profilSec":
                Depo.aktifYap(ctx, s1);
                return profillerHaritasi();
            case "profilSil": {
                if (Depo.sil(ctx, s1)) return profillerHaritasi();
                return Sonuc.hata("Profil bulunamadı");
            }
            case "profilEkle":
                return profilEkle();
            case "profilKaydet":
                return profilKaydet(a);
            case "anahtarUret":
                return anahtarUret();
            case "profilIceAl":
                return profilIceAl(s1);
            case "istemciler":
                return durumHaritasi();
            case "istemciEkle":
                return istemciEkle(s1);
            case "istemciSil":
                return istemciSil(s1);
            case "istemciSec":
                return istemciSec(s1);
            case "istemciBagla":
                return istemciBagla();
            case "istemciKes":
                VpnServisi.kes(ctx);
                return durumHaritasi();
            case "vpnIzniIste":
                MainActivity.vpnIzniAc();
                return Sonuc.basarili("VPN izni isteniyor");
            case "qrBasla":
                MainActivity.qrAc();
                return Sonuc.basarili("Kamera açılıyor");
            case "qrDurdur":
                MainActivity.qrKapat();
                return Sonuc.basarili("");
            case "baglananlar": {
                Map<String, Object> m = Sonuc.basarili("");
                m.put("liste", Baglantilar.ozet(ctx));
                return m;
            }
            case "baglananlarTemizle":
                Baglantilar.temizle(ctx);
                Map<String, Object> mm = Sonuc.basarili("Temizlendi");
                mm.put("liste", Baglantilar.ozet(ctx));
                return mm;
            case "kodCoz":
                return Depo.koduCoz(s1);
            case "portYonlendir": {
                Depo.Profil pp = Depo.aktif(ctx);
                String yerel = Ag.yerelIp();
                Map<String, Object> m = Upnp.esle(pp.port, pp.port, yerel);
                if (Json.alBool(m, "ok", false)) {
                    String dip = Json.al(m, "disIp", "");
                    if (!dip.isEmpty()) {
                        pp.disAdres = dip;
                        Depo.kaydet(ctx, pp);
                        if (Xray.calisiyor()) Xray.durdur();
                        m.put("disIp", dip);
                    }
                    m.put("yerelIp", yerel);
                }
                return m;
            }
            case "internetAdres": {
                String ip = Ag.disIp();
                Map<String, Object> m = Sonuc.basarili(ip.isEmpty() ? "Dış adres bulunamadı" : ip);
                m.put("ip", ip);
                return m;
            }
            case "dnsTest": {
                String rapor = UsServisi.dnsTestYap(ctx);
                Map<String, Object> m = Sonuc.basarili(rapor);
                m.put("rapor", rapor);
                return m;
            }
            case "gunluk": {
                Map<String, Object> m = Sonuc.basarili("");
                m.put("satirlar", new ArrayList<Object>(Xray.gunluk()));
                return m;
            }
            case "gunlukTemizle":
                Xray.gunlukTemizle();
                return Sonuc.basarili("Temizlendi");
            case "ayarOku":
                return ayarOku();
            case "ayarYaz":
                return ayarYaz(a);
            case "kilavuzKapat":
                Ayarlar.al(ctx).kilavuzGoruldu(true);
                return ayarOku();
            case "pano": {
                int sn = (int) Json.alSayi(a, "b", Ayarlar.al(ctx).panoSn());
                boolean ok = Pano.kopyala(ctx, s1, sn);
                if (!ok) return Sonuc.hata("Panoya kopyalanamadı");
                return Sonuc.basarili(sn > 0
                        ? "Kopyalandı · " + sn + " sn sonra panodan silinecek"
                        : "Kopyalandı");
            }
            case "uygulamaBilgi": {
                Map<String, Object> m = Sonuc.basarili("");
                m.put("surum", surumAd());
                m.put("surumKod", surumKod());
                m.put("xraySurum", Xray.surum(ctx));
                m.put("ikiliVar", Xray.ikiliVar(ctx));
                m.put("engel", Guncelleme.engel);
                return m;
            }
            case "guncellemeKontrol": {
                Map<String, Object> m = Guncelleme.kontrol(ctx);
                Ayarlar.al(ctx).sonDenetimZamani(System.currentTimeMillis());
                return m;
            }
            case "guncellemeIndir":
                return Guncelleme.indir(ctx, s1);
            case "guncellemeKur":
                return Guncelleme.kur(ctx);
            case "guncellemeAc":
                return Guncelleme.ac(ctx, s1);
            case "playProtect":
                return Guncelleme.playProtectAyarlari(ctx);
            default:
                return Sonuc.hata("Bilinmeyen metot: " + metot);
        }
    }

    // ------------------------------------------------------------ durum

    private Map<String, Object> durumHaritasi() {
        Depo.Profil p = Depo.aktif(ctx);
        Map<String, Object> m = Sonuc.basarili("");
        m.put("durum", UsServisi.durum);
        m.put("mesaj", UsServisi.mesaj);
        m.put("surum", surumAd());
        m.put("surumKod", surumKod());
        m.put("engel", Guncelleme.engel);
        m.put("ikiliVar", Xray.ikiliVar(ctx));
        m.put("xraySurum", Xray.surum(ctx));
        m.put("sadeceWifi", Ayarlar.al(ctx).sadeceWifi());
        m.put("otoBasla", Ayarlar.al(ctx).otoBasla());
        m.put("wifiHazir", Ag.wifiHazir());
        m.put("agMetni", Ag.durumMetni(Ayarlar.al(ctx).sadeceWifi()));
        m.put("yerelIp", Ag.yerelIp());
        m.put("calisiyor", Xray.calisiyor());
        m.put("profil", profilHaritasi(p));
        m.put("link", Depo.link(p, p.sunucuAdresi()));
        m.put("kod", Depo.kod(p, Ag.yerelIp()));
        m.put("gunluk", new ArrayList<Object>(Xray.gunluk()));
        m.put("dnsRapor", UsServisi.dnsRapor);
        m.put("profiller", profillerListesi());
        m.put("aktifId", p.id);
        m.put("kilavuzGoruldu", Ayarlar.al(ctx).kilavuzGoruldu());

        // ---- istemci modu
        m.put("vpnDurum", VpnServisi.durum);
        m.put("vpnMesaj", VpnServisi.mesaj);
        m.put("vpnAdres", VpnServisi.kullanilanAdres);
        m.put("vpnIzinGerek", VpnServisi.izinGerek(ctx));
        List<Object> il = new ArrayList<>();
        Istemciler.Istemci aktifI = Istemciler.aktif(ctx);
        for (Istemciler.Istemci x : Istemciler.listele(ctx)) {
            Map<String, Object> im = new LinkedHashMap<>();
            im.put("id", x.id);
            im.put("ad", x.ad);
            im.put("adres", x.adres);
            im.put("yerel", x.yerel);
            im.put("port", x.port);
            im.put("dest", x.dest);
            il.add(im);
        }
        m.put("istemciler", il);
        m.put("istemciAktifId", aktifI == null ? "" : aktifI.id);
        m.put("sonBaglantilar", Baglantilar.ozet(ctx));
        m.put("istemciTrafik", Baglantilar.ozetIstek(ctx));
        return m;
    }

    /** Profilin arayüze giden kopyası: özel anahtar DIŞARIDA bırakılır. */
    private static Map<String, Object> profilHaritasi(Depo.Profil p) {
        Map<String, Object> m = p.harita();
        m.remove("ozel");
        return m;
    }

    private List<Object> profillerListesi() {
        List<Object> l = new ArrayList<>();
        for (Depo.Profil p : Depo.listele(ctx)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.id);
            m.put("ad", p.ad);
            m.put("port", p.port);
            m.put("dest", p.dest);
            m.put("disAdres", p.disAdres);
            m.put("hazir", p.hazir());
            l.add(m);
        }
        return l;
    }

    private Map<String, Object> profillerHaritasi() {
        return durumHaritasi();
    }

    // ------------------------------------------------------------ profil işlemleri

    private Map<String, Object> profilKaydet(Map<String, Object> a) {
        Depo.Profil p = Depo.aktif(ctx);
        if (a.containsKey("ad")) p.ad = Json.al(a, "ad", p.ad).trim();
        if (a.containsKey("port")) p.port = (int) Json.alSayi(a, "port", p.port);
        if (a.containsKey("dest")) p.dest = temizHost(Json.al(a, "dest", p.dest));
        if (a.containsKey("disAdres")) p.disAdres = temizHost(Json.al(a, "disAdres", p.disAdres));
        if (p.ad.isEmpty()) p.ad = "Ev";
        if (p.port < 1024 || p.port > 65535) return Sonuc.hata("Port 1024–65535 arasında olmalı");
        if (p.dest.isEmpty() || !p.dest.matches("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?")) {
            return Sonuc.hata("Hedef site geçersiz (ör. www.turkiye.gov.tr)");
        }
        if (!p.disAdres.isEmpty() && !p.disAdres.matches("[A-Za-z0-9.:\\[\\]-]+")) {
            return Sonuc.hata("Dış adres geçersiz");
        }
        boolean degisti = Xray.calisiyor();
        Depo.kaydet(ctx, p);
        if (degisti && Ayarlar.al(ctx).calismaIstek()) {
            // ayarlar değişti → süreci tazele
            Xray.durdur();
        }
        Map<String, Object> m = durumHaritasi();
        m.put("mesaj", "Kaydedildi");
        return m;
    }

    private Map<String, Object> profilEkle() {
        Depo.Profil p = Depo.bosProfil();
        String[] k = Xray.anahtarUret(ctx);
        if (k == null) return Sonuc.hata("Anahtar üretilemedi: " + Xray.sonHata());
        p.ozel = k[0];
        p.acik = k[1];
        int sayi = Depo.listele(ctx).size();
        p.ad = sayi == 0 ? "Ev" : "Sunucu " + (sayi + 1);
        Depo.kaydet(ctx, p);
        if (Xray.calisiyor()) Xray.durdur();
        return durumHaritasi();
    }

    private Map<String, Object> anahtarUret() {
        Depo.Profil p = Depo.aktif(ctx);
        String[] k = Xray.anahtarUret(ctx);
        if (k == null) return Sonuc.hata("Anahtar üretilemedi: " + Xray.sonHata());
        p.ozel = k[0];
        p.acik = k[1];
        p.uuid = java.util.UUID.randomUUID().toString();
        p.sid = Depo.rastgeleHex(4);
        Depo.kaydet(ctx, p);
        boolean calisiyordu = Xray.calisiyor();
        if (calisiyordu) Xray.durdur();
        Map<String, Object> m = durumHaritasi();
        m.put("mesaj", "Yeni anahtarlar üretildi — eski bağlantılar artık çalışmaz");
        return m;
    }

    private Map<String, Object> profilIceAl(String kod) {
        Map<String, Object> c = Depo.koduCoz(kod);
        if (!Json.alBool(c, "ok", false)) return c;
        Depo.Profil p = Depo.bosProfil();
        p.ad = Json.al(c, "ad", "İçe aktarıldı");
        p.port = (int) Json.alSayi(c, "port", 8443);
        p.dest = Json.al(c, "dest", "www.turkiye.gov.tr");
        p.uuid = Json.al(c, "uuid", p.uuid);
        p.acik = Json.al(c, "acik", "");
        p.sid = Json.al(c, "sid", "");
        p.disAdres = Json.al(c, "disAdres", "");
        p.fp = Json.al(c, "fp", "chrome");
        p.akis = Json.al(c, "akis", "xtls-rprx-vision");
        p.ozel = ""; // kod özel anahtar taşımaz: bu kayıt "istemci kaydı"dır
        Depo.kaydet(ctx, p);
        Map<String, Object> m = durumHaritasi();
        m.put("mesaj", "Profil kaydedildi. Bu bir istemci kaydı; sunucu olarak çalıştırmak için "
                + "bu profilde 'Anahtarları yenile' gerekir.");
        return m;
    }

    private static String temizHost(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase();
        if (t.startsWith("https://")) t = t.substring(8);
        if (t.startsWith("http://")) t = t.substring(7);
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        if (t.endsWith(":443")) t = t.substring(0, t.length() - 4);
        return t;
    }

    // ------------------------------------------------------------ istemci modu

    private Map<String, Object> istemciEkle(String kod) {
        Istemciler.Istemci i;
        String duz = kod == null ? "" : kod.trim();
        if (duz.startsWith("vless://")) {
            // QR'dan vless linki okundu (sunucu sekmesindeki QR link kodlar)
            Map<String, Object> v = Istemciler.vlessCoz(duz);
            if (!Json.alBool(v, "ok", false)) return v;
            i = (Istemciler.Istemci) v.get("istemci");
        } else {
            Map<String, Object> c = Depo.koduCoz(kod);
            if (!Json.alBool(c, "ok", false)) return c;
            i = new Istemciler.Istemci();
            i.id = Depo.rastgeleHex(4);
            i.ad = Json.al(c, "ad", "Sunucu");
            i.port = (int) Json.alSayi(c, "port", 8443);
            i.dest = Json.al(c, "dest", "www.turkiye.gov.tr");
            i.uuid = Json.al(c, "uuid", "");
            i.acik = Json.al(c, "acik", "");
            i.sid = Json.al(c, "sid", "");
            i.adres = Json.al(c, "disAdres", "");
            i.yerel = Json.al(c, "yerelIp", "");
            i.fp = Json.al(c, "fp", "chrome");
            i.akis = Json.al(c, "akis", "xtls-rprx-vision");
        }
        if (i.adres.isEmpty() && i.yerel.isEmpty()) {
            return Sonuc.hata("Kodda sunucu adresi yok (sunucu tarafında 'Dış adres' girilmemiş)");
        }
        Istemciler.kaydet(ctx, i);
        Map<String, Object> m = durumHaritasi();
        m.put("mesaj", "Sunucu eklendi: " + i.ad + " · " + (i.adres.isEmpty() ? i.yerel : i.adres));
        return m;
    }

    private Map<String, Object> istemciSil(String id) {
        if (!Istemciler.sil(ctx, id)) return Sonuc.hata("İstemci profili bulunamadı");
        return durumHaritasi();
    }

    private Map<String, Object> istemciSec(String id) {
        Istemciler.aktifYap(ctx, id);
        return durumHaritasi();
    }

    private Map<String, Object> istemciBagla() {
        if (Istemciler.aktif(ctx) == null) return Sonuc.hata("Önce bir sunucu ekle (QR okut / kod yapıştır)");
        if (VpnServisi.izinGerek(ctx)) {
            Map<String, Object> m = Sonuc.basarili("VPN izni isteniyor");
            m.put("izinGerek", true);
            return m;
        }
        VpnServisi.bagla(ctx);
        Map<String, Object> m = durumHaritasi();
        m.put("mesaj", "Bağlanılıyor…");
        return m;
    }

    // ------------------------------------------------------------ ayarlar

    private Map<String, Object> ayarOku() {
        Map<String, Object> m = Sonuc.basarili("");
        m.put("sadeceWifi", Ayarlar.al(ctx).sadeceWifi());
        m.put("otoBasla", Ayarlar.al(ctx).otoBasla());
        m.put("panoSn", Ayarlar.al(ctx).panoSn());
        m.put("kilavuzGoruldu", Ayarlar.al(ctx).kilavuzGoruldu());
        return m;
    }

    private Map<String, Object> ayarYaz(Map<String, Object> a) {
        String k = Json.al(a, "a", "");
        if ("sadeceWifi".equals(k)) {
            Ayarlar.al(ctx).sadeceWifi(Json.alBool(a, "b", true));
        } else if ("otoBasla".equals(k)) {
            Ayarlar.al(ctx).otoBasla(Json.alBool(a, "b", true));
        } else if ("panoSn".equals(k)) {
            Ayarlar.al(ctx).panoSn((int) Json.alSayi(a, "b", 45));
        } else {
            return Sonuc.hata("Bilinmeyen ayar: " + k);
        }
        return ayarOku();
    }

    private String surumAd() {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "?";
        }
    }

    private int surumKod() {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionCode;
        } catch (Throwable e) {
            return 0;
        }
    }
}
