package com.everythingmoe.app;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * One slow list scan, run off the UI thread and delivered on the main thread only if
 * nothing newer was asked for in the meantime. A screen paints its old rows first and
 * swaps the fresh data in when the scan lands, so no screen blocks while it lists files.
 */
final class Scan<T> {

    interface Job<T> {
        T run();
    }

    interface Result<T> {
        void onResult(T result);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final AtomicInteger generation = new AtomicInteger();

    /** Starts a scan on the shared ordered queue; any pending earlier scan is dropped. */
    void start(final Job<T> job, final Result<T> done) {
        final int ticket = generation.incrementAndGet();
        Bg.single(new Runnable() {
            @Override
            public void run() {
                final T result;
                try {
                    result = job.run();
                } catch (Throwable error) {
                    return;
                }
                if (ticket != generation.get()) {
                    return;
                }
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (ticket != generation.get()) {
                            return;
                        }
                        done.onResult(result);
                    }
                });
            }
        });
    }

    /** Drops a pending result, for a screen that is going away. */
    void cancel() {
        generation.incrementAndGet();
    }
}
