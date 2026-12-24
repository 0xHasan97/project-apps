package com.everythingmoe.app;

import android.content.Context;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.PresetReverb;
import android.media.audiofx.Virtualizer;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The equalizer, stored as numbers and applied to whichever audio session is playing.
 * Presets are the ones every phone ships with, in the order the system equalizer lists
 * them, plus the three this app adds.
 */
final class AudioFx {

    private static final String PREFS = "audioFx";

    /** Band centres in hertz, the order the sliders are drawn in. */
    static final int[] BAND_HZ = {31, 60, 120, 250, 500, 1000, 2000, 4000, 8000, 16000};

    static final String[] PRESETS = {
            "Normal", "Classical", "Dance", "Flat", "Folk", "Heavy Metal", "Hip-Hop",
            "Jazz", "Pop", "Rock", "Acoustic", "Bass Boost", "Vocal Booster", "Custom"
    };

    /** The ten-band curve each preset sets, in decibels. */
    private static final float[][] CURVES = {
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            {4.5f, 3.5f, 3f, 3f, -1.5f, -1.5f, 0, 2f, 3f, 4f},
            {5.5f, 4.5f, 1f, 0, 0, -3f, -4f, -4f, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            {-1.5f, -1f, 0, 2f, 4f, 4f, 2f, 0.5f, 1.5f, -1f},
            {5f, 4f, 1f, -2f, -2.5f, -0.5f, 2.5f, 4f, 5f, 5f},
            {5f, 4.5f, 1.5f, 3f, -1f, -1f, 1.5f, -1f, 2f, 3f},
            {4f, 3f, 1.5f, 2.5f, -1.5f, -1.5f, 0, 1.5f, 2.5f, 3f},
            {-1f, 1f, 3f, 4.5f, 3.5f, 0, -1.5f, -1f, 1f, 1.5f},
            {5f, 4f, 3f, 1.5f, -0.5f, -1f, 0.5f, 2.5f, 3.5f, 4.5f},
            {4.5f, 3.5f, 3f, 2f, 1f, 0, 1.5f, 2f, 2.5f, 3f},
            {7f, 6.5f, 5f, 3.5f, 1f, 0, 0, 0, 0, 0},
            {-3f, -2.5f, -1.5f, 1f, 3.5f, 5.5f, 5f, 3.5f, 1f, -1.5f},
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}
    };

    boolean enabled;
    String preset = "Normal";
    /** The level of each band in decibels, matched to BAND_HZ. */
    final float[] bands = new float[BAND_HZ.length];
    /** Gain in decibels, 0 to 15. */
    float preamp;
    /** 0 to 1000, the range the platform effect takes. */
    int bassBoost = 400;
    boolean virtualizer;
    /** 0 to 100, the left to right tilt of the balance. */
    int balance = 50;
    /** 0 to 2000 millibels. */
    int loudness = 300;
    int reverb;

    private AudioFx() {
    }

    static AudioFx load(Context context) {
        AudioFx fx = new AudioFx();
        fx.bands[0] = 0;
        try {
            JSONObject one = new JSONObject(context.getSharedPreferences(PREFS,
                    Context.MODE_PRIVATE).getString("settings", "{}"));
            fx.enabled = one.optBoolean("enabled", false);
            fx.preset = one.optString("preset", "Normal");
            fx.preamp = (float) one.optDouble("preamp", 0);
            fx.bassBoost = one.optInt("bass", 400);
            fx.virtualizer = one.optBoolean("virtual", false);
            fx.balance = one.optInt("balance", 50);
            fx.loudness = one.optInt("loudness", 300);
            fx.reverb = one.optInt("reverb", 0);
            org.json.JSONArray saved = one.optJSONArray("bands");
            if (saved != null) {
                for (int i = 0; i < fx.bands.length && i < saved.length(); i++) {
                    fx.bands[i] = (float) saved.getDouble(i);
                }
            }
        } catch (Exception ignored) {
        }
        return fx;
    }

