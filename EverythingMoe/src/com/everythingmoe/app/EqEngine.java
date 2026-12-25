package com.everythingmoe.app;

/**
 * The app's own equalizer. It runs on the decoded frames inside the app: ten peaking
 * biquad filters at the band centres, a preamp and a left/right balance. Nothing is
 * attached to the phone's audio effects, so other apps and the system sound are never
 * touched and the curve works on every phone.
 */
final class EqEngine {

    private static final int BANDS = 10;
    private static final double Q = 1.4;

    private static final class Biquad {
        float b0 = 1f;
        float b1;
        float b2;
        float a1;
        float a2;
        float x1l;
        float x2l;
        float y1l;
        float y2l;
        float x1r;
        float x2r;
        float y1r;
        float y2r;

        float runLeft(float x) {
            float y = b0 * x + b1 * x1l + b2 * x2l - a1 * y1l - a2 * y2l;
            x2l = x1l;
            x1l = x;
            y2l = y1l;
            y1l = y;
            return y;
        }

        float runRight(float x) {
            float y = b0 * x + b1 * x1r + b2 * x2r - a1 * y1r - a2 * y2r;
            x2r = x1r;
            x1r = x;
            y2r = y1r;
            y1r = y;
            return y;
        }
    }

    private volatile Biquad[] filters = new Biquad[0];
    private volatile float preamp = 1f;
    private volatile float leftGain = 1f;
    private volatile float rightGain = 1f;
    private volatile boolean on;
    private volatile int sampleRate = 44100;

    /** Builds the curve for one sample rate. A null gain array means "off". */
    synchronized void configure(int rate, float[] gainsDb, float preampDb, int balance) {
        if (rate > 0) {
            sampleRate = rate;
        }
        if (gainsDb == null) {
            reset();
            return;
        }
        int count = Math.min(BANDS, gainsDb.length);
        Biquad[] next = new Biquad[count];
        boolean any = Math.abs(preampDb) > 0.05f;
        for (int i = 0; i < count; i++) {
            double gain = gainsDb[i];
            if (Math.abs(gain) > 0.05) {
                any = true;
            }
            next[i] = biquad(AudioFx.BAND_HZ[i], gain, sampleRate);
        }
        float tilt = Math.max(-1f, Math.min(1f, (balance - 50) / 50f));
        float left = tilt > 0 ? 1f - tilt : 1f;
        float right = tilt < 0 ? 1f + tilt : 1f;
        if (Math.abs(tilt) > 0.01f) {
            any = true;
        }
        filters = next;
        preamp = (float) Math.pow(10, preampDb / 20.0);
        leftGain = left;
        rightGain = right;
        on = any;
    }

    private static Biquad biquad(int hz, double gainDb, int rate) {
        double freq = Math.min(hz, rate * 0.45);
        double w0 = 2.0 * Math.PI * freq / rate;
        double cos = Math.cos(w0);
        double alpha = Math.sin(w0) / (2.0 * Q);
        double a = Math.pow(10, gainDb / 40.0);
        double a0 = 1.0 + alpha / a;
        Biquad f = new Biquad();
        f.b0 = (float) ((1.0 + alpha * a) / a0);
        f.b1 = (float) ((-2.0 * cos) / a0);
        f.b2 = (float) ((1.0 - alpha * a) / a0);
        f.a1 = (float) ((-2.0 * cos) / a0);
        f.a2 = (float) ((1.0 - alpha / a) / a0);
        return f;
    }

    /** True when the curve would change the sound; the caller may skip the loop. */
    boolean active() {
        return on;
    }

    /** Processes 16-bit stereo frames in place: 4 bytes per frame at {@code from}. */
    void process(byte[] samples, int from, int length) {
        if (!on || samples == null) {
            return;
        }
        Biquad[] chain = filters;
        float pre = preamp;
        float left = leftGain;
        float right = rightGain;
        int end = from + length;
        for (int i = from; i + 3 < end; i += 4) {
            float l = readSample(samples, i);
            float r = readSample(samples, i + 2);
            for (int b = 0; b < chain.length; b++) {
                Biquad f = chain[b];
                l = f.runLeft(l);
                r = f.runRight(r);
            }
            writeValue(samples, i, l * pre * left);
            writeValue(samples, i + 2, r * pre * right);
        }
    }

    synchronized void reset() {
        filters = new Biquad[0];
        preamp = 1f;
        leftGain = 1f;
        rightGain = 1f;
        on = false;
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
}
