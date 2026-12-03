package com.everythingmoe.app;

import android.app.Application;

/**
 * The entry point: it puts the lock on at launch, and it keeps the gate that asks again
 * after the app has been in the background for as long as the settings allow.
 */
public final class MoeApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        if (Security.enabled(this)) {
            Security.setLocked(true);
        }
        registerActivityLifecycleCallbacks(new LockGate());
        Sync.schedule(this);
        DriveSync.schedule(this);
    }
}
