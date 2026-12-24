package com.everythingmoe.app;

/**
 * Plain-Java helper for the update offer: the release notes shown to the user, and the
 * version check that ties the notes to the release tag. No Android needed, so it is tested.
 */
public final class UpdateNotes {

    /** Longest note text shown in the update offer. */
    static final int MAX_CHARS = 1200;

    private UpdateNotes() {
    }

    /** Turns a release body into short plain text: no HTML comments, tidy lines, capped length. */
    static String clean(String body) {
        if (body == null) {
            return "";
        }
        String text = body.replace("\r\n", "\n").replace('\r', '\n');
        text = text.replaceAll("(?s)<!--.*?-->", "");
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            String one = line.trim();
            if (one.length() == 0) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(one);
        }
        String result = out.toString();
        if (result.length() > MAX_CHARS) {
            result = result.substring(0, MAX_CHARS).trim() + "\n\u2026";
        }
        return result;
    }

    /** True when a release tag names the same version as the APK versionName. */
    static boolean sameVersion(String releaseVersion, String apkVersion) {
        return normalize(releaseVersion).length() > 0
                && normalize(releaseVersion).equals(normalize(apkVersion));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().replaceFirst("^[vV]", "");
    }
}
