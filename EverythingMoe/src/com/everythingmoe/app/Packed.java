package com.everythingmoe.app;

import java.io.File;

/**
 * What the installed package carries. Shared by both builds: lite answers false to every
 * question here, because it ships no native code, and says so instead of offering a
 * decoder that is not installed. Only the full build's package has lib/<abi>/ entries.
 */
final class Packed {

    /** The FFmpegKit release the full build carries. */
    static final String VERSION = "8.1.7";
    /** The libraries of FFmpegKit full, arm64-v8a. */
    static final String[] LIBS = {
            "libavcodec.so", "libavformat.so", "libavfilter.so", "libswresample.so",
            "libswscale.so", "libavdevice.so", "libavutil.so", "libffmpegkit.so",
            "libffmpegkit_abidetect.so", "libc++_shared.so"};
    private static Boolean loaded;

    private Packed() {
    }

    /**
     * True on a 64-bit ARM phone. The platform's own list is not enough: it is the abis
     * this package was installed for, and a package with no native code (lite) is told
     * none at all, though the phone is arm64.
     */
    static boolean isArm64() {
        for (String abi : android.os.Build.SUPPORTED_ABIS) {
            if ("arm64-v8a".equals(abi) || "arm64".equals(abi)) {
                return true;
            }
        }
        String arch = System.getProperty("os.arch", "");
        return arch.contains("aarch64") || arch.contains("arm64");
    }

    /**
     * Where the system put this package's native libraries. Not /lib/<abi>: that is the
     * linker's view, not the app's. An installed app's libraries sit below its code path.
     */
    static File nativeFolder(android.content.Context context) {
        return new File(context.getApplicationInfo().nativeLibraryDir);
    }

    /** True when the package carries this library for this phone. */
    static boolean shipped(android.content.Context context, String lib) {
        if (!isArm64()) {
            return false;
        }
        return new File(nativeFolder(context), lib).isFile();
    }

    /** How many of the ten libraries the package carries. */
    static int found(android.content.Context context) {
        int count = 0;
        for (String lib : LIBS) {
            if (shipped(context, lib)) {
                count++;
            }
        }
        return count;
    }

    /**
     * True once the FFmpeg runtime answered from inside the app. Asked by name so this
     * file compiles into lite too, where the class is not there at all.
     */
    static boolean loaded() {
        if (loaded == null) {
            try {
                Class<?> detect = Class.forName("com.arthenica.ffmpegkit.AbiDetect");
                loaded = detect.getMethod("getAbi").invoke(null) != null;
            } catch (Throwable error) {
                loaded = false;
            }
        }
        return loaded;
    }
}
