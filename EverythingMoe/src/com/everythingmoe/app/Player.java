package com.everythingmoe.app;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What the app is playing: the file, how far in it is, the list it came from, and the
 * settings that belong to this one file. Every screen shows the same state because it
 * is kept in one place, and the service publishes it for the lock screen and the shade.
 */
final class Player {

    static final int NONE = 0;
    static final int MUSIC = 1;
    static final int VIDEO = 2;

    static final int REPEAT_OFF = 0;
    static final int REPEAT_ALL = 1;
    static final int REPEAT_ONE = 2;

    interface Listener {
        /** A new file took over: a screen showing the old one should reload. */
        void onTrackChanged(MediaItem item);
    }

    static MediaItem current;
    static int kind = NONE;
    static boolean playing;
    static long position;
    static long duration;
    static int queueIndex = -1;
    static final List<MediaItem> queue = new ArrayList<MediaItem>();
    static boolean shuffle;
    static int repeat = REPEAT_OFF;
    static float speed = 1f;
    static float volume = 1f;
    /** The sound of the video on screen, played by the audio engine instead. */
    static boolean audioOnly;
    /** Subtitle files the reader picked for one video; all of them show together. */
    static final List<String> subtitleKeys = new ArrayList<String>();
    /** Key of the video those subtitle files belong to. */
    static String subtitleOwner = "";
    static boolean pausedByUnplug;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final List<Listener> listeners = new ArrayList<Listener>();
    private static final List<Runnable> tickers = new ArrayList<Runnable>();

    private Player() {
    }

    static void addListener(Listener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    static void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    static void notifyTrack() {
        final MediaItem item = current;
        main.post(new Runnable() {
            @Override
            public void run() {
                for (Listener listener : new ArrayList<Listener>(listeners)) {
                    listener.onTrackChanged(item);
                }
            }
        });
    }

    /** Screens that show a moving clock ask to be called a few times a second. */
    static void addTicker(Runnable ticker) {
        if (!tickers.contains(ticker)) {
            tickers.add(ticker);
        }
    }

    static void removeTicker(Runnable ticker) {
        tickers.remove(ticker);
    }

    static void tick() {
        for (Runnable ticker : new ArrayList<Runnable>(tickers)) {
            ticker.run();
        }
    }

    static boolean hasQueue() {
        return !queue.isEmpty();
    }

    static void setQueue(List<MediaItem> items, int index) {
        queue.clear();
        queue.addAll(items);
        queueIndex = index;
    }

    static MediaItem next() {
        if (queue.isEmpty()) {
            return null;
        }
        int next = queueIndex + 1;
        if (next >= queue.size()) {
            if (repeat == REPEAT_ALL) {
                next = 0;
            } else {
                return null;
            }
        }
        return queue.get(next);
    }

    static MediaItem previous() {
        if (queue.isEmpty()) {
            return null;
        }
        int at = queueIndex - 1;
        if (at < 0) {
            at = repeat == REPEAT_ALL ? queue.size() - 1 : 0;
        }
        return queue.get(at);
    }

    /** Reshuffles the rest of the queue, keeping the file on screen where it is. */
    static void shuffleQueue() {
        if (queue.isEmpty() || queueIndex < 0) {
            return;
        }
        List<MediaItem> rest = new ArrayList<MediaItem>(queue.subList(queueIndex + 1, queue.size()));
        Collections.shuffle(rest);
        queue.subList(queueIndex + 1, queue.size()).clear();
        queue.addAll(rest);
    }

    /** True when the file on screen is the one that was remembered. */
    static boolean same(MediaItem item) {
        return item != null && current != null && item.key().equals(current.key());
    }

    static String repeatLabel() {
        switch (repeat) {
            case REPEAT_ALL: return "Repeat all";
            case REPEAT_ONE: return "Repeat one";
            default: return "Repeat off";
        }
    }

    /** Empties the state when the file it pointed at was deleted. */
    static void clearIfGone(String key) {
        if (current != null && current.key().equals(key)) {
            current = null;
            kind = NONE;
            playing = false;
            position = 0;
            duration = 0;
        }
        for (int i = queue.size() - 1; i >= 0; i--) {
            if (queue.get(i).key().equals(key)) {
                queue.remove(i);
                if (i <= queueIndex) {
                    queueIndex--;
                }
            }
        }
    }

    static void reset() {
        current = null;
        kind = NONE;
        playing = false;
        position = 0;
        duration = 0;
        queueIndex = -1;
        queue.clear();
        shuffle = false;
        repeat = REPEAT_OFF;
        speed = 1f;
        audioOnly = false;
    }

    /** A shuffled copy of the list, keeping the file that is playing at the front. */
    static List<MediaItem> shuffled(List<MediaItem> items, MediaItem first) {
        List<MediaItem> copy = new ArrayList<MediaItem>(items);
        Collections.shuffle(copy);
        if (first != null) {
            for (int i = 0; i < copy.size(); i++) {
                if (copy.get(i).key().equals(first.key())) {
                    copy.add(0, copy.remove(i));
                    break;
                }
            }
        }
        return copy;
    }
}
