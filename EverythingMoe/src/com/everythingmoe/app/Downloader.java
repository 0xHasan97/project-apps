package com.everythingmoe.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds what can be downloaded on a web page. Direct file links are used as they are;
 * a page is fetched once, its video tags, meta tags, scripts and iframes are searched
 * for media addresses, and every address is passed through the same resolver the
 * browser uses for the videos it notices while a page is playing.
 */
final class Downloader {

    private static final int MAX_PAGE = 3 * 1024 * 1024;
    private static final int MAX_CANDIDATES = 12;
    private static final int MAX_IFRAMES = 3;

    private static final Pattern MEDIA = Pattern.compile(
            "(?i)(?:https?:)?//[^\\s\"'<>\\\\]+?\\.(?:m3u8|mpd|mp4|m4v|webm|mkv|mov|flv|"
                    + "ts|mp3|m4a|aac|ogg|opus|wav|torrent|pdf|epub|zip|rar|7z|apk)"
                    + "(?:\\?[^\\s\"'<>\\\\]*)?");

    private Downloader() {
    }

    static final class Result {
        String pageUrl = "";
        String title = "";
        String imageUrl = "";
        String agent = "";
        String youtubeId = "";
        final List<Sniff.Pick> picks = new ArrayList<Sniff.Pick>();
    }

    private static final class Pick {
        String url = "";
        long size = -1;
        String mime = "";
    }

    private static final class Page {
        String url = "";
        String text = "";
        String contentType = "";
        String fileName = "";
        boolean direct;
    }

    /** Cleans a pasted link and adds the scheme when someone left it out. */
    static String normalize(String input) {
        if (input == null) {
            return "";
        }
        String raw = input.trim();
        if (raw.length() == 0) {
            return "";
        }
        Matcher web = Pattern.compile("(?i)https?://[^\\s]+").matcher(raw);
        if (web.find()) {
            return web.group();
        }
        if (raw.startsWith("//")) {
            return "https:" + raw;
        }
        if (!raw.contains("://") && !raw.matches("(?i)^[a-z][a-z0-9+.-]*:.*")) {
            return "https://" + raw;
        }
        return raw;
    }

