package com.everythingmoe.app;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One place that creates background worker threads. Every worker is a daemon so a
 * forgotten long-lived task can never keep the process alive after the UI is gone,
 * and every worker gets a readable name for bug reports and profiler traces.
 *
 * Work that runs often shares four bounded pools, so a burst of tasks waits in a
 * queue instead of starting dozens of threads that fight for the CPU:
 * IO for disk and network, IMAGE for bitmap decode and encode, SINGLE_IO for long
 * jobs that must not overlap, and COMPUTE for short CPU work.
 */
final class Bg {

    private static final AtomicInteger NEXT = new AtomicInteger(1);

    /** Disk and network work: list scans, downloads, icon fetches. */
    static final ExecutorService IO = pool(3, "em-io");
    /** Bitmap decode and encode work. */
    static final ExecutorService IMAGE = pool(4, "em-image");
    /** One ordered queue for a long job that must not overlap another. */
    static final ExecutorService SINGLE_IO = pool(1, "em-single");
    /** Short CPU work: parsing, sorting, checks. */
    static final ExecutorService COMPUTE =
            pool(Math.max(1, Runtime.getRuntime().availableProcessors() - 1), "em-cpu");

    private Bg() {
    }

    private static ExecutorService pool(int threads, final String name) {
        return Executors.newFixedThreadPool(threads, new ThreadFactory() {
            @Override
            public Thread newThread(Runnable work) {
                return thread(work, name + "-" + NEXT.getAndIncrement());
            }
        });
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

    static void io(Runnable work) {
        IO.execute(work);
    }

    static void image(Runnable work) {
        IMAGE.execute(work);
    }

    static void single(Runnable work) {
        SINGLE_IO.execute(work);
    }

    static void compute(Runnable work) {
        COMPUTE.execute(work);
    }
}
