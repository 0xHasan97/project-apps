package com.everythingmoe.app;

import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/** Keeps the process alive and the progress notification current while files download. */
public class DownloadService extends Service {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!Downloads.active()) {
                stopSelf();
                return;
            }
            try {
                NotificationManager manager = (NotificationManager)
                        getSystemService(Context.NOTIFICATION_SERVICE);
                if (manager != null) {
                    manager.notify(Downloads.NOTIFICATION_ID,
                            Downloads.buildNotification(DownloadService.this));
                }
            } catch (Exception ignored) {
            }
            handler.postDelayed(this, 900);
        }
    };

    static void start(Context context) {
        Intent intent = new Intent(context, DownloadService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Exception ignored) {
        }
    }

    static void refresh(Context context) {
        if (context == null) {
            return;
        }
        try {
            NotificationManager manager = (NotificationManager)
                    context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.notify(Downloads.NOTIFICATION_ID,
                        Downloads.buildNotification(context));
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startForeground(Downloads.NOTIFICATION_ID,
                    Downloads.buildNotification(this));
        } catch (Exception ignored) {
        }
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }
}