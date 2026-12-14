package com.everythingmoe.app;

import android.app.Activity;

/**
 * Full: FFmpegKit rides inside the app (its arm64 libraries are entries of the installed
 * package, which is the only place Android 11+ trusts native code from). Every format
 * FFmpeg knows plays, and the sound of formats the phone has no decoder for, Dolby
 * included, is decoded here.
 *
 * There is no download step and no pack to download: a build either carries the
 * decoders or it does not.
 */
final class Sounds {

    static final boolean BUNDLED = true;

    private Sounds() {
    }

    /** Nothing to restore: the libraries were installed with the app. */
    static void restore(Activity activity) {
    }

    /**
     * FFmpeg is always at hand in this build, so nothing is offered. onDone runs once,
     * on the UI thread.
     */
    static void ask(Activity activity, String what, Runnable onDone) {
        onDone.run();
    }

    /** A word for the sound menu: what plays the sound. */
    static String state(Activity activity) {
        return "FFmpeg inside the app, so this track decodes here";
    }
}
