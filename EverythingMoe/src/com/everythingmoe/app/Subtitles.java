package com.everythingmoe.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Subtitles, read the way the files actually arrive: SubRip, WebVTT, the SSA/ASS script
 * format, MicroDVD and SubViewer .sub, SAMI, SBV and LRC lyrics, in UTF-8, UTF-16 or a
 * legacy Windows encoding. Every format becomes the same list of timed cues, which the
 * overlay draws in the style the reader picked.
 */
final class Subtitles {

    static final class Cue {
        long start;
        long end;
        String text = "";
    }

    private static final Pattern MICRODVD = Pattern.compile("^\\{(\\d+)\\}\\{(\\d+)\\}(.*)$");
    private static final Pattern LRC_TAG = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern TIME_PAIR = Pattern.compile(
            "^\\[?(\\d{1,2}:\\d{2}:\\d{2}(?:[.,]\\d{1,3})?)\\]?\\s*[,;\\-]?\\s*"
                    + "\\[?(\\d{1,2}:\\d{2}:\\d{2}(?:[.,]\\d{1,3})?)\\]?\\s*(.*)$");
    private static final Pattern SAMI_SYNC = Pattern.compile(
            "(?is)<sync[^>]*start\\s*=\\s*\"?(\\d+)\"?[^>]*>(.*?)(?=<sync|</body|</sami|$)");

    final List<Cue> cues = new ArrayList<Cue>();
    String name = "";

    static boolean supported(String name) {
        return MediaFile.isSubtitle(name);
    }

    static Subtitles load(File file) {
        Subtitles out = new Subtitles();
        out.name = file.getName();
        try {
            out.parse(decode(bytes(file)));
        } catch (Throwable ignored) {
        }
        return out;
    }

    // ---------------------------------------------------------------- decoding

    /** Reads the file into text, honouring BOMs, UTF-16 without a BOM, UTF-8 and legacy ANSI. */
    static String decode(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        if (data.length >= 3 && (data[0] & 0xff) == 0xEF && (data[1] & 0xff) == 0xBB
                && (data[2] & 0xff) == 0xBF) {
            return decodeWith(data, 3, "UTF-8");
        }
        if (data.length >= 2 && (data[0] & 0xff) == 0xFF && (data[1] & 0xff) == 0xFE) {
            return decodeWith(data, 2, "UTF-16LE");
        }
        if (data.length >= 2 && (data[0] & 0xff) == 0xFE && (data[1] & 0xff) == 0xFF) {
            return decodeWith(data, 2, "UTF-16BE");
        }
        int scan = Math.min(data.length, 4096) & ~1;
        int evenZero = 0;
        int oddZero = 0;
        for (int i = 0; i + 1 < scan; i += 2) {
            if (data[i] == 0) {
                evenZero++;
            }
            if (data[i + 1] == 0) {
                oddZero++;
            }
        }
        if (scan >= 16 && oddZero > scan / 8 && evenZero < scan / 32) {
            return decodeWith(data, 0, "UTF-16LE");
        }
        if (scan >= 16 && evenZero > scan / 8 && oddZero < scan / 32) {
            return decodeWith(data, 0, "UTF-16BE");
        }
        try {
            CharsetDecoder decoder = Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            return decoder.decode(ByteBuffer.wrap(data)).toString();
        } catch (Throwable ignored) {
        }
        for (String legacy : new String[]{"windows-1252", "windows-1251", "Shift_JIS", "GB18030"}) {
            try {
                return new String(data, Charset.forName(legacy));
            } catch (Throwable ignored) {
            }
        }
        return decodeWith(data, 0, "ISO-8859-1");
    }

    private static String decodeWith(byte[] data, int offset, String charset) {
        try {
            return new String(data, offset, data.length - offset, Charset.forName(charset));
        } catch (Throwable e) {
            return "";
        }
    }

