package com.everythingmoe.app;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Many sites describe their video with a DASH manifest instead of handing over a file: it
 * lists the picture at several sizes and the sound as a separate track, each cut into
 * numbered parts. This reads that list, fetches the parts of the size that was asked for,
 * and joins the picture and the sound into one file.
 */
final class Dash {

    private static final int BATCH = 4;
    private static final int LIMIT = 20000;

    private static final Pattern TOKEN = Pattern.compile(
            "\\$(RepresentationID|Number|Time|Bandwidth)(?:%0(\\d+)d)?\\$");

    static final class Rep {
        String id = "";
        String mime = "";
        int height;
        long bandwidth;
        String base = "";
        String init = "";
        boolean whole;
        final List<String> parts = new ArrayList<String>();
    }

    static final class Manifest {
        long seconds;
        final List<Rep> video = new ArrayList<Rep>();
        final List<Rep> audio = new ArrayList<Rep>();
    }

    private static final class Template {
        String media = "";
        String init = "";
        long startNumber;
        boolean hasStart;
        long duration;
        long timescale;
        long offset;
        final List<long[]> timeline = new ArrayList<long[]>();

        void copyFrom(Template other) {
            media = other.media;
            init = other.init;
            startNumber = other.startNumber;
            hasStart = other.hasStart;
            duration = other.duration;
            timescale = other.timescale;
            offset = other.offset;
            timeline.addAll(other.timeline);
        }

        void takeFrom(Template other) {
            if (other.media.length() > 0) {
                media = other.media;
            }
            if (other.init.length() > 0) {
                init = other.init;
            }
            if (other.hasStart) {
                startNumber = other.startNumber;
                hasStart = true;
            }
            if (other.duration > 0) {
                duration = other.duration;
            }
            if (other.timescale > 0) {
                timescale = other.timescale;
            }
            if (other.offset > 0) {
                offset = other.offset;
            }
            if (!other.timeline.isEmpty()) {
                timeline.clear();
                timeline.addAll(other.timeline);
            }
        }
    }

    private Dash() {
    }

