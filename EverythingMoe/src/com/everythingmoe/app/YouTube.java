package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a YouTube video the way a player app does and hands the app the stream
 * addresses it found, so the download runs here instead of on a web page.
 */
final class YouTube {

    /** The browser identity YouTube hands its full-range visionOS links to. */
    static final String UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) "
            + "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15";

    private static final String WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final Pattern VISITOR = Pattern.compile(
            "\"VISITOR_DATA\"\\s*:\\s*\"([^\"]+)\"");
    private static volatile String visitorData = "";

    private static final Handler main = new Handler(Looper.getMainLooper());

    private YouTube() {
    }

    static final class Format {
        int itag;
        String mime = "";
        String quality = "";
        String codec = "";
        String url = "";
        long size = 0;
        int bitrate = 0;
        int height = 0;
        boolean video = false;
        boolean audio = false;
        boolean muxed = false;

        boolean webm() {
            return mime.startsWith("audio/webm") || mime.startsWith("video/webm");
        }

        String container() {
            return webm() ? "webm" : "mp4";
        }

        String containerName() {
            return webm() ? "WebM" : "MP4";
        }

        String audioContainerName() {
            return webm() ? "WebM" : "M4A";
        }

        String codecName() {
            String value = codec.toLowerCase(java.util.Locale.US);
            if (value.indexOf("avc1") >= 0 || value.indexOf("avc3") >= 0) {
                return "AVC";
            }
            if (value.indexOf("av01") >= 0) {
                return "AV1";
            }
            if (value.indexOf("vp9") >= 0 || value.indexOf("vp09") >= 0) {
                return "VP9";
            }
            if (value.indexOf("vp8") >= 0) {
                return "VP8";
            }
            if (value.indexOf("opus") >= 0) {
                return "Opus";
            }
            if (value.indexOf("mp4a") >= 0) {
                return "AAC";
            }
            if (value.indexOf("vorbis") >= 0) {
                return "Vorbis";
            }
            return "";
        }

        /** The real container extension for this stream. */
        String extension() {
            if (audio && !video) {
                return webm() ? ".webm" : ".m4a";
            }
            return webm() ? ".webm" : ".mp4";
        }

        String audioTag() {
            String bit = bitrate > 0 ? Math.round(bitrate / 1000.0) + "k" : "Audio";
            String name = codecName();
            return bit + (name.length() == 0 ? "" : " " + name);
        }
    }

    static final class Info {
        String id = "";
        String ua = "";
        String title = "";
        String author = "";
        long length = 0;
        final List<Format> formats = new ArrayList<Format>();

        Format bestAudio(String container) {
            Format best = null;
            for (Format format : formats) {
                if (!format.audio || format.muxed) {
                    continue;
                }
                if (container != null && !container.equals(format.container())) {
                    continue;
                }
                if (best == null || format.bitrate > best.bitrate
                        || (format.bitrate == best.bitrate && format.size > best.size)) {
                    best = format;
                }
            }
            return best;
        }

        static int score(Format format, String container) {
            String value = format.codec.toLowerCase(java.util.Locale.US);
            if (container.equals("webm")) {
                if (value.indexOf("vp9") >= 0 || value.indexOf("vp09") >= 0) {
                    return 3;
                }
                if (value.indexOf("vp8") >= 0) {
                    return 2;
                }
                if (value.indexOf("av01") >= 0) {
                    return 1;
                }
            } else {
                // Plain AVC plays everywhere in MP4; AV1 is the fallback.
                if (value.indexOf("avc1") >= 0 || value.indexOf("avc3") >= 0) {
                    return 3;
                }
                if (value.indexOf("av01") >= 0) {
                    return 2;
                }
                if (value.indexOf("vp9") >= 0 || value.indexOf("vp09") >= 0) {
                    return 1;
                }
            }
            return 0;
        }
    }

    // --------------------------------------------------------------------- links

    static String videoId(String url) {
        if (url == null) {
            return null;
        }
        try {
            android.net.Uri uri = android.net.Uri.parse(url);
            String host = uri.getHost();
            if (host == null) {
                return null;
            }
            host = host.toLowerCase();
            boolean youtube = host.equals("youtube.com") || host.endsWith(".youtube.com")
                    || host.equals("youtu.be") || host.endsWith(".youtu.be")
                    || host.equals("youtube-nocookie.com");
            if (!youtube) {
                return null;
            }
            String path = uri.getPath() == null ? "" : uri.getPath();
            String id = uri.getQueryParameter("v");
            if (id != null && id.length() == 11) {
                return id;
            }
            String[] pieces = path.split("/");
            for (int i = 0; i < pieces.length; i++) {
                if ((pieces[i].equals("shorts") || pieces[i].equals("embed")
                        || pieces[i].equals("live") || pieces[i].equals("v"))
                        && i + 1 < pieces.length) {
                    return cleanId(pieces[i + 1]);
                }
            }
            if (host.equals("youtu.be") || host.endsWith(".youtu.be")) {
                return cleanId(path.replace("/", ""));
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String cleanId(String value) {
        if (value == null) {
            return null;
        }
        int cut = value.length();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '-' || c == '_')) {
                cut = i;
                break;
            }
        }
        String id = value.substring(0, cut);
        return id.length() == 11 ? id : null;
    }

    // --------------------------------------------------------------------- player

    /** The players YouTube answers before its bot check starts to care. */
    private static final class Player {
        int id;
        String name;
        String version;
        String make;
        String model;
        String os;
        String osVersion;
        int sdk;
        String ua;

        Player(int id, String name, String version, String make, String model, String os,
               String osVersion, int sdk, String ua) {
            this.id = id;
            this.name = name;
            this.version = version;
            this.make = make;
            this.model = model;
            this.os = os;
            this.osVersion = osVersion;
            this.sdk = sdk;
            this.ua = ua;
        }
    }

    private static final Player[] PLAYERS = {
        new Player(101, "VISIONOS", "1.02", "Apple", "RealityDevice17,1", "visionOS",
                "26.5.23O471", 0, UA),
        new Player(28, "ANDROID_VR", "1.60.19", "Oculus", "Quest 3", "Android", "", 32,
                "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12; "
                        + "en_US; Quest 3 Build/SQ3A.220605.009.A1) gzip"),
        new Player(28, "ANDROID_VR", "1.62.27", "Oculus", "Quest 3", "Android", "", 32,
                "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12; "
                        + "en_US; Quest 3 Build/SQ3A.220605.009.A1) gzip"),
        new Player(5, "IOS", "20.10.4", "Apple", "iPhone16,2", "iPhone", "18.3.2", 0,
                "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac "
                        + "OS X;)"),
    };

    /** The visitor id the watch page hands out is required for the full-range visionOS links. */
    private static String visitorData(String videoId) throws IOException {
        String cached = visitorData;
        if (cached != null && cached.length() > 0) {
            return cached;
        }
        synchronized (YouTube.class) {
            cached = visitorData;
            if (cached != null && cached.length() > 0) {
                return cached;
            }
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(
                        "https://www.youtube.com/watch?v=" + videoId).openConnection();
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(30000);
                connection.setRequestProperty("User-Agent", WEB_UA);
                connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
                connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
                int code = connection.getResponseCode();
                if (code != 200) {
                    throw new IOException("YouTube answered " + code);
                }
                String page = readAll(connection.getInputStream());
                Matcher matcher = VISITOR.matcher(page);
                if (!matcher.find()) {
                    throw new IOException("Could not start a YouTube session");
                }
                visitorData = matcher.group(1);
                return visitorData;
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }
    }

    private static final String PLAYER = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false";

    static Info load(String videoId) throws IOException {
        Exception failure = null;
        String lastReason = "";
        for (Player player : PLAYERS) {
            try {
                Info info = ask(player, videoId, true);
                info.ua = player.ua;
                return info;
            } catch (Exception e) {
                failure = e;
                lastReason = e.getMessage();
            }
        }
        throw new IOException(lastReason == null || lastReason.length() == 0
                ? "Could not read this video" : lastReason, failure);
    }

    private static Info ask(Player player, String videoId, boolean verify)
            throws IOException, JSONException {
        HttpURLConnection connection = null;
        String visitor = null;
        if ("VISIONOS".equals(player.name)) {
            visitor = visitorData(videoId);
        }
        try {
            JSONObject client = new JSONObject();
            client.put("clientName", player.name);
            client.put("clientVersion", player.version);
            if (player.make != null) {
                client.put("deviceMake", player.make);
                client.put("deviceModel", player.model);
                client.put("osName", player.os);
            }
            if (player.osVersion != null && player.osVersion.length() > 0) {
                client.put("osVersion", player.osVersion);
            }
            if (player.sdk > 0) {
                client.put("androidSdkVersion", player.sdk);
            }
            if (visitor != null && visitor.length() > 0) {
                client.put("visitorData", visitor);
            }
            client.put("hl", "en");
            client.put("gl", "US");
            JSONObject context = new JSONObject();
            context.put("client", client);
            JSONObject body = new JSONObject();
            body.put("context", context);
            body.put("videoId", videoId);
            body.put("contentCheckOk", true);
            body.put("racyCheckOk", true);
            JSONObject playback = new JSONObject();
            playback.put("html5Preference", "HTML5_PREF_WANTS");
            body.put("playbackContext", playback);

            connection = (HttpURLConnection) new URL(PLAYER).openConnection();
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(30000);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("User-Agent", player.ua);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("X-Youtube-Client-Name", String.valueOf(player.id));
            connection.setRequestProperty("X-Youtube-Client-Version", player.version);
            if (visitor != null && visitor.length() > 0) {
                connection.setRequestProperty("X-Goog-Visitor-Id", visitor);
                connection.setRequestProperty("Origin", "https://www.youtube.com");
                connection.setRequestProperty("Referer",
                        "https://www.youtube.com/watch?v=" + videoId);
            }
            OutputStream out = connection.getOutputStream();
            out.write(body.toString().getBytes("UTF-8"));
            out.close();
            int code = connection.getResponseCode();
            if (code != 200) {
                throw new IOException("YouTube answered " + code);
            }
            String text = readAll(connection.getInputStream());
            JSONObject json = new JSONObject(text);
            JSONObject status = json.optJSONObject("playabilityStatus");
            String state = status == null ? "" : status.optString("status");
            if (!state.equals("OK")) {
                JSONObject details = status == null ? null : status.optJSONObject("errorScreen");
                String reason = status == null ? "" : status.optString("reason");
                throw new IOException(reason.length() > 0 ? reason
                        : "This video cannot be played here");
            }
            Info info = new Info();
            info.id = videoId;
            JSONObject details = json.optJSONObject("videoDetails");
            if (details != null) {
                info.title = details.optString("title");
                info.author = details.optString("author");
                info.length = parseLong(details.optString("lengthSeconds"));
            }
            JSONObject streaming = json.optJSONObject("streamingData");
            if (streaming != null) {
                collect(streaming.optJSONArray("formats"), true, info);
                collect(streaming.optJSONArray("adaptiveFormats"), false, info);
            }
            if (info.formats.isEmpty()) {
                throw new IOException("This video has no stream this app can save");
            }
            fillSizes(info, player.ua);
            // Some player versions hand out links the video servers then refuse; asking
            // the next one is cheaper than failing a download the user already picked.
            if (verify && !reachable(info, player.ua)) {
                throw new IOException("YouTube refused the links it just gave");
            }
            return info;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Asks for one stream again. The video servers tie every link to the address the
     * phone had when the link was made, and that address can change from one moment to
     * the next, so a link that was just refused is often worth asking for once more.
     */
    static String renew(String videoId, int itag) {
        for (Player player : PLAYERS) {
            try {
                Info info = ask(player, videoId, false);
                for (Format format : info.formats) {
                    if (format.itag == itag) {
                        return format.url;
                    }
                }
            } catch (Exception e) {
            }
        }
        return null;
    }

    /** Checks the first link really downloads, so the picker never offers a dead one. */
    private static boolean reachable(Info info, String ua) {
        Format probe = null;
        for (Format format : info.formats) {
            if (format.video && !format.muxed) {
                probe = format;
                break;
            }
        }
        if (probe == null) {
            for (Format format : info.formats) {
                probe = format;
                break;
            }
        }
        if (probe == null) {
            return false;
        }
        for (int attempt = 0; attempt < 4; attempt++) {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(probe.url).openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty("User-Agent", ua);
                connection.setRequestProperty("Range", "bytes=0-0");
                if (info.id != null && info.id.length() > 0) {
                    connection.setRequestProperty("Referer",
                            "https://www.youtube.com/watch?v=" + info.id);
                }
                int code = connection.getResponseCode();
                if (code == 200 || code == 206) {
                    return true;
                }
            } catch (Exception ignored) {
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
            try {
                Thread.sleep(120L * (attempt + 1));
            } catch (InterruptedException ignored) {
                return false;
            }
        }
        return false;
    }

    private static void collect(JSONArray array, boolean muxed, Info info) {
        if (array == null) {
            return;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String url = item.optString("url");
            if (url.length() == 0 || item.has("signatureCipher") || item.has("cipher")) {
                continue;
            }
            String mime = item.optString("mimeType");
            String type = mime.indexOf(';') > 0 ? mime.substring(0, mime.indexOf(';')) : mime;
            if (type.length() == 0) {
                continue;
            }
            Format format = new Format();
            format.itag = item.optInt("itag");
            format.mime = type;
            format.url = url;
            format.size = parseLong(item.optString("contentLength"));
            format.bitrate = (int) item.optLong("bitrate",
                    item.optLong("averageBitrate", 0));
            format.quality = item.optString("qualityLabel");
            format.height = item.optInt("height");
            int codecAt = mime.indexOf("codecs=");
            format.codec = codecAt > 0 ? mime.substring(codecAt) : "";
            if (type.startsWith("audio/")) {
                if (!type.equals("audio/mp4") && !type.equals("audio/webm")) {
                    continue;
                }
                format.audio = true;
                format.quality = "";
            } else if (type.startsWith("video/")) {
                if (!type.equals("video/mp4") && !type.equals("video/webm")) {
                    continue;
                }
                if (format.quality.length() == 0 && format.height > 0) {
                    format.quality = format.height + "p";
                }
                if (format.quality.length() == 0) {
                    continue;
                }
                format.video = true;
                format.muxed = muxed;
            } else {
                continue;
            }
            if (format.size <= 0 && !(format.muxed && format.video)) {
                continue;
            }
            info.formats.add(format);
        }
    }

    /** Some muxed streams arrive without a length; a one byte range asks for it. */
    private static void fillSizes(Info info, String ua) {
        for (Format format : info.formats) {
            if (format.size > 0 || format.url.length() == 0) {
                continue;
            }
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(format.url).openConnection();
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                connection.setRequestProperty("User-Agent", ua);
                connection.setRequestProperty("Range", "bytes=0-0");
                int code = connection.getResponseCode();
                if (code == 200 || code == 206) {
                    String range = connection.getHeaderField("Content-Range");
                    int slash = range == null ? -1 : range.lastIndexOf('/');
                    if (slash >= 0) {
                        format.size = parseLong(range.substring(slash + 1));
                    } else if (connection.getContentLength() > 0) {
                        format.size = connection.getContentLength();
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }
    }

    private static String readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
        in.close();
        return out.toString("UTF-8");
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    // --------------------------------------------------------------------- dialog

    private static final class Choice {
        String label = "";
        Format video;
        Format audio;
        boolean mp3 = false;
    }

    /** The video's still picture, shown at the top of the download popup. */
    static String thumbnailUrl(String videoId) {
        if (videoId == null || videoId.length() == 0) {
            return "";
        }
        return "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
    }

    private static String duration(long seconds) {
        long minutes = seconds / 60;
        long rest = seconds % 60;
        return minutes + ":" + (rest < 10 ? "0" : "") + rest;
    }

    /**
     * Works out what can be saved before anything is shown, so the link can be picked
     * from the page menu on any tab and the list of qualities is always the same.
     */
    static void prompt(final Activity activity, String pageUrl) {
        final String id = videoId(pageUrl);
        if (id == null) {
            Toast.makeText(activity, "Open the video page first", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(activity, "Reading the video", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Info found = null;
                final List<Choice> choices = new ArrayList<Choice>();
                String failure = null;
                try {
                    found = load(id);
                    build(found, choices);
                } catch (Exception e) {
                    String message = e.getMessage();
                    failure = message == null || message.length() == 0
                            ? "Could not read this video" : message;
                }
                final String error = failure;
                final Info info = found;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing()) {
                            return;
                        }
                        if (error != null) {
                            Toast.makeText(activity, error, Toast.LENGTH_LONG).show();
                            return;
                        }
                        show(activity, info, choices);
                    }
                });
            }
        }).start();
    }

    /** Builds the quality list and opens the download popup; called on the UI thread. */
    static void present(final Activity activity, final Info info) {
        if (activity == null || activity.isFinishing() || info == null) {
            return;
        }
        List<Choice> choices = new ArrayList<Choice>();
        build(info, choices);
        show(activity, info, choices);
    }

    private static void show(final Activity activity, final Info info,
            final List<Choice> choices) {
        if (choices.isEmpty()) {
            Toast.makeText(activity, "This video has no stream this app can save",
                    Toast.LENGTH_LONG).show();
            return;
        }
        String[] labels = new String[choices.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = choices.get(i).label;
        }
        String title = info.title.length() > 46
                ? info.title.substring(0, 46) + "..." : info.title;
        String detail = "YouTube";
        if (info.author != null && info.author.length() > 0) {
            detail = info.author;
        }
        if (info.length > 0) {
            detail = detail + " \u00b7 " + duration(info.length);
        }
        String[] tabs = null;
        int[][] tabRows = null;
        int selectedTab = -1;
        List<Integer> musicRows = new ArrayList<Integer>();
        List<Integer> videoRows = new ArrayList<Integer>();
        for (int i = 0; i < choices.size(); i++) {
            Choice pick = choices.get(i);
            if (pick.video != null) {
                videoRows.add(i);
            } else if (pick.audio != null) {
                musicRows.add(i);
            }
        }
        if (!musicRows.isEmpty() && !videoRows.isEmpty()) {
            tabs = new String[] {"Music", "Video", "All formats"};
            tabRows = new int[3][];
            tabRows[0] = toInts(musicRows);
            tabRows[1] = toInts(videoRows);
            tabRows[2] = new int[choices.size()];
            for (int i = 0; i < tabRows[2].length; i++) {
                tabRows[2][i] = i;
            }
            selectedTab = 2;
        }
        Menus.sheetPicture(activity, title.length() > 0 ? title : "Save video",
                detail, thumbnailUrl(info.id), labels, -1,
                new Menus.Choice() {
            @Override
            public void picked(int which) {
                Choice pick = choices.get(which);
                start(activity, info, pick.video, pick.audio, pick.mp3);
            }
        }, tabs, tabRows, selectedTab);
    }

    private static int[] toInts(List<Integer> values) {
        int[] out = new int[values.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = values.get(i);
        }
        return out;
    }

    private static void build(Info info, List<Choice> choices) {
        // One best picture per height and real container. WebM comes before MP4 so
        // 4K (and every quality that has a WebM stream) is saved as .webm first, while
        // its extension and muxer follow the track's actual mime type.
        Map<Integer, Map<String, Format>> videos = new LinkedHashMap<Integer, Map<String, Format>>();
        for (Format format : info.formats) {
            if (!format.video || format.muxed || format.height <= 0) {
                continue;
            }
            Map<String, Format> byContainer = videos.get(format.height);
            if (byContainer == null) {
                byContainer = new LinkedHashMap<String, Format>();
                videos.put(format.height, byContainer);
            }
            String container = format.container();
            Format current = byContainer.get(container);
            if (current == null
                    || Info.score(format, container) > Info.score(current, container)) {
                byContainer.put(container, format);
            }
        }
        List<Integer> order = new ArrayList<Integer>(videos.keySet());
        Collections.sort(order, Collections.reverseOrder());
        for (Integer height : order) {
            Map<String, Format> byContainer = videos.get(height);
            addVideoChoice(choices, info, byContainer.get("webm"));
            addVideoChoice(choices, info, byContainer.get("mp4"));
        }

        // The streams YouTube already joined: smallest work, fixed quality (usually 360p).
        List<Format> muxed = new ArrayList<Format>();
        for (Format format : info.formats) {
            if (format.video && format.muxed) {
                muxed.add(format);
            }
        }
        Collections.sort(muxed, new Comparator<Format>() {
            @Override
            public int compare(Format a, Format b) {
                return b.height - a.height;
            }
        });
        for (Format format : muxed) {
            Choice choice = new Choice();
            String codec = format.codecName();
            choice.label = format.quality + " - " + format.containerName()
                    + (codec.length() > 0 ? " " + codec : "") + " video and sound"
                    + (format.size > 0 ? " (" + Downloads.size(format.size) + ")" : "");
            choice.video = format;
            choices.add(choice);
        }

        // Every sound-only track YouTube supplied, not just the largest one.
        // Full builds also offer a real 320 kbps MP3 converted from the best sound track.
        if (Sounds.canEncodeMp3()) {
            Format source = info.bestAudio(null);
            if (source != null) {
                Choice choice = new Choice();
                choice.label = "Sound only - MP3 320 kbps (converted)";
                choice.audio = source;
                choice.mp3 = true;
                choices.add(choice);
            }
        }
        List<Format> sounds = new ArrayList<Format>();
        for (Format format : info.formats) {
            if (!format.audio || format.muxed) {
                continue;
            }
            boolean duplicate = false;
            for (Format seen : sounds) {
                if (seen.itag == format.itag && seen.mime.equals(format.mime)) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                sounds.add(format);
            }
        }
        Collections.sort(sounds, new Comparator<Format>() {
            @Override
            public int compare(Format a, Format b) {
                if (a.bitrate != b.bitrate) {
                    return b.bitrate - a.bitrate;
                }
                return Long.compare(b.size, a.size);
            }
        });
        for (Format sound : sounds) {
            Choice choice = new Choice();
            String codec = sound.codecName();
            String rate = sound.bitrate > 0
                    ? " " + Math.round(sound.bitrate / 1000.0) + " kbps" : "";
            choice.label = "Sound only - "
                    + (codec.length() > 0 ? codec : sound.audioContainerName()) + rate
                    + " (" + sound.audioContainerName() + ")"
                    + (sound.size > 0 ? " (" + Downloads.size(sound.size) + ")" : "");
            choice.audio = sound;
            choices.add(choice);
        }
    }

    private static void addVideoChoice(List<Choice> choices, Info info, Format video) {
        if (video == null) {
            return;
        }
        Format audio = info.bestAudio(video.container());
        Choice choice = new Choice();
        String codec = video.codecName();
        String label = video.quality + " - " + video.containerName()
                + (codec.length() > 0 ? " " + codec : "");
        if (audio != null) {
            choice.label = label + ", video and sound ("
                    + Downloads.size(video.size + audio.size) + ")";
        } else {
            choice.label = label + ", video only (" + Downloads.size(video.size) + ")";
        }
        choice.video = video;
        choice.audio = audio;
        choices.add(choice);
    }

    /** Turns the chosen streams into one download job with a readable file name. */
    private static void start(Activity activity, Info info, Format video, Format audio,
            boolean mp3) {
        String base = Downloads.cleanName(info.title.length() > 0 ? info.title : info.id);
        String source = "https://www.youtube.com/watch?v=" + info.id;
        if (mp3 && audio != null) {
            Downloads.startMp3(activity, base + " [320k MP3].mp3", audio.url, audio.size,
                    source, info.ua, info.id, audio.itag);
        } else if (video != null && audio != null) {
            Downloads.startVideo(activity,
                    base + " [" + video.quality + "]" + video.extension(), video.mime,
                    video.url, video.size, audio.url, audio.size, source, info.ua,
                    info.id, video.itag, audio.itag);
        } else if (video != null) {
            Downloads.startVideo(activity,
                    base + " [" + video.quality + "]" + video.extension(), video.mime,
                    video.url, video.size, "", 0, source, info.ua,
                    info.id, video.itag, 0);
        } else if (audio != null) {
            Downloads.startVideo(activity,
                    base + " [" + audio.audioTag() + "]" + audio.extension(), audio.mime,
                    audio.url, audio.size, "", 0, source, info.ua, info.id, 0, audio.itag);
        }
    }
}
