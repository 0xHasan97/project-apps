package com.everythingmoe.app;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Signing in to Google in a page of its own and reading the name and picture the
 * account already carries, so nothing is typed twice. The session is the app's own,
 * the one YouTube and the rest of the browser already use: an account signed in
 * here connects at once, and one that is not signed in is asked to.
 */
public class GoogleConnectActivity extends Activity {

    private static final String START = "https://myaccount.google.com/";
    private static final String PICK = "https://accounts.google.com/";

    /**
     * Google asks for a browser, and the "wv" marker is what says WebView. The page
     * is the app's own window, so it is handed the greeting it asks for.
     */
    private static final String UA = "Mozilla/5.0 (Linux; Android 13; K) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";

    /**
     * Finds the account the page is showing: the Google bar's own button, which
     * carries the name and the address in one label, and the mark beside it.
     */
    private static final String READ_JS = "(function(){"
            + "function pick(sel){var e=document.querySelector(sel);return e;}"
            + "var btn=pick('[aria-label^=\"Google Account:\"]')"
            + "||pick('[aria-label*=\"Google Account:\"]')"
            + "||pick('a[href*=\"SignOutOptions\"]');"
            + "if(!btn){var img=pick('header img[src*=\"googleusercontent\"]')"
            + "||pick('#gb img[src*=\"googleusercontent\"]');"
            + "if(!img)return null;"
            + "var bar=img.closest?img.closest('a,div[role=button]'):null;"
            + "btn=bar||img;}"
            + "var label=btn.getAttribute('aria-label')||btn.textContent||'';"
            + "var name='',email='';"
            + "var m=label.match(/^Google Account:\\s*(.*?)\\s*\\((.*)\\)\\s*$/);"
            + "if(!m){m=label.match(/^Google Account:\\s*(.*),\\s*(\\S+@\\S+)\\s*$/);}"
            + "if(m){name=m[1];email=m[2];}"
            + "var img2=(btn.querySelector&&btn.querySelector('img'))"
            + "||pick('header img[src*=\"googleusercontent\"]');"
            + "var pic=img2?(img2.src||''):'';"
            + "if(!email&&!name)return null;"
            + "return {n:name,e:email,p:pic};"
            + "})()";

    private WebView web;
    private TextView status;
    private LinearLayout confirmCard;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean reading;
    private boolean finished;
    private int tries;

