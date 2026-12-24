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
import android.view.View;
import android.widget.TextView;

/**
 * Palette and small drawing helpers. Every value points at the theme that
 * Themes.apply() selected, so a screen that builds itself after a theme change
 * paints the new palette.
 */
final class Ui {

    static int BG = 0xFF000000;
    static int SURFACE = 0xFF141414;
    static int SURFACE_ALT = 0xFF1F1F1F;
    static int STROKE = 0xFF262626;
    static int TEXT = 0xFFF5F5F5;
    static int TEXT_DIM = 0xFF9C9C9C;
    static int HINT = 0xFF6F6F6F;
    /** Text and glyphs that sit on top of the accent colour. */
    static int ON_ACCENT = 0xFFFFFFFF;
    static int ACCENT = 0xFF2E7DFF;
    /** Adult sections: same weight as the accent, warmer so it reads on the dark page. */
    static int RED = 0xFFF2797F;
    static int RED_SURFACE = 0xFF1C1216;
    static int RED_STROKE = 0xFF5C3339;
    static int RED_DIM = 0xFFCF9AA0;
    static int SWITCH_OFF = 0xFF5A5A5A;

    /** True for the light glass theme: tinted cards and dark system bar icons. */
    static boolean light;
    /** True while either glass effect paints every surface translucent with a lit edge. */
    static boolean glass;
    /** True for the frosted effect, the deeper tint with the rim and the top highlight. */
    static boolean frosted;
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
        glass = id != Themes.EFFECT_FLAT;
        frosted = id == Themes.EFFECT_FROSTED;
        // Dark mode is always the AMOLED look: the page, the bars and every strip of
        // margin stay true black in every effect, so black pixels stay off.
        if (!light) {
            BG = 0xFF000000;
        } else if (!glass) {
            // Normal in Light mode is the pure page: white all the way behind the cards,
            // the same statement AMOLED makes on the dark side.
            BG = 0xFFFFFFFF;
        } else {
            BG = Themes.color(themeId, Themes.SLOT_BG);
        }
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
        if (frosted) {
            // The glass effect paints dialogs the way it paints a card, so the panel
            // they open on is the same frosted surface.
            return new android.view.ContextThemeWrapper(context,
                    light ? R.style.EmDialogGlassLight : R.style.EmDialogGlass);
        }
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
     * The corner every card shape takes in the current theme, in pixels. The glass
     * effects round harder, so the picture a card clips and the rim drawn over it are
     * cut with the same arc instead of two slightly different ones.
     */
    static int corner(Context context, float radiusDp) {
        return dp(context, radiusDp);
    }

