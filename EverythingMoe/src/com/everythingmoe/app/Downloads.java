package com.everythingmoe.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Downloads run inside the app: a small queue, live progress, a custom folder and a
 * notification, instead of handing the URL to the system download manager.
 */
final class Downloads {

    static final int NOTIFICATION_ID = 61;
    static final String CHANNEL = "downloads";

    private static final String FILE_NAME = "downloads.json";
    private static final int MAX_HISTORY = 80;

    static final class Job {
        String id = "";
        String url = "";
        String name = "";
        String mime = "";
        String source = "";
        String ua = "";
        String cookie = "";
        long total = -1;
        volatile long done = 0;
        volatile long speed = 0;
        volatile String state = "queued";
        volatile String error = "";
        volatile boolean cancelled = false;
        String savedUri = "";
        String savedName = "";
        long startedAt = 0;
        long endedAt = 0;

        int percent() {
            if (total <= 0) {
                return state.equals("done") ? 100 : 0;
            }
            return (int) Math.min(100, (done * 100) / total);
        }

        boolean finished() {
            return state.equals("done") || state.equals("failed") || state.equals("cancelled");
        }

        JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("id", id);
            json.put("url", url);
            json.put("name", name);
            json.put("mime", mime);
            json.put("source", source);
            json.put("total", total);
            json.put("done", done);
            json.put("state", state);
            json.put("error", error);
            json.put("savedUri", savedUri);
            json.put("savedName", savedName);
            json.put("startedAt", startedAt);
            json.put("endedAt", endedAt);
            return json;
        }