    private String foundName = "";
    private String foundEmail = "";
    private String foundPicture = "";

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
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, "Connect Google", 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "The account you pick becomes the profile", 11f,
                Ui.TEXT_DIM, false));
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView switchAccount = Ui.label(this, "Switch", 13f, Ui.TEXT_DIM, true);
        switchAccount.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        switchAccount.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                reset();
                web.loadUrl(PICK);
            }
        });
        bar.addView(switchAccount);
        root.addView(bar);

        web = new WebView(this);
        web.setBackgroundColor(Ui.BG);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString(UA);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                look();
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        status = Ui.label(this, "Signing in above is all it takes: the account you pick "
                + "becomes the profile", 12f, Ui.TEXT_DIM, false);
        status.setLineSpacing(Ui.dp(this, 2), 1f);
        foot.addView(status);

        confirmCard = new LinearLayout(this);
        confirmCard.setOrientation(LinearLayout.VERTICAL);
        confirmCard.setVisibility(View.GONE);
        foot.addView(confirmCard);

        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 12));
        root.addView(foot, footLp);

        setContentView(root);
        SystemBars.install(this, root);
        web.loadUrl(START);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        look();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (web != null) {
            web.destroy();
        }
        super.onDestroy();
    }

    private void reset() {
        tries = 0;
        foundName = "";
        foundEmail = "";
        foundPicture = "";
        if (confirmCard != null) {
            confirmCard.setVisibility(View.GONE);
            confirmCard.removeAllViews();
        }
        if (status != null) {
            status.setText("Signing in above is all it takes: the account you pick "
                    + "becomes the profile");
        }
    }

    /** Asks the page for the account; while there is none, it asks again a moment later. */
    private void look() {
        if (finished || reading || web == null || confirmCard.getVisibility() == View.VISIBLE) {
            return;
        }
        reading = true;
        web.evaluateJavascript(READ_JS, new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                reading = false;
                if (finished) {
                    return;
                }
                String text = value == null ? "" : value.trim();
                if (!text.startsWith("{")) {
                    if (++tries > 30) {
                        return;
                    }
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            look();
                        }
                    }, 1500);
                    return;
                }
                try {
                    JSONObject account = new JSONObject(text);
                    foundName = account.optString("n");
                    foundEmail = account.optString("e");
                    foundPicture = account.optString("p");
                    if (foundEmail.length() == 0 && foundName.length() == 0) {
                        tryAgain();
                        return;
                    }
                    showAccount();
                } catch (Exception ignored) {
                    tryAgain();
                }
            }
        });
    }

    private void tryAgain() {
        if (finished) {
            return;
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                look();
            }
        }, 1500);
    }

    /** The account found on the page, shown before anything is changed. */
    private void showAccount() {
        confirmCard.removeAllViews();
        confirmCard.setVisibility(View.VISIBLE);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, 0);

        final android.widget.ImageView photo = new android.widget.ImageView(this);
        int size = Ui.dp(this, 40);
        photo.setImageBitmap(Profiles.avatar(this, size));
        row.addView(photo, new LinearLayout.LayoutParams(size, size));
        showPicture(foundPicture, photo, size);

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView name = Ui.label(this, foundName.length() == 0 ? "Google account" : foundName,
                14f, Ui.TEXT, true);
        names.addView(name);
        TextView email = Ui.label(this, foundEmail, 11f, Ui.TEXT_DIM, false);
        email.setPadding(0, Ui.dp(this, 2), 0, 0);
        names.addView(email);
        row.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        confirmCard.addView(row);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, Ui.dp(this, 12), 0, 0);

        TextView use = Ui.label(this, "Use this account", 13f, Ui.ACCENT, true);
        use.setGravity(Gravity.CENTER);
        use.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
        use.setBackground(Ui.rounded(this, Ui.withAlpha(Ui.ACCENT, 0.14f),
                Ui.withAlpha(Ui.ACCENT, 0.45f), 12f));
        use.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                connect();
            }
        });
        buttons.addView(use, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView other = Ui.label(this, "Another", 13f, Ui.TEXT_DIM, true);
        other.setGravity(Gravity.CENTER);
        other.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
        other.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        LinearLayout.LayoutParams otherLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        otherLp.leftMargin = Ui.dp(this, 9);
        other.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                reset();
                web.loadUrl(PICK);
            }
        });
        buttons.addView(other, otherLp);
        confirmCard.addView(buttons);

        status.setText("This account is signed in above");
    }


    /** The account picture, so the sheet shows the face that is about to be saved. */
    private void showPicture(final String address, final android.widget.ImageView view,
            final int size) {
        if (address == null || address.length() == 0) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(GooglePhoto.large(address)).openConnection();
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(10000);
                    connection.setRequestProperty("User-Agent", UA);
                    InputStream in = connection.getInputStream();
                    final Bitmap bitmap = BitmapFactory.decodeStream(in);
                    in.close();
                    if (bitmap == null) {
                        return;
                    }
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            view.setImageBitmap(Profiles.round(bitmap, size));
                        }
                    });
                } catch (Exception ignored) {
                    // No picture at that address: the current avatar stays.
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
            }
        }).start();
    }

    private void connect() {
        if (finished) {
            return;
        }
        finished = true;
        Profiles.connectGoogle(this, foundName, foundEmail, foundPicture);
        Toast.makeText(this, "Google account connected", Toast.LENGTH_SHORT).show();
        if (foundPicture.length() == 0) {
            Profiles.photoReady(this);
        } else if (!Profiles.customPhoto(this)) {
            savePicture(foundPicture);
        }
        setResult(RESULT_OK);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }, 550);
    }

    /** The picture is fetched once, on a thread of its own, and kept on the disk. */
    private void savePicture(final String address) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection connection = null;
                try {
                    URL url = new URL(GooglePhoto.large(address));
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(12000);
                    connection.setRequestProperty("User-Agent", UA);
                    connection.connect();
                    if (connection.getResponseCode() / 100 != 2) {
                        return;
                    }
                    InputStream in = connection.getInputStream();
                    Bitmap bitmap = BitmapFactory.decodeStream(in);
                    in.close();
                    if (bitmap != null) {
                        Profiles.saveAccountPhoto(GoogleConnectActivity.this, bitmap);
                    }
                } catch (Exception ignored) {
                    // A picture that will not load leaves the anonymous avatar in place.
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
            }
        }).start();
    }
}
