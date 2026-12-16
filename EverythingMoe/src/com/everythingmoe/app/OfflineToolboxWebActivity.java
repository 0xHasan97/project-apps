package com.everythingmoe.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Runs the downloaded toolbox inside a local WebView. Every request to the local origin
 * is answered from the app's private toolbox folder, so the window works with no network.
 * Inputs come from Android's file chooser and blob downloads are streamed into Downloads
 * through the EMTool JavaScript bridge.
 */
public class OfflineToolboxWebActivity extends Activity {

    private static final String HOST = "appassets.androidplatform.net";
    private static final String HOME = "https://" + HOST + "/";
    private static final int FILE_CHOOSER_REQUEST = 4401;

    private WebView web;
    private ProgressBar progress;
    private ValueCallback<Uri[]> pendingFileCallback;
    private final Bridge bridge = new Bridge();
    private volatile String pageUrl = "";
    private volatile String bridgeToken = "";
    private volatile long lastTouchAt = 0;

    private static final String SAVE_JS =
            "(function(){"
            + "if(window.__emToolboxBridge){return;}"
            + "window.__emToolboxBridge=true;"
            + "try{var clipWrite=function(text){try{EMTool.copyText(String(text),window.__emToolToken||'');}catch(e){}"
            + "return Promise.resolve();};"
            + "if(!navigator.clipboard){try{Object.defineProperty(navigator,'clipboard',"
            + "{value:{writeText:clipWrite},configurable:true});}catch(e){}}"
            + "else{try{navigator.clipboard.writeText=clipWrite;}catch(e){"
            + "try{Object.defineProperty(navigator.clipboard,'writeText',"
            + "{value:clipWrite,configurable:true});}catch(e2){}}}}catch(e){}"
            + "var queue=Promise.resolve();"
            + "function showError(message){try{EMTool.showError(String(message||"
            + "'Could not save the file'),window.__emToolToken||'');}catch(e){}}"
            + "function base64Of(blob){return new Promise(function(resolve,reject){"
            + "var reader=new FileReader();"
            + "reader.onload=function(){var text=String(reader.result||'');"
            + "var comma=text.indexOf(',');"
            + "resolve(comma>=0?text.substring(comma+1):'');};"
            + "reader.onerror=function(){reject(new Error('The file could not be read'));};"
            + "reader.readAsDataURL(blob);});}"
            + "function saveBlob(blob,name){return new Promise(function(resolve){"
            + "var started=false;"
            + "try{started=EMTool.beginSave(String(name||'download'),"
            + "String(blob.type||'application/octet-stream'),window.__emToolToken||'');}catch(e){started=false;}"
            + "if(!started){showError('Could not create the file in Downloads');resolve();return;}"
            + "var chunk=256*1024;var offset=0;"
            + "function next(){"
            + "if(offset>=blob.size){var result='';"
            + "try{result=String(EMTool.finishSave(window.__emToolToken||'')||'');}catch(e){result='ERR:'+e;}"
            + "if(result.indexOf('ERR:')===0){showError(result.substring(4));}"
            + "resolve();return;}"
            + "var slice=blob.slice(offset,Math.min(offset+chunk,blob.size));offset+=chunk;"
            + "base64Of(slice).then(function(b64){var ok=false;"
            + "try{ok=EMTool.writeSaveChunk(b64,window.__emToolToken||'');}catch(e){ok=false;}"
            + "if(!ok){try{EMTool.abortSave(window.__emToolToken||'');}catch(e){}"
            + "showError('Could not write the file');resolve();return;}"
            + "next();}).catch(function(err){try{EMTool.abortSave(window.__emToolToken||'');}catch(e){}"
            + "showError(err&&err.message?err.message:err);resolve();});}"
            + "next();});}"
            + "function queueSave(blob,name){queue=queue.then(function(){return saveBlob(blob,name);})"
            + ".catch(function(err){showError(err&&err.message?err.message:err);});}"
            + "var keep={};"
            + "var nativeRevoke=URL.revokeObjectURL.bind(URL);"
            + "URL.revokeObjectURL=function(url){if(url&&keep[url]){var key=url;"
            + "setTimeout(function(){delete keep[key];try{nativeRevoke(key);}catch(e){}},30000);}"
            + "else{try{nativeRevoke(url);}catch(e){}}};"
            + "function handle(anchor){if(!anchor||!anchor.getAttribute){return false;}"
            + "var href=anchor.getAttribute('href')||'';"
            + "if(!anchor.hasAttribute('download')){return false;}"
            + "if(href.indexOf('blob:')!==0&&href.indexOf('data:')!==0){return false;}"
            + "if(href.indexOf('blob:')===0){keep[href]=true;}"
            + "var name=anchor.getAttribute('download')||'download';"
            + "fetch(href).then(function(res){return res.blob();}).then(function(blob){"
            + "queueSave(blob,name);}).catch(function(err){"
            + "showError(err&&err.message?err.message:err);});return true;}"
            + "var nativeClick=HTMLAnchorElement.prototype.click;"
            + "HTMLAnchorElement.prototype.click=function(){var handled=false;"
            + "try{handled=handle(this);}catch(e){handled=false;}"
            + "if(handled){return;}return nativeClick.apply(this,arguments);};"
            + "document.addEventListener('click',function(event){var node=event.target;"
            + "var anchor=node&&node.closest?node.closest('a[download]'):null;"
            + "if(!anchor){return;}if(handle(anchor)){event.preventDefault();"
            + "event.stopPropagation();}},true);"
            + "})();";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        if (OfflineToolbox.webViewMajor(this) < 90) {
            android.widget.Toast.makeText(this,
                    "Update Android System WebView to use the offline toolbox",
                    android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Themes.apply(this);
        if (!OfflineToolbox.installed(this)) {
            Toast.makeText(this, "Download the toolbox first", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        TextView back = Ui.label(this, "\u2190", 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (web != null && web.canGoBack()) {
                    web.goBack();
                } else {
                    finish();
                }
            }
        });
        bar.addView(back);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, "Offline Toolbox", 18f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "549 tools \u00b7 on this phone, no internet needed", 10.5f,
                Ui.TEXT_DIM, false));
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView home = Ui.label(this, "\u2302", 20f, Ui.TEXT_DIM, false);
        home.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        home.setContentDescription("Toolbox home");
        home.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (web != null) {
                    web.loadUrl(HOME);
                }
            }
        });
        bar.addView(home);
        TextView reload = Ui.label(this, "\u21bb", 21f, Ui.TEXT_DIM, false);
        reload.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        reload.setContentDescription("Reload toolbox");
        reload.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (web != null) {
                    web.reload();
                }
            }
        });
        bar.addView(reload);
        root.addView(bar);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)));

        FrameLayout wrap = new FrameLayout(this);
        web = new WebView(this);
        web.setBackgroundColor(Ui.SURFACE);
        configureWeb();
        wrap.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(wrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
        web.loadUrl(HOME);
    }

    private void configureWeb() {
        WebSettings settings = WebSetup.base(web);
        settings.setAllowContentAccess(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);

        web.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent event) {
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    lastTouchAt = android.os.SystemClock.uptimeMillis();
                }
                return false;
            }
        });
        web.addJavascriptInterface(bridge, "EMTool");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                pageUrl = url == null ? "" : url;
                bridgeToken = java.util.UUID.randomUUID().toString().replace("-", "");
                lastTouchAt = 0;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view,
                    WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null || !HOST.equalsIgnoreCase(uri.getHost())
                        || !"https".equalsIgnoreCase(uri.getScheme())) {
                    return forbidden();
                }
                return serve(uri);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null) {
                    return true;
                }
                String scheme = uri.getScheme();
                if (scheme == null) {
                    return true;
                }
                scheme = scheme.toLowerCase(Locale.US);
                if (scheme.equals("blob") || scheme.equals("data") || scheme.equals("about")
                        || scheme.equals("javascript")) {
                    return true;
                }
                if (!request.isForMainFrame()) {
                    return false;
                }
                if (HOST.equalsIgnoreCase(uri.getHost()) && scheme.equals("https")) {
                    return false;
                }
                if (scheme.equals("http") || scheme.equals("https")) {
                    Intent intent = new Intent(OfflineToolboxWebActivity.this,
                            BrowserActivity.class);
                    intent.putExtra(BrowserActivity.EXTRA_URL, uri.toString());
                    startActivity(intent);
                    return true;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Throwable ignored) {
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageUrl = url == null ? "" : url;
                try {
                    view.evaluateJavascript("window.__emToolToken="
                            + org.json.JSONObject.quote(bridgeToken) + ";", null);
                } catch (Throwable ignored) {
                }
                view.evaluateJavascript(SAVE_JS, null);
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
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
                if (url == null) {
                    return;
                }
                if (url.startsWith("blob:") || url.startsWith("data:")) {
                    return;
                }
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    String name = "";
                    try {
                        name = android.webkit.URLUtil.guessFileName(url, contentDisposition,
                                mimeType);
                    } catch (Throwable ignored) {
                    }
                    Downloads.start(OfflineToolboxWebActivity.this, url, name, mimeType, url);
                }
            }
        });
    }

    private WebResourceResponse serve(Uri uri) {
        String path = uri.getPath();
        if (path == null || path.length() == 0) {
            path = "/";
        }
        if (path.equals("/sw.js")) {
            // The files are already local; no service worker needs to cache them again.
            return notFound();
        }
        File root = OfflineToolbox.dir(this);
        String rootPath;
        try {
            rootPath = root.getCanonicalPath();
        } catch (IOException e) {
            return notFound();
        }
        String relative = path;
        while (relative.startsWith("/")) {
            relative = relative.substring(1);
        }
        try {
            File target = relative.length() == 0 ? new File(root, "index.html")
                    : new File(root, relative);
            String canonical = target.getCanonicalPath();
            if (!canonical.equals(rootPath)
                    && !canonical.startsWith(rootPath + File.separator)) {
                return notFound();
            }
            if (target.isDirectory()) {
                target = new File(target, "index.html");
            }
            if (!target.isFile()) {
                String name = target.getName();
                boolean routeLike = path.endsWith("/") || name.indexOf('.') < 0;
                if (!routeLike) {
                    return notFound();
                }
                target = new File(root, "index.html");
                if (!target.isFile()) {
                    return notFound();
                }
            }
            InputStream data = new FileInputStream(target);
            String mime = mimeOf(target.getName());
            String encoding = null;
            if (mime.startsWith("text/") || mime.equals("application/javascript")
                    || mime.equals("application/json") || mime.equals("image/svg+xml")) {
                encoding = "utf-8";
            }
            WebResourceResponse response = new WebResourceResponse(mime, encoding, data);
            Map<String, String> headers = new HashMap<String, String>();
            headers.put("Cache-Control", "no-cache");
            headers.put("Content-Length", String.valueOf(target.length()));
            response.setResponseHeaders(headers);
            return response;
        } catch (Throwable e) {
            return notFound();
        }
    }

    private WebResourceResponse notFound() {
        Map<String, String> headers = new HashMap<String, String>();
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", headers,
                new ByteArrayInputStream(new byte[0]));
    }

    private WebResourceResponse forbidden() {
        Map<String, String> headers = new HashMap<String, String>();
        return new WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", headers,
                new ByteArrayInputStream(new byte[0]));
    }

    private boolean localPage() {
        String url = pageUrl;
        return url != null && url.startsWith(HOME);
    }

    private boolean validToken(String token) {
        return localPage() && token != null && bridgeToken.length() > 0
                && bridgeToken.equals(token);
    }

    private boolean touchedRecently() {
        long touched = lastTouchAt;
        return touched > 0 && android.os.SystemClock.uptimeMillis() - touched <= 15000;
    }

    private static String mimeOf(String name) {
        String lower = name.toLowerCase(Locale.US);
        int dot = lower.lastIndexOf('.');
        String ext = dot >= 0 ? lower.substring(dot + 1) : "";
        if (ext.equals("html") || ext.equals("htm")) {
            return "text/html";
        }
        if (ext.equals("js") || ext.equals("mjs")) {
            return "application/javascript";
        }
        if (ext.equals("css")) {
            return "text/css";
        }
        if (ext.equals("json")) {
            return "application/json";
        }
        if (ext.equals("wasm")) {
            return "application/wasm";
        }
        if (ext.equals("svg")) {
            return "image/svg+xml";
        }
        if (ext.equals("png")) {
            return "image/png";
        }
        if (ext.equals("jpg") || ext.equals("jpeg")) {
            return "image/jpeg";
        }
        if (ext.equals("gif")) {
            return "image/gif";
        }
        if (ext.equals("webp")) {
            return "image/webp";
        }
        if (ext.equals("ico")) {
            return "image/x-icon";
        }
        if (ext.equals("woff2")) {
            return "font/woff2";
        }
        if (ext.equals("woff")) {
            return "font/woff";
        }
        if (ext.equals("ttf")) {
            return "font/ttf";
        }
        if (ext.equals("otf")) {
            return "font/otf";
        }
        if (ext.equals("eot")) {
            return "application/vnd.ms-fontobject";
        }
        if (ext.equals("pdf")) {
            return "application/pdf";
        }
        if (ext.equals("zip")) {
            return "application/zip";
        }
        if (ext.equals("gz")) {
            return "application/gzip";
        }
        if (ext.equals("txt") || ext.equals("csv")) {
            return "text/plain";
        }
        return "application/octet-stream";
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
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

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (pendingFileCallback != null) {
            pendingFileCallback.onReceiveValue(null);
            pendingFileCallback = null;
        }
        if (web != null) {
            web.stopLoading();
            web.setWebChromeClient(null);
            web.setWebViewClient(null);
            web.removeJavascriptInterface("EMTool");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** Streams a blob export from a tool into Downloads/EverythingMoe. */
    private final class Bridge {

        private OutputStream out;
        private Uri mediaUri;
        private File fileTarget;
        private String displayName = "";
        private String mime = "application/octet-stream";

        @JavascriptInterface
        public synchronized boolean beginSave(String name, String type, String token) {
            if (!validToken(token) || !touchedRecently()) {
                return false;
            }
            abortQuietly();
            displayName = safeName(name, type);
            mime = (type == null || type.length() == 0) ? "application/octet-stream" : type;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    Uri target = createMedia("Download/EverythingMoe");
                    if (target == null) {
                        target = createMedia(Environment.DIRECTORY_DOWNLOADS);
                    }
                    if (target == null) {
                        return false;
                    }
                    OutputStream stream = getContentResolver().openOutputStream(target);
                    if (stream == null) {
                        getContentResolver().delete(target, null, null);
                        return false;
                    }
                    mediaUri = target;
                    out = new BufferedOutputStream(stream, 65536);
                    return true;
                }
                File dir = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS), "EverythingMoe");
                if (!dir.exists() && !dir.mkdirs()) {
                    return false;
                }
                File target = uniqueFile(dir, displayName);
                fileTarget = target;
                displayName = target.getName();
                out = new BufferedOutputStream(new FileOutputStream(target), 65536);
                return true;
            } catch (Throwable e) {
                abortQuietly();
                return false;
            }
        }

        @JavascriptInterface
        public synchronized boolean writeSaveChunk(String base64, String token) {
            if (!validToken(token) || out == null) {
                return false;
            }
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                out.write(bytes);
                return true;
            } catch (Throwable e) {
                return false;
            }
        }

        @JavascriptInterface
        public synchronized String finishSave(String token) {
            if (!validToken(token) || out == null) {
                return "ERR:Nothing to save";
            }
            try {
                out.flush();
                out.close();
                out = null;
                if (mediaUri != null && Build.VERSION.SDK_INT >= 29) {
                    ContentValues done = new ContentValues();
                    done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    getContentResolver().update(mediaUri, done, null, null);
                    mediaUri = null;
                } else if (fileTarget != null) {
                    MediaScannerConnection.scanFile(getApplicationContext(),
                            new String[]{fileTarget.getAbsolutePath()}, null, null);
                    fileTarget = null;
                }
                final String saved = displayName;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(OfflineToolboxWebActivity.this,
                                "Saved to Downloads/EverythingMoe/" + saved,
                                Toast.LENGTH_LONG).show();
                    }
                });
                return saved;
            } catch (Throwable e) {
                abortQuietly();
                String message = e.getMessage();
                return "ERR:" + (message == null || message.length() == 0
                        ? "Could not write the file" : message);
            }
        }

        @JavascriptInterface
        public synchronized void abortSave(String token) {
            if (validToken(token)) {
                abortQuietly();
            }
        }

        @JavascriptInterface
        public void showError(final String message, String token) {
            if (!validToken(token)) {
                return;
            }
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    String text = message == null ? "" : message;
                    if (text.length() > 160) {
                        text = text.substring(0, 160) + "\u2026";
                    }
                    Toast.makeText(OfflineToolboxWebActivity.this,
                            "Could not save: " + text, Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public void copyText(String text, String token) {
            if (!validToken(token)) {
                return;
            }
            try {
                android.content.ClipboardManager clipboard =
                        (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Toolbox",
                            text == null ? "" : text));
                }
            } catch (Throwable ignored) {
            }
        }

        private Uri createMedia(String relativePath) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            try {
                return getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        values);
            } catch (Throwable e) {
                return null;
            }
        }

        private void abortQuietly() {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable ignored) {
                }
                out = null;
            }
            if (mediaUri != null) {
                try {
                    getContentResolver().delete(mediaUri, null, null);
                } catch (Throwable ignored) {
                }
                mediaUri = null;
            }
            if (fileTarget != null) {
                try {
                    fileTarget.delete();
                } catch (Throwable ignored) {
                }
                fileTarget = null;
            }
        }
    }

    private static String safeName(String name, String mime) {
        String clean = name == null ? "" : name;
        int slash = Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\'));
        if (slash >= 0) {
            clean = clean.substring(slash + 1);
        }
        StringBuilder safe = new StringBuilder();
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (c < 32 || c == '<' || c == '>' || c == ':' || c == '"' || c == '|'
                    || c == '?' || c == '*') {
                safe.append('_');
            } else {
                safe.append(c);
            }
        }
        clean = safe.toString().trim();
        while (clean.startsWith(".")) {
            clean = clean.substring(1);
        }
        if (clean.length() == 0) {
            clean = "download";
        }
        if (clean.length() > 120) {
            clean = clean.substring(0, 120);
        }
        if (clean.indexOf('.') < 0) {
            clean += extensionFor(mime);
        }
        return clean;
    }

    private static String extensionFor(String mime) {
        String type = mime == null ? "" : mime.toLowerCase(Locale.US);
        int semi = type.indexOf(';');
        if (semi >= 0) {
            type = type.substring(0, semi);
        }
        if (type.equals("image/png")) return ".png";
        if (type.equals("image/jpeg")) return ".jpg";
        if (type.equals("image/gif")) return ".gif";
        if (type.equals("image/webp")) return ".webp";
        if (type.equals("image/svg+xml")) return ".svg";
        if (type.equals("image/x-icon")) return ".ico";
        if (type.equals("application/pdf")) return ".pdf";
        if (type.equals("application/zip")) return ".zip";
        if (type.equals("application/json")) return ".json";
        if (type.equals("text/plain")) return ".txt";
        if (type.equals("text/csv")) return ".csv";
        if (type.equals("video/mp4")) return ".mp4";
        if (type.equals("video/webm")) return ".webm";
        if (type.equals("video/gif") || type.equals("image/gif")) return ".gif";
        if (type.equals("audio/mpeg")) return ".mp3";
        if (type.equals("audio/wav") || type.equals("audio/x-wav")) return ".wav";
        return "";
    }

    private static File uniqueFile(File dir, String name) {
        File target = new File(dir, name);
        if (!target.exists()) {
            return target;
        }
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 500; i++) {
            File next = new File(dir, stem + " (" + i + ")" + ext);
            if (!next.exists()) {
                return next;
            }
        }
        return new File(dir, System.currentTimeMillis() + "-" + name);
    }
}
