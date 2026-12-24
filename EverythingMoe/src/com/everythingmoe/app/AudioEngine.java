package com.everythingmoe.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.PlaybackParams;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.PresetReverb;
import android.media.audiofx.Virtualizer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The player for everything that is not a video on screen: music, a video heard with the
 * screen off, and the sound of a video that is showing.
 *
 * MediaPlayer would say when it is done, but it offers no way to attach audio effects to
 * what it plays. So the file is decoded here with the phone's own MediaCodec, and the
 * decoded frames are written to an AudioTrack the equalizer, the bass boost and the
 * reverb are attached to. The effects therefore act on the real output, at every frame,
 * and a seek is simply a jump to a new byte in the file.
 */
class AudioEngine {

    interface Listener {
        void onFinished();
        void onError(String message);
        void onProgress(long position, long duration);
    }

    private static final int SAMPLE_RATE = 44100;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioSpectrum spectrum = new AudioSpectrum();

    private MediaExtractor extractor;
    private MediaCodec codec;
    private AudioTrack track;
    private Thread worker;
    private android.os.ParcelFileDescriptor descriptor;

    private int session = 0;
    private Equalizer equalizer;
    private BassBoost bassBoost;
    private Virtualizer virtualizer;
    private PresetReverb reverb;
    private LoudnessEnhancer loudness;

    private volatile boolean running;
    private volatile boolean paused;
    private volatile boolean finished;
    private volatile long requestedSeek = -1;
    private volatile float speed = 1f;
    private volatile float volume = 1f;
    private long duration;
    private int channels = 2;
    private int outRate = SAMPLE_RATE;
    private long basePosition;
    private long baseAt;
    private long lastReport;
    private boolean gapless;
    private Listener listener;

