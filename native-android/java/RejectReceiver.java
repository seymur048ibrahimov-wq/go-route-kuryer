package com.goroute.kuryer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Bildirişdəki "İmtina" düyməsi: yalnız BU kuryerin səsi kəsilir, digərlərinə təsir etmir. */
public class RejectReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String orderId = intent.getStringExtra("orderId");
        OrderNotifier.addRejected(context, orderId);
        OrderNotifier.cancelOrder(context, orderId);
    }
}
