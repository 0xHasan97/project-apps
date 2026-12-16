package com.everythingmoe.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.json.JSONObject;

/**
 * The offline toolbox pack: one zip from a GitHub release, unpacked once into the app's
 * private storage and served to the local WebView from there. Nothing is needed from the
 * network after the unpack finishes.
 */
final class OfflineToolbox {

    static final String MANIFEST_URL =
            "https://github.com/0xHasan97/project-apps/releases/latest/download/toolbox-manifest.json";
    /** The original unversioned asset is still served to 1.152 installs; never replace it. */
    static final String DOWNLOAD_URL =
            "https://github.com/0xHasan97/project-apps/releases/latest/download/toolbox-web-1.zip";
    static final String VERSION = "1";
    /** Fallback pins for pack version 1 if the manifest cannot be read. */
    static final long ZIP_BYTES = 65355285L;
    static final String ZIP_SHA256 =
            "bd75f66baffd2b80ef120db483bfd88a46ece2d021efe1e99c096db88e0af35b";
    static final long INSTALLED_MB = 122;

    private static final class Pack {
        final int version;
        final long bytes;
        final String sha256;
        final String url;

        Pack(int version, long bytes, String sha256, String url) {
            this.version = version;
            this.bytes = bytes;
            this.sha256 = sha256;
            this.url = url;
        }
    }

    interface Listener {
        void onToolboxState();
    }

    interface DeleteListener {
        void onDeleted(boolean ok);
    }

    private static final class Cancelled extends Exception {
        Cancelled() {
            super("Cancelled");
        }
    }

    static volatile boolean running;
    /** 0 is idle, 1 is downloading the zip, 2 is unpacking it. */
    static volatile int stage;
    static volatile long done;
    static volatile long total = ZIP_BYTES;
    static volatile long unpackDone;
    static volatile long unpackTotal;
    static volatile String error = "";
    private static final java.util.concurrent.atomic.AtomicBoolean cancel =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final List<Listener> listeners = new ArrayList<Listener>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final java.util.concurrent.ExecutorService WORKER =
            java.util.concurrent.Executors.newSingleThreadExecutor(
                    new java.util.concurrent.ThreadFactory() {
                        @Override
                        public Thread newThread(Runnable runnable) {
                            Thread thread = new Thread(runnable, "offline-toolbox");
                            thread.setDaemon(true);
                            return thread;
                        }
                    });

    private OfflineToolbox() {
    }

    static File dir(Context context) {
        return new File(context.getFilesDir(), "toolbox");
    }

    /** Major Chromium version of the system WebView, or 0 when it cannot be read. */
    static int webViewMajor(Context context) {
        try {
            String agent = android.webkit.WebSettings.getDefaultUserAgent(context);
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("Chrome/([0-9]+)").matcher(agent);
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1));
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    static boolean installed(Context context) {
        File folder = dir(context);
        if (!new File(folder, "index.html").isFile()
                || !new File(folder, "assets").isDirectory()) {
            return false;
        }
        return installedMarker(context) != null;
    }

    static String installedVersion(Context context) {
        String[] marker = installedMarker(context);
        return marker == null ? "" : marker[0];
    }

    /** Returns {packVersion, sha256} from the marker, or null when it is missing or invalid. */
    private static String[] installedMarker(Context context) {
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
            if (schema == null || !VERSION.equals(schema.trim())) {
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

    static void addListener(Listener listener) {
        synchronized (listeners) {
            if (!listeners.contains(listener)) {
                listeners.add(listener);
            }
        }
    }

    static void removeListener(Listener listener) {
        synchronized (listeners) {
            listeners.remove(listener);
        }
    }

    private static void changed() {
        final List<Listener> copy;
        synchronized (listeners) {
            copy = new ArrayList<Listener>(listeners);
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                for (Listener one : copy) {
                    one.onToolboxState();
                }
            }
        });
    }