    static byte[] bytes(File file) throws Exception {
        InputStream in = new FileInputStream(file);
        try {
            String lower = file.getName().toLowerCase(Locale.US);
            if (lower.endsWith(".gz")) {
                in = new GZIPInputStream(in);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    // ----------------------------------------------------------------- parsing

    private void parse(String text) {
        if (text == null || text.length() == 0) {
            return;
        }
        String clean = text.replace("\r\n", "\n").replace('\r', '\n');
        if (clean.length() > 0 && clean.charAt(0) == '\uFEFF') {
            clean = clean.substring(1);
        }
        String lower = clean.toLowerCase(Locale.US);
        if (lower.contains("[script info]") || lower.contains("[events]")
                || Pattern.compile("(?m)^\\s*dialogue\\s*:").matcher(lower).find()) {
            parseAss(clean);
        } else if (lower.contains("<sync")) {
            parseSami(clean);
        } else if (MICRODVD.matcher(firstLine(clean)).matches()) {
            parseMicroDvd(clean);
        } else if (LRC_TAG.matcher(firstLine(clean)).find()) {
            parseLrc(clean);
        } else if (clean.contains("-->")) {
            parseStandard(clean);
        } else if (TIME_PAIR.matcher(firstLine(clean)).matches()) {
            parseTimePairs(clean);
        } else {
            parseStandard(clean);
        }
        Collections.sort(cues, new Comparator<Cue>() {
            @Override
            public int compare(Cue a, Cue b) {
                return Long.valueOf(a.start).compareTo(b.start);
            }
        });
    }

    private static String firstLine(String text) {
        int cut = text.indexOf('\n');
        String[] lines = text.split("\n");
        for (String line : lines) {
            if (line.trim().length() > 0) {
                return line.trim();
            }
        }
        return cut < 0 ? text.trim() : "";
    }

    /** SubRip and WebVTT: an optional index, a timing line, then one or more text lines. */
    private void parseStandard(String text) {
        String[] lines = text.split("\n");
        Cue cue = null;
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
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
                    || trimmed.startsWith("STYLE") || trimmed.equals("CHUNK")
                    || trimmed.startsWith("REGION")) {
                continue;
            }
            if (cue == null) {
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

    /** SSA and ASS scripts: Dialogue lines with comma-separated fields. */
    private void parseAss(String text) {
        String[] lines = text.split("\n");
        int startAt = 1;
        int endAt = 2;
        int textAt = 9;
        int fieldCount = 10;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.length() == 0) {
                continue;
            }
            if (line.toLowerCase(Locale.US).startsWith("format:")) {
                String[] fields = line.substring(line.indexOf(':') + 1).split(",");
                int count = 0;
                for (int i = 0; i < fields.length; i++) {
                    String name = fields[i].trim().toLowerCase(Locale.US);
                    if (name.equals("start")) {
                        startAt = i;
                    } else if (name.equals("end")) {
                        endAt = i;
                    } else if (name.equals("text")) {
                        textAt = i;
                    }
                    count++;
                }
                if (count > 0) {
                    fieldCount = count;
                }
                continue;
            }
            if (!line.toLowerCase(Locale.US).startsWith("dialogue:")) {
                continue;
            }
            String body = line.substring(line.indexOf(':') + 1).trim();
            String[] parts = body.split(",", fieldCount);
            if (startAt >= parts.length || endAt >= parts.length || textAt >= parts.length) {
                continue;
            }
            String rawText = parts[textAt];
            if (rawText.contains("\\p")) {
                // Vector drawing commands (karaoke shapes and the like), not dialogue text.
                continue;
            }
            Cue cue = new Cue();
            cue.start = time(parts[startAt].trim());
            cue.end = time(parts[endAt].trim());
            String clean = rawText.replace("\\N", "\n").replace("\\n", "\n")
                    .replace("\\h", " ");
            clean = clean.replaceAll("\\{[^}]*\\}", "");
            String[] rows = clean.split("\n");
            StringBuilder joined = new StringBuilder();
            for (String row : rows) {
                String one = strip(row);
                if (one.length() == 0) {
                    continue;
                }
                if (joined.length() > 0) {
                    joined.append('\n');
                }
                joined.append(one);
            }
            cue.text = joined.toString();
            push(cue);
        }
    }

    /** MicroDVD: {startFrame}{endFrame}text, with the frame rate on the first line. */
    private void parseMicroDvd(String text) {
        double fps = 23.976;
        String[] lines = text.split("\n");
        boolean first = true;
        for (String raw : lines) {
            String line = raw.trim();
            Matcher m = MICRODVD.matcher(line);
            if (!m.matches()) {
                continue;
            }
            long startFrame;
            long endFrame;
            try {
                startFrame = Long.parseLong(m.group(1));
                endFrame = Long.parseLong(m.group(2));
            } catch (NumberFormatException e) {
                continue;
            }
            String body = m.group(3);
            if (first) {
                first = false;
                if (startFrame <= 1 && endFrame <= 1 && body.trim().matches("\\d+(\\.\\d+)?")) {
                    try {
                        fps = Double.parseDouble(body.trim());
                    } catch (NumberFormatException ignored) {
                    }
                    if (fps <= 1 || fps > 120) {
                        fps = 23.976;
                    }
                    continue;
                }
            }
            Cue cue = new Cue();
            cue.start = (long) (startFrame * 1000.0 / fps);
            cue.end = (long) (endFrame * 1000.0 / fps);
            String clean = body.replace("|", "\n");
            StringBuilder joined = new StringBuilder();
            for (String row : clean.split("\n")) {
                String one = strip(row);
                if (one.length() == 0) {
                    continue;
                }
                if (joined.length() > 0) {
                    joined.append('\n');
                }
                joined.append(one);
            }
            cue.text = joined.toString();
            push(cue);
        }
    }

    /** SubViewer and SBV: a timing pair on one line, then the text under it. */
    private void parseTimePairs(String text) {
        String[] lines = text.split("\n");
        Cue cue = null;
        for (String raw : lines) {
            String line = raw.trim();
            Matcher m = TIME_PAIR.matcher(line);
            if (m.matches()) {
                if (cue != null) {
                    push(cue);
                }
                cue = new Cue();
                cue.start = time(m.group(1));
                cue.end = time(m.group(2));
                String rest = strip(m.group(3));
                if (rest.length() > 0) {
                    cue.text = rest;
                }
                continue;
            }
            if (cue == null) {
                continue;
            }
            if (line.length() == 0) {
                push(cue);
                cue = null;
                continue;
            }
            String clean = strip(line);
            if (clean.length() > 0) {
                cue.text = cue.text.length() == 0 ? clean : cue.text + "\n" + clean;
            }
        }
        if (cue != null) {
            push(cue);
        }
    }

    /** SAMI: <SYNC Start=1000><P Class=ENCC>text, with an empty SYNC closing each line. */
    private void parseSami(String text) {
        Matcher m = SAMI_SYNC.matcher(text);
        Cue open = null;
        while (m.find()) {
            long when;
            try {
                when = Long.parseLong(m.group(1));
            } catch (NumberFormatException e) {
                continue;
            }
            String body = m.group(2) == null ? "" : m.group(2);
            body = body.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("(?i)</p>", "\n");
            StringBuilder clean = new StringBuilder();
            for (String row : body.split("\n")) {
                String one = strip(row);
                if (one.length() == 0) {
                    continue;
                }
                if (clean.length() > 0) {
                    clean.append('\n');
                }
                clean.append(one);
            }
            String value = clean.toString();
            if (value.length() == 0) {
                if (open != null) {
                    open.end = when;
                    push(open);
                    open = null;
                }
                continue;
            }
            if (open != null) {
                open.end = when;
                push(open);
            }
            open = new Cue();
            open.start = when;
            open.end = when + 3000;
            open.text = value;
        }
        if (open != null) {
            push(open);
        }
    }

    /** LRC lyrics: [mm:ss.xx]line, each line lasting until the next timestamp. */
    private void parseLrc(String text) {
        List<Cue> found = new ArrayList<Cue>();
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.length() == 0 || line.startsWith("[ti:") || line.startsWith("[ar:")
                    || line.startsWith("[al:") || line.startsWith("[by:") || line.startsWith("[offset:")) {
                continue;
            }
            Matcher tag = LRC_TAG.matcher(line);
            List<Long> stamps = new ArrayList<Long>();
            int lastEnd = 0;
            while (tag.find()) {
                try {
                    long minutes = Long.parseLong(tag.group(1));
                    long seconds = Long.parseLong(tag.group(2));
                    String frac = tag.group(3);
                    long millis = 0;
                    if (frac != null) {
                        if (frac.length() == 1) {
                            millis = Long.parseLong(frac) * 100;
                        } else if (frac.length() == 2) {
                            millis = Long.parseLong(frac) * 10;
                        } else {
                            millis = Long.parseLong(frac.substring(0, 3));
                        }
                    }
                    stamps.add(minutes * 60000 + seconds * 1000 + millis);
                } catch (NumberFormatException ignored) {
                }
                lastEnd = tag.end();
            }
            if (stamps.isEmpty()) {
                continue;
            }
            String value = strip(line.substring(lastEnd));
            if (value.length() == 0) {
                continue;
            }
            for (Long stamp : stamps) {
                Cue cue = new Cue();
                cue.start = stamp;
                cue.end = stamp + 3000;
                cue.text = value;
                found.add(cue);
            }
        }
        Collections.sort(found, new Comparator<Cue>() {
            @Override
            public int compare(Cue a, Cue b) {
                return Long.valueOf(a.start).compareTo(Long.valueOf(b.start));
            }
        });
        for (int i = 0; i < found.size(); i++) {
            if (i + 1 < found.size() && found.get(i + 1).start > found.get(i).start) {
                found.get(i).end = found.get(i + 1).start;
            }
            push(found.get(i));
        }
    }

