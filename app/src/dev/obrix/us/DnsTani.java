package dev.obrix.us;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * DNS tanılama: sunucu telefonun hangi çözümleyiciye gerçekten ulaşabildiğini dener.
 *
 * Neden gerekli: istemcinin DNS sorgusu tünelle sunucuya gelir; sunucu onu "dns" outbound
 * ile yanıtlar. Xray'in kendi çözümleyicisi Android'de iki türlü susabilir:
 *   - "localhost" (sistem çözümleyici): Android'de /etc/resolv.conf yok → 127.0.0.1:53
 *   - DoH (https://8.8.8.8/dns-query): bazı ağlarda / TLS kök sertifikalarında tıkanabilir
 * Bu yüzden uygulama başlamadan önce adayları (telefonun ağ DNS'i, 1.1.1.1, 8.8.8.8, 9.9.9.9,
 * DoH 8.8.8.8 / 1.1.1.1) kendisi dener ve yalnız ÇALIŞANLARI Xray'e verir.
 */
public final class DnsTani {
    private DnsTani() {
    }

    public static final String DOH_8 = "https://8.8.8.8/dns-query";
    public static final String DOH_1 = "https://1.1.1.1/dns-query";

    /** Xray "dns.servers" için varsayılan liste (tanılama bir şey bulamazsa yedek). */
    public static List<String> varsayilan() {
        List<String> l = new ArrayList<>();
        l.add(DOH_8);
        l.add(DOH_1);
        l.add("9.9.9.9");
        l.add("208.67.222.222");
        return l;
    }

    /** Düz (UDP 53) adaylar: telefonun ağındaki DNS'ler önce, sonra bilinen açık çözümleyiciler. */
    public static List<String> duzAdaylar(List<String> agDns) {
        List<String> l = new ArrayList<>();
        if (agDns != null) {
            for (String s : agDns) ekle(l, s);
        }
        ekle(l, "1.1.1.1");
        ekle(l, "8.8.8.8");
        ekle(l, "9.9.9.9");
        return l;
    }

    public static List<String> dohAdaylar() {
        List<String> l = new ArrayList<>();
        l.add(DOH_8);
        l.add(DOH_1);
        return l;
    }

    private static void ekle(List<String> l, String s) {
        if (s == null) return;
        String t = s.trim();
        if (t.isEmpty() || l.contains(t)) return;
        l.add(t);
    }

    // ------------------------------------------------------------ DNS teli

    /** Basit A sorgusu (RD=1). Kimlik sabittir (0x1234) — yanıtı doğrulamak için kullanılır. */
    static byte[] sorgu(String ad) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(0x12);
        b.write(0x34);
        b.write(0x01); // RD
        b.write(0x00);
        b.write(0x00); b.write(0x01); // QDCOUNT = 1
        for (int i = 0; i < 6; i++) b.write(0x00); // AN/NS/AR = 0
        String[] par = ad.split("\\.");
        for (String p : par) {
            if (p.isEmpty() || p.length() > 63) continue;
            byte[] x = p.getBytes(StandardCharsets.US_ASCII);
            b.write(x.length);
            b.write(x, 0, x.length);
        }
        b.write(0x00);
        b.write(0x00); b.write(0x01); // QTYPE A
        b.write(0x00); b.write(0x01); // QCLASS IN
        return b.toByteArray();
    }

    /** Yanıtın başlığını okur: kimlik eşleşiyor, rcode=0 ve en az bir yanıt kaydı var mı. */
    static boolean gecerliYanit(byte[] d) {
        if (d == null || d.length < 12) return false;
        int id = ((d[0] & 0xff) << 8) | (d[1] & 0xff);
        if (id != 0x1234) return false;
        int rcode = d[3] & 0x0f;
        int an = ((d[6] & 0xff) << 8) | (d[7] & 0xff);
        return rcode == 0 && an > 0;
    }

    // ------------------------------------------------------------ denemeler

    /** Düz UDP DNS: ip:53'e sorgu gönder, süre içinde geçerli yanıt geldi mi. */
    static boolean udpDene(String ip, byte[] sor, int zamanMs) {
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setSoTimeout(zamanMs);
            InetAddress a = InetAddress.getByName(ip);
            s.send(new DatagramPacket(sor, sor.length, a, 53));
            byte[] buf = new byte[1500];
            DatagramPacket y = new DatagramPacket(buf, buf.length);
            s.receive(y);
            return gecerliYanit(Arrays.copyOf(buf, y.getLength()));
        } catch (Throwable e) {
            return false;
        } finally {
            if (s != null) try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }

    /** DoH (RFC 8484): POST application/dns-message → 200 ve geçerli DNS yanıtı. */
    static boolean dohDene(String url, byte[] sor, int zamanMs) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(zamanMs);
            h.setReadTimeout(zamanMs);
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/dns-message");
            h.setRequestProperty("Accept", "application/dns-message");
            try (OutputStream o = h.getOutputStream()) {
                o.write(sor);
            }
            if (h.getResponseCode() != 200) return false;
            byte[] d;
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[512];
                int r;
                while ((r = in.read(b)) > 0) bo.write(b, 0, r);
                d = bo.toByteArray();
            }
            return gecerliYanit(d);
        } catch (Throwable e) {
            return false;
        } finally {
            if (h != null) try {
                h.disconnect();
            } catch (Throwable ignored) {
            }
        }
    }

    // ------------------------------------------------------------ sonuç

    public static final class Sonuc {
        /** Xray "dns.servers" listesine konacak, yalnız çalışanlar (sırayla: düz önce). */
        public final List<String> sunucular = new ArrayList<>();
        /** "192.168.1.1 ✓" gibi satırlar (hepsi, çalışmayanlar dahil). */
        public final List<String> rapor = new ArrayList<>();
        public final List<String> adaylar = new ArrayList<>();
        public final List<Boolean> sonuclar = new ArrayList<>();

        public boolean bos() {
            return sunucular.isEmpty();
        }

        /** Günlükte/arayüzde gösterilecek tek satır. */
        public String metin() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < rapor.size(); i++) {
                if (i > 0) sb.append(" · ");
                sb.append(rapor.get(i));
            }
            sb.append(" → seçilen: ");
            if (sunucular.isEmpty()) sb.append("(yok, varsayılan DoH)");
            else for (int i = 0; i < sunucular.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(sunucular.get(i));
            }
            return sb.toString();
        }
    }

    /** Adayları paralel dener (toplam süre sınırıyla) ve sonucu döndürür. */
    public static Sonuc tani(List<String> duz, List<String> doh, int toplamMs) {
        final byte[] sor = sorgu("www.google.com");
        List<String> adaylar = new ArrayList<>();
        if (duz != null) adaylar.addAll(duz);
        if (doh != null) adaylar.addAll(doh);
        final boolean[] oldu = new boolean[adaylar.size()];
        List<Thread> isler = new ArrayList<>();
        for (int i = 0; i < adaylar.size(); i++) {
            final int idx = i;
            final String a = adaylar.get(i);
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        oldu[idx] = a.startsWith("http")
                                ? dohDene(a, sor, 3500)
                                : udpDene(a, sor, 1800);
                    } catch (Throwable e) {
                        oldu[idx] = false;
                    }
                }
            }, "us-dns-" + i);
            t.setDaemon(true);
            isler.add(t);
            t.start();
        }
        long bitis = System.currentTimeMillis() + Math.max(500, toplamMs);
        for (Thread t : isler) {
            try {
                t.join(Math.max(1L, bitis - System.currentTimeMillis()));
            } catch (InterruptedException ignored) {
            }
        }
        Sonuc s = new Sonuc();
        for (int i = 0; i < adaylar.size(); i++) {
            String a = adaylar.get(i);
            s.adaylar.add(a);
            s.sonuclar.add(oldu[i]);
            s.rapor.add(etiket(a) + (oldu[i] ? " ✓" : " ✗"));
            if (oldu[i]) s.sunucular.add(a);
        }
        return s;
    }

    /** "https://8.8.8.8/dns-query" → "DoH 8.8.8.8" */
    static String etiket(String a) {
        if (a == null) return "";
        if (!a.startsWith("http")) return a;
        String t = a.substring(a.indexOf("//") + 2);
        int k = t.indexOf('/');
        if (k > 0) t = t.substring(0, k);
        return "DoH " + t;
    }

    /** Aday listesini seçime çevirir; hiçbiri çalışmadıysa varsayılan DoH listesi. */
    public static List<String> sec(Sonuc s) {
        if (s == null || s.bos()) return varsayilan();
        return s.sunucular;
    }
}
