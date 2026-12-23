package dev.obrix.us;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Modem arayüzüne girmeden port yönlendirme: UPnP IGD (InternetGatewayDevice) üzerinden
 * AddPortMapping çağrısı. Modemde UPnP açıksa çalışır; değilse "desteklenmiyor" der.
 *
 * Akış: SSDP M-SEARCH (239.255.255.250:1900) → LOCATION → cihaz tanımı XML →
 * WANIPConnection/WANPPPConnection servisinin controlURL'i → SOAP AddPortMapping →
 * ardından GetExternalIPAddress ile dış IP.
 */
public final class Upnp {
    private static final String SSDP_ADRES = "239.255.255.250";
    private static final int SSDP_PORT = 1900;
    private static final Pattern KONTROL = Pattern.compile(
            "<controlURL>([^<]+)</controlURL>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIP = Pattern.compile(
            "<serviceType>([^<]+)</serviceType>", Pattern.CASE_INSENSITIVE);
    private static final Pattern BASE = Pattern.compile(
            "<URLBase>([^<]+)</URLBase>", Pattern.CASE_INSENSITIVE);
    private static final Pattern DIS_IP = Pattern.compile(
            "<NewExternalIPAddress>([^<]*)</NewExternalIPAddress>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HATA = Pattern.compile(
            "<errorCode>([^<]*)</errorCode>", Pattern.CASE_INSENSITIVE);

    private Upnp() {
    }

    // ------------------------------------------------------------ SSDP

    /** Ağdaki IGD cihazlarının tanım (LOCATION) adresleri. */
    public static List<String> ssdpBul() {
        List<String> sonuc = new ArrayList<>();
        String[] arama = {
                "urn:schemas-upnp-org:device:InternetGatewayDevice:1",
                "urn:schemas-upnp-org:device:InternetGatewayDevice:2",
                "upnp:rootdevice",
                "ssdp:all"
        };
        for (String st : arama) {
            DatagramSocket s = null;
            try {
                s = new DatagramSocket();
                s.setSoTimeout(1200);
                s.setBroadcast(true);
                s.setReuseAddress(true);
                String mesaj = "M-SEARCH * HTTP/1.1\r\n"
                        + "HOST: " + SSDP_ADRES + ":" + SSDP_PORT + "\r\n"
                        + "MAN: \"ssdp:discover\"\r\n"
                        + "MX: 2\r\n"
                        + "ST: " + st + "\r\n\r\n";
                byte[] b = mesaj.getBytes("UTF-8");
                InetAddress hedef = InetAddress.getByName(SSDP_ADRES);
                // iki kez gönder (UDP kaybına karşı)
                for (int t = 0; t < 2; t++) {
                    s.send(new DatagramPacket(b, b.length, hedef, SSDP_PORT));
                    try {
                        Thread.sleep(120);
                    } catch (InterruptedException ignored) {
                    }
                }
                long bitis = System.currentTimeMillis() + 2200;
                while (System.currentTimeMillis() < bitis) {
                    byte[] buf = new byte[2048];
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    try {
                        s.receive(p);
                    } catch (Throwable e) {
                        break; // zaman aşımı
                    }
                    String cevap = new String(p.getData(), 0, p.getLength(), "UTF-8");
                    Matcher m = Pattern.compile("(?i)^location:\\s*(\\S+)\\s*$", Pattern.MULTILINE)
                            .matcher(cevap);
                    if (m.find()) {
                        String loc = m.group(1).trim();
                        if (!sonuc.contains(loc)) sonuc.add(loc);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (s != null) s.close();
            }
        }
        return sonuc;
    }

    // ------------------------------------------------------------ HTTP

    private static String httpMetin(String url, String govde, String soapAction, int zamanAsimi) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(zamanAsimi);
            h.setReadTimeout(zamanAsimi);
            h.setRequestProperty("User-Agent", "Us/1");
            if (govde != null) {
                h.setRequestMethod("POST");
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
                if (soapAction != null) h.setRequestProperty("SOAPACTION", "\"" + soapAction + "\"");
                byte[] veri = govde.getBytes("UTF-8");
                try (OutputStream out = h.getOutputStream()) {
                    out.write(veri);
                }
            }
            InputStream in = h.getResponseCode() >= 400 ? h.getErrorStream() : h.getInputStream();
            if (in == null) return "";
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int r;
            while ((r = in.read(b)) > 0) bo.write(b, 0, r);
            in.close();
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable e) {
            return null;
        } finally {
            if (h != null) try {
                h.disconnect();
            } catch (Throwable ignored) {
            }
        }
    }

    // ------------------------------------------------------------ servis

    private static final class Servis {
        String controlURL;
        String type;
        String base;
    }

    /** Cihaz tanım XML'inden WANIPConnection / WANPPPConnection servisini çıkarır. */
    private static List<Servis> servisler(String xml, String tanimUrl) {
        List<Servis> l = new ArrayList<>();
        if (xml == null) return l;
        String base = null;
        Matcher bm = BASE.matcher(xml);
        if (bm.find()) base = bm.group(1).trim();
        if (base == null || base.isEmpty()) {
            int i = tanimUrl.indexOf("://");
            int j = i < 0 ? -1 : tanimUrl.indexOf('/', i + 3);
            base = j < 0 ? tanimUrl : tanimUrl.substring(0, j);
        }
        String[] parcalar = xml.split("(?i)</service>");
        for (String p : parcalar) {
            Matcher tm = TIP.matcher(p);
            Matcher cm = KONTROL.matcher(p);
            if (!tm.find() || !cm.find()) continue;
            String tip = tm.group(1).trim();
            if (!tip.contains("WANIPConnection") && !tip.contains("WANPPPConnection")) continue;
            Servis s = new Servis();
            s.type = tip;
            s.controlURL = cm.group(1).trim();
            s.base = base;
            l.add(s);
        }
        return l;
    }

