package com.everythingmoe.app;

import android.content.Context;
import android.net.Uri;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Host based ad and tracker blocking, the same idea uBlock Origin Lite uses for its
 * network rules, applied inside WebView through shouldInterceptRequest. Ads are matched
 * on the host and on every parent domain, so a block on example.com also covers
 * cdn.ads.example.com. Element hiding uses the bundled EasyList selectors as CSS.
 */
final class Blocker {

    private static volatile Set<String> ads;
    private static volatile Set<String> trackers;
    private static volatile boolean loading;
    private static volatile String cosmeticBase;
    private static volatile String cosmeticCache;
    private static volatile String cosmeticKey;
    private static volatile String customRaw;
    private static volatile Set<String> customSet;

    /**
     * Unambiguous ad and tracking endpoints. Host lists catch the networks; these catch
     * first party paths and cache busters on the sites themselves, where a host rule by
     * definition has to let the page through.
     */
    private static final String[] AD_PATHS = {
            "/pagead/", "/googleads/", "/adserver", "/adservice", "/adsystem",
            "/advertisement", "/ad_banner", "/ad-banner", "/adsense", "/adzone",
            "/adslot", "/ad_slot", "/adunit", "/ad_unit", "/popunder", "/prebid",
            "/pubads", "/vast/", "/vpaid/", "/preroll/", "/midroll/", "/sponsored",
            "/tracking/", "/tracker/", "/track/", "/beacon", "/telemetry",
            "/analytics/", "/gtag/", "/ga.js", "/analytics.js", "/fbevents.js",
            "/gtm.js", "/hotjar", "/clarity/", "/mixpanel", "/amplitude",
            "/heapanalytics", "/posthog", "/matomo", "/piwik", "/optimizely",
            "/quantserve", "/scorecardresearch", "/moatads", "/adnxs", "/criteo",
            "/taboola", "/outbrain", "/revcontent", "/mgid/", "/zergnet"
    };

    /** Query names only ad or tracking pixels need; ordinary links keep their utm tags. */
    private static final String[] AD_QUERIES = {
            "gclid=", "fbclid=", "msclkid=", "dclid=", "wbraid=", "gbraid=",
            "yclid=", "ttclid=", "twclid=", "li_fat_id=", "mc_cid=", "mc_eid=",
            "_ga=", "_gl=", "adid=", "ad_id=", "adset_id=", "campaign_id=",
            "creative_id=", "click_id=", "clickid=", "adslot=", "ad_slot=",
            "adunit=", "ad_unit=", "adzone=", "ad_zone=", "placement_id=",
            "placementid=", "tracking_id=", "trackingid="
    };

    private Blocker() {
    }

    /** How many of each list's entries are in force, for the settings screens. */
    static int adPathCount() {
        return AD_PATHS.length;
    }

    static int adQueryCount() {
        return AD_QUERIES.length;
    }

