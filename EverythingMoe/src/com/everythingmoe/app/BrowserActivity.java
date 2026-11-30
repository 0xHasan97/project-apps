package com.everythingmoe.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.util.Rational;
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
    /**
     * Frames the page can read. A playing video often sits in one of them, so everything
     * the floating window needs - the picture, the play state and the commands - walks
     * these documents instead of the top one alone. Cross origin frames throw and are
     * skipped, which leaves them on the audio state the app already tracks.
     */
    private static final String DOCS_JS =
            "var D=[document],Q=[document],_i,_f,_c;"
                    + "while(Q.length){var _d=Q.shift();"
                    + "try{_f=_d.querySelectorAll('iframe,frame');}catch(e){_f=[];}"
                    + "for(_i=0;_i<_f.length;_i++){try{_c=_f[_i].contentDocument;}catch(e){_c=null;}"
                    + "if(_c&&_c.documentElement){D.push(_c);Q.push(_c);}}}"
                    + "function emMedia(){var r=[],i,j,a;for(i=0;i<D.length;i++){"
                    + "try{a=D[i].querySelectorAll('video,audio');}catch(e){continue;}"
                    + "for(j=0;j<a.length;j++)r.push(a[j]);}return r;}"
                    + "function emPipFlag(on){for(var i=0;i<D.length;i++){"
                    + "try{D[i].defaultView.__emPip=on;}catch(e){}}}"
                    + "function emPipPausedFlag(on){for(var i=0;i<D.length;i++){"
                    + "try{D[i].defaultView.__emPipPaused=on;}catch(e){}}}";

    /** Reports the playing element, its clock and what the session should show. */
    private static final String PLAYING_JS =
            "(function(){try{" + DOCS_JS
                    + "var all=emMedia(),i,v=null;"
                    + "for(i=0;i<all.length;i++){var e=all[i];"
                    + "if(!e.paused&&!e.ended&&e.readyState>2){v=e;break;}}"
                    + "if(!v){for(i=0;i<all.length;i++){if(all[i].readyState>2){v=all[i];break;}}}"
                    + "if(!v)return '{\"p\":0,\"f\":0}';"
                    + "var img='',m=document.querySelector('meta[property=\"og:image\"]');"
                    + "if(m)img=m.content||'';if(!img&&v.poster)img=v.poster;"
                    + "if(!img){var mm=location.href.match(/[?&]v=([A-Za-z0-9_-]{6,})/);"
                    + "if(mm)img='https://i.ytimg.com/vi/'+mm[1]+'/mqdefault.jpg';}"
                    + "if(!img&&location.origin!=='null')img=location.origin+'/favicon.ico';"
                    + "var d=isFinite(v.duration)?v.duration:0;"
                    + "return JSON.stringify({p:(v.paused||v.ended)?0:1,f:1,"
                    + "t:v.currentTime||0,d:d,ti:document.title||'',ar:img});"
                    + "}catch(x){return '{\"p\":0,\"f\":0}';}})()";

    private static final String DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private WebView web;
    /** The floating window keeps the page awake while it is on screen. */
    private static boolean keepPageVisible;
    private ProgressBar progress;
    private TextView menuButton;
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
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable videoPoll;
    private boolean videoPlaying;
    private boolean inPip;
    private boolean pipPending;
    private boolean pipWasActive;
    private boolean serviceRunning;
    private static boolean pipHintShown;
    private int quietTicks;
    private boolean bgPromise;
    private boolean bgStopped;
    private long leftAt;
    private AudioManager audio;
    private boolean audioPlaying;
    private boolean backgrounded;
    private View glassBand;
    private View glassSheen;
    private View glassHairline;
    private int pageColor = Ui.BG;
    private boolean pageDark = true;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setNavigationBarColor(Ui.BG);
        live = new java.lang.ref.WeakReference<BrowserActivity>(this);
        registerPipReceiver();

        startUrl = getIntent().getStringExtra(EXTRA_URL);
        if (startUrl == null || startUrl.length() == 0) {
            startUrl = "https://everythingmoe.com/";
        }
        siteName = getIntent().getStringExtra(EXTRA_NAME);

        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        Blocker.warmUp(getApplicationContext());
        settingsVersion = Extras.version(this);

        buildUi();
        configureWebView();
        registerBackHandler();
        // The page always runs behind the bar; the switch decides whether a frosted
        // band is drawn over it or the site is left untouched.
        bars = SystemBars.install(this, rootView, true);
        bars.setOnInsetsChanged(new Runnable() {
            @Override
            public void run() {
                syncGlass();
            }
        });

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
        } else {
            web.loadUrl(startUrl);
        }
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        content = new FrameLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        web = new MediaWebView(this);
        content.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // The floating window can be resized by hand, and the page is laid out for the size
        // it had when it went in, so every size change is handed to it again.
        web.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (right - left == oldRight - oldLeft && bottom - top == oldBottom - oldTop) {
                    return;
                }
                if (inPip || isInPictureInPictureMode()) {
                    handler.removeCallbacks(pipResync);
                    handler.postDelayed(pipResync, 250);
                }
            }
        });

        errorPanel = buildErrorPanel();
        content.addView(errorPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // The frosted band sits above the page instead of over it: the content is
        // padded down by the status bar height, so nothing runs underneath.
        LinearLayout band = new LinearLayout(this);
        band.setOrientation(LinearLayout.VERTICAL);
        band.setVisibility(View.GONE);
        glassSheen = new View(this);
        band.addView(glassSheen, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        glassHairline = new View(this);
        band.addView(glassHairline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1))));
        FrameLayout.LayoutParams bandLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0);
        bandLp.gravity = Gravity.TOP;
        root.addView(band, bandLp);
        glassBand = band;

        // A two pixel line is the only page chrome left: the site itself is full screen.
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        if (progress.getProgressDrawable() != null) {
            progress.getProgressDrawable().setTint(Ui.ACCENT);
        }
        FrameLayout.LayoutParams progressLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 2));
        progressLp.gravity = Gravity.TOP;
        root.addView(progress, progressLp);

        menuButton = Ui.label(this, "\u22EE", 19f, 0xFFD5DEE8, true);
        menuButton.setGravity(Gravity.CENTER);
        menuButton.setBackground(Ui.circle(0xB3121A23, 20f));
        menuButton.setAlpha(0.85f);
        menuButton.setContentDescription("Menu");
        menuButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMenu(v);
            }
        });
        FrameLayout.LayoutParams menuLp = new FrameLayout.LayoutParams(
                Ui.dp(this, 40), Ui.dp(this, 40));
        menuLp.gravity = Gravity.BOTTOM | Gravity.END;
        menuLp.setMargins(0, 0, Ui.dp(this, 8), Ui.dp(this, 8));
        root.addView(menuButton, menuLp);

        setContentView(root);
        rootView = root;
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
        Downloads.setUserAgent(mobileUa);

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
                injectPageContent(url, false);
                syncStatusIcons();
                syncGlass();
                // Single page apps paint their theme a moment after the load event.
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        syncStatusIcons();
                        syncGlass();
                    }
                }, 900);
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
            public boolean onConsoleMessage(android.webkit.ConsoleMessage message) {
                android.util.Log.i("EMWeb", message.message() + " (" + message.lineNumber() + ")");
                return true;
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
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
                if (menuButton != null) {
                    menuButton.setVisibility(View.GONE);
                }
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
                String name = "";
                try {
                    name = URLUtil.guessFileName(url, contentDisposition, mimeType);
                } catch (Exception ignored) {
                }
                Downloads.start(BrowserActivity.this, url, name, mimeType, currentUrl());
            }
        });

        web.addJavascriptInterface(new WebBridge(), "EMApp");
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

    /** Calls from the GM_download shim in the userscript engine. */
    private final class WebBridge {
        @android.webkit.JavascriptInterface
        public void download(final String url, final String name, final String mime) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Downloads.start(BrowserActivity.this, url, name, mime, currentUrl());
                }
            });
        }

        @android.webkit.JavascriptInterface
        public String version() {
            return "1";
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
        if (Extras.pipEnabled(this) || Extras.backgroundPlayback(this)) {
            // Sites stop their own player as soon as the document reports itself hidden;
            // that is what turning the screen off or leaving the app looks like.
            StayVisible.inject(web);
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
            if (YouTubeAds.matches(url)) {
                YouTubeAds.inject(web);
            }
        }
        if (includeScripts && Extras.scriptsEnabled(this)) {
            List<String> scripts = Userscripts.pageScripts(this, url);
            for (int i = 0; i < scripts.size(); i++) {
                String flag = "window.__emScripts" + i;
                String guard = "(function(){if(" + flag + "===" + JSONObject.quote(url)
                        + ")return;" + flag + "=" + JSONObject.quote(url) + ";\n"
                        + scripts.get(i) + "\n})();";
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

    private void exitFullscreen() {
        if (fullscreenView == null) {
            return;
        }
        content.removeView(fullscreenView);
        fullscreenView = null;
        if (menuButton != null) {
            menuButton.setVisibility(View.VISIBLE);
        }
        if (bars != null) {
            bars.setImmersive(false);
        }
        syncGlass();
        if (fullscreenCallback != null) {
            fullscreenCallback.onCustomViewHidden();
            fullscreenCallback = null;
        }
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 13, 0, "Back");
        menu.getMenu().add(0, 14, 1, "Forward");
        menu.getMenu().add(0, 1, 2, "Reload");
        menu.getMenu().add(0, 2, 1, "Back to site home");
        menu.getMenu().add(0, 3, 2, "Directory");
        menu.getMenu().add(0, 4, 3, "Share page");
        menu.getMenu().add(0, 5, 4, "Copy link");
        menu.getMenu().add(0, 6, 5, "Open in external browser");
        menu.getMenu().add(0, 7, 6, desktopMode ? "Mobile site" : "Desktop site");
        android.view.MenuItem barItem = menu.getMenu().add(0, 17, 6,
                "Full screen status bar");
        barItem.setCheckable(true);
        barItem.setChecked(Extras.fullScreenBar(this));
        menu.getMenu().add(0, 8, 7, blockPopups ? "Allow popups" : "Block popups");
        if (Build.VERSION.SDK_INT >= 26) {
            menu.getMenu().add(0, 16, 8, "Picture-in-picture");
        }
        menu.getMenu().add(0, 9, 8, "Clear cookies and cache");
        menu.getMenu().add(0, 18, 8, "Downloads");
        menu.getMenu().add(0, 11, 8, "Extensions");
        menu.getMenu().add(0, 15, 8, "Settings");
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
                    case 13:
                        if (web.canGoBack()) {
                            web.goBack();
                        }
                        return true;
                    case 14:
                        if (web.canGoForward()) {
                            web.goForward();
                        }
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
                    case 18:
                        startActivity(new Intent(BrowserActivity.this, DownloadsActivity.class));
                        return true;
                    case 12:
                        toggleSiteBlocking();
                        return true;
                    case 15:
                        startActivity(new Intent(BrowserActivity.this,
                                SettingsActivity.class));
                        return true;
                    case 16:
                        enterPip();
                        return true;
                    case 17:
                        toggleFullScreenBar();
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

    private void toggleFullScreenBar() {
        boolean value = !Extras.fullScreenBar(this);
        Extras.setFullScreenBar(this, value);
        syncGlass();
        Toast.makeText(this, value ? "Status bar is fully transparent"
                : "Frosted status bar", Toast.LENGTH_SHORT).show();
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
                    + "\n\nDirectory: " + Catalog.totalSites(this, Extras.nsfwEnabled(this))
                    + " sites in " + Catalog.sections(this, Extras.nsfwEnabled(this)).size()
                    + " categories."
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

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            syncGlass();
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        boolean playing = playingNow();
        if (playing && Extras.pipEnabled(this)) {
            enterPip();
            if (inPip || pipPending) {
                return;
            }
        }
        if (playing && Extras.backgroundPlayback(this)) {
            bgPromise = !Extras.pipEnabled(this);
            // Started while the activity is still on screen: Android 12+ rejects a
            // foreground service that a backgrounded app asks for, and by onPause the
            // window may already have lost its visible state.
            startPlaybackService();
        }
        if (playing && !Extras.pipEnabled(this) && !pipHintShown) {
            pipHintShown = true;
            Toast.makeText(this, "Picture-in-picture is off. Turn it on in Settings to keep "
                    + "the video floating while you leave the app.", Toast.LENGTH_LONG).show();
        }
    }

    private static final String PIP_ACTION = "com.everythingmoe.app.PIP_ACTION";
    private static final String PIP_EXTRA = "cmd";

    /**
     * The floating window carries its own buttons; they reach the page through the same
     * command path the media notification uses.
     */
    private final android.content.BroadcastReceiver pipReceiver =
            new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || !PIP_ACTION.equals(intent.getAction())) {
                        return;
                    }
                    String command = intent.getStringExtra(PIP_EXTRA);
                    if (command != null) {
                        runCommand(command);
                    }
                }
            };

    private boolean pipReceiverRegistered;

    private void registerPipReceiver() {
        if (pipReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter(PIP_ACTION);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(pipReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(pipReceiver, filter);
            }
            pipReceiverRegistered = true;
        } catch (Exception ignored) {
        }
    }

    private PendingIntent pipActionIntent(String command, int code) {
        Intent intent = new Intent(PIP_ACTION);
        intent.setPackage(getPackageName());
        intent.putExtra(PIP_EXTRA, command);
        return PendingIntent.getBroadcast(this, code, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Previous, play or pause, next: the three buttons the floating window shows. */
    private java.util.List<RemoteAction> pipActions() {
        java.util.List<RemoteAction> actions = new java.util.ArrayList<RemoteAction>();
        actions.add(new RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                "Previous", "Previous video", pipActionIntent("prev", 11)));
        actions.add(new RemoteAction(
                Icon.createWithResource(this, videoPlaying
                        ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play),
                videoPlaying ? "Pause" : "Play",
                videoPlaying ? "Pause" : "Play", pipActionIntent("toggle", 12)));
        actions.add(new RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_media_next),
                "Next", "Next video", pipActionIntent("next", 13)));
        return actions;
    }

    private PictureInPictureParams.Builder pipParams() {
        PictureInPictureParams.Builder params = new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(16, 9));
        if (Build.VERSION.SDK_INT >= 31) {
            // The animated shrink leaves the page partly laid out for the old size.
            params.setSeamlessResizeEnabled(false);
        }
        params.setActions(pipActions());
        return params;
    }

    private void refreshPipActions() {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        try {
            // The 16:9 ratio belongs to entering the window: sending it again would pull a
            // window the user has resized back to the shape it started with.
            PictureInPictureParams.Builder params =
                    new PictureInPictureParams.Builder().setActions(pipActions());
            if (Build.VERSION.SDK_INT >= 31) {
                params.setSeamlessResizeEnabled(false);
            }
            setPictureInPictureParams(params.build());
        } catch (Exception ignored) {
        }
    }

    private void enterPip() {
        if (Build.VERSION.SDK_INT < 26) {
            Toast.makeText(this, "Picture-in-picture needs Android 8 or newer",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (isInPictureInPictureMode()) {
            return;
        }
        if (!pipAllowed()) {
            Toast.makeText(this, "Picture-in-picture is off for this app in system settings",
                    Toast.LENGTH_LONG).show();
            openPipSettings();
            return;
        }
        try {
            // A page loaded before the switch was turned on has not seen this yet.
            StayVisible.inject(web);
            pipPending = true;
            PictureInPictureParams.Builder params = pipParams();
            boolean entered = enterPictureInPictureMode(params.build());
            if (!entered) {
                pipPending = false;
                Toast.makeText(this, "Picture-in-picture is not available here",
                        Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            pipPending = false;
            Toast.makeText(this, "Picture-in-picture is not available here",
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** Android 8+ lets the user block it per app; entering then silently does nothing. */
    private boolean pipAllowed() {
        if (Build.VERSION.SDK_INT < 26) {
            return false;
        }
        try {
            android.app.AppOpsManager ops =
                    (android.app.AppOpsManager) getSystemService(APP_OPS_SERVICE);
            if (ops == null) {
                return true;
            }
            return ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                    android.os.Process.myUid(), getPackageName())
                    == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return true;
        }
    }

    private void openPipSettings() {
        try {
            startActivity(new Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS",
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {
        }
    }


    @Override
    public void onPictureInPictureModeChanged(boolean pipMode, Configuration configuration) {
        super.onPictureInPictureModeChanged(pipMode, configuration);
        inPip = pipMode;
        pipPending = false;
        // Turning the screen off takes the window away, and Chromium stops the page's media
        // the moment it hears about it. The page is told to stay visible while it floats.
        keepPageVisible = pipMode || screenLockedInPip()
                || (!pipMode && Extras.backgroundPlayback(this));
        if (pipMode) {
            pipWasActive = true;
        }
        if (menuButton != null) {
            menuButton.setVisibility(pipMode || fullscreenView != null
                    ? View.GONE : View.VISIBLE);
        }
        if (pipMode) {
            progress.setVisibility(View.GONE);
            if (web != null) {
                web.evaluateJavascript(PIP_GUARD_JS, null);
            }
            focusVideo();
            // The page lays itself out for the small window a beat later.
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    focusVideo();
                    if (web == null) {
                        return;
                    }
                    web.evaluateJavascript(pipViewportJs(), null);
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (web != null) {
                                web.evaluateJavascript(PIP_CINEMA_JS, null);
                            }
                        }
                    }, 600);
                }
            }, 700);
        } else if (web != null) {
            // The lock screen takes the window away the way leaving it does, but the video
            // is playing in the page: the guard stays on until the app is back.
            if (screenLockedInPip()) {
                web.evaluateJavascript(PIP_GUARD_JS, null);
            } else {
                web.evaluateJavascript(PIP_GUARD_OFF_JS, null);
            }
            web.evaluateJavascript(PIP_CINEMA_OFF_JS, null);
            web.evaluateJavascript(PIP_VIEWPORT_OFF_JS, null);
        }
        syncGlass();
    }

    /**
     * The shrink into the floating window makes players such as YouTube stop on purpose.
     * The layout must still follow the small window, so instead of hiding the resize the
     * page is told to carry on: a pause that follows is undone straight away.
     */
    private static final String PIP_GUARD_JS = "(function(){" + DOCS_JS
            + "for(var i=0;i<D.length;i++){var W=null;try{W=D[i].defaultView;}catch(e){W=null;}"
            + "if(!W||!W.HTMLMediaElement)continue;"
            + "try{if(!W.__emPipPatch){W.__emPipPatch=1;"
            + "W.__emPipPause=W.HTMLMediaElement.prototype.pause;"
            + "W.HTMLMediaElement.prototype.pause=function(){"
            + "var w=this.ownerDocument?this.ownerDocument.defaultView:null;"
            + "if(w&&w.__emPip&&!this.ended&&this.readyState>=1)return;"
            + "if(w&&w.__emPipPause)return w.__emPipPause.apply(this,arguments);"
            + "return this.paused;};}W.__emPip=W.__emPipPaused?0:true;}catch(e){}}"
            + "function r(){var m=emMedia(),i,v,w;for(i=0;i<m.length;i++){v=m[i];"
            + "try{w=v.ownerDocument.defaultView;}catch(e){w=null;}"
            + "if(w&&w.__emPip&&v.paused&&!v.ended&&v.readyState>=1)v.play().catch(function(){});}}"
            + "if(window.__emPipTimer)clearInterval(window.__emPipTimer);"
            + "window.__emPipTimer=setInterval(r,700);r();})()";

    private static final String PIP_GUARD_OFF_JS = "(function(){" + DOCS_JS
            + "for(var i=0;i<D.length;i++){try{D[i].defaultView.__emPip=false;}catch(e){}}"
            + "if(window.__emPipTimer){clearInterval(window.__emPipTimer);window.__emPipTimer=0;}})()";

    /**
     * Re-asserted after every window size change: the viewport follows the window, so the
     * video - pinned to 100vw by 100vh - fills it again at the size it was dragged to.
     */
    private final Runnable pipResync = new Runnable() {
        @Override
        public void run() {
            if (web == null || web.getWidth() <= 0
                    || (!inPip && !isInPictureInPictureMode())) {
                return;
            }
            web.evaluateJavascript(pipViewportJs(), null);
            focusVideo();
        }
    };

    /**
     * Makes the page's CSS viewport follow the floating window itself: 100vw and 100vh
     * then always equal the window, so the video fills it at any size the user drags the
     * window to instead of staying at the width it had when the window was entered.
     */
    private String pipViewportJs() {
        return "(function(){var m=document.querySelector('meta[name=\"viewport\"]');"
                + "var made=0;"
                + "if(!m){m=document.createElement('meta');m.name='viewport';"
                + "document.head.appendChild(m);made=1;}"
                + "if(window.__emPipVpOld===undefined){window.__emPipVpOld=made?'':m.getAttribute('content');}"
                + "window.__emPipVpNew=made;"
                + "m.setAttribute('content','width=device-width, initial-scale=1.0, "
                + "minimum-scale=0.25, maximum-scale=5.0');"
                + "setTimeout(function(){window.dispatchEvent(new Event('resize'));},150);})()";
    }

    private static final String PIP_VIEWPORT_OFF_JS = "(function(){"
            + "var m=document.querySelector('meta[name=\"viewport\"]');if(m){"
            + "if(window.__emPipVpNew){if(m.parentNode)m.parentNode.removeChild(m);}"
            + "else if(window.__emPipVpOld!==undefined&&window.__emPipVpOld!==null){"
            + "m.setAttribute('content',window.__emPipVpOld);}}"
            + "window.__emPipVpNew=0;window.__emPipVpOld=undefined;"
            + "setTimeout(function(){window.dispatchEvent(new Event('resize'));},150);})()";

    /**
     * Sites keep their own player furniture around the video, which in a tiny window leaves
     * a black box with a small picture in it. The playing video is stretched over the window
     * for as long as it floats, and put back exactly as it was when the page returns. The
     * stretch is re-applied on every tick: when the window is resized the player puts its own
     * width and height back on the video, which is what leaves the small picture in the box.
     */
    private static final String PIP_CINEMA_JS = "(function(){" + DOCS_JS
            + "if(window.__emPipOn)return;window.__emPipOn=1;"
            + "var VP=['position:static','width:100%','height:100%','max-width:none','max-height:none',"
            + "'margin:0','transform:none','object-fit:contain','background:#000','z-index:auto',"
            + "'opacity:1','visibility:visible','filter:none'];"
            + "function host(){var h=document.getElementById('em-pip-host');if(!h){"
            + "h=document.createElement('div');h.id='em-pip-host';"
            + "h.setAttribute('style','position:fixed!important;left:0!important;top:0!important;"
            + "width:100vw!important;height:100vh!important;margin:0!important;padding:0!important;"
            + "background:#000!important;z-index:2147483647!important;display:flex!important;"
            + "align-items:center!important;justify-content:center!important;overflow:hidden!important;');"
            + "(document.documentElement||document.body).appendChild(h);}return h;}"
            + "function flat(el){var a=[],p=el.parentNode,n=0;"
            + "while(p&&p.nodeType===1&&n<10){a.push([p,p.getAttribute('style')]);"
            + "p.style.setProperty('transform','none','important');"
            + "p.style.setProperty('filter','none','important');"
            + "p.style.setProperty('perspective','none','important');"
            + "p.style.setProperty('will-change','auto','important');"
            + "p.style.setProperty('contain','none','important');"
            + "p=p.parentNode;n++;}return a;}"
            + "function unflat(a){if(!a)return;for(var i=0;i<a.length;i++){"
            + "if(a[i][1]===null)a[i][0].removeAttribute('style');else a[i][0].setAttribute('style',a[i][1]);}}"
            + "function pinVideo(v,h){if(v.getAttribute('data-em-pip')!=='1'){"
            + "v.__emHome={p:v.parentNode,n:v.nextSibling};v.__emCss=v.getAttribute('style');"
            + "h.appendChild(v);v.setAttribute('data-em-pip','1');}"
            + "var s=v.style,k;"
            + "for(k=0;k<VP.length;k++){var kv=VP[k].split(':');s.setProperty(kv[0],kv.slice(1).join(':'),'important');}}"
            + "function unpinVideo(v){var home=v.__emHome;"
            + "try{if(home&&home.p){if(home.n&&home.n.parentNode===home.p){home.p.insertBefore(v,home.n);}"
            + "else{home.p.appendChild(v);}}}catch(e){}"
            + "if(v.__emCss===undefined||v.__emCss===null){v.removeAttribute('style');}"
            + "else{v.setAttribute('style',v.__emCss);}"
            + "v.__emHome=null;v.__emCss=null;v.removeAttribute('data-em-pip');}"
            + "function pinFrame(f){if(f.getAttribute('data-em-pip')!=='1'){"
            + "f.__emCss=f.getAttribute('style');f.__emAnc=flat(f);f.setAttribute('data-em-pip','1');}"
            + "var s=f.style;s.setProperty('position','fixed','important');"
            + "s.setProperty('left','0','important');s.setProperty('top','0','important');"
            + "s.setProperty('width','100vw','important');s.setProperty('height','100vh','important');"
            + "s.setProperty('max-width','none','important');s.setProperty('max-height','none','important');"
            + "s.setProperty('margin','0','important');s.setProperty('border','0','important');"
            + "s.setProperty('background','#000','important');s.setProperty('z-index','2147483646','important');}"
            + "function unpinFrame(f){"
            + "if(f.__emCss===undefined||f.__emCss===null){f.removeAttribute('style');}"
            + "else{f.setAttribute('style',f.__emCss);}unflat(f.__emAnc);"
            + "f.__emCss=null;f.__emAnc=null;f.removeAttribute('data-em-pip');}"
            + "function biggestFrame(){var fs=document.querySelectorAll('iframe'),best=null,score=0,i;"
            + "for(i=0;i<fs.length;i++){var f=fs[i],rc=f.getBoundingClientRect();"
            + "if(rc.width<120||rc.height<90)continue;"
            + "if(rc.width*rc.height<innerWidth*innerHeight*0.25)continue;"
            + "var src=(f.src||'')+' '+(f.getAttribute('allow')||'');"
            + "var play=/player|embed|vidsrc|stream|video|autoplay|fullscreen/i.test(src)?2:1;"
            + "var sc=play*1000+rc.width*rc.height;"
            + "if(sc>score){score=sc;best=f;}}return best;}"
            + "function deepAll(sel){var r=[],i,j,a;for(i=0;i<D.length;i++){"
            + "try{a=D[i].querySelectorAll(sel);}catch(e){continue;}"
            + "for(j=0;j<a.length;j++)r.push(a[j]);}return r;}"
            + "function tick(){var vs=deepAll('video'),best=null,i;"
            + "for(i=0;i<vs.length;i++){if(!vs[i].paused&&vs[i].readyState>=1){best=vs[i];break;}}"
            + "if(!best){for(i=0;i<vs.length;i++){if(vs[i].currentSrc&&(!best||vs[i].clientWidth>best.clientWidth))best=vs[i];}}"
            + "var frames=document.querySelectorAll('iframe[data-em-pip]');"
            + "if(best){var h=host();"
            + "for(i=0;i<frames.length;i++)unpinFrame(frames[i]);"
            + "for(i=0;i<vs.length;i++){if(vs[i]!==best&&vs[i].getAttribute('data-em-pip')==='1')unpinVideo(vs[i]);}"
            + "pinVideo(best,h);}"
            + "else{var pinned=deepAll('video[data-em-pip]'),k;"
            + "for(k=0;k<pinned.length;k++)unpinVideo(pinned[k]);"
            + "var h2=document.getElementById('em-pip-host');"
            + "if(h2&&h2.parentNode)h2.parentNode.removeChild(h2);"
            + "var f=biggestFrame();"
            + "for(i=0;i<frames.length;i++){if(frames[i]!==f)unpinFrame(frames[i]);}"
            + "if(f)pinFrame(f);}}"
            + "tick();"
            + "if(window.__emPipCinemaTimer)clearInterval(window.__emPipCinemaTimer);"
            + "window.__emPipCinemaTimer=setInterval(tick,400);})()";
    private static final String PIP_CINEMA_OFF_JS = "(function(){"
            + "if(window.__emPipCinemaTimer){clearInterval(window.__emPipCinemaTimer);"
            + "window.__emPipCinemaTimer=0;}"
            + "var h=document.getElementById('em-pip-host');"
            + "function unflat(a){if(!a)return;for(var i=0;i<a.length;i++){"
            + "if(a[i][1]===null)a[i][0].removeAttribute('style');else a[i][0].setAttribute('style',a[i][1]);}}"
            + "var vs=document.querySelectorAll('video[data-em-pip]'),i;"
            + "for(i=0;i<vs.length;i++){var v=vs[i],home=v.__emHome;"
            + "try{if(home&&home.p){if(home.n&&home.n.parentNode===home.p){home.p.insertBefore(v,home.n);}"
            + "else{home.p.appendChild(v);}}}catch(e){}"
            + "if(v.__emCss===undefined||v.__emCss===null){v.removeAttribute('style');}"
            + "else{v.setAttribute('style',v.__emCss);}"
            + "v.__emHome=null;v.__emCss=null;v.removeAttribute('data-em-pip');}"
            + "var fs=document.querySelectorAll('iframe[data-em-pip]');"
            + "for(i=0;i<fs.length;i++){var f=fs[i];"
            + "if(f.__emCss===undefined||f.__emCss===null){f.removeAttribute('style');}"
            + "else{f.setAttribute('style',f.__emCss);}unflat(f.__emAnc);"
            + "f.__emCss=null;f.__emAnc=null;f.removeAttribute('data-em-pip');}"
            + "if(h&&h.parentNode)h.parentNode.removeChild(h);"
            + "window.__emPipOn=0;})()";

    /** Brings the player into view, whether it sits in the page or in a frame of it. */
    private void focusVideo() {
        if (web == null) {
            return;
        }
        web.evaluateJavascript("(function(){" + DOCS_JS
                + "var v=null,i;for(i=0;i<D.length&&!v;i++){"
                + "try{v=D[i].querySelector('video');}catch(e){}}"
                + "if(!v)return;try{var f=null;"
                + "if(v.ownerDocument!==document){f=v.ownerDocument.defaultView.frameElement;}"
                + "(f||v).scrollIntoView({block:'center'});}catch(x){}})();",
                null);
    }

    private void startVideoPolling() {
        if (videoPoll != null) {
            return;
        }
        videoPoll = new Runnable() {
            @Override
            public void run() {
                pollVideo();
                handler.postDelayed(this, 1200);
            }
        };
        handler.postDelayed(videoPoll, 1200);
    }

    private void stopVideoPolling() {
        if (videoPoll != null) {
            handler.removeCallbacks(videoPoll);
            videoPoll = null;
        }
    }

    /** The page cannot report directly, so its video elements are sampled. */
    private void pollVideo() {
        if (web == null) {
            return;
        }
        web.evaluateJavascript(PLAYING_JS,
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        org.json.JSONObject media = null;
                        try {
                            String raw = value;
                            if (raw != null && raw.length() > 1 && raw.charAt(0) == '"') {
                                raw = new org.json.JSONTokener(raw).nextValue().toString();
                            }
                            if (raw != null && raw.length() > 0) {
                                media = new org.json.JSONObject(raw);
                            }
                        } catch (Exception ignored) {
                            media = null;
                        }
                        boolean wasPlaying = videoPlaying;
                        boolean detected = media != null && media.optInt("f", 0) == 1;
                        videoPlaying = media != null && media.optInt("p", 0) == 1;
                        // A player the page keeps out of reach is followed by sound alone.
                        boolean sessionPlaying = videoPlaying || (!detected && audioPlaying);
                        if (wasPlaying != videoPlaying) {
                            refreshPipActions();
                        }
                        if (media != null && serviceRunning) {
                            PlaybackService.update(shortTitle(media.optString("ti", "")),
                                    siteName == null || siteName.length() == 0
                                            ? currentHost : siteName,
                                    media.optString("ar", ""),
                                    (long) (media.optDouble("t", 0) * 1000),
                                    (long) (media.optDouble("d", 0) * 1000),
                                    sessionPlaying);
                        }
                        refreshAudioState();
                        if (backgrounded) {
                            if (playingNow()) {
                                startPlaybackService();
                            } else if (bgPromise && !audioPlaying
                                    && System.currentTimeMillis() - leftAt < 5000) {
                                // The WebView suspends page media as soon as it is hidden,
                                // so nothing can be kept alive this way.
                                bgStopped = true;
                                bgPromise = false;
                                quietTicks = 0;
                                PlaybackService.stop(BrowserActivity.this);
                                serviceRunning = false;
                            }
                        }
                        syncGlass();
                    }
                });
    }

    /**
     * Frosted band above the page: the content is padded down by the status bar height,
     * so the site starts below the band instead of running underneath it. The band takes
     * the page colour, so it reads as glass of that page rather than a foreign strip.
     */
    private void syncGlass() {
        if (web != null) {
            // Earlier builds drew the band inside the page; take that back out.
            web.evaluateJavascript("(function(){try{var e=document.getElementById('em-glass');"
                    + "if(e&&e.parentNode){e.parentNode.removeChild(e);}}catch(x){}})();", null);
        }
        applyGlass();
    }

    private void applyGlass() {
        if (glassBand == null || content == null) {
            return;
        }
        boolean glass = !Extras.fullScreenBar(this) && !inPip && fullscreenView == null;
        int inset = bars == null ? 0 : bars.statusBarInset();
        int target = glass ? inset : 0;
        if (content.getPaddingTop() != target) {
            content.setPadding(content.getPaddingLeft(), target,
                    content.getPaddingRight(), content.getPaddingBottom());
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) glassBand.getLayoutParams();
        if (lp.height != target) {
            lp.height = target;
            glassBand.setLayoutParams(lp);
        }
        glassBand.setVisibility(glass && target > 0 ? View.VISIBLE : View.GONE);
        if (glass && target > 0) {
            glassSheen.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{lighten(pageColor, pageDark ? 0.18f : 0.34f),
                            lighten(pageColor, pageDark ? 0.06f : 0.12f)}));
            glassHairline.setBackgroundColor(pageDark ? 0x26FFFFFF : 0x1F000000);
        }
        if (progress != null && progress.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams plp =
                    (FrameLayout.LayoutParams) progress.getLayoutParams();
            if (plp.topMargin != target) {
                plp.topMargin = target;
                progress.setLayoutParams(plp);
            }
        }
    }

    /** Blends a colour towards white; 1 is white, 0 leaves it alone. */
    private static int lighten(int color, float amount) {
        int r = Math.round(android.graphics.Color.red(color)
                + (255 - android.graphics.Color.red(color)) * amount);
        int g = Math.round(android.graphics.Color.green(color)
                + (255 - android.graphics.Color.green(color)) * amount);
        int b = Math.round(android.graphics.Color.blue(color)
                + (255 - android.graphics.Color.blue(color)) * amount);
        return android.graphics.Color.rgb(Math.min(255, r), Math.min(255, g), Math.min(255, b));
    }
    /** Light status icons on a dark page, dark icons on a light one. */
    private void syncStatusIcons() {
        if (web == null || bars == null) {
            return;
        }
        String js = "(function(){try{var e=document.body;"
                + "var bg=getComputedStyle(e||document.documentElement).backgroundColor;"
                + "while(e&&(bg==='rgba(0, 0, 0, 0)'||bg==='transparent')){e=e.parentElement;"
                + "if(!e)break;bg=getComputedStyle(e).backgroundColor;}"
                + "var m=(bg||'').match(/(\\d+)[, ]+(\\d+)[, ]+(\\d+)/);"
                + "if(!m)return '-1';"
                + "return m[1]+','+m[2]+','+m[3];}catch(x){return '-1';}})()";
        web.evaluateJavascript(js, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                try {
                    String raw = value == null ? "" : value.replace("\"", "");
                    if (raw.startsWith("-")) {
                        // No solid colour to sample: fall back to the app background.
                        pageColor = Ui.BG;
                        pageDark = true;
                        bars.setStatusIconsDark(false);
                        applyGlass();
                        return;
                    }
                    String[] parts = raw.split(",");
                    if (parts.length < 3) {
                        return;
                    }
                    int r = Integer.parseInt(parts[0].trim());
                    int g = Integer.parseInt(parts[1].trim());
                    int b = Integer.parseInt(parts[2].trim());
                    double luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
                    bars.setStatusIconsDark(luminance > 0.6);
                    pageColor = android.graphics.Color.rgb(r, g, b);
                    pageDark = luminance <= 0.6;
                    applyGlass();
                } catch (Exception ignored) {
                    // Keep the current colour when the page does not answer.
                }
            }
        });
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

    /** Session titles are one line; the tab suffix and long tails only add noise. */
    private String shortTitle(String title) {
        if (title == null) {
            return "";
        }
        String clean = title.trim();
        if (clean.endsWith(" - YouTube")) {
            clean = clean.substring(0, clean.length() - 10).trim();
        }
        if (clean.length() > 90) {
            clean = clean.substring(0, 90).trim();
        }
        return clean;
    }

    private static java.lang.ref.WeakReference<BrowserActivity> live;

    /** Called by the playback notification and the system media controls. */
    static void command(final String command) {
        final BrowserActivity activity = live == null ? null : live.get();
        if (activity == null) {
            return;
        }
        activity.handler.post(new Runnable() {
            @Override
            public void run() {
                activity.runCommand(command);
            }
        });
    }

    /** Commands act on the element that is actually playing, frames included. */
    private static final String PICK = DOCS_JS
            + "var a=emMedia(),v=null,i;"
            + "for(i=0;i<a.length;i++){var e=a[i];"
            + "if(!e.paused&&!e.ended&&e.readyState>2){v=e;break;}}"
            + "if(!v&&a.length)v=a[0];";

    private void runCommand(String command) {
        if (web == null) {
            return;
        }
        String js;
        if (command.startsWith("seek:")) {
            double seconds = 0;
            try {
                seconds = Long.parseLong(command.substring(5)) / 1000.0;
            } catch (Exception ignored) {
                return;
            }
            js = "(function(){try{" + PICK + "var p=document.getElementById('movie_player');"
                    + "if(p&&p.seekTo)p.seekTo(" + seconds + ",true);"
                    + "else if(v)v.currentTime=" + seconds + ";"
                    + "}catch(e){}})()";
        } else if (command.startsWith("by:")) {
            int delta = 10;
            try {
                delta = Integer.parseInt(command.substring(3));
            } catch (Exception ignored) {
                delta = 10;
            }
            js = "(function(){try{" + PICK + "var p=document.getElementById('movie_player');"
                    + "if(p&&p.seekTo&&p.getCurrentTime)p.seekTo(Math.max(0,p.getCurrentTime()+" + delta + "),true);"
                    + "else if(v)v.currentTime=Math.max(0,v.currentTime+" + delta + ");"
                    + "}catch(e){}})()";
        } else if ("toggle".equals(command)) {
            if (videoPlaying) {
                js = "(function(){try{" + PICK
                        + "emPipPausedFlag(1);emPipFlag(0);if(v)v.pause();"
                        + "}catch(e){}})()";
            } else {
                js = "(function(){try{" + PICK
                        + "emPipPausedFlag(0);emPipFlag(1);if(v&&v.paused)v.play();"
                        + "}catch(e){}})()";
            }
        } else if ("next".equals(command) || "prev".equals(command)) {
            boolean next = "next".equals(command);
            js = "(function(){try{" + PICK
                    + "var p=document.getElementById('movie_player');"
                    + "if(p&&p." + (next ? "nextVideo" : "previousVideo") + "){p."
                    + (next ? "nextVideo" : "previousVideo") + "();return;}"
                    + "var b=document.querySelector('." + (next ? "ytp-next-button" : "ytp-prev-button")
                    + "');if(b){b.click();return;}"
                    + "var w=document.querySelector('[aria-label=\"" + (next ? "Next" : "Previous")
                    + "\"],[aria-label=\"" + (next ? "Next video" : "Previous video")
                    + "\"]');if(w){w.click();return;}"
                    + "if(v)v.currentTime=Math.max(0,v.currentTime+" + (next ? 10 : -10) + ");"
                    + "}catch(e){}})()";
        } else if ("play".equals(command)) {
            js = "(function(){try{" + PICK
                    + "emPipPausedFlag(0);emPipFlag(1);if(v&&v.paused)v.play();"
                    + "}catch(e){}})()";
        } else if ("pause".equals(command)) {
            // The floating window keeps players running by swallowing pause; a pause asked
            // for from the controls is let through and the guard is switched off until play.
            js = "(function(){try{" + PICK
                    + "emPipPausedFlag(1);emPipFlag(0);if(v)v.pause();"
                    + "}catch(e){}})()";
        } else {
            return;
        }
        web.evaluateJavascript(js, null);
    }

    private void startPlaybackService() {
        // A page loaded before the switch was turned on has not seen this yet.
        StayVisible.inject(web);
        if (serviceRunning) {
            return;
        }
        serviceRunning = PlaybackService.start(this,
                siteName == null || siteName.length() == 0 ? currentHost : siteName);
    }

    /**
     * The screen went dark while the floating window was up. The window goes with it, so
     * nothing on screen shows that the video is still running and it must not be paused.
     */
    private boolean screenLockedInPip() {
        if (!pipWasActive) {
            return false;
        }
        try {
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            return power != null && !power.isInteractive();
        } catch (Exception e) {
            return false;
        }
    }

    /** Sound from either source counts as playback. */
    private boolean playingNow() {
        return videoPlaying || audioPlaying;
    }

    /**
     * A player inside a cross origin frame never shows up in the page at all, so the
     * system "is anything playing sound" flag is sampled as well.
     */
    private void refreshAudioState() {
        if (audio == null) {
            return;
        }
        audioPlaying = audio.isMusicActive();
        if (playingNow()) {
            quietTicks = 0;
            return;
        }
        if (!serviceRunning) {
            return;
        }
        if (inPip || pipPending || screenLockedInPip()
                || (Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode())) {
            // A pause asked for from the floating window is a state, not the end of
            // playback: the silent samples must not take the session away with it.
            quietTicks = 0;
            return;
        }
        // A looping player drops its audio track for a fraction of a second between
        // passes; one silent sample is not proof that the sound has stopped.
        quietTicks++;
        if (quietTicks >= 3) {
            PlaybackService.stop(this);
            serviceRunning = false;
            quietTicks = 0;
        }
    }

    /** Checks the sound once the activity has actually left the screen. */
    private final Runnable backgroundCheck = new Runnable() {
        @Override
        public void run() {
            if (!backgrounded) {
                return;
            }
            refreshAudioState();
            if (playingNow()) {
                startPlaybackService();
            } else if (serviceRunning) {
                PlaybackService.stop(BrowserActivity.this);
                serviceRunning = false;
            }
        }
    };

    @Override
    protected void onPause() {
        super.onPause();
        leftAt = System.currentTimeMillis();
        boolean floating = inPip || pipPending
                || (Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode());
        // Locking the screen takes the floating window away but not the video.
        boolean locked = screenLockedInPip();
        backgrounded = !floating;
        boolean background = Extras.backgroundPlayback(this);
        if (floating || locked || background) {
            // Keep sampling so the notification goes away when the sound stops.
            startVideoPolling();
        } else {
            stopVideoPolling();
            web.onPause();
        }
        keepPageVisible = floating || locked || background;
        if (background || locked) {
            // Started right here, while the activity still counts as visible: Android 12+
            // refuses a foreground service that a backgrounded app asks for. The page is
            // never paused in this mode, so players inside frames keep playing too.
            if (playingNow()) {
                startPlaybackService();
            }
            // A moment later, once the page has kept or dropped its sound.
            handler.postDelayed(backgroundCheck, 1500);
        }
        CookieManager.getInstance().flush();
    }
    @Override
    protected void onResume() {
        super.onResume();
        // The floating window does not count as being back: its controls live in the
        // notification and must keep working while it floats.
        if (!inPip && !isInPictureInPictureMode()) {
            PlaybackService.stop(this);
            serviceRunning = false;
            if (pipWasActive) {
                // Back from the lock screen with the window gone: the page may pause again.
                pipWasActive = false;
                if (web != null) {
                    web.evaluateJavascript(PIP_GUARD_OFF_JS, null);
                }
            }
        }
        quietTicks = 0;
        keepPageVisible = inPip;
        backgrounded = false;
        bgPromise = false;
        if (bgStopped) {
            bgStopped = false;
            Toast.makeText(this, "Android stopped the video in the background. Turn on Picture-in-picture to keep it playing off screen.",
                    Toast.LENGTH_LONG).show();
        }
        handler.removeCallbacks(backgroundCheck);
        web.onResume();
        refreshAudioState();
        syncGlass();
        startVideoPolling();
    }


    @Override
    protected void onDestroy() {
        if (pipReceiverRegistered) {
            try {
                unregisterReceiver(pipReceiver);
            } catch (Exception ignored) {
            }
            pipReceiverRegistered = false;
        }
        stopVideoPolling();
        handler.removeCallbacks(backgroundCheck);
        PlaybackService.stop(this);
        exitFullscreen();
        if (web != null) {
            content.removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }

    /**
     * Chromium stops the page's media as soon as its view is told that the window is gone,
     * and the window is taken away the moment the screen turns off. While the page has a
     * reason to stay awake the view keeps reporting itself visible.
     */
    private static final class MediaWebView extends WebView {

        MediaWebView(android.content.Context context) {
            super(context);
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(keepPageVisible ? View.VISIBLE : visibility);
        }
    }
}
