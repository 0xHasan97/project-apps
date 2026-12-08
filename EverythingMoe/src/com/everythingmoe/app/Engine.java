package com.everythingmoe.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

/**
 * Owns the one audio engine the app has. Music, a video heard with the screen off and the
 * sound of a video that is showing all go through here, so the equalizer settings and the
 * speed carry across, and only one file is ever loading the decoder.
 */
final class Engine extends AudioEngine implements AudioEngine.Listener {

    interface Screen {
        void onAudioFinished();
        void onAudioError(String message);
        void onAudioProgress(long position, long duration);
    }

    private static Engine instance;
    private static boolean headsetWatched;
    private static boolean wasPluggedIn;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (Player.kind != Player.NONE && Player.playing) {
                Player.tick();
                main.postDelayed(this, 500);
            }
        }
    };
    private Screen screen;
    private String loadedKey = "";
    /** Set while a codec decoder owns the picture and the order of the queue. */
    boolean pictureOwnsQueue;

    private Engine(Context context) {
        super(context);
        app = context.getApplicationContext();
        setListener(this);
    }

    static synchronized Engine get(Context context) {
        if (instance == null) {
            instance = new Engine(context);
        }
        return instance;
    }

    void attach(Screen screen) {
        this.screen = screen;
    }

    void detach(Screen screen) {
        if (this.screen == screen) {
            this.screen = null;
        }
    }

    static boolean playingKey(Context context, String key) {
        return instance != null && key != null && key.equals(instance.loadedKey)
                && instance.isPlaying();
    }

    // ---------------------------------------------------------------- playing

    void play(MediaItem item, long startAt, boolean asVideo) {
        if (item == null) {
            return;
        }
        MediaItem previous = Player.current;
        if (Player.same(item) && ready()) {
            resume();
            return;
        }
        if (previous != null && !Player.same(item)) {
            MediaItem.saveProgress(app, previous, Player.position, Player.duration);
        }
        Player.current = item;
        Player.audioOnly = false;
        Player.kind = hasSound(item) ? (asVideo ? Player.VIDEO : Player.MUSIC) : Player.NONE;
        Player.playing = true;
        Player.position = Math.max(0, startAt);
        Player.duration = item.duration;
        if (!asVideo) {
            Player.subtitleKey = "";
        }
        loadedKey = item.key();
        open(item, Math.max(0, startAt));
        setSpeed(Player.speed);
        Player.notifyTrack();
        Playing.start(app);
        watchHeadset(true);
        main.removeCallbacks(ticker);
        main.post(ticker);
    }

    /** The video keeps the screen; its sound comes from here, started where the picture is. */
    void playForVideo(MediaItem item, long atMillis) {
        MediaItem previous = Player.current;
        if (previous != null && !Player.same(item)) {
            MediaItem.saveProgress(app, previous, Player.position, Player.duration);
        }
        Player.current = item;
        Player.kind = Player.VIDEO;
        Player.playing = true;
        Player.position = Math.max(0, atMillis);
        Player.duration = item.duration;
        loadedKey = item.key();
        open(item, Math.max(0, atMillis));
        setSpeed(Player.speed);
        main.removeCallbacks(ticker);
        main.post(ticker);
    }

    static boolean hasSound(MediaItem item) {
        // Every file this app opens for sound is checked when it opens; the check here
        // only decides whether the engine is worth starting at all.
        return item != null && !item.missing;
    }

    void toggle() {
        if (Player.current == null) {
            return;
        }
        if (isPlaying()) {
            pauseForUser();
        } else if (ready()) {
            resume();
        } else {
            play(Player.current, Player.position, Player.kind == Player.VIDEO);
        }
    }

    /** The reader pressed pause: not the same as the headphones being pulled out. */
    void pauseForUser() {
        Player.pausedByUnplug = false;
        if (isPlaying()) {
            pause();
            setPlaying(false);
        }
    }

    /** Pause without telling the screen it was the reader's choice. */
    void pauseQuietly() {
        if (isPlaying()) {
            pause();
            setPlaying(false);
        }
    }

    void resume() {
        if (Player.current == null) {
            return;
        }
        if (ready()) {
            super.resume();
            setPlaying(true);
            return;
        }
        // The file ended or was stopped: playing it again starts from the top.
        play(Player.current, 0, Player.kind == Player.VIDEO && !Player.audioOnly);
    }

    void pause() {
        if (isPlaying()) {
            pauseForUser();
        }
    }
    private void setPlaying(boolean playing) {
        Player.playing = playing;
        Player.position = position();
        Player.duration = duration();
        if (playing) {
            Playing.start(app);
            main.removeCallbacks(ticker);
            main.post(ticker);
        } else {
            remember();
            main.removeCallbacks(ticker);
        }
        Player.tick();
    }

    void seekTo(long millis) {
        super.seekTo(millis);
        Player.position = millis;
        Player.tick();
    }

    void setSpeed(float rate) {
        super.setSpeed(rate);
        Player.speed = rate;
    }

    void stopAll() {
        remember();
        stop();
        loadedKey = "";
        Player.playing = false;
        Player.position = 0;
        main.removeCallbacks(ticker);
        watchHeadset(false);
        Playing.stop(app);
    }

    private void remember() {
        if (Player.current != null) {
            MediaItem.saveProgress(app, Player.current, position(), duration());
        }
    }

    // ---------------------------------------------------------------- callbacks

    @Override
    public void onFinished() {
        Player.playing = false;
        main.removeCallbacks(ticker);
        if (pictureOwnsQueue) {
            // A codec decoder is drawing the picture and it alone decides what follows.
            Player.position = Player.duration;
            Player.tick();
            return;
        }
        MediaItem item = Player.current;
        if (item != null) {
            if (Player.repeat == Player.REPEAT_ONE) {
                play(item, 0, Player.kind == Player.VIDEO && !Player.audioOnly);
                return;
            }
            MediaItem.saveProgress(app, item, Player.duration, Player.duration);
            MediaItem next = Player.next();
            if (next != null) {
                Player.queueIndex = Player.queue.indexOf(next);
                play(next, 0, false);
                return;
            }
        }
        Player.position = Player.duration;
        Player.tick();
        if (screen != null) {
            screen.onAudioFinished();
        }
        Playing.update(app);
    }

    @Override
    public void onError(String message) {
        Player.playing = false;
        main.removeCallbacks(ticker);
        if (screen != null) {
            screen.onAudioError(message);
        }
        Playing.update(app);
    }

    @Override
    public void onProgress(long at, long total) {
        Player.position = at;
        if (total > 0) {
            Player.duration = total;
        }
        Player.tick();
        if (screen != null) {
            screen.onAudioProgress(at, total);
        }
    }

    // ------------------------------------------------------------- headphones

    /**
     * Pulling the headphones out stops the music, the way every player does it. An
     * unplugged headset also lowers the phone's volume before the speakers open, so a
     * file does not suddenly play across the room.
     */
    private void watchHeadset(boolean on) {
        if (on && !headsetWatched) {
            headsetWatched = true;
            try {
                final AudioManager audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
                wasPluggedIn = !audio.isWiredHeadsetOn();
                app.registerReceiver(new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        int state = intent.getIntExtra("state", -1);
                        boolean plugged = state == 1;
                        if (wasPluggedIn && !plugged) {
                            if (isPlaying()) {
                                pause();
                                Player.pausedByUnplug = true;
                                setPlaying(false);
                            }
                        }
                        if (plugged) {
                            Player.pausedByUnplug = false;
                        }
                        wasPluggedIn = plugged;
                    }
                }, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
            } catch (Throwable ignored) {
            }
        }
    }
}