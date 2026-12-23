package dev.obrix.us;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * İstemci profilleri (files/istemciler.json): bağlanılacak sunucuların adres + anahtar bilgileri.
 * Bu kayıtlar özel anahtar TAŞIMAZ (yalnız açık anahtar / UUID / shortId / SNI).
 */
public final class Istemciler {

    public static final class Istemci {
        public String id = "";
        public String ad = "Sunucu";
        public String adres = "";   // dış adres (her yerden)
        public String yerel = "";   // aynı Wi-Fi'deki yerel IP (varsa)
        public int port = 8443;
        public String dest = "www.turkiye.gov.tr";
        public String uuid = "";
        public String acik = "";
        public String sid = "";
        public String fp = "chrome";
        public String akis = "xtls-rprx-vision";

        public Map<String, Object> harita() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("ad", ad);
            m.put("adres", adres);
            m.put("yerel", yerel);
            m.put("port", port);
            m.put("dest", dest);
            m.put("uuid", uuid);
            m.put("acik", acik);
            m.put("sid", sid);
            m.put("fp", fp);
            m.put("akis", akis);
            return m;
        }
    }

    private Istemciler() {
    }

    private static File dosya(Context c) {
        return new File(c.getFilesDir(), "istemciler.json");
    }

    private static Map<String, Object> kok(Context c) {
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
        m.put("liste", new ArrayList<Object>());
        return m;
    }

    private static void yaz(Context c, Map<String, Object> k) {
        try {
            File f = dosya(c);
            File g = new File(c.getFilesDir(), "istemciler.json.tmp");
            byte[] veri = Json.yaz(k).getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream out = new FileOutputStream(g)) {
                out.write(veri);
                out.getFD().sync();
            }
            if (f.exists()) f.delete();
            if (!g.renameTo(f)) {
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(veri);
                }
                g.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    public static synchronized List<Istemci> listele(Context c) {
        List<Istemci> l = new ArrayList<>();
        for (Object o : Json.alDizi(kok(c), "liste")) {
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            Istemci i = new Istemci();
            i.id = Json.al(m, "id", "");
            i.ad = Json.al(m, "ad", "Sunucu");
            i.adres = Json.al(m, "adres", "");
            i.yerel = Json.al(m, "yerel", "");
            i.port = (int) Json.alSayi(m, "port", 8443);
            i.dest = Json.al(m, "dest", "www.turkiye.gov.tr");
            i.uuid = Json.al(m, "uuid", "");
            i.acik = Json.al(m, "acik", "");
            i.sid = Json.al(m, "sid", "");
            i.fp = Json.al(m, "fp", "chrome");
            i.akis = Json.al(m, "akis", "xtls-rprx-vision");
            if (!i.id.isEmpty() && !i.uuid.isEmpty()) l.add(i);
        }
        return l;
    }

    public static synchronized void kaydet(Context c, Istemci i) {
        if (i.id == null || i.id.isEmpty()) i.id = Depo.rastgeleHex(4);
        List<Istemci> l = listele(c);
        boolean bulundu = false;
        for (int k = 0; k < l.size(); k++) {
            if (l.get(k).id.equals(i.id)) {
                l.set(k, i);
                bulundu = true;
                break;
            }
        }
        if (!bulundu) l.add(i);
        Map<String, Object> kok = new LinkedHashMap<>();
        kok.put("aktif", i.id);
        List<Object> dizi = new ArrayList<>();
        for (Istemci x : l) dizi.add(x.harita());
        kok.put("liste", dizi);
        yaz(c, kok);
    }

    public static synchronized boolean sil(Context c, String id) {
        List<Istemci> l = listele(c);
        boolean silindi = false;
        for (int k = l.size() - 1; k >= 0; k--) {
            if (l.get(k).id.equals(id)) {
                l.remove(k);
                silindi = true;
            }
        }
        if (!silindi) return false;
        String aktif = aktifId(c);
        if (aktif.equals(id)) aktif = l.isEmpty() ? "" : l.get(0).id;
        Map<String, Object> kok = new LinkedHashMap<>();
        kok.put("aktif", aktif);
        List<Object> dizi = new ArrayList<>();
        for (Istemci x : l) dizi.add(x.harita());
        kok.put("liste", dizi);
        yaz(c, kok);
        return true;
    }

    public static synchronized String aktifId(Context c) {
        return Json.al(kok(c), "aktif", "");
    }

    public static synchronized void aktifYap(Context c, String id) {
        List<Istemci> l = listele(c);
        for (Istemci x : l) {
            if (x.id.equals(id)) {
                Map<String, Object> kok = new LinkedHashMap<>();
                kok.put("aktif", id);
                List<Object> dizi = new ArrayList<>();
                for (Istemci y : l) dizi.add(y.harita());
                kok.put("liste", dizi);
                yaz(c, kok);
                return;
            }
        }
    }

    /** Aktif istemci (yoksa null). */
    public static Istemci aktif(Context c) {
        List<Istemci> l = listele(c);
        String id = aktifId(c);
        for (Istemci x : l) if (x.id.equals(id)) return x;
        return l.isEmpty() ? null : l.get(0);
    }

    /**
     * vless://uuid@host:port?security=reality&pbk=...&sid=...&sni=...&fp=chrome
     * &flow=xtls-rprx-vision#ad  → Istemci (yalnız REALITY + tcp/raw desteklenir).
     */
    public static Map<String, Object> vlessCoz(String link) {
        if (link == null) return Sonuc.hata("Link boş");
        String s = link.trim();
        if (!s.startsWith("vless://")) return Sonuc.hata("vless:// ile başlamıyor");
        s = s.substring(8);
        String ad = "";
        int h = s.indexOf('#');
        if (h >= 0) {
            ad = yuzdeCoz(s.substring(h + 1));
            s = s.substring(0, h);
        }
        String sorgu = "";
        int q = s.indexOf('?');
        if (q >= 0) {
            sorgu = s.substring(q + 1);
            s = s.substring(0, q);
        }
        int at = s.indexOf('@');
        if (at <= 0) return Sonuc.hata("Linkte uuid@adres yok");
        String uuid = s.substring(0, at);
        String hp = s.substring(at + 1);
        String host = hp;
        int port = 443;
        if (hp.startsWith("[")) {
            int k = hp.indexOf(']');
            if (k > 0) {
                host = hp.substring(1, k);
                if (hp.length() > k + 2 && hp.charAt(k + 1) == ':') port = sayi(hp.substring(k + 2), 443);
            }
        } else {
            int iki = hp.lastIndexOf(':');
            if (iki > 0) {
                host = hp.substring(0, iki);
                port = sayi(hp.substring(iki + 1), 443);
            }
        }
        Map<String, String> p = new LinkedHashMap<>();
        for (String c : sorgu.split("&")) {
            int e = c.indexOf('=');
            if (e <= 0) continue;
            p.put(c.substring(0, e).toLowerCase(), yuzdeCoz(c.substring(e + 1)));
        }
        String guv = p.containsKey("security") ? p.get("security") : "none";
        if (!"reality".equalsIgnoreCase(guv)) {
            return Sonuc.hata("Yalnız REALITY linkleri destekleniyor (bu: " + guv + ")");
        }
        String pbk = p.containsKey("pbk") ? p.get("pbk") : "";
        if (pbk.isEmpty()) return Sonuc.hata("Linkte pbk (açık anahtar) yok");
        Istemci i = new Istemci();
        i.id = Depo.rastgeleHex(4);
        i.ad = ad.isEmpty() ? "Sunucu" : ad;
        i.adres = host;
        i.port = port;
        i.dest = p.containsKey("sni") ? p.get("sni") : "";
        i.uuid = uuid;
        i.acik = pbk;
        i.sid = p.containsKey("sid") ? p.get("sid") : "";
        i.fp = p.containsKey("fp") ? p.get("fp") : "chrome";
        i.akis = p.containsKey("flow") ? p.get("flow") : "xtls-rprx-vision";
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", true);
        m.put("istemci", i);
        return m;
    }

    private static int sayi(String s, int varsayilan) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable e) {
            return varsayilan;
        }
    }

    private static String yuzdeCoz(String s) {
        if (s == null) return "";
        try {
            return java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8");
        } catch (Throwable e) {
            return s;
        }
    }

    /** USN1|... kodundan istemci kaydı üretir (kaydetmez). */
    public static Map<String, Object> koddanUret(String kod) {
        Map<String, Object> c = Depo.koduCoz(kod);
        if (!Json.alBool(c, "ok", false)) return c;
        Istemci i = new Istemci();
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
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", true);
        m.put("istemci", i);
        return m;
    }
}
