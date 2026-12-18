package com.everythingmoe.app;

import java.util.Locale;

/**
 * What counts as media, and how a name is turned into one that shows on a card.
 * One list feeds the storage scan, the file picker and the playlist importer, so a
 * format added here is playable everywhere the same way.
 */
final class MediaFile {

    private static final String[] VIDEO = {
            "mp4", "m4v", "mkv", "webm", "avi", "mov", "3gp", "3g2", "ts", "m2ts", "mts",
            "flv", "wmv", "mpg", "mpeg", "ogv", "rmvb", "rm", "asf", "vob", "divx", "f4v",
            "m2v", "mxf"
    };

    private static final String[] AUDIO = {
            "mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "wma", "aiff", "aif",
            "mka", "amr", "mid", "midi", "ac3", "ape", "wv", "mp2", "mpga", "3ga"
    };

    private static final String[] SUBTITLE = {"srt", "vtt", "ass", "ssa", "sub", "ttml",
            "dfxp", "smi", "sami", "sbv", "lrc"};

    private MediaFile() {
    }

    static String extension(String name) {
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.US);
    }

    static boolean isVideo(String name) {
        return holds(VIDEO, extension(name));
    }

    static boolean isAudio(String name) {
        return holds(AUDIO, extension(name));
    }

    static boolean isSubtitle(String name) {
        return holds(SUBTITLE, extension(name));
    }

    static boolean isMedia(String name) {
        return isVideo(name) || isAudio(name);
    }

    private static boolean holds(String[] list, String ext) {
        for (String one : list) {
            if (one.equals(ext)) {
                return true;
            }
        }
        return false;
    }

    /** "Movie.Name.2019.mkv" reads as "Movie Name 2019". */
    static String title(String name) {
        if (name == null || name.length() == 0) {
            return "Untitled";
        }
        String base = name;
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        base = base.replace('_', ' ').replace('.', ' ');
        base = base.replaceAll("\\s+", " ").trim();
        return base.length() == 0 ? name : base;
    }

    /** The mime type a file name stands for, for the system share sheet. */
    static String mime(String name) {
        String ext = extension(name);
        switch (ext) {
            case "mp4": case "m4v": return "video/mp4";
            case "mkv": return "video/x-matroska";
            case "webm": return "video/webm";
            case "avi": return "video/x-msvideo";
            case "mov": return "video/quicktime";
            case "3gp": case "3g2": return "video/3gpp";
            case "ts": case "m2ts": case "mts": return "video/mp2t";
            case "flv": return "video/x-flv";
            case "wmv": case "asf": return "video/x-ms-wmv";
            case "mpg": case "mpeg": case "m2v": return "video/mpeg";
            case "ogv": return "video/ogg";
            case "rmvb": case "rm": return "video/vnd.rn-realvideo";
            case "mp3": return "audio/mpeg";
            case "m4a": return "audio/mp4";
            case "aac": return "audio/aac";
            case "wav": return "audio/wav";
            case "flac": return "audio/flac";
            case "ogg": case "oga": return "audio/ogg";
            case "opus": return "audio/opus";
            case "wma": return "audio/x-ms-wma";
            case "aiff": case "aif": return "audio/aiff";
            case "mka": return "audio/x-matroska";
            case "amr": return "audio/amr";
            case "mid": case "midi": return "audio/midi";
            case "acl3": case "ac3": return "audio/ac3";
            default: return "application/octet-stream";
        }
    }

    /** 3.4 GB, 812 MB, 19 KB: the short form every list uses. */
    static String size(long bytes) {
        if (bytes <= 0) {
            return "";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024d;
        if (kb < 1024) {
            return Math.round(kb) + " KB";
        }
        double mb = kb / 1024;
        if (mb < 1024) {
            return (mb < 10 ? String.format(Locale.US, "%.1f", mb) : String.valueOf(Math.round(mb)))
                    + " MB";
        }
        return String.format(Locale.US, "%.2f", mb / 1024) + " GB";
    }

    /** 1:05:07, 4:21. */
    static String clock(long millis) {
        if (millis < 0) {
            millis = 0;
        }
        long total = millis / 1000;
        long h = total / 3600;
        long m = (total % 3600) / 60;
        long s = total % 60;
        if (h > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        }
        return String.format(Locale.US, "%d:%02d", m, s);
    }
}
