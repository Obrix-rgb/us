package dev.obrix.us;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

/**
 * Gömülü Xray-core sürecinin yöneticisi.
 *
 * İkili dosya APK içinde lib/arm64-v8a/libxray.so adıyla taşınır (Android 10+ yalnız
 * nativeLibraryDir'den exec'e izin verir). Ayarlar burada JSON'a çevrilip
 * files/xray/config.json dosyasına yazılır ve süreç "xray run -c ..." ile başlatılır.
 */
public final class Xray {
    private static final int GUNLUK_SINIR = 400;
    private static final Object KILIT = new Object();
    private static final LinkedList<String> GUNLUK = new LinkedList<>();

    private static Process proc;
    private static Thread okuyucu;
    private static volatile boolean calisiyor = false;
    private static volatile long sonCikisZaman = 0L;
    private static volatile int sonCikisKodu = 0;
    private static volatile String sonHata = "";
    private static volatile int aktifPort = 0;

    /** Süreç beklenmedik biçimde bittikçe çağrılır (servis yeniden başlatır). */
    public interface Dinleyici {
        void kapandi(int kod);
    }

    public static volatile Dinleyici dinleyici;

    private Xray() {
    }

    // ------------------------------------------------------------ ikili dosya

    public static File ikili(Context c) {
        return new File(c.getApplicationInfo().nativeLibraryDir, "libxray.so");
    }

    public static boolean ikiliVar(Context c) {
        File f = ikili(c);
        return f.exists();
    }

