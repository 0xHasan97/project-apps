package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

final class Ui {

    static final int BG = 0xFF0A0E13;
    static final int SURFACE = 0xFF121A23;
    static final int SURFACE_ALT = 0xFF18222D;
    static final int STROKE = 0xFF1F2C3A;
    static final int TEXT = 0xFFE8EDF2;
    static final int TEXT_DIM = 0xFF8B9AAB;
    static final int ACCENT = 0xFF7BD88F;
    /** Adult sections: same weight as the accent, warmer so it reads on the dark page. */
    static final int RED = 0xFFF2797F;
    static final int RED_SURFACE = 0xFF1C1216;
    static final int RED_STROKE = 0xFF5C3339;
    static final int RED_DIM = 0xFFCF9AA0;

    private static final int[] PALETTE = {
            0xFF7BD88F, 0xFF6FB6F0, 0xFFF0A86F, 0xFFC58AF0, 0xFFF06F8B,
            0xFF6FE0D8, 0xFFE0D46F, 0xFF9AF06F, 0xFF6F90F0, 0xFFF06FC5
    };

    private Ui() {
    }

    static int dp(Context context, float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics());
    }

    static GradientDrawable rounded(Context context, int fill, int stroke, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setColor(fill);
        shape.setCornerRadius(dp(context, radiusDp));
        if (stroke != Color.TRANSPARENT) {
            shape.setStroke(dp(context, 1), stroke);
        }
        return shape;
    }

    static GradientDrawable circle(int fill, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(fill);
        shape.setCornerRadius(radiusDp);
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