    /** Reads the manifest into the picture and sound tracks it offers. */
    static Manifest read(String text, String url) throws IOException {
        Manifest out = new Manifest();
        Rep adapt = null;
        Rep current = null;
        Template adaptTemplate = null;
        Template repTemplate = null;
        String adaptBase = "";
        String repBase = "";
        boolean whole = false;
        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            parser.setInput(new StringReader(text));
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                String tag = parser.getName();
                if (event == XmlPullParser.START_TAG) {
                    if (tag.equals("MPD")) {
                        long span = seconds(parser.getAttributeValue(null,
                                "mediaPresentationDuration"));
                        if (span > 0) {
                            out.seconds = span;
                        }
                    } else if (tag.equals("Period")) {
                        long span = seconds(parser.getAttributeValue(null, "duration"));
                        if (span > 0) {
                            out.seconds = span;
                        }
                        adapt = null;
                        adaptTemplate = null;
                        adaptBase = "";
                    } else if (tag.equals("AdaptationSet")) {
                        adapt = new Rep();
                        adapt.mime = value(parser.getAttributeValue(null, "mimeType"));
                        if (adapt.mime.length() == 0) {
                            adapt.mime = value(parser.getAttributeValue(null, "contentType"));
                        }
                        adapt.height = (int) number(parser.getAttributeValue(null, "height"));
                        adaptTemplate = null;
                        adaptBase = "";
                    } else if (tag.equals("Representation")) {
                        current = new Rep();
                        current.id = value(parser.getAttributeValue(null, "id"));
                        current.mime = value(parser.getAttributeValue(null, "mimeType"));
                        current.height = (int) number(parser.getAttributeValue(null, "height"));
                        current.bandwidth = number(parser.getAttributeValue(null, "bandwidth"));
                        if (current.mime.length() == 0 && adapt != null) {
                            current.mime = adapt.mime;
                        }
                        if (current.height == 0 && adapt != null) {
                            current.height = adapt.height;
                        }
                        repTemplate = null;
                        repBase = "";
                        whole = false;
                    } else if (tag.equals("BaseURL")) {
                        String base = parser.nextText().trim();
                        if (current != null) {
                            repBase = base;
                        } else {
                            adaptBase = base;
                        }
                    } else if (tag.equals("SegmentTemplate")) {
                        if (current != null) {
                            repTemplate = template(parser);
                        } else {
                            adaptTemplate = template(parser);
                        }
                    } else if (tag.equals("SegmentList")) {
                        if (current != null) {
                            list(parser, current);
                        }
                    } else if (tag.equals("SegmentBase")) {
                        whole = current != null;
                    }
                } else if (event == XmlPullParser.END_TAG) {
                    if (tag.equals("Representation") && current != null) {
                        finish(out, current, adapt, adaptTemplate, repTemplate, url,
                                adaptBase, repBase, whole);
                        current = null;
                        repTemplate = null;
                    } else if (tag.equals("AdaptationSet")) {
                        adapt = null;
                        adaptTemplate = null;
                        adaptBase = "";
                    }
                }
                event = parser.next();
            }
        } catch (XmlPullParserException e) {
            throw new IOException("The stream list cannot be read");
        }
        return out;
    }

    private static void finish(Manifest out, Rep rep, Rep adapt, Template outer, Template inner,
            String url, String adaptBase, String repBase, boolean whole) {
        String base = url;
        if (adaptBase.length() > 0) {
            base = Hls.resolve(base, adaptBase);
        }
        if (repBase.length() > 0) {
            base = Hls.resolve(base, repBase);
        }
        rep.base = base;
        Template template = new Template();
        if (outer != null) {
            template.copyFrom(outer);
        }
        if (inner != null) {
            template.takeFrom(inner);
        }
        if (!template.hasStart) {
            template.startNumber = 1;
        }
        if (template.timescale <= 0) {
            template.timescale = 1;
        }
        if (template.init.length() > 0) {
            rep.init = Hls.resolve(base, expand(template.init, rep, 0, 0));
        }
        if (!template.timeline.isEmpty()) {
            long time = 0;
            for (long[] row : template.timeline) {
                long start = row[0] >= 0 ? row[0] : time;
                long step = row[1];
                long repeat = row[2];
                if (repeat < 0) {
                    // A repeat without a count runs to the end of the presentation.
                    repeat = out.seconds > 0
                            ? (out.seconds * template.timescale - start) / step - 1 : 0;
                }
                if (repeat < 0) {
                    repeat = 0;
                }
                if (step <= 0) {
                    continue;
                }
                for (long i = 0; i <= repeat && rep.parts.size() < LIMIT; i++) {
                    long number = template.startNumber + rep.parts.size();
                    rep.parts.add(Hls.resolve(base,
                            expand(template.media, rep, start + i * step, number)));
                }
                time = start + (repeat + 1) * step;
            }
        } else if (template.media.length() > 0 && template.duration > 0 && out.seconds > 0) {
            long count = (out.seconds * template.timescale + template.duration - 1)
                    / template.duration;
            if (count > LIMIT) {
                count = LIMIT;
            }
            for (long i = 0; i < count; i++) {
                long number = template.startNumber + i;
                long time = template.offset + i * template.duration;
                rep.parts.add(Hls.resolve(base, expand(template.media, rep, time, number)));
            }
        } else if (rep.parts.isEmpty() && base.length() > 0 && !base.equals(url)) {
            // One whole file holds both tracks, so there is nothing to join.
            rep.whole = true;
            rep.parts.add(base);
        }
        if (rep.parts.isEmpty()) {
            return;
        }
        String mime = rep.mime.toLowerCase(Locale.US);
        boolean picture = mime.startsWith("video")
                || (mime.length() == 0 && rep.height > 0);
        boolean sound = mime.startsWith("audio")
                || (mime.length() == 0 && rep.height == 0);
        if (picture) {
            out.video.add(rep);
        } else if (sound) {
            out.audio.add(rep);
        }
    }

    private static Template template(XmlPullParser parser)
            throws IOException, XmlPullParserException {
        Template out = new Template();
        out.media = value(parser.getAttributeValue(null, "media"));
        out.init = value(parser.getAttributeValue(null, "initialization"));
        String start = parser.getAttributeValue(null, "startNumber");
        if (start != null) {
            out.hasStart = true;
            out.startNumber = number(start);
        }
        out.duration = number(parser.getAttributeValue(null, "duration"));
        out.timescale = number(parser.getAttributeValue(null, "timescale"));
        out.offset = number(parser.getAttributeValue(null, "presentationTimeOffset"));
        int depth = parser.getDepth();
        int event = parser.next();
        while (event != XmlPullParser.END_DOCUMENT
                && !(event == XmlPullParser.END_TAG && parser.getDepth() == depth)) {
            if (event == XmlPullParser.START_TAG && "S".equals(parser.getName())) {
                String at = parser.getAttributeValue(null, "t");
                long time = at == null ? -1 : number(at);
                long step = number(parser.getAttributeValue(null, "d"));
                String reps = parser.getAttributeValue(null, "r");
                long repeat = reps == null ? 0 : number(reps);
                out.timeline.add(new long[]{time, step, repeat});
            }
            event = parser.next();
        }
        return out;
    }

    private static void list(XmlPullParser parser, Rep rep)
            throws IOException, XmlPullParserException {
        int depth = parser.getDepth();
        int event = parser.next();
        while (event != XmlPullParser.END_DOCUMENT
                && !(event == XmlPullParser.END_TAG && parser.getDepth() == depth)) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if (tag.equals("SegmentURL")) {
                    String media = parser.getAttributeValue(null, "media");
                    if (media != null && media.length() > 0) {
                        rep.parts.add(media);
                    }
                } else if (tag.equals("Initialization")) {
                    String source = parser.getAttributeValue(null, "sourceURL");
                    if (source != null && source.length() > 0) {
                        rep.init = source;
                    }
                }
            }
            event = parser.next();
        }
    }

    private static String expand(String pattern, Rep rep, long time, long number) {
        if (pattern.length() == 0) {
            return "";
        }
        Matcher matcher = TOKEN.matcher(pattern);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String name = matcher.group(1);
            long value = name.equals("RepresentationID") ? 0
                    : name.equals("Number") ? number
                    : name.equals("Time") ? time : rep.bandwidth;
            String text;
            if (name.equals("RepresentationID")) {
                text = rep.id;
            } else if (matcher.group(2) != null) {
                text = String.format(Locale.US, "%0" + matcher.group(2) + "d", value);
            } else {
                text = String.valueOf(value);
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(text));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static long seconds(String iso) {
        if (iso == null || iso.length() < 2) {
            return 0;
        }
        double total = 0;
        int i = 0;
        while (i < iso.length()) {
            char c = iso.charAt(i);
            if (c != 'P' && c != 'T') {
                i++;
                continue;
            }
            i++;
            double number = 0;
            boolean seen = false;
            while (i < iso.length()) {
                char digit = iso.charAt(i);
                if (digit >= '0' && digit <= '9') {
                    number = number * 10 + (digit - '0');
                    seen = true;
                    i++;
                } else if (digit == '.') {
                    double scale = 0.1;
                    i++;
                    while (i < iso.length() && iso.charAt(i) >= '0' && iso.charAt(i) <= '9') {
                        number += (iso.charAt(i) - '0') * scale;
                        scale /= 10;
                        i++;
                    }
                } else {
                    break;
                }
            }
            if (!seen) {
                continue;
            }
            char unit = i < iso.length() ? iso.charAt(i) : 'S';
            i++;
            if (unit == 'H') {
                total += number * 3600;
            } else if (unit == 'M') {
                total += number * 60;
            } else if (unit == 'S') {
                total += number;
            }
        }
        return (long) total;
    }

    private static String value(String text) {
        return text == null ? "" : text.trim();
    }

    private static long number(String text) {
        if (text == null) {
            return 0;
        }
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The picture track that matches the height asked for, or the sharpest one. */
    static Rep choose(List<Rep> reps, int height) {
        Rep best = null;
        for (Rep rep : reps) {
            if (height > 0 && rep.height != height) {
                continue;
            }
            if (best == null || rep.bandwidth > best.bandwidth) {
                best = rep;
            }
        }
        if (best == null && height > 0) {
            return choose(reps, 0);
        }
        return best;
    }

    /** Fetches the chosen picture and its sound and writes them out as one file. */
    static void fetch(Downloads.Job job, String url, File target) throws IOException {
        String text = Hls.text(job, url);
        Manifest manifest = read(text, url);
        Rep video = choose(manifest.video, job.height);
        if (video == null) {
            throw new IOException("The stream list has no picture");
        }
        Rep audio = choose(manifest.audio, 0);
        if (video.whole) {
            job.total = 0;
            download(job, video, target);
            job.mime = "video/mp4";
            return;
        }
        boolean join = audio != null && !audio.parts.isEmpty();
        job.total = video.parts.size() + (join ? audio.parts.size() : 0);
        job.done = 0;
        File picture = new File(target.getPath() + ".v");
        File sound = new File(target.getPath() + ".a");
        download(job, video, picture);
        if (!join) {
            if (!picture.renameTo(target)) {
                throw new IOException("Could not write the file");
            }
            return;
        }
        download(job, audio, sound);
        job.state = "merging";
        job.speed = 0;
        Downloads.progress();
        try {
            Mp4Mux.mux(picture, sound, target);
        } finally {
            picture.delete();
            sound.delete();
        }
    }

    private static void download(Downloads.Job job, Rep rep, File target) throws IOException {
        OutputStream out = new FileOutputStream(target);
        try {
            if (rep.init.length() > 0) {
                out.write(Hls.read(job, rep.init, null));
            }
            int span = job.connections > 0 ? job.connections : BATCH;
            long written = 0;
            long rateAt = System.currentTimeMillis();
            long rateBytes = 0;
            for (int at = 0; at < rep.parts.size(); at += span) {
                if (job.cancelled) {
                    throw new IOException("cancelled");
                }
                if (job.paused) {
                    throw new Segments.Paused();
                }
                int end = Math.min(rep.parts.size(), at + span);
                int count = end - at;
                final byte[][] slots = new byte[count][];
                final Throwable[] errors = new Throwable[1];
                List<Thread> workers = new ArrayList<Thread>();
                for (int i = 0; i < count; i++) {
                    final String part = rep.parts.get(at + i);
                    final int slot = i;
                    Thread worker = Bg.thread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                slots[slot] = Hls.read(job, part, null);
                            } catch (Throwable e) {
                                synchronized (errors) {
                                    if (errors[0] == null) {
                                        errors[0] = e;
                                    }
                                }
                            }
                        }
                    }, "dash-part");
                    worker.start();
                    workers.add(worker);
                }
                for (Thread worker : workers) {
                    try {
                        worker.join();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("interrupted");
                    }
                }
                synchronized (errors) {
                    if (errors[0] instanceof IOException) {
                        throw (IOException) errors[0];
                    }
                    if (errors[0] instanceof RuntimeException) {
                        throw (RuntimeException) errors[0];
                    }
                    if (errors[0] != null) {
                        throw new IOException(errors[0].getMessage() == null
                                ? "A part of the stream did not arrive"
                                : errors[0].getMessage());
                    }
                }
                for (int i = 0; i < count; i++) {
                    if (slots[i] == null) {
                        throw new IOException("A part of the stream did not arrive");
                    }
                    out.write(slots[i]);
                    written += slots[i].length;
                }
                job.done += count;
                long nowAt = System.currentTimeMillis();
                if (nowAt - rateAt >= 700) {
                    job.speed = (written - rateBytes) * 1000 / (nowAt - rateAt);
                    rateBytes = written;
                    rateAt = nowAt;
                }
                Downloads.progress();
            }
        } finally {
            try {
                out.close();
            } catch (Exception ignored) {
            }
        }
    }
}
