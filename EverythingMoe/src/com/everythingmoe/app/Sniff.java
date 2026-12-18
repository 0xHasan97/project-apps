package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sites almost never show the address of the file they play: the player builds it in
 * script, or asks for a playlist that lists the parts. Two things are watched here, the
 * same way the big downloader apps cover every site without a rule per site: the
 * requests the page makes, and the player itself, through a small script in the page.
 * Whatever they turn up is offered in the page menu.
 */
final class Sniff {

    private static final Object LOCK = new Object();
    private static final List<Item> items = new ArrayList<Item>();
    private static String page = "";
    private static volatile Runnable listener;

    static final class Item {
        String url = "";
        String mime = "";
        long size = -1;
        int height;
        String quality = "";
    }

    private Sniff() {
    }

    /** Tells the browser window when the list gains or loses media, for its download mark. */
    static void setListener(Runnable value) {
        listener = value;
    }

    private static void changed() {
        Runnable current = listener;
        if (current != null) {
            current.run();
        }
    }

    /** A new page starts with an empty list; the old page's media is no longer on screen. */
    static void begin(String pageUrl) {
        synchronized (LOCK) {
            page = pageUrl == null ? "" : pageUrl;
            items.clear();
        }
        changed();
    }

    static int count() {
        synchronized (LOCK) {
            return items.size();
        }
    }

    static List<Item> list() {
        synchronized (LOCK) {
            return new ArrayList<Item>(items);
        }
    }

    static String page() {
        synchronized (LOCK) {
            return page;
        }
    }

    /** Returns true when this is a link the list did not have yet. */
    static boolean note(String url, String mime) {
        if (!looks(url)) {
            return false;
        }
        String clean = url.trim();
        boolean added = false;
        boolean first;
        synchronized (LOCK) {
            for (Item item : items) {
                if (item.url.equals(clean)) {
                    return false;
                }
            }
            Item item = new Item();
            item.url = clean;
            item.mime = mime == null ? "" : mime.trim().toLowerCase(Locale.US);
            if (items.size() >= 40) {
                items.remove(items.size() - 1);
            }
            items.add(0, item);
            first = items.size() == 1;
            added = true;
        }
        if (added) {
            changed();
        }
        return first;
    }

