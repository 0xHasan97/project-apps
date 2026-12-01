package com.everythingmoe.app;

import android.content.Context;

/**
 * The app look. Midnight keeps the original near black page; Liquid Glass paints
 * frosted white cards over a lit backdrop with the Apple blue accent.
 */
final class Themes {

    static final int MIDNIGHT = 0;
    static final int GLASS = 1;

    static final int SLOT_BG = 0;
    static final int SLOT_SURFACE = 1;
    static final int SLOT_SURFACE_ALT = 2;
    static final int SLOT_STROKE = 3;
    static final int SLOT_TEXT = 4;
    static final int SLOT_TEXT_DIM = 5;
    static final int SLOT_HINT = 6;
    static final int SLOT_ON_ACCENT = 7;
    static final int SLOT_ACCENT = 8;
    static final int SLOT_RED = 9;
    static final int SLOT_RED_SURFACE = 10;
    static final int SLOT_RED_STROKE = 11;
    static final int SLOT_RED_DIM = 12;
    static final int SLOT_SWITCH_OFF = 13;

    private static final int[][] PALETTES = new int[][]{
            {
                    0xFF0A0E13, 0xFF121A23, 0xFF18222D, 0xFF1F2C3A, 0xFFE8EDF2,
                    0xFF8B9AAB, 0xFF62717F, 0xFF0A0E13, 0xFF7BD88F, 0xFFF2797F,
                    0xFF1C1216, 0xFF5C3339, 0xFFCF9AA0, 0xFF5A6B7C
            },
            {
                    0xFFEAF0F7, 0xE8FFFFFF, 0xD9FFFFFF, 0x70AFC0D2, 0xFF111A24,
                    0xFF5D6E80, 0xFF8593A3, 0xFFFFFFFF, 0xFF0A84FF, 0xFFE04751,
                    0xE8FFEFF0, 0x70E04751, 0xFFB0454E, 0xFF93A3B4
            }
    };

    private static final String KEY = "theme_id";

    private Themes() {
    }

    static int count() {
        return PALETTES.length;
    }

    static int current(Context context) {
        int id = Extras.prefs(context).getInt(KEY, MIDNIGHT);
        return (id >= 0 && id < count()) ? id : MIDNIGHT;
    }

    static void select(Context context, int id) {
        Extras.prefs(context).edit().putInt(KEY, id).apply();
        apply(context);
    }

    /** Pushes the stored palette into Ui before a screen builds its views. */
    static void apply(Context context) {
        Ui.applyTheme(current(context));
    }

    static String name(int id) {
        return id == GLASS ? "Liquid Glass" : "Midnight";
    }

    static String subtitle(int id) {
        return id == GLASS
                ? "Frosted white cards, Apple blue accent, a softly lit backdrop"
                : "Near black cards and the green accent, the original look";
    }

    static int color(int id, int slot) {
        return PALETTES[id][slot];
    }

    static boolean light(int id) {
        return id == GLASS;
    }
}
