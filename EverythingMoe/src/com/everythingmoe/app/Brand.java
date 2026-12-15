package com.everythingmoe.app;

import android.content.Context;

/** The name this build wears inside the app, matching its installed package. */
final class Brand {

    static final String FULL = "EverythingMoe";
    static final String LITE = "EverythingMoe Lite";

    private Brand() {
    }

    static boolean lite(Context context) {
        return context != null && "com.everythingmoe.lite".equals(context.getPackageName());
    }

    static String appName(Context context) {
        return lite(context) ? LITE : FULL;
    }
}
