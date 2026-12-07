package com.micropos.qviewer;

import android.app.Application;

public final class QViewerApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(new SupportOverlay());
    }
}
