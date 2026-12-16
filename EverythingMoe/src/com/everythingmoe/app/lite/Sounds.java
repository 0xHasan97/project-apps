package com.everythingmoe.app;

import android.app.Activity;

/**
 * Lite: the player is Media3, whose codecs are Java plus the ones the phone already has.
 * Nothing here packs native code, so there is nothing to load, and no download route:
 * a native library unpacked below the app data folder cannot be loaded on Android 11 and
 * newer, so offering the pack would only promise sound the phone will never get.
 *
 * A film whose sound is in a format the phone has no decoder for stays silent; the
 * player says which format it is. This build carries no FFmpeg code, libraries or
 * window of any kind.
 */
final class Sounds {

    static final boolean BUNDLED = false;

    private Sounds() {
    }

    /** Nothing to restore: lite carries no native code. */
    static void restore(Activity activity) {
    }

    /** Lite has no decoder of its own, so there is nothing to decode with. */
    static void decode(Activity activity, String source, java.io.File target, int audioTrack,
                       SoundsDecoded done) {
        done.onDecoded(null, "this build carries no decoder");
    }

    /** Lite carries no encoder, so the download popup leaves the MP3 option out. */
    static boolean canEncodeMp3() {
        return false;
    }

    static String encodeMp3(final java.io.File source, final java.io.File target) {
        return "This build has no MP3 converter";
    }

    static void cancelAll() {
    }

    // ------------------------------------------------ tool manager entry

    /** Lite has no FFmpeg window at all: the tool manager does not list one. */
    static boolean hasExtraTool() {
        return false;
    }

    static String extraToolTitle() {
        return "";
    }

    static String extraToolDetail(android.content.Context context) {
        return "";
    }

    static android.content.Intent extraToolIntent(android.content.Context context) {
        return null;
    }
}
