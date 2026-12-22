package com.everythingmoe.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * A stream that arrives as a playlist of small parts instead of one file. The parts are
 * fetched in order and written past each other into a single file, with the whole list
 * of parts counted as the length of the job so the progress bar reads the whole way.
 * Encrypted parts (AES-128) are opened with the key the playlist names.
 */
final class Hls {

    private static final int BATCH = 4;
    private static final int MAX_PLAYLIST = 4 * 1024 * 1024;

    static final class Variant {
        String url = "";
        String audioUrl = "";
        int height;
        long bandwidth;
        boolean separate;
    }

    private static final class Part {
        String url = "";
        String key = "";
        String iv = "";
        String range = "";
        String map = "";
        String mapRange = "";
        String number = "";
    }

    private Hls() {
    }

    // ------------------------------------------------------------------ playlists

    static String text(Downloads.Job job, String url) throws IOException {
        HttpURLConnection connection = Segments.open(job, url, null);
        try {
            int code = connection.getResponseCode();
            if (code != 200 && code != 206) {
                throw new IOException("The playlist answered " + code);
            }
            InputStream in = connection.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
                if (out.size() > MAX_PLAYLIST) {
                    break;
                }
            }
            in.close();
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            connection.disconnect();
        }
    }

    static boolean isMaster(String text) {
        return text != null && text.contains("#EXT-X-STREAM-INF");
    }

    static List<Variant> variants(String text, String base) {
        List<Variant> list = new ArrayList<Variant>();
        Variant pending = null;
        String[] lines = text.split("\\r?\\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                pending = new Variant();
                String attrs = line.substring("#EXT-X-STREAM-INF:".length());
                pending.bandwidth = number(attr(attrs, "BANDWIDTH"));
                String size = attr(attrs, "RESOLUTION");
                if (size != null) {
                    int x = size.indexOf('x');
                    if (x > 0) {
                        try {
                            pending.height = Integer.parseInt(size.substring(x + 1).trim());
                        } catch (Exception ignored) {
                        }
                    }
                }
                String group = attr(attrs, "AUDIO");
                if (group != null && group.length() > 0) {
                    pending.separate = true;
                    pending.audioUrl = audio(text, base, group);
                }
            } else if (line.length() > 0 && !line.startsWith("#") && pending != null) {
                pending.url = resolve(base, line);
                list.add(pending);
                pending = null;
            }
        }
        return list;
    }

    /** The separate sound track of a variant, named by its AUDIO group. */
    private static String audio(String text, String base, String group) {
        String[] lines = text.split("\\r?\\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (!line.startsWith("#EXT-X-MEDIA:")) {
                continue;
            }
            String attrs = line.substring("#EXT-X-MEDIA:".length());
            String type = attr(attrs, "TYPE");
            String name = attr(attrs, "GROUP-ID");
            String uri = attr(attrs, "URI");
            if (type != null && type.equalsIgnoreCase("AUDIO")
                    && group.equals(name) && uri != null && uri.length() > 0) {
                return resolve(base, uri);
            }
        }
        return "";
    }

    static List<Part> segments(String text, String base) {
        List<Part> list = new ArrayList<Part>();
        String key = "";
        String iv = "";
        String map = "";
        String mapRange = "";
        String range = "";
        String sequence = "0";
        long index = 0;
        String[] lines = text == null ? new String[0] : text.split("\\r?\\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.length() == 0) {
                continue;
            }
            if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                sequence = line.substring("#EXT-X-MEDIA-SEQUENCE:".length()).trim();
                try {
                    index = Long.parseLong(sequence);
                } catch (Exception ignored) {
                }
                continue;
            }
            if (line.startsWith("#EXT-X-KEY:")) {
                String attrs = line.substring("#EXT-X-KEY:".length());
                String method = attr(attrs, "METHOD");
                if (method == null || method.equalsIgnoreCase("NONE")) {
                    key = "";
                    iv = "";
                } else if (method.equalsIgnoreCase("AES-128")) {
                    String uri = attr(attrs, "URI");
                    key = uri == null ? "" : resolve(base, uri);
                    String value = attr(attrs, "IV");
                    iv = value == null ? "" : value;
                }
                continue;
            }
            if (line.startsWith("#EXT-X-MAP:")) {
                String attrs = line.substring("#EXT-X-MAP:".length());
                String uri = attr(attrs, "URI");
                map = uri == null ? "" : resolve(base, uri);
                mapRange = attr(attrs, "BYTERANGE");
                continue;
            }
            if (line.startsWith("#EXT-X-BYTERANGE:")) {
                range = line.substring("#EXT-X-BYTERANGE:".length()).trim();
                continue;
            }
            if (line.startsWith("#")) {
                continue;
            }
            Part part = new Part();
            part.url = resolve(base, line);
            part.key = key;
            part.iv = iv;
            part.map = map;
            part.mapRange = mapRange;
            part.range = range;
            part.number = "" + index;
            list.add(part);
            index++;
            range = "";
        }
        return list;
    }

    // ------------------------------------------------------------------ download

    static void fetch(Downloads.Job job, String url, File target) throws IOException {
        String start = url;
        String index = text(job, url);
        String audioUrl = job.audioUrl == null ? "" : job.audioUrl;
        if (isMaster(index)) {
            List<Variant> found = variants(index, url);
            Variant pick = null;
            for (Variant variant : found) {
                if (variant.height == job.height) {
                    pick = variant;
                    break;
                }
            }
            if (pick == null && !found.isEmpty()) {
                pick = found.get(0);
                for (Variant variant : found) {
                    if (!variant.separate && (pick.separate || variant.height > pick.height)) {
                        pick = variant;
                    }
                }
            }
            if (pick != null) {
                start = pick.url;
                if (audioUrl.length() == 0) {
                    audioUrl = pick.audioUrl;
                }
            }
            index = text(job, start);
        }
        List<Part> parts = segments(index, start);
        if (parts.isEmpty()) {
            throw new IOException("The stream has no parts to fetch");
        }

        // A fragmented stream is already the same layout a normal MP4 player reads,
        // so the parts are joined straight into a .mp4; the older kind arrives as a
        // transport stream and keeps that name.
        boolean fragmented = false;
        for (Part part : parts) {
            if (part.map != null && part.map.length() > 0) {
                fragmented = true;
                break;
            }
        }
        List<Part> sound = new ArrayList<Part>();
        if (audioUrl.length() > 0) {
            try {
                sound = segments(text(job, audioUrl), audioUrl);
            } catch (Exception ignored) {
                sound = new ArrayList<Part>();
            }
            if (!sound.isEmpty() && (sound.get(0).map == null || sound.get(0).map.length() == 0)) {
                fragmented = false;
            }
        }
        job.mime = fragmented ? "video/mp4" : "video/mp2t";
        job.name = rename(job.name, fragmented ? ".mp4" : ".ts");
        job.total = parts.size() + sound.size();
        job.done = 0;

        File video = sound.isEmpty() ? target : new File(target.getPath() + ".v");
        download(job, parts, video);
        if (!sound.isEmpty()) {
            File audio = new File(target.getPath() + ".a");
            try {
                download(job, sound, audio);
                job.state = "merging";
                job.speed = 0;
                Downloads.progress();
                Mp4Mux.mux(video, audio, target);
            } catch (Exception e) {
                // The picture on its own is still better than nothing when the
                // separate sound track will not join.
                if (video.exists() && !target.exists()) {
                    if (!video.renameTo(target)) {
                        throw new IOException("Could not keep the picture");
                    }
                    job.name = rename(job.name, ".ts");
                }
            } finally {
                video.delete();
                audio.delete();
            }
        }
        if (!fragmented) {
            convert(job, target);
        }
    }

    /** The joined transport stream is rewritten as an MP4, which every player can open. */
    private static void convert(Downloads.Job job, File target) {
        job.state = "converting";
        job.speed = 0;
        Downloads.progress();
        File mp4 = new File(target.getPath() + ".mp4");
        boolean done = false;
        try {
            done = Remux.toMp4(target, mp4);
        } catch (Throwable ignored) {
        }
        if (done && mp4.length() > 0) {
            if (target.delete() && mp4.renameTo(target)) {
                job.name = rename(job.name, ".mp4");
                job.mime = "video/mp4";
            } else {
                mp4.delete();
            }
        } else {
            mp4.delete();
        }
    }

    private static void download(Downloads.Job job, List<Part> parts, File target)
            throws IOException {
        OutputStream out = new FileOutputStream(target);
        try {
            String currentMap = null;
            int span = job.connections > 0 ? job.connections : BATCH;
            long written = 0;
            long rateAt = System.currentTimeMillis();
            long rateBytes = 0;
            for (int at = 0; at < parts.size(); at += span) {
                if (job.cancelled) {
                    throw new IOException("cancelled");
                }
                if (job.paused) {
                    throw new Segments.Paused();
                }
                int end = Math.min(parts.size(), at + span);
                int count = end - at;
                List<byte[]> batch = new ArrayList<byte[]>();
                Part head = parts.get(at);
                if (head.map != null && head.map.length() > 0 && !head.map.equals(currentMap)) {
                    batch.add(read(job, head.map, head.mapRange));
                    currentMap = head.map;
                }
                // The parts are independent, so they travel side by side and are only
                // written down in the order the playlist gives.
                final byte[][] slots = new byte[count][];
                final Throwable[] errors = new Throwable[1];
                List<Thread> workers = new ArrayList<Thread>();
                for (int i = 0; i < count; i++) {
                    final Part part = parts.get(at + i);
                    final int slot = i;
                    Thread worker = Bg.thread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                byte[] data = read(job, part.url, part.range);
                                if (part.key.length() > 0) {
                                    data = open(job, part.key, part.iv, part.number, data);
                                }
                                slots[slot] = data;
                            } catch (Throwable e) {
                                synchronized (errors) {
                                    if (errors[0] == null) {
                                        errors[0] = e;
                                    }
                                }
                            }
                        }
                    }, "hls-part");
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

    static byte[] read(Downloads.Job job, String url, String range) throws IOException {
        IOException last = null;
        for (int tries = 0; tries < 4; tries++) {
            HttpURLConnection connection = null;
            try {
                String header = null;
                if (range != null && range.length() > 0) {
                    int comma = range.indexOf(',');
                    String head = comma > 0 ? range.substring(0, comma) : range;
                    int dash = head.indexOf('-');
                    long from = 0;
                    long count = 0;
                    try {
                        from = Long.parseLong(head.substring(0, dash).trim());
                        count = Long.parseLong(head.substring(dash + 1).trim());
                    } catch (Exception ignored) {
                    }
                    if (count > 0) {
                        header = "bytes=" + from + "-" + (from + count - 1);
                    }
                }
                connection = Segments.open(job, url, header);
                int code = connection.getResponseCode();
                if (code != 200 && code != 206) {
                    throw new IOException("A part answered " + code);
                }
                InputStream in = connection.getInputStream();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[32768];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
                in.close();
                return out.toByteArray();
            } catch (IOException e) {
                last = e;
                try {
                    Thread.sleep(300L * (tries + 1));
                } catch (InterruptedException ignored) {
                }
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }
        throw last == null ? new IOException("A part could not be read") : last;
    }

    /** AES-128 in CBC, the only part cipher the format names. */
    private static byte[] open(Downloads.Job job, String keyUrl, String iv, String number,
            byte[] data) {
        try {
            byte[] key = read(job, keyUrl, null);
            byte[] vector = new byte[16];
            String hex = iv == null ? "" : iv.toLowerCase(Locale.US);
            if (hex.startsWith("0x")) {
                hex = hex.substring(2);
            }
            if (hex.length() >= 32) {
                for (int i = 0; i < 16; i++) {
                    vector[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
                }
            } else {
                long seq = 0;
                try {
                    seq = Long.parseLong(number.trim());
                } catch (Exception ignored) {
                }
                for (int i = 0; i < 8; i++) {
                    vector[15 - i] = (byte) ((seq >>> (8 * i)) & 0xff);
                }
            }
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new IvParameterSpec(vector));
            return cipher.doFinal(data);
        } catch (Exception e) {
            return data;
        }
    }

    // ------------------------------------------------------------------ helpers

    /** The name of the file at the end of a link, without its query. */
    static String fileName(String url) {
        if (url == null) {
            return "";
        }
        String path = url;
        int cut = path.indexOf('?');
        if (cut > 0) {
            path = path.substring(0, cut);
        }
        cut = path.indexOf('#');
        if (cut > 0) {
            path = path.substring(0, cut);
        }
        cut = path.lastIndexOf('/');
        if (cut >= 0) {
            path = path.substring(cut + 1);
        }
        try {
            path = URLDecoder.decode(path, "UTF-8");
        } catch (Exception ignored) {
        }
        return path;
    }

    /** Reads the size a plain file has, for the line that offers it. */
    static long length(String referer, String agent, String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(12000);
            if (agent != null && agent.length() > 0) {
                connection.setRequestProperty("User-Agent", agent);
            }
            if (referer != null && referer.length() > 0) {
                connection.setRequestProperty("Referer", referer);
            }
            connection.setRequestProperty("Range", "bytes=0-0");
            int code = connection.getResponseCode();
            if (code == 206) {
                String range = connection.getHeaderField("Content-Range");
                if (range != null) {
                    int slash = range.lastIndexOf('/');
                    if (slash > 0) {
                        return Long.parseLong(range.substring(slash + 1).trim());
                    }
                }
            }
            return connection.getContentLength();
        } catch (Exception e) {
            return -1;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String rename(String name, String extension) {
        if (name == null || name.length() == 0) {
            return "video" + extension;
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return base + extension;
    }

    private static String attr(String line, String name) {
        if (line == null) {
            return null;
        }
        String[] pieces = line.split(",(?=[A-Z0-9-]+=)");
        for (String piece : pieces) {
            int eq = piece.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            if (!piece.substring(0, eq).trim().equalsIgnoreCase(name)) {
                continue;
            }
            String value = piece.substring(eq + 1).trim();
            if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
                value = value.substring(1, value.length() - 1);
            }
            return value;
        }
        return null;
    }

    private static long number(String value) {
        if (value == null) {
            return 0;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    /** A link inside a playlist may be whole, rooted on the host, or relative to the playlist. */
    static String resolve(String base, String reference) {
        String ref = reference.trim();
        if (ref.length() == 0) {
            return base;
        }
        if (ref.startsWith("http://")) {
            // Cleartext streaming is blocked by the app, so a playlist link is dropped.
            return "";
        }
        if (ref.startsWith("https://")) {
            return ref;
        }
        try {
            URL baseUrl = new URL(base);
            if (ref.startsWith("//")) {
                return baseUrl.getProtocol() + ":" + ref;
            }
            return new URL(baseUrl, ref).toString();
        } catch (Exception e) {
            return ref;
        }
    }
}