    AudioEngine(Context context) {
        this.context = context.getApplicationContext();
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void setGapless(boolean gapless) {
        this.gapless = gapless;
    }

    boolean ready() {
        return running && !finished;
    }

    boolean isPlaying() {
        return running && !paused && !finished;
    }

    long duration() {
        return duration;
    }

    long position() {
        if (!running) {
            return basePosition;
        }
        synchronized (this) {
            long elapsed = paused || baseAt == 0 ? 0 : (System.currentTimeMillis() - baseAt);
            long at = basePosition + (long) (elapsed * speed);
            if (duration > 0 && at > duration) {
                at = duration;
            }
            return at;
        }
    }

    // --------------------------------------------------------------- opening

    void open(MediaItem item, long startAt) {
        stop();
        basePosition = Math.max(0, startAt);
        finished = false;
        paused = false;
        speed = 1f;
        final String path = pathOf(item);
        if (path == null) {
            fail("This file cannot be opened from here");
            return;
        }
        MediaExtractor probe = new MediaExtractor();
        try {
            setSource(probe, path);
            int audio = pickAudio(probe);
            if (audio < 0) {
                probe.release();
                fail("No sound track in this file");
                return;
            }
            MediaFormat format = probe.getTrackFormat(audio);
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                duration = format.getLong(MediaFormat.KEY_DURATION) / 1000L;
            }
            if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            }
        } catch (Exception e) {
            probe.release();
            fail("This file cannot be read");
            return;
        }
        probe.release();
        running = true;
        final long start = basePosition;
        worker = Bg.thread(new Runnable() {
            @Override
            public void run() {
                play(path, start);
            }
        }, "audio-engine");
        worker.start();
    }

    /**
     * The address the decoder is opened with. A file on the card is a path; a file the
     * reader picked in another app is a descriptor, which stays open for the whole track.
     */
    private String pathOf(MediaItem item) {
        if (item.path != null && item.path.length() > 0) {
            return item.path;
        }
        if (item.uri != null && "file".equals(item.uri.getScheme())) {
            return item.uri.getPath();
        }
        if (item.uri == null) {
            return null;
        }
        try {
            closeDescriptor();
            descriptor = context.getContentResolver().openFileDescriptor(item.uri, "r");
            return descriptor == null ? null : descriptor.getFileDescriptor() == null
                    ? null : "fd://" + descriptor.getFd();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void closeDescriptor() {
        if (descriptor != null) {
            try {
                descriptor.close();
            } catch (Throwable ignored) {
            }
            descriptor = null;
        }
    }

    static int pickAudio(MediaExtractor extractor) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) {
                return i;
            }
        }
        return -1;
    }

    /** The path, or the descriptor behind it when the file comes from another app. */
    private void setSource(MediaExtractor target, String path) throws java.io.IOException {
        if (path.startsWith("fd://")) {
            if (descriptor == null) {
                throw new java.io.IOException("The file was closed");
            }
            target.setDataSource(descriptor.getFileDescriptor());
        } else {
            target.setDataSource(path);
        }
    }

    // ------------------------------------------------------------ the thread

    private void play(String path, long startAt) {
        int bufferSize = AudioTrack.getMinBufferSize(outRate,
                AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        if (bufferSize <= 0) {
            bufferSize = 16384;
        }
        bufferSize = Math.max(bufferSize, Math.max(channels, 2) * 2 * SAMPLE_RATE / 5);
        final int size = bufferSize;
        // The track is built on the main thread so the effects, which attach to the
        // audio session of a live track, are created against a session that exists.
        main.post(new Runnable() {
            @Override
            public void run() {
                buildTrack(size);
            }
        });
        for (int i = 0; i < 100 && track == null && running; i++) {
            sleep(20);
        }
        if (track == null) {
            fail("The speaker is busy");
            return;
        }
        MediaCodec decoder = null;
        try {
            extractor = new MediaExtractor();
            setSource(extractor, path);
            int index = pickAudio(extractor);
            extractor.selectTrack(index);
            if (startAt > 0) {
                extractor.seekTo(startAt * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
            MediaFormat format = extractor.getTrackFormat(index);
            String mime = format.getString(MediaFormat.KEY_MIME);
            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(format, null, null, 0);
            decoder.start();
            codec = decoder;
            basePosition = startAt;
            baseAt = System.currentTimeMillis();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            ByteBuffer pcm = ByteBuffer.allocateDirect(96 * 1024).order(ByteOrder.nativeOrder());
            ByteBuffer frame = ByteBuffer.allocateDirect(192 * 1024);
            while (running && !outputDone) {
                if (requestedSeek >= 0) {
                    long target = requestedSeek;
                    requestedSeek = -1;
                    extractor.seekTo(target * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                    decoder.flush();
                    AudioTrack current = track;
                    if (current != null) {
                        current.pause();
                        current.flush();
                        if (!paused && running) {
                            current.play();
                        }
                    }
                    spectrum.reset();
                    synchronized (this) {
                        basePosition = target;
                        baseAt = System.currentTimeMillis();
                    }
                    inputDone = false;
                }
                if (!inputDone) {
                    int in = decoder.dequeueInputBuffer(2000);
                    if (in >= 0) {
                        ByteBuffer buffer = codec.getInputBuffer(in);
                        int read = extractor.readSampleData(buffer, 0);
                        if (read < 0) {
                            decoder.queueInputBuffer(in, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            decoder.queueInputBuffer(in, 0, read, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }
                int out = decoder.dequeueOutputBuffer(info, 5000);
                if (out >= 0) {
                    if (info.size > 0) {
                        ByteBuffer buffer = codec.getOutputBuffer(out);
                        frame.rewind();
                        if (buffer != null) {
                            int count = Math.min(info.size, frame.capacity());
                            buffer.position(info.offset);
                            buffer.limit(info.offset + info.size);
                            buffer.get(frame.array(), 0, count);
                        }
                        pcm.clear();
                        if (channels == 1) {
                            // A mono file is widened so the balance control moves both ears.
                            byte[] mono = frame.array();
                            for (int i = 0; i + 1 < info.size && pcm.remaining() >= 4; i += 2) {
                                pcm.put(mono[i]);
                                pcm.put(mono[i + 1]);
                                pcm.put(mono[i]);
                                pcm.put(mono[i + 1]);
                            }
                        } else {
                            int copy = Math.min(info.size, pcm.remaining());
                            pcm.put(frame.array(), 0, copy);
                        }
                        pcm.flip();
                        balance(pcm);
                        spectrum.analyze(pcm, outRate);
                        awaitPaused();
                        if (!running) {
                            break;
                        }
                        int written = write(pcm, size);
                        if (written < 0) {
                            break;
                        }
                        synchronized (this) {
                            if (baseAt == 0) {
                                baseAt = System.currentTimeMillis();
                                basePosition = info.presentationTimeUs / 1000L;
                            }
                        }
                        report(false);
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                    decoder.releaseOutputBuffer(out, false);
                } else if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat changed = decoder.getOutputFormat();
                    if (changed.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        outRate = changed.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    }
                    if (changed.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = changed.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    }
                    rebuildTrack(size);
                }
            }
            if (running) {
                release();
                finished = true;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (listener != null) {
                            listener.onFinished();
                        }
                    }
                });
            }
        } catch (Throwable e) {
            if (running) {
                fail("This file stopped playing: " + e.getMessage());
            }
        } finally {
            release();
        }
    }

    /** Writes decoded frames, waiting while the speaker catches up, honouring pause. */
    private int write(ByteBuffer pcm, int size) {
        while (pcm.hasRemaining()) {
            if (!running) {
                return -1;
            }
            awaitPaused();
            if (!running) {
                return -1;
            }
            AudioTrack target = track;
            if (target == null) {
                return -1;
            }
            int n = target.write(pcm, pcm.remaining(), AudioTrack.WRITE_BLOCKING);
            if (n < 0) {
                return -1;
            }
        }
        return 0;
    }

    /**
     * The balance slider leans on one ear. Each side is scaled on its own: towards the
     * left the right side drops away, towards the right the left one does, and at either
     * end the far side is silent.
     */
    private float lowLeft;
    private float lowRight;

    private void balance(ByteBuffer pcm) {
        AudioFx fx = AudioFx.load(context);
        float tilt = (fx.balance - 50) / 50f;
        boolean software = fx.enabled && equalizer == null;
        if (Math.abs(tilt) < 0.01f && !software) {
            return;
        }
        float left = tilt > 0 ? 1f - tilt : 1f;
        float right = tilt < 0 ? 1f + tilt : 1f;
        byte[] samples = pcm.array();
        int from = pcm.arrayOffset() + pcm.position();
        if (!software) {
            for (int i = from; i + 3 < from + pcm.remaining(); i += 4) {
                writeSample(samples, i, left);
                writeSample(samples, i + 2, right);
            }
            return;
        }
        // Software fallback: phones without a platform equalizer still get the saved
        // curve as a three-band shape (low, mid, high) plus preamp, tilt and balance.
        float pre = (float) Math.pow(10, fx.preamp / 20.0);
        float lowGain = (fx.bands[0] + fx.bands[1] + fx.bands[2]) / 30f;
        float highGain = (fx.bands[8] + fx.bands[9]) / 20f;
        if (!AudioRoute.external(context)) {
            lowGain = Math.min(lowGain, 0.15f);
        }
        for (int i = from; i + 3 < from + pcm.remaining(); i += 4) {
            float l = readSample(samples, i);
            float r = readSample(samples, i + 2);
            lowLeft += 0.12f * (l - lowLeft);
            lowRight += 0.12f * (r - lowRight);
            float outL = (lowLeft * (1f + lowGain * 2f) + (l - lowLeft) * (1f + highGain)) * pre * left;
            float outR = (lowRight * (1f + lowGain * 2f) + (r - lowRight) * (1f + highGain)) * pre * right;
            writeValue(samples, i, outL);
            writeValue(samples, i + 2, outR);
        }
    }

    private static float readSample(byte[] samples, int at) {
        short value = (short) ((samples[at] & 0xFF) | (samples[at + 1] << 8));
        return value / 32768f;
    }

    private static void writeValue(byte[] samples, int at, float sample) {
        float clamped = Math.max(-1f, Math.min(1f, sample));
        short value = (short) (clamped * 32767f);
        samples[at] = (byte) (value & 0xFF);
        samples[at + 1] = (byte) ((value >> 8) & 0xFF);
    }

    private static void writeSample(byte[] samples, int at, float scale) {
        short value = (short) ((samples[at] & 0xFF) | (samples[at + 1] << 8));
        value = (short) (value * scale);
        samples[at] = (byte) (value & 0xFF);
        samples[at + 1] = (byte) ((value >> 8) & 0xFF);
    }

    private void awaitPaused() {
        while (running && paused) {
            sleep(30);
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    private void report(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastReport < 250) {
            return;
        }
        lastReport = now;
        final long at = position();
        final long total = duration;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (listener != null) {
                    listener.onProgress(at, total);
                }
            }
        });
    }

    private void fail(final String message) {
        running = false;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (listener != null) {
                    listener.onError(message);
                }
            }
        });
    }

    // ---------------------------------------------------------------- track

    private void buildTrack(int size) {
        try {
            AudioAttributes attributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build();
            AudioFormat format = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(outRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build();
            track = new AudioTrack(attributes, format, size, AudioTrack.MODE_STREAM,
                    AudioManager.AUDIO_SESSION_ID_GENERATE);
            session = track.getAudioSessionId();
            track.setVolume(volume);
            applyEffects();
            track.play();
        } catch (Throwable e) {
            track = null;
        }
    }

    private void rebuildTrack(int size) {
        try {
            AudioTrack old = track;
            track = null;
            releaseEffects();
            if (old != null) {
                try {
                    old.release();
                } catch (Throwable ignored) {
                }
            }
            buildTrack(size);
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- effects

    /** Attaches the equalizer chain to this track's session and applies the saved settings. */
    private void applyEffects() {
        try {
            equalizer = new Equalizer(0, session);
            equalizer.setEnabled(true);
            bassBoost = new BassBoost(0, session);
            virtualizer = new Virtualizer(0, session);
            reverb = new PresetReverb(0, session);
            if (Build.VERSION.SDK_INT >= 19) {
                loudness = new LoudnessEnhancer(session);
            }
        } catch (Throwable ignored) {
            // A device without an effect visualizer just plays the sound plainly.
        }
        AudioFx.apply(equalizer, bassBoost, virtualizer, reverb, loudness);
    }

    private void releaseEffects() {
        releaseEffect(equalizer);
        releaseEffect(bassBoost);
        releaseEffect(virtualizer);
        releaseEffect(reverb);
        if (loudness != null) {
            try {
                loudness.release();
            } catch (Throwable ignored) {
            }
            loudness = null;
        }
        equalizer = null;
        bassBoost = null;
        virtualizer = null;
        reverb = null;
    }

    private static void releaseEffect(android.media.audiofx.AudioEffect effect) {
        if (effect != null) {
            try {
                effect.setEnabled(false);
                effect.release();
            } catch (Throwable ignored) {
            }
        }
    }

    /** Called when a slider moved: the live chain takes the new value at once. */
    void refreshEffects() {
        AudioFx.apply(equalizer, bassBoost, virtualizer, reverb, loudness);
    }

    // -------------------------------------------------------------- controls

    /** Copies the live frequency bars of whatever is playing into the caller's array. */
    void bands(float[] out) {
        spectrum.copyTo(out);
    }

    void pause() {
        spectrum.reset();
        synchronized (this) {
            basePosition = position();
            paused = true;
            baseAt = 0;
        }
        try {
            if (track != null) {
                track.pause();
            }
        } catch (Throwable ignored) {
        }
    }

    void resume() {
        if (!running) {
            return;
        }
        paused = false;
        synchronized (this) {
            baseAt = System.currentTimeMillis();
        }
        try {
            if (track != null) {
                track.play();
            }
        } catch (Throwable ignored) {
        }
    }

    void seekTo(long millis) {
        if (duration > 0 && millis > duration) {
            millis = duration;
        }
        if (!running) {
            basePosition = millis;
            return;
        }
        requestedSeek = Math.max(0, millis);
        if (paused) {
            basePosition = requestedSeek;
        }
    }

    void setVolume(float level) {
        volume = Math.max(0f, Math.min(1f, level));
        try {
            if (track != null) {
                track.setVolume(volume);
            }
        } catch (Throwable ignored) {
        }
    }

    void setSpeed(float rate) {
        speed = Math.max(0.25f, Math.min(4f, rate));
        try {
            if (track != null && Build.VERSION.SDK_INT >= 23) {
                PlaybackParams params = track.getPlaybackParams();
                params.setSpeed(speed);
                track.setPlaybackParams(params);
            }
        } catch (Throwable ignored) {
        }
    }

    void stop() {
        running = false;
        spectrum.reset();
        paused = false;
        Thread thread = worker;
        worker = null;
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(1200);
            } catch (InterruptedException ignored) {
            }
        }
        release();
        releaseEffects();
        basePosition = 0;
        baseAt = 0;
        duration = 0;
        finished = false;
    }

    private void release() {
        MediaCodec decoder = codec;
        codec = null;
        if (decoder != null) {
            try {
                decoder.stop();
            } catch (Throwable ignored) {
            }
            try {
                decoder.release();
            } catch (Throwable ignored) {
            }
        }
        MediaExtractor source = extractor;
        extractor = null;
        if (source != null) {
            try {
                source.release();
            } catch (Throwable ignored) {
            }
        }
        closeDescriptor();
        AudioTrack playing = track;
        track = null;
        if (playing != null) {
            try {
                playing.stop();
            } catch (Throwable ignored) {
            }
            try {
                playing.release();
            } catch (Throwable ignored) {
            }
        }
    }
}