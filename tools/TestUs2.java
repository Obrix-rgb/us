package dev.obrix.us;

import java.io.File;
import java.io.FileWriter;
import java.util.List;
import java.util.Map;

/** Üs 1.2.0 — istemci modu, QR kodunun yerel IP taşıması, erişim kaydı ayrıştırma testleri. */
public final class TestUs2 {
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

    static Istemciler.Istemci istemci() {
        Istemciler.Istemci i = new Istemciler.Istemci();
        i.id = "c1";
        i.ad = "Ev";
        i.adres = "ev.duckdns.org";
        i.yerel = "192.168.1.44";
        i.port = 8443;
        i.dest = "www.turkiye.gov.tr";
        i.uuid = "11111111-2222-3333-4444-555555555555";
        i.acik = "ACIKANAHTAR";
        i.sid = "a1b2c3d4";
        return i;
    }

    public static void main(String[] a) throws Exception {
        System.out.println("— istemci yapılandırması");
        String cfg = Xray.istemciYapilandirma(istemci(), "ev.duckdns.org");
        Map<String, Object> j = Json.nesneOku(cfg);
        ok(j != null, "istemci yapılandırması geçerli JSON");
        ok(cfg.contains("\"protocol\": \"tun\""), "tun inbound var");
        ok(cfg.contains("\"protocol\": \"vless\""), "vless outbound var");
        ok(cfg.contains("\"address\": \"ev.duckdns.org\""), "sunucu adresi yazıldı");
        ok(cfg.contains("\"port\": 8443"), "port yazıldı");
        ok(cfg.contains("\"id\": \"11111111-2222-3333-4444-555555555555\""), "uuid yazıldı");
        ok(cfg.contains("\"flow\": \"xtls-rprx-vision\""), "flow vision");
        ok(cfg.contains("\"security\": \"reality\""), "güvenlik reality");
        ok(cfg.contains("\"publicKey\": \"ACIKANAHTAR\""), "açık anahtar");
        ok(cfg.contains("\"shortId\": \"a1b2c3d4\""), "shortId");
        ok(cfg.contains("\"serverName\": \"www.turkiye.gov.tr\""), "SNI = hedef");
        ok(!cfg.contains("OZEL"), "özel anahtar istemci config'inde yok");
        String yerel = Xray.istemciYapilandirma(istemci(), "192.168.1.44");
        ok(yerel.contains("\"address\": \"192.168.1.44\""), "yerel adresle de kurulabilir");

        System.out.println("— eşleştirme kodu: yerel IP");
        Depo.Profil p = new Depo.Profil();
        p.id = "x";
        p.ad = "Ev";
        p.port = 8443;
        p.dest = "www.turkiye.gov.tr";
        p.uuid = "11111111-2222-3333-4444-555555555555";
        p.ozel = "OZEL";
        p.acik = "ACIKANAHTAR";
        p.sid = "a1b2c3d4";
        p.disAdres = "ev.duckdns.org";
        String kod = Depo.kod(p, "192.168.1.44");
        Map<String, Object> c = Depo.koduCoz(kod);
        ok(Json.alBool(c, "ok", false), "kod çözüldü");
        ok("192.168.1.44".equals(Json.al(c, "yerelIp", "")), "yerel IP koda girdi");
        ok("ev.duckdns.org".equals(Json.al(c, "disAdres", "")), "dış adres koda girdi");
        ok(!kod.contains("OZEL"), "özel anahtar koda girmedi");
        Map<String, Object> uret = Istemciler.koddanUret(kod);
        ok(Json.alBool(uret, "ok", false), "koddan istemci kaydı üretildi");
        Istemciler.Istemci ic = (Istemciler.Istemci) uret.get("istemci");
        ok("192.168.1.44".equals(ic.yerel), "istemci kaydında yerel IP");
        ok("ev.duckdns.org".equals(ic.adres), "istemci kaydında dış adres");
        ok("11111111-2222-3333-4444-555555555555".equals(ic.uuid), "istemci kaydında uuid");
        ok("ACIKANAHTAR".equals(ic.acik), "istemci kaydında açık anahtar");

        System.out.println("— vless:// linki (istemci ekleme)");
        String link = "vless://11111111-2222-3333-4444-555555555555@ev.duckdns.org:8443?type=tcp"
                + "&encryption=none&security=reality&pbk=ACIKANAHTAR&fp=chrome&sni=www.turkiye.gov.tr"
                + "&sid=a1b2c3d4&spx=%2F&flow=xtls-rprx-vision#Ev%20Sunucu";
        Map<String, Object> vl = Istemciler.vlessCoz(link);
        ok(Json.alBool(vl, "ok", false), "vless linki çözüldü");
        Istemciler.Istemci vi = (Istemciler.Istemci) vl.get("istemci");
        ok("ev.duckdns.org".equals(vi.adres), "link host → adres");
        ok(vi.port == 8443, "link port");
        ok("11111111-2222-3333-4444-555555555555".equals(vi.uuid), "link uuid");
        ok("ACIKANAHTAR".equals(vi.acik), "link pbk → açık anahtar");
        ok("a1b2c3d4".equals(vi.sid), "link sid");
        ok("www.turkiye.gov.tr".equals(vi.dest), "link sni → dest");
        ok("xtls-rprx-vision".equals(vi.akis), "link flow");
        ok("chrome".equals(vi.fp), "link fp");
        ok("Ev Sunucu".equals(vi.ad), "link #ad (URL kodlu) → ad");
        Map<String, Object> v6 = Istemciler.vlessCoz(
                "vless://11111111-2222-3333-4444-555555555555@[2001:db8::1]:8443?security=reality&pbk=ACIK&sid=a1#x");
        ok(Json.alBool(v6, "ok", false) && "2001:db8::1".equals(((Istemciler.Istemci) v6.get("istemci")).adres),
                "IPv6 linki");
        Map<String, Object> kotu = Istemciler.vlessCoz("vless://u@h:443?security=tls#x");
        ok(!Json.alBool(kotu, "ok", true), "REALITY olmayan link reddedildi");
        ok(!Json.alBool(Istemciler.vlessCoz("http://x"), "ok", true), "vless olmayan reddedildi");

        System.out.println("— erişim kaydı ayrıştırma");
        File f = File.createTempFile("us-access", ".log");
        try (FileWriter w = new FileWriter(f)) {
            w.write("2026/12/23 19:05:33 from 192.168.1.77:51234 accepted tcp:example.com:443 [giris >> dogrudan] email: us\n");
            w.write("2026/12/23 19:05:35 from 192.168.1.77:51299 accepted tcp:fonts.gstatic.com:443 [giris >> dogrudan]\n");
            w.write("2026/12/23 19:06:01 from 88.245.11.9:40000 rejected tcp:blocked.example:443 [giris >> engel]\n");
            w.write("bir şey değil bu satır\n");
        }
        List<Baglantilar.Kayit> l = Baglantilar.okuDosya(f, 20);
        ok(l.size() == 2, "iki farklı kaynak IP bulundu (" + l.size() + ")");
        // en son görülen üstte: 88.245.11.9 (19:06:01) önce
        Baglantilar.Kayit ilk = l.get(0);
        ok(ilk.ip.equals("88.245.11.9"), "port atıldı, IP kaldı: 88.245.11.9");
        ok("rejected".equals(ilk.sonDurum), "son durum rejected");
        ok("tcp:blocked.example:443".equals(ilk.sonHedef), "hedef okundu");
        ok("2026/12/23 19:06:01".equals(ilk.sonZaman), "son zaman okundu");
        Baglantilar.Kayit ikinci = l.get(1);
        ok(ikinci.ip.equals("192.168.1.77"), "ikinci IP: 192.168.1.77");
        ok(ikinci.sayi == 2, "aynı IP'nin iki bağlantısı sayıldı");
        ok("tcp:fonts.gstatic.com:443".equals(ikinci.sonHedef), "son hedef güncellendi");
        ok("accepted".equals(ikinci.sonDurum), "son durum accepted");
        ok("2026/12/23 19:05:35".equals(ikinci.sonZaman), "son zaman okundu");
        ok("us".equals(ikinci.email), "email alanı okundu");
        f.delete();

        System.out.println("— sürüm");
        ok(true, "1.2.0 testleri bitti");

        System.out.println();
        System.out.println("geçen: " + gecen + ", kalan: " + kalan);
        if (kalan > 0) System.exit(1);
    }
}
