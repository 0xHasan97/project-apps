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

    /** Cross-origin request for the userscript GM_xmlhttpRequest shim. */
    @JavascriptInterface
    public void request(final String token, final String id, final String method,
                        final String url, final String headersJson, final String body) {
        if (!allow()) {
            return;
        }
        if (!host.validBridgeToken(token) || !host.httpUrl(url) || id == null
                || id.length() > 64) {
            return;
        }
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                java.net.HttpURLConnection connection = null;
                int status = -1;
                String statusText = "";
                String text = "";
                String finalUrl = url == null ? "" : url;
                StringBuilder responseHeaders = new StringBuilder();
                try {
                    connection = (java.net.HttpURLConnection)
                            new java.net.URL(url).openConnection();
                    String verb = method == null || method.length() == 0 ? "GET"
                            : method.toUpperCase(java.util.Locale.US);
                    connection.setRequestMethod(verb);
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(20000);
                    connection.setInstanceFollowRedirects(true);
                    connection.setRequestProperty("User-Agent", WebSetup.MOBILE_UA);
                    if (headersJson != null && headersJson.length() > 0) {
                        org.json.JSONObject headers = new org.json.JSONObject(headersJson);
                        java.util.Iterator<String> keys = headers.keys();
                        while (keys.hasNext()) {
                            String key = keys.next();
                            if (key != null && key.length() > 0) {
                                connection.setRequestProperty(key, headers.optString(key));
                            }
                        }
                    }
                    if (body != null && body.length() > 0 && !"GET".equals(verb)
                            && !"HEAD".equals(verb)) {
                        connection.setDoOutput(true);
                        java.io.OutputStream out = connection.getOutputStream();
                        try {
                            out.write(body.getBytes("UTF-8"));
                        } finally {
                            out.close();
                        }
                    }
                    status = connection.getResponseCode();
                    statusText = connection.getResponseMessage() == null ? ""
                            : connection.getResponseMessage();
                    finalUrl = connection.getURL() == null ? url
                            : connection.getURL().toString();
                    for (java.util.Map.Entry<String, java.util.List<String>> entry
                            : connection.getHeaderFields().entrySet()) {
                        if (entry.getKey() != null && entry.getValue() != null) {
                            responseHeaders.append(entry.getKey()).append(": ");
                            for (int i = 0; i < entry.getValue().size(); i++) {
                                if (i > 0) {
                                    responseHeaders.append(", ");
                                }
                                responseHeaders.append(entry.getValue().get(i));
                            }
                            responseHeaders.append("\r\n");
                        }
                    }
                    java.io.InputStream in = status >= 400 ? connection.getErrorStream()
                            : connection.getInputStream();
                    if (in != null) {
                        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
                        byte[] chunk = new byte[16384];
                        int got;
                        while ((got = in.read(chunk)) > 0 && buffer.size() < 4 * 1024 * 1024) {
                            buffer.write(chunk, 0, got);
                        }
                        in.close();
                        text = new String(buffer.toByteArray(), "UTF-8");
                    }
                } catch (Throwable bad) {
                    status = -1;
                    statusText = bad.getMessage() == null ? "request failed"
                            : bad.getMessage();
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
                final int code = status;
                final String reason = statusText;
                final String reply = text;
                final String at = finalUrl;
                final String headerText = responseHeaders.toString();
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        host.evalScript("window.__emGmXhr&&window.__emGmXhr("
                                + org.json.JSONObject.quote(id) + "," + code + ","
                                + org.json.JSONObject.quote(reason) + ","
                                + org.json.JSONObject.quote(reply) + ","
                                + org.json.JSONObject.quote(at) + ","
                                + org.json.JSONObject.quote(headerText) + ");");
                    }
                });
            }
        }, "em-userscript-xhr").start();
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
