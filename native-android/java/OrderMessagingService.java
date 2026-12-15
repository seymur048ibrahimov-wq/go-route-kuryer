package com.goroute.kuryer;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

/**
 * FCM mesajlarını tətbiq bağlı olanda belə qəbul edir.
 *  type=new_order    → səsli, dövrə ilə çalan sifariş bildirişi
 *  type=order_closed → sifariş başqası tərəfindən qəbul edildi / bağlandı → bildiriş silinir, səs kəsilir
 */
public class OrderMessagingService extends FirebaseMessagingService {

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        Map<String, String> d = message.getData();
        String type = d.get("type");

        if ("new_order".equals(type)) {
            OrderNotifier.showOrder(this, d.get("orderId"), d.get("restaurantName"), d.get("body"));
            return;
        }
        if ("order_closed".equals(type)) {
            OrderNotifier.cancelOrder(this, d.get("orderId"));
            return;
        }

        // Digər push-lar (kampaniya, admin mesajı) — adi bildiriş
        RemoteMessage.Notification n = message.getNotification();
        if (n != null) {
            OrderNotifier.showGeneric(this, n.getTitle(), n.getBody());
        } else if (d.get("title") != null || d.get("body") != null) {
            OrderNotifier.showGeneric(this, d.get("title"), d.get("body"));
        }
    }

    @Override
    public void onNewToken(@NonNull String token) {
        getSharedPreferences(OrderNotifier.PREFS, Context.MODE_PRIVATE).edit().putString("token", token).apply();
    }
}
