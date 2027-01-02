package com.micropos.qviewer.update;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

public final class UpdateScheduler {

    private static final long INTERVAL_MS = 12L * 60L * 60L * 1000L;
    private static final int NETWORK_JOB_ID = 8802;
    /** Delay before the same network job may run again. */
    private static final long NETWORK_RECHECK_DELAY_MS = 30L * 60L * 1000L;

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

    /**
     * Asks the system to run a check as soon as the phone has internet,
     * even when the app is closed or in the background.
     */
    public static void scheduleNetworkCheck(Context ctx) {
        scheduleNetworkJob(ctx, 0L);
    }

    /** Same job, but it waits the recheck delay before running again. */
    public static void scheduleNetworkRecheck(Context ctx) {
        scheduleNetworkJob(ctx, NETWORK_RECHECK_DELAY_MS);
    }

    private static void scheduleNetworkJob(Context ctx, long minLatencyMs) {
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        try {
            JobInfo.Builder builder = new JobInfo.Builder(NETWORK_JOB_ID,
                    new ComponentName(ctx, UpdateNetworkJobService.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true);
            if (minLatencyMs > 0L) {
                builder.setMinimumLatency(minLatencyMs);
            }
            int result = js.schedule(builder.build());
            if (result != JobScheduler.RESULT_SUCCESS) {
                Log.w("AppUpdater", "network job not scheduled: " + result);
            }
        } catch (Throwable t) {
            Log.w("AppUpdater", "network job failed: " + t);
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
