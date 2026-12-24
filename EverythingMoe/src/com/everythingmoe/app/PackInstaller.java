package com.everythingmoe.app;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * One download-and-unpack engine for every data pack the app installs (the offline
 * toolbox and the ad and tracker lists). It reads the pack manifest, downloads the zip
 * into a .part file that a later resume continues with a Range request, checks the
 * SHA-256 and the byte count, unpacks into a staging folder, checks the manifest's file
 * count and unpacked bytes when they are listed, writes the .installed marker and
 * swaps the folder in. A stopped download keeps its .part file and sidecar, so the next
 * start resumes instead of beginning from zero.
 */
final class PackInstaller {

    /** The marker schema; markers written by 1.152 use the same number. */
    static final String SCHEMA = "1";

    private static final int TRANSFER = 65536;
    private static final int MANIFEST_MAX = 65536;
    private static final long RECHECK_MS = 30000L;

    interface Listener {
        /** Called on the main thread when the pack state or progress changes. */
        void onPackState();
    }

    interface ManifestCallback {
        /** Called on the main thread with the manifest, or null when it cannot be read. */
        void onManifest(Manifest manifest);
    }

    interface DeleteListener {
        void onDeleted(boolean ok);
    }

    interface LocalListener {
        void onLocal(boolean ok, String error);
    }

    /** What a pack manifest or its built-in fallback says the zip should be. */
    static final class Manifest {
        final int version;
        final long bytes;
        final String sha256;
        final String url;
        /** File count and unpacked bytes; -1 when the manifest does not list them. */
        final int files;
        final long unpacked;

        Manifest(int version, long bytes, String sha256, String url, int files, long unpacked) {
            this.version = version;
            this.bytes = bytes;
            this.sha256 = sha256;
            this.url = url;
            this.files = files;
            this.unpacked = unpacked;
        }
    }

    /** Raised when the user stopped the job on purpose; the .part file stays for a resume. */
    private static final class Cancelled extends Exception {
        Cancelled() {
            super("Cancelled");
        }
    }

    /** Raised when the manifest schema is newer than this build understands. */
    private static final class NeedsNewer extends IOException {
        NeedsNewer(String message) {
            super(message);
        }
    }

    /** One pack: where its manifest lives, where it unpacks, and its current job state. */
    static final class Pack {
        final String id;
        final String folder;
        final String manifestUrl;
        final String allowedUrl;
        final long minBytes;
        final long maxBytes;
        final long freeBytesNeeded;
        final Manifest fallback;
        final String[] requiredFiles;
        final String[] requiredDirs;
        final String newerMessage;

        volatile boolean running;
        /** 0 is idle, 1 is downloading the zip, 2 is unpacking it. */
        volatile int stage;
        volatile long done;
        volatile long total;
        volatile long unpackDone;
        volatile long unpackTotal;
        volatile String error = "";
        volatile Manifest latest;
        private volatile long checkedAt;
        private final AtomicBoolean cancel = new AtomicBoolean(false);
        private final List<Listener> listeners = new ArrayList<Listener>();

        Pack(String id, String folder, String manifestUrl, String allowedUrl,
             long minBytes, long maxBytes, long freeBytesNeeded, Manifest fallback,
             String[] requiredFiles, String[] requiredDirs, String newerMessage) {
            this.id = id;
            this.folder = folder;
            this.manifestUrl = manifestUrl;
            this.allowedUrl = allowedUrl;
            this.minBytes = minBytes;
            this.maxBytes = maxBytes;
            this.freeBytesNeeded = freeBytesNeeded;
            this.fallback = fallback;
            this.requiredFiles = requiredFiles;
            this.requiredDirs = requiredDirs;
            this.newerMessage = newerMessage;
        }

        File dir(Context context) {
            return new File(context.getFilesDir(), folder);
        }

        File staging(Context context) {
            return new File(context.getFilesDir(), folder + ".new");
        }

        /** The partial zip in the cache; it survives a cancel or a dropped connection. */
        File partFile(Context context) {
            return new File(new File(context.getCacheDir(), "packs"), id + ".part");
        }

        File sidecarFile(Context context) {
            return new File(new File(context.getCacheDir(), "packs"), id + ".part.txt");
        }

        void addListener(Listener listener) {
            synchronized (listeners) {
                if (!listeners.contains(listener)) {
                    listeners.add(listener);
                }
            }
        }

        void removeListener(Listener listener) {
            synchronized (listeners) {
                listeners.remove(listener);
            }
        }

