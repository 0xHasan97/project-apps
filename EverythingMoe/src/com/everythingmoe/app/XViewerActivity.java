package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * A logged-out reader for X profiles. X refuses age-restricted profiles before it
 * sends any posts, so the browser hands those pages here. Profile data and recent
 * media come from the public FxEmbed API and are drawn by the bundled page; the
 * X app sheet and the login wall never appear.
 */
public class XViewerActivity extends Activity {

    static final String EXTRA_HANDLE = "x_handle";
    static final String EXTRA_NAME = "name";

    private WebView web;
    private String handle = "";
    private boolean backPending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handle = clean(getIntent().getStringExtra(EXTRA_HANDLE));
        if (handle.length() == 0) {
            finish();
            return;
        }

        Themes.apply(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 6), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));

        TextView back = Ui.label(this, "\u2190", 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 11), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 2));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        String name = getIntent().getStringExtra(EXTRA_NAME);
        if (TextUtils.isEmpty(name)) name = "X reader";
        TextView title = Ui.label(this, name, 15f, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(title);
        titles.addView(Ui.label(this, "@" + handle, 10.5f, Ui.TEXT_DIM, false));
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView refresh = Ui.label(this, "Refresh", 12f, Ui.RED, true);
        refresh.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (web != null) web.reload();
            }
        });
        bar.addView(refresh);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View line = new View(this);
        line.setBackgroundColor(Ui.STROKE);
        root.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1))));

        web = new WebView(this);
        web.setBackgroundColor(Ui.BG);
        configure(web);
        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    new OnBackInvokedCallback() {
                        @Override
                        public void onBackInvoked() {
                            handleBack();
                        }
                    });
        }

        String html = readAsset("xviewer.html");
        html = html.replace("__BG__", hex(Ui.BG))
                .replace("__SURFACE__", hex(Ui.SURFACE))
                .replace("__SURFACE_ALT__", hex(Ui.SURFACE_ALT))
                .replace("__LINE__", hex(Ui.STROKE))
                .replace("__TEXT__", hex(Ui.TEXT))
                .replace("__DIM__", hex(Ui.TEXT_DIM))
                .replace("__ACCENT__", hex(Ui.ACCENT))
                .replace("__RED__", hex(Ui.RED))
                .replace("__RED_STROKE__", hex(Ui.RED_STROKE))
                .replace("__HANDLE_TEXT__", handle)
                .replace("__HANDLE__", JSONObject.quote(handle));
        web.loadDataWithBaseURL("https://xviewer.local/", html, "text/html", "utf-8", null);
    }

    private void configure(WebView view) {
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setUserAgentString(settings.getUserAgentString()
                .replace("; wv", "").replace(" Version/4.0", ""));

        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                return open(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return open(Uri.parse(url));
            }
        });
        view.setWebChromeClient(new WebChromeClient());
    }

    /** X opens in the browser so the login wall cannot bounce back into this reader. */
    private boolean open(Uri uri) {
        if (uri == null) return true;
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
        if (!(scheme.equals("http") || scheme.equals("https"))) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (Exception e) {
                Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        if (host.equals("x.com") || host.endsWith(".x.com")
                || host.equals("twitter.com") || host.endsWith(".twitter.com")) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (Exception e) {
                Toast.makeText(this, "No browser is available", Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        Intent browser = new Intent(this, BrowserActivity.class);
        browser.putExtra(BrowserActivity.EXTRA_URL, uri.toString());
        browser.putExtra(BrowserActivity.EXTRA_NAME, uri.getHost());
        startActivity(browser);
        return true;
    }

    private String readAsset(String name) {
        StringBuilder out = new StringBuilder();
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(
                    getAssets().open(name), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) out.append(line).append('\n');
        } catch (Exception e) {
            return "<html><body style='background:#0a0e13;color:#e8edf2;font-family:sans-serif;"
                    + "padding:32px'>The reader page is missing from this build.</body></html>";
        } finally {
            if (reader != null) {
                try { reader.close(); } catch (Exception ignored) {
                }
            }
        }
        return out.toString();
    }

    private static String clean(String raw) {
        if (raw == null) return "";
        String value = raw.trim();
        if (value.startsWith("@")) value = value.substring(1);
        int cut = value.indexOf('?');
        if (cut >= 0) value = value.substring(0, cut);
        cut = value.indexOf('#');
        if (cut >= 0) value = value.substring(0, cut);
        if (!value.matches("[A-Za-z0-9_]{1,20}")) return "";
        return value;
    }

    private static String hex(int color) {
        return String.format("#%06X", 0xFFFFFF & color);
    }

    @Override
    public void onBackPressed() {
        handleBack();
    }

    /** Back closes an open lightbox first; a second press leaves the reader. */
    private void handleBack() {
        if (backPending) return;
        if (web == null) {
            finish();
            return;
        }
        backPending = true;
        web.evaluateJavascript(
                "(function(){var l=document.getElementById('lightbox');"
                        + "if(l&&l.className===''){emClose();return 'closed';}"
                        + "return 'open';})()",
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        backPending = false;
                        if (!"\"closed\"".equals(value)) finish();
                    }
                });
    }

    @Override
    protected void onPause() {
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.loadUrl("about:blank");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}