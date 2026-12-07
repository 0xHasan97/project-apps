package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.LinkedHashSet;
import java.util.Set;

/** Stored settings for the blocking engine and the userscript engine. */
final class Extras {

    private static final String PREFS = "extras";

    private Extras() {
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- downloads

    /** Ranged connections per file. Four finishes most files sooner than one. */
    static int downloadConnections(Context context) {
        return Math.max(1, Math.min(8, prefs(context).getInt("connections", 4)));
    }

    static void setDownloadConnections(Context context, int value) {
        prefs(context).edit().putInt("connections", Math.max(1, Math.min(8, value))).apply();
    }

    // ---------------------------------------------------------------- blocking

    static boolean adBlockEnabled(Context context) {
        return prefs(context).getBoolean("adblock", true);
    }

    static void setAdBlockEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("adblock", value).apply();
    }

    /** false = ads only, true = ads and trackers. Strict is the default. */
    static boolean aggressive(Context context) {
        SharedPreferences store = prefs(context);
        if (!store.getBoolean("strictMigration", false)) {
            // The first build that made strict protection the default turns it on once,
            // so an upgrade does not keep the quiet old answer. A later switch is kept.
            store.edit().putBoolean("aggressive", true)
                    .putBoolean("strictMigration", true).apply();
            return true;
        }
        return store.getBoolean("aggressive", true);
    }

    static void setAggressive(Context context, boolean value) {
        prefs(context).edit().putBoolean("aggressive", value).apply();
    }

    static String customDomains(Context context) {
        return prefs(context).getString("customDomains", "");
    }

    static void setCustomDomains(Context context, String value) {
        prefs(context).edit().putString("customDomains", value == null ? "" : value).apply();
    }

    static String customSelectors(Context context) {
        return prefs(context).getString("customSelectors", "");
    }

    static void setCustomSelectors(Context context, String value) {
        prefs(context).edit().putString("customSelectors", value == null ? "" : value).apply();
    }

    static Set<String> sitesWithBlockingOff(Context context) {
        Set<String> out = new LinkedHashSet<String>();
        String raw = prefs(context).getString("exceptions", "");
        for (String line : raw.split("\n")) {
            String value = line.trim().toLowerCase();
            if (value.length() > 0) {
                out.add(value);
            }
        }
        return out;
    }

    static boolean isBlockingOff(Context context, String host) {
        if (host == null) {
            return false;
        }
        String value = host.toLowerCase();
        for (String exception : sitesWithBlockingOff(context)) {
            if (value.equals(exception) || value.endsWith("." + exception)) {
                return true;
            }
        }
        return false;
    }

    static void setBlockingOff(Context context, String host, boolean off) {
        if (host == null || host.length() == 0) {
            return;
        }
        Set<String> sites = sitesWithBlockingOff(context);
        String value = host.toLowerCase();
        if (off) {
            sites.add(value);
        } else {
            sites.remove(value);
        }
        StringBuilder joined = new StringBuilder();
        for (String site : sites) {
            if (joined.length() > 0) {
                joined.append('\n');
            }
            joined.append(site);
        }
        prefs(context).edit().putString("exceptions", joined.toString()).apply();
    }

    // ------------------------------------------------------------------- catalog

    /** Shows the NSFW sections on Home; off until the user asks for them. */
    static boolean nsfwEnabled(Context context) {
        return prefs(context).getBoolean("nsfw", false);
    }

    static void setNsfwEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("nsfw", value).apply();
    }

    // ------------------------------------------------------------------ browser

    /** Page draws behind a transparent status bar instead of below a solid one. */
    static boolean fullScreenBar(Context context) {
        return prefs(context).getBoolean("fullscreenBar", false);
    }

    static void setFullScreenBar(Context context, boolean value) {
        prefs(context).edit().putBoolean("fullscreenBar", value).apply();
    }

    // --------------------------------------------------------------- playback

    /** Shrink to a floating window when the user leaves the app during playback. */
    static boolean pipEnabled(Context context) {
        return prefs(context).getBoolean("pip", false);
    }

    static void setPipEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("pip", value).apply();
    }

    /** Notifications are on: Android 13 and up asks for them, older releases allow them. */
    static boolean notificationsAllowed(Context context) {
        return android.os.Build.VERSION.SDK_INT < 33
                || context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** Keep the sound running with a notification once the app is off screen. */
    static boolean backgroundPlayback(Context context) {
        return notificationsAllowed(context) && prefs(context).getBoolean("bgplay", false);
    }

    static void setBackgroundPlayback(Context context, boolean value) {
        prefs(context).edit().putBoolean("bgplay", value).apply();
    }

    // -------------------------------------------------------------- userscripts

    static boolean scriptsEnabled(Context context) {
        return prefs(context).getBoolean("scripts", true);
    }

    static void setScriptsEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("scripts", value).apply();
    }

    /** Bumped whenever the scripts or the filters change, so open pages can refresh. */
    static int version(Context context) {
        return prefs(context).getInt("version", 0);
    }

    static void bumpVersion(Context context) {
        prefs(context).edit().putInt("version", version(context) + 1).apply();
    }
}