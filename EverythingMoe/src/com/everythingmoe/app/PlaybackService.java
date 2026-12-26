package com.everythingmoe.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Keeps the process alive while a page plays off screen and owns the media session the
 * notification, the lock screen and the system island read: title, artwork, play and pause,
 * and skipping. Every command is forwarded to the page as script.
 */
public class PlaybackService extends Service {

    private static final String CHANNEL = "playback";
    private static final int NOTIFICATION_ID = 41;
    private static final String ACTION_START = "com.everythingmoe.app.PLAYBACK_START";
    private static final String ACTION_TOGGLE = "com.everythingmoe.app.PLAYBACK_TOGGLE";
    private static final String ACTION_SEEK = "com.everythingmoe.app.PLAYBACK_SEEK";
    private static final String EXTRA_TITLE = "title";
    private static final String EXTRA_SEEK = "seek";

    private static PlaybackService running;

    private MediaSession session;
    private String title = "";
    private String artist = "";
    private String artUrl = "";
    private Bitmap art;
    private boolean playing = true;
    private long position;
    private long duration;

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

    /** Called by the page holder with whatever the player reports. */
    static void update(String pageTitle, String host, String image, long pos, long dur,
                       boolean isPlaying) {
        PlaybackService service = running;
        if (service != null) {
            service.apply(pageTitle, host, image, pos, dur, isPlaying);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        session = new MediaSession(this, "EverythingMoe");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                take("play");
            }

            @Override
            public void onPause() {
                take("pause");
            }

            @Override
            public void onSeekTo(long pos) {
                take("seek:" + pos);
            }

            @Override
            public void onSkipToNext() {
                take("by:10");
            }

            @Override
            public void onSkipToPrevious() {
                take("by:-10");
            }

            @Override
            public void onFastForward() {
                take("by:10");
            }

            @Override
            public void onRewind() {
                take("by:-10");
            }
        });
        session.setActive(true);
        session.setPlaybackState(state());
    }

    /** Commands are handed to the activity, which runs them on the page. */
    private void take(String command) {
        BrowserActivity.command(command);
    }

    private PlaybackState state() {
        int action = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        return new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND)
                .setState(action, position, playing ? 1f : 0f)
                .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_TOGGLE.equals(action)) {
            take(playing ? "pause" : "play");
            return START_NOT_STICKY;
        }
        if (ACTION_SEEK.equals(action) && intent != null) {
            take("by:" + intent.getIntExtra(EXTRA_SEEK, 0));
            return START_NOT_STICKY;
        }
        String title = intent == null ? null : intent.getStringExtra(EXTRA_TITLE);
        if (title != null) {
            this.title = title;
        }
        try {
            Notification notification = buildNotification();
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

    private void apply(String pageTitle, String host, String image, long pos, long dur,
                       boolean isPlaying) {
        boolean changed = false;
        if (pageTitle != null && pageTitle.length() > 0 && !pageTitle.equals(title)) {
            title = pageTitle;
            changed = true;
        }
        if (host != null && host.length() > 0 && !host.equals(artist)) {
            artist = host;
            changed = true;
        }
        if (image != null && image.length() > 0 && !image.equals(artUrl)) {
            artUrl = image;
            changed = true;
            loadArt(image);
        }
        position = Math.max(0, pos);
        duration = Math.max(0, dur);
        if (isPlaying != playing) {
            playing = isPlaying;
            changed = true;
        }
        if (session == null) {
            return;
        }
        session.setPlaybackState(state());
        if (changed) {
            publish();
        }
    }

    private void publish() {
        if (session == null) {
            return;
        }
        MediaMetadata.Builder meta = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE,
                        title.length() == 0 ? Brand.appName(this) : title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST,
                        artist.length() == 0 ? Brand.appName(this) : artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration);
        if (art != null) {
            meta.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
            meta.putBitmap(MediaMetadata.METADATA_KEY_ART, art);
        }
        session.setMetadata(meta.build());
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            try {
                manager.notify(NOTIFICATION_ID, buildNotification());
            } catch (Exception ignored) {
                // The foreground start will show it again.
            }
        }
    }

    /** Artwork arrives from the page as a url; it is fetched once per url. */
    private void loadArt(final String url) {
        art = null;
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bitmap = null;
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(url).openConnection();
                    connection.setConnectTimeout(8000);
                    connection.setReadTimeout(8000);
                    connection.setInstanceFollowRedirects(true);
                    InputStream in = connection.getInputStream();
                    bitmap = BitmapFactory.decodeStream(in);
                    in.close();
                } catch (Exception ignored) {
                    bitmap = null;
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
                if (bitmap != null && bitmap.getWidth() > 512) {
                    int h = bitmap.getHeight() * 512 / bitmap.getWidth();
                    bitmap = Bitmap.createScaledBitmap(bitmap, 512, h, true);
                }
                if (bitmap != null && url.equals(artUrl)) {
                    art = bitmap;
                    publish();
                }
            }
        }).start();
    }

    private Notification buildNotification() {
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

        PendingIntent back = seekIntent(-10);
        PendingIntent ahead = seekIntent(10);

        Intent toggle = new Intent(this, PlaybackService.class);
        toggle.setAction(ACTION_TOGGLE);
        PendingIntent toggleIntent = PendingIntent.getService(this, 1, toggle,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        int playPause = playing ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play;

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title.length() == 0 ? Brand.appName(this) : title)
                .setContentText(artist.length() == 0 ? "Playing in the background" : artist)
                .setContentIntent(content)
                .setOngoing(true)
                .setShowWhen(false)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_rew,
                        "Back 10", back).build())
                .addAction(new Notification.Action.Builder(playPause,
                        playing ? "Pause" : "Play", toggleIntent).build())
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_ff,
                        "Forward 10", ahead).build());
        if (art != null) {
            builder.setLargeIcon(art);
        }
        if (Build.VERSION.SDK_INT >= 21) {
            builder.setStyle(new Notification.MediaStyle()
                    .setMediaSession(session.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2));
        }
        return builder.build();
    }

    private PendingIntent seekIntent(int seconds) {
        Intent seek = new Intent(this, PlaybackService.class);
        seek.setAction(ACTION_SEEK);
        seek.putExtra(EXTRA_SEEK, seconds);
        int code = seconds > 0 ? 3 : 2;
        return PendingIntent.getService(this, code, seek,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onDestroy() {
        if (running == this) {
            running = null;
        }
        if (session != null) {
            session.setActive(false);
            session.release();
            session = null;
        }
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        BrowserActivity.command("pause");
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}