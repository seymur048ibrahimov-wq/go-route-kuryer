package com.goroute.kuryer;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(OrderAlertPlugin.class);
        super.onCreate(savedInstanceState);
        OrderNotifier.ensureChannels(this);
        wakeIfFromAlert(getIntent());
    }

    @Override
    public void onResume() {
        super.onResume();
        // Tətbiq açılanda sifariş təklifini artıq tətbiqin özü (eyni səslə) göstərir — bildirişi sil
        OrderNotifier.cancelAllOrders(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        wakeIfFromAlert(intent);
    }

    /** Sifariş bildirişinin tam ekran intent-i ilə açılıbsa: kilid ekranının üstündə göstər və ekranı yandır */
    private void wakeIfFromAlert(Intent intent) {
        if (intent == null || !intent.getBooleanExtra("fromAlert", false)) return;
        try {
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true);
                setTurnScreenOn(true);
            } else {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
            }
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception ignored) { }
    }
}
