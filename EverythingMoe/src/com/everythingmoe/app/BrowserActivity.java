package com.everythingmoe.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

public class BrowserActivity extends Activity {

    static final String EXTRA_URL = "url";
    static final String EXTRA_NAME = "name";

    private static final int FILE_CHOOSER_REQUEST = 1001;
    private static final int EXTENSIONS_REQUEST = 1002;
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private WebView web;
    private ProgressBar progress;
    private TextView titleView;
    private TextView backGlyph;
    private TextView forwardGlyph;
    private View errorPanel;
    private TextView errorDetail;
    private FrameLayout content;
    private View rootView;

    private String startUrl;
    private String siteName;
    private volatile String currentHost;
    private int settingsVersion;
    private String mobileUa;
    private boolean desktopMode = false;
    private boolean blockPopups = true;
    private ValueCallback<Uri[]> pendingFileCallback;
    private View fullscreenView;
    private SystemBars bars;
    private WebChromeClient.CustomViewCallback fullscreenCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        startUrl = getIntent().getStringExtra(EXTRA_URL);
        if (startUrl == null || startUrl.length() == 0) {
            startUrl = "https://everythingmoe.com/";
        }
        siteName = getIntent().getStringExtra(EXTRA_NAME);

        Blocker.warmUp(getApplicationContext());
        settingsVersion = Extras.version(this);

