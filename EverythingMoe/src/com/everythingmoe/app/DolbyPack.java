package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The phone has no decoder for Dolby E-AC-3 / AC-3 sound, and the app carries none by
 * default so it stays small. When a film's sound turns out to be unplayable, the user is
 * offered this pack: FFmpeg's audio decoders, downloaded from the app's own GitHub
 * release and unpacked inside the app. It is never fetched silently.
 *
 * Note for whoever maintains this: a native library shipped in an APK sits in a folder
 * the system trusts and can match its platform checks, while one unpacked below the app
 * data folder cannot. So this route only works on Android 10 (API 29) and older; on
 * newer phones the offer is made honestly and says so instead of promising sound.
 */
final class DolbyPack {

    /** Every release of the app carries the pack under this name. */
    static final String ASSET = "ffmpeg-audio-arm64.zip";
    static final String VERSION = "8.1.2";
    private static final String API_LATEST = "https://api.github.com/repos/0xHasan97/project-apps/releases/latest";
    /** Libraries unpacked into the pack folder; only what sound needs. */
    private static final String[] LIBS = {
            "libffmpegkit.so", "libffmpegkit_abidetect.so", "libavcodec.so", "libavutil.so",
            "libavformat.so", "libswresample.so", "libc++_shared.so"};
    private static final String PREF = "dolby-pack";
    private static final String KEY_PATH = "path";
    /** Once loaded a library stays in the process, so this is what "installed" means. */
    private static boolean loaded;

    private DolbyPack() {
    }

    /** The pack folder, when every library of a finished download is still there. */
    static File folder(Activity activity) {
        File dir = new File(activity.getFilesDir(), "dolby/" + VERSION);
        return new File(dir, LIBS[0]).isFile() ? dir : null;
    }

    /**
     * Holds a film's screen while it asks whether the unplayable sound should be fixed
     * with the pack. onDone runs on the UI thread once, with true only when the pack is
     * ready to load.
     */
    static void ask(final Activity activity, final String what, final Runnable onDone) {
        final Runnable nothing = new Runnable() {
            @Override
            public void run() {
                onDone.run();
            }
        };
        if (!"arm64-v8a".equals(Build.SUPPORTED_64_BIT_ABIS.length > 0 ? Build.SUPPORTED_64_BIT_ABIS[0] : "")) {
            offer(activity, what, "This phone is not 64-bit ARM, which is the only build the "
                    + "pack comes in. The film stays silent on this track; pick another one from the sound list.", nothing, false);
            return;
        }
        if (folder(activity) != null) {
            // It is already here: either it plays, or this Android cannot load it and the
            // user was told so when it was downloaded. Asking again would be noise.
            load(activity, onDone);
            return;
        }
        if (canLoad(activity) == false) {
            offer(activity, what, "The pack is downloaded outside the app's installation package, and "
                    + "Android " + Build.VERSION.RELEASE + " (this phone) only lets an installed package carry "
                    + "native code. So loading it here would not give sound, and this app will not pretend that it does. "
                    + "Pick a track that this phone can decode from the sound list.", nothing, false);
            return;
        }
        offer(activity, what, "The sound is " + what + ", which this phone cannot decode on its own. "
                + "The app can download FFmpeg's sound decoder (about 24 MB) once and keep it for these films. "
                + "Everything else in the app already works without it.", new Runnable() {
            @Override
            public void run() {
                download(activity, onDone);
            }
        }, true);
    }

    /** True when Android allows native code unpacked below the app data folder (API 29 and older). */
    private static boolean canLoad(Activity activity) {
        return Build.VERSION.SDK_INT <= 29;
    }

