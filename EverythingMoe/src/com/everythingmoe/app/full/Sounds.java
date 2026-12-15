package com.everythingmoe.app;

import android.app.Activity;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;

/**
 * Full: FFmpegKit rides inside the app (its arm64 libraries are entries of the installed
 * package, which is the only place Android 11+ trusts native code from). Every format
 * FFmpeg knows plays, and the sound of formats the phone has no decoder for, Dolby and
 * DTS included, is decoded here into an AAC track Media3 can play alongside the picture.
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

    // ------------------------------------------------ tool manager entry

    /** Full carries the FFmpeg window; lite does not have it at all. */
    static boolean hasExtraTool() {
        return true;
    }

    static String extraToolTitle() {
        return "FFmpeg";
    }

    static String extraToolDetail(android.content.Context context) {
        return Packed.isArm64()
                ? "Carried inside the app: 10 libraries, " + Packed.VERSION
                + " \u00b7 Dolby, DTS and the rest"
                : "Carried for arm64 phones only; this phone cannot use it";
    }

    static android.content.Intent extraToolIntent(android.content.Context context) {
        return new android.content.Intent(context, FFmpegScreen.class);
    }

    /**
     * Turns the first sound track of source into an AAC file at target, using the
     * libraries that came inside this package. Runs on a worker thread and reports back
     * on the UI thread: soundPath is the finished file, or null with a note saying why.
     */
    static void decode(final Activity activity, final String source, final java.io.File target,
                       final SoundsDecoded done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                String soundPath = null;
                String note = null;
                try {
                    if (target.exists()) {
                        target.delete();
                    }
                    String command = "-y -hide_banner -i \"" + source
                            + "\" -vn -map 0:a:0 -c:a aac -ac 2 -b:a 192k -f mp4 \""
                            + target.getAbsolutePath() + "\"";
                    FFmpegSession session = FFmpegKit.execute(command);
                    ReturnCode code = session.getReturnCode();
                    if (ReturnCode.isSuccess(code) && target.length() > 1024) {
                        soundPath = target.getAbsolutePath();
                    } else {
                        note = code == null ? "FFmpeg did not finish"
                                : "FFmpeg returned " + code;
                        String stack = session.getFailStackTrace();
                        if (stack != null && stack.length() > 0) {
                            note += ": " + stack;
                        }
                        if (target.exists()) {
                            target.delete();
                        }
                    }
                } catch (Throwable error) {
                    note = String.valueOf(error);
                    if (target.exists()) {
                        target.delete();
                    }
                }
                final String path = soundPath;
                final String why = note;
                if (activity.isFinishing() || activity.isDestroyed()) {
                    if (path != null) {
                        new java.io.File(path).delete();
                    }
                    return;
                }
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        done.onDecoded(path, why);
                    }
                });
            }
        }, "ffmpeg-sound").start();
    }
}
