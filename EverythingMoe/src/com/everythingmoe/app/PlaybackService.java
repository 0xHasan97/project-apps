package com.everythingmoe.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;

/**
 * Holds the process alive while a page keeps playing sound off screen. Without it the
 * system is free to reclaim a backgrounded WebView, which cuts the audio mid video.
 */
public class PlaybackService extends Service {

    private static final String CHANNEL = "playback";
    private static final int NOTIFICATION_ID = 41;
    private static final String ACTION_START = "com.everythingmoe.app.PLAYBACK_START";
    private static final String ACTION_STOP = "com.everythingmoe.app.PLAYBACK_STOP";
    private static final String EXTRA_TITLE = "title";

    private MediaSession session;

    static boolean start(Context context, String title) {
        Intent intent = new Intent(context, PlaybackService.class);
        intent.setAction(ACTION_START);
        intent.putExtra(EXTRA_TITLE, title == null ? "" : title);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
            return true;
        } catch (Exception ignored) {
            // The system refused a foreground start; the page keeps playing regardless.
            return false;
        }
    }

    static void stop(Context context) {
        try {
            context.stopService(new Intent(context, PlaybackService.class));
        } catch (Exception ignored) {
            // Nothing to stop.
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        session = new MediaSession(this, "EverythingMoe");
        session.setActive(true);
        session.setPlaybackState(new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String title = intent == null ? "" : intent.getStringExtra(EXTRA_TITLE);
        try {
            Notification notification = buildNotification(title);
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (Exception e) {
            // Missing permission or a refused start: give up quietly.
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private Notification buildNotification(String title) {
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    "Playing in the background", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Shown while a page keeps playing sound off screen.");
            channel.setShowBadge(false);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }

        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent content = open == null ? null : PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, PlaybackService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title.length() == 0 ? "EverythingMoe" : title)
                .setContentText("Playing in the background")
                .setContentIntent(content)
                .setOngoing(true)
                .setShowWhen(false)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent).build());
        if (Build.VERSION.SDK_INT >= 21) {
            builder.setStyle(new Notification.MediaStyle()
                    .setMediaSession(session.getSessionToken())
                    .setShowActionsInCompactView(0));
        }
        return builder.build();
    }

    @Override
    public void onDestroy() {
        if (session != null) {
            session.setActive(false);
            session.release();
            session = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
