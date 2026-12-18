package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * App updates straight from the project releases: the newest APK is fetched from GitHub,
 * checked against the installed version and handed to the system installer.
 */
final class AppUpdater {

    private static final String API_LATEST =
            "https://api.github.com/repos/0xHasan97/project-apps/releases/latest";
    private static final long CHECK_EVERY = 12L * 60 * 60 * 1000;
    static final String ACTION_INSTALL_RESULT = "com.everythingmoe.app.INSTALL_RESULT";

    private AppUpdater() {
    }

    interface Listener {
        void onResult(String message);
    }

    static final class Release {
        String version = "";
        String apkUrl = "";
        String assetName = "";
        String digest = "";
        String notes = "";
    }

    static String currentVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return info.versionName == null ? "0" : info.versionName;
        } catch (Exception ignored) {
            return "0";
        }
    }

    /** "Lite build" or "Full build", shown next to the version in Settings. */
    static String buildName(Context context) {
        return Brand.lite(context) ? "Lite build" : "Full build";
    }

    /** The newer version the last check found, or an empty string when none is known. */
    static String availableVersion(Context context) {
        String latest = Extras.prefs(context).getString("updateLatest", "");
        if (latest.length() == 0) {
            return "";
        }
        return compare(latest, currentVersion(context)) > 0 ? latest : "";
    }

    static boolean autoUpdate(Context context) {
        return Extras.prefs(context).getBoolean("autoUpdate", false);
    }

    static void setAutoUpdate(Context context, boolean value) {
        Extras.prefs(context).edit().putBoolean("autoUpdate", value).apply();
    }

    static long lastChecked(Context context) {
        return Extras.prefs(context).getLong("updateCheckedAt", 0);
    }

    static String lastCheckedLabel(Context context) {
        long last = lastChecked(context);
        if (last <= 0) {
            return "Never checked";
        }
        long minutes = (System.currentTimeMillis() - last) / 60000L;
        if (minutes < 1) {
            return "Checked just now";
        }
        if (minutes < 60) {
            return "Checked " + minutes + " min ago";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return "Checked " + hours + " h ago";
        }
        return "Checked " + (hours / 24) + " d ago";
    }

    /** Runs the update flow: check, download, then the system installer. */
    static void check(final Activity activity, final boolean silent,
                      final Listener listener) {
        final Context app = activity.getApplicationContext();
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                String message;
                boolean startedInstall = false;
                try {
                    Release release = fetch(app);
                    Extras.prefs(app).edit()
                            .putLong("updateCheckedAt", System.currentTimeMillis()).apply();
                    if (release == null) {
                        message = "Could not read the latest release";
                    } else if (compare(release.version, currentVersion(app)) <= 0) {
                        Extras.prefs(app).edit().remove("updateLatest").apply();
                        message = Brand.appName(app) + " " + currentVersion(app) + " is up to date";
                    } else {
                        Extras.prefs(app).edit().putString("updateLatest", release.version).apply();
                        if (silent && !autoUpdate(app)) {
                            message = Brand.appName(app) + " " + release.version + " is available";
                        } else {
                            File apk = download(app, release);
                            if (apk == null) {
                                message = "Could not download version " + release.version;
                            } else if (!verifyApk(app, apk, release)) {
                                apk.delete();
                                message = "The update package failed verification";
                            } else {
                                message = Brand.appName(app) + " " + release.version + " is ready to install";
                                startedInstall = install(activity, apk, release.version);
                            }
                        }
                    }
                } catch (Exception error) {
                    message = "Could not check for updates";
                }
                if (startedInstall) {
                    message = "The installer is opening";
                }
                final String result = message;
                final boolean installShown = startedInstall;
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        if (!silent || !installShown) {
                            Toast.makeText(activity, result, Toast.LENGTH_LONG).show();
                        }
                        if (listener != null) {
                            listener.onResult(result);
                        }
                    }
                });
            }
        }).start();
    }

    /** Called from Home so a newer release installs itself while the switch is on. */
    static void checkInBackground(Activity activity) {
        if (!autoUpdate(activity)) {
            return;
        }
        if (System.currentTimeMillis() - lastChecked(activity) < CHECK_EVERY) {
            return;
        }
        check(activity, true, null);
    }

    private static Release fetch(Context context) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(API_LATEST).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("User-Agent", "EverythingMoe");
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            if (connection.getResponseCode() != 200) {
                return null;
            }
            String body = read(connection.getInputStream());
            JSONObject json = new JSONObject(body);
            Release release = new Release();
            release.version = json.optString("tag_name", "").replaceFirst("^[vV]", "");
            release.notes = json.optString("body", "");
            // A release holds both builds; install only the exact asset for this
            // package. Never fall back to the other build: a full install must not
            // download the lite APK and a lite install must not download the full one.
            boolean lite = "com.everythingmoe.lite".equals(context.getPackageName());
            String wanted = lite ? "everythingmoelite.apk" : "everythingmoe.apk";
            JSONArray assets = json.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset == null) {
                        continue;
                    }
                    String name = asset.optString("name", "");
                    if (wanted.equals(name.toLowerCase(java.util.Locale.US))) {
                        release.assetName = name;
                        release.apkUrl = asset.optString("browser_download_url", "");
                        release.digest = asset.optString("digest", "");
                        break;
                    }
                }
            }
            if (release.version.length() == 0) {
                return null;
            }
            return release;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static File download(Context context, Release release) {
        if (release.apkUrl == null || release.apkUrl.length() == 0) {
            return null;
        }
        File target = UpdateProvider.fileFor(context);
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return null;
        }
        HttpURLConnection connection = null;
        InputStream input = null;
        FileOutputStream output = null;
        try {
            connection = (HttpURLConnection) new URL(release.apkUrl).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("User-Agent", "EverythingMoe");
            connection.setRequestProperty("Accept", "application/octet-stream");
            connection.setInstanceFollowRedirects(true);
            if (connection.getResponseCode() != 200) {
                return null;
            }
            input = connection.getInputStream();
            output = new FileOutputStream(target);
            byte[] buffer = new byte[65536];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            output.flush();
            return target;
        } catch (Exception ignored) {
            return null;
        } finally {
            try {
                if (output != null) {
                    output.close();
                }
            } catch (Exception ignored) {
            }
            try {
                if (input != null) {
                    input.close();
                }
            } catch (Exception ignored) {
            }
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Refuses anything that is not a strictly newer build of this same package signed
     * by the key this installed app already trusts. Android enforces the signer only
     * when the installer runs, which is far too late to find out something is wrong.
     */
    private static boolean verifyApk(Context context, File apk, Release release) {
        if (apk == null || !apk.isFile() || apk.length() <= 0) {
            return false;
        }
        try {
            if (release.digest != null && release.digest.startsWith("sha256:")) {
                String got = sha256(apk);
                if (!got.equalsIgnoreCase(release.digest.substring("sha256:".length()))) {
                    return false;
                }
            }
            PackageManager pm = context.getPackageManager();
            int flags = Build.VERSION.SDK_INT >= 28
                    ? PackageManager.GET_SIGNING_CERTIFICATES
                    : PackageManager.GET_SIGNATURES;
            PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
            if (archive == null || !context.getPackageName().equals(archive.packageName)) {
                return false;
            }
            PackageInfo current = pm.getPackageInfo(context.getPackageName(), flags);
            long newCode = Build.VERSION.SDK_INT >= 28
                    ? archive.getLongVersionCode() : archive.versionCode;
            long oldCode = Build.VERSION.SDK_INT >= 28
                    ? current.getLongVersionCode() : current.versionCode;
            if (newCode <= oldCode) {
                return false;
            }
            java.util.Set<String> installedSigners = signers(current);
            java.util.Set<String> archiveSigners = signers(archive);
            return !installedSigners.isEmpty() && installedSigners.equals(archiveSigners);
        } catch (Throwable e) {
            return false;
        }
    }

    private static java.util.Set<String> signers(PackageInfo info) {
        java.util.Set<String> out = new java.util.HashSet<String>();
        Signature[] list = null;
        if (Build.VERSION.SDK_INT >= 28 && info.signingInfo != null) {
            SigningInfo signing = info.signingInfo;
            list = signing.hasPastSigningCertificates()
                    ? signing.getSigningCertificateHistory()
                    : signing.getApkContentsSigners();
        } else {
            list = info.signatures;
        }
        if (list != null) {
            for (Signature one : list) {
                if (one != null) {
                    out.add(sha256(one.toByteArray()));
                }
            }
        }
        return out;
    }

    private static String sha256(File file) throws Exception {
        java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
        java.io.FileInputStream input = new java.io.FileInputStream(file);
        try {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = input.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        } finally {
            input.close();
        }
        return hex(digest.digest());
    }

    private static String sha256(byte[] bytes) {
        try {
            return hex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            return "";
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte one : bytes) {
            out.append(Character.forDigit((one >> 4) & 15, 16));
            out.append(Character.forDigit(one & 15, 16));
        }
        return out.toString();
    }

    private static boolean install(Activity activity, File apk, String version) {
        if (apk == null || !apk.exists()) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager()
                .canRequestPackageInstalls()) {
            final Activity host = activity;
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    Pop.of(host)
                            .heading("Allow app installs")
                            .body("Android asks once before " + Brand.appName(host)
                                    + " can replace itself. Turn on installs from this app, "
                                    + "then check again.")
                            .action("Open settings", Ui.ACCENT, new Runnable() {
                                @Override
                                public void run() {
                                    openInstallPermission(host);
                                }
                            })
                            .action("Cancel", Ui.TEXT_DIM, null)
                            .show();
                }
            });
            return false;
        }
        // A session hands the APK to the system installer directly. Going through
        // ACTION_VIEW opens the "Open with" chooser on phones with spare APK tools.
        try {
            android.content.pm.PackageInstaller installer =
                    activity.getPackageManager().getPackageInstaller();
            android.content.pm.PackageInstaller.SessionParams params =
                    new android.content.pm.PackageInstaller.SessionParams(
                            android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(activity.getPackageName());
            int id = installer.createSession(params);
            android.content.pm.PackageInstaller.Session session = installer.openSession(id);
            try {
                java.io.OutputStream out = session.openWrite("update.apk", 0, apk.length());
                java.io.InputStream in = new java.io.FileInputStream(apk);
                try {
                    byte[] buffer = new byte[65536];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                    out.flush();
                } finally {
                    in.close();
                    session.fsync(out);
                    out.close();
                }
            } finally {
                session.close();
            }
            Intent result = new Intent(activity, UpdateInstallReceiver.class)
                    .setAction(ACTION_INSTALL_RESULT);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) {
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent callback = PendingIntent.getBroadcast(activity, id, result, flags);
            session.commit(callback.getIntentSender());
            return true;
        } catch (Exception noSession) {
            return openInstaller(activity, apk);
        }
    }

    /** Older phones, or a package installer without sessions: let the system pick. */
    private static boolean openInstaller(Activity activity, File apk) {
        final Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(UpdateProvider.uriFor(activity),
                "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final Activity host = activity;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                try {
                    host.startActivity(intent);
                } catch (Exception ignored) {
                }
            }
        });
        return true;
    }

    static boolean canInstall(Context context) {
        return Build.VERSION.SDK_INT < 26
                || context.getPackageManager().canRequestPackageInstalls();
    }

    static void openInstallPermission(Activity activity) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                activity.startActivity(new Intent(
                        "android.settings.MANAGE_UNKNOWN_APP_SOURCES",
                        Uri.parse("package:" + activity.getPackageName())));
            }
        } catch (Exception ignored) {
        }
    }

    static int compare(String left, String right) {
        String[] a = left == null ? new String[0] : left.split("[^0-9]+");
        String[] b = right == null ? new String[0] : right.split("[^0-9]+");
        int size = Math.max(a.length, b.length);
        for (int i = 0; i < size; i++) {
            int x = i < a.length ? number(a[i]) : 0;
            int y = i < b.length ? number(b[i]) : 0;
            if (x != y) {
                return x < y ? -1 : 1;
            }
        }
        return 0;
    }

    private static int number(String value) {
        try {
            return Integer.parseInt(value);
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static String read(InputStream input) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = input.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        input.close();
        return out.toString("UTF-8");
    }
}