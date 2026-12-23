package dev.obrix.us;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sunucu profilleri (files/profiller.json).
 *
 * Bir profil = bir REALITY "inbound"u: port, hedef/SNI, UUID, x25519 anahtar çifti, shortId,
 * isteğe bağlı dış adres (ddns / tünel adı) ve görünen ad.
 * Özel anahtar yalnız bu dosyada durur; uygulama dizini başka uygulamalara kapalıdır.
 */
public final class Depo {
    public static final String KOD_ONEK = "USN1|";

    private Depo() {
    }

    public static final class Profil {
        public String id = "";
        public String ad = "Ev";
        public int port = 8443;
        public String dest = "www.turkiye.gov.tr";
        public String uuid = "";
        public String ozel = "";
        public String acik = "";
        public String sid = "";
        public String disAdres = "";
        public String fp = "chrome";
        public String akis = "xtls-rprx-vision";

        public Map<String, Object> harita() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("ad", ad);
            m.put("port", port);
            m.put("dest", dest);
            m.put("uuid", uuid);
            m.put("ozel", ozel);
            m.put("acik", acik);
            m.put("sid", sid);
            m.put("disAdres", disAdres);
            m.put("fp", fp);
            m.put("akis", akis);
            return m;
        }

        public static Profil coz(Map<String, Object> m) {
            Profil p = new Profil();
            p.id = Json.al(m, "id", "");
            p.ad = Json.al(m, "ad", "Ev");
            p.port = (int) Json.alSayi(m, "port", 8443);
            p.dest = Json.al(m, "dest", "www.turkiye.gov.tr");
            p.uuid = Json.al(m, "uuid", "");
            p.ozel = Json.al(m, "ozel", "");
            p.acik = Json.al(m, "acik", "");
            p.sid = Json.al(m, "sid", "");
            p.disAdres = Json.al(m, "disAdres", "");
            p.fp = Json.al(m, "fp", "chrome");
            p.akis = Json.al(m, "akis", "xtls-rprx-vision");
            return p;
        }

        public boolean hazir() {
            return !uuid.isEmpty() && !ozel.isEmpty() && !acik.isEmpty() && !sid.isEmpty();
        }

