package com.micropos.qviewer;

import android.app.Application;
import android.content.Context;

public final class QViewerApp extends Application {

    /** The app context, for the small stores that are read outside a screen. */
    private static Context context;

    /** The application context, or null before the app is created. */
    static Context context() {
        return context;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        context = getApplicationContext();
        com.micropos.qviewer.update.UpdateManager.attach(this);
        MovementAlert.attach(this);
        registerActivityLifecycleCallbacks(new SupportOverlay());
    }
}
