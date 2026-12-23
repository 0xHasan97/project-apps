package com.everythingmoe.app;

import android.content.Intent;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

/** The EMApp JavaScript bridge mounted in BrowserActivity's WebView. */
final class BrowserBridge {

    private final BrowserActivity host;
    /** Bridge call budget: at most BUDGET_CALLS calls in one BUDGET_WINDOW_MS window. */
    private static final int BUDGET_CALLS = 30;
    private static final long BUDGET_WINDOW_MS = 10000;
    private long windowStart;
    private int windowCount;

    BrowserBridge(BrowserActivity host) {
        this.host = host;
    }

    /** True while the page is inside its call budget. Extra calls are dropped. */
    private synchronized boolean allow() {
        long now = android.os.SystemClock.uptimeMillis();
        if (windowStart == 0 || now - windowStart >= BUDGET_WINDOW_MS) {
            windowStart = now;
            windowCount = 0;
        }
        if (windowCount >= BUDGET_CALLS) {
            return false;
        }
        windowCount++;
        return true;
    }

    /** Calls from the GM_download shim in the userscript engine. */
    @JavascriptInterface
    public void download(final String url, final String name, final String mime,
                         final String token) {
        if (!allow()) {
            return;
        }
        if (!host.validBridgeToken(token) || !host.httpUrl(url)
                || !host.trustedForDownload()) {
            return;
        }
        long touched = host.lastTouchAt;
        if (touched <= 0 || android.os.SystemClock.uptimeMillis() - touched > 15000) {
            return;
        }
        // The page's name and MIME are ignored: the download engine derives both from
        // the URL itself, so a script cannot force an executable or disguise a type.
        final String page = host.pageUrl;
        host.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Downloads.start(host, url, "", "", page);
            }
        });
    }

    @JavascriptInterface
    public String version() {
        return "2";
    }

    /** A source the page pointed a player at. */
    @JavascriptInterface
    public void media(final String url, final String mime, final String token) {
        if (!allow()) {
            return;
        }
        if (!host.validBridgeToken(token) || !host.httpUrl(url)
                || !host.httpUrl(host.pageUrl)) {
            return;
        }
        if (!Sniff.note(url, mime)) {
            return;
        }
        host.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (host.isFinishing()) {
                    return;
                }
                host.updateDownloadButton();
                Toast.makeText(host, "Video found - tap the download button",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** Age-gated X profiles open in the reader instead of the login wall. */
    @JavascriptInterface
    public void openX(final String handle, final String token) {
        if (!allow()) {
            return;
        }
        if (!host.validBridgeToken(token) || !XGate.matches(host.pageUrl)) {
            return;
        }
        if (handle == null) {
            return;
        }
        final String user = handle.trim();
        if (!user.matches("[A-Za-z0-9_]{1,20}")) {
            return;
        }
        host.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (host.isFinishing()) {
                    return;
                }
                Intent intent = new Intent(host, XViewerActivity.class);
                intent.putExtra(XViewerActivity.EXTRA_HANDLE, user);
                intent.putExtra(XViewerActivity.EXTRA_NAME, host.siteName);
                host.startActivity(intent);
                host.finish();
            }
        });
    }
}
