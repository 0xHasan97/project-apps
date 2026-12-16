package com.everythingmoe.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Splits a file into several range requests so one download can use the whole
 * connection instead of stopping at what a single stream gives. The parts are written
 * straight into their final place in the file, so stopping and starting again resumes
 * where it left off instead of beginning from zero.
 */
final class Segments {

    private static final int CHUNK = 65536;
    /** The largest opening request the video servers answer with the size of the file. */
    private static final int PROBE = 512 * 1024;
    private static final int MAX_TRIES = 5;
    private static final long MIN_PART = 1024 * 1024;

    /** Raised when the user stopped the job on purpose; the file stays for a resume. */
    static final class Paused extends IOException {
        Paused() {
            super("paused");
        }
    }

    private Segments() {
    }

    private static final class Part {
        long start;
        long end;
        volatile long done;

        long length() {
            return end - start + 1;
        }
    }

    private static final class Meta {
        String url = "";
        long total;
        final List<Part> parts = new ArrayList<Part>();

        long done() {
            long sum = 0;
            for (Part part : parts) {
                sum += part.done;
            }
            return sum;
        }

        boolean complete() {
            for (Part part : parts) {
                if (part.done < part.length()) {
                    return false;
                }
            }
            return true;
        }

        void save(File file) {
            try {
                JSONObject json = new JSONObject();
                json.put("url", url);
                json.put("total", total);
                JSONArray array = new JSONArray();
                for (Part part : parts) {
                    JSONObject item = new JSONObject();
                    item.put("start", part.start);
                    item.put("end", part.end);
                    item.put("done", part.done);
                    array.put(item);
                }
                json.put("parts", array);
                FileOutputStream out = new FileOutputStream(file);
                out.write(json.toString().getBytes("UTF-8"));
                out.close();
            } catch (Exception ignored) {
            }
        }

