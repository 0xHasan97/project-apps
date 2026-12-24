package com.everythingmoe.app;

import android.content.Context;

/**
 * The app look. Midnight keeps the original AMOLED black page; Liquid Glass paints
 * frosted white cards over a lit backdrop with the Apple blue accent.
 */
final class Themes {

    static final int MIDNIGHT = 0;
    static final int GLASS = 1;

    /**
     * Surfaces: flat cards, the original glass, or the deeper frosted glass. The two
     * glass looks are separate effects, named after their texture rather than the mode.
     */
    static final int EFFECT_FLAT = 0;
    static final int EFFECT_LIQUID = 1;
    static final int EFFECT_FROSTED = 2;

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
                    0xFF000000, 0xFF141414, 0xFF1F1F1F, 0xFF262626, 0xFFF5F5F5,
                    0xFF9C9C9C, 0xFF6F6F6F, 0xFFFFFFFF, 0xFF2E7DFF, 0xFFF2797F,
                    0xFF1C1216, 0xFF5C3339, 0xFFCF9AA0, 0xFF5A5A5A
            },
            {
                    0xFFEAF0F7, 0xE8FFFFFF, 0xD9FFFFFF, 0x70AFC0D2, 0xFF111A24,
                    0xFF5D6E80, 0xFF8593A3, 0xFFFFFFFF, 0xFF0A84FF, 0xFFE04751,
                    0xE8FFEFF0, 0x70E04751, 0xFFB0454E, 0xFF93A3B4
            }
    };

    private static final String KEY = "theme_id";
    private static final String KEY_EFFECT = "effect_id";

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

    static int effectCount() {
        return 3;
    }

    static int currentEffect(Context context) {
        int id = Extras.prefs(context).getInt(KEY_EFFECT, EFFECT_FLAT);
        return (id >= 0 && id < effectCount()) ? id : EFFECT_FLAT;
    }

    static void selectEffect(Context context, int id) {
        Extras.prefs(context).edit().putInt(KEY_EFFECT, id).apply();
        apply(context);
    }

    /**
     * The palette and the effect together, as one number, so a screen can tell in one
     * compare that it was painted with the look that is stored now.
     */
    static int stamp(Context context) {
        return current(context) * 10 + currentEffect(context);
    }

    static String effectName(int effect) {
        if (effect == EFFECT_LIQUID) {
            return "Liquid Glass";
        }
        if (effect == EFFECT_FROSTED) {
            return "Frosted Glass";
        }
        return "Normal";
    }

    static String effectSubtitle(int effect) {
        if (effect == EFFECT_LIQUID) {
            return "The original glass: a light falloff from the top left, mostly see "
                    + "through, over a softly lit backdrop";
        }
        if (effect == EFFECT_FROSTED) {
            return "A deeper tint over true black, with a lit rim and a highlight across "
                    + "the top; on Dark mode the page itself is AMOLED black";
        }
        return "Solid cards with a hairline border, the way the app has always looked";
    }

    /** Pushes the stored palette into Ui before a screen builds its views. */
    static void apply(Context context) {
        Ui.applyTheme(current(context));
        Ui.applyEffect(currentEffect(context));
        if (android.os.Build.VERSION.SDK_INT >= 31 && Extras.materialYou(context)) {
            try {
                Ui.ACCENT = context.getResources().getColor(
                        android.R.color.system_accent1_400, context.getTheme());
            } catch (Throwable bad) {
            }
        }
    }

    static String name(int id) {
        return id == GLASS ? "Light mode" : "Dark mode";
    }

    static String subtitle(int id) {
        return id == GLASS
                ? "Frosted white cards, Apple blue accent, a softly lit backdrop"
                : "AMOLED black cards with the blue accent, the original look";
    }

    static int color(int id, int slot) {
        return PALETTES[id][slot];
    }

    static boolean light(int id) {
        return id == GLASS;
    }
}