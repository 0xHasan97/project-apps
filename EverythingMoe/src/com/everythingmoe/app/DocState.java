package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Remembers the reading state of the documents the app edges: where the reader stopped,
 * which lines or PDF regions they marked, and the auto-save switch. State stays in the
 * app's private preferences, keyed by the file, so nothing is written into the file until
 * the reader saves. Marks are overlay data owned by the app, not edits to the file body.
 */
final class DocState {

    private static final String PREFS = "docState";

    private DocState() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** One stable key per file: its content address, its path, or its name. */
    static String key(Uri uri, String name, File file) {
        if (uri != null && uri.toString().length() > 0) {
            if (!"file".equals(uri.getScheme())) {
                return "u:" + uri;
            }
            if (uri.getPath() != null && uri.getPath().length() > 0) {
                return "f:" + uri.getPath();
            }
        }
        if (file != null) {
            return "f:" + file.getAbsolutePath();
        }
        return "n:" + (name == null ? "" : name);
    }

    // ------------------------------------------------------------ reading position

    static float position(Context context, String key) {
        float value = prefs(context).getFloat("pos:" + key, 0f);
        if (Float.isNaN(value)) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, value));
    }

    static void setPosition(Context context, String key, float value) {
        float clamped = Math.max(0f, Math.min(1f, Float.isNaN(value) ? 0f : value));
        prefs(context).edit().putFloat("pos:" + key, clamped).apply();
    }

    // ------------------------------------------------------------ auto-save

    static boolean autoSave(Context context) {
        return prefs(context).getBoolean("autoSave", true);
    }

    static void setAutoSave(Context context, boolean on) {
        prefs(context).edit().putBoolean("autoSave", on).apply();
    }

    // ------------------------------------------------------------ text marks

    static TreeSet<Integer> textMarks(Context context, String key) {
        TreeSet<Integer> lines = new TreeSet<Integer>();
        String raw = prefs(context).getString("tm:" + key, "");
        if (raw == null || raw.length() == 0) {
            return lines;
        }
        for (String part : raw.split(",")) {
            try {
                int line = Integer.parseInt(part.trim());
                if (line >= 0) {
                    lines.add(line);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return lines;
    }

    static void setTextMarks(Context context, String key, TreeSet<Integer> lines) {
        if (lines == null || lines.isEmpty()) {
            prefs(context).edit().remove("tm:" + key).apply();
            return;
        }
        StringBuilder out = new StringBuilder();
        for (Integer line : lines) {
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(line);
        }
        prefs(context).edit().putString("tm:" + key, out.toString()).apply();
    }

    // ------------------------------------------------------------ pdf marks

    static ArrayList<ArrayList<float[]>> pdfMarks(Context context, String key) {
        ArrayList<ArrayList<float[]>> pages = new ArrayList<ArrayList<float[]>>();
        String raw = prefs(context).getString("pm:" + key, "");
        if (raw == null || raw.length() == 0) {
            return pages;
        }
        for (String part : raw.split(";")) {
            if (part.length() == 0) {
                continue;
            }
            String[] f = part.split(":");
            if (f.length != 5) {
                continue;
            }
            try {
                int page = Integer.parseInt(f[0]);
                float x = Float.parseFloat(f[1]);
                float y = Float.parseFloat(f[2]);
                float w = Float.parseFloat(f[3]);
                float h = Float.parseFloat(f[4]);
                while (pages.size() <= page) {
                    pages.add(new ArrayList<float[]>());
                }
                if (page >= 0 && w > 0f && h > 0f) {
                    pages.get(page).add(new float[]{x, y, w, h});
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return pages;
    }

    static void setPdfMarks(Context context, String key, ArrayList<ArrayList<float[]>> pages) {
        StringBuilder out = new StringBuilder();
        if (pages != null) {
            for (int page = 0; page < pages.size(); page++) {
                for (float[] r : pages.get(page)) {
                    if (r == null || r.length < 4) {
                        continue;
                    }
                    out.append(page).append(':')
                            .append(String.format(Locale.US, "%.4f", r[0])).append(':')
                            .append(String.format(Locale.US, "%.4f", r[1])).append(':')
                            .append(String.format(Locale.US, "%.4f", r[2])).append(':')
                            .append(String.format(Locale.US, "%.4f", r[3])).append(';');
                }
            }
        }
        if (out.length() == 0) {
            prefs(context).edit().remove("pm:" + key).apply();
        } else {
            prefs(context).edit().putString("pm:" + key, out.toString()).apply();
        }
    }
}