    static void warmUp(final Context context) {
        if (ads != null || loading) {
            return;
        }
        loading = true;
        Thread thread = Bg.thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ads = readHosts(context, "ads.txt");
                    if (Extras.aggressive(context)) {
                        trackers = readHosts(context, "trackers.txt");
                    }
                } catch (Throwable ignored) {
                    ads = new HashSet<String>();
                } finally {
                    loading = false;
                }
            }
        }, "em-blocklist");
        thread.setDaemon(true);
        thread.start();
    }

    /** Loads the tracker list lazily, only when the stronger level is selected. */
    static void ensureLevel(final Context context) {
        if (!Extras.aggressive(context) || trackers != null || loading) {
            return;
        }
        Thread thread = Bg.thread(new Runnable() {
            @Override
            public void run() {
                try {
                    trackers = readHosts(context, "trackers.txt");
                } catch (Throwable ignored) {
                    trackers = new HashSet<String>();
                }
            }
        }, "em-trackers");
        thread.setDaemon(true);
        thread.start();
    }

    static boolean ready() {
        return ads != null;
    }

    /** Drops every cached list so the next warmUp reads the installed pack again. */
    static void forget() {
        ads = null;
        trackers = null;
        loading = false;
        cosmeticBase = null;
        cosmeticCache = null;
        cosmeticKey = null;
    }

    static int adHosts() {
        Set<String> set = ads;
        return set == null ? 0 : set.size();
    }

    static int trackerHosts() {
        Set<String> set = trackers;
        return set == null ? 0 : set.size();
    }

    /** True for an unambiguous first party ad, beacon or tracking request. */
    static boolean strict(Uri uri) {
        if (uri == null) {
            return false;
        }
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.US);
        if (path.length() > 0) {
            if (path.equals("/pixel") || path.equals("/track")) {
                return true;
            }
            for (String marker : AD_PATHS) {
                if (path.contains(marker)) {
                    return true;
                }
            }
        }
        String query = uri.getQuery();
        if (query != null) {
            String value = query.toLowerCase(Locale.US);
            for (String key : AD_QUERIES) {
                if (value.contains(key) || value.startsWith(key)) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean blocks(Context context, String host) {
        if (host == null || host.length() == 0 || ads == null) {
            return false;
        }
        return blocksHost(host, ads, trackers, customHosts(context));
    }

    /** Host and parent domain matching without Android types, so tests can call it. */
    static boolean blocksHost(String host, Set<String> adSet, Set<String> trackerSet,
                              Set<String> extra) {
        if (host == null || host.length() == 0 || adSet == null) {
            return false;
        }
        String value = host.toLowerCase(Locale.US);
        while (value.length() > 0) {
            if (adSet.contains(value)) {
                return true;
            }
            if (trackerSet != null && trackerSet.contains(value)) {
                return true;
            }
            if (extra != null && extra.contains(value)) {
                return true;
            }
            int dot = value.indexOf('.');
            if (dot < 0) {
                break;
            }
            value = value.substring(dot + 1);
        }
        return false;
    }

    static String cosmeticCss(Context context) {
        String base = cosmeticBase;
        if (base == null) {
            try {
                base = readText(context, "cosmetic.css");
            } catch (Throwable ignored) {
                base = "";
            }
            cosmeticBase = base;
        }
        String custom = Extras.customSelectors(context);
        String cached = cosmeticCache;
        if (cached != null && custom.equals(cosmeticKey)) {
            return cached;
        }
        StringBuilder css = new StringBuilder(base);
        for (String line : custom.split("\n")) {
            String selector = line.trim();
            if (selector.length() == 0 || selector.startsWith("!")) {
                continue;
            }
            css.append('\n').append(selector).append(" { display: none !important; }");
        }
        cosmeticKey = custom;
        cosmeticCache = css.toString();
        return cosmeticCache;
    }

    private static Set<String> customHosts(Context context) {
        String raw = Extras.customDomains(context);
        Set<String> cached = customSet;
        if (cached != null && raw.equals(customRaw)) {
            return cached;
        }
        Set<String> set = new HashSet<String>();
        for (String line : raw.split("\n")) {
            String value = line.trim().toLowerCase();
            if (value.startsWith("||")) {
                value = value.substring(2);
            }
            if (value.endsWith("^")) {
                value = value.substring(0, value.length() - 1);
            }
            if (value.length() > 2) {
                set.add(value);
            }
        }
        customRaw = raw;
        customSet = set;
        return set;
    }

    /** Opens the installed list pack first, then the copy bundled in the APK. */
    private static InputStream open(Context context, String asset) throws Exception {
        File installed = BlockLists.file(context, asset);
        if (installed != null) {
            return new FileInputStream(installed);
        }
        return context.getAssets().open(asset);
    }

    private static Set<String> readHosts(Context context, String asset) throws Exception {
        Set<String> set = new HashSet<String>(32768);
        InputStream input = open(context, asset);
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, "UTF-8"), 65536);
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                String value = line.trim();
                if (value.length() == 0 || value.charAt(0) == '#') {
                    continue;
                }
                set.add(value.toLowerCase());
            }
        } finally {
            reader.close();
        }
        return set;
    }

    private static String readText(Context context, String asset) throws Exception {
        StringBuilder text = new StringBuilder();
        InputStream input = open(context, asset);
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, "UTF-8"), 65536);
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                text.append(line).append('\n');
            }
        } finally {
            reader.close();
        }
        return text.toString();
    }
}