    private static File yapDir(Context c) {
        File d = new File(c.getFilesDir(), "xray");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    // ------------------------------------------------------------ komut çalıştırma (kısa)

    /** xray'i kısa bir komutla çalıştırıp çıktısını döndürür (ör. "version", "x25519"). */
    private static String komut(Context c, int zamanAsimiMs, String... args) {
        Process p = null;
        try {
            List<String> komut = new ArrayList<>();
            komut.add(ikili(c).getAbsolutePath());
            Collections.addAll(komut, args);
            ProcessBuilder pb = new ProcessBuilder(komut);
            pb.redirectErrorStream(true);
            pb.directory(yapDir(c));
            pb.environment().put("XRAY_LOCATION_ASSET", yapDir(c).getAbsolutePath());
            p = pb.start();
            final Process fp = p;
            final StringBuilder sb = new StringBuilder();
            Thread oku = new Thread(new Runnable() {
                @Override
                public void run() {
                    try (InputStream in = fp.getInputStream()) {
                        byte[] b = new byte[4096];
                        int r;
                        while ((r = in.read(b)) > 0) sb.append(new String(b, 0, r, StandardCharsets.UTF_8));
                    } catch (Throwable ignored) {
                    }
                }
            }, "us-xray-komut");
            oku.setDaemon(true);
            oku.start();
            boolean bitti = p.waitFor(zamanAsimiMs, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (!bitti) {
                p.destroyForcibly();
                return "";
            }
            oku.join(800);
            return sb.toString();
        } catch (Throwable e) {
            sonHata = e.getClass().getSimpleName() + ": " + e.getMessage();
            return "";
        } finally {
            if (p != null) try {
                p.destroy();
            } catch (Throwable ignored) {
            }
        }
    }

    /** "Xray 26.12.22 (Xray, Penetrates Everything.) ..." satırından sürüm. */
    public static String surum(Context c) {
        String s = komut(c, 6000, "version");
        for (String satir : s.split("\n")) {
            String t = satir.trim();
            if (t.startsWith("Xray ")) {
                String[] p = t.split("\\s+");
                if (p.length >= 2) return p[1];
            }
        }
        return "";
    }

    /**
     * xray x25519 → [özel, açık] (base64url, 43 karakter).
     * Çıktı biçimi: "PrivateKey: ..." / "PublicKey: ..." (eski sürümlerde "Password: ...").
     */
    public static String[] anahtarUret(Context c) {
        return anahtarAyristir(komut(c, 8000, "x25519"));
    }

    /** "xray x25519" çıktısını ayrıştırır: hem yeni ("PrivateKey/PublicKey") hem eski ("Password") biçim. */
    public static String[] anahtarAyristir(String s) {
        if (s == null) return null;
        String ozel = null, acik = null;
        for (String satir : s.split("\n")) {
            String t = satir.trim();
            int i = t.indexOf(':');
            if (i <= 0) continue;
            String ad = t.substring(0, i).trim().toLowerCase();
            String deger = t.substring(i + 1).trim();
            if (deger.isEmpty()) continue;
            if (ad.contains("private")) ozel = deger;
            else if (ad.contains("public") || ad.contains("password")) acik = deger;
        }
        if (ozel == null || acik == null) return null;
        return new String[]{ozel, acik};
    }

    // ------------------------------------------------------------ yapılandırma

    /** Sunucu modunda erişim kaydı: "from 1.2.3.4 accepted tcp:x.com:443 [giris >> dogrudan]". */
    public static File erisimDosyasi(Context c) {
        return new File(yapDir(c), "access.log");
    }

    /** İstemci (VPN) modu erişim kaydı: tun inbound'dan geçen her bağlantı. */
    public static File erisimDosyasiIstek(Context c) {
        return new File(yapDir(c), "access-istemci.log");
    }

    public static String yapilandirma(Depo.Profil p) {
        return yapilandirma(p, "");
    }

    public static String yapilandirma(Depo.Profil p, String erisimYolu) {
        return yapilandirma(p, erisimYolu, null);
    }

    /**
     * @param dnsSunuculari istemciden gelen DNS sorgularını yanıtlayacak sunucular
     *                      (DnsTani'nin seçtiği liste). null/boşsa varsayılan DoH listesi.
     */
    public static String yapilandirma(Depo.Profil p, String erisimYolu, List<String> dnsSunuculari) {
        String dest = p.dest == null ? "" : p.dest.trim();
        if (dest.endsWith(":443")) dest = dest.substring(0, dest.length() - 4);
        String log = erisimYolu == null || erisimYolu.isEmpty()
                ? "{\"loglevel\": \"warning\"}"
                : "{\"loglevel\": \"warning\", \"access\": \"" + erisimYolu + "\"}";
        List<String> dns = new ArrayList<>();
        if (dnsSunuculari != null) {
            for (String s : dnsSunuculari) {
                if (s == null) continue;
                String t = s.trim().replace("\"", "");
                // alan adı (ör. "localhost") Android'de çalışmaz → listeye hiç girmez
                if (t.isEmpty() || (!t.contains("://") && !ipMi(t))) continue;
                if (!dns.contains(t)) dns.add(t);
            }
        }
        if (dns.isEmpty()) {
            dns = DnsTani.varsayilan();
        } else {
            // doğrulanmış sunucular başta; DoH varsayılanları yedek olarak sona eklenir
            for (String y : DnsTani.varsayilan()) {
                if (!dns.contains(y)) dns.add(y);
            }
        }
        StringBuilder dnsJson = new StringBuilder();
        for (String s : dns) {
            if (dnsJson.length() > 0) dnsJson.append(", ");
            dnsJson.append("\"").append(s).append("\"");
        }
        if (dnsJson.length() == 0) dnsJson.append("\"").append(DnsTani.DOH_8).append("\"");
        return "{\n"
                + "  \"log\": " + log + ",\n"
                // DNS: istemciden gelen 53/udp sorguları sunucu yanıtlar. Uygulama önce
                // telefonun kendi ağ DNS'ini dener (DnsTani), çalışanları buraya koyar;
                // hiçbiri çalışmazsa DoH (443/TCP) yedek olarak kalır.
                // "localhost" (sistem çözümleyici) Android'de çalışmaz — Go,
                // /etc/resolv.conf olmayınca 127.0.0.1:53'e düşer.
                + "  \"dns\": {\"servers\": [" + dnsJson + "]},\n"
                + "  \"inbounds\": [{\n"
                + "    \"tag\": \"giris\",\n"
                + "    \"listen\": \"0.0.0.0\",\n"
                + "    \"port\": " + p.port + ",\n"
                + "    \"protocol\": \"vless\",\n"
                + "    \"settings\": {\n"
                + "      \"clients\": [{\"id\": \"" + p.uuid + "\", \"flow\": \"" + p.akis
                + "\", \"email\": \"us\"}],\n"
                + "      \"decryption\": \"none\"\n"
                + "    },\n"
                + "    \"streamSettings\": {\n"
                + "      \"network\": \"raw\",\n"
                + "      \"security\": \"reality\",\n"
                + "      \"realitySettings\": {\n"
                + "        \"show\": false,\n"
                + "        \"target\": \"" + dest + ":443\",\n"
                + "        \"xver\": 0,\n"
                + "        \"serverNames\": [\"" + dest + "\"],\n"
                + "        \"privateKey\": \"" + p.ozel + "\",\n"
                + "        \"shortIds\": [\"" + p.sid + "\"]\n"
                + "      }\n"
                + "    },\n"
                + "    \"sniffing\": {\"enabled\": true, \"destOverride\": [\"http\", \"tls\", \"quic\"],"
                + " \"routeOnly\": true}\n"
                + "  }],\n"
                + "  \"outbounds\": [\n"
                + "    {\"tag\": \"dogrudan\", \"protocol\": \"freedom\","
                + " \"settings\": {\"domainStrategy\": \"UseIP\"}},\n"
                + "    {\"tag\": \"engel\", \"protocol\": \"blackhole\"},\n"
                + "    {\"tag\": \"dns\", \"protocol\": \"dns\", \"settings\": {}}\n"
                + "  ],\n"
                + "  \"routing\": {\n"
                + "    \"domainStrategy\": \"AsIs\",\n"
                + "    \"rules\": [\n"
                + "      {\"type\": \"field\", \"inboundTag\": [\"giris\"], \"port\": \"53\","
                + " \"outboundTag\": \"dns\"},\n"
                // Xray'in kendi DNS istemcisi de yönlendirmeden geçer: modemin DNS'i
                // (ör. 192.168.1.1) özel IP kuralına takılmasın diye önce izin veriyoruz.
                + dnsIzinKurali(dns)
                + "      {\"type\": \"field\", \"outboundTag\": \"engel\", \"ip\": [\n"
                + "        \"0.0.0.0/8\", \"10.0.0.0/8\", \"100.64.0.0/10\", \"127.0.0.0/8\",\n"
                + "        \"169.254.0.0/16\", \"172.16.0.0/12\", \"192.168.0.0/16\",\n"
                + "        \"::1/128\", \"fc00::/7\", \"fe80::/10\"]}\n"
                + "    ]\n"
                + "  }\n"
                + "}\n";
    }

    /**
     * Düz DNS sunucularına (IP) 53/udp'de doğrudan çıkış izni veren yönlendirme kuralı.
     * DoH (https://...) ve alan adı biçimli sunucular kurala girmez; onlar 443'e gider.
     */
    static String dnsIzinKurali(List<String> dnsSunuculari) {
        if (dnsSunuculari == null) return "";
        StringBuilder ip = new StringBuilder();
        for (String s : dnsSunuculari) {
            if (s == null) continue;
            String t = s.trim();
            if (t.isEmpty() || t.contains("://")) continue;
            if (!ipMi(t)) continue;
            if (ip.length() > 0) ip.append(", ");
            ip.append("\"").append(t.contains(":") ? t + "/128" : t + "/32").append("\"");
        }
        if (ip.length() == 0) return "";
        return "      {\"type\": \"field\", \"ip\": [" + ip
                + "], \"port\": \"53\", \"outboundTag\": \"dogrudan\"},\n";
    }

    /** Kaba IP kontrolü: yalnız rakam/nokta (IPv4) ya da iki nokta içeren (IPv6). */
    static boolean ipMi(String t) {
        if (t.contains(":")) return t.matches("[0-9a-fA-F:]+");
        return t.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}");
    }

    // ------------------------------------------------------------ istemci yapılandırması

    /**
     * İstemci (VPN) modu: tun inbound (fd Android VpnService'ten gelir) → VLESS-REALITY outbound.
     * Bu yapılandırmada "inbounds[0].settings.name" Android'de önemsizdir (fd kullanılır).
     */
    public static String istemciYapilandirma(Istemciler.Istemci i, String host) {
        return istemciYapilandirma(i, host, "");
    }

    public static String istemciYapilandirma(Istemciler.Istemci i, String host, String erisimYolu) {
        String h = host == null ? "" : host.trim();
        String dest = i.dest == null ? "" : i.dest.trim();
        if (dest.endsWith(":443")) dest = dest.substring(0, dest.length() - 4);
        String fp = (i.fp == null || i.fp.isEmpty()) ? "chrome" : i.fp;
        String akis = (i.akis == null || i.akis.isEmpty()) ? "xtls-rprx-vision" : i.akis;
        String log = erisimYolu == null || erisimYolu.isEmpty()
                ? "{\"loglevel\": \"warning\"}"
                : "{\"loglevel\": \"warning\", \"access\": \"" + erisimYolu + "\"}";
        return "{\n"
                + "  \"log\": " + log + ",\n"
                + "  \"inbounds\": [{\n"
                + "    \"tag\": \"tun\",\n"
                + "    \"port\": 0,\n"
                + "    \"protocol\": \"tun\",\n"
                + "    \"settings\": {\"name\": \"tun0\", \"mtu\": 1500},\n"
                + "    \"sniffing\": {\"enabled\": true, \"destOverride\": [\"http\", \"tls\", \"quic\"],"
                + " \"routeOnly\": true}\n"
                + "  }],\n"
                + "  \"outbounds\": [{\n"
                + "    \"tag\": \"vless\",\n"
                + "    \"protocol\": \"vless\",\n"
                + "    \"settings\": {\"address\": \"" + h + "\", \"port\": " + i.port
                + ", \"id\": \"" + i.uuid + "\", \"encryption\": \"none\", \"flow\": \""
                + akis + "\"},\n"
                + "    \"streamSettings\": {\n"
                + "      \"network\": \"raw\",\n"
                + "      \"security\": \"reality\",\n"
                + "      \"realitySettings\": {\n"
                + "        \"serverName\": \"" + dest + "\",\n"
                + "        \"fingerprint\": \"" + fp + "\",\n"
                + "        \"publicKey\": \"" + i.acik + "\",\n"
                + "        \"shortId\": \"" + i.sid + "\",\n"
                + "        \"spiderX\": \"/\"\n"
                + "      }\n"
                + "    }\n"
                + "  }],\n"
                + "  \"routing\": {\n"
                + "    \"domainStrategy\": \"AsIs\",\n"
                + "    \"rules\": [\n"
                + "      {\"type\": \"field\", \"outboundTag\": \"vless\", \"network\": \"tcp,udp\"}\n"
                + "    ]\n"
                + "  }\n"
                + "}\n";
    }

    // ------------------------------------------------------------ süreç

    public static boolean basla(Context c, Depo.Profil p) {
        return basla(c, p, null);
    }

    /** @param dnsSunuculari DnsTani'nin seçtiği, çalıştığı doğrulanmış DNS sunucuları. */
    public static boolean basla(Context c, Depo.Profil p, List<String> dnsSunuculari) {
        if (p == null || !p.hazir()) {
            sonHata = "Profil eksik: anahtar üret";
            return false;
        }
        try {
            File erisim = erisimDosyasi(c);
            if (erisim.exists() && erisim.length() > 512 * 1024 && !erisim.delete()) {
                erisim.deleteOnExit();
            }
            String cfg = yapilandirma(p, erisim.getAbsolutePath(), dnsSunuculari);
            String ek = "port " + p.port + " · hedef " + p.dest;
            return calistir(c, cfg, -1, ek, p.port);
        } catch (Throwable e) {
            sonHata = e.getClass().getSimpleName() + ": " + e.getMessage();
            return false;
        }
    }

    /** İstemci (VPN) sürecini verilen TUN fd'siyle başlatır. */
    public static boolean baslaTun(Context c, Istemciler.Istemci i, String host, int tunFd) {
        try {
            File erisim = erisimDosyasiIstek(c);
            if (erisim.exists() && erisim.length() > 512 * 1024 && !erisim.delete()) {
                erisim.deleteOnExit();
            }
            String cfg = istemciYapilandirma(i, host, erisim.getAbsolutePath());
            return calistir(c, cfg, tunFd, "istemci · " + host + ":" + i.port, 0);
        } catch (Throwable e) {
            sonHata = e.getClass().getSimpleName() + ": " + e.getMessage();
            return false;
        }
    }

    private static boolean calistir(Context c, String cfgJson, int tunFd, String baslik, int port) {
        synchronized (KILIT) {
            if (calisiyor) return true;
            sonHata = "";
            if (!ikiliVar(c)) {
                sonHata = "Xray ikilisi yok: " + ikili(c).getAbsolutePath();
                return false;
            }
            try {
                File dir = yapDir(c);
                File cfg = new File(dir, "config.json");
                byte[] veri = cfgJson.getBytes(StandardCharsets.UTF_8);
                try (FileOutputStream out = new FileOutputStream(cfg)) {
                    out.write(veri);
                }
                List<String> komut = new ArrayList<>();
                komut.add(ikili(c).getAbsolutePath());
                komut.add("run");
                komut.add("-c");
                komut.add(cfg.getAbsolutePath());
                ProcessBuilder pb = new ProcessBuilder(komut);
                pb.redirectErrorStream(true);
                pb.directory(dir);
                pb.environment().put("XRAY_LOCATION_ASSET", dir.getAbsolutePath());
                if (tunFd >= 0) {
                    pb.environment().put("xray.tun.fd", String.valueOf(tunFd));
                    // Android fork sonrası 4 ve üstündeki fd'leri kapatır; TUN'u 0 (stdin) üzerinden
                    // devretmek için stdin'i "devral" (inherit) yapıyoruz.
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                }
                final Process pr = pb.start();
                proc = pr;
                aktifPort = port;
                calisiyor = true;
                sonCikisKodu = 0;
                ekle("— başlatıldı · " + baslik + " · Üs " + surumAd(c) + " —");
                okuyucu = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try (BufferedReader br = new BufferedReader(
                                new InputStreamReader(pr.getInputStream(), StandardCharsets.UTF_8))) {
                            String satir;
                            while ((satir = br.readLine()) != null) ekle(satir);
                        } catch (Throwable ignored) {
                        } finally {
                            int kod = 0;
                            try {
                                kod = pr.waitFor();
                            } catch (Throwable ignored) {
                            }
                            boolean bizim;
                            synchronized (KILIT) {
                                bizim = proc == pr;
                                if (bizim) {
                                    calisiyor = false;
                                    sonCikisZaman = System.currentTimeMillis();
                                    sonCikisKodu = kod;
                                    ekle("— süreç kapandı (kod " + kod + ") —");
                                }
                            }
                            if (bizim) {
                                Dinleyici d = dinleyici;
                                if (d != null) {
                                    try {
                                        d.kapandi(kod);
                                    } catch (Throwable ignored) {
                                    }
                                }
                            }
                        }
                    }
                }, "us-xray-oku");
                okuyucu.setDaemon(true);
                okuyucu.start();
                return true;
            } catch (Throwable e) {
                sonHata = e.getClass().getSimpleName() + ": " + e.getMessage();
                calisiyor = false;
                return false;
            }
        }
    }

    public static void durdur() {
        Process pr;
        synchronized (KILIT) {
            pr = proc;
            proc = null;
            calisiyor = false;
        }
        if (pr != null) {
            try {
                pr.destroy();
                if (!pr.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) pr.destroyForcibly();
            } catch (Throwable ignored) {
                try {
                    pr.destroyForcibly();
                } catch (Throwable ignored2) {
                }
            }
        }
    }

    public static boolean calisiyor() {
        return calisiyor;
    }

    public static long sonCikisZaman() {
        return sonCikisZaman;
    }

    public static int sonCikisKodu() {
        return sonCikisKodu;
    }

    public static String sonHata() {
        return sonHata;
    }

    public static void sonHata(String s) {
        sonHata = s == null ? "" : s;
    }

    public static int aktifPort() {
        return aktifPort;
    }

    /** 127.0.0.1:port dinleniyor mu (sürecin gerçekten ayakta olduğunu doğrulamak için). */
    public static boolean dinliyorMu(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 400);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Paket sürüm adı (günlük satırında görünür). */
    public static String surumAd(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "?";
        }
    }

    // ------------------------------------------------------------ günlük

    /** Dışarıdan günlük satırı ekle (servis katmanından teşhis notları). */
    public static void not(String satir) {
        ekle(satir);
    }

    private static void ekle(String satir) {
        synchronized (GUNLUK) {
            GUNLUK.add(satir == null ? "" : satir);
            while (GUNLUK.size() > GUNLUK_SINIR) GUNLUK.removeFirst();
        }
    }

    public static List<String> gunluk() {
        synchronized (GUNLUK) {
            return new ArrayList<>(GUNLUK);
        }
    }

    public static void gunlukTemizle() {
        synchronized (GUNLUK) {
            GUNLUK.clear();
        }
    }
}
