package com.everythingmoe.app;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

/**
 * The entry point: it puts the lock on at launch, and it keeps the gate that asks again
 * after the app has been in the background for as long as the settings allow.
 */
public final class MoeApp extends Application {

    private static MoeApp current;

    static android.content.Context get() {
        return current;
    }

    @Override
    public void onCreate() {
        current = this;
        // Some networks hand out a different address for each new connection, and the
        // video servers pin the download to the address that asked for it; staying on
        // IPv4 keeps one address for both halves of the job. This has to happen before
        // anything touches the network, hence before the parent starts.
        System.setProperty("java.net.preferIPv4Stack", "true");
        System.setProperty("java.net.preferIPv6Addresses", "false");
        super.onCreate();
        if (Security.enabled(this)) {
            Security.setLocked(true);
        }
        registerActivityLifecycleCallbacks(new LockGate());
        CrashLog.install(this);
        Catalog.warm(this);
        // The launch path stays short: both schedules ask the system service, so they
        // run after the first frame instead of holding up Home.
        final android.content.Context app = getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                Sync.schedule(app);
                DriveSync.schedule(app);
            }
        }, 1500L);
    }
}
