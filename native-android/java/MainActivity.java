package com.goroute.kuryer;

import android.content.Intent;
import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(OrderAlertPlugin.class);
        super.onCreate(savedInstanceState);
        OrderNotifier.ensureChannels(this);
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
    }
}
