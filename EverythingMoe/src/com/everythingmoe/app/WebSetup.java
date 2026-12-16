package com.everythingmoe.app;

import android.webkit.WebSettings;
import android.webkit.WebView;

/**
 * One place for the WebView defaults and user-agent strings, so the browser, Google
 * screens, X reader and offline toolbox cannot drift apart or reintroduce mixed content.
 */
final class WebSetup {

    static final String MOBILE_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";
    static final String DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
    /** Minimal identity for background HTTP requests that only need a normal browser shape. */
    static final String HTTP_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36";

    private WebSetup() {
    }

    /** Shared hardening defaults; callers add only what their screen needs. */
    static WebSettings base(WebView web) {
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(false);
        return settings;
    }

    /** Drops the "wv" marker and legacy Version token so sites treat the app as Chrome. */
    static String cleanUserAgent(WebSettings settings) {
        return settings.getUserAgentString().replace("; wv", "").replace(" Version/4.0", "");
    }
}
