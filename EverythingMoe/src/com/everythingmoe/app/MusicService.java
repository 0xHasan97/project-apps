package com.everythingmoe.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;

/**
 * Keeps music running when the screen goes off: a foreground service with the system
 * media session, so the lock screen, the notification shade and Bluetooth buttons all
 * drive the same engine the app's own screens drive.
 */
public class MusicService extends Service {

    private static final String CHANNEL = "music";
    private static final int NOTIFICATION_ID = 43;
    private static final String ACTION_START = "com.everythingmoe.app.MUSIC_START";
    private static final String ACTION_STOP = "com.everythingmoe.app.MUSIC_STOP";
    private static final String ACTION_COMMAND = "com.everythingmoe.app.MUSIC_COMMAND";
    private static final String EXTRA_COMMAND = "command";

    private static MusicService running;

    private MediaSession session;
    private Bitmap art;
    private String lastArtTitle = "";

    static void start(Context context) {
        Intent intent = new Intent(context, MusicService.class);
        intent.setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Throwable ignored) {
            // Without the service the app still plays while it is in front.
        }
    }

    static void stop(Context context) {
        try {
            context.stopService(new Intent(context, MusicService.class));
        } catch (Throwable ignored) {
        }
    }

    /** Redraws the notification and the lock screen after the state moved. */
    static void update(Context context) {
        MusicService service = running;
        if (service == null) {
            return;
        }
        service.publish();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        channel(this);
        session = new MediaSession(this, "EverythingMoe music");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                control("play");
            }

            @Override
            public void onPause() {
                control("pause");
            }

            @Override
            public void onStop() {
                control("stop");
            }

            @Override
            public void onSeekTo(long pos) {
                Engine.get(MusicService.this).seekTo(pos);
            }

            @Override
            public void onSkipToNext() {
                control("next");
            }

            @Override
            public void onSkipToPrevious() {
                control("previous");
            }
        });
        session.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_COMMAND.equals(action) && intent != null) {
            control(intent.getStringExtra(EXTRA_COMMAND));
        }
        publish();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = null;
        try {
            session.setActive(false);
            session.release();
        } catch (Throwable ignored) {
        }
        session = null;
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        Engine.get(this).stopAll();
        Player.kind = Player.NONE;
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    /** Every control the app offers, reachable from a notification button. */
    static void control(String command) {
        Engine engine = Engine.get(MoeApp.get());
        if (command == null) {
            return;
        }
        switch (command) {
            case "play":
                engine.resume();
                break;
            case "pause":
                engine.pauseForUser();
                break;
            case "toggle":
                if (engine.isPlaying()) {
                    engine.pauseForUser();
                } else {
                    engine.resume();
                }
                break;
            case "next":
                skip(true);
                break;
            case "previous":
                skip(false);
                break;
            case "stop":
                engine.stopAll();
                Player.kind = Player.NONE;
                break;
            default:
                break;
        }
        update(MoeApp.get());
    }

    private static void skip(boolean forward) {
        if (Player.queue.isEmpty()) {
            return;
        }
        MediaItem target = forward ? Player.next() : Player.previous();
        if (target == null) {
            return;
        }
        int at = Player.queue.indexOf(target);
        if (at >= 0) {
            Player.queueIndex = at;
        }
        Engine.get(MoeApp.get()).play(target, 0, false);
    }

    // ----------------------------------------------------------- notification

    static void channel(Context context) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Music",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Play, pause and skip from the shade");
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private void publish() {
        if (session == null) {
            return;
        }
        MediaItem item = Player.current;
        String title = item == null ? "Nothing playing" : item.title;
        String artist = item == null ? Brand.appName(this)
                : (item.artist.length() > 0 ? item.artist
                : (item.folderName().length() > 0 ? item.folderName() : Brand.appName(this)));
        if (art == null || art.isRecycled() || !title.equals(lastArtTitle)) {
            art = Marks.cover(title, 512);
            lastArtTitle = title;
        }
        MediaMetadata.Builder meta = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, item == null ? "" : item.album);
        long total = Math.max(Player.duration, 0);
        meta.putLong(MediaMetadata.METADATA_KEY_DURATION, total);

        meta.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(meta.build());
        int state = Player.playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        PlaybackState.Builder builder = new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_STOP)
                .setState(state, Math.max(Player.position, 0),
                        Player.playing ? Player.speed : 0f,
                        SystemClock.elapsedRealtime());
        session.setPlaybackState(builder.build());
        try {
            startForeground(NOTIFICATION_ID, build(title, artist, item, total));
        } catch (Throwable ignored) {
        }
    }

    private Notification build(String title, String artist, MediaItem item, long total) {
        Intent open = new Intent(this, MediaLibraryActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (item != null && item.video) {
            open = new Intent(this, VideoPlayerActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        }
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23
                        ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            builder = new Notification.Builder(this, CHANNEL);
        } else {
            builder = new Notification.Builder(this);
        }
        builder.setSmallIcon(R.drawable.ic_extension)
                .setContentTitle(title)
                .setContentText(artist)
                .setContentIntent(content)
                .setOngoing(Player.playing)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        if (art != null) {
            builder.setLargeIcon(art);
        }
        builder.addAction(action(android.R.drawable.ic_media_previous, "previous", "Previous"));
        if (Player.playing) {
            builder.addAction(action(android.R.drawable.ic_media_pause, "pause", "Pause"));
        } else {
            builder.addAction(action(android.R.drawable.ic_media_play, "play", "Play"));
        }
        builder.addAction(action(android.R.drawable.ic_media_next, "next", "Next"));
        builder.addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "stop", "Stop"));
        if (Build.VERSION.SDK_INT >= 21) {
            builder.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2));
        }
        return builder.build();
    }

    private Notification.Action action(int icon, String command, String label) {
        Intent intent = new Intent(this, MusicService.class);
        intent.setAction(ACTION_COMMAND);
        intent.putExtra(EXTRA_COMMAND, command);
        PendingIntent pending = PendingIntent.getService(this, command.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23
                        ? PendingIntent.FLAG_IMMUTABLE : 0));
        return new Notification.Action.Builder(icon, label, pending).build();
    }
}