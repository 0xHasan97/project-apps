package com.everythingmoe.app;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.Locale;

/**
 * The picture of a video, decoded by a chosen codec and drawn straight onto the screen.
 * The sound is left to the audio engine, which owns the clock, so the two stay in step.
 * This is what the HW+ and SW decoder choices use; HW itself is the platform player.
 */
final class SurfaceCodec {

    interface Listener {
        void onSize(int width, int height, int rotation);
        void onEnded();
        void onFailed(String why);
        void onFirstFrame();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();

    private MediaExtractor extractor;
    private MediaCodec codec;
    private Surface surface;
    private Thread thread;
    private Listener listener;
    private AudioEngine audio;
    private String path;
    private boolean software;

    private volatile boolean running;
    private volatile boolean paused;
    private volatile boolean ended;
    private volatile long seekAtMs = -1;
    private volatile long lastPtsMs;
    private volatile long durationMs;
    private volatile int width;
    private volatile int height;
    private volatile int rotation;
    private volatile String failure;

    /** True when this file has a picture a codec of the wanted kind can decode. */
    static boolean supported(String path, boolean software) {
        if (path == null || path.length() == 0) {
            return false;
        }
        MediaExtractor probe = new MediaExtractor();
        try {
            probe.setDataSource(path);
            int track = videoTrack(probe);
            if (track < 0) {
                return false;
            }
            String mime = mimeOf(probe, track);
            return mime != null && codecName(mime, software) != null;
        } catch (Throwable e) {
            return false;
        } finally {
            try {
                probe.release();
            } catch (Throwable ignored) {
            }
        }
    }

    /** The name of the codec that would be used, for the decoder panel to show. */
    static String describe(String path, boolean software) {
        if (path == null || path.length() == 0) {
            return null;
        }
        MediaExtractor probe = new MediaExtractor();
        try {
            probe.setDataSource(path);
            int track = videoTrack(probe);
            if (track < 0) {
                return null;
            }
            String mime = mimeOf(probe, track);
            if (mime == null) {
                return null;
            }
            String name = codecName(mime, software);
            return name == null ? null : name + " \u00b7 " + mime;
        } catch (Throwable e) {
            return null;
        } finally {
            try {
                probe.release();
            } catch (Throwable ignored) {
            }
        }
    }

