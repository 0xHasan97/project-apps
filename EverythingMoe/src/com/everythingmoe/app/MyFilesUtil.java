package com.everythingmoe.app;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Small pure helpers split out of MyFilesActivity: name tests, sort order, size
 * text, date labels and unique target names. No activity state and no file access.
 */
final class MyFilesUtil {

    private MyFilesUtil() {
    }

    static boolean isInside(File path, File base) {
        String p = path.getAbsolutePath();
        String b = base.getAbsolutePath();
        String prefix = b.endsWith(File.separator) ? b : b + File.separator;
        return p.equals(b) || p.startsWith(prefix);
    }

    static boolean isArchiveName(String name, String mime) {
        String ext = MediaFile.extension(name == null ? "" : name).toLowerCase(Locale.US);
        String type = mime == null ? "" : mime.toLowerCase(Locale.US);
        return ext.equals("zip") || ext.equals("rar") || ext.equals("7z") || ext.equals("jar")
                || ext.equals("tar") || ext.equals("gz") || ext.equals("bz2") || ext.equals("xz")
                || ext.equals("tgz") || type.contains("zip") || type.contains("rar")
                || type.contains("7z") || type.contains("java-archive");
    }

    static boolean isDocName(String name) {
        String ext = MediaFile.extension(name == null ? "" : name).toLowerCase(Locale.US);
        return ext.equals("pdf") || ext.equals("doc") || ext.equals("docx") || ext.equals("xls")
                || ext.equals("xlsx") || ext.equals("ppt") || ext.equals("pptx") || ext.equals("txt")
                || ext.equals("md") || ext.equals("csv") || ext.equals("rtf") || ext.equals("ofd")
                || ext.equals("xml") || ext.equals("json") || ext.equals("log") || ext.equals("odt")
                || ext.equals("ods") || ext.equals("odp");
    }

    static boolean isImageName(String name) {
        String ext = MediaFile.extension(name == null ? "" : name).toLowerCase(Locale.US);
        return ext.equals("png") || ext.equals("jpg") || ext.equals("jpeg") || ext.equals("webp")
                || ext.equals("gif") || ext.equals("bmp") || ext.equals("heic") || ext.equals("heif");
    }

    static int compareBy(int mode, String an, long ad, long as, String bn, long bd, long bs) {
        int base;
        if (mode == 0) {
            base = Long.compare(ad, bd);
        } else if (mode == 1) {
            base = Long.compare(as, bs);
        } else if (mode == 2) {
            base = an.compareToIgnoreCase(bn);
        } else {
            base = MediaFile.extension(an).compareToIgnoreCase(MediaFile.extension(bn));
            if (base == 0) {
                base = an.compareToIgnoreCase(bn);
            }
        }
        if (base == 0) {
            base = an.compareToIgnoreCase(bn);
        }
        return base;
    }

    static String monthDay(long ms) {
        if (ms <= 0) {
            return "";
        }
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(ms);
        SimpleDateFormat format = new SimpleDateFormat(
                now.get(Calendar.YEAR) == then.get(Calendar.YEAR) ? "MMMM d" : "MMMM d, yyyy",
                Locale.US);
        return format.format(new Date(ms));
    }

    static String dayGroup(long ms) {
        Calendar today = Calendar.getInstance();
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(ms);
        then.set(Calendar.HOUR_OF_DAY, 0);
        then.set(Calendar.MINUTE, 0);
        then.set(Calendar.SECOND, 0);
        then.set(Calendar.MILLISECOND, 0);
        long days = Math.round((today.getTimeInMillis() - then.getTimeInMillis()) / 86400000.0);
        if (days <= 0) {
            return "Today";
        }
        if (days == 1) {
            return "1 day ago";
        }
        if (days < 7) {
            return days + " days ago";
        }
        return new SimpleDateFormat("yyyy/MM/dd", Locale.US).format(new Date(ms));
    }

    static String usedSize(long bytes) {
        if (bytes <= 0) {
            return "0 GB";
        }
        double gb = bytes / 1000000000.0;
        if (gb >= 0.1) {
            return String.format(Locale.US, "%.1f GB", gb);
        }
        return MediaFile.size(bytes);
    }

    /** The storage size the phone advertises: 64, 128, 256 GB and so on. */
    static long nominalBytes(long totalBytes) {
        if (totalBytes <= 0) {
            return 0;
        }
        double gb = totalBytes / 1000000000.0;
        long cap = 8;
        while (cap < gb && cap < 4096) {
            cap *= 2;
        }
        if (cap < gb) {
            cap = ((long) Math.ceil(gb / 128.0)) * 128;
        }
        return (long) (cap * 1000000000.0);
    }

    static String totalSize(long bytes) {
        long nominal = nominalBytes(bytes);
        if (nominal <= 0) {
            return "0 GB";
        }
        return Math.round(nominal / 1000000000.0) + " GB";
    }

    /** The phone's real capacity: the advertised size unless the partition is almost full size (SD card). */
    static long effectiveTotal(long totalBytes, long nominal) {
        if (totalBytes > 0 && nominal > 0 && (nominal - totalBytes) <= 1000000000L) {
            return totalBytes;
        }
        return nominal;
    }

    static File uniqueTarget(File dir, String name) {
        String safe = MediaFiles.sanitise(name);
        if (safe.length() == 0) {
            safe = "file";
        }
        File target = new File(dir, safe);
        if (!target.exists()) {
            return target;
        }
        int dot = safe.lastIndexOf('.');
        String stem = dot > 0 ? safe.substring(0, dot) : safe;
        String ext = dot > 0 ? safe.substring(dot) : "";
        int n = 1;
        while (target.exists() && n < 500) {
            target = new File(dir, stem + " (" + n + ")" + ext);
            n++;
        }
        return target;
    }

    static String freeLine(long free, long total) {
        if (total <= 0) {
            return "No storage found";
        }
        return usedSize(free) + " free of " + totalSize(total);
    }
}
