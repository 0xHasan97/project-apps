package com.everythingmoe.app;

import android.os.Handler;
import android.os.Looper;

/** The sleep timer: every player screen shows the same countdown and honours the same stop. */
final class SleepTimer {

    interface Listener {
        void onSleepTimer();
    }

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static long endsAt;
    private static Listener listener;
    private static final Runnable stop = new Runnable() {
        @Override
        public void run() {
            if (endsAt == 0 || System.currentTimeMillis() < endsAt) {
                return;
            }
            endsAt = 0;
            Engine engine = Engine.get(MoeApp.get());
            engine.pauseQuietly();
            Player.playing = false;
            Player.tick();
            Playing.update(MoeApp.get());
            if (listener != null) {
                listener.onSleepTimer();
            }
        }
    };

    private SleepTimer() {
    }

    static long remaining() {
        return endsAt == 0 ? 0 : Math.max(0, endsAt - System.currentTimeMillis());
    }

    static boolean running() {
        return remaining() > 0;
    }

    static void start(long minutes) {
        endsAt = System.currentTimeMillis() + minutes * 60L * 1000L;
        main.removeCallbacks(stop);
        main.postDelayed(stop, minutes * 60L * 1000L + 50);
    }

    static void cancel() {
        endsAt = 0;
        main.removeCallbacks(stop);
    }

    static void setListener(Listener listener) {
        SleepTimer.listener = listener;
    }

    static String label() {
        long left = remaining();
        if (left <= 0) {
            return "";
        }
        long minutes = (left + 59999) / 60000;
        return "Sleep in " + minutes + " min";
    }

    /** The screen draws the countdown on the timer button while this is true. */
    static boolean shown() {
        return running();
    }
}