        /** Bytes of a stopped download that the next start will keep. */
        long resumeBytes(Context context) {
            File part = partFile(context);
            File sidecar = sidecarFile(context);
            if (!part.isFile() || !sidecar.isFile() || part.length() <= 0) {
                return 0;
            }
            return part.length();
        }

        void discardPartial(Context context) {
            File part = partFile(context);
            if (part.exists()) {
                part.delete();
            }
            File sidecar = sidecarFile(context);
            if (sidecar.exists()) {
                sidecar.delete();
            }
            error = "";
        }

        boolean installed(Context context) {
            File folder = dir(context);
            for (String name : requiredFiles) {
                if (!new File(folder, name).isFile()) {
                    return false;
                }
            }
            for (String name : requiredDirs) {
                if (!new File(folder, name).isDirectory()) {
                    return false;
                }
            }
            return installedMarker(context) != null;
        }

        String installedVersion(Context context) {
            String[] marker = installedMarker(context);
            return marker == null ? "" : marker[0];
        }

        String installedSha(Context context) {
            String[] marker = installedMarker(context);
            return marker == null ? "" : marker[1];
        }

        /** Returns {packVersion, sha256} from the marker, or null when it is missing or invalid. */
        String[] installedMarker(Context context) {
            File marker = new File(dir(context), ".installed");
            if (!marker.isFile()) {
                return null;
            }
            BufferedReader reader = null;
            try {
                reader = new BufferedReader(new InputStreamReader(
                        new FileInputStream(marker), "UTF-8"));
                String schema = reader.readLine();
                String line2 = reader.readLine();
                String line3 = reader.readLine();
                if (schema == null || !SCHEMA.equals(schema.trim())) {
                    return null;
                }
                String packVersion;
                String sha;
                if (line3 != null) {
                    packVersion = line2 == null ? "" : line2.trim();
                    sha = line3.trim();
                } else {
                    // Markers written by 1.152 have two lines: schema and sha.
                    packVersion = "1";
                    sha = line2 == null ? "" : line2.trim();
                }
                if (packVersion.length() == 0 || sha.length() != 64 || !isHex(sha)) {
                    return null;
                }
                return new String[]{packVersion, sha};
            } catch (Throwable e) {
                return null;
            } finally {
                if (reader != null) {
                    try {
                        reader.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        /** Fetches the manifest in the background and hands it to the callback on the main thread. */
        void check(final Context context, final ManifestCallback callback) {
            final Context app = context.getApplicationContext();
            long now = System.currentTimeMillis();
            if (checkedAt > 0 && now - checkedAt < RECHECK_MS) {
                postManifest(callback, latest);
                return;
            }
            Bg.io(new Runnable() {
                @Override
                public void run() {
                    Manifest found = null;
                    try {
                        found = fetchManifest(app, Pack.this);
                    } catch (Throwable ignored) {
                    }
                    if (found != null) {
                        latest = found;
                    }
                    checkedAt = System.currentTimeMillis();
                    postManifest(callback, found);
                }
            });
        }

        void start(Context context) {
            final Context workerContext;
            synchronized (this) {
                if (running) {
                    return;
                }
                workerContext = context.getApplicationContext();
                running = true;
                stage = 1;
                done = 0;
                total = fallback != null ? fallback.bytes : 0;
                unpackDone = 0;
                unpackTotal = 0;
                error = "";
                cancel.set(false);
                long kept = resumeBytes(workerContext);
                if (kept > 0) {
                    done = total > 0 ? Math.min(kept, total) : kept;
                }
            }
            changed(this);
            Bg.single(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (freeBytes(workerContext) < freeBytesNeeded) {
                            throw new IOException("Not enough free space. The pack needs about "
                                    + (freeBytesNeeded / (1024L * 1024L))
                                    + " MB free while it downloads and unpacks.");
                        }
                        Manifest manifest = fetch(workerContext, Pack.this);
                        latest = manifest;
                        total = manifest.bytes;
                        synchronized (Pack.this) {
                            if (done > total) {
                                done = 0;
                            }
                        }
                        changed(Pack.this);
                        File zip = download(workerContext, Pack.this, manifest);
                        stage = 2;
                        changed(Pack.this);
                        unpack(workerContext, Pack.this, zip, manifest);
                        zip.delete();
                        sidecarFile(workerContext).delete();
                    } catch (Cancelled e) {
                        error = "Download stopped. Resume continues from where it left off.";
                    } catch (Throwable e) {
                        error = friendly(e);
                    } finally {
                        stage = 0;
                        running = false;
                        cancel.set(false);
                        changed(Pack.this);
                    }
                }
            });
        }

        void cancel() {
            if (running) {
                cancel.set(true);
            }
        }

        void deleteInstalledAsync(Context context, final DeleteListener listener) {
            final Context workerContext = context.getApplicationContext();
            Bg.single(new Runnable() {
                @Override
                public void run() {
                    final boolean ok = deleteInstalled(workerContext);
                    if (listener != null) {
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                listener.onDeleted(ok);
                            }
                        });
                    }
                }
            });
        }

        boolean deleteInstalled(Context context) {
            discardPartial(context);
            boolean ok = deleteTree(staging(context));
            ok = deleteTree(dir(context)) && ok;
            return ok;
        }

        /** Installs a zip picked from the phone with the same safe unpack as a download. */
        void installLocalAsync(Context context, final Uri uri, final LocalListener listener) {
            final Context workerContext = context.getApplicationContext();
            synchronized (this) {
                if (running) {
                    if (listener != null) {
                        listener.onLocal(false, "Another pack job is running.");
                    }
                    return;
                }
                running = true;
                stage = 2;
                unpackDone = 0;
                unpackTotal = 0;
                error = "";
                cancel.set(false);
            }
            changed(this);
            Bg.single(new Runnable() {
                @Override
                public void run() {
                    boolean ok = false;
                    String message = "";
                    File local = new File(new File(workerContext.getCacheDir(), "packs"),
                            id + "-local.zip");
                    try {
                        if (freeBytes(workerContext) < freeBytesNeeded) {
                            throw new IOException("Not enough free space. The pack needs about "
                                    + (freeBytesNeeded / (1024L * 1024L))
                                    + " MB free while it unpacks.");
                        }
                        copyUri(workerContext, uri, local, Pack.this);
                        String sha = sha256(local);
                        String version = installedVersion(workerContext);
                        if (version.length() == 0) {
                            version = "1";
                        }
                        unpackZip(workerContext, Pack.this, local, null, version, sha);
                        ok = true;
                    } catch (Cancelled e) {
                        message = "Install stopped.";
                    } catch (Throwable e) {
                        message = friendly(e);
                    } finally {
                        if (local.exists()) {
                            local.delete();
                        }
                        if (!ok) {
                            error = message;
                        }
                        stage = 0;
                        running = false;
                        cancel.set(false);
                        changed(Pack.this);
                    }
                    final boolean done = ok;
                    final String result = message;
                    if (listener != null) {
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                listener.onLocal(done, result);
                            }
                        });
                    }
                }
            });
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private PackInstaller() {
    }

    private static void changed(final Pack pack) {
        final List<Listener> copy;
        synchronized (pack.listeners) {
            copy = new ArrayList<Listener>(pack.listeners);
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                for (Listener one : copy) {
                    one.onPackState();
                }
            }
        });
    }

    private static void postManifest(final ManifestCallback callback, final Manifest manifest) {
        if (callback == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                callback.onManifest(manifest);
            }
        });
    }

    static long freeBytes(Context context) {
        try {
            StatFs stat = new StatFs(context.getFilesDir().getAbsolutePath());
            return stat.getAvailableBytes();
        } catch (Throwable e) {
            return Long.MAX_VALUE;
        }
    }

    private static String friendly(Throwable e) {
        if (e instanceof UnknownHostException || e instanceof ConnectException
                || e instanceof SocketTimeoutException) {
            return "Could not reach GitHub. Check the internet connection and try again.";
        }
        String message = e.getMessage();
        if (message == null || message.length() == 0) {
            return "The pack could not be installed. Try again.";
        }
        return message;
    }

    private static boolean isHex(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F'))) {
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- manifest

    private static Manifest fetch(Context context, Pack pack) throws Exception {
        try {
            return fetchManifest(context, pack);
        } catch (NeedsNewer e) {
            throw e;
        } catch (Exception e) {
            if (pack.fallback == null) {
                throw e;
            }
            return pack.fallback;
        }
    }

    private static Manifest fetchManifest(Context context, Pack pack) throws Exception {
        HttpURLConnection link = null;
        InputStream in = null;
        try {
            link = open(pack.manifestUrl, "application/json,*/*", null);
            int code = link.getResponseCode();
            if (code != 200) {
                throw new IOException("GitHub answered HTTP " + code + ".");
            }
            in = new BufferedInputStream(link.getInputStream(), 4096);
            byte[] buffer = new byte[4096];
            ByteArrayOutputStream collected = new ByteArrayOutputStream();
            int read;
            while ((read = in.read(buffer)) > 0) {
                collected.write(buffer, 0, read);
                if (collected.size() > MANIFEST_MAX) {
                    throw new IOException("The pack manifest was too large.");
                }
            }
            return parseManifest(new String(collected.toByteArray(), "UTF-8"), pack);
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
            if (link != null) {
                link.disconnect();
            }
        }
    }

    static Manifest parseManifest(String text, Pack pack) throws Exception {
        JSONObject json = new JSONObject(text);
        int schema = json.optInt("schema", 0);
        if (schema != 1) {
            throw new NeedsNewer(pack.newerMessage);
        }
        int version = json.optInt("version", 0);
        long bytes = json.optLong("bytes", 0);
        String sha = json.optString("sha256", "").trim();
        String url = json.optString("url", "").trim();
        int files = json.has("files") ? json.optInt("files", -1) : -1;
        long unpacked = json.has("unpacked") ? json.optLong("unpacked", -1) : -1;
        if (version < 1 || bytes < pack.minBytes || bytes > pack.maxBytes
                || sha.length() != 64 || !isHex(sha)
                || !url.startsWith(pack.allowedUrl)
                || (files != -1 && files < 1)
                || (unpacked != -1 && unpacked < 1)) {
            throw new IOException("The pack manifest was not valid.");
        }
        return new Manifest(version, bytes, sha, url, files, unpacked);
    }

    private static HttpURLConnection open(String address, String accept, String range)
            throws IOException {
        URL current = new URL(address);
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection link = (HttpURLConnection) current.openConnection();
            link.setInstanceFollowRedirects(false);
            link.setConnectTimeout(20000);
            link.setReadTimeout(30000);
            link.setRequestProperty("User-Agent", "EverythingMoe-Pack");
            link.setRequestProperty("Accept", accept);
            if (range != null) {
                link.setRequestProperty("Range", range);
            }
            int code = link.getResponseCode();
            if (code >= 300 && code < 400) {
                String next = link.getHeaderField("Location");
                link.disconnect();
                if (next == null || next.length() == 0) {
                    throw new IOException("The download link did not lead anywhere.");
                }
                current = new URL(current, next);
                continue;
            }
            return link;
        }
        throw new IOException("Too many redirects while downloading the pack.");
    }

    // ---------------------------------------------------------------- download

    private static File download(Context context, Pack pack, Manifest manifest)
            throws Exception {
        File part = pack.partFile(context);
        File sidecar = pack.sidecarFile(context);
        File cacheDir = part.getParentFile();
        if (cacheDir != null && !cacheDir.isDirectory() && !cacheDir.mkdirs()) {
            throw new IOException("Could not open the download cache.");
        }
        if (part.exists() && (part.length() > manifest.bytes
                || !readSidecar(sidecar).equalsIgnoreCase(manifest.sha256))) {
            part.delete();
            sidecar.delete();
        }
        long have = part.isFile() ? part.length() : 0;
        if (have == manifest.bytes && have > 0) {
            if (sha256(part).equalsIgnoreCase(manifest.sha256)) {
                pack.done = have;
                changed(pack);
                return part;
            }
            part.delete();
            sidecar.delete();
            have = 0;
        }
        HttpURLConnection link = null;
        InputStream in = null;
        OutputStream out = null;
        try {
            link = open(manifest.url, "application/zip,application/octet-stream,*/*",
                    have > 0 ? "bytes=" + have + "-" : null);
            int code = link.getResponseCode();
            if (code == 416 && have > 0) {
                link.disconnect();
                part.delete();
                sidecar.delete();
                return download(context, pack, manifest);
            }
            if (code != 200 && code != 206) {
                throw new IOException("GitHub answered HTTP " + code + ".");
            }
            boolean append = have > 0 && code == 206;
            if (append) {
                long start = rangeStart(link.getHeaderField("Content-Range"));
                if (start != have) {
                    link.disconnect();
                    in = null;
                    part.delete();
                    sidecar.delete();
                    return download(context, pack, manifest);
                }
            } else {
                have = 0;
            }
            if (!writeSidecar(sidecar, manifest)) {
                throw new IOException("Could not prepare the download cache.");
            }
            in = new BufferedInputStream(link.getInputStream(), TRANSFER);
            out = new BufferedOutputStream(new FileOutputStream(part, append), TRANSFER);
            byte[] buffer = new byte[TRANSFER];
            long count = have;
            pack.done = count;
            pack.total = manifest.bytes;
            long lastNotice = 0;
            int read;
            while ((read = in.read(buffer)) > 0) {
                if (pack.cancel.get()) {
                    throw new Cancelled();
                }
                out.write(buffer, 0, read);
                count += read;
                pack.done = count;
                long now = System.currentTimeMillis();
                if (now - lastNotice > 250) {
                    lastNotice = now;
                    changed(pack);
                }
            }
            out.flush();
            out.close();
            out = null;
            in.close();
            in = null;
            link.disconnect();
            link = null;
            pack.done = count;
            if (pack.cancel.get()) {
                throw new Cancelled();
            }
            if (count < manifest.bytes) {
                throw new IOException("The download stopped early (" + count + " of "
                        + manifest.bytes + " bytes). Resume continues from here.");
            }
            if (count > manifest.bytes) {
                part.delete();
                sidecar.delete();
                throw new IOException("The downloaded package was damaged. Try again.");
            }
            String sha = sha256(part);
            if (!manifest.sha256.equalsIgnoreCase(sha)) {
                part.delete();
                sidecar.delete();
                throw new IOException("The downloaded package was damaged. Try again.");
            }
            changed(pack);
            return part;
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable ignored) {
                }
            }
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
            if (link != null) {
                link.disconnect();
            }
        }
    }

    /** "bytes 100-200/300" -> 100; -1 when the header is missing or not a range. */
    private static long rangeStart(String contentRange) {
        if (contentRange == null) {
            return -1;
        }
        String value = contentRange.trim().toLowerCase(Locale.US);
        if (!value.startsWith("bytes ")) {
            return -1;
        }
        int dash = value.indexOf('-');
        if (dash <= 6) {
            return -1;
        }
        try {
            return Long.parseLong(value.substring(6, dash).trim());
        } catch (Exception e) {
            return -1;
        }
    }

    private static boolean writeSidecar(File sidecar, Manifest manifest) {
        try {
            FileOutputStream out = new FileOutputStream(sidecar);
            try {
                out.write((manifest.sha256 + "\n" + manifest.url + "\n").getBytes("UTF-8"));
            } finally {
                out.close();
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private static String readSidecar(File sidecar) {
        if (!sidecar.isFile()) {
            return "";
        }
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(sidecar), "UTF-8"));
            String first = reader.readLine();
            return first == null ? "" : first.trim();
        } catch (Throwable e) {
            return "";
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        InputStream in = new BufferedInputStream(new FileInputStream(file), TRANSFER);
        try {
            byte[] buffer = new byte[TRANSFER];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
        } finally {
            in.close();
        }
        return hex(digest.digest());
    }

    // ---------------------------------------------------------------- unpack

    private static void copyUri(Context context, Uri uri, File target, Pack pack)
            throws Exception {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Could not open the download cache.");
        }
        InputStream in = null;
        OutputStream out = null;
        try {
            if (uri != null && "content".equals(uri.getScheme())) {
                in = context.getContentResolver().openInputStream(uri);
            }
            if (in == null) {
                File source = new File(uri == null || uri.getPath() == null
                        ? "" : uri.getPath());
                in = new FileInputStream(source);
            }
            out = new BufferedOutputStream(new FileOutputStream(target), TRANSFER);
            byte[] buffer = new byte[TRANSFER];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) > 0) {
                if (pack.cancel.get()) {
                    throw new Cancelled();
                }
                out.write(buffer, 0, read);
                total += read;
                if (total > pack.maxBytes) {
                    throw new IOException("The file is too large for a toolbox package.");
                }
            }
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception e) {
                }
            }
            if (in != null) {
                try {
                    in.close();
                } catch (Exception e) {
                }
            }
        }
    }

    private static void unpack(Context context, Pack pack, File zip, Manifest manifest)
            throws Exception {
        unpackZip(context, pack, zip, manifest, String.valueOf(manifest.version),
                manifest.sha256);
    }

    private static void unpackZip(Context context, Pack pack, File zip, Manifest manifest,
            String version, String localSha) throws Exception {
        File staging = pack.staging(context);
        deleteTree(staging);
        if (!staging.mkdirs()) {
            throw new IOException("Could not prepare app storage for the pack.");
        }
        try {
            long bytes = 0;
            int files = 0;
            long unpacked = 0;
            ZipFile archive = new ZipFile(zip);
            try {
                Enumeration<? extends ZipEntry> scan = archive.entries();
                while (scan.hasMoreElements()) {
                    ZipEntry entry = scan.nextElement();
                    if (!entry.isDirectory() && entry.getSize() > 0) {
                        bytes += entry.getSize();
                    }
                }
                pack.unpackTotal = bytes;
                pack.unpackDone = 0;
                changed(pack);

                String rootPath = staging.getCanonicalPath();
                Enumeration<? extends ZipEntry> entries = archive.entries();
                byte[] buffer = new byte[TRANSFER];
                long lastNotice = 0;
                while (entries.hasMoreElements()) {
                    if (pack.cancel.get()) {
                        throw new Cancelled();
                    }
                    ZipEntry entry = entries.nextElement();
                    String name = entry.getName().replace('\\', '/');
                    while (name.startsWith("./")) {
                        name = name.substring(2);
                    }
                    while (name.startsWith("/")) {
                        name = name.substring(1);
                    }
                    if (name.length() == 0 || name.startsWith("__MACOSX/")) {
                        continue;
                    }
                    File target = new File(staging, name);
                    String canonical = target.getCanonicalPath();
                    if (!canonical.equals(rootPath)
                            && !canonical.startsWith(rootPath + File.separator)) {
                        throw new IOException("The package tried to write outside its folder.");
                    }
                    if (entry.isDirectory()) {
                        target.mkdirs();
                        continue;
                    }
                    File parent = target.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                        throw new IOException("Could not create a folder inside app storage.");
                    }
                    InputStream in = null;
                    OutputStream out = null;
                    try {
                        in = new BufferedInputStream(archive.getInputStream(entry), TRANSFER);
                        out = new BufferedOutputStream(new FileOutputStream(target), TRANSFER);
                        int read;
                        while ((read = in.read(buffer)) > 0) {
                            if (pack.cancel.get()) {
                                throw new Cancelled();
                            }
                            out.write(buffer, 0, read);
                            unpacked += read;
                            pack.unpackDone += read;
                            long now = System.currentTimeMillis();
                            if (now - lastNotice > 250) {
                                lastNotice = now;
                                changed(pack);
                            }
                        }
                    } finally {
                        if (in != null) {
                            try {
                                in.close();
                            } catch (Throwable ignored) {
                            }
                        }
                        if (out != null) {
                            try {
                                out.close();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    files++;
                }
            } finally {
                try {
                    archive.close();
                } catch (Throwable ignored) {
                }
            }
            if (pack.cancel.get()) {
                throw new Cancelled();
            }
            if (manifest != null && manifest.files >= 0 && files != manifest.files) {
                throw new IOException("The package had " + files + " files, but its manifest "
                        + "lists " + manifest.files + ".");
            }
            if (manifest != null && manifest.unpacked >= 0 && unpacked != manifest.unpacked) {
                throw new IOException("The package unpacked to " + unpacked + " bytes, but its "
                        + "manifest lists " + manifest.unpacked + ".");
            }
            for (String name : pack.requiredFiles) {
                if (!new File(staging, name).isFile()) {
                    throw new IOException("The package was missing " + name + ".");
                }
            }
            for (String name : pack.requiredDirs) {
                if (!new File(staging, name).isDirectory()) {
                    throw new IOException("The package was missing its " + name + " folder.");
                }
            }
            File marker = new File(staging, ".installed");
            FileOutputStream markerOut = new FileOutputStream(marker);
            try {
                markerOut.write((SCHEMA + "\n" + version + "\n"
                        + (manifest != null ? manifest.sha256 : localSha) + "\n")
                        .getBytes("UTF-8"));
            } finally {
                markerOut.close();
            }
            File destination = pack.dir(context);
            deleteTree(destination);
            if (!staging.renameTo(destination)) {
                throw new IOException("Could not move the pack into app storage.");
            }
            pack.unpackDone = pack.unpackTotal;
            changed(pack);
        } catch (Throwable e) {
            deleteTree(staging);
            throw e;
        }
    }

    private static boolean deleteTree(File file) {
        if (file == null || !file.exists()) {
            return true;
        }
        boolean ok = true;
        if (file.isDirectory()) {
            File[] kids = file.listFiles();
            if (kids != null) {
                for (File kid : kids) {
                    ok = deleteTree(kid) && ok;
                }
            }
        }
        try {
            if (!file.delete()) {
                ok = false;
            }
        } catch (Throwable e) {
            ok = false;
        }
        return ok;
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte one : bytes) {
            text.append(Character.forDigit((one >> 4) & 15, 16));
            text.append(Character.forDigit(one & 15, 16));
        }
        return text.toString();
    }
}
