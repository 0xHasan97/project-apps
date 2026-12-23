package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import java.io.File;

/**
 * All files access: Android hides most folders from an app until the reader grants it.
 * With the grant the folder browser walks the real disk, so empty folders, hidden files
 * and files no media index knows about all show up.
 */
final class AllFiles {

    private AllFiles() {
    }

    static boolean granted(Activity activity) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                return Environment.isExternalStorageManager();
            } catch (Throwable ignored) {
                return false;
            }
        }
        if (Build.VERSION.SDK_INT >= 23) {
            return activity.checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    static void ask(final Activity activity) {
        if (Build.VERSION.SDK_INT >= 30) {
            Menus.confirm(activity, "Allow all files access",
                    "Only the Files and Media folders screens ask for this. Android's "
                            + "All files access permission lets EverythingMoe list every "
                            + "folder, including empty folders and hidden files, so it can "
                            + "move, copy and rename them. The permission is never used by "
                            + "the browser or toolbox.",
                    "Continue", new Runnable() {
                        @Override
                        public void run() {
                            openAllFilesSettings(activity);
                        }
                    });
            return;
        }
        if (Build.VERSION.SDK_INT >= 23) {
            activity.requestPermissions(
                    new String[]{"android.permission.READ_EXTERNAL_STORAGE"}, 7101);
        }
    }

    private static void openAllFilesSettings(Activity activity) {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
            return;
        } catch (Throwable ignored) {
        }
        try {
            activity.startActivity(new Intent(
                    Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        } catch (Throwable ignored) {
        }
    }

    static File phoneRoot() {
        try {
            return Environment.getExternalStorageDirectory();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** True when a path sits on the card rather than in this phone's built-in storage. */
    static boolean isExternal(Activity activity, String path) {
        if (path == null || path.length() == 0) {
            return false;
        }
        String value = path.replace('\\', '/');
        if (value.startsWith("/storage/emulated/") || value.startsWith("/storage/self/")) {
            return false;
        }
        File card = cardRoot(activity);
        if (card != null) {
            String prefix = card.getAbsolutePath();
            return value.equals(prefix) || value.startsWith(prefix + "/");
        }
        return value.startsWith("/storage/");
    }

    /** The card's top folder, e.g. /storage/1234-5678, found from the app's own card dir. */
    static File cardRoot(Activity activity) {
        try {
            File[] dirs = activity.getExternalFilesDirs(null);
            if (dirs != null) {
                for (int i = 1; i < dirs.length; i++) {
                    File one = dirs[i];
                    if (one == null) {
                        continue;
                    }
                    String path = one.getAbsolutePath();
                    int cut = path.indexOf("/Android/");
                    if (cut > 0) {
                        return new File(path.substring(0, cut));
                    }
                    File parent = one.getParentFile();
                    for (int step = 0; step < 6 && parent != null; step++) {
                        File up = parent.getParentFile();
                        if (up != null && "/storage".equals(up.getAbsolutePath())) {
                            return parent;
                        }
                        parent = up;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            File[] kids = new File("/storage").listFiles();
            if (kids != null) {
                for (File kid : kids) {
                    String name = kid.getName();
                    if (name.equals("emulated") || name.equals("self")
                            || name.equals("sdcard")) {
                        continue;
                    }
                    if (kid.isDirectory() && kid.canRead()) {
                        return kid;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
