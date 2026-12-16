package com.goroute.kuryer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Kuryer ONLINE olarkən işləyən "ön plan xidməti" (Wolt kimi). Bildirişlər panelində səssiz, sabit
 * "ONLINE" bildirişi göstərir; telefon (xüsusən Xiaomi) tətbiqi arxa planda öldürməsin və batareya qənaəti
 * sifariş mesajını gecikdirməsin deyə. Sifariş səsini bu xidmət çalmır — onu OrderMessagingService/OrderNotifier edir.
 */
public class OnlineService extends Service {
    private static final String CHANNEL = "goroute_online";
    private static final int NOTIF_ID = 7101;
    public static final String PREFS = "goroute_online";

    // Arxa planda məkan + "onlayn" siqnalı: veb səhifə (WebView) ekran bağlananda dayana bilər, ona görə
    // eyni yazını (couriers/{uid}: lat, lng, lastSeen və aktiv sifarişdə lat, lng) native də Firestore REST ilə edir.
    private static final long MIN_WRITE_MS = 15000L;
    private static final float MIN_WRITE_M = 25f;
    private static final long HEARTBEAT_MS = 60000L;

    private LocationManager lm;
    private LocationListener listener;
    private ExecutorService net;
    private ScheduledExecutorService beat;
    private volatile Location last;
    private volatile Location lastWritten;
    private volatile long lastWriteAt = 0L;
    private String idToken;
    private long idTokenExpiresAt = 0L;

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "ONLINE statusu", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("Onlayn olarkən tətbiqin arxa planda işləməsini təmin edir");
                ch.setSound(null, null);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification n = new NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_order)
                    .setContentTitle("GO ROUTE — ONLINE")
                    .setContentText("Sifarişlər gözlənilir")
                    .setOngoing(true)
                    .setSilent(true)
                    .setCategory(NotificationCompat.CATEGORY_SERVICE)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setContentIntent(pi)
                    .build();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            // Məs. məkan icazəsi verilməyibsə — xidmət işə düşmür, amma FCM sifarişləri yenə də gəlir
            stopSelf();
            return START_NOT_STICKY;
        }
        startTracking();
        return START_STICKY;
    }

    private SharedPreferences prefs() { return getSharedPreferences(PREFS, MODE_PRIVATE); }

    private void startTracking() {
        if (net != null) return;   // artıq işləyir
        net = Executors.newSingleThreadExecutor();
        beat = Executors.newSingleThreadScheduledExecutor();
        beat.scheduleWithFixedDelay(new Runnable() {
            @Override public void run() { post(last, true); }
        }, HEARTBEAT_MS, HEARTBEAT_MS, TimeUnit.MILLISECONDS);
        try {
            lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            listener = new LocationListener() {
                @Override public void onLocationChanged(Location l) { last = l; post(l, false); }
                @Override public void onStatusChanged(String p, int s, Bundle e) { }
                @Override public void onProviderEnabled(String p) { }
                @Override public void onProviderDisabled(String p) { }
            };
            if (lm != null) {
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, MIN_WRITE_MS, MIN_WRITE_M, listener, Looper.getMainLooper());
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, MIN_WRITE_MS, MIN_WRITE_M, listener, Looper.getMainLooper());
                Location k = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                if (k == null) k = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                last = k;
            }
        } catch (SecurityException ignored) {
            // məkan icazəsi yoxdur — yalnız "onlayn" siqnalı (heartbeat) göndəriləcək
        } catch (Exception ignored) { }
    }

    @Override
    public void onDestroy() {
        try { if (lm != null && listener != null) lm.removeUpdates(listener); } catch (Exception ignored) { }
        try { if (beat != null) beat.shutdownNow(); } catch (Exception ignored) { }
        try { if (net != null) net.shutdown(); } catch (Exception ignored) { }
        net = null; beat = null;
        super.onDestroy();
    }

    /** Məkanı (və ya yalnız lastSeen-i) arxa axında Firestore-a yazır. Xəta olsa səssizcə keçir. */
    private void post(final Location l, final boolean heartbeat) {
        final ExecutorService ex = net;
        if (ex == null) return;
        final long now = System.currentTimeMillis();
        if (!heartbeat) {
            if (l == null) return;
            boolean moved = lastWritten == null || lastWritten.distanceTo(l) >= MIN_WRITE_M;
            if (!moved && now - lastWriteAt < MIN_WRITE_MS) return;
            if (now - lastWriteAt < 5000L) return;
        }
        lastWriteAt = now;
        if (l != null) lastWritten = l;
        try {
            ex.execute(new Runnable() {
                @Override public void run() { try { write(l); } catch (Exception ignored) { } }
            });
        } catch (Exception ignored) { }
    }

    private String token() throws Exception {
        SharedPreferences sp = prefs();
        long now = System.currentTimeMillis();
        if (idToken != null && now < idTokenExpiresAt - 60000L) return idToken;
        String apiKey = sp.getString("apiKey", null);
        String refresh = sp.getString("refreshToken", null);
        if (apiKey == null || refresh == null) return null;
        HttpURLConnection c = (HttpURLConnection) new URL("https://securetoken.googleapis.com/v1/token?key=" + apiKey).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(10000); c.setReadTimeout(10000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        byte[] body = ("grant_type=refresh_token&refresh_token=" + java.net.URLEncoder.encode(refresh, "UTF-8")).getBytes("UTF-8");
        OutputStream os = c.getOutputStream(); os.write(body); os.close();
        if (c.getResponseCode() != 200) { c.disconnect(); return null; }
        JSONObject j = new JSONObject(read(c.getInputStream()));
        c.disconnect();
        idToken = j.getString("id_token");
        idTokenExpiresAt = now + Long.parseLong(j.optString("expires_in", "3600")) * 1000L;
        String nr = j.optString("refresh_token", "");
        if (nr.length() > 10) sp.edit().putString("refreshToken", nr).apply();
        return idToken;
    }

    private static String read(InputStream in) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder sb = new StringBuilder(); String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        return sb.toString();
    }

    private void write(Location l) throws Exception {
        SharedPreferences sp = prefs();
        String uid = sp.getString("uid", null);
        String project = sp.getString("projectId", null);
        if (uid == null || project == null) return;
        String tk = token();
        if (tk == null) return;
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        String ts = f.format(new Date());
        patch(project, "couriers/" + uid, tk, l, ts);
        String oid = sp.getString("orderId", "");
        if (l != null && oid != null && oid.length() > 0) patch(project, "orders/" + oid, tk, l, null);
    }

    private void patch(String project, String docPath, String tk, Location l, String ts) throws Exception {
        JSONObject fields = new JSONObject();
        StringBuilder mask = new StringBuilder();
        if (l != null) {
            fields.put("lat", new JSONObject().put("doubleValue", l.getLatitude()));
            fields.put("lng", new JSONObject().put("doubleValue", l.getLongitude()));
            mask.append("updateMask.fieldPaths=lat&updateMask.fieldPaths=lng");
        }
        if (ts != null) {
            fields.put("lastSeen", new JSONObject().put("timestampValue", ts));
            if (mask.length() > 0) mask.append("&");
            mask.append("updateMask.fieldPaths=lastSeen");
        }
        if (mask.length() == 0) return;
        String url = "https://firestore.googleapis.com/v1/projects/" + project + "/databases/(default)/documents/" + docPath + "?" + mask;
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setRequestProperty("X-HTTP-Method-Override", "PATCH");
        c.setRequestProperty("Authorization", "Bearer " + tk);
        c.setRequestProperty("Content-Type", "application/json");
        c.setConnectTimeout(10000); c.setReadTimeout(10000);
        c.setDoOutput(true);
        byte[] body = new JSONObject().put("fields", fields).toString().getBytes("UTF-8");
        OutputStream os = c.getOutputStream(); os.write(body); os.close();
        int code = c.getResponseCode();
        if (code == 401) idToken = null;   // növbəti dəfə yenidən alınsın
        c.disconnect();
    }
}