        static Job fromJson(JSONObject json) {
            Job job = new Job();
            job.id = json.optString("id");
            job.url = json.optString("url");
            job.name = json.optString("name");
            job.mime = json.optString("mime");
            job.source = json.optString("source");
            job.total = json.optLong("total", -1);
            job.done = json.optLong("done", 0);
            job.state = json.optString("state", "failed");
            job.error = json.optString("error");
            job.savedUri = json.optString("savedUri");
            job.savedName = json.optString("savedName");
            job.startedAt = json.optLong("startedAt", 0);
            job.endedAt = json.optLong("endedAt", 0);
            if (!job.finished()) {
                job.state = "failed";
                job.error = job.error.length() > 0 ? job.error : "Interrupted";
            }
            return job;
        }
    }

    private static final Object LOCK = new Object();
    private static final List<Job> jobs = new ArrayList<Job>();
    private static final List<Runnable> listeners = new ArrayList<Runnable>();
    private static final ExecutorService pool = Executors.newFixedThreadPool(2);
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Context app;
    private static boolean loaded;
    private static String userAgent = "";

    private Downloads() {
    }

    static void init(Context context) {
        synchronized (LOCK) {
            if (app == null) {
                app = context.getApplicationContext();
            }
            if (loaded) {
                return;
            }
            loaded = true;
            File file = new File(app.getFilesDir(), FILE_NAME);
            if (file.exists()) {
                try {
                    String raw = readFile(file);
                    JSONArray array = new JSONArray(raw);
                    for (int i = 0; i < array.length(); i++) {
                        jobs.add(Job.fromJson(array.getJSONObject(i)));
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    static List<Job> all() {
        synchronized (LOCK) {
            return new ArrayList<Job>(jobs);
        }
    }

    static boolean active() {
        synchronized (LOCK) {
            for (Job job : jobs) {
                if (!job.finished()) {
                    return true;
                }
            }
        }
        return false;
    }

    static int activeCount() {
        int count = 0;
        synchronized (LOCK) {
            for (Job job : jobs) {
                if (!job.finished()) {
                    count++;
                }
            }
        }
        return count;
    }

    static void setUserAgent(String value) {
        if (value != null && value.length() > 0) {
            userAgent = value;
        }
    }

    static void addListener(Runnable listener) {
        synchronized (LOCK) {
            if (!listeners.contains(listener)) {
                listeners.add(listener);
            }
        }
    }

    static void removeListener(Runnable listener) {
        synchronized (LOCK) {
            listeners.remove(listener);
        }
    }

    static void start(Context context, String url, String name, String mime, String source) {
        init(context);
        if (url == null) {
            return;
        }
        String scheme = Uri.parse(url).getScheme();
        scheme = scheme == null ? "" : scheme.toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            Toast.makeText(context, "Only web links can be saved", Toast.LENGTH_SHORT).show();
            return;
        }
        for (Job job : all()) {
            if (!job.finished() && job.url.equals(url)) {
                Toast.makeText(context, "Already downloading", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        final Job job = new Job();
        job.id = String.valueOf(System.currentTimeMillis()) + "-" + Math.abs(url.hashCode() % 1000);
        job.url = url;
        job.name = name == null ? "" : name.trim();
        job.mime = mime == null ? "" : mime;
        job.source = source == null ? "" : source;
        job.startedAt = System.currentTimeMillis();
        job.ua = userAgent.length() > 0 ? userAgent : "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36";
        try {
            job.cookie = CookieManager.getInstance().getCookie(url);
        } catch (Throwable ignored) {
        }
        synchronized (LOCK) {
            jobs.add(0, job);
            while (jobs.size() > MAX_HISTORY) {
                jobs.remove(jobs.size() - 1);
            }
        }
        changed();
        Toast.makeText(context, "Downloading " + (job.name.length() > 0 ? job.name : "file"),
                Toast.LENGTH_SHORT).show();
        DownloadService.start(context);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                downloadJob(job);
            }
        });
    }

    static void cancel(Context context, String id) {
        synchronized (LOCK) {
            for (Job job : jobs) {
                if (job.id.equals(id) && !job.finished()) {
                    job.cancelled = true;
                }
            }
        }
    }

    static void remove(Context context, String id) {
        synchronized (LOCK) {
            for (int i = 0; i < jobs.size(); i++) {
                Job job = jobs.get(i);
                if (job.id.equals(id) && job.finished()) {
                    jobs.remove(i);
                    break;
                }
            }
        }
        changed();
    }

    static void clearFinished(Context context) {
        synchronized (LOCK) {
            for (int i = jobs.size() - 1; i >= 0; i--) {
                if (jobs.get(i).finished()) {
                    jobs.remove(i);
                }
            }
        }
        changed();
    }

    private static void downloadJob(final Job job) {
        File temp = null;
        HttpURLConnection connection = null;
        try {
            job.state = "running";
            changed();
            connection = (HttpURLConnection) new URL(job.url).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(40000);
            connection.setRequestProperty("User-Agent", job.ua.length() > 0 ? job.ua : "Mozilla/5.0");
            connection.setRequestProperty("Accept", "*/*");
            if (job.source != null && job.source.length() > 0) {
                connection.setRequestProperty("Referer", job.source);
            }
            if (job.cookie != null && job.cookie.length() > 0) {
                connection.setRequestProperty("Cookie", job.cookie);
            }
            int code = connection.getResponseCode();
            if (code == 401 || code == 403) {
                throw new IOException("The site refused the download (" + code + ")");
            }
            if (code >= 400) {
                throw new IOException("HTTP " + code);
            }
            String disposition = connection.getHeaderField("Content-Disposition");
            if (job.name.length() == 0) {
                job.name = URLUtil.guessFileName(job.url, disposition, job.mime);
            }
            if (job.mime.length() == 0) {
                String type = connection.getContentType();
                if (type != null) {
                    int cut = type.indexOf(';');
                    job.mime = cut > 0 ? type.substring(0, cut) : type;
                }
            }
            job.total = connection.getContentLength();
            File dir = new File(app.getCacheDir(), "downloads");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            temp = new File(dir, job.id + ".part");
            InputStream in = connection.getInputStream();
            OutputStream out = new BufferedOutputStream(new FileOutputStream(temp), 65536);
            byte[] buffer = new byte[65536];
            int read;
            long last = System.currentTimeMillis();
            long lastBytes = 0;
            try {
                while ((read = in.read(buffer)) > 0) {
                    if (job.cancelled) {
                        throw new IOException("cancelled");
                    }
                    out.write(buffer, 0, read);
                    job.done += read;
                    long now = System.currentTimeMillis();
                    if (now - last > 600) {
                        long span = now - last;
                        job.speed = span > 0 ? ((job.done - lastBytes) * 1000) / span : 0;
                        lastBytes = job.done;
                        last = now;
                        changed();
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
            if (job.cancelled) {
                throw new IOException("cancelled");
            }
            save(job, temp);
            job.state = "done";
            job.endedAt = System.currentTimeMillis();
        } catch (Exception e) {
            job.endedAt = System.currentTimeMillis();
            if (job.cancelled) {
                job.state = "cancelled";
                job.error = "Cancelled";
            } else {
                job.state = "failed";
                String message = e.getMessage();
                job.error = message == null || message.length() == 0 ? "Download failed" : message;
            }
        } finally {
            if (connection != null) {
                try {
                    connection.disconnect();
                } catch (Exception ignored) {
                }
            }
            if (temp != null && temp.exists()) {
                temp.delete();
            }
            changed();
            DownloadService.refresh(app);
        }
    }

    private static void save(Job job, File temp) throws IOException {
        String name = cleanName(job.name.length() > 0 ? job.name : "download");
        String mime = job.mime.length() > 0 ? job.mime : guessMime(name);
        String tree = folderUri(app);
        if (tree != null && tree.length() > 0) {
            Uri saved = writeToTree(app, Uri.parse(tree), name, mime, temp);
            job.savedUri = saved.toString();
            job.savedName = name;
            return;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            Uri target = app.getContentResolver().insert(collection, values);
            if (target == null) {
                throw new IOException("Could not create the file in Downloads");
            }
            OutputStream out = app.getContentResolver().openOutputStream(target);
            if (out == null) {
                throw new IOException("Could not write to Downloads");
            }
            copy(temp, out);
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            app.getContentResolver().update(target, done, null, null);
            job.savedUri = target.toString();
            job.savedName = name;
            return;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "EverythingMoe");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Could not create the download folder");
        }
        File target = uniqueFile(dir, name);
        FileOutputStream out = new FileOutputStream(target);
        copy(temp, out);
        job.savedUri = Uri.fromFile(target).toString();
        job.savedName = target.getName();
        android.media.MediaScannerConnection.scanFile(app,
                new String[]{target.getAbsolutePath()}, null, null);
    }

    private static Uri writeToTree(Context context, Uri tree, String name, String mime, File temp)
            throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String id = DocumentsContract.getTreeDocumentId(tree);
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, id);
        Uri created = DocumentsContract.createDocument(resolver, parent, mime, name);
        if (created == null) {
            throw new IOException("Could not create the file in the chosen folder");
        }
        OutputStream out = resolver.openOutputStream(created);
        if (out == null) {
            throw new IOException("Could not write to the chosen folder");
        }
        copy(temp, out);
        return created;
    }

    private static File uniqueFile(File dir, String name) {
        File file = new File(dir, name);
        if (!file.exists()) {
            return file;
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; i < 500; i++) {
            file = new File(dir, base + " (" + i + ")" + ext);
            if (!file.exists()) {
                return file;
            }
        }
        return new File(dir, base + "-" + System.currentTimeMillis() + ext);
    }

    private static void copy(File from, OutputStream out) throws IOException {
        FileInputStream in = new FileInputStream(from);
        try {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            try {
                in.close();
            } catch (Exception ignored) {
            }
            try {
                out.close();
            } catch (Exception ignored) {
            }
        }
    }

    static String cleanName(String name) {
        String value = name.replace('/', '_').replace('\\', '_').replace(':', '_');
        value = value.replace('*', '_').replace('?', '_').replace('"', '_');
        value = value.replace('<', '_').replace('>', '_').replace('|', '_').trim();
        if (value.length() == 0) {
            return "download";
        }
        if (value.length() > 120) {
            value = value.substring(0, 120);
        }
        return value;
    }

    private static String guessMime(String name) {
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            String ext = name.substring(dot + 1).toLowerCase();
            if (ext.equals("mp4")) {
                return "video/mp4";
            }
            if (ext.equals("mp3")) {
                return "audio/mpeg";
            }
            if (ext.equals("jpg") || ext.equals("jpeg")) {
                return "image/jpeg";
            }
            if (ext.equals("png")) {
                return "image/png";
            }
            if (ext.equals("webm")) {
                return "video/webm";
            }
            if (ext.equals("mkv")) {
                return "video/x-matroska";
            }
            if (ext.equals("pdf")) {
                return "application/pdf";
            }
            if (ext.equals("zip")) {
                return "application/zip";
            }
        }
        return "application/octet-stream";
    }

    // ---------------------------------------------------------------- folder

    static String folderUri(Context context) {
        return Extras.prefs(context).getString("downloadFolder", "");
    }

    static void setFolder(Context context, Uri tree) {
        if (tree == null) {
            Extras.prefs(context).edit().remove("downloadFolder").apply();
        } else {
            Extras.prefs(context).edit().putString("downloadFolder", tree.toString()).apply();
        }
        changed();
    }

    static String folderLabel(Context context) {
        String tree = folderUri(context);
        if (tree == null || tree.length() == 0) {
            return "Downloads";
        }
        try {
            Uri uri = Uri.parse(tree);
            Uri document = DocumentsContract.buildDocumentUriUsingTree(uri,
                    DocumentsContract.getTreeDocumentId(uri));
            Cursor cursor = context.getContentResolver().query(document,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (cursor != null) {
                try {
                    if (cursor.moveToFirst()) {
                        String name = cursor.getString(0);
                        if (name != null && name.length() > 0) {
                            return name;
                        }
                    }
                } finally {
                    cursor.close();
                }
            }
        } catch (Exception ignored) {
        }
        try {
            String id = DocumentsContract.getTreeDocumentId(Uri.parse(tree));
            int cut = Math.max(id.lastIndexOf(':'), id.lastIndexOf('/'));
            String leaf = cut >= 0 ? id.substring(cut + 1) : id;
            if (leaf.length() > 0) {
                return leaf;
            }
        } catch (Exception ignored) {
        }
        return "Chosen folder";
    }

    // ------------------------------------------------------------ notification

    static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || manager.getNotificationChannel(CHANNEL) != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Downloads",
                NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    static Notification buildNotification(Context context) {
        ensureChannel(context);
        int count = activeCount();
        String title;
        String text;
        int percent = 0;
        Job current = null;
        synchronized (LOCK) {
            for (Job job : jobs) {
                if (!job.finished()) {
                    current = job;
                    break;
                }
            }
        }
        if (current == null) {
            title = "Downloads finished";
            text = "Open the download manager";
            percent = 100;
        } else {
            title = count == 1 ? "Downloading" : "Downloading " + count + " files";
            String name = current.name.length() > 0 ? current.name : current.url;
            String rate = current.speed > 0 ? " - " + size(current.speed) + "/s" : "";
            text = current.total > 0
                    ? name + " - " + current.percent() + "%" + rate
                    : name + " - " + size(current.done) + rate;
            percent = current.percent();
        }
        PendingIntent intent = PendingIntent.getActivity(context, 0,
                new Intent(context, DownloadsActivity.class),
                Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL)
                : new Notification.Builder(context);
        builder.setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentIntent(intent)
                .setOngoing(current != null)
                .setOnlyAlertOnce(true);
        if (current != null) {
            if (current.total > 0) {
                builder.setProgress(100, percent, false);
            } else {
                builder.setProgress(0, 0, true);
            }
        }
        return builder.build();
    }

    // ------------------------------------------------------------- persistence

    private static void changed() {
        Context context = app;
        if (context != null) {
            save(context);
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                List<Runnable> copy;
                synchronized (LOCK) {
                    copy = new ArrayList<Runnable>(listeners);
                }
                for (Runnable listener : copy) {
                    try {
                        listener.run();
                    } catch (Exception ignored) {
                    }
                }
            }
        });
    }

    private static void save(Context context) {
        try {
            JSONArray array = new JSONArray();
            synchronized (LOCK) {
                for (Job job : jobs) {
                    array.put(job.toJson());
                }
            }
            File file = new File(context.getFilesDir(), FILE_NAME);
            FileOutputStream out = new FileOutputStream(file);
            out.write(array.toString().getBytes("UTF-8"));
            out.close();
        } catch (Exception ignored) {
        }
    }

    private static String readFile(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        byte[] buffer = new byte[(int) file.length()];
        int read = in.read(buffer);
        in.close();
        return new String(buffer, 0, Math.max(0, read), "UTF-8");
    }

    static void open(Context context, Job job) {
        if (job.savedUri == null || job.savedUri.length() == 0) {
            Toast.makeText(context, "Nothing saved for this file", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Uri uri = Uri.parse(job.savedUri);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, job.mime.length() > 0 ? job.mime : guessMime(job.savedName));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show();
        }
    }

    static void share(Context context, Job job) {
        if (job.savedUri == null || job.savedUri.length() == 0) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType(job.mime.length() > 0 ? job.mime : "*/*");
            intent.putExtra(Intent.EXTRA_STREAM, Uri.parse(job.savedUri));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(Intent.createChooser(intent, "Share file"));
        } catch (Exception e) {
            Toast.makeText(context, "Could not share this file", Toast.LENGTH_SHORT).show();
        }
    }

    static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
        }
        return String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
}