    /** "Download" makes the case only when it could work; otherwise it is a plain dismissal. */
    private static void offer(Activity activity, String what, String message, final Runnable onYes, boolean canLoad) {
        new AlertDialog.Builder(activity)
                .setTitle("Sound this phone cannot play")
                .setMessage(message)
                .setNegativeButton("Not now", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                    }
                })
                .setPositiveButton(canLoad ? "Download" : "OK", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        onYes.run();
                    }
                })
                .show();
    }

    /** A word for the menu row: what the pack is doing for this phone. */
    static String state(Activity activity) {
        if (folder(activity) == null) {
            return canLoad(activity) ? "FFmpeg for Dolby and DTS tracks, not downloaded yet"
                    : "FFmpeg for Dolby and DTS tracks";
        }
        return canLoad(activity) ? "FFmpeg for Dolby and DTS tracks, already downloaded"
                : "FFmpeg for Dolby and DTS tracks, downloaded (this Android cannot load it)";
    }

    /** Puts the unpacked libraries of the pack into this process. */
    private static void load(final Activity activity, final Runnable done) {
        final File dir = folder(activity);
        if (dir == null) {
            done.run();
            return;
        }
        if (!loaded && !open(dir)) {
            done.run();
            return;
        }
        loaded = true;
        activity.getSharedPreferences(PREF, 0).edit().putString(KEY_PATH, dir.getAbsolutePath()).apply();
        new AlertDialog.Builder(activity)
                .setTitle("Sound decoder loaded")
                .setMessage("FFmpeg's sound decoder is loaded for this session, so the Dolby "
                        + "tracks of the films you open can be decoded. Open the film again and "
                        + "choose its sound track.")
                .setPositiveButton("OK", null)
                .show();
        done.run();
    }

    private static boolean open(File dir) {
        try {
            System.load(new File(dir, LIBS[0]).getAbsolutePath());
            for (int i = 1; i < LIBS.length; i++) {
                System.load(new File(dir, LIBS[i]).getAbsolutePath());
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Called once per process: a pack downloaded earlier is loaded without asking again. */
    static void restore(Activity activity) {
        if (loaded) {
            return;
        }
        File dir = folder(activity);
        if (dir == null) {
            return;
        }
        loaded = open(dir);
    }

    /** Shows progress in place of the film while the pack downloads and unpacks. */
    private static void download(final Activity activity, final Runnable done) {
        final LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        int pad = Ui.dp(activity, 32);
        panel.setPadding(pad, pad, pad, pad);
        TextView title = Ui.label(activity, "Downloading the sound decoder", 20f, 0xFFFFFFFF, true);
        TextView detail = Ui.label(activity, "Finding the file\u2026", 13f, 0xB3FFFFFF, false);
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        title.setGravity(Gravity.CENTER);
        detail.setGravity(Gravity.CENTER);
        panel.addView(title);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 16));
        panel.addView(bar, gap);
        panel.addView(detail, gap);
        final AlertDialog progress = new AlertDialog.Builder(activity)
                .setView(panel)
                .setCancelable(false)
                .create();
        progress.show();

        final Handler main = new Handler(Looper.getMainLooper());
        final AtomicBoolean cancelled = new AtomicBoolean();
        progress.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                cancelled.set(true);
            }
        });
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                File unpacked = null;
                String failure = null;
                try {
                    unpacked = fetch(activity, new Progress() {
                        @Override
                        public boolean step(String text, int perMille) {
                            if (cancelled.get()) {
                                return false;
                            }
                            final String shown = text;
                            final int value = perMille;
                            main.post(new Runnable() {
                                @Override
                                public void run() {
                                    detail.setText(shown);
                                    bar.setProgress(value);
                                }
                            });
                            return true;
                        }
                    });
                } catch (Exception e) {
                    failure = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final File ready = unpacked;
                final String why = failure;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        progress.setOnDismissListener(null);
                        progress.dismiss();
                        if (cancelled.get()) {
                            if (done != null) {
                                done.run();
                            }
                            return;
                        }
                        if (ready == null) {
                            new AlertDialog.Builder(activity)
                                    .setTitle("The sound decoder did not arrive")
                                    .setMessage("Nothing was left half installed. " + (why == null ? "" : why))
                                    .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface dialog, int which) {
                                            if (done != null) {
                                                done.run();
                                            }
                                        }
                                    })
                                    .show();
                            return;
                        }
                        loaded = false;
                        load(activity, done);
                    }
                });
            }
        });
        worker.setDaemon(true);
        worker.start();
    }

    private interface Progress {
        /** Returns false when the download should stop. */
        boolean step(String text, int perMille);
    }

    /** Downloads the pack from the latest release and unpacks its libraries. */
    private static File fetch(Activity activity, Progress progress) throws Exception {
        progress.step("Asking GitHub for the file\u2026", 0);
        HttpURLConnection connection = (HttpURLConnection) new URL(API_LATEST).openConnection();
        String address;
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("User-Agent", "EverythingMoe");
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            if (connection.getResponseCode() != 200) {
                throw new IllegalStateException("GitHub answered " + connection.getResponseCode()
                        + ". Try again when the phone is online.");
            }
            String raw = readText(connection.getInputStream());
            JSONObject json = new JSONObject(raw);
            address = null;
            JSONArray assets = json.optJSONArray("assets");
            for (int i = 0; assets != null && i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset != null && ASSET.equals(asset.optString("name", ""))) {
                    address = asset.optString("browser_download_url", "");
                    break;
                }
            }
            if (address == null || address.length() == 0) {
                throw new IllegalStateException("The latest release does not carry " + ASSET
                        + " yet. The app's own update will bring a release that does.");
            }
        } finally {
            connection.disconnect();
        }

        File dir = new File(activity.getFilesDir(), "dolby/" + VERSION);
        File zip = new File(dir, "pack.zip");
        deleteTree(dir);
        if (!dir.mkdirs()) {
            throw new IllegalStateException("The app could not create " + dir);
        }
        connection = (HttpURLConnection) new URL(address).openConnection();
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(60000);
            connection.setRequestProperty("User-Agent", "EverythingMoe");
            connection.setRequestProperty("Accept", "application/octet-stream");
            connection.setInstanceFollowRedirects(true);
            if (connection.getResponseCode() != 200) {
                throw new IllegalStateException("GitHub answered " + connection.getResponseCode()
                        + " for the file. Try again later.");
            }
            long total = connection.getContentLength();
            InputStream input = connection.getInputStream();
            OutputStream output = new FileOutputStream(zip);
            try {
                byte[] buffer = new byte[64 * 1024];
                long written = 0;
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                    written += read;
                    int perMille = total > 0 ? (int) (written * 1000 / total) : 0;
                    String text = total > 0
                            ? String.format(Locale.US, "%.1f of %.1f MB", written / 1048576f, total / 1048576f)
                            : String.format(Locale.US, "%.1f MB", written / 1048576f);
                    if (!progress.step(text, perMille)) {
                        throw new IllegalStateException("Download stopped.");
                    }
                }
            } finally {
                output.close();
                input.close();
            }
        } finally {
            connection.disconnect();
        }

        progress.step("Unpacking\u2026", 1000);
        int found = 0;
        ZipInputStream entries = new ZipInputStream(new java.io.BufferedInputStream(
                new java.io.FileInputStream(zip)));
        try {
            byte[] buffer = new byte[64 * 1024];
            ZipEntry entry;
            while ((entry = entries.getNextEntry()) != null) {
                String name = new File(entry.getName()).getName();
                boolean wanted = false;
                for (String lib : LIBS) {
                    wanted |= lib.equals(name);
                }
                if (!wanted) {
                    continue;
                }
                File target = new File(dir, name);
                OutputStream output = new FileOutputStream(target);
                try {
                    int read;
                    while ((read = entries.read(buffer)) > 0) {
                        output.write(buffer, 0, read);
                    }
                } finally {
                    output.close();
                }
                found++;
            }
        } finally {
            entries.close();
        }
        zip.delete();
        if (found < LIBS.length) {
            deleteTree(dir);
            throw new IllegalStateException("The file did not contain every library (" + found + " of "
                    + LIBS.length + ").");
        }
        return dir;
    }

    private static String readText(InputStream input) throws Exception {
        try {
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            return buffer.toString("UTF-8");
        } finally {
            input.close();
        }
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteTree(child);
            }
        }
        file.delete();
    }
}
