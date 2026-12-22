package com.everythingmoe.app;

import android.content.Context;

import java.io.File;

/**
 * The ad and tracker list pack. The lists inside the APK (ads.txt and trackers.txt) are
 * the baseline; when a newer list pack is installed from the release page through
 * PackInstaller, Blocker reads the installed copies first and falls back to the bundled
 * assets for anything the pack does not carry.
 */
final class BlockLists {

    static final String MANIFEST_URL =
            "https://github.com/0xHasan97/project-apps/releases/latest/download/lists-manifest.json";
    /** Version of the lists that ship inside the APK. */
    static final int BUNDLED_VERSION = 1;

    static final PackInstaller.Pack PACK = new PackInstaller.Pack(
            "lists", "lists", MANIFEST_URL,
            "https://github.com/0xHasan97/project-apps/releases/",
            1024L, 64L * 1024L * 1024L, 32L * 1024L * 1024L, null,
            new String[]{"ads.txt", "trackers.txt"}, new String[0],
            "The block lists need a newer version of EverythingMoe.");

    private BlockLists() {
    }

    static File dir(Context context) {
        return PACK.dir(context);
    }

    /** The installed copy of one list file, or null when the bundled asset should be read. */
    static File file(Context context, String name) {
        if (!PACK.installed(context)) {
            return null;
        }
        File file = new File(PACK.dir(context), name);
        return file.isFile() ? file : null;
    }

    static boolean installed(Context context) {
        return PACK.installed(context);
    }

    /** The installed pack version, or the bundled version when no pack is installed. */
    static String installedVersion(Context context) {
        return installed(context) ? PACK.installedVersion(context)
                : String.valueOf(BUNDLED_VERSION);
    }

    static String installedSha(Context context) {
        return installed(context) ? PACK.installedSha(context) : "";
    }

    static void checkForUpdate(Context context, PackInstaller.ManifestCallback callback) {
        PACK.check(context, callback);
    }

    /** True when the manifest names lists that differ from the installed pack. */
    static boolean updateAvailable(Context context, PackInstaller.Manifest manifest) {
        if (manifest == null) {
            return false;
        }
        if (installed(context)) {
            return !manifest.sha256.equalsIgnoreCase(PACK.installedSha(context));
        }
        return true;
    }

    /** Drops Blocker's cached lists and reads them again, installed copies first. */
    static void reload(Context context) {
        Blocker.forget();
        Blocker.warmUp(context.getApplicationContext());
    }
}