    /** Every request the page makes passes here before it is answered. */
    static boolean observe(Uri uri) {
        if (uri == null) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return false;
        }
        return note(uri.toString(), "");
    }

    /** True for the links that are worth offering: a file or a stream playlist. */
    static boolean looks(String url) {
        if (url == null || url.length() < 8) {
            return false;
        }
        String low = url.toLowerCase(Locale.US);
        if (low.startsWith("data:") || low.startsWith("blob:")) {
            return false;
        }
        int cut = low.indexOf('#');
        if (cut > 0) {
            low = low.substring(0, cut);
        }
        cut = low.indexOf('?');
        String path = cut > 0 ? low.substring(0, cut) : low;
        String[] ends = {".m3u8", ".mpd", ".mp4", ".m4v", ".webm", ".mkv", ".mov",
                ".flv", ".ts", ".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wav",
                ".torrent", ".pdf", ".epub", ".zip", ".rar", ".7z", ".apk"};
        for (String end : ends) {
            if (path.endsWith(end)) {
                return true;
            }
        }
        // Playlists are often named after the video instead of the format.
        return path.endsWith("/playlist") || path.contains("/master.m3u8");
    }

    /** Runs the hook in the page; the script guards itself against running twice. */
    static void inject(WebView web) {
        if (web == null) {
            return;
        }
        try {
            web.evaluateJavascript(SCRIPT, null);
        } catch (Throwable ignored) {
        }
    }

    /** The page itself reports every address a player is pointed at. */
    private static final String SCRIPT = "(function(){"
            + "if(window.__emSniff)return;window.__emSniff=1;"
            + "function send(u,t){try{if(!u||typeof u!=='string')return;"
            + "if(u.slice(0,5)==='blob:'||u.slice(0,5)==='data:')return;"
            + "EMApp.media(u,t||'',window.__emBridgeToken||'');}catch(e){}}"
            + "var re=/\\.(m3u8|mpd|mp4|m4v|webm|mkv|mov|flv|ts|mp3|m4a|aac|ogg|opus|wav)([?#]|$)/i;"
            + "function check(u,t){if(!u)return;u=String(u);"
            + "if(u.slice(0,5)==='blob:'||u.slice(0,5)==='data:')return;"
            + "if(re.test(u)||u.indexOf('.m3u8')>-1||u.indexOf('/playlist')>-1)send(u,t);}"
            + "try{var mp=HTMLMediaElement.prototype,d=Object.getOwnPropertyDescriptor(mp,'src');"
            + "if(d&&d.set){Object.defineProperty(mp,'src',{configurable:true,enumerable:d.enumerable,"
            + "get:function(){return d.get.call(this);},"
            + "set:function(v){try{d.set.call(this,v);}catch(e){};"
            + "check(v,this.tagName==='AUDIO'?'audio':'video');}});}}catch(e){}"
            + "function scan(){try{var l=document.querySelectorAll('video,audio,source');"
            + "for(var i=0;i<l.length;i++){var e=l[i],t=(e.tagName==='AUDIO')?'audio':'video';"
            + "if(e.src)check(e.src,t);try{if(e.currentSrc)check(e.currentSrc,t);}catch(x){}"
            + "if(e.querySelectorAll){var s=e.querySelectorAll('source');"
            + "for(var j=0;j<s.length;j++)check(s[j].src,t);}}}catch(e){}}"
            + "try{var xo=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(m,u){"
            + "try{check(u);}catch(e){};return xo.apply(this,arguments);};}catch(e){}"
            + "try{if(window.fetch){var f=window.fetch;window.fetch=function(i){"
            + "try{check(typeof i==='string'?i:(i&&i.url));}catch(e){};return f.apply(this,arguments);};}}catch(e){}"
            + "try{new MutationObserver(function(ms){for(var i=0;i<ms.length;i++){var t=ms[i].target;"
            + "if(t&&t.tagName&&/^(VIDEO|AUDIO|SOURCE)$/.test(t.tagName)){scan();return;}}}).observe("
            + "document.documentElement||document,{childList:true,subtree:true,attributes:true,"
            + "attributeFilter:['src']});}catch(e){}"
            + "if(document.readyState==='loading'){document.addEventListener('DOMContentLoaded',scan);}"
            + "else{scan();}"
            + "setInterval(scan,2500);"
            + "})();";

    /** Builds the list of what can be saved, with the size or the quality of each. */
    static void prompt(final Activity activity, String title, String pageUrl) {
        final List<Item> found = shortlist(list());
        if (found.isEmpty()) {
            Toast.makeText(activity, "Play the video once, then tap the download button",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(activity, "Looking for the files", Toast.LENGTH_SHORT).show();
        final String name = cleanTitle(title);
        final String referer = pageUrl == null ? page() : pageUrl;
        final String agent = Downloads.agent();
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                final List<Pick> picks;
                List<Pick> gathered = new ArrayList<Pick>();
                for (Item item : found) {
                    try {
                        resolve(item, referer, agent, gathered);
                    } catch (Exception ignored) {
                    }
                }
                picks = settle(gathered);
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing()) {
                            return;
                        }
                        show(activity, name, referer, agent, picks);
                    }
                });
            }
        }).start();
    }

    /**
     * A player asks for every little part of a stream by name, and those parts are not
     * things to offer once the playlist that lists them is already known.
     */
    private static List<Item> shortlist(List<Item> all) {
        List<String> hosts = new ArrayList<String>();
        for (Item item : all) {
            if (item.url.toLowerCase(Locale.US).contains(".m3u8")) {
                String host = host(item.url);
                if (host.length() > 0 && !hosts.contains(host)) {
                    hosts.add(host);
                }
            }
        }
        List<Item> kept = new ArrayList<Item>();
        for (Item item : all) {
            String low = item.url.toLowerCase(Locale.US);
            boolean part = low.contains(".ts") || low.contains(".m4s") || low.contains(".aac");
            if (part && hosts.contains(host(item.url))) {
                continue;
            }
            kept.add(item);
        }
        return kept;
    }

    private static String host(String url) {
        try {
            String host = new URL(url).getHost();
            return host == null ? "" : host.toLowerCase(Locale.US);
        } catch (Exception e) {
            return "";
        }
    }

    static final class Pick {
        String label = "";
        String url = "";
        String audioUrl = "";
        String mime = "";
        String host = "";
        int height;
        boolean stream;
        boolean dash;
        boolean fromMaster;
    }

    /** Turns one address into one or more rows, adding the size and the heights. */
    static void resolve(Item item, String referer, String agent, List<Pick> picks) {
        String low = item.url.toLowerCase(Locale.US);
        if (low.contains(".m3u8")) {
            Downloads.Job probe = probe(referer, agent);
            String text;
            try {
                text = Hls.text(probe, item.url);
            } catch (java.io.IOException e) {
                return;
            }
            if (!Hls.isMaster(text)) {
                Pick pick = new Pick();
                pick.label = "Stream - save as one file (" + Hls.segments(text, item.url).size()
                        + " parts)";
                pick.url = item.url;
                pick.host = host(item.url);
                pick.stream = true;
                picks.add(pick);
                return;
            }
            List<Hls.Variant> variants = Hls.variants(text, item.url);
            java.util.Collections.sort(variants, new java.util.Comparator<Hls.Variant>() {
                @Override
                public int compare(Hls.Variant left, Hls.Variant right) {
                    if (left.separate != right.separate) {
                        return left.separate ? 1 : -1;
                    }
                    return right.height - left.height;
                }
            });
            for (Hls.Variant variant : variants) {
                Pick pick = new Pick();
                String quality = variant.height > 0 ? variant.height + "p"
                        : (variant.bandwidth > 0 ? (variant.bandwidth / 1000) + " kbps" : "stream");
                pick.label = quality + (variant.separate ? " - picture only" : " - stream");
                pick.url = variant.url;
                pick.audioUrl = variant.audioUrl;
                pick.host = host(item.url);
                pick.stream = true;
                pick.fromMaster = true;
                picks.add(pick);
            }
            if (picks.isEmpty()) {
                Pick pick = new Pick();
                pick.label = "Stream - save as one file";
                pick.url = item.url;
                pick.stream = true;
                picks.add(pick);
            }
            return;
        }
        if (low.contains(".mpd")) {
            Downloads.Job probe = probe(referer, agent);
            Dash.Manifest manifest;
            try {
                manifest = Dash.read(Hls.text(probe, item.url), item.url);
            } catch (java.io.IOException e) {
                return;
            }
            List<Dash.Rep> pictures = new ArrayList<Dash.Rep>(manifest.video);
            java.util.Collections.sort(pictures, new java.util.Comparator<Dash.Rep>() {
                @Override
                public int compare(Dash.Rep left, Dash.Rep right) {
                    if (left.height != right.height) {
                        return right.height - left.height;
                    }
                    return right.bandwidth > left.bandwidth ? 1 : -1;
                }
            });
            int last = -1;
            for (Dash.Rep picture : pictures) {
                if (picture.height == last) {
                    continue;
                }
                last = picture.height;
                Pick pick = new Pick();
                pick.label = (picture.height > 0 ? picture.height + "p" : "Stream")
                        + (manifest.audio.isEmpty() ? " - picture only" : " - stream");
                pick.url = item.url;
                pick.height = picture.height;
                pick.stream = true;
                pick.dash = true;
                pick.host = host(item.url);
                pick.fromMaster = true;
                picks.add(pick);
            }
            if (pictures.isEmpty()) {
                Pick pick = new Pick();
                pick.label = "DASH stream - no picture track listed in the manifest";
                pick.url = "";
                picks.add(pick);
            }
            return;
        }
        long size = item.size > 0 ? item.size : Hls.length(referer, agent, item.url);
        String name = Hls.fileName(item.url);
        Pick pick = new Pick();
        pick.label = (name.length() > 0 ? name : "file") + (size > 0 ? " (" + Downloads.size(size) + ")" : "");
        pick.url = item.url;
        pick.mime = item.mime;
        picks.add(pick);
    }

    /**
     * A page often asks for one quality playlist after the master that lists all of them.
     * When the qualities are already on offer, that lone playlist would only repeat one
     * of them, so it is dropped.
     */
    static List<Pick> settle(List<Pick> picks) {
        List<Pick> kept = new ArrayList<Pick>();
        for (Pick pick : picks) {
            if (pick.stream && !pick.fromMaster && pick.host.length() > 0) {
                boolean covered = false;
                for (Pick other : picks) {
                    if (other.fromMaster && other.host.equals(pick.host)) {
                        covered = true;
                        break;
                    }
                }
                if (covered) {
                    continue;
                }
            }
            kept.add(pick);
        }
        return kept;
    }

    private static Downloads.Job probe(String referer, String agent) {
        Downloads.Job job = new Downloads.Job();
        job.ua = agent;
        job.source = referer;
        try {
            job.cookie = CookieManager.getInstance().getCookie(referer);
        } catch (Throwable ignored) {
        }
        return job;
    }

    private static void show(final Activity activity, final String name, final String referer,
            final String agent, final List<Pick> picks) {
        if (picks.isEmpty()) {
            Toast.makeText(activity, "Nothing here can be saved", Toast.LENGTH_LONG).show();
            return;
        }
        String[] labels = new String[picks.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = picks.get(i).label;
        }
        String detail = "Choose what to download";
        try {
            String foundHost = new URL(referer).getHost();
            if (foundHost != null && foundHost.length() > 0) {
                detail = foundHost + " \u00b7 choose what to download";
            }
        } catch (Exception ignored) {
        }
        Menus.sheetPicture(activity, name.length() > 0 ? name : "Save from this page",
                detail, favicon(referer), labels, -1,
                new Menus.Choice() {
            @Override
            public void picked(int which) {
                Pick pick = picks.get(which);
                if (pick.url.length() == 0) {
                    Toast.makeText(activity, pick.label, Toast.LENGTH_LONG).show();
                    return;
                }
                if (pick.dash) {
                    Downloads.startDash(activity, name, pick.url, pick.height, referer, agent);
                } else if (pick.stream) {
                    Downloads.startHls(activity, name, pick.url, pick.audioUrl, referer, agent);
                } else {
                    Downloads.start(activity, pick.url, nameWith(name, pick.url),
                            pick.mime, referer);
                }
            }
        });
    }

    /** The site's own icon, used as the popup logo when no video thumbnail is known. */
    static String favicon(String pageUrl) {
        if (pageUrl == null) {
            return "";
        }
        try {
            Uri uri = Uri.parse(pageUrl);
            String host = uri.getHost();
            if (host == null || host.length() == 0) {
                return "";
            }
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http")
                    || scheme.equalsIgnoreCase("https"))) {
                scheme = "https";
            }
            return scheme + "://" + host + "/favicon.ico";
        } catch (Exception e) {
            return "";
        }
    }

    static String cleanTitle(String title) {
        if (title == null) {
            return "";
        }
        String clean = title.trim();
        int cut = clean.indexOf(" | ");
        if (cut > 4) {
            clean = clean.substring(0, cut);
        }
        clean = clean.replaceAll("[\\\\/:*?\"<>|]+", " ").replaceAll("\\s+", " ").trim();
        if (clean.length() > 70) {
            clean = clean.substring(0, 70).trim();
        }
        return clean;
    }

    static String nameWith(String base, String url) {
        String file = Hls.fileName(url);
        if (base.length() == 0) {
            return file;
        }
        int dot = file.lastIndexOf('.');
        String ext = dot > 0 ? file.substring(dot + 1) : "mp4";
        return base + "." + ext;
    }
}