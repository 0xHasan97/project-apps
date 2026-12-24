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

    /** Downloads wait for Wi-Fi (or a wired network) until it is back. */
    static boolean wifiOnly(Context context) {
        return prefs(context).getBoolean("wifiOnly", false);
    }

    static void setWifiOnly(Context context, boolean value) {
        prefs(context).edit().putBoolean("wifiOnly", value).apply();
    }

    /** Torrent download cap in KB/s; 0 means no limit. */
    static int torrentDownLimit(Context context) {
        return Math.max(0, Math.min(20000, prefs(context).getInt("torrentDownKbps", 0)));
    }

    static void setTorrentDownLimit(Context context, int value) {
        prefs(context).edit().putInt("torrentDownKbps", Math.max(0, Math.min(20000, value))).apply();
    }

    /** Torrent upload cap in KB/s; 0 means no limit. */
    static int torrentUpLimit(Context context) {
        return Math.max(0, Math.min(20000, prefs(context).getInt("torrentUpKbps", 0)));
    }

    static void setTorrentUpLimit(Context context, int value) {
        prefs(context).edit().putInt("torrentUpKbps", Math.max(0, Math.min(20000, value))).apply();
    }

    /** Minutes a finished torrent keeps seeding; 0 turns seeding off. */
    static int torrentSeedMinutes(Context context) {
        return Math.max(0, Math.min(1440, prefs(context).getInt("torrentSeedMinutes", 0)));
    }

    static void setTorrentSeedMinutes(Context context, int value) {
        prefs(context).edit().putInt("torrentSeedMinutes", Math.max(0, Math.min(1440, value))).apply();
    }

    // ---------------------------------------------------------------- subtitles

    /** Free OpenSubtitles API key the user pastes for online subtitle search. */
    static String subtitleApiKey(Context context) {
        return prefs(context).getString("subtitleApiKey", "");
    }

    static void setSubtitleApiKey(Context context, String value) {
        prefs(context).edit().putString("subtitleApiKey", value == null ? "" : value.trim())
                .apply();
    }

    // ---------------------------------------------------------------- blocking

    static boolean adBlockEnabled(Context context) {
        return prefs(context).getBoolean("adblock", true);
    }

    static void setAdBlockEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("adblock", value).apply();
    }

    /**
     * false = ads only, true = ads and trackers. Strict is the default.
     */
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

    /** The stylesheet extensions that reshape pages: the built in cosmetic filters. */
    static boolean extensionsEnabled(Context context) {
        return prefs(context).getBoolean("extensions", true);
    }

    static void setExtensionsEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("extensions", value).apply();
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

    // --------------------------------------------------------------- network

    /** Private DNS through a local VPN, off until the user turns it on. */
    static boolean dnsEnabled(Context context) {
        return prefs(context).getBoolean("dns", false);
    }

    static void setDnsEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("dns", value).apply();
    }

    /** 0 = Cloudflare (1.1.1.1), 1 = Google (8.8.8.8). */
    static int dnsProvider(Context context) {
        return prefs(context).getInt("dnsProvider", 0) == 1 ? 1 : 0;
    }

    static void setDnsProvider(Context context, int value) {
        prefs(context).edit().putInt("dnsProvider", value == 1 ? 1 : 0).apply();
    }

    /** Full-tunnel Cloudflare WARP VPN, scoped to this app. Off until asked for. */
    static boolean warpEnabled(Context context) {
        return prefs(context).getBoolean("warp", false);
    }

    static void setWarpEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("warp", value).apply();
    }

    static String warpPrivateKey(Context context) {
        String raw = prefs(context).getString("warpPrivateKey", "");
        if (raw == null || raw.length() == 0) {
            return "";
        }
        if (raw.startsWith("sb:")) {
            try {
                return SecretBox.open(raw.substring(3));
            } catch (Exception e) {
                return "";
            }
        }
        // Migrate a key stored by an older build to the Keystore-sealed form.
        try {
            prefs(context).edit().putString("warpPrivateKey", "sb:" + SecretBox.seal(raw)).apply();
        } catch (Exception ignored) {
        }
        return raw;
    }

    static String warpPublicKey(Context context) {
        return prefs(context).getString("warpPublicKey", "");
    }

    static String warpPeerKey(Context context) {
        return prefs(context).getString("warpPeerKey", "");
    }

    static String warpEndpoint(Context context) {
        return prefs(context).getString("warpEndpoint", "");
    }

    static String warpEndpointFallback(Context context) {
        return prefs(context).getString("warpEndpointFallback", "");
    }

    static String warpV4(Context context) {
        return prefs(context).getString("warpV4", "");
    }

    static String warpV6(Context context) {
        return prefs(context).getString("warpV6", "");
    }

    static void setWarpProfile(Context context, String privateKey, String publicKey,
                               String peerKey, String endpoint, String fallback,
                               String v4, String v6) {
        String sealedKey = "";
        if (privateKey != null && privateKey.length() > 0) {
            try {
                sealedKey = "sb:" + SecretBox.seal(privateKey);
            } catch (Exception ignored) {
                sealedKey = "";
            }
        }
        prefs(context).edit()
                .putString("warpPrivateKey", sealedKey)
                .putString("warpPublicKey", publicKey == null ? "" : publicKey)
                .putString("warpPeerKey", peerKey == null ? "" : peerKey)
                .putString("warpEndpoint", endpoint == null ? "" : endpoint)
                .putString("warpEndpointFallback", fallback == null ? "" : fallback)
                .putString("warpV4", v4 == null ? "" : v4)
                .putString("warpV6", v6 == null ? "" : v6)
                .apply();
    }

    static void clearWarpProfile(Context context) {
        prefs(context).edit()
                .remove("warpPrivateKey")
                .remove("warpPublicKey")
                .remove("warpPeerKey")
                .remove("warpEndpoint")
                .remove("warpEndpointFallback")
                .remove("warpV4")
                .remove("warpV6")
                .apply();
    }

    // ------------------------------------------------------------------- privacy

    /** Hide browser, player and toolbox content from screenshots and the recents preview. */
    static boolean secureScreens(Context context) {
        return prefs(context).getBoolean("secureScreens", true);
    }

    static void setSecureScreens(Context context, boolean value) {
        prefs(context).edit().putBoolean("secureScreens", value).apply();
    }

    /** The all-files folder browser is opt-in; the system permission is requested only after this. */
    static boolean allFilesEnabled(Context context) {
        return prefs(context).getBoolean("allFilesEnabled", false);
    }

    static void setAllFilesEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("allFilesEnabled", value).apply();
    }

    static void applySecureScreens(android.app.Activity activity) {
        if (activity != null && secureScreens(activity)) {
            activity.getWindow().addFlags(
                    android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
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

    /** 0 draws a full library row, 1 draws it tight. */
    static int libraryLayout(Context context) {
        return prefs(context).getInt("libraryLayout", 0);
    }

    static void setLibraryLayout(Context context, int layout) {
        prefs(context).edit().putInt("libraryLayout", layout).apply();
    }

    /** Which file types a list keeps: an index into FilesPane.FILTERS. */
    /**
     * Torrent was added at slot 11 of the filter list; an older install that saved a
     * filter at or after that slot is moved up one so it still points at the same type.
     */
    private static void migrateFilterSlots(Context context) {
        SharedPreferences prefs = prefs(context);
        if (prefs.getBoolean("filterTorrentSlot", false)) {
            return;
        }
        int lib = prefs.getInt("libraryFilter", 0);
        if (lib >= 11) {
            prefs(context).edit().putInt("libraryFilter", lib + 1);
        }
        int cat = prefs.getInt("filesCategory", 0);
        if (cat >= 11) {
            prefs(context).edit().putInt("filesCategory", cat + 1);
        }
        prefs(context).edit().putBoolean("filterTorrentSlot", true).apply();
    }

    static int libraryFilter(Context context) {
        migrateFilterSlots(context);
        return prefs(context).getInt("libraryFilter", 0);
    }

    static void setLibraryFilter(Context context, int filter) {
        prefs(context).edit().putInt("libraryFilter", filter).apply();
    }

    /**
     * The subcategory picked on the Files room's own chip bar. It is separate from
     * libraryFilter so tapping a chip never changes the Filter row in View options.
     */
    static int filesCategory(Context context) {
        migrateFilterSlots(context);
        return prefs(context).getInt("filesCategory", 0);
    }

    static void setFilesCategory(Context context, int category) {
        prefs(context).edit().putInt("filesCategory", category).apply();
    }

    /** What a library row shows: thumbnail 1, length 2, size 4, date 8. */
    static int libraryFields(Context context) {
        return prefs(context).getInt("libraryFields", 15);
    }

    static void setLibraryFields(Context context, int fields) {
        prefs(context).edit().putInt("libraryFields", fields | 1).apply();
    }

    /** How many seconds a double tap on the picture skips. */
    static int seekStep(Context context) {
        return prefs(context).getInt("seekStep", 10);
    }

    static void setSeekStep(Context context, int seconds) {
        prefs(context).edit().putInt("seekStep", Math.max(2, Math.min(60, seconds))).apply();
    }

    /** The speed a video starts at until the player is told otherwise. */
    static float playbackSpeed(Context context) {
        return prefs(context).getFloat("speed", 1f);
    }

    static void setPlaybackSpeed(Context context, float speed) {
        prefs(context).edit().putFloat("speed", Math.max(0.25f, Math.min(4f, speed))).apply();
    }

    /** A file continues from where it was left; off means it always starts at the top. */
    static boolean resumeEnabled(Context context) {
        return prefs(context).getBoolean("resume", true);
    }

    static void setResumeEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean("resume", value).apply();
    }

    /** How large subtitle words are drawn, in scale points. */
    static float subtitleSize(Context context) {
        return prefs(context).getFloat("subtitleSize", 15f);
    }

    static void setSubtitleSize(Context context, float size) {
        prefs(context).edit().putFloat("subtitleSize", Math.max(10f, Math.min(30f, size)))
                .apply();
    }

    /** Index of the subtitle colour: 0 White, 1 Yellow, 2 Cyan, 3 Green, 4 Orange, 5 Pink, 6 Red. */
    static int subtitleColour(Context context) {
        return Math.max(0, Math.min(6, prefs(context).getInt("subtitleColour", 0)));
    }

    static void setSubtitleColour(Context context, int index) {
        prefs(context).edit().putInt("subtitleColour", Math.max(0, Math.min(6, index))).apply();
    }

    /** Index of the subtitle font: 0 Default, 1 Sans serif, 2 Serif, 3 Monospace, 4 Bold, 5 Bold serif. */
    static int subtitleFont(Context context) {
        return Math.max(0, Math.min(5, prefs(context).getInt("subtitleFont", 0)));
    }

    static void setSubtitleFont(Context context, int index) {
        prefs(context).edit().putInt("subtitleFont", Math.max(0, Math.min(5, index))).apply();
    }

    /**
     * Per-file subtitle memory, stored as plain lines under the file's own key:
     * "style:size,colour,font", "timing:<ms>" when shifted, "off", "file:<path>" for each
     * subtitle file on, and "track:<name>" for each text track inside the file that was chosen
     * to show.
     */
    static String subtitleMemory(Context context, String key) {
        if (key == null || key.length() == 0) {
            return "";
        }
        return prefs(context).getString("sub:" + key, "");
    }

    static void setSubtitleMemory(Context context, String key, String value) {
        if (key == null || key.length() == 0) {
            return;
        }
        if (value == null || value.length() == 0) {
            prefs(context).edit().remove("sub:" + key).apply();
        } else {
            prefs(context).edit().putString("sub:" + key, value).apply();
        }
    }

    /**
     * How the player turns the screen: 0 follows the shape of the video, 1 stays portrait,
     * 2 stays landscape, 3 follows the phone.
     */
    static int playerOrientation(Context context) {
        return prefs(context).getInt("playerOrientation", 0);
    }

    static void setPlayerOrientation(Context context, int mode) {
        prefs(context).edit().putInt("playerOrientation", Math.max(0, Math.min(3, mode))).apply();
    }

    /** The circles a person dropped from the tool row, as a comma separated list. */
    static String hiddenTools(Context context) {
        return prefs(context).getString("hiddenTools", "");
    }

    static void setHiddenTools(Context context, String list) {
        prefs(context).edit().putString("hiddenTools", list).apply();
    }

    /** The picture the player opened with: 0 hardware, 1 hardware plus, 2 software. */
    static int playerDecoder(Context context) {
        return prefs(context).getInt("decoder", 0);
    }

    static void setPlayerDecoder(Context context, int decoder) {
        prefs(context).edit().putInt("decoder", Math.max(0, Math.min(2, decoder))).apply();
    }

    // ---------------------------------------------------------------- toolbox

    /** Toolbox saves ask for a place with Android's create-document picker. */
    static boolean toolboxAskSave(Context context) {
        return prefs(context).getBoolean("toolboxAskSave", false);
    }

    static void setToolboxAskSave(Context context, boolean value) {
        prefs(context).edit().putBoolean("toolboxAskSave", value).apply();
    }

    // ---------------------------------------------------------------- glass

    /** Native blur on popup cards and the player bars. Off by default. */
    static boolean glassOn(Context context) {
        return prefs(context).getBoolean("glassOn", false);
    }

    static void setGlassOn(Context context, boolean value) {
        prefs(context).edit().putBoolean("glassOn", value).apply();
    }

    /** Material You accent: uses the phone wallpaper colour on Android 12 and newer. */
    static boolean materialYou(Context context) {
        return prefs(context).getBoolean("materialYou", false);
    }

    static void setMaterialYou(Context context, boolean value) {
        prefs(context).edit().putBoolean("materialYou", value).apply();
    }

    /** Open browser tabs kept for the next launch: one "url<TAB>title" line per tab. */
    static String savedTabs(Context context) {
        return prefs(context).getString("savedTabs", "");
    }

    static void setSavedTabs(Context context, String value) {
        prefs(context).edit().putString("savedTabs", value == null ? "" : value).apply();
    }
}
