package com.micropos.qviewer.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class UpdateAlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        // Keep the next periodic check scheduled.
        UpdateScheduler.schedule(context);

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
