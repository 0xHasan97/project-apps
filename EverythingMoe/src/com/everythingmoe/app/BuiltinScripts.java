package com.everythingmoe.app;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * The scripts bundled with the app. They are installed and enabled on first launch,
 * refreshed from the bundled copy after an app update, and can be checked against
 * their own source for newer versions at any time.
 */
final class BuiltinScripts {

    interface UpdateListener {
        void onResult(String message);
    }

    static final class Builtin {
        final String key;
        final String asset;
        final String installUrl;
        final String pageUrl;
        final String fallbackName;
        /** SHA-256 of the accepted script body, so a changed upstream file is never run. */
        final String sha256;

        Builtin(String key, String asset, String installUrl, String pageUrl, String fallbackName,
                String sha256) {
            this.key = key;
            this.asset = asset;
            this.installUrl = installUrl;
            this.pageUrl = pageUrl;
            this.fallbackName = fallbackName;
            this.sha256 = sha256;
        }

        boolean matchesHash(String code) {
            return sha256 != null && sha256.equalsIgnoreCase(sha256Hex(code));
        }
    }

    static final Builtin[] BUILTINS = new Builtin[]{
            new Builtin("manga-onlineviewer",
                    "userscript-manga-onlineviewer.user.js",
                    "https://openuserjs.org/install/TagoDR/Manga_OnlineViewer.user.js",
                    "https://openuserjs.org/scripts/TagoDR/Manga_OnlineViewer",
                    "Manga OnlineViewer",
                    "ad5a29925723d632e119829d02d91a76a7564c961db4789e0e06e7b70c1ece9b"),
            new Builtin("406070",
                    "userscript-406070.user.js",
                    "https://update.greasyfork.org/scripts/406070/%E5%B0%8F%E8%AF%B4%E4%B8%8B%E8%BD%BD%E5%99%A8.user.js",
                    "https://greasyfork.org/en/scripts/406070",
                    "Novel Downloader",
                    "643fee6e338dd373504e889acc9af5c8fd4f4dcc41c1af091df6979f116575e1"),
            new Builtin("nhentai-downloader",
                    "userscript-nhentai-downloader.user.js",
                    "https://openuserjs.org/install/baivong/nHentai_Downloader.user.js",
                    "https://openuserjs.org/scripts/baivong/nHentai_Downloader",
                    "nHentai Downloader",
                    "58293aff257f906856cd147322ea7fba01d9979323db363a08dd7694fbc07d83"),
            new Builtin("ehunter",
                    "userscript-ehunter.user.js",
                    "https://openuserjs.org/install/alexchen/eHunter.user.js",
                    "https://openuserjs.org/scripts/alexchen/eHunter",
                    "eHunter",
                    "2328f757477f37d2ba98a78c146d6a6ba828caf2ab99e42b0b7d8a74f1ddeba1"),
            new Builtin("x-age",
                    "userscript-x-age.user.js",
                    "https://raw.githubusercontent.com/0xHasan97/project-apps/main/EverythingMoe/assets/userscript-x-age.user.js",
                    "https://github.com/0xHasan97/project-apps/blob/main/EverythingMoe/assets/userscript-x-age.user.js",
                    "X age verification bypass",
                    "4dbd87f67884b585bd7d82b0cca1dff680c611e4daa4f1eb1f3e734aecb03406"),
            new Builtin("app-prompts",
                    "userscript-app-prompts.user.js",
                    "https://raw.githubusercontent.com/0xHasan97/project-apps/main/EverythingMoe/assets/userscript-app-prompts.user.js",
                    "https://github.com/0xHasan97/project-apps/blob/main/EverythingMoe/assets/userscript-app-prompts.user.js",
                    "App prompt hider",
                    "9ef88a6a2626a54f936262ee80d9707223b32092a6e28c004e57b70e77f58817"),
    };

    private static final String REDDIT_LEGACY_SOURCE =
            "https://update.greasyfork.org/scripts/463802/Remove%20Reddit%20Login%20Requirement.user.js";
    private static final String REDDIT_PATCHED_SOURCE =
            "https://raw.githubusercontent.com/0xHasan97/project-apps/main/EverythingMoe/assets/userscript-reddit.user.js";
    private static final String REDDIT_ASSET = "userscript-reddit.user.js";
    private static final String REDDIT_SHA256 =
            "bf1303d1b1ebb7a355b8a914e73a094e18e999a0641fb7ab631c32f557e610e5";

    private BuiltinScripts() {
    }

    static String idFor(Builtin builtin) {
        return "builtin-" + builtin.key;
    }

