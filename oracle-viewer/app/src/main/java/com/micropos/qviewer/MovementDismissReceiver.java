package com.micropos.qviewer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** A movement alert was swiped away: forget it so it does not come back. */
public final class MovementDismissReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        int id = intent == null ? 0 : intent.getIntExtra(MovementAlert.EXTRA_NOTIF_ID, 0);
        MovementAlert.markDismissed(context.getApplicationContext(), id);
    }
}
