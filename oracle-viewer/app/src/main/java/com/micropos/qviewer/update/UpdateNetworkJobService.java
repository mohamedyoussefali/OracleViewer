package com.micropos.qviewer.update;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;

/**
 * Runs when the phone has internet, also when the app is not open, and posts
 * the update notification if GitHub has a newer release.
 */
public final class UpdateNetworkJobService extends JobService {

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context ctx = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    UpdateManager.checkInBackground(ctx);
                } catch (Throwable ignored) {
                } finally {
                    // Wait before the next network check so one connection does
                    // not start an endless loop of jobs.
                    UpdateScheduler.scheduleNetworkRecheck(ctx);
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
