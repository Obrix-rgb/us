package dev.obrix.us;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Kalıcı bildirim: sunucu durumu + "Durdur" düğmesi. */
public final class Bildirim {
    public static final String KANAL = "us_durum";
    public static final String KANAL_HATA = "us_hata";
    public static final int ID = 4201;

    private Bildirim() {
    }

    public static void kanalOlustur(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(KANAL, "Sunucu durumu",
                NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Üs sunucusu çalışırken görünen kalıcı bildirim");
        ch.setShowBadge(false);
        ch.enableVibration(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    public static Notification yap(Context c, boolean calisiyor, String baslik, String metin) {
        Intent ac = new Intent(c, MainActivity.class);
        ac.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int bayrak = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent icerik = PendingIntent.getActivity(c, 1, ac, bayrak);

        Intent dur = new Intent(c, UsServisi.class);
        dur.setAction(UsServisi.ACTION_DURDUR);
        PendingIntent durPI = PendingIntent.getService(c, 2, dur, bayrak);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, KANAL)
                : new Notification.Builder(c);
        b.setContentTitle(baslik == null ? "Üs" : baslik)
                .setContentText(metin == null ? "" : metin)
                .setSmallIcon(R.drawable.ikon_kucuk)
                .setContentIntent(icerik)
                .setOngoing(calisiyor)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);
        if (calisiyor) {
            b.addAction(new Notification.Action.Builder(R.drawable.ikon_kucuk, "Durdur", durPI).build());
        }
        return b.build();
    }
}
