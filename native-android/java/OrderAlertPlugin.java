package com.goroute.kuryer;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialException;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.Set;

/** JS: window.Capacitor.Plugins.OrderAlert */
@CapacitorPlugin(
        name = "OrderAlert",
        permissions = {
                @Permission(strings = {Manifest.permission.POST_NOTIFICATIONS}, alias = "notifications")
        }
)
public class OrderAlertPlugin extends Plugin {

    @PluginMethod
    public void getToken(final PluginCall call) {
        try {
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
                if (task.isSuccessful() && task.getResult() != null) {
                    JSObject r = new JSObject();
                    r.put("token", task.getResult());
                    call.resolve(r);
                } else {
                    String m = task.getException() != null ? task.getException().getMessage() : "naməlum";
                    call.reject("FCM token alınmadı: " + m);
                }
            });
        } catch (Exception e) {
            call.reject("Firebase qurulmayıb (google-services.json yoxdur?): " + e.getMessage());
        }
    }

    /** Bildiriş icazəsini soruşur (Android 13+). Nəticə: { enabled: true/false } */
    @PluginMethod
    public void askNotifications(PluginCall call) {
        OrderNotifier.ensureChannels(getContext());
        if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notifications") != PermissionState.GRANTED) {
            requestPermissionForAlias("notifications", call, "notifCallback");
        } else {
            resolveEnabled(call);
        }
    }

    @PermissionCallback
    private void notifCallback(PluginCall call) {
        resolveEnabled(call);
    }

    private void resolveEnabled(PluginCall call) {
        JSObject r = new JSObject();
        r.put("enabled", NotificationManagerCompat.from(getContext()).areNotificationsEnabled());
        call.resolve(r);
    }

    /** Google ilə giriş (Android Credential Manager). Nəticə: { idToken, email, name }. JS bunu Firebase-ə verir. */
    @PluginMethod
    public void googleSignIn(final PluginCall call) {
        final String serverClientId = call.getString("serverClientId");
        if (serverClientId == null || serverClientId.isEmpty()) { call.reject("serverClientId yoxdur"); return; }
        try {
            GetGoogleIdOption opt = new GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(serverClientId)
                    .setAutoSelectEnabled(false)
                    .build();
            GetCredentialRequest req = new GetCredentialRequest.Builder().addCredentialOption(opt).build();
            CredentialManager cm = CredentialManager.create(getActivity());
            cm.getCredentialAsync(getActivity(), req, new CancellationSignal(),
                    ContextCompat.getMainExecutor(getContext()),
                    new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                        @Override
                        public void onResult(GetCredentialResponse res) {
                            try {
                                Credential c = res.getCredential();
                                if (c instanceof CustomCredential
                                        && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(c.getType())) {
                                    GoogleIdTokenCredential g = GoogleIdTokenCredential.createFrom(((CustomCredential) c).getData());
                                    JSObject r = new JSObject();
                                    r.put("idToken", g.getIdToken());
                                    r.put("email", g.getId());
                                    r.put("name", g.getDisplayName() == null ? "" : g.getDisplayName());
                                    call.resolve(r);
                                } else {
                                    call.reject("Google məlumatı alınmadı");
                                }
                            } catch (Exception e) {
                                call.reject("Google giriş xətası: " + e.getMessage());
                            }
                        }

                        @Override
                        public void onError(GetCredentialException e) {
                            call.reject(e.getMessage() == null ? "Giriş ləğv edildi" : e.getMessage(), e.getType());
                        }
                    });
        } catch (Exception e) {
            call.reject("Google giriş açılmadı: " + e.getMessage());
        }
    }

    @PluginMethod
    public void getInfo(PluginCall call) {
        JSObject r = new JSObject();
        r.put("googleSignIn", true);
        r.put("enabled", NotificationManagerCompat.from(getContext()).areNotificationsEnabled());
        boolean ignoring = true;
        if (Build.VERSION.SDK_INT >= 23) {
            PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
            ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getContext().getPackageName());
        }
        r.put("batteryUnrestricted", ignoring);
        call.resolve(r);
    }

    /** Batareya optimallaşdırması səhifəsi: GO ROUTE-u "məhdudiyyətsiz" etmək üçün */
    @PluginMethod
    public void openBatterySettings(PluginCall call) {
        try {
            Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        } catch (Exception e) {
            openAppSettings();
        }
        call.resolve();
    }

    /** Sifariş bildirişi kanalının ayarları (səs/vibrasiya/önəm) */
    @PluginMethod
    public void openSoundSettings(PluginCall call) {
        try {
            OrderNotifier.ensureChannels(getContext());
            Intent i = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getContext().getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, OrderNotifier.CHANNEL_ORDERS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        } catch (Exception e) {
            openAppSettings();
        }
        call.resolve();
    }

    private void openAppSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getContext().getPackageName()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        } catch (Exception ignored) { }
    }

    /** Sınaq: eyni sifariş səsi dövrə ilə çalır (bildirişi silənə və ya 60 saniyəyə qədər) */
    @PluginMethod
    public void test(PluginCall call) {
        OrderNotifier.showOrder(getContext(), "test-" + System.currentTimeMillis(), "Sınaq sifarişi", null);
        call.resolve();
    }

    @PluginMethod
    public void stopAlert(PluginCall call) {
        OrderNotifier.cancelAllOrders(getContext());
        call.resolve();
    }

    /** Bildirişdən "İmtina" basılan sifariş id-ləri (oxunduqdan sonra təmizlənir) */
    @PluginMethod
    public void consumeRejected(PluginCall call) {
        Set<String> ids = OrderNotifier.consumeRejected(getContext());
        JSArray arr = new JSArray();
        for (String s : ids) arr.put(s);
        JSObject r = new JSObject();
        r.put("ids", arr);
        call.resolve(r);
    }
}
