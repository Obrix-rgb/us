package dev.obrix.us;

import android.content.Context;
import android.content.SharedPreferences;

/** Uygulama tercihleri. SharedPreferences (uygulamaya özel, başka uygulamalar okuyamaz). */
public final class Ayarlar {
    private static Ayarlar tek;
    private final SharedPreferences sp;

    private Ayarlar(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("us_ayar", Context.MODE_PRIVATE);
    }

    public static synchronized Ayarlar al(Context c) {
        if (tek == null) tek = new Ayarlar(c);
        return tek;
    }

    /** Yalnız Wi-Fi üzerinden çalış (mobil veride dur). Varsayılan: açık. */
    public boolean sadeceWifi() {
        return sp.getBoolean("sadece_wifi", true);
    }

    public void sadeceWifi(boolean b) {
        sp.edit().putBoolean("sadece_wifi", b).apply();
    }

    /** Telefon açılınca sunucuyu kendiliğinden başlat. Varsayılan: açık. */
    public boolean otoBasla() {
        return sp.getBoolean("oto_basla", true);
    }

    public void otoBasla(boolean b) {
        sp.edit().putBoolean("oto_basla", b).apply();
    }

    /** Panoya kopyalanan sırrın kaç saniye sonra temizleneceği (0 = temizleme yok). */
    public int panoSn() {
        return sp.getInt("pano_sn", 45);
    }

    public void panoSn(int sn) {
        sp.edit().putInt("pano_sn", Math.max(0, sn)).apply();
    }

    public long sonDenetimZamani() {
        return sp.getLong("son_denetim_zaman", 0L);
    }

    public void sonDenetimZamani(long ts) {
        sp.edit().putLong("son_denetim_zaman", ts).apply();
    }

    /** Kullanıcı sunucuyu çalıştırmak istiyor mu (servis yeniden başlarken hatırlanır). */
    public boolean calismaIstek() {
        return sp.getBoolean("calisma_istek", false);
    }

    public void calismaIstek(boolean b) {
        sp.edit().putBoolean("calisma_istek", b).apply();
    }

    /** İlk açılışta gösterilen "nasıl bağlanılır" kutusu kapatıldı mı. */
    public boolean kilavuzGoruldu() {
        return sp.getBoolean("kilavuz_goruldu", false);
    }

    public void kilavuzGoruldu(boolean b) {
        sp.edit().putBoolean("kilavuz_goruldu", b).apply();
    }
}