    /** Installs the bundled scripts once and refreshes them after every app update. */
    static void seed(Context context) {
        List<Userscripts.Script> scripts = Userscripts.load(context);
        boolean dirty = migrateReddit(context, scripts);
        // A script that is no longer bundled goes away on upgrade, hand installed ones stay.
        java.util.Set<String> bundled = new java.util.HashSet<String>();
        for (Builtin builtin : BUILTINS) {
            bundled.add(idFor(builtin));
        }
        for (int i = scripts.size() - 1; i >= 0; i--) {
            Userscripts.Script script = scripts.get(i);
            if (script.builtin && !bundled.contains(script.id)) {
                scripts.remove(i);
                dirty = true;
            }
        }
        for (Builtin builtin : BUILTINS) {
            String code = readAsset(context, builtin.asset);
            if (code == null || code.length() == 0 || !builtin.matchesHash(code)) {
                continue;
            }
            Userscripts.Script fresh = Userscripts.parse(code, builtin.pageUrl);
            Userscripts.Script current = find(scripts, idFor(builtin));
            if (current == null) {
                fresh.id = idFor(builtin);
                fresh.name = displayName(fresh, builtin);
                fresh.builtin = true;
                fresh.updateUrl = builtin.installUrl;
                fresh.enabled = true;
                scripts.add(0, fresh);
                dirty = true;
                continue;
            }
            if (!current.builtin) {
                current.builtin = true;
                dirty = true;
            }
            if (current.updateUrl == null || current.updateUrl.length() == 0) {
                current.updateUrl = builtin.installUrl;
                dirty = true;
            }
            String english = displayName(fresh, builtin);
            if (!english.equals(current.name)) {
                current.name = english;
                dirty = true;
            }
            if (compareVersions(fresh.version, current.version) > 0) {
                current.code = fresh.code;
                current.version = fresh.version;
                current.description = fresh.description;
                current.name = displayName(fresh, builtin);
                current.matches = fresh.matches;
                current.excludes = fresh.excludes;
                current.requires = fresh.requires;
                current.runAt = fresh.runAt;
                dirty = true;
            }
        }
        if (dirty) {
            Userscripts.store(context, scripts);
            Extras.bumpVersion(context);
        }
    }

