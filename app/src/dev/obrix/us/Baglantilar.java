package dev.obrix.us;

import android.content.Context;

import java.io.File;
import java.io.RandomAccessFile;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sunucu tarafı "kim bağlandı" bilgisi: Xray erişim kaydını (files/xray/access.log) okur.
 *
 * Kayıt biçimi:  2026/12/23 19:05:33 from 192.168.1.77 accepted tcp:example.com:443 [giris >> dogrudan] email: us
 * Her kaynak IP için: kaç bağlantı, son görülme, son hedef, son durum.
 */
public final class Baglantilar {
    private static final Pattern SATIR = Pattern.compile(
            "(?:(\\d{4}/\\d{2}/\\d{2} \\d{2}:\\d{2}:\\d{2})\\s+)?from\\s+(\\S+)\\s+(accepted|rejected)\\s+(\\S+)"
                    + "(?:\\s+\\[([^\\]]*)\\])?"
                    + "(?:\\s+email:\\s*(\\S+))?");

    private Baglantilar() {
    }

    public static final class Kayit {
        public String ip;
        public int sayi;
        public String sonZaman;   // "2026/12/23 19:05:33"
        public long sonMs;
        public String sonHedef;
        public String sonDurum;
        public String email;
    }

    private static String[] sonSatirlar(File f, int enFazlaByte) {
        if (!f.exists() || f.length() == 0) return new String[0];
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(f, "r");
            long uzunluk = raf.length();
            long bas = Math.max(0L, uzunluk - enFazlaByte);
            raf.seek(bas);
            byte[] b = new byte[(int) (uzunluk - bas)];
            raf.readFully(b);
            String s = new String(b, "UTF-8");
            if (bas > 0) {
                int i = s.indexOf('\n');
                if (i >= 0) s = s.substring(i + 1);
            }
            return s.split("\n");
        } catch (Throwable e) {
            return new String[0];
        } finally {
            if (raf != null) try {
                raf.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static List<Kayit> oku(Context c, int enFazlaKayit) {
        return okuDosya(Xray.erisimDosyasi(c), enFazlaKayit);
    }

    public static List<Kayit> okuDosya(File dosya, int enFazlaKayit) {
        String[] satirlar = sonSatirlar(dosya, 256 * 1024);
        Map<String, Kayit> m = new LinkedHashMap<>();
        SimpleDateFormat f = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US);
        for (String satir : satirlar) {
            if (satir == null || satir.isEmpty()) continue;
            Matcher mm = SATIR.matcher(satir);
            if (!mm.find()) continue;
            String ip = mm.group(2);
            // Kaynak portunu ("192.168.1.5:51234") at, yalnız IP kalsın
            int iki = ip.lastIndexOf(':');
            if (iki > 0 && ip.indexOf(':') == iki) ip = ip.substring(0, iki);
            Kayit k = m.get(ip);
            if (k == null) {
                k = new Kayit();
                k.ip = ip;
                m.put(ip, k);
            }
            k.sayi++;
            k.sonDurum = mm.group(3);
            k.sonHedef = mm.group(4);
            if (mm.group(6) != null) k.email = mm.group(6);
            if (mm.group(1) != null) {
                k.sonZaman = mm.group(1);
                try {
                    Date d = f.parse(mm.group(1));
                    if (d != null) k.sonMs = d.getTime();
                } catch (Throwable ignored) {
                }
            }
        }
        List<Kayit> l = new ArrayList<>(m.values());
        // en son görülen üstte
        java.util.Collections.sort(l, new java.util.Comparator<Kayit>() {
            @Override
            public int compare(Kayit a, Kayit b) {
                return Long.compare(b.sonMs, a.sonMs);
            }
        });
        if (l.size() > enFazlaKayit) l = l.subList(0, enFazlaKayit);
        return l;
    }

    public static void temizle(Context c) {
        File f = Xray.erisimDosyasi(c);
        try {
            if (f.exists()) f.delete();
            f.createNewFile();
        } catch (Throwable ignored) {
        }
    }

    /** Arayüze gönderilecek özet: [{ip, sayi, sonZaman, hedef, durum, cevrimici}] */
    public static List<Object> ozet(Context c) {
        return ozetDosya(Xray.erisimDosyasi(c));
    }

    /** İstemci (VPN) modunun trafik özeti. */
    public static List<Object> ozetIstek(Context c) {
        return ozetDosya(Xray.erisimDosyasiIstek(c));
    }

    public static List<Object> ozetDosya(File dosya) {
        List<Object> l = new ArrayList<>();
        long simdi = System.currentTimeMillis();
        for (Kayit k : okuDosya(dosya, 40)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ip", k.ip);
            m.put("sayi", k.sayi);
            m.put("sonZaman", k.sonZaman == null ? "" : k.sonZaman);
            m.put("hedef", k.sonHedef == null ? "" : k.sonHedef);
            m.put("durum", k.sonDurum == null ? "" : k.sonDurum);
            m.put("email", k.email == null ? "" : k.email);
            m.put("cevrimici", k.sonMs > 0 && simdi - k.sonMs < 90000L);
            l.add(m);
        }
        return l;
    }
}
