package com.micropos.qviewer.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class UpdateAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        // Keep the next periodic check scheduled.
        UpdateScheduler.schedule(context);
        // Also wait for internet: the check runs once the phone is online.
        UpdateScheduler.scheduleNetworkCheck(context);
        // Movement alerts also work after a reboot or an alarm.
        com.micropos.qviewer.MovementAlert.scheduleNow(context);
        com.micropos.qviewer.MovementAlert.scheduleAlarm(context);

        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    UpdateManager.checkInBackground(context.getApplicationContext());
                } finally {
                    pending.finish();
                }
            }
        }).start();
    }
}
