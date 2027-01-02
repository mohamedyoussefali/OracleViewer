package com.micropos.qviewer;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;

/**
 * Runs when the phone has internet, also when the app is closed: checks
 * TRANSACTIONS for new movements and posts their notifications, then waits
 * before the next background check.
 */
public final class MovementJobService extends JobService {

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context ctx = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    MovementAlert.runCheck(ctx);
                } catch (Throwable ignored) {
                } finally {
                    MovementAlert.scheduleRecheck(ctx);
                    jobFinished(params, false);
                }
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
