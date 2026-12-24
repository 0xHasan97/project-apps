package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/**
 * Native glass layer, off by default (Extras.glassOn). On Android 12 and newer a popup dialog
 * blurs what sits behind its window; on older phones, and when the switch is off, the flat card
 * and the flat bar shade stay as they were.
 */
final class Glass {

    private static final int BLUR_BEHIND = 26;
    private static final int BLUR_WINDOW = 18;
    private static final float BAR_ALPHA = 0.62f;
    private static final float CARD_ALPHA = 0.68f;
    private static final float CARD_ALPHA_LIGHT = 0.74f;

    private Glass() {
    }

    /** True when the phone can blur behind a window (Android 12 / API 31 and newer). */
    static boolean available() {
        return Build.VERSION.SDK_INT >= 31;
    }

    /** True when the user turned the switch on and the phone supports it. */
    static boolean on(Context context) {
        return context != null && available() && Extras.glassOn(context);
    }

    /** Card colour for a popup: a little see-through when glass is on, flat surface otherwise. */
    static int cardColor(Context context) {
        if (!on(context)) {
            return Ui.SURFACE;
        }
        return Ui.light ? Ui.withAlpha(0xFFFFFFFF, CARD_ALPHA_LIGHT)
                : Ui.withAlpha(0xFF121212, CARD_ALPHA);
    }

    /** Blur behind a popup dialog window. Does nothing below Android 12 or when off. */
    static void dialog(Window window, Context host) {
        if (window == null || !on(host)) {
            return;
        }
        try {
            WindowManager.LayoutParams params = window.getAttributes();
            params.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            try {
                WindowManager.LayoutParams.class.getField("blurBehindRadius")
                        .setInt(params, Ui.dp(host, BLUR_BEHIND));
            } catch (Throwable older) {
                // The flag alone still asks the system for blur on builds without the field.
            }
            window.setAttributes(params);
            window.setBackgroundBlurRadius(Ui.dp(host, BLUR_WINDOW));
        } catch (Throwable ignored) {
        }
    }

    /** A frosted plate for the player bars when glass is on; the flat shade stays otherwise. */
    static void bar(View bar, Context host) {
        if (bar == null || !on(host)) {
            return;
        }
        try {
            GradientDrawable plate = new GradientDrawable();
            if (Ui.light) {
                plate.setColor(Color.argb(Math.round(0.66f * 255), 255, 255, 255));
                plate.setStroke(Ui.dp(host, 1), 0xCCFFFFFF);
            } else {
                plate.setColor(Color.argb(Math.round(BAR_ALPHA * 255), 0, 0, 0));
                plate.setStroke(Ui.dp(host, 1), 0x59FFFFFF);
            }
            plate.setCornerRadius(Ui.dp(host, 18));
            bar.setBackground(plate);
        } catch (Throwable ignored) {
        }
    }
}
