package com.micropos.qviewer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Periodic wake-up for movement alerts while the app is closed. It keeps the
 * alarm going and asks for an immediate check as soon as internet is there.
 */
public final class MovementAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        MovementAlert.scheduleAlarm(context);
        MovementAlert.scheduleNow(context);
    }
}