    static void startDownload(Context context) {
        final Context workerContext;
        synchronized (OfflineToolbox.class) {
            if (running) {
                return;
            }
            workerContext = context.getApplicationContext();
            running = true;
            stage = 1;
            done = 0;
            total = ZIP_BYTES;
            unpackDone = 0;
            unpackTotal = 0;
            error = "";
            cancel.set(false);
        }
        changed();
        WORKER.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (freeBytes(workerContext) < 200L * 1024L * 1024L) {
                        throw new IOException("Not enough free space. The toolbox needs about "
                                + "200 MB free while it downloads and unpacks.");
                    }
                    Pack pack = fetchPack();
                    total = pack.bytes;
                    changed();
                    File zip = fetchZip(workerContext, pack);
                    stage = 2;
                    changed();
                    unpack(workerContext, zip, pack);
                    zip.delete();
                } catch (Cancelled e) {
                    error = "Download cancelled";
                } catch (Throwable e) {
                    error = friendly(e);
                } finally {
                    stage = 0;
                    running = false;
                    cancel.set(false);
                    changed();
                }
            }
        });
    }

    static void cancelDownload() {
        if (running) {
            cancel.set(true);
        }
    }

    static void deleteInstalledAsync(Context context, final DeleteListener listener) {
        final Context workerContext = context.getApplicationContext();
        WORKER.execute(new Runnable() {
            @Override
            public void run() {
                final boolean ok = deleteInstalled(workerContext);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        listener.onDeleted(ok);
                    }
                });
            }
        });
    }

    static boolean deleteInstalled(Context context) {
        File trash = new File(context.getFilesDir(), "toolbox.new");
        deleteTree(trash);
        File zip = new File(context.getCacheDir(), "toolbox-web.zip");
        if (zip.exists()) {
            zip.delete();
        }
        return deleteTree(dir(context));
    }

    private static long freeBytes(Context context) {
        try {
            android.os.StatFs stat = new android.os.StatFs(
                    context.getFilesDir().getAbsolutePath());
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
            return "The toolbox could not be installed. Try again.";
        }
        return message;
    }

    private static HttpURLConnection open(String address) throws IOException {
        return open(address, "application/zip,application/octet-stream,*/*");
    }

    private static HttpURLConnection open(String address, String accept) throws IOException {
        URL current = new URL(address);
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection link = (HttpURLConnection) current.openConnection();
            link.setInstanceFollowRedirects(false);
            link.setConnectTimeout(20000);
            link.setReadTimeout(30000);
            link.setRequestProperty("User-Agent", "EverythingMoe-Toolbox");
            link.setRequestProperty("Accept", accept);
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
            if (code != 200) {
                link.disconnect();
                throw new IOException("GitHub answered HTTP " + code + ".");
            }
            return link;
        }
        throw new IOException("Too many redirects while downloading the toolbox.");
    }

    private static Pack fetchPack() throws Exception {
        HttpURLConnection link = null;
        InputStream in = null;
        try {
            link = open(MANIFEST_URL, "application/json,*/*");
            in = new BufferedInputStream(link.getInputStream(), 4096);
            byte[] buffer = new byte[4096];
            java.io.ByteArrayOutputStream collected = new java.io.ByteArrayOutputStream();
            int read;
            while ((read = in.read(buffer)) > 0) {
                collected.write(buffer, 0, read);
                if (collected.size() > 65536) {
                    throw new IOException("The toolbox manifest was too large.");
                }
            }
            JSONObject json = new JSONObject(new String(collected.toByteArray(), "UTF-8"));
            int schema = json.optInt("schema", 0);
            if (schema != 1) {
                throw new IOException("This toolbox needs a newer version of EverythingMoe.");
            }
            int version = json.optInt("version", 0);
            long bytes = json.optLong("bytes", 0);
            String sha = json.optString("sha256", "").trim();
            String url = json.optString("url", "").trim();
            if (version < 1 || bytes < 1024 || bytes > 256L * 1024L * 1024L
                    || sha.length() != 64 || !isHex(sha)
                    || !url.startsWith("https://github.com/0xHasan97/project-apps/releases/")) {
                throw new IOException("The toolbox manifest was not valid.");
            }
            return new Pack(version, bytes, sha, url);
        } catch (IOException e) {
            String message = e.getMessage();
            if (message != null && message.startsWith("This toolbox needs")) {
                throw e;
            }
            return new Pack(1, ZIP_BYTES, ZIP_SHA256, DOWNLOAD_URL);
        } catch (Exception e) {
            return new Pack(1, ZIP_BYTES, ZIP_SHA256, DOWNLOAD_URL);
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

    private static File fetchZip(Context context, Pack pack) throws Exception {
        File zip = new File(context.getCacheDir(), "toolbox-web.zip");
        if (zip.exists() && !zip.delete()) {
            throw new IOException("Could not clear the old download.");
        }
        HttpURLConnection link = open(pack.url);
        long length = link.getContentLength();
        total = length > 0 ? length : pack.bytes;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        InputStream in = null;
        OutputStream out = null;
        try {
            in = new BufferedInputStream(link.getInputStream(), 65536);
            out = new BufferedOutputStream(new FileOutputStream(zip), 65536);
            byte[] buffer = new byte[65536];
            long count = 0;
            long lastNotice = 0;
            int read;
            while ((read = in.read(buffer)) > 0) {
                if (cancel.get()) {
                    throw new Cancelled();
                }
                out.write(buffer, 0, read);
                digest.update(buffer, 0, read);
                count += read;
                done = count;
                long now = System.currentTimeMillis();
                if (now - lastNotice > 250) {
                    lastNotice = now;
                    changed();
                }
            }
            done = count;
            if (cancel.get()) {
                throw new Cancelled();
            }
            if (count != pack.bytes) {
                throw new IOException("The download was incomplete (" + count + " of "
                        + pack.bytes + " bytes). Try again.");
            }
            String sha = hex(digest.digest());
            if (!pack.sha256.equalsIgnoreCase(sha)) {
                throw new IOException("The downloaded package was damaged. Try again.");
            }
            changed();
            return zip;
        } catch (Throwable e) {
            if (zip.exists()) {
                zip.delete();
            }
            throw e;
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
            link.disconnect();
        }
    }

    private static void unpack(Context context, File zip, Pack pack) throws Exception {
        File staging = new File(context.getFilesDir(), "toolbox.new");
        deleteTree(staging);
        if (!staging.mkdirs()) {
            throw new IOException("Could not prepare app storage for the toolbox.");
        }
        try {
            long bytes = 0;
            ZipFile archive = new ZipFile(zip);
            try {
                Enumeration<? extends ZipEntry> scan = archive.entries();
                while (scan.hasMoreElements()) {
                    ZipEntry entry = scan.nextElement();
                    if (!entry.isDirectory() && entry.getSize() > 0) {
                        bytes += entry.getSize();
                    }
                }
                unpackTotal = bytes;
                unpackDone = 0;
                changed();

                String rootPath = staging.getCanonicalPath();
                Enumeration<? extends ZipEntry> entries = archive.entries();
                byte[] buffer = new byte[65536];
                long lastNotice = 0;
                while (entries.hasMoreElements()) {
                    if (cancel.get()) {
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
                        in = new BufferedInputStream(archive.getInputStream(entry), 65536);
                        out = new BufferedOutputStream(new FileOutputStream(target), 65536);
                        int read;
                        while ((read = in.read(buffer)) > 0) {
                            if (cancel.get()) {
                                throw new Cancelled();
                            }
                            out.write(buffer, 0, read);
                            unpackDone += read;
                            long now = System.currentTimeMillis();
                            if (now - lastNotice > 250) {
                                lastNotice = now;
                                changed();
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
                }
            } finally {
                try {
                    archive.close();
                } catch (Throwable ignored) {
                }
            }
            if (cancel.get()) {
                throw new Cancelled();
            }
            if (!new File(staging, "index.html").isFile()
                    || !new File(staging, "assets").isDirectory()) {
                throw new IOException("The package was missing its toolbox files.");
            }
            File marker = new File(staging, ".installed");
            FileOutputStream markerOut = new FileOutputStream(marker);
            try {
                markerOut.write((VERSION + "\n" + pack.version + "\n" + pack.sha256 + "\n")
                        .getBytes("UTF-8"));
            } finally {
                markerOut.close();
            }
            File destination = dir(context);
            deleteTree(destination);
            if (!staging.renameTo(destination)) {
                throw new IOException("Could not move the toolbox into app storage.");
            }
            unpackDone = unpackTotal;
            changed();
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