    private static String tamUrl(String base, String yol) {
        if (yol == null) return base;
        if (yol.startsWith("http://") || yol.startsWith("https://")) return yol;
        if (yol.startsWith("/")) {
            int i = base.indexOf("://");
            int j = i < 0 ? -1 : base.indexOf('/', i + 3);
            String kok = j < 0 ? base : base.substring(0, j);
            return kok + yol;
        }
        return base + (base.endsWith("/") ? "" : "/") + yol;
    }

    private static String soapSar(String tip, String eylem, String govde) {
        return "<?xml version=\"1.0\"?>\r\n"
                + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                + "<s:Body><u:" + eylem + " xmlns:u=\"" + tip + "\">" + govde
                + "</u:" + eylem + "></s:Body></s:Envelope>";
    }

    private static String kacis(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String hataAdi(String kod) {
        if ("718".equals(kod)) return "çakışan başka bir kural var";
        if ("724".equals(kod)) return "aynı iç istemciye farklı kural";
        if ("725".equals(kod)) return "modem yalnız harici portu izinli bulunan aralıkta değil";
        if ("501".equals(kod)) return "işlem desteklenmiyor";
        if ("606".equals(kod)) return "işlem yetkisi yok";
        if ("714".equals(kod)) return "kural eklenemedi (yetki/aralık)";
        return "hata kodu " + kod;
    }

    /**
     * Port yönlendirme eklemeyi dener ve dış IP'yi okur.
     * Sonuç: {ok, mesaj, disIp, yuva}
     */
    public static Map<String, Object> esle(int hariciPort, int dahiliPort, String icIp) {
        if (icIp == null || icIp.isEmpty()) return Sonuc.hata("Yerel IP bulunamadı (Wi-Fi bağlı mı?)");
        List<String> konumlar = ssdpBul();
        if (konumlar.isEmpty()) {
            // SSDP cevap vermedi: modemin adresine doğrudan sormayı dene
            String gw = Ag.gatewayIp();
            if (!gw.isEmpty()) {
                String[] adaylar = {
                        "http://" + gw + ":5000/rootDesc.xml",
                        "http://" + gw + ":49000/rootDesc.xml",
                        "http://" + gw + ":8080/rootDesc.xml",
                        "http://" + gw + "/rootDesc.xml",
                        "http://" + gw + ":5000/IGD.xml",
                        "http://" + gw + "/upnp/description.xml"
                };
                for (String u : adaylar) {
                    String x = httpMetin(u, null, null, 1500);
                    if (x != null && (x.contains("WANIPConnection") || x.contains("WANPPPConnection"))) {
                        konumlar.add(u);
                        break;
                    }
                }
            }
        }
        if (konumlar.isEmpty()) {
            String gw = Ag.gatewayIp();
            return Sonuc.hata("Ağda UPnP (IGD) cihazı bulunamadı — modemin UPnP'si kapalı olabilir"
                    + (gw.isEmpty() ? "" : " (modem: " + gw + ")"));
        }
        String sonHata = "UPnP servisi bulunamadı";
        for (String loc : konumlar) {
            String xml = httpMetin(loc, null, null, 2500);
            List<Servis> sl = servisler(xml, loc);
            for (Servis s : sl) {
                String url = tamUrl(s.base, s.controlURL);
                String govde = "<NewRemoteHost></NewRemoteHost>"
                        + "<NewExternalPort>" + hariciPort + "</NewExternalPort>"
                        + "<NewProtocol>TCP</NewProtocol>"
                        + "<NewInternalPort>" + dahiliPort + "</NewInternalPort>"
                        + "<NewInternalClient>" + kacis(icIp) + "</NewInternalClient>"
                        + "<NewEnabled>1</NewEnabled>"
                        + "<NewPortMappingDescription>" + kacis("Us") + "</NewPortMappingDescription>"
                        + "<NewLeaseDuration>0</NewLeaseDuration>";
                String cevap = httpMetin(url, soapSar(s.type, "AddPortMapping", govde),
                        s.type + "#AddPortMapping", 3500);
                if (cevap == null) {
                    sonHata = "Modem UPnP isteğine cevap vermedi";
                    continue;
                }
                if (cevap.contains("AddPortMappingResponse")) {
                    String disIp = "";
                    String ipCevap = httpMetin(url,
                            soapSar(s.type, "GetExternalIPAddress", ""),
                            s.type + "#GetExternalIPAddress", 3000);
                    if (ipCevap != null) {
                        Matcher dm = DIS_IP.matcher(ipCevap);
                        if (dm.find()) disIp = dm.group(1).trim();
                    }
                    Map<String, Object> m = Sonuc.basarili("Port yönlendirme eklendi: "
                            + hariciPort + "/TCP → " + icIp + ":" + dahiliPort);
                    m.put("disIp", disIp);
                    m.put("yuva", url);
                    return m;
                }
                Matcher hm = HATA.matcher(cevap);
                if (hm.find()) {
                    sonHata = hataAdi(hm.group(1).trim());
                } else {
                    sonHata = "Modem kuralı reddetti";
                }
            }
        }
        return Sonuc.hata("UPnP ile eklenemedi: " + sonHata);
    }
}