        static Meta load(File file) {
            if (file == null || !file.exists() || file.length() == 0) {
                return null;
            }
            try {
                FileInputStream in = new FileInputStream(file);
                byte[] buffer = new byte[(int) file.length()];
                int read = in.read(buffer);
                in.close();
                JSONObject json = new JSONObject(new String(buffer, 0, Math.max(0, read), "UTF-8"));
                Meta meta = new Meta();
                meta.url = json.optString("url");
                meta.total = json.optLong("total", 0);
                JSONArray array = json.optJSONArray("parts");
                if (meta.total <= 0 || array == null) {
                    return null;
                }
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.getJSONObject(i);
                    Part part = new Part();
                    part.start = item.optLong("start");
                    part.end = item.optLong("end");
                    part.done = item.optLong("done");
                    if (part.end < part.start) {
                        return null;
                    }
                    meta.parts.add(part);
                }
                return meta.parts.isEmpty() ? null : meta;
            } catch (Exception e) {
                return null;
            }
        }
    }

    private static File metaFile(File target) {
        return new File(target.getParentFile(), target.getName() + ".meta");
    }

    /** Bytes already on disk for this target, used when a job is picked up again. */
    static long done(File target) {
        Meta meta = Meta.load(metaFile(target));
        if (meta == null) {
            return target != null && target.exists() ? target.length() : 0;
        }
        return meta.done();
    }

    static void fetch(Downloads.Job job, String url, File target, long base) throws IOException {
        File sidecar = metaFile(target);
        Meta meta = Meta.load(sidecar);
        if (meta != null && !meta.url.equals(url)) {
            sidecar.delete();
            meta = null;
        }
        if (meta != null && target.exists() && target.length() >= meta.total && meta.complete()) {
            sidecar.delete();
            job.done = base + meta.total;
            return;
        }
        if (meta == null) {
            sidecar.delete();
            if (job.connections == 1) {
                // One connection from start to finish: a separate size probe would be a
                // second route, and a link signed for one address can be refused on another.
                HttpURLConnection whole = open(job, url, "bytes=0-");
                int directCode;
                try {
                    directCode = whole.getResponseCode();
                } catch (IOException e) {
                    whole.disconnect();
                    throw e;
                }
                if (directCode == 206 || directCode == 200 || directCode == 203) {
                    long total = directCode == 206
                            ? total(whole.getHeaderField("Content-Range"))
                            : whole.getContentLength();
                    if (total <= 0) {
                        whole.disconnect();
                        throw new IOException("The server did not say how big the file is");
                    }
                    learnTotal(job, url, total);
                    attach(job, whole, target, total, sidecar, base);
                    return;
                }
                whole.disconnect();
                if (directCode == 403 || directCode == 410) {
                    String next = Downloads.renew(job, url);
                    if (next != null) {
                        fetch(job, next, target, base);
                        return;
                    }
                }
                throw new IOException("HTTP " + directCode);
            }
            HttpURLConnection probe = open(job, url, "bytes=0-" + (PROBE - 1));
            int code;
            try {
                code = probe.getResponseCode();
            } catch (IOException e) {
                probe.disconnect();
                throw e;
            }
            if (code == 206) {
                long total = total(probe.getHeaderField("Content-Range"));
                probe.disconnect();
                if (total <= 0) {
                    throw new IOException("The server did not say how big the file is");
                }
                learnTotal(job, url, total);
                meta = split(url, total, job.connections);
                meta.save(sidecar);
            } else if (code == 200 || code == 203) {
                if (probe.getContentLength() > 0) {
                    learnTotal(job, url, probe.getContentLength());
                }
                stream(job, probe, target, base);
                return;
            } else {
                probe.disconnect();
                if (code == 403 || code == 410) {
                    String next = Downloads.renew(job, url);
                    if (next != null) {
                        fetch(job, next, target, base);
                        return;
                    }
                }
                throw new IOException("HTTP " + code);
            }
        }
        if (meta.total > 0) {
            learnTotal(job, url, meta.total);
        }
        try {
            run(job, url, target, meta, sidecar, base);
        } catch (Refused refused) {
            // A link YouTube signs for a web player often only serves the file from the
            // start, so the other parts are told to go away. One stream still works.
            if (job.connections > 1) {
                job.connections = 1;
                sidecar.delete();
                fetch(job, url, target, base);
                return;
            }
            String next = Downloads.renew(job, url);
            if (next == null) {
                throw new IOException("HTTP 403");
            }
            meta.url = next;
            meta.save(sidecar);
            fetch(job, next, target, base);
        }
    }

    /**
     * Records a size the server only reveals once the first request is answered, so the
     * progress row is right for files whose link did not carry a size (a YouTube 360p
     * stream, for one) and for the picture and sound tracks counted together.
     */
    private static void learnTotal(Downloads.Job job, String url, long total) {
        if (job == null || total <= 0) {
            return;
        }
        long beforeTotal = job.total;
        long beforeVideo = job.videoSize;
        long beforeAudio = job.audioSize;
        if (job.kind.equals("youtube")) {
            if (job.audioUrl != null && job.audioUrl.length() > 0
                    && url.equals(job.audioUrl)) {
                job.audioSize = total;
            } else if (url.equals(job.url)) {
                job.videoSize = total;
            }
            job.total = (job.videoSize > 0 ? job.videoSize : 0)
                    + (job.audioUrl != null && job.audioUrl.length() > 0
                    && job.audioSize > 0 ? job.audioSize : 0);
        } else {
            job.total = total;
        }
        if (job.total != beforeTotal || job.videoSize != beforeVideo
                || job.audioSize != beforeAudio) {
            Downloads.progress();
        }
    }

    /** Copies a one-connection answer straight into the file, keeping the sidecar in step. */
    private static void attach(Downloads.Job job, HttpURLConnection connection, File target,
                               long total, File sidecar, long base) throws IOException {
        Meta meta = new Meta();
        meta.url = "";
        meta.total = total;
        Part whole = new Part();
        whole.start = 0;
        whole.end = total - 1;
        meta.parts.add(whole);
        meta.save(sidecar);
        try {
            stream(job, connection, target, base);
        } finally {
            sidecar.delete();
        }
    }

    /** The server turned this request away, though the link has not expired. */
    private static final class Refused extends IOException {
        Refused(String message) {
            super(message);
        }
    }

    private static Meta split(String url, long total, int wanted) {
        Meta meta = new Meta();
        meta.url = url;
        meta.total = total;
        int count = (int) Math.max(1, Math.min(Math.max(1, wanted), total / MIN_PART));
        long each = total / count;
        long start = 0;
        for (int i = 0; i < count; i++) {
            Part part = new Part();
            part.start = start;
            part.end = i == count - 1 ? total - 1 : start + each - 1;
            meta.parts.add(part);
            start = part.end + 1;
        }
        return meta;
    }

    private static void run(final Downloads.Job job, final String url, File target,
            final Meta meta, final File sidecar, long base) throws IOException {
        RandomAccessFile file = new RandomAccessFile(target, "rw");
        try {
            file.setLength(meta.total);
        } finally {
            try {
                file.close();
            } catch (Exception ignored) {
            }
        }
        job.done = base + meta.done();
        final List<IOException> errors =
                Collections.synchronizedList(new ArrayList<IOException>());
        List<Thread> threads = new ArrayList<Thread>();
        for (Part part : meta.parts) {
            if (part.done >= part.length()) {
                continue;
            }
            Thread thread = new Thread(new Worker(job, url, target, part, errors), "segment");
            thread.start();
            threads.add(thread);
        }
        long lastDone = job.done;
        long lastAt = System.currentTimeMillis();
        long savedAt = lastAt;
        while (true) {
            boolean alive = false;
            for (Thread thread : threads) {
                if (thread.isAlive()) {
                    alive = true;
                    break;
                }
            }
            if (!alive) {
                break;
            }
            try {
                Thread.sleep(350);
            } catch (InterruptedException ignored) {
            }
            long now = System.currentTimeMillis();
            if (now - lastAt >= 700) {
                long span = now - lastAt;
                job.speed = span > 0 ? ((job.done - lastDone) * 1000) / span : 0;
                lastDone = job.done;
                lastAt = now;
                Downloads.progress();
            }
            if (now - savedAt >= 2500) {
                savedAt = now;
                meta.save(sidecar);
            }
        }
        for (Thread thread : threads) {
            try {
                thread.join(2000);
            } catch (InterruptedException ignored) {
            }
        }
        job.done = base + meta.done();
        if (job.cancelled) {
            target.delete();
            sidecar.delete();
            throw new IOException("cancelled");
        }
        if (!errors.isEmpty()) {
            meta.save(sidecar);
            throw errors.get(0);
        }
        if (!meta.complete()) {
            meta.save(sidecar);
            throw new Paused();
        }
        sidecar.delete();
    }

    private static final class Worker implements Runnable {
        private final Downloads.Job job;
        private final String url;
        private final File target;
        private final Part part;
        private final List<IOException> errors;

        Worker(Downloads.Job job, String url, File target, Part part, List<IOException> errors) {
            this.job = job;
            this.url = url;
            this.target = target;
            this.part = part;
            this.errors = errors;
        }

        @Override
        public void run() {
            RandomAccessFile file = null;
            try {
                file = new RandomAccessFile(target, "rw");
                int tries = 0;
                byte[] buffer = new byte[CHUNK];
                while (part.done < part.length()) {
                    if (job.cancelled || job.paused) {
                        return;
                    }
                    HttpURLConnection connection = null;
                    try {
                        long from = part.start + part.done;
                        // Every request starts with the beginning of the file, which the servers
                        // always allow, and the bytes before the part are skipped on the wire.
                        connection = open(job, url, "bytes=0-" + part.end);
                        int code = connection.getResponseCode();
                        if (code == 416) {
                            part.done = part.length();
                            return;
                        }
                        if (code == 403 || code == 410) {
                            throw new Refused("HTTP " + code);
                        }
                        if (code != 206 && code != 200) {
                            throw new IOException("HTTP " + code);
                        }
                        InputStream in = connection.getInputStream();
                        file.seek(from);
                        long skip = from;
                        while (skip > 0) {
                            long moved = in.skip(skip);
                            if (moved <= 0) {
                                if (in.read() < 0) {
                                    throw new IOException("The server stopped early");
                                }
                                moved = 1;
                            }
                            skip -= moved;
                        }
                        int read;
                        while ((read = in.read(buffer)) > 0) {
                            if (job.cancelled || job.paused) {
                                return;
                            }
                            long left = part.length() - part.done;
                            if (read > left) {
                                read = (int) left;
                            }
                            if (read <= 0) {
                                break;
                            }
                            file.write(buffer, 0, read);
                            part.done += read;
                            job.done += read;
                        }
                        in.close();
                        if (part.done < part.length()) {
                            throw new IOException("The connection stopped early");
                        }
                    } catch (IOException e) {
                        tries++;
                        if (tries >= MAX_TRIES) {
                            throw e;
                        }
                        try {
                            Thread.sleep(400L * tries);
                        } catch (InterruptedException ignored) {
                        }
                    } finally {
                        if (connection != null) {
                            connection.disconnect();
                        }
                    }
                }
            } catch (IOException e) {
                errors.add(e);
            } finally {
                if (file != null) {
                    try {
                        file.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    /** A server that ignores Range: one stream, start to finish. */
    private static void stream(Downloads.Job job, HttpURLConnection connection, File target,
            long base) throws IOException {
        job.done = base;
        InputStream in = connection.getInputStream();
        OutputStream out = new FileOutputStream(target);
        long lastAt = System.currentTimeMillis();
        long lastDone = base;
        try {
            byte[] buffer = new byte[CHUNK];
            int read;
            while ((read = in.read(buffer)) > 0) {
                if (job.cancelled || job.paused) {
                    throw new IOException(job.cancelled ? "cancelled" : "paused");
                }
                out.write(buffer, 0, read);
                job.done += read;
                long now = System.currentTimeMillis();
                if (now - lastAt > 600) {
                    long span = now - lastAt;
                    job.speed = span > 0 ? ((job.done - lastDone) * 1000) / span : 0;
                    lastDone = job.done;
                    lastAt = now;
                    Downloads.progress();
                }
            }
        } finally {
            try {
                out.close();
            } catch (Exception ignored) {
            }
            try {
                in.close();
            } catch (Exception ignored) {
            }
        }
    }

    static HttpURLConnection open(Downloads.Job job, String url, String range)
            throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(true);
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(60000);
        connection.setRequestProperty("User-Agent",
                job.ua != null && job.ua.length() > 0 ? job.ua : "Mozilla/5.0");
        connection.setRequestProperty("Accept", "*/*");
        connection.setRequestProperty("Accept-Encoding", "identity");
        if (job.source != null && job.source.length() > 0) {
            connection.setRequestProperty("Referer", job.source);
        }
        if (job.cookie != null && job.cookie.length() > 0) {
            connection.setRequestProperty("Cookie", job.cookie);
        }
        if (range != null) {
            connection.setRequestProperty("Range", range);
        }
        return connection;
    }

    private static long total(String contentRange) {
        if (contentRange == null) {
            return -1;
        }
        int slash = contentRange.lastIndexOf('/');
        if (slash < 0) {
            return -1;
        }
        try {
            return Long.parseLong(contentRange.substring(slash + 1).trim());
        } catch (Exception e) {
            return -1;
        }
    }
}