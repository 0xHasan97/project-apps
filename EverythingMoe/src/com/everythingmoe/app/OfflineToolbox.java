package com.everythingmoe.app;

import android.content.Context;

import java.io.File;

/**
 * The offline toolbox pack: one zip from a GitHub release, unpacked once into the app's
 * private storage and served to the local WebView from there. The download, resume,
 * hash, unpack and marker work lives in PackInstaller; this class holds the toolbox's
 * manifest, fallback pins and folder.
 */
final class OfflineToolbox {

    static final String MANIFEST_URL =
            "https://github.com/0xHasan97/project-apps/releases/latest/download/toolbox-manifest.json";
    /** Fallback pins for pack version 1 if the manifest cannot be read; v1.162 is immutable. */
    static final String DOWNLOAD_URL =
            "https://github.com/0xHasan97/project-apps/releases/download/v1.162/toolbox-web.zip";
    static final String VERSION = "1";
    static final long ZIP_BYTES = 65355285L;
    static final String ZIP_SHA256 =
            "bd75f66baffd2b80ef120db483bfd88a46ece2d021efe1e99c096db88e0af35b";
    static final long INSTALLED_MB = 122;

    static final PackInstaller.Pack PACK = new PackInstaller.Pack(
            "toolbox", "toolbox", MANIFEST_URL,
            "https://github.com/0xHasan97/project-apps/releases/",
            1024L * 1024L, 256L * 1024L * 1024L, 200L * 1024L * 1024L,
            new PackInstaller.Manifest(1, ZIP_BYTES, ZIP_SHA256, DOWNLOAD_URL, -1, -1),
            new String[]{"index.html"}, new String[]{"assets"},
            "This toolbox needs a newer version of EverythingMoe.");

    private OfflineToolbox() {
    }

    static File dir(Context context) {
        return PACK.dir(context);
    }

    /** Major Chromium version of the system WebView, or 0 when it cannot be read. */
    static int webViewMajor(Context context) {
        try {
            String agent = android.webkit.WebSettings.getDefaultUserAgent(context);
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("Chrome/([0-9]+)").matcher(agent);
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1));
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    static boolean installed(Context context) {
        return PACK.installed(context);
    }

    static String installedVersion(Context context) {
        return PACK.installedVersion(context);
    }

    static boolean deleteInstalled(Context context) {
        // The old cache path is left over from builds before PackInstaller.
        File legacy = new File(context.getCacheDir(), "toolbox-web.zip");
        if (legacy.exists()) {
            legacy.delete();
        }
        return PACK.deleteInstalled(context);
    }
}
