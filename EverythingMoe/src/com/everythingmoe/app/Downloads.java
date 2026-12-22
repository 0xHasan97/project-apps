package com.everythingmoe.app;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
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
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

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
        /** "" for a plain link, "youtube" when a picture and a sound track have to be joined. */
        String kind = "";
        /** "mp3" when a downloaded sound track must be converted to 320 kbps MP3. */
        String convert = "";
        String audioUrl = "";
        String videoId = "";
        int videoItag = 0;
        int audioItag = 0;
        /** The height a stream playlist was picked at, used when a master playlist is passed. */
        int height = 0;
        int renews = 0;
        long videoSize = 0;
        long audioSize = 0;
        int connections = 0;
        long total = -1;
        volatile long done = 0;
        volatile long speed = 0;
        volatile String state = "queued";
        volatile String error = "";
        volatile boolean cancelled = false;
        volatile boolean paused = false;
        /** Stopped because the network is not usable right now; resumes by itself. */
        volatile boolean waiting = false;
        String savedUri = "";
        String savedName = "";
        long startedAt = 0;
        long endedAt = 0;
        /** True while one worker owns this job; not saved with the list. */
        transient boolean working;
        /** Set when another start arrives while the old worker is still finishing. */
        transient boolean rerun;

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
            json.put("ua", ua);
            json.put("kind", kind);
            json.put("convert", convert);
            json.put("audioUrl", audioUrl);
            json.put("videoId", videoId);
            json.put("videoItag", videoItag);
            json.put("audioItag", audioItag);
            json.put("renews", renews);
            json.put("height", height);
            json.put("videoSize", videoSize);
            json.put("audioSize", audioSize);
            json.put("connections", connections);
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
            job.ua = json.optString("ua");
            job.kind = json.optString("kind");
            job.convert = json.optString("convert");
            job.audioUrl = json.optString("audioUrl");
            job.videoId = json.optString("videoId");
            job.videoItag = json.optInt("videoItag", 0);
            job.audioItag = json.optInt("audioItag", 0);
            job.renews = json.optInt("renews", 0);
            job.height = json.optInt("height", 0);
            job.videoSize = json.optLong("videoSize", 0);
            job.audioSize = json.optLong("audioSize", 0);
            job.connections = json.optInt("connections", 0);
            job.total = json.optLong("total", -1);
            job.done = json.optLong("done", 0);
            job.state = json.optString("state", "failed");
            job.error = json.optString("error");
            job.savedUri = json.optString("savedUri");
            job.savedName = json.optString("savedName");
            job.startedAt = json.optLong("startedAt", 0);
            job.endedAt = json.optLong("endedAt", 0);
            if (!job.finished()) {
                // The app stopped mid-download. The bytes are on disk and the sidecar
                // remembers every part, so the job waits to be resumed instead of failing.
                job.state = "paused";
                job.paused = true;
                job.error = "";
            }
            return job;
        }
    }

    /** Two files run at once, the width of the download queue's own pool before Bg. */
    private static final int MAX_FILES = 2;
    private static final Semaphore SLOTS = new Semaphore(MAX_FILES, true);

    private static final Object LOCK = new Object();
    private static final List<Job> jobs = new ArrayList<Job>();
    private static final List<Runnable> listeners = new ArrayList<Runnable>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Context app;
    private static boolean loaded;
    private static String userAgent = "";
    private static ConnectivityManager.NetworkCallback networkCallback;

    private Downloads() {
    }

    /** How many ranged connections one file may use; the setting screen writes this. */
    static int connections(Context context) {
        return Extras.downloadConnections(context);
    }

    static void setConnections(Context context, int count) {
        Extras.setDownloadConnections(context, count);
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
        watchNetwork();
    }

    /** True when a download may run now: connected, and on Wi-Fi when that is asked. */
    private static boolean networkAllowed(Context context) {
        if (context == null) {
            return true;
        }
        try {
            ConnectivityManager manager = (ConnectivityManager)
                    context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager == null) {
                return true;
            }
            Network network = manager.getActiveNetwork();
            if (network == null) {
                return false;
            }
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                return false;
            }
            if (Extras.wifiOnly(context)
                    && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                return false;
            }
            return true;
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Watches the network and starts the jobs that were waiting for it. */
    private static void watchNetwork() {
        if (Build.VERSION.SDK_INT < 24 || networkCallback != null || app == null) {
            return;
        }
        try {
            ConnectivityManager manager = (ConnectivityManager)
                    app.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager == null) {
                return;
            }
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            resumeWaiting();
                        }
                    });
                }

                @Override
                public void onCapabilitiesChanged(Network network,
                                                  NetworkCapabilities caps) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            resumeWaiting();
                        }
                    });
                }
            };
            manager.registerDefaultNetworkCallback(networkCallback);
        } catch (Throwable ignored) {
            networkCallback = null;
        }
    }

    /** Starts every job that stopped only because the network was not ready. */
    private static void resumeWaiting() {
        if (app == null || !networkAllowed(app)) {
            return;
        }
        final List<Job> start = new ArrayList<Job>();
        synchronized (LOCK) {
            for (Job job : jobs) {
                if (job.waiting && !job.finished()) {
                    job.waiting = false;
                    job.paused = false;
                    job.cancelled = false;
                    job.error = "";
                    job.state = "queued";
                    start.add(job);
                }
            }
        }
        if (start.isEmpty()) {
            return;
        }
        changed();
        DownloadService.start(app);
        for (final Job job : start) {
            Bg.io(new Runnable() {
                @Override
                public void run() {
                    downloadJob(job);
                }
            });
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
                if (!job.finished() && !job.paused) {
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
                if (!job.finished() && !job.paused) {
                    count++;
                }
            }
        }
        return count;
    }

    /** Lets the range downloader refresh the list without exposing the whole store. */
    static void progress() {
        changed();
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
        Job job = new Job();
        job.id = String.valueOf(System.currentTimeMillis()) + "-" + Math.abs(url.hashCode() % 1000);
        job.url = url;
        job.name = name == null ? "" : name.trim();
        job.mime = mime == null ? "" : mime;
        job.source = source == null ? "" : source;
        job.kind = "file";
        job.connections = Extras.downloadConnections(context);
        job.startedAt = System.currentTimeMillis();
        job.ua = userAgent.length() > 0 ? userAgent : WebSetup.HTTP_UA;
        try {
            job.cookie = CookieManager.getInstance().getCookie(url);
        } catch (Throwable ignored) {
        }
        enqueue(context, job, "Downloading " + (job.name.length() > 0 ? job.name : "file"));
    }

    /** Adds a .torrent file to the download list; its files land in Downloads/<name>/. */
    static void startTorrent(Context context, byte[] torrentBytes, String fallbackName) {
        init(context);
        try {
            Torrent torrent = Torrent.read(torrentBytes);
            File cache = new File(context.getCacheDir(), "downloads");
            if (!cache.exists() && !cache.mkdirs()) {
                throw new IOException("Could not open the download cache");
            }
            String id = String.valueOf(System.currentTimeMillis()) + "-"
                    + Math.abs(torrent.infoHash[0] % 1000);
            File kept = new File(cache, id + ".torrent");
            FileOutputStream out = new FileOutputStream(kept);
            out.write(torrentBytes);
            out.close();
            for (Job job : all()) {
                if (!job.finished() && job.kind.equals("torrent")
                        && job.name.equals(torrent.name)) {
                    Toast.makeText(context, "Already downloading", Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            Job job = new Job();
            job.id = id;
            job.kind = "torrent";
            job.url = kept.getAbsolutePath();
            job.name = torrent.name.length() > 0 ? torrent.name
                    : (fallbackName == null ? "torrent" : fallbackName);
            job.mime = "application/x-bittorrent";
            job.total = torrent.totalLength;
            job.startedAt = System.currentTimeMillis();
            enqueue(context, job, "Downloading " + job.name);
        } catch (Throwable e) {
            Toast.makeText(context, "This torrent file could not be read",
                    Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Adds a magnet link to the download list. The engine finds peers by the info hash,
     * fetches the torrent details, then downloads the files like any .torrent.
     * Returns false and shows the reason when the link cannot be used.
     */
    static boolean startMagnet(Context context, String link) {
        init(context);
        Magnet magnet;
        try {
            magnet = Magnet.parse(link);
        } catch (IOException e) {
            Toast.makeText(context, e.getMessage() == null
                    ? "This magnet link could not be read" : e.getMessage(),
                    Toast.LENGTH_LONG).show();
            return false;
        }
        String raw = link.trim();
        for (Job job : all()) {
            if (!job.finished() && job.kind.equals("torrent")
                    && job.url.equals(raw)) {
                Toast.makeText(context, "Already downloading", Toast.LENGTH_SHORT).show();
                return false;
            }
        }
        Job job = new Job();
        job.id = String.valueOf(System.currentTimeMillis()) + "-"
                + Math.abs(magnet.infoHash[0] % 1000);
        job.kind = "torrent";
        job.url = raw;
        job.name = magnet.name.length() > 0 ? magnet.name : "Magnet torrent";
        job.mime = "application/x-bittorrent";
        job.total = -1;
        job.startedAt = System.currentTimeMillis();
        enqueue(context, job, "Downloading " + job.name);
        return true;
    }

    /** A YouTube pick: one stream, or a picture and a sound track to join when both land. */
    static void startVideo(Context context, String name, String mime, String videoUrl,
                           long videoSize, String audioUrl, long audioSize, String source,
                           String userAgent, String videoId, int videoItag, int audioItag) {
        init(context);
        if (videoUrl == null || videoUrl.length() == 0) {
            return;
        }
        Job job = new Job();
        job.id = String.valueOf(System.currentTimeMillis()) + "-"
                + Math.abs(videoUrl.hashCode() % 1000);
        job.kind = "youtube";
        job.url = videoUrl;
        job.audioUrl = audioUrl == null ? "" : audioUrl;
        job.videoSize = videoSize;
        job.audioSize = audioSize;
        job.total = videoSize > 0 ? videoSize + audioSize : -1;
        job.name = name == null || name.length() == 0 ? "video.mp4" : name;
        job.mime = mime == null || mime.length() == 0 ? "video/mp4" : mime;
        job.source = source == null ? "" : source;
        job.ua = userAgent != null && userAgent.length() > 0 ? userAgent : YouTube.UA;
        job.videoId = videoId == null ? "" : videoId;
        job.videoItag = videoItag;
        job.audioItag = audioItag;
        // One stream per video: every new connection can leave the phone through a
        // different address, and the video servers only answer the address they signed
        // the link for. A single stream keeps its address from start to finish.
        job.connections = 1;
        job.startedAt = System.currentTimeMillis();
        enqueue(context, job, "Downloading " + job.name);
    }

    /** A YouTube sound-only pick converted to 320 kbps MP3 after it downloads. */
    static void startMp3(Context context, String name, String audioUrl, long audioSize,
                         String source, String userAgent, String videoId, int audioItag) {
        init(context);
        if (audioUrl == null || audioUrl.length() == 0) {
            return;
        }
        Job job = new Job();
        job.id = String.valueOf(System.currentTimeMillis()) + "-"
                + Math.abs(audioUrl.hashCode() % 1000);
        job.kind = "youtube";
        job.convert = "mp3";
        job.url = audioUrl;
        job.audioUrl = "";
        job.videoSize = audioSize;
        job.audioSize = 0;
        job.total = audioSize > 0 ? audioSize : -1;
        job.name = name == null || name.length() == 0 ? "sound.mp3" : name;
        job.mime = "audio/mpeg";
        job.source = source == null ? "" : source;
        job.ua = userAgent != null && userAgent.length() > 0 ? userAgent : YouTube.UA;
        job.videoId = videoId == null ? "" : videoId;
        job.videoItag = 0;
        job.audioItag = audioItag;
        job.connections = 1;
        job.startedAt = System.currentTimeMillis();
        enqueue(context, job, "Downloading " + job.name);
    }

    /** The browser's user agent, so a link found on a page can be fetched the same way. */
    static String agent() {
        return userAgent;
    }

    /** A stream playlist: the parts are fetched one after another and joined into a file. */
    static void startHls(Context context, String name, String url, String audioUrl,
                         String source, String userAgent) {
        init(context);
        if (url == null || url.length() == 0) {
            return;
        }
        for (Job job : all()) {
            if (!job.finished() && job.url.equals(url)) {
                Toast.makeText(context, "Already downloading", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        Job job = new Job();
        job.id = String.valueOf(System.currentTimeMillis()) + "-"
                + Math.abs(url.hashCode() % 1000);
        job.kind = "hls";
        job.url = url;
        job.audioUrl = audioUrl == null ? "" : audioUrl;
        job.mime = "video/mp4";
        job.name = (name == null || name.trim().length() == 0 ? "stream" : name.trim());
        if (!job.name.toLowerCase(java.util.Locale.US).endsWith(".mp4")) {
            job.name = job.name + ".mp4";
        }
        job.source = source == null ? "" : source;
        job.ua = userAgent != null && userAgent.length() > 0 ? userAgent : userAgent();
        job.startedAt = System.currentTimeMillis();
        try {
            job.cookie = CookieManager.getInstance().getCookie(source);
        } catch (Throwable ignored) {
        }
        enqueue(context, job, "Downloading " + job.name);
    }

    /** A DASH stream: the manifest is read again and the parts of one size are fetched. */
    static void startDash(Context context, String name, String url, int height, String source,
                          String userAgent) {
        init(context);
        if (url == null || url.length() == 0) {
            return;
        }
        for (Job job : all()) {
            if (!job.finished() && job.url.equals(url) && job.height == height) {
                Toast.makeText(context, "Already downloading", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        Job job = new Job();
        job.id = String.valueOf(System.currentTimeMillis()) + "-"
                + Math.abs(url.hashCode() % 1000);
        job.kind = "dash";
        job.url = url;
        job.height = height;
        job.mime = "video/mp4";
        job.name = (name == null || name.trim().length() == 0 ? "stream" : name.trim());
        if (!job.name.toLowerCase(java.util.Locale.US).endsWith(".mp4")) {
            job.name = job.name + ".mp4";
        }
        job.source = source == null ? "" : source;
        job.ua = userAgent != null && userAgent.length() > 0 ? userAgent : userAgent();
        job.startedAt = System.currentTimeMillis();
        try {
            job.cookie = CookieManager.getInstance().getCookie(source);
        } catch (Throwable ignored) {
        }
        enqueue(context, job, "Downloading " + job.name);
    }

    private static String userAgent() {
        return userAgent.length() > 0 ? userAgent
                : WebSetup.HTTP_UA;
    }

    /**
     * The video servers sign every link to the address that asked for it, so a link can
     * stop working when the phone changes address mid-job. Asking again for the same
     * stream gives a link that matches the address the phone has now.
     */
    static String renew(Job job, String url) {
        if (job == null || job.videoId == null || job.videoId.length() == 0) {
            return null;
        }
        int itag;
        if (url.equals(job.url)) {
            itag = job.videoItag > 0 ? job.videoItag : job.audioItag;
        } else if (url.equals(job.audioUrl)) {
            itag = job.audioItag;
        } else {
            return null;
        }
        if (itag <= 0) {
            return null;
        }
        if (job.renews >= 12) {
            return null;
        }
        try {
            Thread.sleep(300);
        } catch (InterruptedException ignored) {
        }
        try {
            String next = YouTube.renew(job.videoId, itag);
            job.renews++;
            if (next == null || next.length() == 0 || next.equals(url)) {
                return null;
            }
            if (url.equals(job.url)) {
                job.url = next;
            } else {
                job.audioUrl = next;
            }
            return next;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void enqueue(Context context, final Job job, String message) {
        synchronized (LOCK) {
            jobs.add(0, job);
            while (jobs.size() > MAX_HISTORY) {
                jobs.remove(jobs.size() - 1);
            }
        }
        changed();
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        DownloadService.start(context);
        Bg.io(new Runnable() {
            @Override
            public void run() {
                downloadJob(job);
            }
        });
    }

    /** Stops the running parts where they are and keeps the file for a resume. */
    static void pause(Context context, String id) {
        synchronized (LOCK) {
            for (Job job : jobs) {
                if (job.id.equals(id) && !job.finished()) {
                    job.paused = true;
                }
            }
        }
        DownloadService.refresh(context);
    }

    static void resume(Context context, String id) {
        init(context);
        final Job target;
        synchronized (LOCK) {
            Job found = null;
            for (Job job : jobs) {
                if (job.id.equals(id) && !job.finished()) {
                    found = job;
                }
            }
            if (found == null) {
                return;
            }
            found.paused = false;
            found.cancelled = false;
            found.error = "";
            found.state = "queued";
            target = found;
        }
        changed();
        DownloadService.start(context);
        Bg.io(new Runnable() {
            @Override
            public void run() {
                downloadJob(target);
            }
        });
    }

    /**
     * Starts a failed or cancelled download again from the same link. The partial file on
     * disk is kept, so a ranged download resumes where it stopped.
     */
    static void retry(Context context, String id) {
        init(context);
        final Job target;
        synchronized (LOCK) {
            Job found = null;
            for (Job job : jobs) {
                if (job.id.equals(id)) {
                    found = job;
                    break;
                }
            }
            if (found == null || !found.finished() || found.state.equals("done")) {
                return;
            }
            found.cancelled = false;
            found.paused = false;
            found.waiting = false;
            found.error = "";
            found.speed = 0;
            found.endedAt = 0;
            found.state = "queued";
            target = found;
        }
        changed();
        DownloadService.start(context);
        Bg.io(new Runnable() {
            @Override
            public void run() {
                downloadJob(target);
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

    /** Removes a row. An active download is cancelled first, so the partial file goes too. */
    static void remove(Context context, String id) {
        boolean drop = false;
        synchronized (LOCK) {
            for (int i = 0; i < jobs.size(); i++) {
                Job job = jobs.get(i);
                if (job.id.equals(id)) {
                    if (!job.finished()) {
                        job.cancelled = true;
                        job.paused = false;
                        job.state = "cancelled";
                        job.error = "Cancelled";
                    }
                    drop = !job.state.equals("done");
                    jobs.remove(i);
                    break;
                }
            }
        }
        if (drop && app != null) {
            File dir = new File(app.getCacheDir(), "downloads");
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.getName().startsWith(id + ".")) {
                        if (file.isDirectory()) {
                            TorrentEngine.deleteTree(file);
                        } else {
                            file.delete();
                        }
                    }
                }
            }
        }
        changed();
    }

    /**
     * Deletes the actual file from the phone for a finished download, then drops its
     * row from the download list. The saved URI may be a MediaStore entry, a document
     * from the folder the reader picked, or an old-style file path; all three are
     * handled, and a file that is already gone still counts as deleted.
     */
    static boolean deleteSaved(Context context, Job job) {
        if (job == null) {
            return false;
        }
        String uriText = job.savedUri == null ? "" : job.savedUri;
        if (uriText.length() == 0) {
            remove(context, job.id);
            return true;
        }
        boolean deleted = false;
        try {
            Uri uri = Uri.parse(uriText);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme();
            ContentResolver resolver = context.getContentResolver();
            if ("file".equals(scheme)) {
                File file = new File(uri.getPath() == null ? "" : uri.getPath());
                deleted = !file.exists() || file.delete();
                if (deleted && !file.exists()) {
                    try {
                        MediaScannerConnection.scanFile(context.getApplicationContext(),
                                new String[]{file.getAbsolutePath()}, null, null);
                    } catch (Throwable ignored) {
                    }
                }
            } else if ("content".equals(scheme)) {
                String path = null;
                Cursor cursor = null;
                try {
                    cursor = resolver.query(uri,
                            new String[]{MediaStore.MediaColumns.DATA}, null, null, null);
                    if (cursor != null && cursor.moveToFirst()) {
                        int column = cursor.getColumnIndex(MediaStore.MediaColumns.DATA);
                        if (column >= 0) {
                            path = cursor.getString(column);
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (cursor != null) {
                        try {
                            cursor.close();
                        } catch (Throwable ignored) {
                        }
                    }
                }
                // A file in the folder chosen through the system picker is a document.
                try {
                    if (DocumentsContract.isDocumentUri(context, uri)) {
                        deleted = DocumentsContract.deleteDocument(resolver, uri);
                    }
                } catch (Throwable ignored) {
                }
                // MediaStore Downloads entries are deleted through the resolver.
                if (!deleted) {
                    try {
                        deleted = resolver.delete(uri, null, null) > 0;
                    } catch (Throwable ignored) {
                    }
                }
                // If the provider left the underlying file behind, remove that too.
                if (!deleted && path != null && path.length() > 0) {
                    File file = new File(path);
                    if (!file.exists() || file.delete()) {
                        deleted = true;
                        try {
                            MediaScannerConnection.scanFile(context.getApplicationContext(),
                                    new String[]{file.getAbsolutePath()}, null, null);
                        } catch (Throwable ignored) {
                        }
                    }
                }
                // No row was deleted because the file had already been removed: that is
                // the state the reader asked for, so treat it as done.
                if (!deleted) {
                    android.os.ParcelFileDescriptor check = null;
                    try {
                        check = resolver.openFileDescriptor(uri, "r");
                        deleted = check == null;
                    } catch (java.io.FileNotFoundException e) {
                        deleted = true;
                    } catch (Throwable ignored) {
                    } finally {
                        if (check != null) {
                            try {
                                check.close();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (!deleted) {
            return false;
        }
        remove(context, job.id);
        return true;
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

    /** Waits for one of the two download slots, giving up as soon as the job is stopped. */
    private static boolean holdSlot(Job job) {
        while (!job.cancelled && !job.paused) {
            try {
                if (SLOTS.tryAcquire(250, TimeUnit.MILLISECONDS)) {
                    return true;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private static void downloadJob(final Job job) {
        synchronized (job) {
            if (job.working) {
                // The old worker is still winding down after a pause or a stop; let it see
                // the new state and start this run again from its finally block.
                job.rerun = true;
                return;
            }
            job.working = true;
        }
        if (!holdSlot(job)) {
            if (job.paused && !job.cancelled) {
                job.state = "paused";
            }
            synchronized (job) {
                job.working = false;
            }
            return;
        }
        File keep = null;
        try {
            job.paused = false;
            job.speed = 0;
            job.error = "";
            if (!networkAllowed(app)) {
                job.waiting = true;
                job.paused = true;
                job.state = "paused";
                job.error = Extras.wifiOnly(app) ? "Waiting for Wi-Fi" : "Waiting for network";
                changed();
                return;
            }
            job.state = "running";
            changed();
            File dir = new File(app.getCacheDir(), "downloads");
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IOException("Could not open the download cache");
            }
            if (job.connections <= 0) {
                job.connections = Extras.downloadConnections(app);
            }
            if (job.kind.equals("torrent")) {
                TorrentEngine.fetch(app, job, dir);
                job.state = "done";
                if (job.total > 0) {
                    job.done = job.total;
                }
                job.endedAt = System.currentTimeMillis();
                return;
            }
            if (job.kind.equals("hls")) {
                File temp = new File(dir, job.id + ".part");
                job.done = 0;
                Hls.fetch(job, job.url, temp);
                keep = temp;
            } else if (job.kind.equals("dash")) {
                File temp = new File(dir, job.id + ".part");
                Dash.fetch(job, job.url, temp);
                keep = temp;
            } else if (job.audioUrl.length() > 0 || job.kind.equals("youtube")) {
                keep = downloadPair(job, dir);
            } else {
                File temp = new File(dir, job.id + ".part");
                job.done = 0;
                Segments.fetch(job, job.url, temp, 0);
                keep = temp;
            }
            if (job.convert.equals("mp3") && keep != null) {
                job.state = "converting";
                job.speed = 0;
                job.total = 0;
                job.done = 0;
                changed();
                File converted = new File(dir, job.id + ".mp3");
                String why = Sounds.encodeMp3(keep, converted);
                if (why != null) {
                    throw new IOException(why);
                }
                if (keep.exists()) {
                    keep.delete();
                }
                keep = converted;
                job.total = keep.length();
                job.done = job.total;
            }
            save(job, keep);
            if ((job.kind.equals("hls") || job.kind.equals("dash")) && keep.exists()) {
                // A stream is counted in parts while it runs; once it is one file the
                // size of that file is what the row should show.
                job.total = keep.length();
                job.done = job.total;
            }
            job.state = "done";
            if (job.total > 0) {
                job.done = job.total;
            }
            job.endedAt = System.currentTimeMillis();
        } catch (Segments.Paused stopped) {
            job.state = "paused";
        } catch (Exception e) {
            job.endedAt = System.currentTimeMillis();
            if (job.cancelled) {
                job.state = "cancelled";
                job.error = "Cancelled";
            } else if (job.paused) {
                job.state = "paused";
                job.error = "";
            } else {
                job.state = "failed";
                String message = e.getMessage();
                job.error = message == null || message.length() == 0 ? "Download failed" : message;
            }
        } finally {
            SLOTS.release();
            if (keep != null && keep.exists()) {
                keep.delete();
            }
            job.speed = 0;
            changed();
            if (app != null) {
                DownloadService.refresh(app);
            }
            boolean again;
            synchronized (job) {
                job.working = false;
                again = job.rerun && !job.paused && !job.cancelled
                        && !job.state.equals("done");
                job.rerun = false;
            }
            if (again) {
                job.state = "queued";
                changed();
                Bg.io(new Runnable() {
                    @Override
                    public void run() {
                        downloadJob(job);
                    }
                });
            }
        }
    }

    /** Pulls the picture and the sound of one video, then writes them out as one file. */
    private static File downloadPair(Job job, File dir) throws IOException {
        File video = new File(dir, job.id + ".v");
        File audio = new File(dir, job.id + ".a");
        job.done = 0;
        boolean videoReady = job.videoSize > 0 && video.exists()
                && video.length() == job.videoSize;
        if (videoReady) {
            job.done = job.videoSize;
        } else {
            Segments.fetch(job, job.url, video, 0);
        }
        if (job.audioUrl == null || job.audioUrl.length() == 0) {
            return video;
        }
        boolean audioReady = job.audioSize > 0 && audio.exists()
                && audio.length() == job.audioSize;
        if (audioReady) {
            job.done = job.videoSize + job.audioSize;
        } else {
            Segments.fetch(job, job.audioUrl, audio, job.videoSize);
        }
        job.state = "merging";
        job.speed = 0;
        changed();
        File joined = new File(dir, job.id + (isWebm(job) ? ".webm" : ".mp4"));
        try {
            if (isWebm(job)) {
                WebmMux.mux(video, audio, joined);
            } else {
                Mp4Mux.mux(video, audio, joined);
            }
        } finally {
            video.delete();
            audio.delete();
        }
        return joined;
    }

    /** The chosen stream's container decides the muxer and the file extension. */
    private static boolean isWebm(Job job) {
        String mime = job.mime == null ? "" : job.mime.toLowerCase(Locale.US);
        String name = job.name == null ? "" : job.name.toLowerCase(Locale.US);
        return mime.indexOf("webm") >= 0 || name.endsWith(".webm");
    }

    private static void save(Job job, File temp) throws IOException {
        if (job.name.length() == 0) {
            try {
                job.name = URLUtil.guessFileName(job.url, null, job.mime);
            } catch (Exception ignored) {
            }
        }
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
            if (ext.equals("m4a")) {
                return "audio/mp4";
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
            if (ext.equals("torrent")) {
                return "application/x-bittorrent";
            }
            if (ext.equals("doc")) {
                return "application/msword";
            }
            if (ext.equals("docx")) {
                return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            }
            if (ext.equals("xls")) {
                return "application/vnd.ms-excel";
            }
            if (ext.equals("xlsx")) {
                return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            }
            if (ext.equals("ppt")) {
                return "application/vnd.ms-powerpoint";
            }
            if (ext.equals("pptx")) {
                return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            }
            if (ext.equals("epub")) {
                return "application/epub+zip";
            }
            if (ext.equals("rar")) {
                return "application/vnd.rar";
            }
            if (ext.equals("7z")) {
                return "application/x-7z-compressed";
            }
            if (ext.equals("apk")) {
                return "application/vnd.android.package-archive";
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
                if (!job.finished() && !job.paused) {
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

    static void open(Activity activity, Job job) {
        if (job.savedUri == null || job.savedUri.length() == 0) {
            Toast.makeText(activity, "Nothing saved for this file", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            String name = job.savedName != null && job.savedName.length() > 0
                    ? job.savedName : URLUtil.guessFileName(job.url, null, job.mime);
            String mime = job.mime != null && job.mime.length() > 0
                    ? job.mime : guessMime(name);
            FileOpen.open(activity, Uri.parse(job.savedUri), mime, name);
        } catch (Exception e) {
            Toast.makeText(activity, "Could not open this file", Toast.LENGTH_SHORT).show();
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
