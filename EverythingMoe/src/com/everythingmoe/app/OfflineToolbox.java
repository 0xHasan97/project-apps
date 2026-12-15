package com.everythingmoe.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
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

/**
 * The offline toolbox pack: one zip from a GitHub release, unpacked once into the app's
 * private storage and served to the local WebView from there. Nothing is needed from the
 * network after the unpack finishes.
 */
final class OfflineToolbox {

    static final String DOWNLOAD_URL =
            "https://github.com/0xHasan97/project-apps/releases/download/tools-v1/toolbox-web.zip";
    static final String VERSION = "1";
    /** Exact byte count and SHA-256 of toolbox-web.zip, so a half download is never installed. */
    static final long ZIP_BYTES = 65355285L;
    static final String ZIP_SHA256 =
            "bd75f66baffd2b80ef120db483bfd88a46ece2d021efe1e99c096db88e0af35b";
    static final long INSTALLED_MB = 122;

    interface Listener {
        void onToolboxState();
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
    private static volatile boolean cancel;
    private static Context app;
    private static final List<Listener> listeners = new ArrayList<Listener>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private OfflineToolbox() {
    }

    static File dir(Context context) {
        return new File(context.getFilesDir(), "toolbox");
    }

    static boolean installed(Context context) {
        File folder = dir(context);
        return new File(folder, "index.html").isFile()
                && new File(folder, "assets").isDirectory();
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
        synchronized (OfflineToolbox.class) {
            if (running) {
                return;
            }
            app = context.getApplicationContext();
            running = true;
            stage = 1;
            done = 0;
            total = ZIP_BYTES;
            unpackDone = 0;
            unpackTotal = 0;
            error = "";
            cancel = false;
        }
        changed();
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File zip = fetchZip(app);
                    stage = 2;
                    changed();
                    unpack(app, zip);
                    zip.delete();
                } catch (Cancelled e) {
                    error = "Download cancelled";
                } catch (Throwable e) {
                    error = friendly(e);
                } finally {
                    stage = 0;
                    running = false;
                    cancel = false;
                    changed();
                }
            }
        }, "offline-toolbox");
        worker.setDaemon(true);
        worker.start();
    }

    static void cancelDownload() {
        if (running) {
            cancel = true;
        }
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
        URL current = new URL(address);
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection link = (HttpURLConnection) current.openConnection();
            link.setInstanceFollowRedirects(false);
            link.setConnectTimeout(20000);
            link.setReadTimeout(30000);
            link.setRequestProperty("User-Agent", "EverythingMoe-Toolbox");
            link.setRequestProperty("Accept", "application/zip,application/octet-stream,*/*");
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

    private static File fetchZip(Context context) throws Exception {
        File zip = new File(context.getCacheDir(), "toolbox-web.zip");
        if (zip.exists() && !zip.delete()) {
            throw new IOException("Could not clear the old download.");
        }
        HttpURLConnection link = open(DOWNLOAD_URL);
        long length = link.getContentLength();
        total = length > 0 ? length : ZIP_BYTES;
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
                if (cancel) {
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
            if (cancel) {
                throw new Cancelled();
            }
            if (count != ZIP_BYTES) {
                throw new IOException("The download was incomplete (" + count + " of "
                        + ZIP_BYTES + " bytes). Try again.");
            }
            String sha = hex(digest.digest());
            if (!ZIP_SHA256.equalsIgnoreCase(sha)) {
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

    private static void unpack(Context context, File zip) throws Exception {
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
                    if (cancel) {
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
                            if (cancel) {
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
            if (cancel) {
                throw new Cancelled();
            }
            if (!new File(staging, "index.html").isFile()
                    || !new File(staging, "assets").isDirectory()) {
                throw new IOException("The package was missing its toolbox files.");
            }
            File destination = dir(context);
            deleteTree(destination);
            if (!staging.renameTo(destination)) {
                throw new IOException("Could not move the toolbox into app storage.");
            }
            unpackDone = unpackTotal;
            try {
                FileOutputStream marker = new FileOutputStream(
                        new File(destination, ".installed"));
                try {
                    marker.write((VERSION + "\n" + ZIP_SHA256 + "\n").getBytes("UTF-8"));
                } finally {
                    marker.close();
                }
            } catch (Throwable ignored) {
            }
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
