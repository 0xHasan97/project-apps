package com.everythingmoe.app;

import android.app.Activity;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;

/**
 * Full: FFmpegKit rides inside the app (its arm64 libraries are entries of the installed
 * package, which is the only place Android 11+ trusts native code from). Every format
 * FFmpeg knows plays, and the sound of formats the phone has no decoder for, Dolby and
 * DTS included, is decoded here into a PCM WAV track Media3 can play alongside the
 * picture. WAV keeps the decode quick: the picture gets its sound in seconds instead of
 * waiting for a full AAC encode of a long episode.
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

    /** Full carries libmp3lame inside FFmpegKit, so sound can be saved as 320k MP3. */
    static boolean canEncodeMp3() {
        return true;
    }

    /** Converts one downloaded sound stream to a 320 kbps MP3; null means it worked. */
    static String encodeMp3(final java.io.File source, final java.io.File target) {
        if (source == null || !source.exists()) {
            return "The downloaded sound is missing";
        }
        if (target == null) {
            return "Could not create the MP3 file";
        }
        try {
            if (target.exists()) {
                target.delete();
            }
            String command = "-y -hide_banner -i \"" + source.getAbsolutePath()
                    + "\" -vn -sn -dn -map 0:a:0 -ac 2 -ar 44100"
                    + " -c:a libmp3lame -b:a 320k -f mp3 \""
                    + target.getAbsolutePath() + "\"";
            FFmpegSession session = FFmpegKit.execute(command);
            ReturnCode code = session.getReturnCode();
            if (ReturnCode.isSuccess(code) && target.length() > 1024) {
                return null;
            }
            if (target.exists()) {
                target.delete();
            }
            return code == null ? "The MP3 converter did not finish"
                    : "The MP3 converter returned " + code;
        } catch (Throwable error) {
            if (target.exists()) {
                target.delete();
            }
            String message = error.getMessage();
            return message == null || message.length() == 0
                    ? "Could not convert the sound to MP3" : message;
        }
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

    /** Stops any decode still running, for when another track or file is chosen. */
    static void cancelAll() {
        try {
            FFmpegKit.cancel();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Turns one sound track of source into a PCM WAV file at target, using the libraries
     * that came inside this package. Runs on a worker thread and reports back on the UI
     * thread: soundPath is the finished file, or null with a note saying why.
     */
    static void decode(final Activity activity, final String source, final java.io.File target,
                       final int audioTrack, final SoundsDecoded done) {
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                String soundPath = null;
                String note = null;
                java.io.File tempSource = null;
                try {
                    if (target.exists()) {
                        target.delete();
                    }
                    java.io.File folder = target.getParentFile();
                    if (folder != null) {
                        java.io.File[] leftovers = folder.listFiles();
                        if (leftovers != null) {
                            for (java.io.File old : leftovers) {
                                String oldName = old.getName();
                                if (old != target && oldName.startsWith("sound-")
                                        && (oldName.endsWith(".wav") || oldName.endsWith(".m4a"))) {
                                    old.delete();
                                }
                            }
                        }
                    }
                    int track = audioTrack < 0 ? 0 : audioTrack;
                    android.util.Log.i("MoeSounds", "decode audio track " + track);
                    String input = source;
                    if (source != null && source.startsWith("content://")) {
                        tempSource = new java.io.File(folder, "src-" + System.currentTimeMillis() + ".tmp");
                        java.io.InputStream in = activity.getContentResolver().openInputStream(android.net.Uri.parse(source));
                        java.io.FileOutputStream out = new java.io.FileOutputStream(tempSource);
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                        in.close();
                        out.close();
                        input = tempSource.getAbsolutePath();
                    } else if (source != null && source.startsWith("file://")) {
                        input = new java.io.File(android.net.Uri.parse(source).getPath()).getAbsolutePath();
                    }
                    String command = "-y -hide_banner -i \"" + input
                            + "\" -vn -sn -dn -map 0:a:" + track
                            + " -ac 2 -ar 48000 -c:a pcm_s16le -f wav \""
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
                    if (tempSource != null) {
                        tempSource.delete();
                    }
                } catch (Throwable error) {
                    note = String.valueOf(error);
                    if (target.exists()) {
                        target.delete();
                    }
                    if (tempSource != null) {
                        tempSource.delete();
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
