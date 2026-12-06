package com.micropos.qviewer.update;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public final class UpdateScheduler {

    private static final long INTERVAL_MS = 12L * 60L * 60L * 1000L;

    private UpdateScheduler() { }

    public static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent intent = new Intent(ctx, UpdateAlarmReceiver.class);
        intent.setAction("com.micropos.qviewer.ACTION_UPDATE_CHECK");

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 0, intent, flags);

        long trigger = System.currentTimeMillis() + INTERVAL_MS;
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
        } catch (Throwable t) {
            try {
                am.set(AlarmManager.RTC_WAKEUP, trigger, pi);
            } catch (Throwable ignored) { }
        }
    }

    public static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(ctx, UpdateAlarmReceiver.class);
        intent.setAction("com.micropos.qviewer.ACTION_UPDATE_CHECK");
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 0, intent, flags);
        am.cancel(pi);
    }
}