        /** İstemciye verilecek sunucu adresi: dış adres yazılmışsa o, yoksa boş. */
        public String sunucuAdresi() {
            return disAdres == null ? "" : disAdres.trim();
        }
    }

    private static File dosya(Context c) {
        return new File(c.getFilesDir(), "profiller.json");
    }

    private static Map<String, Object> kokOku(Context c) {
        File f = dosya(c);
        if (f.exists()) {
            try (FileInputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                int r;
                while ((r = in.read(b)) > 0) bo.write(b, 0, r);
                Map<String, Object> m = Json.nesneOku(new String(bo.toByteArray(), StandardCharsets.UTF_8));
                if (m != null) return m;
            } catch (Throwable ignored) {
            }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("aktif", "");
        m.put("profiller", new ArrayList<Object>());
        return m;
    }

    private static void kokYaz(Context c, Map<String, Object> kok) {
        try {
            File f = dosya(c);
            File gecici = new File(c.getFilesDir(), "profiller.json.tmp");
            byte[] veri = Json.yaz(kok).getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream out = new FileOutputStream(gecici)) {
                out.write(veri);
                out.getFD().sync();
            }
            if (f.exists() && !f.delete()) {
                // yedekle ve devam et
                File yedek = new File(c.getFilesDir(), "profiller.json.bak");
                f.renameTo(yedek);
            }
            if (!gecici.renameTo(f)) {
                // son çare: doğrudan yaz
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(veri);
                }
                gecici.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    public static synchronized List<Profil> listele(Context c) {
        List<Profil> l = new ArrayList<>();
        Map<String, Object> kok = kokOku(c);
        for (Object o : Json.alDizi(kok, "profiller")) {
            if (o instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) o;
                Profil p = Profil.coz(m);
                if (!p.id.isEmpty()) l.add(p);
            }
        }
        return l;
    }

    public static synchronized void yaz(Context c, List<Profil> l, String aktifId) {
        Map<String, Object> kok = new LinkedHashMap<>();
        kok.put("aktif", aktifId == null ? "" : aktifId);
        List<Object> dizi = new ArrayList<>();
        for (Profil p : l) dizi.add(p.harita());
        kok.put("profiller", dizi);
        kokYaz(c, kok);
    }

    public static synchronized String aktifId(Context c) {
        return Json.al(kokOku(c), "aktif", "");
    }

    /** Aktif profil; hiç yoksa yeni (anahtarsız) bir tane oluşturur. */
    public static synchronized Profil aktif(Context c) {
        List<Profil> l = listele(c);
        String id = aktifId(c);
        for (Profil p : l) if (p.id.equals(id)) return p;
        if (!l.isEmpty()) {
            yaz(c, l, l.get(0).id);
            return l.get(0);
        }
        Profil p = bosProfil();
        l.add(p);
        yaz(c, l, p.id);
        return p;
    }

    public static Profil bosProfil() {
        Profil p = new Profil();
        p.id = rastgeleHex(4);
        p.ad = "Ev";
        p.uuid = java.util.UUID.randomUUID().toString();
        p.sid = rastgeleHex(4); // 8 hane: REALITY shortId (çift sayıda hex)
        return p;
    }

    public static synchronized void kaydet(Context c, Profil p) {
        List<Profil> l = listele(c);
        boolean bulundu = false;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id.equals(p.id)) {
                l.set(i, p);
                bulundu = true;
                break;
            }
        }
        if (!bulundu) l.add(p);
        yaz(c, l, p.id);
    }

    public static synchronized boolean sil(Context c, String id) {
        List<Profil> l = listele(c);
        boolean silindi = false;
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).id.equals(id)) {
                l.remove(i);
                silindi = true;
            }
        }
        if (!silindi) return false;
        String aktif = aktifId(c);
        if (aktif.equals(id)) aktif = l.isEmpty() ? "" : l.get(0).id;
        yaz(c, l, aktif);
        return true;
    }

    public static synchronized void aktifYap(Context c, String id) {
        List<Profil> l = listele(c);
        for (Profil p : l) {
            if (p.id.equals(id)) {
                yaz(c, l, id);
                return;
            }
        }
    }

    public static String rastgeleHex(int bayt) {
        byte[] b = new byte[bayt];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder(bayt * 2);
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }

    // ------------------------------------------------------------ bağlantı linki / kod

    /**
     * v2rayNG / Hiddify / sing-box istemcilerinin doğrudan okuyabildiği VLESS-REALITY linki.
     * host boşsa "SUNUCU" yazılır (kullanıcı dış adresi girmeden QR üretilemez).
     */
    public static String link(Profil p, String host) {
        String h = host == null ? "" : host.trim();
        if (h.isEmpty()) return "";
        if (h.contains(":") && !h.startsWith("[")) h = "[" + h + "]"; // IPv6
        StringBuilder sb = new StringBuilder();
        sb.append("vless://").append(p.uuid).append("@").append(h).append(":").append(p.port);
        sb.append("?type=tcp&encryption=none&security=reality");
        sb.append("&pbk=").append(enc(p.acik));
        sb.append("&fp=").append(enc(p.fp.isEmpty() ? "chrome" : p.fp));
        sb.append("&sni=").append(enc(p.dest));
        sb.append("&sid=").append(enc(p.sid));
        sb.append("&spx=").append("%2F");
        sb.append("&flow=").append(enc(p.akis.isEmpty() ? "xtls-rprx-vision" : p.akis));
        sb.append("#").append(enc(p.ad));
        return sb.toString();
    }

    /** Uygulamalar arası taşınabilir eşleştirme kodu: "USN1|" + base64url(json). */
    public static String kod(Profil p) {
        return kod(p, "");
    }

    /**
     * Eşleştirme kodu. yerel (aynı Wi-Fi IP'si) da koda girer: istemci aynı ağdaysa onu,
     * dışarıdaysa "x" (dış adres) alanını dener.
     */
    public static String kod(Profil p, String yerel) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("s", p.ad);
        m.put("p", p.port);
        m.put("d", p.dest);
        m.put("u", p.uuid);
        m.put("k", p.acik);
        m.put("i", p.sid);
        m.put("x", p.disAdres);
        m.put("y", yerel == null ? "" : yerel);
        m.put("f", p.fp);
        m.put("a", p.akis);
        // Özel anahtar koda GİRMEZ: kod istemciye/arkadaşa verilebilir olmalı.
        String j = Json.yaz(m);
        return KOD_ONEK + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(j.getBytes(StandardCharsets.UTF_8));
    }

    /** Eşleştirme kodunu çözer: {ok, ad, port, dest, uuid, acik, sid, disAdres, fp, akis}. */
    public static Map<String, Object> koduCoz(String kod) {
        if (kod == null) return Sonuc.hata("Kod boş");
        String s = kod.trim();
        int bas = s.indexOf(KOD_ONEK);
        if (bas < 0) return Sonuc.hata("Kod USN1| ile başlamıyor");
        s = s.substring(bas + KOD_ONEK.length());
        try {
            byte[] b = Base64.getUrlDecoder().decode(s);
            Map<String, Object> j = Json.nesneOku(new String(b, StandardCharsets.UTF_8));
            if (j == null) return Sonuc.hata("Kod çözülemedi");
            String uuid = Json.al(j, "u", "");
            if (uuid.isEmpty()) return Sonuc.hata("Kodda UUID yok");
            Map<String, Object> m = Sonuc.basarili("");
            m.put("ad", Json.al(j, "s", "Ev"));
            m.put("port", (int) Json.alSayi(j, "p", 8443));
            m.put("dest", Json.al(j, "d", ""));
            m.put("uuid", uuid);
            m.put("acik", Json.al(j, "k", ""));
            m.put("sid", Json.al(j, "i", ""));
            m.put("disAdres", Json.al(j, "x", ""));
            m.put("yerelIp", Json.al(j, "y", ""));
            m.put("fp", Json.al(j, "f", "chrome"));
            m.put("akis", Json.al(j, "a", "xtls-rprx-vision"));
            return m;
        } catch (Throwable e) {
            return Sonuc.hata("Kod okunamadı: " + e.getMessage());
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20");
        } catch (Throwable e) {
            return s == null ? "" : s;
        }
    }
}
