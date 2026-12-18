package com.everythingmoe.app;

/**
 * One place that creates background worker threads. Every worker is a daemon so a
 * forgotten long-lived task can never keep the process alive after the UI is gone,
 * and every worker gets a readable name for bug reports and profiler traces.
 */
final class Bg {

    private static final java.util.concurrent.atomic.AtomicInteger NEXT =
            new java.util.concurrent.atomic.AtomicInteger(1);

    private Bg() {
    }

    static Thread thread(Runnable work) {
        return thread(work, "em-bg-" + NEXT.getAndIncrement());
    }

    static Thread thread(Runnable work, String name) {
        Thread thread = new Thread(work, name == null ? "em-bg" : name);
        thread.setDaemon(true);
        return thread;
    }

    /** Starts a one-shot background task without exposing a raw Thread at the call site. */
    static void start(Runnable work) {
        thread(work).start();
    }
}
