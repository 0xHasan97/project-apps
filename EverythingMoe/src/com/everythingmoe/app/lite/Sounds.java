package com.everythingmoe.app;

import android.app.Activity;

/**
 * Lite: the player is Media3, whose codecs are Java plus the ones the phone already has.
 * Nothing here packs native code, so there is nothing to load, and no download route:
 * a native library unpacked below the app data folder cannot be loaded on Android 11 and
 * newer, so offering the pack would only promise sound the phone will never get.
 *
 * A film whose sound is in a format the phone has no decoder for stays silent; the
 * player says which format it is, and the full build (EverythingMoe Lite) is the one
 * that carries FFmpeg inside the package for exactly these tracks.
 */
final class Sounds {

    static final boolean BUNDLED = false;

    private Sounds() {
    }

    /** The full build puts the sound decoders back in place; lite has none. */
    static void restore(Activity activity) {
    }

    /**
     * Called when a film's sound turned out to be unplayable. onDone runs once, on the
     * UI thread, so the caller can carry on as if nothing was offered.
     */
    static void ask(Activity activity, String what, Runnable onDone) {
        onDone.run();
    }

    /** A word for the sound menu: why this track is silent, and where it plays. */
    static String state(Activity activity) {
        return "this build plays what the phone decodes; Dolby sound needs the full build";
    }
}
