package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Google Password Manager, opened from Settings. The passwords are Google\u2019s, not
 * this app\u2019s: the screen is the real passwords.google.com page, drawing on the
 * Google session the browser already holds, so nothing is copied, stored or listed
 * by EverythingMoe. Without an account the screen is an empty state instead, because
 * there is nothing this app could truthfully show.
 */
public class GooglePasswordsActivity extends Activity {

    private static final String HOME = "https://passwords.google.com/";
    private static final int REQUEST_CONNECT = 7;

    /** The same browser greeting the connect screen uses, without the WebView marker. */
    private static final String UA = "Mozilla/5.0 (Linux; Android 13; K) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";

    private WebView web;
    private LinearLayout empty;
    private LinearLayout failure;
    private TextView loading;
    private TextView subtitle;
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));

        TextView back = Ui.label(this, "\u2715", 20f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, "Google Password Manager", 20f, Ui.TEXT, true));
        subtitle = Ui.label(this, subtitleText(), 11f, Ui.TEXT_DIM, false);
        subtitle.setPadding(0, Ui.dp(this, 2), 0, 0);
        titles.addView(subtitle);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (Profiles.googleConnected(this)) {
            TextView out = Ui.label(this, "Sign out", 13f, Ui.RED, true);
            out.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            out.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmSignOut();
                }
            });
            bar.addView(out);
        }
        root.addView(bar);

        FrameLayout body = new FrameLayout(this);
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        empty = emptyState();
        empty.setVisibility(Profiles.googleConnected(this) ? View.GONE : View.VISIBLE);
        body.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        failure = failureState();
        failure.setVisibility(View.GONE);
        body.addView(failure, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        web = new WebView(this);
        web.setBackgroundColor(Ui.BG);
        web.setVisibility(Profiles.googleConnected(this) ? View.VISIBLE : View.GONE);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUserAgentString(UA);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (loading != null) {
                    loading.setVisibility(View.GONE);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                    WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    showFailure();
                }
            }
        });
        body.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        loading = Ui.label(this, "Opening Google Password Manager\u2026", 12f, Ui.TEXT_DIM, false);
        loading.setGravity(Gravity.CENTER);
        loading.setVisibility(Profiles.googleConnected(this) ? View.VISIBLE : View.GONE);
        body.addView(loading, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        setContentView(root);
        SystemBars.install(this, root);
        if (Profiles.googleConnected(this)) {
            web.loadUrl(HOME);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        if (web != null && Profiles.googleConnected(this) && web.getUrl() == null) {
            web.loadUrl(HOME);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CONNECT && resultCode == RESULT_OK) {
            recreate();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.getVisibility() == View.VISIBLE && web.canGoBack()) {
            web.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
        }
        super.onDestroy();
    }

    private String subtitleText() {
        return Profiles.googleConnected(this)
                ? Profiles.googleEmail(this)
                : "Not connected";
    }

    /** Signed out: no list, because the passwords are not this app\u2019s to read. */
    private LinearLayout emptyState() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(this, 32), Ui.dp(this, 24), Ui.dp(this, 32), Ui.dp(this, 24));

        Key key = new Key(this);
        box.addView(key, new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));

        TextView title = Ui.label(this, "No passwords here", 22f, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Ui.dp(this, 18), 0, 0);
        box.addView(title);

        TextView body = Ui.label(this, "Saved passwords belong to the Google Account. "
                + "Connect an account and Google itself will show them here, straight "
                + "from your account \u2014 this app never copies or stores a password.",
                12f, Ui.TEXT_DIM, false);
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(Ui.dp(this, 3), 1f);
        body.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 20));
        box.addView(body);

        TextView connect = Ui.label(this, "Connect Google account", 14f, Ui.ON_ACCENT, true);
        connect.setGravity(Gravity.CENTER);
        connect.setPadding(Ui.dp(this, 22), Ui.dp(this, 12), Ui.dp(this, 22), Ui.dp(this, 12));
        connect.setBackground(Ui.rounded(this, Ui.ACCENT, 0, 14f));
        connect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(GooglePasswordsActivity.this,
                        GoogleConnectActivity.class), REQUEST_CONNECT);
            }
        });
        box.addView(connect);
        return box;
    }

    private LinearLayout failureState() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(this, 32), Ui.dp(this, 24), Ui.dp(this, 32), Ui.dp(this, 24));

        TextView title = Ui.label(this, "Google did not open", 20f, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView body = Ui.label(this, "The page did not load here. It can still be opened "
                + "in Chrome, where Google Password Manager lives as well.", 12f, Ui.TEXT_DIM,
                false);
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(Ui.dp(this, 3), 1f);
        body.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 18));
        box.addView(body);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        TextView retry = Ui.label(this, "Try again", 13f, Ui.TEXT, true);
        retry.setGravity(Gravity.CENTER);
        retry.setPadding(Ui.dp(this, 18), Ui.dp(this, 11), Ui.dp(this, 18), Ui.dp(this, 11));
        retry.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                failure.setVisibility(View.GONE);
                web.setVisibility(View.VISIBLE);
                loading.setVisibility(View.VISIBLE);
                web.loadUrl(HOME);
            }
        });
        actions.addView(retry);

        TextView chrome = Ui.label(this, "Open in Chrome", 13f, Ui.ON_ACCENT, true);
        chrome.setGravity(Gravity.CENTER);
        chrome.setPadding(Ui.dp(this, 18), Ui.dp(this, 11), Ui.dp(this, 18), Ui.dp(this, 11));
        chrome.setBackground(Ui.rounded(this, Ui.ACCENT, 0, 12f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 10);
        chrome.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(HOME)));
            }
        });
        actions.addView(chrome, lp);
        box.addView(actions);
        return box;
    }

    private void showFailure() {
        if (web == null) {
            return;
        }
        web.setVisibility(View.GONE);
        if (loading != null) {
            loading.setVisibility(View.GONE);
        }
        failure.setVisibility(View.VISIBLE);
    }

    /** The account goes; the phone profile and the local favourites stay. */
    private void confirmSignOut() {
        Pop.of(this)
                .heading("Sign out of Google")
                .body("The Google session inside this app is cleared and the account is "
                        + "removed from the profile. Saved passwords stay in the Google "
                        + "Account, and this app keeps nothing of them.")
                .action("Sign out", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        GoogleSession.signOut(GooglePasswordsActivity.this);
                        Profiles.disconnectGoogle(GooglePasswordsActivity.this, false);
                        Toast.makeText(GooglePasswordsActivity.this, "Signed out of Google",
                                Toast.LENGTH_SHORT).show();
                        recreate();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    /** A key, drawn the way the category marks are: two strokes and a ring. */
    private static final class Key extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Key(Activity context) {
            super(context);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.dp(context, 2.4f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(Ui.ACCENT);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float s = Math.min(w, h);
            float left = (w - s) / 2f;
            float top = (h - s) / 2f;
            float r = s * 0.17f;
            float cx = left + s * 0.28f;
            float cy = top + s * 0.46f;
            canvas.drawCircle(cx, cy, r, paint);
            canvas.drawLine(cx + r, cy, left + s * 0.86f, cy, paint);
            canvas.drawLine(left + s * 0.70f, cy, left + s * 0.70f, cy + s * 0.16f, paint);
            canvas.drawLine(left + s * 0.82f, cy, left + s * 0.82f, cy + s * 0.11f, paint);
        }
    }
}