 package com.everythingmoe.app;

 import android.app.Activity;
import android.app.AlertDialog;
 import android.app.DownloadManager;
 import android.app.PendingIntent;
 import android.app.PictureInPictureParams;
 import android.app.RemoteAction;
 import android.content.ClipData;
 import android.content.ClipboardManager;
 import android.content.Context;
 import android.content.Intent;
import android.content.DialogInterface;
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
import android.widget.EditText;
 import android.widget.FrameLayout;
 import android.widget.ImageView;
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
    /** Kept out of History: a sign-in is not a site the reader opened. */
    static final String EXTRA_QUIET = "quiet";
    /** A private window: not kept in History and cookies are off while it is open. */
    static final String EXTRA_PRIVATE = "private";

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

    /**
     * A site that keeps the video out of the page itself runs it in a frame. The frame is
     * what the floating window shows, so it is scored by size and by its own address: the
     * player frames name themselves, the advert frames do not.
     */
    private static final String FRAME_JS =
            "function emFrameScore(f){try{var r=f.getBoundingClientRect();"
                    + "if(r.width<140||r.height<80)return 0;"
                    + "if(r.bottom<-40||r.top>innerHeight+40)return 0;"
                    + "var a=r.width*r.height;if(a<innerWidth*innerHeight*0.06)return 0;"
                    + "var s=(f.src||'')+' '+(f.getAttribute('allow')||'')+' '"
                    + "+(f.getAttribute('data-src')||'');"
                    + "if(/player|embed|vidsrc|stream|video|autoplay|fullscreen/i.test(s))a*=3;"
                    + "return a;}catch(e){return 0;}}"
                    + "function emPlayerFrame(){var fs=document.querySelectorAll('iframe,frame'),"
                    + "best=null,score=0,i,s;for(i=0;i<fs.length;i++){s=emFrameScore(fs[i]);"
                    + "if(s>score){score=s;best=fs[i];}}return best;}";

    /** Reports the playing element, its clock, its shape and what the session should show. */
    private static final String PLAYING_JS =
            "(function(){try{" + DOCS_JS + FRAME_JS
                    + "var all=emMedia(),i,v=null;"
                    + "for(i=0;i<all.length;i++){var e=all[i];"
                    + "if(!e.paused&&!e.ended&&e.readyState>2){v=e;break;}}"
                    + "if(!v){for(i=0;i<all.length;i++){if(all[i].readyState>2){v=all[i];break;}}}"
                    + "var img='',m=document.querySelector('meta[property=\"og:image\"]');"
                    + "if(m)img=m.content||'';if(!img&&v&&v.poster)img=v.poster;"
                    + "if(!img){var mm=location.href.match(/[?&]v=([A-Za-z0-9_-]{6,})/);"
                    + "if(mm)img='https://i.ytimg.com/vi/'+mm[1]+'/mqdefault.jpg';}"
                    + "if(!img&&location.origin!=='null')img=location.origin+'/favicon.ico';"
                    + "if(!v){var f=emPlayerFrame();if(!f)return '{\"p\":0,\"f\":0}';"
                    + "var fr=f.getBoundingClientRect();"
                    + "var src=(f.src||'')+' '+(f.getAttribute('allow')||'');"
                    + "var pl=/player|embed|vidsrc|stream|video|autoplay|fullscreen/i.test(src)"
                    + "||fr.width*fr.height>=innerWidth*innerHeight*0.25?1:0;"
                    + "return JSON.stringify({p:0,f:1,k:'f',pl:pl,t:0,d:0,"
                    + "ti:document.title||'',ar:img,"
                    + "aw:Math.round(fr.width),ah:Math.round(fr.height)});}"
                    + "var d=isFinite(v.duration)?v.duration:0;"
                    + "var aw=v.videoWidth||0,ah=v.videoHeight||0;"
                    + "if(!aw||!ah){var vr=v.getBoundingClientRect();aw=vr.width;ah=vr.height;}"
                    + "return JSON.stringify({p:(v.paused||v.ended)?0:1,f:1,k:'v',"
                    + "t:v.currentTime||0,d:d,ti:document.title||'',ar:img,"
                    + "aw:Math.round(aw),ah:Math.round(ah)});"
                    + "}catch(x){return '{\"p\":0,\"f\":0}';}})()";

    private static final String DESKTOP_UA = WebSetup.DESKTOP_UA;

    private WebView web;
    /** The floating window keeps the page awake while it is on screen. */
    private static boolean keepPageVisible;
    private ProgressBar progress;
    private TextView menuButton;
    private View downloadButton;
    private View errorPanel;
    private TextView errorDetail;
    private FrameLayout content;
    private View rootView;

    private String startUrl;
    String siteName;
    private boolean quiet;
    private boolean privateTab;
    private volatile String currentHost;
    volatile String pageUrl = "";
    volatile String bridgeToken = "";
    private final BrowserBridge bridge = new BrowserBridge(this);
    volatile long lastTouchAt = 0;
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
    /** The picture is in a frame the app cannot command, so the window carries no buttons. */
    private boolean framePlayer;
    private boolean inPip;
    // The floating layout is on and has to be kept on until the app is really back.
    private boolean pipLayout;
    private boolean pipPending;
    /** The shape the page last reported for its picture; the window opens at that shape. */
    private int pipAw = 16;
    private int pipAh = 9;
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
        Extras.applySecureScreens(this);
        Themes.apply(this);
        getWindow().setNavigationBarColor(Ui.BG);
        live = new java.lang.ref.WeakReference<BrowserActivity>(this);
        registerPipReceiver();
        Sniff.setListener(new Runnable() {
            @Override
            public void run() {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        updateDownloadButton();
                    }
                });
            }
        });

        startUrl = getIntent().getStringExtra(EXTRA_URL);
        if (startUrl == null || startUrl.length() == 0) {
            startUrl = "about:blank";
        }
        siteName = getIntent().getStringExtra(EXTRA_NAME);
        quiet = getIntent().getBooleanExtra(EXTRA_QUIET, false);
        privateTab = getIntent().getBooleanExtra(EXTRA_PRIVATE, false);
        if (privateTab) {
            quiet = true;
            try {
                CookieManager.getInstance().setAcceptCookie(false);
            } catch (Throwable ignored) {
            }
        }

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
 // Opening a site is what fills History; the site itself stays where it is.
 if (!quiet) {
                Collections.visit(this, startUrl, siteName);
            }
            applyUserAgent(startUrl);
            web.loadUrl(startUrl);
        }
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.background(this));

        content = new FrameLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        web = new MediaWebView(this);
        content.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // The floating window can be resized by hand: the picture is sized in CSS, so it follows
        // the window on its own, and the page is only asked whether the pin survived. That
        // question is answered from two numbers the pin already holds, so it never forces a
        // layout in the middle of a drag - a forced layout there is what shows as a stall.
        web.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (right - left == oldRight - oldLeft && bottom - top == oldBottom - oldTop) {
                    return;
                }
                if (pipLayout || inPip || isInPictureInPictureMode()) {
                    handler.removeCallbacks(pipResync);
        handler.removeCallbacks(pipFit);
                    handler.post(pipFit);
                    // A player that writes its own size when the window changes does it a
                    // frame after the page has been laid out; the second look catches it
                    // instead of leaving the picture at the old size until the next tick.
                    handler.postDelayed(pipFit, 120);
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

        // Shows up on its own when the page has a video or stream that can be saved.
        ImageView download = new ImageView(this);
        download.setImageResource(R.drawable.ic_download);
        download.setColorFilter(0xFFFFFFFF);
        download.setScaleType(ImageView.ScaleType.FIT_CENTER);
        download.setBackground(Ui.circle(Ui.ACCENT, 20f));
        int downloadPad = Ui.dp(this, 10);
        download.setPadding(downloadPad, downloadPad, downloadPad, downloadPad);
        download.setContentDescription("Download media from this page");
        download.setVisibility(View.GONE);
        download.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDownloadPopup();
            }
        });
        FrameLayout.LayoutParams downloadLp = new FrameLayout.LayoutParams(
                Ui.dp(this, 40), Ui.dp(this, 40));
        downloadLp.gravity = Gravity.BOTTOM | Gravity.END;
        downloadLp.setMargins(0, 0, Ui.dp(this, 56), Ui.dp(this, 8));
        root.addView(download, downloadLp);
        downloadButton = download;

        setContentView(root);
        rootView = root;
    }

    private View buildErrorPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setBackground(Ui.background(this));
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
        WebSettings settings = WebSetup.base(web);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setAllowContentAccess(true);
        // A page that has not painted yet shows this instead of a white flash.
        web.setBackgroundColor(Ui.BG);

        // A plain Chrome user agent keeps sites from treating the app as an embedded
        // viewer; several streaming sites refuse to play inside a "wv" WebView.
        mobileUa = WebSetup.cleanUserAgent(settings);
        settings.setUserAgentString(mobileUa);
        Downloads.setUserAgent(mobileUa);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request.isForMainFrame() && isHttp(request.getUrl())) {
                    applyUserAgent(request.getUrl().toString());
                }
                return handleScheme(request.getUrl());
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return intercept(request);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                progress.setVisibility(View.VISIBLE);
                applyUserAgent(url);
                pageUrl = url == null ? "" : url;
                bridgeToken = java.util.UUID.randomUUID().toString().replace("-", "");
                lastTouchAt = 0;
                Uri uri = Uri.parse(url == null ? "" : url);
                currentHost = uri.getHost() == null ? null : uri.getHost().toLowerCase();
                Sniff.begin(url);
                updateDownloadButton();
                injectPageContent(url, true);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                updateDownloadButton();
                injectPageContent(url, false);
                if (XGate.matches(url)) {
                    XGate.watchBlank(web);
                }
                if (inPip || isInPictureInPictureMode()) {
                    // A page that loads while the window floats starts without the layout.
                    pipCinema();
                }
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
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                if (url != null && isHttp(Uri.parse(url))) {
                    pageUrl = url;
                }
                updateDownloadButton();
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
                    public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                        return intercept(request);
                    }

                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                        Uri uri = request.getUrl();
                        if (uri != null && (Blocker.strict(uri)
                                || Blocker.blocks(BrowserActivity.this, uri.getHost()))) {
                            content.removeView(popup);
                            popup.destroy();
                            return true;
                        }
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
                if (downloadButton != null) {
                    downloadButton.setVisibility(View.GONE);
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

        // Every method on EMApp checks the per-page token (only injected into the
        // main frame), the current page origin and, for saving files, a real touch.
        // A cross-origin ad frame cannot read the token or pass the gesture check.
        web.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent event) {
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    lastTouchAt = android.os.SystemClock.uptimeMillis();
                }
                return false;
            }
        });
        web.addJavascriptInterface(bridge, "EMApp");
    }

    private WebResourceResponse intercept(WebResourceRequest request) {
        // The requests of a page are the surest sign of where its media lives, and
        // they are cheapest to read here, before the answer is even asked for.
        Sniff.observe(request.getUrl());
        if (!Extras.adBlockEnabled(this)) {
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
        if (Blocker.strict(uri)) {
            return blocked();
        }
        String pageHost = currentHost;
        if (pageHost != null && (host.equals(pageHost)
                || host.endsWith("." + pageHost) || pageHost.endsWith("." + host))) {
            return null;
        }
        if (Extras.isBlockingOff(this, host)) {
            return null;
        }
        if (!Blocker.blocks(this, host)) {
            return null;
        }
        return blocked();
    }

    private WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "utf-8",
                new ByteArrayInputStream(new byte[0]));
    }

    private boolean isHttp(Uri uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        return scheme.equals("http") || scheme.equals("https");
    }

    /**
     * A site cannot push the visit into another app. Links built for an installed app
     * are turned into the page they stand for and loaded here; a link with no page
     * behind it is dropped. Only the dialer, mail and map apps are still opened,
     * because those are not copies of a website.
     */
    private boolean handleScheme(Uri uri) {
        if (isHttp(uri)) {
            // An "Open Instagram" style button often points straight at a store page;
            // the visit stays on the site instead of turning into a download offer.
            return isStore(uri);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (scheme.equals("intent")) {
            String web = intentWebAddress(uri);
            if (web != null && !onSameSite(web)) {
                loadInApp(web);
            }
            return true;
        }
        if (scheme.equals("magnet")) {
            if (Downloads.startMagnet(this, uri.toString())) {
                Toast.makeText(this, "Torrent added to Download manager",
                        Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        if (scheme.equals("tel") || scheme.equals("mailto") || scheme.equals("sms")
                || scheme.equals("geo")) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (Exception ignored) {
            }
            return true;
        }
        String web = webAddressFor(scheme);
        if (web != null && !onSameSite(web)) {
            loadInApp(web);
        }
        return true;
    }

    /** A visit already on the page an app link stands for has nothing to load again. */
    private boolean onSameSite(String url) {
        Uri here = Uri.parse(web.getUrl() == null ? "" : web.getUrl());
        Uri there = Uri.parse(url);
        String a = here.getHost() == null ? "" : here.getHost().replaceFirst("^www\\.", "");
        String b = there.getHost() == null ? "" : there.getHost().replaceFirst("^www\\.", "");
        return !a.isEmpty() && a.equals(b);
    }

    /** Reads the web address an intent:// link was built from, when it carries one. */
    private String intentWebAddress(Uri uri) {
        try {
            Intent intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME);
            Uri data = intent.getData();
            if (data != null && isHttp(data) && !isStore(data)) {
                return data.toString();
            }
            String fallback = intent.getStringExtra("browser_fallback_url");
            if (fallback != null) {
                Uri parsed = Uri.parse(fallback);
                if (isHttp(parsed) && !isStore(parsed)) {
                    return parsed.toString();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** An app store page is not the site the link was on, so it is never opened. */
    private boolean isStore(Uri uri) {
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
        return host.equals("play.google.com") || host.endsWith("apps.apple.com")
                || host.endsWith("itunes.apple.com");
    }

    /** The page that stands in for an app's own scheme. */
    private String webAddressFor(String scheme) {
        if (scheme.equals("fb") || scheme.equals("facebook")) {
            return "https://www.facebook.com/";
        }
        if (scheme.equals("fb-messenger") || scheme.equals("mme")) {
            return "https://www.messenger.com/";
        }
        if (scheme.equals("instagram")) {
            return "https://www.instagram.com/";
        }
        if (scheme.equals("tiktok") || scheme.startsWith("snssdk")) {
            return "https://www.tiktok.com/";
        }
        if (scheme.equals("barcelona")) {
            return "https://www.threads.net/";
        }
        if (scheme.equals("zoomus") || scheme.equals("zoommtg") || scheme.equals("zoom")) {
            return "https://zoom.us/";
        }
        if (scheme.equals("twitter")) {
            return "https://x.com/";
        }
        if (scheme.equals("whatsapp")) {
            return "https://web.whatsapp.com/";
        }
        if (scheme.equals("tg")) {
            return "https://web.telegram.org/";
        }
        return null;
    }

    /** A link the user has in hand, typed or pasted. */
    private void askForAddress() {
        String copied = clipboard();
        Menus.prompt(this, "Open address", "https://",
                copied == null ? "" : copied, "Open", new Menus.Text() {
                    @Override
                    public void done(String typed) {
                        String text = typed;
                        if (!text.contains("://")) {
                            text = "https://" + text;
                        }
                        loadInApp(text);
                    }
                });
    }

    private String clipboard() {
        try {
            ClipboardManager manager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (manager != null && manager.hasPrimaryClip() && manager.getPrimaryClip() != null
                    && manager.getPrimaryClip().getItemCount() > 0) {
                CharSequence text = manager.getPrimaryClip().getItemAt(0).getText();
                if (text == null) {
                    return null;
                }
                String value = text.toString().trim();
                return value.startsWith("http") ? value : null;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void loadInApp(String url) {
        hideError();
        applyUserAgent(url);
        web.loadUrl(url);
    }

    boolean httpUrl(String url) {
        if (url == null) {
            return false;
        }
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        return scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                && uri.getHost() != null && uri.getHost().length() > 0;
    }

    boolean validBridgeToken(String token) {
        return token != null && bridgeToken.length() > 0 && bridgeToken.equals(token);
    }

    boolean trustedForDownload() {
        String url = pageUrl;
        return httpUrl(url) && ((XGate.matches(url))
                || (Extras.scriptsEnabled(this) && Userscripts.hasScriptFor(this, url)));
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

    /** The floating download logo follows what the page and its address can offer. */
    void updateDownloadButton() {
        if (downloadButton == null) {
            return;
        }
        boolean ready = !inPip && fullscreenView == null && !isFinishing()
                && (Sniff.count() > 0 || YouTube.videoId(currentUrl()) != null);
        downloadButton.setVisibility(ready ? View.VISIBLE : View.GONE);
    }

    private void openDownloadPopup() {
        String url = currentUrl();
        if (YouTube.videoId(url) != null) {
            YouTube.prompt(this, url);
        } else if (Sniff.count() > 0) {
            Sniff.prompt(this, web.getTitle(), url);
        } else {
            Toast.makeText(this, "Nothing downloadable on this page yet",
                    Toast.LENGTH_SHORT).show();
        }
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
        try {
            web.evaluateJavascript("window.__emBridgeToken=" + JSONObject.quote(bridgeToken) + ";", null);
        } catch (Throwable ignored) {
        }
        if (needsWhatsAppUa(url)) {
            // WhatsApp Web lays itself out for a desktop window and clips the right
            // edge of the QR panel on a phone. A desktop wide viewport lets the page
            // scale itself down to the screen instead of leaving a zoomed page box
            // and an unpainted band along the bottom.
            String js = "(function(){function fit(){var head=document.head||document.documentElement;"
                    + "if(!head)return;var m=document.querySelector('meta[name=viewport]');"
                    + "if(!m){m=document.createElement('meta');m.setAttribute('name','viewport');head.appendChild(m);}"
                    + "m.setAttribute('content','width=980');"
                    + "}if(document.head){fit();}"
                    + "else{document.addEventListener('DOMContentLoaded',fit);}})();";
            web.evaluateJavascript(js, null);
        }
        Sniff.inject(web);
        if (Extras.pipEnabled(this) || Extras.backgroundPlayback(this)) {
            // Sites stop their own player as soon as the document reports itself hidden;
            // that is what turning the screen off or leaving the app looks like.
            StayVisible.inject(web);
        }
        if (Extras.adBlockEnabled(this) || Extras.extensionsEnabled(this)) {
            // The stylesheet extensions travel on the same injection as the cosmetic
            // filters, so either switch keeps this path open.
            String css = Extras.extensionsEnabled(this) ? Blocker.cosmeticCss(this) : "";
            if (css.length() > 0) {
                String js = "(function(){var css=" + JSONObject.quote(css) + ";"
                        + "function add(){if(document.getElementById('em-blocker'))return;"
                        + "var s=document.createElement('style');s.id='em-blocker';s.textContent=css;"
                        + "(document.head||document.documentElement||document).appendChild(s);}"
                        + "if(document.documentElement){add();}"
                        + "else{document.addEventListener('DOMContentLoaded',add);}})();";
                web.evaluateJavascript(js, null);
            }
            if (Extras.adBlockEnabled(this) && YouTubeAds.matches(url)) {
                YouTubeAds.inject(web);
            }
        }
        if (XGate.matches(url)) {
            XGate.inject(web);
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
        updateDownloadButton();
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
        // The platform panel follows the window theme, so the light theme gets a
        // light panel instead of a dark sheet over a white page.
        Context menuContext = Ui.light
                ? new android.view.ContextThemeWrapper(this, android.R.style.Theme_Material_Light)
                : this;
        PopupMenu menu = new PopupMenu(menuContext, anchor);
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
        if (YouTube.videoId(currentUrl()) != null) {
            menu.getMenu().add(0, 19, 5, "Save this video");
        }
        menu.getMenu().add(0, 21, 0, "Open address");
        menu.getMenu().add(0, 23, 0, "New window");
        menu.getMenu().add(0, 24, 0, "Private tab");
        int found = Sniff.count();
        if (found > 0) {
            menu.getMenu().add(0, 20, 5, found == 1 ? "Save media on this page"
                    : "Save media on this page (" + found + ")");
        }
        menu.getMenu().add(0, 18, 8, "Downloads");
        if (Extras.scriptsEnabled(this) && Userscripts.hasAnyFor(this, currentUrl())) {
            menu.getMenu().add(0, 22, 8, "Userscripts on this site");
        }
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
                    case 19:
                        YouTube.prompt(BrowserActivity.this, currentUrl());
                        return true;
                    case 20:
                        Sniff.prompt(BrowserActivity.this, web.getTitle(),
                                currentUrl());
                        return true;
                    case 21:
                        askForAddress();
                        return true;
                    case 23: {
                        Intent window = new Intent(BrowserActivity.this, BrowserActivity.class);
                        window.putExtra(EXTRA_URL, currentUrl());
                        window.putExtra(EXTRA_NAME, siteName);
                        window.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT
                                | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
                        startActivity(window);
                        return true;
                    }
                    case 24: {
                        Intent secret = new Intent(BrowserActivity.this, BrowserActivity.class);
                        secret.putExtra(EXTRA_URL, currentUrl());
                        secret.putExtra(EXTRA_NAME, siteName);
                        secret.putExtra(EXTRA_PRIVATE, true);
                        startActivity(secret);
                        return true;
                    }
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
                    case 22:
                        showSiteUserscripts();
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

    /** The scripts that match this page, each switched on or off for this site alone. */
    private void showSiteUserscripts() {
        final String url = currentUrl();
        final String host = Userscripts.hostOf(url);
        final List<Userscripts.Script> scripts = new ArrayList<Userscripts.Script>();
        for (Userscripts.Script script : Userscripts.load(this)) {
            if (Userscripts.matches(script, url)) {
                scripts.add(script);
            }
        }
        if (host.length() == 0 || scripts.isEmpty()) {
            Toast.makeText(this, "No userscripts match this site", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[scripts.size()];
        for (int i = 0; i < scripts.size(); i++) {
            Userscripts.Script script = scripts.get(i);
            boolean offHere = Userscripts.offOnSite(script, url);
            boolean on = script.enabled && !offHere;
            labels[i] = (on ? "\u2713  " : "     ") + script.name
                    + (!script.enabled ? "  \u00b7 off everywhere"
                            : (offHere ? "  \u00b7 off on this site" : ""));
        }
        Menus.sheet(this, "Userscripts on " + host, labels, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                Userscripts.Script script = scripts.get(which);
                if (!script.enabled) {
                    List<Userscripts.Script> all = Userscripts.load(BrowserActivity.this);
                    for (Userscripts.Script item : all) {
                        if (item.id.equals(script.id)) {
                            item.enabled = true;
                        }
                    }
                    Userscripts.store(BrowserActivity.this, all);
                    Userscripts.setOffOnSite(BrowserActivity.this, script.id, host, false);
                    Toast.makeText(BrowserActivity.this, script.name + " turned on",
                            Toast.LENGTH_SHORT).show();
                } else if (Userscripts.offOnSite(script, url)) {
                    Userscripts.setOffOnSite(BrowserActivity.this, script.id, host, false);
                    Toast.makeText(BrowserActivity.this, script.name + " turned on here",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Userscripts.setOffOnSite(BrowserActivity.this, script.id, host, true);
                    Toast.makeText(BrowserActivity.this,
                            script.name + " turned off on this site", Toast.LENGTH_SHORT).show();
                }
                Extras.bumpVersion(BrowserActivity.this);
                web.reload();
            }
        });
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

    private boolean needsWhatsAppUa(String url) {
        if (url == null || url.length() == 0) {
            return false;
        }
        String host = Uri.parse(url).getHost();
        return host != null && host.equalsIgnoreCase("web.whatsapp.com");
    }

    private boolean needsMessengerUa(String url) {
        if (url == null || url.length() == 0) {
            return false;
        }
        String host = Uri.parse(url).getHost();
        return host != null && (host.equalsIgnoreCase("messenger.com")
                || host.equalsIgnoreCase("www.messenger.com"));
    }

    /** WhatsApp Web and Messenger both refuse or deface a phone visit, so they get the desktop one. */
    private boolean needsDesktopUa(String url) {
        return needsWhatsAppUa(url) || needsMessengerUa(url);
    }

    private void applyUserAgent(String url) {
        if (web == null) {
            return;
        }
        boolean desktop = desktopMode || needsDesktopUa(url);
        String ua = desktop ? DESKTOP_UA : mobileUa;
        WebSettings settings = web.getSettings();
        if (!ua.equals(settings.getUserAgentString())) {
            settings.setUserAgentString(ua);
        }
        // Messenger has no viewport meta tag; the wide viewport would shrink its form
        // to a stamp. Keep the layout at device width instead.
        boolean messenger = needsMessengerUa(url);
        settings.setUseWideViewPort(!messenger);
        settings.setLoadWithOverviewMode(!messenger);
        Downloads.setUserAgent(ua);
    }

    private void toggleDesktop() {
        desktopMode = !desktopMode;
        web.getSettings().setUserAgentString(desktopMode || needsDesktopUa(currentUrl())
                ? DESKTOP_UA : mobileUa);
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
            Pop.of(this)
                    .heading(Brand.appName(this))
                    .body(message)
                    .action("Close", Ui.ACCENT, null)
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, Brand.appName(this), Toast.LENGTH_SHORT).show();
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
        // A site whose player sits in another site's frame shows nothing of that player to
        // this app, but its own fullscreen view is the picture itself: that view is floated
        // alone, so the window holds the video and none of the page. YouTube is left to the
        // path below, which is the one it has always used.
        if (fullscreenView != null && Extras.pipEnabled(this) && !isYouTube()) {
            enterPipFromFullscreen();
            if (inPip || pipPending) {
                return;
            }
        }
        // A player that runs in another site's frame reports no clock, so the frame it
        // runs in stands in for it: leaving the page floats that frame, buttons or not.
        boolean playing = playingNow() || framePlayer;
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

    /**
     * Previous, play or pause, next: the three buttons the floating window shows. They drive
     * the page's own player, so they are only offered when that player is in the page. A
     * video sitting in another site's frame cannot be commanded from here, and the window
     * then carries no buttons instead of buttons that do nothing.
     */
    private java.util.List<RemoteAction> pipActions() {
        java.util.List<RemoteAction> actions = new java.util.ArrayList<RemoteAction>();
        if (framePlayer) {
            return actions;
        }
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

    /** The window takes the shape of what it shows, so the page is not letterboxed into it. */
    private PictureInPictureParams.Builder pipParams(int aw, int ah) {
        PictureInPictureParams.Builder params = new PictureInPictureParams.Builder()
                .setAspectRatio(ratioFor(aw, ah));
        if (Build.VERSION.SDK_INT >= 31) {
            // Seamless resize keeps the shrinking window painted the whole way down. The
            // page is laid out for the floating window before the shrink starts, which is
            // what used to be a black window for the first second or two.
            params.setSeamlessResizeEnabled(true);
        }
        params.setActions(pipActions());
        return params;
    }

    private static Rational ratioFor(int aw, int ah) {
        if (aw <= 0 || ah <= 0) {
            return new Rational(16, 9);
        }
        double q = (double) aw / (double) ah;
        if (q > 2.39) {
            aw = (int) Math.round(2.39 * ah);
        } else if (q < 0.42) {
            ah = (int) Math.round(aw / 0.42);
        }
        return new Rational(Math.max(1, aw), Math.max(1, ah));
    }

    private void refreshPipActions() {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        try {
            // The ratio belongs to entering the window: sending it again would pull a
            // window the user has resized back to the shape it started with.
            PictureInPictureParams.Builder params =
                    new PictureInPictureParams.Builder().setActions(pipActions());
            if (Build.VERSION.SDK_INT >= 31) {
                params.setSeamlessResizeEnabled(true);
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
        // The picture is laid out first. The call is one way - its answer is not waited
        // for: the activity stops being resumable the moment the gesture is over, and the
        // system refuses a window asked for from a paused activity. The page keeps
        // painting while the shrink runs, so the layout lands a frame or two later.
        preparePipLayout();
        enterPipNow(pipAw, pipAh);
    }

    /** Lays the playing video, or the frame it runs in, over the page. */
    private void preparePipLayout() {
        if (web == null) {
            return;
        }
        web.evaluateJavascript(PIP_CINEMA_JS, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                int[] shape = shapeFrom(value);
                if (shape[0] > 0) {
                    // Remembered for the next window, which then opens at the right shape
                    // straight away.
                    pipAw = shape[0];
                    pipAh = shape[1];
                }
            }
        });
    }

    private void enterPipNow(int aw, int ah) {
        try {
            // A page loaded before the switch was turned on has not seen this yet.
            StayVisible.inject(web);
            pipPending = true;
            PictureInPictureParams.Builder params = pipParams(aw, ah);
            boolean entered = enterPictureInPictureMode(params.build());
            if (!entered) {
                pipPending = false;
                revertPipLayout();
                Toast.makeText(this, "Picture-in-picture is not available here",
                        Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            pipPending = false;
            revertPipLayout();
            Toast.makeText(this, "Picture-in-picture is not available here",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isYouTube() {
        if (currentHost == null) {
            return false;
        }
        return currentHost.endsWith("youtube.com") || currentHost.endsWith("youtu.be")
                || currentHost.endsWith("youtube-nocookie.com");
    }

    /**
     * Floats the fullscreen view a site handed over when it took its player fullscreen -
     * the shape a player uses when it runs in another site's frame. Nothing is laid over
     * the page for it: the view already covers the window, and the window therefore shows
     * the video alone.
     */
    private void enterPipFromFullscreen() {
        if (Build.VERSION.SDK_INT < 26 || isInPictureInPictureMode()) {
            return;
        }
        if (!pipAllowed()) {
            Toast.makeText(this, "Picture-in-picture is off for this app in system settings",
                    Toast.LENGTH_LONG).show();
            openPipSettings();
            return;
        }
        // The shape of the video, when the page will tell it, is used by the next window:
        // this one opens at the last shape seen, 16:9 until the page says otherwise.
        if (web != null) {
            web.evaluateJavascript(FULLSCREEN_SHAPE_JS, new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String value) {
                    int[] shape = shapeFrom(value);
                    if (shape[0] > 0) {
                        pipAw = shape[0];
                        pipAh = shape[1];
                    }
                }
            });
        }
        try {
            // The page is told to stay visible so the player does not stop on the shrink.
            StayVisible.inject(web);
            pipPending = true;
            boolean entered = enterPictureInPictureMode(pipParams(pipAw, pipAh).build());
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

    /** Reads the shape of the video a site has taken fullscreen. */
    private static final String FULLSCREEN_SHAPE_JS = "(function(){"
            + "var d=document,v=null,i,l,e=d.fullscreenElement||d.webkitFullscreenElement;"
            + "if(e&&e.querySelector)v=e.querySelector('video');"
            + "if(!v&&d.querySelector)v=d.querySelector('video');"
            + "if(!v){l=d.querySelectorAll('video');"
            + "for(i=0;i<l.length;i++){if(l[i].videoWidth>0){v=l[i];break;}}}"
            + "if(!v||!v.videoWidth||!v.videoHeight)return '';"
            + "return JSON.stringify({aw:v.videoWidth,ah:v.videoHeight});})()";

    private void revertPipLayout() {
        if (web != null) {
            web.evaluateJavascript(PIP_CINEMA_OFF_JS, null);
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                // No window came up: the page goes back to being a background page.
                if (web != null && !inPip && !pipPending
                        && !isInPictureInPictureMode() && !hasWindowFocus()) {
                    web.onPause();
                }
            }
        }, 300);
    }

    /** Reads the width and height the page reported for what it is about to float. */
    private int[] shapeFrom(String value) {
        try {
            String raw = value;
            if (raw != null && raw.length() > 1 && raw.charAt(0) == '"') {
                raw = new org.json.JSONTokener(raw).nextValue().toString();
            }
            if (raw != null && raw.length() > 0) {
                org.json.JSONObject shape = new org.json.JSONObject(raw);
                int aw = shape.optInt("aw", 0);
                int ah = shape.optInt("ah", 0);
                if (aw > 0 && ah > 0) {
                    return new int[]{aw, ah};
                }
            }
        } catch (Exception ignored) {
        }
        return new int[]{0, 0};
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
            handler.removeCallbacks(pipDrop);
            pipWasActive = true;
            pipLayout = true;
        }
        if (menuButton != null) {
            menuButton.setVisibility(pipMode || fullscreenView != null
                    ? View.GONE : View.VISIBLE);
        }
        updateDownloadButton();
        if (pipMode) {
            progress.setVisibility(View.GONE);
            if (web != null) {
                web.evaluateJavascript(PIP_GUARD_JS, null);
            }
            // Some builds deliver a resize as a short trip out of the window and back; the
            // layout was taken off on the way out, so it is put back as soon as the window returns.
            pipCinema();
            handler.removeCallbacks(pipWatch);
            handler.postDelayed(pipWatch, 1500);
            handler.removeCallbacks(pipResync);
            handler.removeCallbacks(pipFit);
            handler.postDelayed(pipResync, 400);
            focusVideo();
        } else if (web != null) {
            // A resize can report the window gone and never report it back while it is
            // still on screen. The layout stays until the app is really in front again,
            // or the page is really gone; the window keeps asking for it meanwhile.
            pipLayout = true;
            // The window stays on the way out too, so the layout comes off only once the
            // page is really in front - a whole page that keeps a picture forced over it
            // has lost its own controls, and play and pause stop answering. A page that is
            // already in front gets it back at once: a player that is left stretched over a
            // page it no longer belongs to draws its spinner rather than its picture.
            handler.removeCallbacks(pipDrop);
            if (hasWindowFocus()) {
                dropFloatingLayout();
            } else {
                handler.postDelayed(pipDrop, 700);
            }
            handler.removeCallbacks(pipWatch);
            handler.postDelayed(pipWatch, 800);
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
 * The page cannot report that it lost the layout, so the floating window asks for it again
 * a few times a second: a page that reloaded, or a player that rebuilt itself, is caught
 * without waiting for the next resize.
 */
 private final Runnable pipWatch = new Runnable() {
 @Override
 public void run() {
 if (web == null || !pipLayout) {
 return;
 }
 pipCinema();
 handler.postDelayed(this, 1500);
 }
 };

 /**
 * Re-asserted after every window size change: the viewport follows the window, so the
 * picture - pinned to 100vw by 100vh - fills it again at the size it was dragged to, and a
 * surface the window never repainted is asked for a fresh one.
 */
    private final Runnable pipResync = new Runnable() {
        @Override
        public void run() {
            if (web == null || web.getWidth() <= 0 || !pipLayout) {
                return;
            }
            // The picture is already sized in CSS; this only re-asserts it. Scrolling the page
            // or refreshing the surface here would show as a bump while the window is dragged.
            pipCinema();
        }
    };

    /**
     * A new window size is answered by scaling the picture to it, never by resizing the
     * picture: the page is not laid out again for it, and no surface is built again while
     * the window is dragged, which is what a squeeze used to cost.
     */
    private final Runnable pipFit = new Runnable() {
        @Override
        public void run() {
            if (web == null || web.getWidth() <= 0 || !pipLayout) {
                return;
            }
            web.evaluateJavascript(PIP_FIT_JS, null);
        }
    };

/**
     * Coming back to the whole page from the window is not a size the page should be dragged
     * out of: the layout comes off as soon as the page is whole again, so the player is itself
     * - its controls answer, its own chrome is back - the moment the window is gone.
     */
    private final Runnable pipDrop = new Runnable() {
     private int tries;

     @Override
     public void run() {
     if (web == null || !pipLayout) {
     tries = 0;
     return;
     }
     if (inPip || screenLockedInPip()
     || (Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode())) {
     tries = 0;
     return;
     }
     // The page is given a moment to come back to the front before the marks come off;
     // if it never does, they come off anyway rather than leave a page turned inside out.
     if (hasWindowFocus() || ++tries >= 12) {
     tries = 0;
     dropFloatingLayout();
     return;
     }
     handler.postDelayed(this, 250);
     }
    };
    /**
     * Puts the floating layout back: a page that reloaded, or a player that swapped its own
     * video for a new one, has lost it, and the window would then show the page again.
     */
    private void pipCinema() {
        if (web == null) {
            return;
        }
        // A page that is relaid out around the video tucks it into a new box of its own, and
        // that box can sit under the page however high the video itself is raised: the boxes
        // above it are lifted again on every tick, so the video comes with them.
        web.evaluateJavascript(PIP_CINEMA_JS, null);
    }

    /**
     * Takes the floating layout off and lets the page pause again: only once the app is
     * really in front, or the page is really gone.
     */
    private void dropFloatingLayout() {
        pipLayout = false;
        handler.removeCallbacks(pipWatch);
        handler.removeCallbacks(pipResync);
        handler.removeCallbacks(pipFit);
        handler.removeCallbacks(pipDrop);
        if (web == null) {
            return;
        }
        // The lock screen takes the window away the way leaving it does, but the video is
        // playing in the page: the guard stays on until the app is back.
        if (screenLockedInPip()) {
            web.evaluateJavascript(PIP_GUARD_JS, null);
        } else {
            web.evaluateJavascript(PIP_GUARD_OFF_JS, null);
        }
        web.evaluateJavascript(PIP_CINEMA_OFF_JS, null);
    }



    /**
     * The picture fills the floating window: the playing video - or, when a site runs its
     * player in a frame, that frame - is laid out over the viewport and put back exactly as
     * it was when the page returns. Nothing is moved in the page: a player whose video has
     * been taken out of it stops answering its own buttons. The layout is asserted again on
     * every tick, because the window is resized and players keep re-applying their own size
     * while they float.
     */
    private static final String PIP_CINEMA_JS = "(function(){" + DOCS_JS + FRAME_JS
            // The guard looks at the pinned picture itself, not at the parent marks: a player
            // that rebuilds its element leaves those marks behind on the page body, and the
            // stale mark used to skip the re-pin until the window showed the page again.
            + "var hold=document.querySelector('[data-em-pip=\"on\"]');"
            + "if(window.__emPipOn&&hold&&hold.isConnected"
            + "&&hold.__emW===window.innerWidth&&hold.__emH===window.innerHeight){"
            + "return JSON.stringify(window.__emAr||{aw:16,ah:9});}"
            + "window.__emPipOn=1;"
            + "function sheet(){if(document.getElementById('em-pip-css'))return;"
            + "var s=document.createElement('style');s.id='em-pip-css';"
            + "s.textContent='[data-em-pip=on]{position:fixed!important;left:0!important;"
            + "top:0!important;width:100vw!important;height:100vh!important;"
            + "max-width:none!important;max-height:none!important;min-width:0!important;"
            + "min-height:0!important;margin:0!important;padding:0!important;border:0!important;"
            + "transform:none!important;background:#000!important;z-index:2147483647!important;"
            + "visibility:visible!important;opacity:1!important;object-fit:contain!important;"
            + "box-sizing:border-box!important;}"
            + "[data-em-pip-p=on]{transform:none!important;filter:none!important;"
            + "perspective:none!important;will-change:auto!important;contain:none!important;"
            + "overflow:visible!important;clip:auto!important;clip-path:none!important;"
            + "opacity:1!important;isolation:auto!important;mix-blend-mode:normal!important;"
            // The page itself must not be able to paint over the picture: the whole branch the
            // picture lives in is lifted above it, not just the picture.
            + "z-index:2147483647!important;position:relative!important;}"
            + "html[data-em-pip-page=on]{background:#000!important;}"
            + "html[data-em-pip-page=on] body{background:#000!important;visibility:hidden!important;}"
            + "';"
            + "(document.head||document.documentElement).appendChild(s);}"
            + "function flat(el){var a=[],p=el.parentNode,n=0;"
            + "while(p&&p.nodeType===1&&n<16){a.push(p);p.setAttribute('data-em-pip-p','on');"
            + "p=p.parentNode;n++;}return a;}"
            // A player that tucks its video into a box of its own can leave that box switched off;
            // the pinned picture is out of the tree until the box - or the video itself - is shown again.
            + "function reveal(el){var p=el,n=0,o;"
            + "while(p&&p.nodeType===1&&n<16){"
            + "try{o=p.ownerDocument.defaultView.getComputedStyle(p);}catch(e){o=null;}"
            + "if(o&&o.display==='none'){if(p.__emDisp===undefined){"
            + "p.__emDisp=p.getAttribute('style');}"
            + "p.style.setProperty('display','block','important');}"
            + "p=p.parentNode;n++;}}"
            + "function unflat(a){if(!a)return;for(var i=0;i<a.length;i++){"
            + "if(a[i].__emDisp!==undefined){if(a[i].__emDisp===null)a[i].removeAttribute('style');"
            + "else a[i].setAttribute('style',a[i].__emDisp);delete a[i].__emDisp;}"
            + "a[i].removeAttribute('data-em-pip-p');}}"
            + "function topOf(el){var f=null;while(el.ownerDocument!==document){"
            + "try{f=el.ownerDocument.defaultView.frameElement;}catch(e){f=null;}"
            + "if(!f)break;el=f;}return el;}"
            // A video that has frames wins over one that does not: a player that swapped its
            // element can leave the old one attached and blank, and the pinned copy - forced to
            // the size of the window - would otherwise stay the largest thing on the page.
            + "function best(){var a=emMedia(),b=null,s=-1,i,e,r,sc;"
            + "for(i=0;i<a.length;i++){e=a[i];"
            + "if(e.paused||e.ended||e.readyState<2||!e.videoWidth)continue;"
            + "r=e.getBoundingClientRect();sc=Math.max(0,r.width)*Math.max(0,r.height);"
            + "if(sc>s){s=sc;b=e;}}if(b)return b;s=-1;"
            + "for(i=0;i<a.length;i++){e=a[i];r=e.getBoundingClientRect();"
            + "sc=Math.max(0,r.width)*Math.max(0,r.height);"
            + "if(!e.paused&&!e.ended&&e.readyState>=1)sc*=4;"
            + "if(e.currentSrc||e.src)sc+=1;"
            + "if(sc>s){s=sc;b=e;}}return s>0?b:null;}"
            + "function ratio(el,kind){var w=0,h=0;"
            + "if(kind==='v'){w=el.videoWidth||0;h=el.videoHeight||0;}"
            + "if(!w||!h){var r=el.getBoundingClientRect();w=r.width;h=r.height;}"
            + "if(!w||!h){w=16;h=9;}return {aw:Math.round(w),ah:Math.round(h)};}"
            // A player that moves its video - the mini player is one - can leave the picture frozen
            // behind the page: the element stays, the frames stop. Taking it out of the tree for one
            // frame gives it a fresh surface, and seeking by nothing asks for a frame at the new size.
            + "function nudge(el){try{if(el.__emNudge)return;el.__emNudge=1;"
            + "el.style.setProperty('display','none','important');void el.offsetWidth;"
            + "el.style.removeProperty('display');var t=el.currentTime;"
            + "if(typeof t==='number'&&isFinite(t))el.currentTime=t;"
            + "setTimeout(function(){el.__emNudge=0;},800);}catch(e){}}"
            // The window can be grown or moved by the system while the page is not looking,
            // and YouTube can put its own page above the picture. The picture is asked to
            // come forward again, and its surface is refreshed if it stays behind.
            + "function lift(el){var st=document.getElementById('em-pip-css');"
            + "var h=document.head||document.documentElement;"
            + "if(st&&st.parentNode!==h)h.appendChild(st);"
            + "flat(el);el.style.setProperty('z-index','2147483647','important');"
            + "el.style.setProperty('position','fixed','important');}"
            + "function covered(el){try{var r=el.getBoundingClientRect();"
            + "if(r.width<2||r.height<2)return false;"
            + "var e=document.elementFromPoint(Math.round(r.left+r.width/2),Math.round(r.top+r.height/2));"
            + "while(e){if(e===el)return false;e=e.parentNode;}return true;}catch(e){return false;}}"
            // A resize leaves the picture in place; the player draws nothing new into it.
            + "window.__emRepin=function(){var e=document.querySelector('[data-em-pip=\\\"on\\\"]');"
            + "if(!e)return;lift(e);e.__emAnc=null;e.__emCov=0;};"
            + "function pin(el){if(el.__emOrigStyle===undefined)"
            + "el.__emOrigStyle=el.getAttribute('style');"
            + "sheet();var a=flat(el),i;reveal(el);"
            + "document.documentElement.setAttribute('data-em-pip-page','on');"
            + "el.__emW=window.innerWidth;el.__emH=window.innerHeight;"
            // The picture keeps the size it was pinned at and is scaled to the window: a
            // video element that changes size makes Chromium build a new surface for it, and
            // that surface is the black frame - and the wait - a squeeze used to cost. A box
            // that never changes size is only scaled, which the compositor does for free.
            + "if(!el.__emLw&&el.__emW>100&&el.__emH>100){el.__emLw=el.__emW;el.__emLh=el.__emH;"
            + "el.style.setProperty('width',el.__emLw+'px','important');"
            + "el.style.setProperty('height',el.__emLh+'px','important');"
            + "el.style.setProperty('transform-origin','0 0','important');"
            + "el.style.setProperty('transform','none','important');}"
            + "if(el.getAttribute('data-em-pip')!=='on'){"
            + "el.setAttribute('data-em-pip','on');el.__emAnc=a;return;}"
            + "if(!el.__emAnc){el.__emAnc=a;return;}"
            + "for(i=0;i<a.length;i++){if(el.__emAnc.indexOf(a[i])<0)el.__emAnc.push(a[i]);}}"
            // The picture is given back exactly as the site had it: a player that sizes its video
            // through the element's own style would otherwise be left with no size at all - a
            // black picture that keeps playing - because the marks written over it are gone.
            + "function restore(el){if(el.__emOrigStyle===undefined){"
            + "el.style.removeProperty('width');el.style.removeProperty('height');"
            + "el.style.removeProperty('transform');el.style.removeProperty('transform-origin');"
            + "}else{if(el.__emOrigStyle===null)el.removeAttribute('style');"
            + "else el.setAttribute('style',el.__emOrigStyle);delete el.__emOrigStyle;}"
            + "if(el.__emT)clearTimeout(el.__emT);el.__emT=0;el.__emLw=0;el.__emLh=0;}"
            + "function unpin(el){el.removeAttribute('data-em-pip');unflat(el.__emAnc);el.__emAnc=null;"
            + "restore(el);document.documentElement.removeAttribute('data-em-pip-page');}"
            // The window can be dragged to a new size at any moment. The picture is scaled to
            // it instead of being resized, so no frame is rebuilt while the finger moves: the
            // scale is a compositor job, and it is the only thing a squeeze leaves to do.
            + "function fit(e,r){if(!e||!e.__emLw||!e.__emLh)return;"
            + "var w=window.innerWidth,h=window.innerHeight;if(!w||!h)return;"
            + "e.__emW=w;e.__emH=h;var sx=w/e.__emLw,sy=h/e.__emLh;"
            // A window that changes shape, not only size, takes the new size for real once:
            // a picture scaled by one axis alone would be stretched.
            + "if(Math.abs(sx-sy)>0.02*(sx>sy?sx:sy)){commit(e,w,h);return;}"
            + "var s=(sx+sy)/2;"
            + "if(s>0.01){e.style.setProperty('transform-origin','0 0','important');"
            + "e.style.setProperty('transform','scale('+s+')','important');}"
            // A pinch is over a moment after the last size arrives. Only then is the picture
            // given the new size for real, and only where scaling left it soft, so the drag
            // itself never pays for a frame being built again.
            + "if(!r)return;if(e.__emT)clearTimeout(e.__emT);"
            + "e.__emT=setTimeout(function(){e.__emT=0;if(!e.isConnected)return;"
            + "var w2=window.innerWidth,h2=window.innerHeight;if(!w2||!h2)return;"
            + "if(Math.abs(w2/e.__emLw-h2/e.__emLh)>0.02||w2/e.__emLw>1.05)commit(e,w2,h2);},220);}"
            + "function commit(e,w,h){if(!w||!h)return;e.__emLw=w;e.__emLh=h;"
            + "e.style.setProperty('width',w+'px','important');"
            + "e.style.setProperty('height',h+'px','important');"
            + "e.style.setProperty('transform-origin','0 0','important');"
            + "e.style.setProperty('transform','none','important');}"
            + "window.__emFit=fit;"
            + "if(!window.__emFitOn){window.__emFitOn=1;window.addEventListener('resize',"
            + "function(){try{fit(document.querySelector('[data-em-pip=\\\"on\\\"]'),1);}catch(e){}},"
            + "{passive:true});}"
            + "function target(){var v=best();if(v){var t=topOf(v);"
            + "return {el:t,kind:(t===v?'v':'f')};}"
            + "var f=emPlayerFrame();return f?{el:f,kind:'f'}:null;}"
            // The tick starts before the first look at the page, so a player that is between two
            // videos is picked up a moment later instead of leaving the window on the page for good.
            + "function tick(){var x=target();"
            // Nothing playing this instant - a player between two videos - is not a reason to
            // take the picture down: the window would show the page until the next look.
            + "if(!x)return;"
            + "if(x.el.__emPar!==x.el.parentNode){x.el.__emPar=x.el.parentNode;nudge(x.el);}"
            + "pin(x.el);fit(x.el);"
            // The system can grow or move the window, and the player can put its page back
            // above the picture: if what is on top of the middle of the window is not the
            // picture, the picture is lifted again and its surface refreshed.
            + "if(covered(x.el)){x.el.__emCov=(x.el.__emCov||0)+1;lift(x.el);"
            + "if(x.el.__emCov>11){x.el.__emCov=0;x.el.__emNudge=0;nudge(x.el);}}"
            + "else x.el.__emCov=0;"
            + "if(cur&&x.el!==cur.el){var old=document.querySelectorAll('[data-em-pip]'),i;"
            + "for(i=0;i<old.length;i++)if(old[i]!==x.el)unpin(old[i]);}cur=x;}"
            + "if(window.__emPipCinemaTimer)clearInterval(window.__emPipCinemaTimer);"
            + "window.__emPipCinemaTimer=setInterval(tick,600);"
            + "var cur=target();"
            + "if(!cur){window.__emAr={aw:16,ah:9};"
            + "return JSON.stringify(window.__emAr);}"
            + "window.__emAr=ratio(cur.el,cur.kind);pin(cur.el);"
            + "return JSON.stringify(window.__emAr);})()";
    /**
     * A page that was resized while nothing was being drawn - the window grown by the system,
     * the screen unlocked - can keep showing the player page over a picture that still plays.
     * The picture is lifted and its surface refreshed before the next look.
     */
    /** The picture is scaled to a new window size instead of being resized by it. */
    private static final String PIP_FIT_JS = "(function(){"
            + "try{var e=document.querySelector('[data-em-pip=\\\"on\\\"]');"
            + "if(e&&window.__emFit)window.__emFit(e,1);}catch(e){}})()";

    private static final String PIP_REPIN_JS = "(function(){"
            + "if(window.__emRepin)try{window.__emRepin();}catch(e){}"
            + "})()";
    private static final String PIP_CINEMA_OFF_JS = "(function(){"
            + "if(window.__emPipCinemaTimer){clearInterval(window.__emPipCinemaTimer);"
            + "window.__emPipCinemaTimer=0;}"
            + "var ps=document.querySelectorAll('[data-em-pip]'),i,seat=[];"
            + "for(i=0;i<ps.length;i++){"
            // A player that was left stretched over a page it no longer belongs to keeps its
            // spinner for good: the picture comes back only once playback itself moves again.
            + "if(ps[i].tagName==='VIDEO'&&!ps[i].paused&&!ps[i].ended&&ps[i].readyState>=1)seat.push(ps[i]);"
            + "if(ps[i].__emOrigStyle===undefined){"
            + "ps[i].style.removeProperty('width');ps[i].style.removeProperty('height');"
            + "ps[i].style.removeProperty('transform');ps[i].style.removeProperty('transform-origin');"
            + "}else{if(ps[i].__emOrigStyle===null)ps[i].removeAttribute('style');"
            + "else ps[i].setAttribute('style',ps[i].__emOrigStyle);delete ps[i].__emOrigStyle;}"
            + "ps[i].__emLw=0;ps[i].__emLh=0;if(ps[i].__emT)clearTimeout(ps[i].__emT);"
            + "ps[i].removeAttribute('data-em-pip');}"
            + "var an=document.querySelectorAll('[data-em-pip-p]'),j;"
            + "for(j=0;j<an.length;j++)an[j].removeAttribute('data-em-pip-p');"
            + "var st=document.getElementById('em-pip-css');"
            + "document.documentElement.removeAttribute('data-em-pip-page');"
            + "if(st&&st.parentNode)st.parentNode.removeChild(st);"
            + "var h=document.getElementById('em-pip-host');if(h&&h.parentNode)h.parentNode.removeChild(h);"
            + "for(j=0;j<seat.length;j++){try{var vv=seat[j];vv.pause();"
            + "var pp=vv.play();if(pp&&pp.catch)pp.catch(function(){});}catch(e){}}"
            + "setTimeout(function(){for(var k=0;k<seat.length;k++){var w=seat[k];"
            + "if(w.paused&&!w.ended)try{var q=w.play();if(q&&q.catch)q.catch(function(){});}catch(e){}}},400);"
            + "window.__emPipOn=0;window.__emAr=null;})()";

    /** Brings the player into view, whether it sits in the page or in a frame of it. */
    private void focusVideo() {
        if (web == null) {
            return;
        }
        web.evaluateJavascript("(function(){" + DOCS_JS + FRAME_JS
                + "var v=null,i;for(i=0;i<D.length&&!v;i++){"
                + "try{v=D[i].querySelector('video');}catch(e){}}"
                + "try{if(!v){var pf=emPlayerFrame();"
                + "if(pf)pf.scrollIntoView({block:'center'});return;}var f=null;"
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
                        boolean wasFrame = framePlayer;
                        boolean detected = media != null && media.optInt("f", 0) == 1;
                        videoPlaying = media != null && media.optInt("p", 0) == 1;
                        framePlayer = media != null && "f".equals(media.optString("k", "v"))
                                && (media.optInt("pl", 0) == 1 || audioPlaying);
                        if (media != null && media.optInt("aw", 0) > 0 && media.optInt("ah", 0) > 0) {
                            pipAw = media.optInt("aw", 16);
                            pipAh = media.optInt("ah", 9);
                        }
                        // A player the page keeps out of reach is followed by sound alone.
                        boolean sessionPlaying = videoPlaying || (!detected && audioPlaying);
                        if (wasPlaying != videoPlaying || wasFrame != framePlayer) {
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
 protected void onStop() {
 super.onStop();
 Sync.autosave(this);
 DriveSync.autosave(this);
 // The window is gone and the page is not in front: the page is put back even if the
 // window never said it had been left.
 if (!isInPictureInPictureMode() && pipLayout) {
 dropFloatingLayout();
 }
 }

 @Override
 protected void onResume() {
 super.onResume();
 // The floating window does not count as being back: its controls live in the
 // notification and must keep working while it floats.
 if (!inPip && !isInPictureInPictureMode()) {
 PlaybackService.stop(this);
 serviceRunning = false;
 if (pipLayout) {
 // The app is back in front: the page is put back the way it was.
 dropFloatingLayout();
 } else if (pipWasActive) {
 // Back from the lock screen with the window gone: the page may pause again.
 pipWasActive = false;
 if (web != null) {
 web.evaluateJavascript(PIP_GUARD_OFF_JS, null);
 }
 }
 }
 if (pipLayout || inPip || isInPictureInPictureMode()) {
 // The layout may have been dropped while the window was reshaped; the page is
 // back on screen for a moment, exactly when re-asserting it costs nothing.
 pipCinema();
 if (pipLayout && web != null) {
 web.evaluateJavascript(PIP_REPIN_JS, null);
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
        if (privateTab) {
            privateTab = false;
            try {
                CookieManager.getInstance().setAcceptCookie(true);
            } catch (Throwable ignored) {
            }
        }
        Sniff.setListener(null);
        if (pipReceiverRegistered) {
            try {
                unregisterReceiver(pipReceiver);
            } catch (Exception ignored) {
            }
            pipReceiverRegistered = false;
        }
        stopVideoPolling();
        handler.removeCallbacks(pipWatch);
        handler.removeCallbacks(pipResync);
        handler.removeCallbacks(pipFit);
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