    /**
     * The card, pill and field shape. The glass theme rounds harder and hands the
     * fill a tiny top to bottom falloff, which is what reads as frosted glass.
     */
    static Drawable rounded(Context context, int fill, int stroke, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        if (frosted) {
            // Frosted Glass is three layers of one surface: a tinted body that lets the
            // backdrop through, a one pixel rim that catches the light, and a highlight
            // that fades from the top edge a little way down, which reads as thickness.
            int corner = corner(context, radiusDp);
            int top = withAlpha(blend(fill, 0xFFFFFFFF, 0.16f), 0.90f);
            int mid = withAlpha(fill, 0.82f);
            int bottom = withAlpha(fill, 0.73f);
            shape.setOrientation(GradientDrawable.Orientation.TL_BR);
            shape.setColors(new int[]{top, mid, bottom});
            shape.setCornerRadius(corner);
            if (stroke != Color.TRANSPARENT) {
                shape.setStroke(dp(context, 1),
                        withAlpha(blend(stroke, 0xFFFFFFFF, light ? 0.85f : 0.62f), light ? 0.95f : 0.55f));
            }
            GradientDrawable sheen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{withAlpha(0xFFFFFFFF, light ? 0.55f : 0.16f), 0x00FFFFFF});
            sheen.setCornerRadii(new float[]{corner, corner, corner, corner, 0f, 0f, 0f, 0f});
            LayerDrawable layers = new LayerDrawable(new Drawable[]{shape, sheen});
            layers.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
            layers.setLayerHeight(1, dp(context, light ? 34f : 26f));
            return layers;
        }
        if (glass) {
            // Liquid Glass after Backdrop and Glassy UI: the body frosts what is behind
            // it (denser white in Light mode, a dark tint on the AMOLED black page), a
            // lit rim catches the light, a sheen runs down from the top edge, and a thin
            // cool prism line bends the colour at the top of the rim.
            int corner = corner(context, radiusDp);
            int top = withAlpha(blend(fill, 0xFFFFFFFF, light ? 0.30f : 0.10f), light ? 0.72f : 0.74f);
            int mid = withAlpha(fill, light ? 0.44f : 0.60f);
            int bottom = withAlpha(fill, light ? 0.30f : 0.44f);
            shape.setOrientation(GradientDrawable.Orientation.TL_BR);
            shape.setColors(new int[]{top, mid, bottom});
            shape.setCornerRadius(corner);
            if (stroke != Color.TRANSPARENT) {
                shape.setStroke(dp(context, 1),
                        withAlpha(blend(stroke, 0xFFFFFFFF, light ? 0.85f : 0.55f),
                                light ? 0.95f : 0.72f));
            }
            int sheenHeight = dp(context, light ? 32f : 24f);
            GradientDrawable sheen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{withAlpha(0xFFFFFFFF, light ? 0.62f : 0.13f), 0x00FFFFFF});
            sheen.setCornerRadii(new float[]{corner, corner, corner, corner, 0f, 0f, 0f, 0f});
            GradientDrawable prism = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0x008EC5FF, withAlpha(0xFF8EC5FF, light ? 0.50f : 0.32f),
                            withAlpha(0xFFB7A8FF, light ? 0.42f : 0.26f), 0x00B7A8FF});
            prism.setCornerRadii(new float[]{corner, corner, corner, corner, 0f, 0f, 0f, 0f});
            LayerDrawable layers = new LayerDrawable(new Drawable[]{shape, sheen, prism});
            layers.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
            layers.setLayerHeight(1, sheenHeight);
            layers.setLayerGravity(2, Gravity.TOP | Gravity.FILL_HORIZONTAL);
            layers.setLayerHeight(2, dp(context, 2f));
            return layers;
        }
        if (light) {
            shape.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
            shape.setColors(new int[]{fill, withAlpha(fill, 0.72f)});
        } else {
            shape.setColor(fill);
        }
        shape.setCornerRadius(corner(context, radiusDp));
        if (stroke != Color.TRANSPARENT) {
            shape.setStroke(dp(context, 1), stroke);
        }
        return shape;
    }

    /**
     * The same edge the current theme draws around a card, as a shape of its own, for
     * content that covers the card's own background: a photograph or a logo. Liquid Glass
     * and Frosted Glass lift the colour towards white and soften it, so a red hairline
     * turns pink in those modes instead of staying flat red.
     */
    static Drawable rim(Context context, int stroke, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setColor(Color.TRANSPARENT);
        if (frosted) {
            shape.setCornerRadius(corner(context, radiusDp));
            shape.setStroke(dp(context, 1),
                    withAlpha(blend(stroke, 0xFFFFFFFF, light ? 0.85f : 0.62f),
                            light ? 0.95f : 0.55f));
            return shape;
        }
        if (glass) {
            shape.setCornerRadius(corner(context, radiusDp));
            shape.setStroke(dp(context, 1),
                    withAlpha(blend(stroke, 0xFFFFFFFF, light ? 0.85f : 0.55f),
                            light ? 0.95f : 0.72f));
            return shape;
        }
        shape.setCornerRadius(corner(context, radiusDp));
        shape.setStroke(dp(context, 1), stroke);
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
    static Drawable solid(Context context, int fill, float radiusDp) {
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
        shape.setStroke(dp(context, 1), frosted
                ? withAlpha(blend(STROKE, 0xFFFFFFFF, light ? 0.85f : 0.62f), light ? 0.95f : 0.55f)
                : withAlpha(blend(STROKE, 0xFFFFFFFF, light ? 0.70f : 0.45f), light ? 0.95f : 0.78f));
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
            // Every dark effect sits on true AMOLED black; the glass cards carry the look.
            return new ColorDrawable(0xFF000000);
        }
        if (!glass) {
            // Normal in Light mode paints the pure page: flat white behind the cards,
            // no glow fields, the light statement of the AMOLED black on the dark side.
            return new ColorDrawable(0xFFFFFFFF);
        }
        if (!frosted) {
            // Liquid Glass on Light mode keeps the three soft colour fields it had.
            return new LayerDrawable(new Drawable[]{
                    new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                            new int[]{0xFFF6FAFF, 0xFFDCE8F6}),
                    glow(context, 0.15f, 0.08f, 0.55f, 0x6687C6FF),
                    glow(context, 0.95f, 0.66f, 0.55f, 0x5597F0CE),
                    glow(context, 0.10f, 0.95f, 0.60f, 0x44B7A8FF)
            });
        }
        return new LayerDrawable(new Drawable[]{
                new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{0xFFFAFDFF, 0xFFDDE8F5}),
                new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                        new int[]{0x2E7FBDFF, 0x00000000}),
                new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                        new int[]{0x2692EDCB, 0x00000000}),
                new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[]{0x1FFFC3E4, 0x00000000})
        });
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
        // Icon-only glyph buttons get a spoken label and a 48dp touch target here, so
        // every screen using the shared palette inherits the same accessibility rules.
        if ("\u2190".equals(value)) {
            view.setContentDescription(context.getString(R.string.cd_back));
            tapTarget(context, view);
        } else if ("\u2715".equals(value) || "\u00d7".equals(value)) {
            view.setContentDescription(context.getString(R.string.cd_close));
            tapTarget(context, view);
        } else if ("\u22ee".equals(value) || "\u22EE".equals(value)) {
            view.setContentDescription(context.getString(R.string.cd_more));
            tapTarget(context, view);
        } else if ("\u2302".equals(value)) {
            view.setContentDescription(context.getString(R.string.cd_home));
            tapTarget(context, view);
        } else if ("\u21bb".equals(value)) {
            view.setContentDescription(context.getString(R.string.cd_reload));
            tapTarget(context, view);
        } else if ("\u2665\uFE0E".equals(value)) {
            view.setContentDescription(context.getString(R.string.cd_favourite));
        }
        return view;
    }

    private static void tapTarget(Context context, TextView view) {
        int size = dp(context, 48);
        view.setMinWidth(size);
        view.setMinHeight(size);
        view.setGravity(Gravity.CENTER);
    }

    /** Label from a string resource, so its text follows the phone language. */
    static TextView label(Context context, int value, float sp, int color, boolean medium) {
        return label(context, context.getString(value), sp, color, medium);
    }

    static TextView centered(Context context, String value, float sp, int color) {
        TextView view = label(context, value, sp, color, false);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    static TextView centered(Context context, int value, float sp, int color) {
        return centered(context, context.getString(value), sp, color);
    }
}