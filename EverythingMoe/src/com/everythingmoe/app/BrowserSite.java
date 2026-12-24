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

final class BrowserSite {

    private final BrowserActivity outer;

    BrowserSite(BrowserActivity outer) {
        this.outer = outer;
    }

    /**
     * A site cannot push the visit into another outer.app. Links built for an installed outer.app
     * are turned into the page they stand for and loaded here; a link with no page
     * behind it is dropped. Only the dialer, mail and map apps are still opened,
     * because those are not copies of a website.
     */
    boolean handleScheme(Uri uri) {
        if (outer.isHttp(uri)) {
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
            if (Downloads.startMagnet(outer, uri.toString())) {
                Toast.makeText(outer, "Torrent added to Download manager",
                        Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        if (scheme.equals("tel") || scheme.equals("mailto") || scheme.equals("sms")
                || scheme.equals("geo")) {
            try {
                outer.startActivity(new Intent(Intent.ACTION_VIEW, uri));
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
    boolean onSameSite(String url) {
        Uri here = Uri.parse(outer.web.getUrl() == null ? "" : outer.web.getUrl());
        Uri there = Uri.parse(url);
        String a = here.getHost() == null ? "" : here.getHost().replaceFirst("^www\\.", "");
        String b = there.getHost() == null ? "" : there.getHost().replaceFirst("^www\\.", "");
        return !a.isEmpty() && a.equals(b);
    }

    /** Reads the web address an intent:// link was built from, when it carries one. */
    String intentWebAddress(Uri uri) {
        try {
            Intent intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME);
            Uri data = intent.getData();
            if (data != null && outer.isHttp(data) && !isStore(data)) {
                return data.toString();
            }
            String fallback = intent.getStringExtra("browser_fallback_url");
            if (fallback != null) {
                Uri parsed = Uri.parse(fallback);
                if (outer.isHttp(parsed) && !isStore(parsed)) {
                    return parsed.toString();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** An app store page is not the site the link was on, so it is never opened. */
    boolean isStore(Uri uri) {
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
        return host.equals("play.google.com") || host.endsWith("apps.apple.com")
                || host.endsWith("itunes.apple.com");
    }

    /** The page that stands in for an app's own scheme. */
    String webAddressFor(String scheme) {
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
    void askForAddress() {
        String copied = clipboard();
        Menus.prompt(outer, "Open address", "https://",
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

    String clipboard() {
        try {
            ClipboardManager manager = (ClipboardManager) outer.getSystemService(Context.CLIPBOARD_SERVICE);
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

    void loadInApp(String url) {
        outer.hideError();
        applyUserAgent(url);
        outer.web.loadUrl(url);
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
        return token != null && outer.bridgeToken.length() > 0 && outer.bridgeToken.equals(token);
    }

    boolean trustedForDownload() {
        String url = outer.pageUrl;
        return httpUrl(url) && ((XGate.matches(url))
                || (Extras.scriptsEnabled(outer) && Userscripts.hasScriptFor(outer, url)));
    }

    String currentUrl() {
        String url = outer.web.getUrl();
        return url == null ? outer.startUrl : url;
    }

    /** The scripts that match this page, each switched on or off for this site alone. */
    void showSiteUserscripts() {
        final String url = currentUrl();
        final String host = Userscripts.hostOf(url);
        final List<Userscripts.Script> scripts = new ArrayList<Userscripts.Script>();
        for (Userscripts.Script script : Userscripts.load(outer)) {
            if (Userscripts.matches(script, url)) {
                scripts.add(script);
            }
        }
        if (host.length() == 0 || scripts.isEmpty()) {
            Toast.makeText(outer, "No userscripts match this site", Toast.LENGTH_SHORT).show();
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
        Menus.sheet(outer, "Userscripts on " + host, labels, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                Userscripts.Script script = scripts.get(which);
                if (!script.enabled) {
                    List<Userscripts.Script> all = Userscripts.load(outer);
                    for (Userscripts.Script item : all) {
                        if (item.id.equals(script.id)) {
                            item.enabled = true;
                        }
                    }
                    Userscripts.store(outer, all);
                    Userscripts.setOffOnSite(outer, script.id, host, false);
                    Toast.makeText(outer, script.name + " turned on",
                            Toast.LENGTH_SHORT).show();
                } else if (Userscripts.offOnSite(script, url)) {
                    Userscripts.setOffOnSite(outer, script.id, host, false);
                    Toast.makeText(outer, script.name + " turned on here",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Userscripts.setOffOnSite(outer, script.id, host, true);
                    Toast.makeText(outer,
                            script.name + " turned off on this site", Toast.LENGTH_SHORT).show();
                }
                Extras.bumpVersion(outer);
                outer.web.reload();
            }
        });
    }

    void sharePage() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, currentUrl());
        outer.startActivity(Intent.createChooser(send, "Share page"));
    }

    void copyLink() {
        ClipboardManager clipboard = (ClipboardManager) outer.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("url", currentUrl()));
        Toast.makeText(outer, "Link copied", Toast.LENGTH_SHORT).show();
    }

    void openExternally() {
        try {
            outer.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl())));
        } catch (Exception e) {
            Toast.makeText(outer, "No browser available", Toast.LENGTH_SHORT).show();
        }
    }

    void toggleFullScreenBar() {
        boolean value = !Extras.fullScreenBar(outer);
        Extras.setFullScreenBar(outer, value);
        outer.syncGlass();
        Toast.makeText(outer, value ? "Status bar is fully transparent"
                : "Frosted status bar", Toast.LENGTH_SHORT).show();
    }

    boolean needsWhatsAppUa(String url) {
        if (url == null || url.length() == 0) {
            return false;
        }
        String host = Uri.parse(url).getHost();
        return host != null && host.equalsIgnoreCase("web.whatsapp.com");
    }

    boolean needsMessengerUa(String url) {
        if (url == null || url.length() == 0) {
            return false;
        }
        String host = Uri.parse(url).getHost();
        return host != null && (host.equalsIgnoreCase("messenger.com")
                || host.equalsIgnoreCase("www.messenger.com"));
    }

    /** WhatsApp Web and Messenger both refuse or deface a phone visit, so they get the desktop one. */
    boolean needsDesktopUa(String url) {
        return needsWhatsAppUa(url) || needsMessengerUa(url);
    }

    void applyUserAgent(String url) {
        if (outer.web == null) {
            return;
        }
        boolean desktop = outer.desktopMode || needsDesktopUa(url);
        String ua = desktop ? BrowserActivity.DESKTOP_UA : outer.mobileUa;
        WebSettings settings = outer.web.getSettings();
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

    void toggleDesktop() {
        outer.desktopMode = !outer.desktopMode;
        outer.web.getSettings().setUserAgentString(outer.desktopMode || needsDesktopUa(currentUrl())
                ? BrowserActivity.DESKTOP_UA : outer.mobileUa);
        outer.web.reload();
        Toast.makeText(outer, outer.desktopMode ? "Desktop site" : "Mobile site", Toast.LENGTH_SHORT).show();
    }

    void clearBrowsingData() {
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
        outer.web.clearCache(true);
        outer.web.clearHistory();
        outer.web.clearFormData();
        Toast.makeText(outer, "Cookies and cache cleared", Toast.LENGTH_SHORT).show();
        outer.web.reload();
    }

    void showAbout() {
        try {
            String version = outer.getPackageManager().getPackageInfo(outer.getPackageName(), 0).versionName;
            String message = "Version " + version
                    + "\n\nDirectory: " + Catalog.totalSites(outer, Extras.nsfwEnabled(outer))
                    + " sites in " + Catalog.sections(outer, Extras.nsfwEnabled(outer)).size()
                    + " categories."
                    + "\n\nEach site runs in the app with its own JavaScript,"
                    + " so players, search and menus behave as in a browser."
                    + "\n\nNavigation: " + SystemBars.navigationModeLabel(outer) + ".";
            Pop.of(outer)
                    .heading(Brand.appName(outer))
                    .body(message)
                    .action("Close", Ui.ACCENT, null)
                    .show();
        } catch (Exception e) {
            Toast.makeText(outer, Brand.appName(outer), Toast.LENGTH_SHORT).show();
        }
    }

}