        buildUi();
        configureWebView();
        registerBackHandler();
        bars = SystemBars.install(this, rootView);

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
        } else {
            web.loadUrl(startUrl);
        }
    }

    private TextView glyph(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Ui.TEXT);
        view.setTextSize(22f);
        view.setGravity(Gravity.CENTER);
        view.setPadding(Ui.dp(this, 11), Ui.dp(this, 6), Ui.dp(this, 11), Ui.dp(this, 6));
        return view;
    }
    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF111820);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2));

        backGlyph = glyph("\u2190");
        forwardGlyph = glyph("\u2192");
        TextView homeGlyph = glyph("\u2302");
        TextView reloadGlyph = glyph("\u27F3");
        TextView menuGlyph = glyph("\u22EE");

        titleView = Ui.label(this, siteName == null ? "EverythingMoe" : siteName, 14f, Ui.TEXT, true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        titleView.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        bar.addView(backGlyph);
        bar.addView(forwardGlyph);
        bar.addView(homeGlyph);
        bar.addView(titleView);
        bar.addView(reloadGlyph);
        bar.addView(menuGlyph);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        if (progress.getProgressDrawable() != null) {
            progress.getProgressDrawable().setTint(Ui.ACCENT);
        }

        content = new FrameLayout(this);

        web = new WebView(this);
        content.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        errorPanel = buildErrorPanel();
        content.addView(errorPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)));
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)));
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        rootView = root;

        backGlyph.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (web.canGoBack()) {
                    web.goBack();
                }
            }
        });
        forwardGlyph.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (web.canGoForward()) {
                    web.goForward();
                }
            }
        });
        homeGlyph.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideError();
                web.loadUrl(startUrl);
            }
        });
        reloadGlyph.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideError();
                web.reload();
            }
        });
        menuGlyph.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMenu(v);
            }
        });
    }

    private View buildErrorPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setBackgroundColor(Ui.BG);
        panel.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));
        panel.setVisibility(View.GONE);

        panel.addView(Ui.centered(this, "Page did not load", 19f, Ui.TEXT));

        errorDetail = Ui.centered(this, "", 12f, Ui.TEXT_DIM);
        errorDetail.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 18));
        panel.addView(errorDetail);

        Button retry = new Button(this);
        retry.setText("Try again");
        retry.setAllCaps(false);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideError();
                web.reload();
            }
        });
        panel.addView(retry);
        return panel;
    }
    private void configureWebView() {
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);

        // A plain Chrome user agent keeps sites from treating the app as an embedded
        // viewer; several streaming sites refuse to play inside a "wv" WebView.
        mobileUa = settings.getUserAgentString().replace("; wv", "").replace(" Version/4.0", "");
        settings.setUserAgentString(mobileUa);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleScheme(request.getUrl());
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (!Extras.adBlockEnabled(BrowserActivity.this)) {
                    return null;
                }
                Uri uri = request.getUrl();
                if (uri == null || request.isForMainFrame()) {
                    return null;
                }
                String scheme = uri.getScheme();
                if (scheme == null || !(scheme.equals("http") || scheme.equals("https"))) {
                    return null;
                }
                String host = uri.getHost();
                if (host == null || host.length() == 0) {
                    return null;
                }
                host = host.toLowerCase();
                String pageHost = currentHost;
                if (pageHost != null && (host.equals(pageHost)
                        || host.endsWith("." + pageHost) || pageHost.endsWith("." + host))) {
                    return null;
                }
                if (Extras.isBlockingOff(BrowserActivity.this, host)) {
                    return null;
                }
                if (!Blocker.blocks(BrowserActivity.this, host)) {
                    return null;
                }
                return new WebResourceResponse("text/plain", "utf-8",
                        new ByteArrayInputStream(new byte[0]));
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                progress.setVisibility(View.VISIBLE);
                Uri uri = Uri.parse(url == null ? "" : url);
                currentHost = uri.getHost() == null ? null : uri.getHost().toLowerCase();
                injectPageContent(url, true);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                updateNav();
                injectPageContent(url, false);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) {
                    showError(String.valueOf(error.getDescription()));
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (title != null && title.length() > 0) {
                    titleView.setText(title);
                }
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                                          android.os.Message resultMsg) {
                if (blockPopups && !isUserGesture) {
                    return false;
                }
                final WebView popup = new WebView(BrowserActivity.this);
                popup.getSettings().setJavaScriptEnabled(true);
                popup.setLayoutParams(new FrameLayout.LayoutParams(1, 1));
                popup.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                        Uri uri = request.getUrl();
                        if (isHttp(uri)) {
                            loadInApp(uri.toString());
                        } else {
                            handleScheme(uri);
                        }
                        content.removeView(popup);
                        popup.destroy();
                        return true;
                    }
                });
                content.addView(popup);
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(popup);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (fullscreenView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                fullscreenView = view;
                fullscreenCallback = callback;
                content.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                if (bars != null) {
                    bars.setImmersive(true);
                }
            }

            @Override
            public void onHideCustomView() {
                exitFullscreen();
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (pendingFileCallback != null) {
                    pendingFileCallback.onReceiveValue(null);
                }
                pendingFileCallback = callback;
                Intent picker = new Intent(Intent.ACTION_GET_CONTENT);
                picker.addCategory(Intent.CATEGORY_OPENABLE);
                picker.setType("*/*");
                picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try {
                    startActivityForResult(Intent.createChooser(picker, "Choose a file"),
                            FILE_CHOOSER_REQUEST);
                    return true;
                } catch (Exception e) {
                    pendingFileCallback = null;
                    return false;
                }
            }
        });

        web.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                        String mimeType, long contentLength) {
                startDownload(url, userAgent, contentDisposition, mimeType);
            }
        });
    }

    private boolean isHttp(Uri uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        return scheme.equals("http") || scheme.equals("https");
    }

    private boolean handleScheme(Uri uri) {
        if (isHttp(uri)) {
            return false;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (scheme.equals("intent")) {
            try {
                startActivity(Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME));
                return true;
            } catch (Exception ignored) {
                // fall through to the generic handler
            }
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception e) {
            Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private void loadInApp(String url) {
        hideError();
        web.loadUrl(url);
    }

    private void startDownload(String url, String userAgent, String contentDisposition, String mimeType) {
        if (!isHttp(Uri.parse(url))) {
            Toast.makeText(this, "This link cannot be saved by the app", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            String fileName = URLUtil.guessFileName(url, contentDisposition, mimeType);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setMimeType(mimeType);
            request.addRequestHeader("User-Agent", userAgent);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null) {
                request.addRequestHeader("Cookie", cookie);
            }
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
            DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            manager.enqueue(request);
            Toast.makeText(this, "Downloading " + fileName, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == EXTENSIONS_REQUEST) {
            if (Extras.version(this) != settingsVersion) {
                settingsVersion = Extras.version(this);
                injectPageContent(currentUrl(), true);
            }
            return;
        }
        if (requestCode == FILE_CHOOSER_REQUEST) {
            if (pendingFileCallback == null) {
                super.onActivityResult(requestCode, resultCode, data);
                return;
            }
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                ClipData clip = data.getClipData();
                if (clip != null) {
                    List<Uri> uris = new ArrayList<Uri>();
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        Uri uri = clip.getItemAt(i).getUri();
                        if (uri != null) {
                            uris.add(uri);
                        }
                    }
                    results = uris.toArray(new Uri[0]);
                } else if (data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
            }
            pendingFileCallback.onReceiveValue(results);
            pendingFileCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private void showError(String detail) {
        errorDetail.setText(detail == null || detail.length() == 0
                ? "Check your connection and try again."
                : detail + "\n\nCheck your connection and try again.");
        errorPanel.setVisibility(View.VISIBLE);
        progress.setVisibility(View.GONE);
    }

    private void hideError() {
        errorPanel.setVisibility(View.GONE);
    }

    /** Applies the cosmetic filters and the userscripts to the page that just loaded. */
    private void injectPageContent(String url, boolean includeScripts) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            return;
        }
        if (Extras.adBlockEnabled(this)) {
            String css = Blocker.cosmeticCss(this);
            if (css.length() > 0) {
                String js = "(function(){var css=" + JSONObject.quote(css) + ";"
                        + "function add(){if(document.getElementById('em-blocker'))return;"
                        + "var s=document.createElement('style');s.id='em-blocker';s.textContent=css;"
                        + "(document.head||document.documentElement||document).appendChild(s);}"
                        + "if(document.documentElement){add();}"
                        + "else{document.addEventListener('DOMContentLoaded',add);}})();";
                web.evaluateJavascript(js, null);
            }
        }
        if (includeScripts && Extras.scriptsEnabled(this)) {
            String scripts = Userscripts.pageScript(this, url);
            if (scripts != null) {
                String guard = "(function(){if(window.__emScripts===" + JSONObject.quote(url)
                        + ")return;window.__emScripts=" + JSONObject.quote(url) + ";\n"
                        + scripts + "\n})();";
                web.evaluateJavascript(guard, null);
            }
        }
    }

    private void toggleSiteBlocking() {
        if (currentHost == null || currentHost.length() == 0) {
            Toast.makeText(this, "No site loaded yet", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean off = Extras.isBlockingOff(this, currentHost);
        Extras.setBlockingOff(this, currentHost, !off);
        Extras.bumpVersion(this);
        settingsVersion = Extras.version(this);
        Toast.makeText(this, off ? "Ads allowed on " + currentHost
                : "Ads blocked on " + currentHost, Toast.LENGTH_SHORT).show();
        web.reload();
    }

    private void updateNav() {
        backGlyph.setAlpha(web.canGoBack() ? 1f : 0.3f);
        forwardGlyph.setAlpha(web.canGoForward() ? 1f : 0.3f);
    }

    private void exitFullscreen() {
        if (fullscreenView == null) {
            return;
        }
        content.removeView(fullscreenView);
        fullscreenView = null;
        if (bars != null) {
            bars.setImmersive(false);
        }
        if (fullscreenCallback != null) {
            fullscreenCallback.onCustomViewHidden();
            fullscreenCallback = null;
        }
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Reload");
        menu.getMenu().add(0, 2, 1, "Back to site home");
        menu.getMenu().add(0, 3, 2, "Directory");
        menu.getMenu().add(0, 4, 3, "Share page");
        menu.getMenu().add(0, 5, 4, "Copy link");
        menu.getMenu().add(0, 6, 5, "Open in external browser");
        menu.getMenu().add(0, 7, 6, desktopMode ? "Mobile site" : "Desktop site");
        menu.getMenu().add(0, 8, 7, blockPopups ? "Allow popups" : "Block popups");
        menu.getMenu().add(0, 9, 8, "Clear cookies and cache");
        menu.getMenu().add(0, 11, 8, "Extensions");
        menu.getMenu().add(0, 12, 9, Extras.isBlockingOff(this, currentHost)
                ? "Allow ads on this site" : "Block ads on this site");
        menu.getMenu().add(0, 10, 10, "About");
        menu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(android.view.MenuItem item) {
                switch (item.getItemId()) {
                    case 1:
                        hideError();
                        web.reload();
                        return true;
                    case 2:
                        loadInApp(startUrl);
                        return true;
                    case 3:
                        finish();
                        return true;
                    case 4:
                        sharePage();
                        return true;
                    case 5:
                        copyLink();
                        return true;
                    case 6:
                        openExternally();
                        return true;
                    case 7:
                        toggleDesktop();
                        return true;
                    case 8:
                        blockPopups = !blockPopups;
                        Toast.makeText(BrowserActivity.this,
                                blockPopups ? "Popups blocked" : "Popups allowed",
                                Toast.LENGTH_SHORT).show();
                        return true;
                    case 9:
                        clearBrowsingData();
                        return true;
                    case 10:
                        showAbout();
                        return true;
                    case 11:
                        startActivityForResult(new Intent(BrowserActivity.this,
                                ExtensionsActivity.class), EXTENSIONS_REQUEST);
                        return true;
                    case 12:
                        toggleSiteBlocking();
                        return true;
                    default:
                        return false;
                }
            }
        });
        menu.show();
    }

    private String currentUrl() {
        String url = web.getUrl();
        return url == null ? startUrl : url;
    }

    private void sharePage() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, currentUrl());
        startActivity(Intent.createChooser(send, "Share page"));
    }

    private void copyLink() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("url", currentUrl()));
        Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show();
    }

    private void openExternally() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl())));
        } catch (Exception e) {
            Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleDesktop() {
        desktopMode = !desktopMode;
        web.getSettings().setUserAgentString(desktopMode ? DESKTOP_UA : mobileUa);
        web.reload();
        Toast.makeText(this, desktopMode ? "Desktop site" : "Mobile site", Toast.LENGTH_SHORT).show();
    }

    private void clearBrowsingData() {
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
        web.clearCache(true);
        web.clearHistory();
        web.clearFormData();
        Toast.makeText(this, "Cookies and cache cleared", Toast.LENGTH_SHORT).show();
        web.reload();
    }

    private void showAbout() {
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            String message = "Version " + version
                    + "\n\nDirectory: " + Catalog.totalSites(this) + " sites in "
                    + Catalog.sections(this).size() + " categories."
                    + "\n\nEach site runs in the app with its own JavaScript,"
                    + " so players, search and menus behave as in a browser."
                    + "\n\nNavigation: " + SystemBars.navigationModeLabel(this) + ".";
            new android.app.AlertDialog.Builder(this)
                    .setTitle("EverythingMoe")
                    .setMessage(message)
                    .setPositiveButton("Close", null)
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "EverythingMoe", Toast.LENGTH_SHORT).show();
        }
    }

    private void registerBackHandler() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    new android.window.OnBackInvokedCallback() {
                        @Override
                        public void onBackInvoked() {
                            handleBack();
                        }
                    });
        }
    }

    private void handleBack() {
        if (fullscreenView != null) {
            exitFullscreen();
            return;
        }
        if (errorPanel.getVisibility() == View.VISIBLE) {
            hideError();
            web.reload();
            return;
        }
        if (web.canGoBack()) {
            web.goBack();
            return;
        }
        finish();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        handleBack();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override
    protected void onPause() {
        super.onPause();
        web.onPause();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        updateNav();
    }

    @Override
    protected void onDestroy() {
        exitFullscreen();
        if (web != null) {
            content.removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }
}