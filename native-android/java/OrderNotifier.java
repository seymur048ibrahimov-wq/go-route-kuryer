package com.goroute.kuryer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.service.notification.StatusBarNotification;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import java.util.HashSet;
import java.util.Set;

/**
 * Sifariş bildirişi: səs bildiriş kanalından (res/raw/order_sound) çalır və FLAG_INSISTENT ilə
 * bildiriş silinənə qədər (qəbul / imtina / başqası qəbul etdi / 60 saniyə) DÖVRƏ İLƏ təkrarlanır.
 * Tətbiq bağlı, telefon kilidli olsa da işləyir.
 */
public final class OrderNotifier {
    public static final String CHANNEL_ORDERS = "goroute_orders_v2";
    public static final String CHANNEL_GENERAL = "goroute_general";
    public static final String TAG = "goroute_order";
    public static final String PREFS = "goroute_alert";
    public static final long OFFER_MS = 60000L;
    private static final long[] VIBRATION = new long[]{0, 600, 250, 600, 250, 600};

    private OrderNotifier() {}

    private static Uri soundUri(Context c) {
        return Uri.parse("android.resource://" + c.getPackageName() + "/" + R.raw.order_sound);
    }

    public static void ensureChannels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (nm.getNotificationChannel(CHANNEL_ORDERS) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ORDERS, "Yeni sifarişlər", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Yeni sifariş gələndə səs dövrə ilə çalır");
            AudioAttributes aa = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            ch.setSound(soundUri(c), aa);
            ch.enableVibration(true);
            ch.setVibrationPattern(VIBRATION);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            ch.setShowBadge(true);
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(CHANNEL_GENERAL) == null) {
            NotificationChannel g = new NotificationChannel(CHANNEL_GENERAL, "Ümumi bildirişlər", NotificationManager.IMPORTANCE_HIGH);
            g.setDescription("Admin mesajları və kampaniyalar");
            nm.createNotificationChannel(g);
        }
    }

    private static int idOf(String orderId) {
        return Math.abs((orderId == null ? "x" : orderId).hashCode());
    }

    public static void showOrder(Context c, String orderId, String restaurant, String body) {
        ensureChannels(c);
        int id = idOf(orderId);

        Intent open = new Intent(c, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("orderId", orderId);
        PendingIntent openPi = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        /* Kilidli telefonda ekranı yandırıb tətbiqi açır (Wolt kimi). Android 14+-da icazə verilməyibsə sadəcə yuxarı bildiriş olur. */
        Intent full = new Intent(c, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("orderId", orderId)
                .putExtra("fromAlert", true);
        PendingIntent fullPi = PendingIntent.getActivity(c, id + 1, full, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent rej = new Intent(c, RejectReceiver.class)
                .setAction("com.goroute.kuryer.REJECT_ORDER")
                .putExtra("orderId", orderId);
        PendingIntent rejPi = PendingIntent.getBroadcast(c, id, rej, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String text = (restaurant != null && restaurant.length() > 0) ? ("📍 " + restaurant) : (body != null && body.length() > 0 ? body : "Yaxınlıqda yeni çatdırılma var");

        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL_ORDERS)
                .setSmallIcon(R.drawable.ic_stat_order)
                .setContentTitle("🔔 Yeni sifariş!")
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text + "\nQəbul etmək üçün toxunun"))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setTimeoutAfter(OFFER_MS)
                .setContentIntent(openPi)
                .setFullScreenIntent(fullPi, true)
                .addAction(0, "✅ Aç / Qəbul et", openPi)
                .addAction(0, "❌ İmtina", rejPi);
        if (Build.VERSION.SDK_INT < 26) {
            b.setSound(soundUri(c), AudioManager.STREAM_ALARM);
            b.setVibrate(VIBRATION);
        }
        Notification n = b.build();
        n.flags |= Notification.FLAG_INSISTENT;   // səsi bildiriş silinənə qədər təkrarla
        try {
            NotificationManagerCompat.from(c).notify(TAG, id, n);
        } catch (SecurityException ignored) {
            // POST_NOTIFICATIONS icazəsi verilməyib
        }
    }

    public static void showGeneric(Context c, String title, String body) {
        ensureChannels(c);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL_GENERAL)
                .setSmallIcon(R.drawable.ic_stat_order)
                .setContentTitle(title != null ? title : "GO ROUTE")
                .setContentText(body != null ? body : "")
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body != null ? body : ""))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setContentIntent(PendingIntent.getActivity(c, 1,
                        new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        try {
            NotificationManagerCompat.from(c).notify((int) (System.currentTimeMillis() & 0x7fffffff), b.build());
        } catch (SecurityException ignored) { }
    }

    public static void cancelOrder(Context c, String orderId) {
        NotificationManagerCompat.from(c).cancel(TAG, idOf(orderId));
    }

    public static void cancelAllOrders(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            for (StatusBarNotification sbn : nm.getActiveNotifications()) {
                if (TAG.equals(sbn.getTag())) nm.cancel(sbn.getTag(), sbn.getId());
            }
        } catch (Exception ignored) { }
    }

    /* Bildirişdən "İmtina" basılan sifarişlər — tətbiq açılanda JS bunları "keçilmiş" sayır */
    public static void addRejected(Context c, String orderId) {
        if (orderId == null) return;
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> s = new HashSet<>(sp.getStringSet("rejected", new HashSet<String>()));
        s.add(orderId);
        sp.edit().putStringSet("rejected", s).apply();
    }

    public static Set<String> consumeRejected(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> s = new HashSet<>(sp.getStringSet("rejected", new HashSet<String>()));
        sp.edit().remove("rejected").apply();
        return s;
    }
}
