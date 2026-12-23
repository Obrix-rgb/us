package dev.obrix.us;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;

/**
 * Ağ gözcüsü: hangi ağ ayakta, Wi-Fi doğrulandı mı (gerçekten internet var mı), yerel IP ne?
 * "Mobil veride çalışma" kuralı buradan yönetilir: servis yalnız Wi-Fi doğrulanmışsa başlatır.
 */
public final class Ag {
    private static ConnectivityManager cm;
    private static volatile Network wifiAg;
    private static volatile boolean wifiDogrulandi = false;
    private static volatile Network mobilAg;
    private static volatile boolean mobilDogrulandi = false;
    private static volatile boolean izleniyor = false;
    private static volatile boolean bagli = false;

    private Ag() {
    }

    public static synchronized void izle(Context c) {
        if (izleniyor) return;
        izleniyor = true;
        try {
            cm = (ConnectivityManager) c.getApplicationContext()
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;

            NetworkRequest wifiIstek = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build();
            cm.registerNetworkCallback(wifiIstek, new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network n) {
                    wifiAg = n;
                }

                @Override
                public void onCapabilitiesChanged(Network n, NetworkCapabilities k) {
                    wifiAg = n;
                    wifiDogrulandi = k != null
                            && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                }

                @Override
                public void onLost(Network n) {
                    if (n != null && n.equals(wifiAg)) {
                        wifiAg = null;
                        wifiDogrulandi = false;
                    }
                }
            });

            NetworkRequest mobilIstek = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build();
            cm.registerNetworkCallback(mobilIstek, new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network n) {
                    mobilAg = n;
                }

                @Override
                public void onCapabilitiesChanged(Network n, NetworkCapabilities k) {
                    mobilAg = n;
                    mobilDogrulandi = k != null
                            && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                }

                @Override
                public void onLost(Network n) {
                    if (n != null && n.equals(mobilAg)) {
                        mobilAg = null;
                        mobilDogrulandi = false;
                    }
                }
            });
        } catch (Throwable ignored) {
            // izin yoksa / servis kapalıysa sessizce geç: internetHazir() varsayılan ağa bakar
        }
    }

    /** Wi-Fi ağı var ve gerçekten internet var mı (captive portal / "bağlı ama internet yok" hariç). */
    public static boolean wifiHazir() {
        if (wifiAg != null && wifiDogrulandi) return true;
        // Yedek yol: varsayılan ağ Wi-Fi ve doğrulanmışsa
        try {
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities k = cm.getNetworkCapabilities(n);
            return k != null
                    && k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable e) {
            return false;
        }
    }

    /** Sunucu çalışabilir mi: sadeceWifi ise Wi-Fi şart; değilse doğrulanmış herhangi bir ağ yeter. */
    public static boolean internetHazir(boolean sadeceWifi) {
        if (wifiHazir()) return true;
        if (sadeceWifi) return false;
        if (mobilAg != null && mobilDogrulandi) return true;
        try {
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities k = cm.getNetworkCapabilities(n);
            return k != null && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable e) {
            return false;
        }
    }

    /** Sürecin tüm soketlerini Wi-Fi ağına bağla (mobil veriye sızmasın). evet=false → serbest bırak. */
    public static void wifiyeBagla(boolean evet) {
        try {
            if (cm == null) return;
            if (evet) {
                Network n = wifiAg;
                if (n == null) return;
                cm.bindProcessToNetwork(n);
                bagli = true;
            } else if (bagli) {
                cm.bindProcessToNetwork(null);
                bagli = false;
            }
        } catch (Throwable ignored) {
            // izin yoksa normal yönlendirme geçerli olur
        }
    }

    /** Kullanıcıya gösterilecek kısa durum: neden beklendiği. */
    public static String durumMetni(boolean sadeceWifi) {
        if (wifiHazir()) return "Wi-Fi bağlı · internet var";
        if (wifiAg != null && !wifiDogrulandi) return "Wi-Fi bağlı ama internet yok (giriş/portal?)";
        if (!sadeceWifi && internetHazir(false)) return "Mobil veri üzerinden çalışıyor";
        if (!sadeceWifi) return "İnternet yok";
        return "Wi-Fi bekleniyor";
    }

    /** cihazın kendi Wi-Fi adresi (192.168.x.x vb.) — aynı ağdaki istemciler için. */
    public static String yerelIp() {
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                String ad = ni.getName() == null ? "" : ni.getName();
                if (ad.startsWith("rmnet") || ad.startsWith("ccmni") || ad.startsWith("tun")) continue;
                Enumeration<InetAddress> ias = ni.getInetAddresses();
                while (ias.hasMoreElements()) {
                    InetAddress ia = ias.nextElement();
                    if (ia instanceof Inet4Address && !ia.isLoopbackAddress()) {
                        String ip = ia.getHostAddress();
                        if (ip != null && (ip.startsWith("192.168.") || ip.startsWith("10.")
                                || ip.startsWith("172."))) return ip;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /**
     * Etkin ağın (tercihen Wi-Fi'nin) DNS çözümleyicileri — telefonun kendi kullandığı sunucular.
     * Bunlar o hattan her zaman erişilebilir; istemciden gelen DNS sorgularını bunlarla
     * yanıtlamak DoH'a (sertifika/engel) bağımlılığı kaldırır.
     */
    public static java.util.List<String> dnsSunuculari() {
        java.util.List<String> l = new java.util.ArrayList<>();
        try {
            if (cm == null) return l;
            Network n = wifiAg != null ? wifiAg : cm.getActiveNetwork();
            if (n == null) return l;
            android.net.LinkProperties lp = cm.getLinkProperties(n);
            if (lp == null) return l;
            for (InetAddress a : lp.getDnsServers()) {
                if (a == null) continue;
                String ip = a.getHostAddress();
                if (ip == null) continue;
                int y = ip.indexOf('%');               // kapsam (scope) eki: fe80::1%wlan0
                if (y >= 0) ip = ip.substring(0, y);
                if (ip.isEmpty() || a.isLoopbackAddress() || a.isLinkLocalAddress()) continue;
                if (!l.contains(ip)) l.add(ip);
            }
        } catch (Throwable ignored) {
        }
        return l;
    }

    /** Varsayılan ağ geçidi (modem IP'si) — UPnP yedek yolu için. */
    public static String gatewayIp() {
        try {
            if (cm == null) return "";
            Network n = cm.getActiveNetwork();
            if (n == null) return "";
            android.net.LinkProperties lp = cm.getLinkProperties(n);
            if (lp == null) return "";
            for (android.net.RouteInfo r : lp.getRoutes()) {
                if (r.isDefaultRoute() && r.getGateway() != null
                        && r.getGateway() instanceof Inet4Address) {
                    return r.getGateway().getHostAddress();
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** Dışarıdan görünen IP (api.ipify.org). Yalnız bilgi amaçlı; tünel/port yönlendirme varsa işe yarar. */
    public static String disIp() {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL("https://api.ipify.org").openConnection();
            h.setConnectTimeout(6000);
            h.setReadTimeout(6000);
            h.setRequestProperty("User-Agent", "Us/1");
            if (h.getResponseCode() != 200) return "";
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[256];
                int r;
                while ((r = in.read(b)) > 0) bo.write(b, 0, r);
                return new String(bo.toByteArray(), StandardCharsets.UTF_8).trim();
            }
        } catch (Throwable e) {
            return "";
        }
    }
}