    /** "00:01:42,500" or "1:42.5" or "102.5" as milliseconds. */
    static long time(String value) {
        if (value == null) {
            return 0;
        }
        String clean = value.trim().replace(',', '.').replace('[', ' ').replace(']', ' ')
                .trim();
        if (clean.length() == 0) {
            return 0;
        }
        long ms = 0;
        String[] parts = clean.split(":");
        try {
            for (int i = 0; i < parts.length; i++) {
                double part = Double.parseDouble(parts[i].trim());
                ms = (long) (ms * 60 + part * 1000);
            }
        } catch (Exception ignored) {
            return 0;
        }
        return ms;
    }

    private void push(Cue cue) {
        if (cue == null) {
            return;
        }
        if (cue.end <= cue.start) {
            cue.end = cue.start + 2000;
        }
        if (cue.text != null && cue.text.trim().length() > 0) {
            cues.add(cue);
        }
    }

    /** Tags the formats allow inside a line: <i>, {\an8} and friends, plus entities. */
    private static String strip(String line) {
        String out = line.replaceAll("\\{[^}]*\\}", "");
        out = out.replaceAll("<[^>]*>", "");
        out = entities(out);
        return out.trim();
    }

    private static String entities(String value) {
        if (value.indexOf('&') < 0) {
            return value;
        }
        String out = value.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
        Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]+);").matcher(out);
        StringBuffer buffer = new StringBuffer();
        while (m.find()) {
            try {
                int code = Integer.parseInt(m.group(2), m.group(1).length() > 0 ? 16 : 10);
                m.appendReplacement(buffer, Matcher.quoteReplacement(
                        new String(Character.toChars(code))));
            } catch (Throwable e) {
                m.appendReplacement(buffer, Matcher.quoteReplacement(m.group()));
            }
        }
        m.appendTail(buffer);
        return buffer.toString();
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
        List<File> all = candidates(item);
        return all.isEmpty() ? null : all.get(0);
    }

    private static final String[] SIDECAR_EXTS = {".srt", ".vtt", ".ass", ".ssa", ".sub",
            ".smi", ".sami", ".sbv", ".lrc", ".ttml", ".dfxp", ".srt.gz", ".vtt.gz"};

    /** Every subtitle file in the video's folder that starts with the video's name. */
    static List<File> candidates(MediaItem item) {
        List<File> out = new ArrayList<File>();
        if (item == null || item.path == null || item.path.length() == 0) {
            return out;
        }
        File video = new File(item.path);
        String base = video.getName();
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        File folder = video.getParentFile();
        if (folder == null) {
            return out;
        }
        String[] languages = {"", ".en", ".eng", ".english", ".hi", ".hin"};
        for (String language : languages) {
            for (String ext : SIDECAR_EXTS) {
                File candidate = new File(folder, base + language + ext);
                if (candidate.exists() && candidate.length() > 0 && !out.contains(candidate)) {
                    out.add(candidate);
                }
            }
        }
        File[] files = folder.listFiles();
        if (files != null) {
            java.util.Arrays.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            for (File file : files) {
                if (supported(file.getName()) && file.getName().startsWith(base)
                        && file.length() > 0 && !out.contains(file)) {
                    out.add(file);
                }
            }
        }
        return out;
    }

}