    static Result find(String input) throws IOException {
        String link = normalize(input);
        if (link.length() == 0) {
            throw new IOException("Paste a link first");
        }
        String low = link.toLowerCase(Locale.US);
        if (low.startsWith("magnet:")) {
            throw new IOException("Magnet links start a torrent download. "
                    + "Paste the magnet link in the Download manager to start it.");
        }
        if (!low.startsWith("http://") && !low.startsWith("https://")) {
            throw new IOException("Only web links can be downloaded");
        }
        if (low.startsWith("http://")) {
            throw new IOException("This site has no HTTPS, so EverythingMoe cannot open it.");
        }
        String agent = Downloads.agent();
        Result result = new Result();
        result.pageUrl = link;
        result.agent = agent;
        String youtube = YouTube.videoId(link);
        if (youtube != null) {
            result.youtubeId = youtube;
            result.title = "YouTube video";
            result.imageUrl = YouTube.thumbnailUrl(youtube);
            return result;
        }

        // A direct file or playlist does not need a page around it.
        if (Sniff.looks(link)) {
            List<Sniff.Pick> picks = new ArrayList<Sniff.Pick>();
            addPick(link, "", -1, link, agent, picks);
            if (!picks.isEmpty()) {
                result.picks.addAll(Sniff.settle(picks));
                result.title = titleFromUrl(link);
                result.imageUrl = Sniff.favicon(link);
                return result;
            }
        }

        Page page = fetch(link, null, agent);
        result.pageUrl = page.url;
        if (page.direct) {
            List<Sniff.Pick> picks = new ArrayList<Sniff.Pick>();
            addPick(page.url, "", -1, page.url, agent, picks);
            if (picks.isEmpty()) {
                throw new IOException("This link did not answer like a downloadable file");
            }
            result.picks.addAll(Sniff.settle(picks));
            String name = page.fileName.length() > 0 ? page.fileName : titleFromUrl(page.url);
            result.title = Sniff.cleanTitle(name);
            result.imageUrl = Sniff.favicon(page.url);
            return result;
        }

        result.agent = agent;
        String html = page.text;
        result.title = titleOf(html, page.url);
        result.imageUrl = imageOf(html, page.url);
        result.youtubeId = youtubeIn(html, page.url);
        if (result.imageUrl.length() == 0) {
            result.imageUrl = Sniff.favicon(page.url);
        }

        List<Pick> candidates = new ArrayList<Pick>();
        extract(html, page.url, candidates);

        List<String> frames = iframes(html, page.url);
        for (int i = 0; i < frames.size() && i < MAX_IFRAMES; i++) {
            String frame = frames.get(i);
            if (frame.equals(page.url)) {
                continue;
            }
            try {
                Page inner = fetch(frame, page.url, agent);
                if (inner.direct) {
                    addCandidate(candidates, inner.url, inner.contentType, -1);
                } else {
                    extract(inner.text, inner.url, candidates);
                    if (result.youtubeId.length() == 0) {
                        result.youtubeId = youtubeIn(inner.text, inner.url);
                    }
                    if (result.imageUrl.length() == 0
                            || result.imageUrl.endsWith("/favicon.ico")) {
                        String innerImage = imageOf(inner.text, inner.url);
                        if (innerImage.length() > 0) {
                            result.imageUrl = innerImage;
                        }
                    }
                    if (result.title.length() == 0
                            || result.title.equalsIgnoreCase(hostName(page.url))) {
                        String innerTitle = titleOf(inner.text, inner.url);
                        if (innerTitle.length() > 0) {
                            result.title = innerTitle;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        shortlist(candidates);
        List<Sniff.Pick> picks = new ArrayList<Sniff.Pick>();
        int tried = 0;
        for (Pick candidate : candidates) {
            if (tried >= MAX_CANDIDATES) {
                break;
            }
            tried++;
            try {
                addPick(candidate.url, candidate.mime, candidate.size,
                        page.url, agent, picks);
            } catch (Exception ignored) {
            }
        }
        for (Sniff.Pick pick : Sniff.settle(picks)) {
            boolean duplicate = false;
            for (Sniff.Pick kept : result.picks) {
                if (kept.url.equals(pick.url) && kept.height == pick.height
                        && kept.stream == pick.stream && kept.dash == pick.dash) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                result.picks.add(pick);
            }
        }
        if (result.picks.isEmpty() && result.youtubeId.length() > 0) {
            result.imageUrl = YouTube.thumbnailUrl(result.youtubeId);
            if (result.title.length() == 0) {
                result.title = "YouTube video";
            }
            return result;
        }
        if (result.picks.isEmpty()) {
            throw new IOException("No video or downloadable file was found on this page. "
                    + "Play the video once, then tap the download button in the browser.");
        }
        return result;
    }

    private static void addPick(String url, String mime, long size,
            String referer, String agent, List<Sniff.Pick> picks) {
        Sniff.Item item = new Sniff.Item();
        item.url = url;
        item.mime = mime == null ? "" : mime;
        item.size = size;
        Sniff.resolve(item, referer, agent, picks);
    }

    private static void addCandidate(List<Pick> candidates, String url, String mime, long size) {
        if (url == null || url.length() == 0) {
            return;
        }
        String low = url.toLowerCase(Locale.US);
        String type = mime == null ? "" : mime.toLowerCase(Locale.US);
        boolean mediaType = type.startsWith("video/") || type.startsWith("audio/")
                || type.contains("mpegurl") || type.contains("dash+xml");
        if (!mediaType && !Sniff.looks(url) && !low.contains(".m3u8")
                && !low.contains(".mpd")) {
            return;
        }
        for (Pick candidate : candidates) {
            if (candidate.url.equals(url)) {
                return;
            }
        }
        if (candidates.size() >= 40) {
            return;
        }
        Pick pick = new Pick();
        pick.url = url;
        pick.mime = mime == null ? "" : mime;
        pick.size = size;
        candidates.add(pick);
    }

    /** Drops segment files when the playlist that lists them is already on the list. */
    private static void shortlist(List<Pick> candidates) {
        List<String> playlistHosts = new ArrayList<String>();
        for (Pick candidate : candidates) {
            String low = candidate.url.toLowerCase(Locale.US);
            if (low.contains(".m3u8")) {
                String host = hostOf(candidate.url);
                if (host.length() > 0 && !playlistHosts.contains(host)) {
                    playlistHosts.add(host);
                }
            }
        }
        for (int i = candidates.size() - 1; i >= 0; i--) {
            Pick candidate = candidates.get(i);
            String low = candidate.url.toLowerCase(Locale.US);
            boolean part = low.contains(".ts") || low.contains(".m4s") || low.contains(".aac");
            if (part && playlistHosts.contains(hostOf(candidate.url))) {
                candidates.remove(i);
            }
        }
    }

    private static String hostOf(String url) {
        try {
            String host = new URL(url).getHost();
            return host == null ? "" : host.toLowerCase(Locale.US);
        } catch (Exception e) {
            return "";
        }
    }

    private static String hostName(String url) {
        String host = hostOf(url);
        return host.startsWith("www.") ? host.substring(4) : host;
    }

    // ------------------------------------------------------------------ fetching

    private static Page fetch(String url, String referer, String agent) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("User-Agent", agent);
            connection.setRequestProperty("Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            if (referer != null && referer.length() > 0) {
                connection.setRequestProperty("Referer", referer);
            }
            int code = connection.getResponseCode();
            if (code < 200 || code >= 400) {
                throw new IOException("The website answered HTTP " + code);
            }
            Page page = new Page();
            page.url = connection.getURL().toString();
            page.contentType = connection.getContentType() == null
                    ? "" : connection.getContentType().toLowerCase(Locale.US);
            page.fileName = fileName(connection.getHeaderField("Content-Disposition"));
            String type = page.contentType;
            if (type.startsWith("video/") || type.startsWith("audio/")
                    || type.contains("mpegurl") || type.contains("dash+xml")
                    || type.contains("octet-stream") || type.contains("bittorrent")
                    || type.contains("application/torrent")
                    || type.equals("application/pdf") || type.contains("epub")
                    || type.equals("application/zip") || type.contains("rar")
                    || type.contains("wordprocessing") || type.contains("spreadsheet")) {
                page.direct = true;
                return page;
            }
            InputStream in = connection.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
                if (out.size() >= MAX_PAGE) {
                    break;
                }
            }
            in.close();
            page.text = new String(out.toByteArray(), "UTF-8");
            if (page.text.indexOf('<') < 0 && Sniff.looks(page.url)) {
                page.direct = true;
            }
            return page;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String fileName(String header) {
        if (header == null) {
            return "";
        }
        Matcher m = Pattern.compile("(?i)filename\\*?=(?:UTF-8''|UTF-8'')?\"?([^\";]+)")
                .matcher(header);
        if (m.find()) {
            return decodeEntities(m.group(1)).trim();
        }
        return "";
    }

    // ------------------------------------------------------------------ page parsing

    private static void extract(String html, String base, List<Pick> candidates) {
        String text = unescape(html);
        // <video>, <source> and <audio> tags carry the player's own links.
        Matcher tags = Pattern.compile("(?is)<(?:video|source|audio)\\b[^>]*>").matcher(text);
        while (tags.find()) {
            Matcher attrs = Pattern.compile(
                    "(?i)(?:src|data-src|data-video|data-file|data-url|data-mp4|data-hls)\\s*=\\s*[\"']([^\"']+)[\"']")
                    .matcher(tags.group());
            while (attrs.find()) {
                String value = resolve(base, decodeEntities(attrs.group(1)));
                addCandidate(candidates, value, mimeFromTag(tags.group()), -1);
            }
        }
        // og:video, twitter:player:stream and video_src meta/link tags.
        String[] keys = {"og:video", "og:video:url", "og:video:secure_url",
                "twitter:player:stream", "video_src"};
        for (String key : keys) {
            String value = meta(text, key);
            if (value.length() > 0) {
                addCandidate(candidates, resolve(base, decodeEntities(value)), "", -1);
            }
        }
        Matcher links = Pattern.compile("(?is)<link\\b[^>]*>").matcher(text);
        while (links.find()) {
            String tag = links.group();
            if (tag.toLowerCase(Locale.US).contains("video")) {
                Matcher href = Pattern.compile("(?i)href\\s*=\\s*[\"']([^\"']+)[\"']")
                        .matcher(tag);
                while (href.find()) {
                    addCandidate(candidates, resolve(base, decodeEntities(href.group(1))),
                            "", -1);
                }
            }
        }
        // Links written by scripts often don't sit in a tag at all.
        Matcher media = MEDIA.matcher(text);
        while (media.find()) {
            String value = resolve(base, decodeEntities(media.group()));
            if (Sniff.looks(value)) {
                addCandidate(candidates, value, "", -1);
            }
        }
    }

    private static String mimeFromTag(String tag) {
        String low = tag.toLowerCase(Locale.US);
        if (low.contains("video/")) {
            return "video/mp4";
        }
        if (low.contains("audio/")) {
            return "audio/mp4";
        }
        return "";
    }

    private static List<String> iframes(String html, String base) {
        List<String> found = new ArrayList<String>();
        String text = unescape(html);
        Matcher tags = Pattern.compile("(?is)<iframe\\b[^>]*>").matcher(text);
        while (tags.find()) {
            Matcher src = Pattern.compile(
                    "(?i)(?:src|data-src)\\s*=\\s*[\"']([^\"']+)[\"']").matcher(tags.group());
            while (src.find()) {
                String value = resolve(base, decodeEntities(src.group(1)));
                String low = value.toLowerCase(Locale.US);
                if (low.startsWith("https://")
                        && !found.contains(value)) {
                    found.add(value);
                }
            }
        }
        return found;
    }

    private static String titleOf(String html, String pageUrl) {
        String raw = "";
        Matcher m = Pattern.compile("(?is)<title\\b[^>]*>(.*?)</title>").matcher(html);
        if (m.find()) {
            raw = m.group(1);
        }
        if (raw.trim().length() == 0) {
            raw = meta(html, "og:title");
        }
        if (raw.trim().length() == 0) {
            raw = meta(html, "twitter:title");
        }
        String clean = decodeEntities(raw.replaceAll("(?is)<[^>]+>", " "))
                .replaceAll("\\s+", " ").trim();
        clean = Sniff.cleanTitle(clean);
        if (clean.length() == 0) {
            clean = titleFromUrl(pageUrl);
        }
        return clean;
    }

    private static String titleFromUrl(String url) {
        String name = Hls.fileName(url);
        try {
            name = java.net.URLDecoder.decode(name, "UTF-8");
        } catch (Exception ignored) {
        }
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
        name = Sniff.cleanTitle(name.replace('_', ' '));
        if (name.length() == 0) {
            String host = hostName(url);
            name = host.length() > 0 ? host : "Download";
        }
        return name;
    }

    private static String imageOf(String html, String pageUrl) {
        String[] keys = {"og:image", "og:image:url", "og:image:secure_url",
                "twitter:image", "twitter:image:src"};
        for (String key : keys) {
            String value = meta(html, key);
            if (value.length() > 0) {
                return resolve(pageUrl, decodeEntities(value));
            }
        }
        // The site's icon is the next best logo; prefer the larger touch icon.
        String best = "";
        Matcher links = Pattern.compile("(?is)<link\\b[^>]*>").matcher(html);
        while (links.find()) {
            String tag = links.group();
            String lower = tag.toLowerCase(Locale.US);
            if (!lower.contains("icon")) {
                continue;
            }
            Matcher href = Pattern.compile("(?i)href\\s*=\\s*[\"']([^\"']+)[\"']").matcher(tag);
            if (href.find()) {
                String value = resolve(pageUrl, decodeEntities(href.group(1)));
                if (lower.contains("apple-touch") || lower.contains("180") || best.length() == 0) {
                    best = value;
                }
            }
        }
        return best;
    }

    /** Reads a meta tag's content whichever order its attributes were written in. */
    private static String meta(String html, String key) {
        Matcher tags = Pattern.compile("(?is)<meta\\b[^>]*>").matcher(html);
        String lowerKey = key.toLowerCase(Locale.US);
        while (tags.find()) {
            String tag = tags.group();
            Matcher attrs = Pattern.compile(
                    "(?i)([a-zA-Z][a-zA-Z0-9:_-]*)\\s*=\\s*[\"']([^\"']*)[\"']").matcher(tag);
            String name = "";
            String content = "";
            while (attrs.find()) {
                String attr = attrs.group(1).toLowerCase(Locale.US);
                String value = attrs.group(2);
                if (attr.equals("property") || attr.equals("name") || attr.equals("itemprop")) {
                    name = value.toLowerCase(Locale.US);
                } else if (attr.equals("content")) {
                    content = value;
                }
            }
            if (name.equals(lowerKey) && content.length() > 0) {
                return content;
            }
        }
        return "";
    }

    private static String youtubeIn(String html, String pageUrl) {
        String direct = YouTube.videoId(pageUrl);
        if (direct != null) {
            return direct;
        }
        Matcher m = Pattern.compile(
                "(?i)youtube(?:-nocookie)?\\.com/(?:embed|shorts|live|v)/([A-Za-z0-9_-]{11})")
                .matcher(html);
        if (m.find()) {
            return m.group(1);
        }
        m = Pattern.compile("(?i)youtu\\.be/([A-Za-z0-9_-]{11})").matcher(html);
        if (m.find()) {
            return m.group(1);
        }
        return "";
    }

    static String resolve(String base, String value) {
        if (value == null) {
            return "";
        }
        String ref = value.trim();
        if (ref.length() == 0) {
            return "";
        }
        if (ref.startsWith("//")) {
            ref = "https:" + ref;
        }
        try {
            String full = new URL(new URL(base), ref).toString();
            return full.startsWith("http://") ? "" : full;
        } catch (Exception e) {
            return ref.startsWith("https://") ? ref : "";
        }
    }

    /** Reverses the escapes sites put around links in script blocks. */
    private static String unescape(String html) {
        if (html == null) {
            return "";
        }
        String text = html;
        text = text.replace("\\/", "/");
        text = text.replace("\\u002F", "/").replace("\\u002f", "/");
        text = text.replace("\\u003A", ":").replace("\\u003a", ":");
        text = text.replace("\\u003D", "=").replace("\\u003d", "=");
        text = text.replace("\\u0026", "&");
        text = text.replace("\\x2F", "/").replace("\\x2f", "/");
        text = text.replace("\\x3D", "=").replace("\\x3d", "=");
        text = text.replace("\\x26", "&");
        return text;
    }

    private static String decodeEntities(String text) {
        if (text == null) {
            return "";
        }
        String value = text;
        value = value.replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&#x27;", "'")
                .replace("&lt;", "<").replace("&gt;", ">")
                .replace("&nbsp;", " ");
        Matcher numeric = Pattern.compile("&#(x?[0-9a-fA-F]+);").matcher(value);
        StringBuffer out = new StringBuffer();
        while (numeric.find()) {
            String code = numeric.group(1);
            try {
                int point = code.startsWith("x") || code.startsWith("X")
                        ? Integer.parseInt(code.substring(1), 16)
                        : Integer.parseInt(code);
                numeric.appendReplacement(out,
                        Matcher.quoteReplacement(new String(Character.toChars(point))));
            } catch (Exception e) {
                numeric.appendReplacement(out, Matcher.quoteReplacement(numeric.group()));
            }
        }
        numeric.appendTail(out);
        return out.toString();
    }
}
