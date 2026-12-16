package com.everythingmoe.app;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Turns the decoded PCM that is already on its way to the speaker into a handful of
 * tidy frequency bands for the live equalizer. Nothing is recorded and no microphone
 * is opened: these are the very samples this app is playing, so the bars stay in step
 * with the sound even after a seek or a change of speed.
 */
final class AudioSpectrum {

    static final int BANDS = 24;

    private static final int FFT_SIZE = 1024;
    private static final float MIN_HZ = 45f;
    private static final float MAX_HZ = 16000f;

    private final float[] window = new float[FFT_SIZE];
    private final float[] real = new float[FFT_SIZE];
    private final float[] imag = new float[FFT_SIZE];
    private final float[] bands = new float[BANDS];
    private final float[] binMag = new float[FFT_SIZE / 2 + 1];
    private final float[] lows = new float[BANDS];
    private final float[] highs = new float[BANDS];
    private final float windowSum;

    AudioSpectrum() {
        float sum = 0f;
        for (int i = 0; i < FFT_SIZE; i++) {
            // A Hann window keeps neighbouring frequency bins from bleeding into each
            // other at the start and end of the short slice we look at.
            window[i] = (float) (0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (FFT_SIZE - 1)));
            sum += window[i];
        }
        windowSum = Math.max(1f, sum);
    }

    /** Drops the meter to the floor, for a stop or a pause. */
    synchronized void reset() {
        Arrays.fill(bands, 0f);
    }

    /**
     * Reads one decoded chunk. @param pcm holds interleaved stereo signed 16-bit
     * little-endian frames and is left completely untouched for the track writer.
     */
    synchronized void analyze(ByteBuffer pcm, int sampleRate) {
        if (pcm == null) {
            return;
        }
        try {
            int rate = sampleRate > 0 ? sampleRate : 44100;
            byte[] data = pcm.array();
            int offset = pcm.arrayOffset() + pcm.position();
            int frames = pcm.remaining() / 4;
            if (frames <= 0) {
                return;
            }
            int take = Math.min(frames, FFT_SIZE);
            int startFrame = frames - take;
            float energy = 0f;
            for (int i = 0; i < FFT_SIZE; i++) {
                if (i < take) {
                    int at = offset + (startFrame + i) * 4;
                    short left = (short) ((data[at] & 0xFF) | (data[at + 1] << 8));
                    short right = (short) ((data[at + 2] & 0xFF) | (data[at + 3] << 8));
                    float mono = (left + right) / 65536f;
                    energy += mono * mono;
                    real[i] = mono * window[i];
                } else {
                    real[i] = 0f;
                }
                imag[i] = 0f;
            }
            // Silence gets a real floor instead of FFT rounding noise.
            if (energy / take < 0.0000008f) {
                for (int i = 0; i < BANDS; i++) {
                    bands[i] *= 0.45f;
                    if (bands[i] < 0.008f) {
                        bands[i] = 0f;
                    }
                }
                return;
            }
            fft(real, imag);
            for (int k = 0; k <= FFT_SIZE / 2; k++) {
                binMag[k] = (float) Math.sqrt(real[k] * real[k] + imag[k] * imag[k]);
            }
            float top = Math.min(MAX_HZ, rate * 0.45f);
            float ratio = (float) Math.pow(top / MIN_HZ, 1.0 / BANDS);
            for (int b = 0; b < BANDS; b++) {
                float lo = (float) (MIN_HZ * Math.pow(ratio, b));
                float hi = (float) (MIN_HZ * Math.pow(ratio, b + 1));
                int k0 = Math.max(1, Math.min(FFT_SIZE / 2 - 1,
                        (int) Math.floor(lo * FFT_SIZE / rate)));
                int k1 = Math.max(k0, Math.min(FFT_SIZE / 2 - 1,
                        (int) Math.ceil(hi * FFT_SIZE / rate)));
                float mag = 0f;
                for (int k = k0; k <= k1; k++) {
                    if (binMag[k] > mag) {
                        mag = binMag[k];
                    }
                }
                float amplitude = 2f * mag / windowSum;
                float db = 20f * (float) Math.log10(amplitude + 0.000001f);
                // A gentle lift for the treble keeps the right-hand bars alive without
                // drowning out the bass, which naturally has more energy.
                db += b * 0.42f;
                float target = (db + 58f) / 52f;
                if (target < 0f) {
                    target = 0f;
                } else if (target > 1f) {
                    target = 1f;
                }
                float was = bands[b];
                float next = target > was
                        ? was + (target - was) * 0.62f
                        : was + (target - was) * 0.15f;
                if (next < 0.01f) {
                    next = 0f;
                }
                bands[b] = next;
            }
        } catch (Throwable ignored) {
            // A meter is decoration: never let it stop the music.
        }
    }

    /** Copies the current bars to the caller's array. */
    synchronized void copyTo(float[] out) {
        if (out == null) {
            return;
        }
        int n = Math.min(out.length, bands.length);
        System.arraycopy(bands, 0, out, 0, n);
        for (int i = n; i < out.length; i++) {
            out[i] = 0f;
        }
    }

    /** In-place radix-2 Cooley-Tukey FFT, size a power of two. */
    private static void fft(float[] re, float[] im) {
        int n = re.length;
        int j = 0;
        for (int i = 1; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) {
                j ^= bit;
            }
            j ^= bit;
            if (i < j) {
                float tr = re[i]; re[i] = re[j]; re[j] = tr;
                float ti = im[i]; im[i] = im[j]; im[j] = ti;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double angle = -2.0 * Math.PI / len;
            float wRe = (float) Math.cos(angle);
            float wIm = (float) Math.sin(angle);
            for (int i = 0; i < n; i += len) {
                float curRe = 1f;
                float curIm = 0f;
                int half = len >> 1;
                for (int k = 0; k < half; k++) {
                    int u = i + k;
                    int v = u + half;
                    float vr = re[v] * curRe - im[v] * curIm;
                    float vi = re[v] * curIm + im[v] * curRe;
                    re[v] = re[u] - vr;
                    im[v] = im[u] - vi;
                    re[u] += vr;
                    im[u] += vi;
                    float nextRe = curRe * wRe - curIm * wIm;
                    curIm = curRe * wIm + curIm * wRe;
                    curRe = nextRe;
                }
            }
        }
    }
}
