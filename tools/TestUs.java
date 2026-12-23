package dev.obrix.us;

import java.util.Map;

/** Üs — JVM testleri (Android'siz çekirdek mantık): yapılandırma, link, eşleştirme kodu, anahtar ayrıştırma. */
public final class TestUs {
    static int gecen = 0, kalan = 0;

    static void ok(boolean kosul, String ad) {
        if (kosul) {
            gecen++;
            System.out.println("  gecti: " + ad);
        } else {
            kalan++;
            System.out.println("  KALDI: " + ad);
        }
    }

    static Depo.Profil ornek() {
        Depo.Profil p = new Depo.Profil();
        p.id = "abcd1234";
        p.ad = "Ev Sunucu";
        p.port = 8443;
        p.dest = "www.turkiye.gov.tr";
        p.uuid = "11111111-2222-3333-4444-555555555555";
        p.ozel = "OZEL-ANAHTAR-gizli";
        p.acik = "ACIK-ANAHTAR";
        p.sid = "a1b2c3d4";
        p.disAdres = "ev.duckdns.org";
        return p;
    }

    public static void main(String[] a) {
        System.out.println("— yapılandırma");
        String cfg = Xray.yapilandirma(ornek());
        ok(cfg.contains("\"port\": 8443"), "port yazıldı");
        ok(cfg.contains("\"network\": \"raw\""), "ağ raw");
        ok(cfg.contains("\"security\": \"reality\""), "güvenlik reality");
        ok(cfg.contains("\"target\": \"www.turkiye.gov.tr:443\""), "hedef :443 eklendi");
        ok(cfg.contains("\"serverNames\": [\"www.turkiye.gov.tr\"]"), "serverNames hedefe eşit");
        ok(cfg.contains("\"privateKey\": \"OZEL-ANAHTAR-gizli\""), "özel anahtar yazıldı");
        ok(cfg.contains("\"shortIds\": [\"a1b2c3d4\"]"), "shortId yazıldı");
        ok(cfg.contains("\"xtls-rprx-vision\""), "flow vision");
        ok(cfg.contains("\"decryption\": \"none\""), "decryption none");
        ok(!cfg.contains("geoip:") && !cfg.contains("geosite:"), "geo veri dosyası gerekmiyor");
        ok(cfg.contains("\"dns\": {\"servers\": [\"https://8.8.8.8/dns-query\""),
                "dns bölümü: DoH (443/TCP) — 53/udp engelini aşar");
        ok(!cfg.contains("\"localhost\""), "Android'de çalışmayan localhost çözümleyici kullanılmıyor");
        ok(cfg.contains("\"tag\": \"dns\", \"protocol\": \"dns\""), "dns outbound var");
        int k53 = cfg.indexOf("\"port\": \"53\"");
        int kEngelKurali = cfg.indexOf("\"outboundTag\": \"engel\", \"ip\"");
        ok(k53 > 0 && kEngelKurali > 0 && k53 < kEngelKurali, "port 53 kuralı ilk sırada");
        Map<String, Object> j = Json.nesneOku(cfg);
        ok(j != null && Json.alDizi(j, "inbounds").size() == 1, "yapılandırma geçerli JSON");
        String destli = Xray.yapilandirma(yardimci("www.microsoft.com:443"));
        ok(destli.contains("\"target\": \"www.microsoft.com:443\""), "hedefteki :443 iki kez eklenmiyor");

        System.out.println("— DNS (1.2.7: çalışan çözümleyici seçimi)");
        java.util.List<String> duz = new java.util.ArrayList<>();
        duz.add("192.168.1.1");
        String cfgDuz = Xray.yapilandirma(ornek(), "", duz);
        ok(cfgDuz.contains("\"dns\": {\"servers\": [\"192.168.1.1\", \"https://8.8.8.8/dns-query\""),
                "doğrulanmış düz DNS ilk sırada, DoH yedek olarak arkada");
        ok(cfgDuz.contains("\"192.168.1.1/32\""),
                "DNS sunucusuna 53'te doğrudan çıkış izni var (özel IP kuralına takılmaz)");
        ok(cfgDuz.contains("\"dogrudan\"},\n      {\"type\": \"field\", \"outboundTag\": \"engel\""),
                "izin kuralı engel kuralından hemen önce (sıra doğru)");
        int izin = cfgDuz.indexOf("192.168.1.1/32");
        int engel = cfgDuz.indexOf("\"outboundTag\": \"engel\", \"ip\"");
        int g53 = cfgDuz.indexOf("\"port\": \"53\", \"outboundTag\": \"dns\"");
        ok(g53 > 0 && izin > g53 && engel > izin, "kural sırası: giriş 53 → dns, DNS izni, engel listesi");
        java.util.List<String> karisik = new java.util.ArrayList<>();
        karisik.add("8.8.8.8");
        karisik.add("https://1.1.1.1/dns-query");
        karisik.add("localhost");
        karisik.add("2001:4860:4860::8888");
        String cfgKar = Xray.yapilandirma(ornek(), "", karisik);
        ok(cfgKar.contains("\"8.8.8.8/32\"") && cfgKar.contains("\"2001:4860:4860::8888/128\""),
                "IPv4 /32, IPv6 /128 olarak izin kuralına girdi");
        ok(!cfgKar.contains("https://1.1.1.1/dns-query/") && !cfgKar.contains("localhost/"),
                "DoH adresi ve alan adı izin kuralına girmez (443'e kendisi gider)");
        ok(!cfgKar.contains("\"localhost\""), "alan adı (localhost) dns.servers'a hiç yazılmaz");
        ok(cfgKar.contains("\"dns\": {\"servers\": [\"8.8.8.8\", \"https://1.1.1.1/dns-query\""),
                "karışık liste olduğu gibi yazıldı");
        ok(!cfg.contains("https://8.8.8.8/dns-query/32") && !cfg.contains("https://1.1.1.1/dns-query/32"),
                "varsayılan DoH adresleri izin kuralına girmez");
        ok(cfg.contains("\"9.9.9.9/32\""), "varsayılandaki düz DNS (9.9.9.9) izin kuralına girdi");
        byte[] sor = null;
        try {
            java.lang.reflect.Method m = DnsTani.class.getDeclaredMethod("sorgu", String.class);
            m.setAccessible(true);
            sor = (byte[]) m.invoke(null, "www.google.com");
        } catch (Throwable e) {
            sor = null;
        }
        ok(sor != null && sor.length == 12 + 16 + 4, "DNS sorgusu 32 bayt (12 başlık + ad + qtype/qclass)");
        ok(sor != null && sor[0] == 0x12 && sor[1] == 0x34 && sor[4] == 0 && sor[5] == 1, "sorgu başlığı: QDCOUNT=1");
        byte[] yanit = new byte[]{0x12, 0x34, (byte) 0x81, (byte) 0x80, 0, 1, 0, 1, 0, 0, 0, 0,
                (byte) 0xc0, 0x0c, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, (byte) 142, (byte) 251, (byte) 153, 0x77};
        boolean gecerli = false, yanlisId = true, nx = true;
        try {
            java.lang.reflect.Method m = DnsTani.class.getDeclaredMethod("gecerliYanit", byte[].class);
            m.setAccessible(true);
            gecerli = (Boolean) m.invoke(null, (Object) yanit);
            byte[] baska = yanit.clone();
            baska[0] = 0x11;
            yanlisId = (Boolean) m.invoke(null, (Object) baska);
            byte[] nxdomain = yanit.clone();
            nxdomain[3] = 0x03;
            nxdomain[7] = 0;
            nx = (Boolean) m.invoke(null, (Object) nxdomain);
        } catch (Throwable e) {
            gecerli = false;
        }
        ok(gecerli, "geçerli A yanıtı kabul edildi");
        ok(!yanlisId, "başka kimlikli yanıt reddedildi");
        ok(!nx, "NXDOMAIN (yanıtsız) reddedildi");
        java.util.List<String> da = DnsTani.duzAdaylar(java.util.Arrays.asList("192.168.1.1"));
        ok(da.size() >= 4 && "192.168.1.1".equals(da.get(0)) && da.contains("1.1.1.1"),
                "düz adaylar: ağ DNS'i önce, bilinen çözümleyiciler sonra");
        ok(DnsTani.duzAdaylar(java.util.Arrays.asList("1.1.1.1", "1.1.1.1")).size() == 3,
                "aynı aday tekrar eklenmedi");
        ok(DnsTani.varsayilan().contains(DnsTani.DOH_8), "varsayılan yedek hâlâ DoH");
        DnsTani.Sonuc bosSonuc = new DnsTani.Sonuc();
        ok(DnsTani.sec(bosSonuc).contains(DnsTani.DOH_8), "hiçbiri çalışmadıysa varsayılana düşer");
        DnsTani.Sonuc dolu = new DnsTani.Sonuc();
        dolu.sunucular.add("192.168.1.1");
        ok("192.168.1.1".equals(DnsTani.sec(dolu).get(0)), "çalışan varsa o seçilir");

        System.out.println("— link");
        String link = Depo.link(ornek(), "ev.duckdns.org");
        ok(link.startsWith("vless://11111111-2222-3333-4444-555555555555@ev.duckdns.org:8443?"), "vless başlığı");
        ok(link.contains("security=reality"), "reality");
        ok(link.contains("pbk=ACIK-ANAHTAR"), "pbk");
        ok(link.contains("sni=www.turkiye.gov.tr"), "sni");
        ok(link.contains("sid=a1b2c3d4"), "sid");
        ok(link.contains("fp=chrome"), "fp");
        ok(link.contains("flow=xtls-rprx-vision"), "flow");
        ok(link.endsWith("#Ev%20Sunucu"), "ad URL kodlandı");
        ok(!link.contains("OZEL-ANAHTAR"), "özel anahtar linke girmedi");
        ok(Depo.link(ornek(), "").isEmpty(), "host yoksa link boş");
        Depo.Profil v6 = ornek();
        v6.disAdres = "2001:db8::1";
        ok(Depo.link(v6, v6.disAdres).contains("@[2001:db8::1]:8443"), "IPv6 köşeli parantez");

        System.out.println("— eşleştirme kodu");
        String kod = Depo.kod(ornek());
        ok(kod.startsWith("USN1|"), "USN1 öneki");
        ok(!kod.contains("OZEL-ANAHTAR"), "kod özel anahtar içermez");
        Map<String, Object> c = Depo.koduCoz(kod);
        ok(Json.alBool(c, "ok", false), "kod çözüldü");
        ok("11111111-2222-3333-4444-555555555555".equals(Json.al(c, "uuid", "")), "uuid aynı");
        ok("ACIK-ANAHTAR".equals(Json.al(c, "acik", "")), "açık anahtar aynı");
        ok("a1b2c3d4".equals(Json.al(c, "sid", "")), "sid aynı");
        ok((int) Json.alSayi(c, "port", 0) == 8443, "port aynı");
        ok("www.turkiye.gov.tr".equals(Json.al(c, "dest", "")), "dest aynı");
        ok("ev.duckdns.org".equals(Json.al(c, "disAdres", "")), "dış adres aynı");
        ok("Ev Sunucu".equals(Json.al(c, "ad", "")), "ad aynı");
        ok("USN1|bozuk".equals(Json.al(Depo.koduCoz("bozuk-kod"), "hata", "")) == false, "bozuk kod hata verir");
        ok(!Json.alBool(Depo.koduCoz("bozuk-kod"), "ok", true), "bozuk kod ok=false");

        System.out.println("— anahtar ayrıştırma");
        String yeni = "PrivateKey: AAAAozel\nPublicKey: BBBacik\nHash32: CCC\n";
        String[] k1 = Xray.anahtarAyristir(yeni);
        ok(k1 != null && "AAAAozel".equals(k1[0]) && "BBBacik".equals(k1[1]), "yeni biçim (PrivateKey/PublicKey)");
        String eski = "Private key: AAAAozel\nPublic key: BBBacik\n";
        String[] k2 = Xray.anahtarAyristir(eski);
        ok(k2 != null && "AAAAozel".equals(k2[0]) && "BBBacik".equals(k2[1]), "eski biçim (Private key/Public key)");
        String sifre = "PrivateKey: AAAAozel\nPassword: BBBacik\nHash32: CCC\n";
        String[] k3 = Xray.anahtarAyristir(sifre);
        ok(k3 != null && "BBBacik".equals(k3[1]), "Password alanı açık anahtar sayılır");
        ok(Xray.anahtarAyristir("bisey yok") == null, "eksik çıktı null");

        System.out.println("— profil yardımcıları");
        ok(ornek().hazir(), "hazir() true");
        Depo.Profil eksik = ornek();
        eksik.ozel = "";
        ok(!eksik.hazir(), "özel anahtar yoksa hazir() false");

        System.out.println();
        System.out.println("geçen: " + gecen + ", kalan: " + kalan);
        if (kalan > 0) System.exit(1);
    }

    static Depo.Profil yardimci(String dest) {
        Depo.Profil p = ornek();
        p.dest = dest;
        return p;
    }
}
