package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/**
 * Palette and small drawing helpers. Every value points at the theme that
 * Themes.apply() selected, so a screen that builds itself after a theme change
 * paints the new palette.
 */
final class Ui {

    static int BG = 0xFF0A0E13;
    static int SURFACE = 0xFF121A23;
    static int SURFACE_ALT = 0xFF18222D;
    static int STROKE = 0xFF1F2C3A;
    static int TEXT = 0xFFE8EDF2;
    static int TEXT_DIM = 0xFF8B9AAB;
    static int HINT = 0xFF62717F;
    /** Text and glyphs that sit on top of the accent colour. */
    static int ON_ACCENT = 0xFF0A0E13;
    static int ACCENT = 0xFF7BD88F;
    /** Adult sections: same weight as the accent, warmer so it reads on the dark page. */
    static int RED = 0xFFF2797F;
    static int RED_SURFACE = 0xFF1C1216;
    static int RED_STROKE = 0xFF5C3339;
    static int RED_DIM = 0xFFCF9AA0;
    static int SWITCH_OFF = 0xFF5A6B7C;

    /** True for the light glass theme: tinted cards and dark system bar icons. */
    static boolean light;
    /** True while the glass effect paints every surface translucent with a lit edge. */
    static boolean glass;
    /** The theme currently painted, so a screen can tell it is out of date. */
    static int themeId = Themes.MIDNIGHT;

    private static final int[] PALETTE = {
            0xFF7BD88F, 0xFF6FB6F0, 0xFFF0A86F, 0xFFC58AF0, 0xFFF06F8B,
            0xFF6FE0D8, 0xFFE0D46F, 0xFF9AF06F, 0xFF6F90F0, 0xFFF06FC5
    };

    private Ui() {
    }

    static void applyTheme(int id) {
        themeId = id;
        light = Themes.light(id);
        BG = Themes.color(id, Themes.SLOT_BG);
        SURFACE = Themes.color(id, Themes.SLOT_SURFACE);
        SURFACE_ALT = Themes.color(id, Themes.SLOT_SURFACE_ALT);
        STROKE = Themes.color(id, Themes.SLOT_STROKE);
        TEXT = Themes.color(id, Themes.SLOT_TEXT);
        TEXT_DIM = Themes.color(id, Themes.SLOT_TEXT_DIM);
        HINT = Themes.color(id, Themes.SLOT_HINT);
        ON_ACCENT = Themes.color(id, Themes.SLOT_ON_ACCENT);
        ACCENT = Themes.color(id, Themes.SLOT_ACCENT);
        RED = Themes.color(id, Themes.SLOT_RED);
        RED_SURFACE = Themes.color(id, Themes.SLOT_RED_SURFACE);
        RED_STROKE = Themes.color(id, Themes.SLOT_RED_STROKE);
        RED_DIM = Themes.color(id, Themes.SLOT_RED_DIM);
        SWITCH_OFF = Themes.color(id, Themes.SLOT_SWITCH_OFF);
    }

    static void applyEffect(int id) {
        glass = id == Themes.EFFECT_GLASS;
    }

    /** Mixes two opaque colours, amount 1f being all of the second one. */
    static int blend(int from, int to, float amount) {
        return Color.argb(255,
                (int) (Color.red(from) + (Color.red(to) - Color.red(from)) * amount),
                (int) (Color.green(from) + (Color.green(to) - Color.green(from)) * amount),
                (int) (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount));
    }

    /**
     * Dialogs take their colours from the window theme, which is dark, so the light
     * theme hands its dialogs a light wrapper instead.
     */
    static Context dialog(Context context) {
        if (!light) {
            return context;
        }
        return new android.view.ContextThemeWrapper(context,
                android.R.style.Theme_Material_Light_Dialog_Alert);
    }