    void save(Context context) {
        JSONObject one = new JSONObject();
        try {
            one.put("enabled", enabled);
            one.put("preset", preset);
            one.put("preamp", preamp);
            one.put("bass", bassBoost);
            one.put("virtual", virtualizer);
            one.put("balance", balance);
            one.put("loudness", loudness);
            one.put("reverb", reverb);
            org.json.JSONArray saved = new org.json.JSONArray();
            for (float band : bands) {
                saved.put((double) band);
            }
            one.put("bands", saved);
        } catch (Exception ignored) {
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("settings", one.toString()).apply();
    }

    /** Loads a preset curve into the bands, leaving the rest of the chain as it was. */
    void usePreset(String name) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i].equalsIgnoreCase(name)) {
                preset = PRESETS[i];
                if (i < CURVES.length) {
                    System.arraycopy(CURVES[i], 0, bands, 0, bands.length);
                }
                preamp = 0;
                return;
            }
        }
    }

    /** A slider moved: the preset becomes Custom, and the preamp follows the curve. */
    void touched() {
        preset = "Custom";
        float peak = 0;
        for (float band : bands) {
            peak = Math.max(peak, band);
        }
        preamp = Math.min(15f, Math.max(0f, peak * 0.6f));
    }

    void reset() {
        enabled = false;
        preset = "Normal";
        for (int i = 0; i < bands.length; i++) {
            bands[i] = 0;
        }
        preamp = 0;
        bassBoost = 400;
        virtualizer = false;
        balance = 50;
        loudness = 300;
        reverb = 0;
    }

    /** The band whose centre is closest to the frequency the system actually tuned. */
    static int nearestBand(int frequency) {
        int best = 0;
        int distance = Integer.MAX_VALUE;
        for (int i = 0; i < BAND_HZ.length; i++) {
            int d = Math.abs(BAND_HZ[i] - frequency);
            if (d < distance) {
                distance = d;
                best = i;
            }
        }
        return best;
    }

    static String bandLabel(int hz) {
        if (hz >= 1000) {
            return String.format(Locale.US, "%dk", hz / 1000);
        }
        return String.valueOf(hz);
    }

    static String gainLabel(float db) {
        return (db > 0 ? "+" : "") + String.format(Locale.US, "%.1f", db);
    }

    // ------------------------------------------------------------- applying

    /**
     * Writes the saved settings into a live effect chain. A phone whose equalizer has
     * fewer bands than the ten this app shows spreads each slider over the band it is
     * nearest to, so nothing is silently ignored.
     */
    static void apply(Equalizer equalizer, BassBoost bass, Virtualizer virtual,
                      PresetReverb echo, LoudnessEnhancer loud) {
        AudioFx fx = load(MoeApp.get());
        boolean external = AudioRoute.external(MoeApp.get());
        // On the phone speaker a strong bass boost and the virtualizer muddy the sound,
        // so they are kept light; wired, Bluetooth and USB devices get the full setting.
        float bassValue = external ? fx.bassBoost : Math.min(fx.bassBoost, 300);
        boolean virtualOn = fx.enabled && fx.virtualizer && external;
        // Balance is applied to the decoded frames in the engine, where the two sides
        // are separate; here the curve is the whole of the settings.
        if (equalizer != null) {
            try {
                short count = equalizer.getNumberOfBands();
                short[] range = equalizer.getBandLevelRange();
                boolean on = fx.enabled;
                for (short b = 0; b < count; b++) {
                    int centre = equalizer.getCenterFreq(b) / 1000;
                    float level = on
                            ? fx.bands[nearestBand(centre)] * 100f + fx.preamp * 100f
                            : 0f;
                    equalizer.setBandLevel(b, (short) Math.max(range[0], Math.min(range[1], level)));
                }
                equalizer.setEnabled(on);
            } catch (Throwable ignored) {
            }
        }
        if (bass != null) {
            try {
                if (bass.getStrengthSupported()) {
                    bass.setStrength((short) Math.max(0, Math.min(1000, bassValue)));
                }
                bass.setEnabled(fx.enabled && bassValue > 0);
            } catch (Throwable ignored) {
            }
        }
        if (virtual != null) {
            try {
                virtual.setStrength((short) 1000);
                virtual.setEnabled(virtualOn);
            } catch (Throwable ignored) {
            }
        }
        if (echo != null) {
            try {
                echo.setPreset((short) Math.max(0, Math.min(6, fx.reverb)));
                echo.setEnabled(fx.enabled && fx.reverb > 0);
            } catch (Throwable ignored) {
            }
        }
        if (loud != null) {
            try {
                loud.setTargetGain(Math.max(0, fx.loudness));
                loud.setEnabled(fx.enabled && fx.loudness > 0);
            } catch (Throwable ignored) {
            }
        }
    }
    /** Whether this phone offers the effects at all, so the screen can say when it cannot. */
    static List<String> unavailable() {
        List<String> missing = new ArrayList<String>();
        AudioEffect.Descriptor[] all = null;
        try {
            all = AudioEffect.queryEffects();
        } catch (Throwable ignored) {
        }
        if (all == null) {
            return missing;
        }
        boolean eq = false, bass = false, virt = false, rev = false, loud = false;
        for (AudioEffect.Descriptor one : all) {
            String type = one.type.toString();
            if (AudioEffect.EFFECT_TYPE_EQUALIZER.equals(type)) eq = true;
            if (AudioEffect.EFFECT_TYPE_BASS_BOOST.equals(type)) bass = true;
            if (AudioEffect.EFFECT_TYPE_VIRTUALIZER.equals(type)) virt = true;
            if (AudioEffect.EFFECT_TYPE_PRESET_REVERB.equals(type)) rev = true;
            if (AudioEffect.EFFECT_TYPE_LOUDNESS_ENHANCER.equals(type)) loud = true;
        }
        if (!eq) missing.add("Equalizer");
        if (!bass) missing.add("Bass boost");
        if (!virt) missing.add("Virtualizer");
        if (!rev) missing.add("Reverb");
        if (!loud) missing.add("Loudness");
        return missing;
    }
}