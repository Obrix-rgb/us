package dev.obrix.us;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Telefon açıldığında (ve uygulama güncellendiğinde) sunucuyu kendiliğinden başlatır. */
public final class AcAlimi extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        Ayarlar ay = Ayarlar.al(c);
        if (!ay.otoBasla() || !ay.calismaIstek()) return;
        try {
            UsServisi.baslat(c);
        } catch (Throwable ignored) {
            // Android 14+ bazı türlerde arka plandan FGS başlatmayı engelleyebilir:
            // kullanıcı uygulamayı açtığında servis yine başlar.
        }
    }
}
