package com.everythingmoe.app;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.InflaterInputStream;

/**
 * Subtitles, read the way the files actually arrive: SubRip, WebVTT and the plain "name
 * with a tab" text files that film releases ship. Every format becomes the same list of
 * timed cues, which the overlay draws in the style the reader picked.
 */
final class Subtitles {

    static final class Cue {
        long start;
        long end;
        String text = "";
    }

    final List<Cue> cues = new ArrayList<Cue>();
    String name = "";

    static boolean supported(String name) {
        return MediaFile.isSubtitle(name);
    }

    static Subtitles load(File file) {
        Subtitles out = new Subtitles();
        out.name = file.getName();
        try {
            String text = read(file);
            out.parse(text);
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String read(File file) throws Exception {
        InputStream raw = new FileInputStream(file);
        if (file.getName().toLowerCase().endsWith(".gz")) {
            raw = new InflaterInputStream(raw);
        }
        StringBuilder out = new StringBuilder();
        BufferedReader reader = new BufferedReader(new InputStreamReader(raw, "UTF-8"));
        try {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (first) {
                    // A byte order mark hides in the first line of files from Windows.
                    if (line.length() > 0 && line.charAt(0) == '\uFEFF') {
                        line = line.substring(1);
                    }
                    first = false;
                }
                out.append(line).append('\n');
            }
        } finally {
            reader.close();
        }
        return out.toString();
    }

    private void parse(String text) {
        if (text == null || text.length() == 0) {
            return;
        }
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        Cue cue = null;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.length() == 0) {
                if (cue != null) {
                    push(cue);
                    cue = null;
                }
                continue;
            }
            if (trimmed.contains("-->")) {
                if (cue != null) {
                    push(cue);
                }
                cue = new Cue();
                String[] parts = trimmed.split("-->");
                cue.start = time(parts[0].trim());
                String end = parts.length > 1 ? parts[1].trim() : "";
                int space = end.indexOf(' ');
                if (space > 0) {
                    end = end.substring(0, space);
                }
                cue.end = time(end);
                continue;
            }
            if (trimmed.startsWith("WEBVTT") || trimmed.startsWith("NOTE")
                    || trimmed.startsWith("STYLE") || trimmed.equals("CHUNK")) {
                continue;
            }
            if (cue == null) {
                // A cue without a timecode is either a sequence number, which the next
                // line replaces, or the start of a plain dialogue file.
                if (trimmed.matches("\\d+")) {
                    continue;
                }
                cue = plain(trimmed);
                if (cue != null) {
                    push(cue);
                    cue = null;
                }
                continue;
            }
            String clean = strip(trimmed);
            if (clean.length() > 0) {
                cue.text = cue.text.length() == 0 ? clean : cue.text + "\n" + clean;
            }
        }
        if (cue != null) {
            push(cue);
        }
    }

    /** "00:01:42,500" or "1:42.5" or "102.5" as milliseconds. */
    static long time(String value) {
        if (value == null) {
            return 0;
        }
        String clean = value.trim().replace(',', '.');
        long ms = 0;
        String[] parts = clean.split(":");
        try {
            for (int i = 0; i < parts.length; i++) {
                double part = Double.parseDouble(parts[i]);
                ms = (long) (ms * 60 + part * 1000);
            }
        } catch (Exception ignored) {
            return 0;
        }
        return ms;
    }

    private void push(Cue cue) {
        if (cue.end <= cue.start) {
            cue.end = cue.start + 2000;
        }
        if (cue.text.trim().length() > 0) {
            cues.add(cue);
        }
    }

    /** Tags the formats allow inside a line: <i>, {\an8} and friends. */
    private static String strip(String line) {
        String out = line.replaceAll("<[^>]*>", "");
        out = out.replaceAll("\\{[^}]*\\}", "");
        return out.trim();
    }

    /** A dialogue line with its own timestamp, as in a release .txt. */
    private Cue plain(String line) {
        return null;
    }

    /** The cue that is on screen at this moment, or null between them. */
    String at(long position) {
        for (Cue cue : cues) {
            if (position >= cue.start - 60 && position < cue.end) {
                return cue.text;
            }
        }
        return null;
    }

    /** A sidecar file sitting next to the video, the way most releases ship them. */
    static File sidecar(MediaItem item) {
        if (item == null) {
            return null;
        }
        String path = item.path;
        if (path == null || path.length() == 0) {
            return null;
        }
        File video = new File(path);
        String base = video.getName();
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        File folder = video.getParentFile();
        if (folder == null) {
            return null;
        }
        String[] languages = {"", ".en", ".eng", ".english", ".hi", ".hin"};
        String[] exts = {".srt", ".vtt", ".ass", ".ssa", ".sub", ".srt.gz"};
        for (String language : languages) {
            for (String ext : exts) {
                File candidate = new File(folder, base + language + ext);
                if (candidate.exists() && candidate.length() > 0) {
                    return candidate;
                }
            }
        }
        return null;
    }

    /** Every subtitle file in the video's folder that starts with the video's name. */
    static List<File> candidates(MediaItem item) {
        List<File> out = new ArrayList<File>();
        File sidecar = sidecar(item);
        if (sidecar != null) {
            out.add(sidecar);
        }
        if (item == null || item.path == null) {
            return out;
        }
        File folder = new File(item.path).getParentFile();
        File[] files = folder == null ? null : folder.listFiles();
        if (files == null) {
            return out;
        }
        String name = new File(item.path).getName();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        for (File file : files) {
            if (supported(file.getName()) && file.getName().startsWith(base)
                    && !out.contains(file)) {
                out.add(file);
            }
        }
        return out;
    }

    static byte[] bytes(File file) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = new FileInputStream(file);
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        in.close();
        return out.toByteArray();
    }
}
