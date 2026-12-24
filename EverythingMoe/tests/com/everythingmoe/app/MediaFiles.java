package com.everythingmoe.app;

/** Test stub for the Android-backed MediaFiles; only sanitise is used by MyFilesUtil. */
final class MediaFiles {

    private MediaFiles() {
    }

    static String sanitise(String name) {
        String clean = name == null ? "" : name;
        int slash = Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\'));
        if (slash >= 0) {
            clean = clean.substring(slash + 1);
        }
        StringBuilder safe = new StringBuilder();
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (c < 32 || "<>:\\\"|?*".indexOf(c) >= 0) {
                safe.append('_');
            } else {
                safe.append(c);
            }
        }
        clean = safe.toString().trim();
        while (clean.startsWith(".")) {
            clean = clean.substring(1);
        }
        if (clean.length() > 120) {
            clean = clean.substring(0, 120);
        }
        return clean;
    }
}