    /** Fetches each install URL and replaces any script that is behind Greasy Fork. */
    static void checkUpdates(final Context context, final UpdateListener listener) {
        final Context app = context.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<Userscripts.Script> scripts = Userscripts.load(app);
                int updated = 0;
                int installed = 0;
                int failed = 0;
                String latest = "";
                for (Builtin builtin : BUILTINS) {
                    String code = download(builtin.installUrl);
                    if (code == null || code.indexOf("==UserScript==") < 0
                            || !builtin.matchesHash(code)) {
                        failed++;
                        continue;
                    }
                    Userscripts.Script fresh = Userscripts.parse(code, builtin.pageUrl);
                    Userscripts.Script current = find(scripts, idFor(builtin));
                    if (current == null) {
                        fresh.id = idFor(builtin);
                        fresh.name = displayName(fresh, builtin);
                        fresh.builtin = true;
                        fresh.updateUrl = builtin.installUrl;
                        fresh.enabled = true;
                        scripts.add(0, fresh);
                        installed++;
                        continue;
                    }
                    String before = current.version;
                    if (compareVersions(fresh.version, before) > 0) {
                        current.code = fresh.code;
                        current.version = fresh.version;
                        current.description = fresh.description;
                        current.name = displayName(fresh, builtin);
                        current.matches = fresh.matches;
                        current.excludes = fresh.excludes;
                        current.requires = fresh.requires;
                        current.runAt = fresh.runAt;
                        current.builtin = true;
                        current.updateUrl = builtin.installUrl;
                        updated++;
                    }
                    latest = current.name + " " + current.version;
                }
                Userscripts.store(app, scripts);
                Extras.prefs(app).edit()
                        .putLong("scriptsCheckedAt", System.currentTimeMillis()).apply();
                if (updated > 0 || installed > 0) {
                    Extras.bumpVersion(app);
                }
                String message;
                if (failed == BUILTINS.length) {
                    message = "Could not reach the script sites";
                } else if (updated > 0) {
                    message = "Updated " + updated + (updated == 1 ? " script" : " scripts")
                            + (latest.length() > 0 ? ": " + latest : "");
                } else if (installed > 0) {
                    message = "Installed " + installed + (installed == 1 ? " script" : " scripts");
                } else {
                    message = "All scripts are up to date";
                }
                if (failed > 0 && updated == 0 && installed == 0) {
                    message = "Could not check " + failed + " of " + BUILTINS.length + " scripts";
                }
                final String result = message;
                if (listener != null) {
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                        @Override
                        public void run() {
                            listener.onResult(result);
                        }
                    });
                }
            }
        }).start();
    }

    static boolean checkDue(Context context) {
        long last = Extras.prefs(context).getLong("scriptsCheckedAt", 0);
        return System.currentTimeMillis() - last > 24L * 60 * 60 * 1000;
    }

    static String lastChecked(Context context) {
        long last = Extras.prefs(context).getLong("scriptsCheckedAt", 0);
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

    /**
     * Moves the suggested Reddit script to the bundled patched fork. Reddit's
     * current mature-content sheet does not match the upstream 1.0.13 selectors,
     * so an installed copy is replaced in place on the first launch after an app
     * update. Its id, name and enabled switch survive, so the user does not have
     * to reinstall anything.
     */
    private static boolean migrateReddit(Context context, List<Userscripts.Script> scripts) {
        String code = readAsset(context, REDDIT_ASSET);
        if (code == null || code.length() == 0
                || !REDDIT_SHA256.equalsIgnoreCase(sha256Hex(code))) {
            return false;
        }
        boolean dirty = false;
        for (int i = 0; i < scripts.size(); i++) {
            Userscripts.Script current = scripts.get(i);
            if (current.builtin || !isRedditSource(current.source)) {
                continue;
            }
            Userscripts.Script fresh = Userscripts.parse(code, REDDIT_PATCHED_SOURCE);
            if (compareVersions(fresh.version, current.version) <= 0) {
                continue;
            }
            fresh.id = current.id;
            fresh.name = current.name;
            fresh.enabled = current.enabled;
            fresh.builtin = false;
            fresh.updateUrl = REDDIT_PATCHED_SOURCE;
            scripts.set(i, fresh);
            dirty = true;
        }
        return dirty;
    }

    /**
     * The Reddit script ships as a suggestion, so it arrives with either the old Greasy Fork
     * address or our own raw address, and the app has to refresh both when it changes.
     */
    private static boolean isRedditSource(String source) {
        return REDDIT_LEGACY_SOURCE.equals(source) || REDDIT_PATCHED_SOURCE.equals(source);
    }

    /** The Reddit script exists for the mature-content wall, so its row is painted red. */
    static boolean adultSource(String source) {
        return isRedditSource(source);
    }

    private static Userscripts.Script find(List<Userscripts.Script> scripts, String id) {
        for (Userscripts.Script script : scripts) {
            if (id.equals(script.id)) {
                return script;
            }
        }
        return null;
    }

    /** Built in scripts carry a fixed English name, whatever the header calls them. */
    private static String displayName(Userscripts.Script script, Builtin builtin) {
        return builtin.fallbackName;
    }

    private static String readAsset(Context context, String name) {
        InputStream in = null;
        try {
            in = context.getAssets().open(name);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toString("UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String download(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("User-Agent", WebSetup.HTTP_UA);
            int status = connection.getResponseCode();
            if (status >= 400) {
                return null;
            }
            InputStream in = connection.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            in.close();
            return out.toString("UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String sha256Hex(String text) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] out = digest.digest(text.getBytes("UTF-8"));
            StringBuilder hex = new StringBuilder(out.length * 2);
            for (byte b : out) {
                hex.append(String.format("%02x", b & 0xff));
            }
            return hex.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Numeric dotted comparison so 2.0.10 is newer than 2.0.9. */
    static int compareVersions(String left, String right) {
        String[] a = split(left);
        String[] b = split(right);
        int length = Math.max(a.length, b.length);
        for (int i = 0; i < length; i++) {
            String x = i < a.length ? a[i] : "0";
            String y = i < b.length ? b[i] : "0";
            long nx;
            long ny;
            try {
                nx = Long.parseLong(x);
            } catch (Exception e) {
                nx = 0;
            }
            try {
                ny = Long.parseLong(y);
            } catch (Exception e) {
                ny = 0;
            }
            if (nx != ny) {
                return nx > ny ? 1 : -1;
            }
            if (nx == 0 && !x.equals(y)) {
                int compare = x.compareTo(y);
                if (compare != 0) {
                    return compare > 0 ? 1 : -1;
                }
            }
        }
        return 0;
    }

    private static String[] split(String version) {
        if (version == null) {
            return new String[0];
        }
        return version.trim().split("[^0-9A-Za-z]+");
    }

    static List<String> names(Context context) {
        List<String> names = new ArrayList<String>();
        for (Builtin builtin : BUILTINS) {
            names.add(builtin.fallbackName);
        }
        return names;
    }
}