    static int dp(Context context, float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics());
    }

    static int withAlpha(int color, float fraction) {
        return Color.argb((int) (Color.alpha(color) * fraction), Color.red(color),
                Color.green(color), Color.blue(color));
    }

    /**
     * The card, pill and field shape. The glass theme rounds harder and hands the
     * fill a tiny top to bottom falloff, which is what reads as frosted glass.
     */
    static GradientDrawable rounded(Context context, int fill, int stroke, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        if (glass) {
            // A light falloff from the top left, mostly see through, and an edge that
            // catches the backdrop: what the glass effect reads as on a card.
            int top = withAlpha(blend(fill, 0xFFFFFFFF, light ? 0.18f : 0.12f), light ? 0.78f : 0.80f);
            int mid = withAlpha(fill, light ? 0.52f : 0.66f);
            int bottom = withAlpha(fill, light ? 0.38f : 0.52f);
            shape.setOrientation(GradientDrawable.Orientation.TL_BR);
            shape.setColors(new int[]{top, mid, bottom});
            shape.setCornerRadius(dp(context, radiusDp + (light ? 8f : 6f)));
            if (stroke != Color.TRANSPARENT) {
                shape.setStroke(dp(context, 1),
                        withAlpha(blend(stroke, 0xFFFFFFFF, light ? 0.70f : 0.45f), light ? 0.95f : 0.78f));
            }
            return shape;
        }
        if (light) {
            shape.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
            shape.setColors(new int[]{fill, withAlpha(fill, 0.72f)});
        } else {
            shape.setColor(fill);
        }
        shape.setCornerRadius(dp(context, radiusDp + (light ? 6f : 0f)));
        if (stroke != Color.TRANSPARENT) {
            shape.setStroke(dp(context, 1), stroke);
        }
        return shape;
    }

    /** One switch look for every screen: the theme accent on, the muted grey off. */
    static void styleSwitch(android.widget.Switch toggle) {
        toggle.setThumbTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{ACCENT, SWITCH_OFF}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{withAlpha(ACCENT, 0.42f), withAlpha(SWITCH_OFF, 0.25f)}));
    }

    /**
     * A shape that keeps its colour under the glass effect, for accents and badges,
     * with the same lit edge the glass gives every other surface.
     */
    static GradientDrawable solid(Context context, int fill, float radiusDp) {
        if (!glass) {
            // Without the effect an accent box is drawn exactly the way it always was.
            return rounded(context, fill, fill, radiusDp);
        }
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setColor(fill);
        // The glass effect rounds every surface a little more, this one included, so an
        // accent box keeps the corner of the box it sits in.
        shape.setCornerRadius(dp(context, radiusDp + (light ? 8f : 6f)));
        // Exactly the edge rounded() gives every other surface, so an accent box sits in
        // the same lit frame as the box it lives in.
        shape.setStroke(dp(context, 1),
                withAlpha(blend(STROKE, 0xFFFFFFFF, light ? 0.70f : 0.45f), light ? 0.95f : 0.78f));
        return shape;
    }

    static GradientDrawable circle(int fill, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(fill);
        shape.setCornerRadius(radiusDp);
        return shape;
    }

    /**
     * The screen backdrop: one flat colour in Midnight, and in Liquid Glass a lit
     * gradient with three soft colour fields behind the frosted cards.
     */
    static Drawable background(Context context) {
        if (!light) {
            if (!glass) {
                return new ColorDrawable(BG);
            }
            // Dark glass needs light behind it: colour fields the translucent cards pick up.
            // One broad diagonal wash, violet in the corner to near black, so the
            // translucent cards have something to pick up without any hard edge.
            return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xFF141C33, 0xFF0B1220, 0xFF06090D});
        }
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFF5F8FC, 0xFFDFE8F3});
        LayerDrawable layers = new LayerDrawable(new Drawable[]{
                base,
                glow(context, 0.15f, 0.08f, 0.55f, 0x6687C6FF),
                glow(context, 0.95f, 0.66f, 0.55f, 0x5597F0CE),
                glow(context, 0.10f, 0.95f, 0.60f, 0x44B7A8FF)
        });
        return layers;
    }

    private static GradientDrawable glow(Context context, float cx, float cy, float scale,
                                         int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        shape.setGradientCenter(cx, cy);
        shape.setGradientRadius(context.getResources().getDisplayMetrics().widthPixels * scale);
        shape.setColors(new int[]{color, color & 0x00FFFFFF});
        return shape;
    }

    static int paletteColor(String seed) {
        if (seed == null || seed.length() == 0) {
            return PALETTE[0];
        }
        int hash = 0;
        for (int i = 0; i < seed.length(); i++) {
            hash = hash * 31 + seed.charAt(i);
        }
        return PALETTE[Math.abs(hash) % PALETTE.length];
    }

    static TextView label(Context context, String value, float sp, int color, boolean medium) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (medium) {
            view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        return view;
    }

    static TextView centered(Context context, String value, float sp, int color) {
        TextView view = label(context, value, sp, color, false);
        view.setGravity(Gravity.CENTER);
        return view;
    }
}
