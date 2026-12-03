package com.everythingmoe.app;

import android.content.Context;
import android.webkit.CookieManager;

import java.util.LinkedHashSet;
import java.util.Set;

/** The Google session the app's own browser holds, kept out of the profile it fills in. */
final class GoogleSession {

    private static final String[] HOSTS = {
            "https://www.google.com",
            "https://accounts.google.com",
            "https://myaccount.google.com",
            "https://www.youtube.com"
    };

    private static final String[] DOMAINS = {".google.com", ".youtube.com"};

    private GoogleSession() {
    }

    /**
     * Signs the browser out of Google by expiring every Google cookie the WebView holds.
     * The cookies of every other site are left where they are, and nothing about the
     * account on the phone itself is touched.
     */
    static void signOut(Context context) {
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        Set<String> names = new LinkedHashSet<String>();
        for (String host : HOSTS) {
            String all = cookies.getCookie(host);
            if (all == null) {
                continue;
            }
            for (String part : all.split(";")) {
                int end = part.indexOf('=');
                if (end > 0) {
                    names.add(part.substring(0, end).trim());
                }
            }
        }
        for (String name : names) {
            if (name.length() == 0) {
                continue;
            }
            for (String domain : DOMAINS) {
                cookies.setCookie("https://www.google.com", name
                        + "=; Max-Age=0; Path=/; Secure; Domain=" + domain);
            }
        }
        cookies.flush();
    }
}