    void start(String file, Surface picture, boolean softwareOnly, long startAtMs,
               AudioEngine clock, Listener listener) {
        this.path = file;
        this.surface = picture;
        this.software = softwareOnly;
        this.listener = listener;
        this.audio = clock;
        this.seekAtMs = Math.max(0, startAtMs);
        this.running = true;
        this.paused = false;
        this.ended = false;
        this.failure = null;
        this.lastPtsMs = Math.max(0, startAtMs);
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                decode();
            }
        }, "picture");
        thread.setPriority(Thread.NORM_PRIORITY + 1);
        thread.start();
    }

    void pause(boolean value) {
        paused = value;
    }

    void seekTo(long millis) {
        lastPtsMs = Math.max(0, millis);
        seekAtMs = Math.max(0, millis);
    }

    long positionMs() {
        if (audio != null && audio.isPlaying()) {
            return audio.position();
        }
        return lastPtsMs;
    }

    long durationMs() {
        return durationMs;
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    int rotation() {
        return rotation;
    }

    void release() {
        running = false;
        Thread waiting = thread;
        thread = null;
        if (waiting != null && waiting != Thread.currentThread()) {
            try {
                waiting.join(900);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        synchronized (lock) {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Throwable ignored) {
                }
                try {
                    codec.release();
                } catch (Throwable ignored) {
                }
                codec = null;
            }
            if (extractor != null) {
                try {
                    extractor.release();
                } catch (Throwable ignored) {
                }
                extractor = null;
            }
        }
    }

    // ------------------------------------------------------------- the loop

    private void decode() {
        MediaCodec decoder = null;
        MediaExtractor reader = null;
        long clockBaseUs = 0;
        long nanoBase = 0;
        try {
            reader = new MediaExtractor();
            reader.setDataSource(path);
            int track = videoTrack(reader);
            if (track < 0) {
                fail("This file has no picture for a codec decoder");
                return;
            }
            reader.selectTrack(track);
            MediaFormat format = reader.getTrackFormat(track);
            String mime = format.getString(MediaFormat.KEY_MIME);
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L;
            }
            if (format.containsKey("rotation-degrees")) {
                rotation = format.getInteger("rotation-degrees");
            }
            width = format.getInteger(MediaFormat.KEY_WIDTH);
            height = format.getInteger(MediaFormat.KEY_HEIGHT);
            reportSize();

            String name = codecName(mime, software);
            if (name == null) {
                fail("This phone has no " + (software ? "software" : "hardware")
                        + " decoder for " + mime);
                return;
            }
            decoder = MediaCodec.createByCodecName(name);
            decoder.configure(format, surface, null, 0);
            decoder.start();
            synchronized (lock) {
                extractor = reader;
                codec = decoder;
            }

            long seekUs = seekAtMs * 1000L;
            seekAtMs = -1;
            if (seekUs > 0) {
                reader.seekTo(seekUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
            clockBaseUs = seekUs;
            nanoBase = System.nanoTime();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean firstFrame = true;

            while (running) {
                if (paused) {
                    clockBaseUs = clockNow(clockBaseUs, nanoBase);
                    nanoBase = System.nanoTime();
                    sleep(15);
                    continue;
                }
                long jump = seekAtMs;
                if (jump >= 0) {
                    seekAtMs = -1;
                    clockBaseUs = jump * 1000L;
                    nanoBase = System.nanoTime();
                    reader.seekTo(jump * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                    decoder.flush();
                    inputDone = false;
                }

                if (!inputDone) {
                    int in = decoder.dequeueInputBuffer(4000);
                    if (in >= 0) {
                        ByteBuffer buffer = decoder.getInputBuffer(in);
                        int size = buffer == null ? -1 : reader.readSampleData(buffer, 0);
                        if (size < 0) {
                            decoder.queueInputBuffer(in, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(in, 0, size, reader.getSampleTime(), 0);
                            reader.advance();
                        }
                    }
                }

                int out = decoder.dequeueOutputBuffer(info, 6000);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat changed = decoder.getOutputFormat();
                    if (changed.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = changed.getInteger(MediaFormat.KEY_WIDTH);
                        height = changed.getInteger(MediaFormat.KEY_HEIGHT);
                    }
                    reportSize();
                    continue;
                }
                if (out < 0) {
                    continue;
                }
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (end) {
                    decoder.releaseOutputBuffer(out, false);
                    ended = true;
                    break;
                }
                long pts = info.presentationTimeUs;
                long now = clockNow(clockBaseUs, nanoBase);
                if (pts > now + 12000) {
                    long wait = Math.min(30, (pts - now) / 1000);
                    if (wait > 0) {
                        sleep(wait);
                    }
                    now = clockNow(clockBaseUs, nanoBase);
                }
                // Frames the sound has already passed are still drawn, so a slow
                // stretch of decoding shows the picture instead of freezing it.
                decoder.releaseOutputBuffer(out, true);
                if (pts > lastPtsMs * 1000L) {
                    lastPtsMs = pts / 1000L;
                }
                if (firstFrame) {
                    firstFrame = false;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (listener != null) {
                                listener.onFirstFrame();
                            }
                        }
                    });
                }
            }
            if (ended && running) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (listener != null) {
                            listener.onEnded();
                        }
                    }
                });
            }
        } catch (Throwable e) {
            fail(friendly(e));
        } finally {
            running = false;
            synchronized (lock) {
                if (codec != null) {
                    try {
                        codec.stop();
                    } catch (Throwable ignored) {
                    }
                    try {
                        codec.release();
                    } catch (Throwable ignored) {
                    }
                    codec = null;
                }
                if (extractor != null) {
                    try {
                        extractor.release();
                    } catch (Throwable ignored) {
                    }
                    extractor = null;
                }
            }
        }
    }

    /**
     * The picture keeps its own clock, started where the file was opened. The sound is
     * asked to start at the same place; following the audio clock instead lets one slow
     * seek drag the whole stream forward and drain the file in a second.
     */
    private long clockNow(long baseUs, long nanoBase) {
        long scaled = (System.nanoTime() - nanoBase) / 1000L;
        if (Player.speed > 0f && Player.speed != 1f) {
            scaled = (long) (scaled * Player.speed);
        }
        return baseUs + scaled;
    }

    private void reportSize() {
        if (width <= 0 || height <= 0) {
            return;
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                if (listener != null) {
                    listener.onSize(width, height, rotation);
                }
            }
        });
    }

    private void fail(final String why) {
        failure = why;
        if (!running) {
            return;
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                if (listener != null) {
                    listener.onFailed(why);
                }
            }
        });
    }

    private static String friendly(Throwable e) {
        String message = e.getMessage();
        return message == null || message.length() == 0 ? e.getClass().getSimpleName() : message;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // --------------------------------------------------------------- finding

    private static int videoTrack(MediaExtractor extractor) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = mimeOf(extractor, i);
            if (mime != null && mime.startsWith("video/")) {
                return i;
            }
        }
        return -1;
    }

    private static String mimeOf(MediaExtractor extractor, int track) {
        try {
            return extractor.getTrackFormat(track).getString(MediaFormat.KEY_MIME);
        } catch (Throwable e) {
            return null;
        }
    }

    /** The best codec of the wanted kind for this file, or null when there is none. */
    private static String codecName(String mime, boolean software) {
        if (mime == null) {
            return null;
        }
        try {
            MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            String fallback = null;
            for (MediaCodecInfo info : list.getCodecInfos()) {
                if (info.isEncoder()) {
                    continue;
                }
                boolean handles = false;
                String[] types = info.getSupportedTypes();
                for (int i = 0; i < types.length; i++) {
                    if (types[i].equalsIgnoreCase(mime)) {
                        handles = true;
                        break;
                    }
                }
                if (!handles) {
                    continue;
                }
                if (isSoftware(info) == software) {
                    return info.getName();
                }
                if (fallback == null) {
                    fallback = info.getName();
                }
            }
            // Nothing of the wanted kind: the platform player is a better answer than
            // nothing, so leave the choice to the caller.
            return fallback != null && !software ? fallback : (software ? null : fallback);
        } catch (Throwable e) {
            return null;
        }
    }

    private static boolean isSoftware(MediaCodecInfo info) {
        if (Build.VERSION.SDK_INT >= 29) {
            return info.isSoftwareOnly();
        }
        String name = info.getName() == null ? "" : info.getName().toLowerCase(Locale.US);
        return name.startsWith("omx.google.") || name.startsWith("c2.android.");
    }
}