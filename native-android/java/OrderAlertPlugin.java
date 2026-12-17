package com.goroute.kuryer;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.activity.result.ActivityResult;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.CredentialOption;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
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

    /** Google ilə giriş (Android Credential Manager). Nəticə: { idToken, email, name }. JS bunu Firebase-ə verir.
     *  Əvvəl "Google ilə daxil ol" düyməsi üçün nəzərdə tutulmuş pəncərə (GetSignInWithGoogleOption) açılır;
     *  "hesab tapılmadı" xətası olsa, köhnə üsula (GetGoogleIdOption) keçir. */
    @PluginMethod
    public void googleSignIn(final PluginCall call) {
        final String serverClientId = call.getString("serverClientId");
        if (serverClientId == null || serverClientId.isEmpty()) { call.reject("serverClientId yoxdur"); return; }
        try {
            CredentialOption first = new GetSignInWithGoogleOption.Builder(serverClientId).build();
            requestGoogle(call, first, serverClientId, true);
        } catch (Exception e) {
            call.reject("Google giriş açılmadı: " + e.getMessage());
        }
    }

    private void requestGoogle(final PluginCall call, CredentialOption option, final String serverClientId, final boolean canFallback) {
        try {
            GetCredentialRequest req = new GetCredentialRequest.Builder().addCredentialOption(option).build();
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
                            if (canFallback && !isUserCancel(e)) {
                                try {
                                    CredentialOption second = new GetGoogleIdOption.Builder()
                                            .setFilterByAuthorizedAccounts(false)
                                            .setServerClientId(serverClientId)
                                            .setAutoSelectEnabled(false)
                                            .build();
                                    requestGoogle(call, second, serverClientId, false);
                                    return;
                                } catch (Exception ignored) { }
                            }
                            // Credential Manager iki cəhdlə də alınmadı: köhnə (klassik) Google giriş pəncərəsi son çarədir
                            if (!canFallback && !isUserCancel(e)) {
                                legacyGoogle(call, serverClientId);
                                return;
                            }
                            call.reject(e.getMessage() == null ? "Giriş ləğv edildi" : e.getMessage(), e.getType());
                        }
                    });
        } catch (Exception e) {
            call.reject("Google giriş açılmadı: " + e.getMessage());
        }
    }

    /** Android "[16] Account reauth failed" xətasını da "ləğv" kimi bildirir — bu real ləğv deyil, ehtiyat yola keçmək lazımdır */
    private static boolean isUserCancel(GetCredentialException e) {
        if (!(e instanceof GetCredentialCancellationException)) return false;
        String m = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        return !(m.contains("reauth") || m.contains("[16]"));
    }

    private void legacyGoogle(final PluginCall call, String serverClientId) {
        try {
            GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestIdToken(serverClientId).requestEmail().build();
            final GoogleSignInClient client = GoogleSignIn.getClient(getActivity(), gso);
            client.signOut().addOnCompleteListener(t -> startActivityForResult(call, client.getSignInIntent(), "legacyGoogleResult"));
        } catch (Exception e) {
            call.reject("Google giriş açılmadı: " + e.getMessage());
        }
    }

    @ActivityCallback
    private void legacyGoogleResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        try {
            GoogleSignInAccount a = GoogleSignIn.getSignedInAccountFromIntent(result.getData()).getResult(ApiException.class);
            if (a == null || a.getIdToken() == null) { call.reject("Google məlumatı alınmadı"); return; }
            JSObject r = new JSObject();
            r.put("idToken", a.getIdToken());
            r.put("email", a.getEmail() == null ? "" : a.getEmail());
            r.put("name", a.getDisplayName() == null ? "" : a.getDisplayName());
            call.resolve(r);
        } catch (ApiException e) {
            call.reject(e.getStatusCode() == 12501 ? "Giriş ləğv edildi" : "Google giriş xətası (kod " + e.getStatusCode() + ")");
        } catch (Exception e) {
            call.reject("Google giriş xətası: " + e.getMessage());
        }
    }

    /** Kuryer ONLINE olanda: ön plan xidməti (sabit "ONLINE" bildirişi) — tətbiqi arxa planda canlı saxlayır */
    @PluginMethod
    public void startOnline(PluginCall call) {
        try {
            // Native xidmət məkanı/onlayn siqnalını özü yazsın deyə JS giriş məlumatlarını verir (yalnız tətbiqin xüsusi yaddaşında saxlanır)
            String uid = call.getString("uid"), apiKey = call.getString("apiKey"), refresh = call.getString("refreshToken"), pid = call.getString("projectId");
            if (uid != null && apiKey != null && refresh != null && pid != null) {
                getContext().getSharedPreferences(OnlineService.PREFS, Context.MODE_PRIVATE).edit()
                        .putString("uid", uid).putString("apiKey", apiKey).putString("refreshToken", refresh).putString("projectId", pid)
                        .putString("orderId", call.getString("orderId", "")).apply();
            }
        } catch (Exception ignored) { }
        try {
            ContextCompat.startForegroundService(getContext(), new Intent(getContext(), OnlineService.class));
        } catch (Exception ignored) { }
        call.resolve();
    }

    /** Aktiv (qəbul edilmiş) sifariş dəyişəndə: native xidmət canlı koordinatı həmin sifarişə də yazsın */
    @PluginMethod
    public void setActiveOrder(PluginCall call) {
        try {
            getContext().getSharedPreferences(OnlineService.PREFS, Context.MODE_PRIVATE).edit()
                    .putString("orderId", call.getString("orderId", "")).apply();
        } catch (Exception ignored) { }
        call.resolve();
    }

    /** Kuryer OFFLINE olanda və ya çıxış edəndə xidməti dayandırır */
    @PluginMethod
    public void stopOnline(PluginCall call) {
        try {
            getContext().getSharedPreferences(OnlineService.PREFS, Context.MODE_PRIVATE).edit().clear().apply();   // token saxlanmasın
        } catch (Exception ignored) { }
        try {
            getContext().stopService(new Intent(getContext(), OnlineService.class));
        } catch (Exception ignored) { }
        call.resolve();
    }

    @PluginMethod
    public void getInfo(PluginCall call) {
        JSObject r = new JSObject();
        r.put("googleSignIn", true);
        r.put("manufacturer", Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase());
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
        String pkg = getContext().getPackageName();
        boolean opened = false;
        // Xiaomi/Redmi/POCO (MIUI/HyperOS): bu tətbiqin batareya səhifəsi birbaşa açılır (siyahıda axtarmaq lazım deyil)
        String mf = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase();
        if (mf.contains("xiaomi") || mf.contains("redmi") || mf.contains("poco")) {
            try {
                Intent i = new Intent().setComponent(new ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"))
                        .putExtra("package_name", pkg).putExtra("package_label", "GO ROUTE Partner")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
                opened = true;
            } catch (Exception ignored) { }
        }
        // Digər telefonlar / tapılmasa: tətbiqin öz məlumat səhifəsi (batareya və icazələr oradadır)
        if (!opened) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
            } catch (Exception e) {
                openAppSettings();
            }
        }
        call.resolve();
    }

    /** Sifariş bildirişi kanalının ayarları (səs/vibrasiya/önəm) */
    /** Xiaomi/Huawei/Oppo/Vivo/Samsung: "Avtomatik başlama" / arxa plan işləməsi səhifəsi. Tapılmasa tətbiq məlumat səhifəsi açılır. */
    @PluginMethod
    public void openAutostartSettings(PluginCall call) {
        String[][] targets = {
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
                {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                {"com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"}
        };
        boolean opened = false;
        for (String[] t : targets) {
            try {
                Intent i = new Intent().setComponent(new ComponentName(t[0], t[1])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
                opened = true;
                break;
            } catch (Exception ignored) { }
        }
        if (!opened) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getContext().getPackageName()))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
            } catch (Exception ignored) { }
        }
        call.resolve();
    }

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
