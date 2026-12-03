package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Google's own OAuth for this app: authorization code with PKCE, an Android client ID,
 * and only the drive.appdata scope. The browser asks the account holder once; the app
 * never sees a Google password and never reads the browser's cookies.
 */
final class DriveAuth {

    static final String CLIENT =
            "894530285746-0ckqdh2fq63q9hamlhr4207qvcoosl7e.apps.googleusercontent.com";
    private static final String PART =
            "894530285746-0ckqdh2fq63q9hamlhr4207qvcoosl7e";
    static final String SCHEME = "com.googleusercontent.apps." + PART;
    static final String REDIRECT = SCHEME + ":/oauth2redirect";
    static final String PREFS = "driveAuth";

    private static final String AUTH = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN = "https://oauth2.googleapis.com/token";
    private static final String TAG = "EverythingMoeDrive";
    private static final String SCOPE = "https://www.googleapis.com/auth/drive.appdata";

    private DriveAuth() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean connected(Context context) {
        String refresh = prefs(context).getString("refresh", "");
        if (refresh.length() == 0) {
            return false;
        }
        try {
            boolean open = SecretBox.open(refresh).length() > 0;
            return open;
        } catch (Exception e) {
            return false;
        }
    }

    /** Starts the consent flow and returns the URL to open in the browser. */
    static String begin(Context context) throws Exception {
        String verifier = prefs(context).getString("pendingVerifier", "");
        String state = prefs(context).getString("pendingState", "");
        long started = prefs(context).getLong("pendingAt", 0L);
        if (verifier.length() == 0 || state.length() == 0
                || System.currentTimeMillis() - started > 600000L) {
            byte[] random = new byte[48];
            new SecureRandom().nextBytes(random);
            verifier = Base64.encodeToString(random,
                    Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            byte[] stateBytes = new byte[24];
            new SecureRandom().nextBytes(stateBytes);
            state = Base64.encodeToString(stateBytes,
                    Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            prefs(context).edit()
                    .putString("pendingVerifier", verifier)
                    .putString("pendingState", state)
                    .putLong("pendingAt", System.currentTimeMillis())
                    .apply();
        }
        String challenge = Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("UTF-8")),
                Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
        return AUTH
                + "?client_id=" + enc(CLIENT)
                + "&redirect_uri=" + enc(REDIRECT)
                + "&response_type=code"
                + "&scope=" + enc(SCOPE)
                + "&code_challenge=" + enc(challenge)
                + "&code_challenge_method=S256"
                + "&access_type=offline"
                + "&prompt=consent"
                + "&state=" + enc(state);
    }

    static String pendingState(Context context) {
        return prefs(context).getString("pendingState", "");
    }

    static void clearPending(Context context) {
        prefs(context).edit().remove("pendingVerifier").remove("pendingState")
                .remove("pendingAt").apply();
    }

    /** Exchanges the code the browser handed back; call from a background thread. */
    static void exchange(Context context, String code) throws Exception {
        String verifier = prefs(context).getString("pendingVerifier", "");
        if (verifier.length() == 0) {
            throw new Exception("Start the connection again");
        }
        String body = "grant_type=authorization_code"
                + "&code=" + enc(code)
                + "&client_id=" + enc(CLIENT)
                + "&redirect_uri=" + enc(REDIRECT)
                + "&code_verifier=" + enc(verifier);
        JSONObject answer = post(body);
        store(context, answer, null);
        clearPending(context);
    }

    /** A valid access token, refreshed if it is about to expire or force is set. */
    static String token(Context context, boolean force) throws Exception {
        long expires = prefs(context).getLong("expires", 0L);
        if (!force && expires > System.currentTimeMillis() + 60000L) {
            String stored = prefs(context).getString("access", "");
            if (stored.length() > 0) {
                try {
                    String access = SecretBox.open(stored);
                    if (access.length() > 0) {
                        return access;
                    }
                } catch (Exception ignored) {
                }
            }
        }
        String storedRefresh = prefs(context).getString("refresh", "");
        if (storedRefresh.length() == 0) {
            throw new Exception("Connect Google Drive again");
        }
        String refresh = SecretBox.open(storedRefresh);
        String body = "grant_type=refresh_token"
                + "&refresh_token=" + enc(refresh)
                + "&client_id=" + enc(CLIENT);
        JSONObject answer = post(body);
        store(context, answer, refresh);
        return answer.getString("access_token");
    }

    private static void store(Context context, JSONObject answer, String keepRefresh)
            throws Exception {
        String access = answer.optString("access_token", "");
        if (access.length() == 0) {
            throw new Exception("Google did not return a token");
        }
        String refresh = answer.optString("refresh_token", "");
        if (refresh.length() == 0) {
            refresh = keepRefresh == null ? "" : keepRefresh;
        }
        long seconds = answer.optLong("expires_in", 3600L);
        SharedPreferences.Editor editor = prefs(context).edit()
                .putString("access", SecretBox.seal(access))
                .putLong("expires", System.currentTimeMillis() + seconds * 1000L);
        if (refresh.length() > 0) {
            editor.putString("refresh", SecretBox.seal(refresh));
        }
        editor.apply();
    }

    static void disconnect(Context context) {
        prefs(context).edit().clear().apply();
    }

    /** A bad access token: drop it, the next call refreshes from the refresh token. */
    static void forgetAccess(Context context) {
        prefs(context).edit().remove("access").putLong("expires", 0L).apply();
    }

    private static JSONObject post(String body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(TOKEN).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(20000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        byte[] bytes = body.getBytes("UTF-8");
        connection.setFixedLengthStreamingMode(bytes.length);
        OutputStream out = connection.getOutputStream();
        out.write(bytes);
        out.close();
        int status = connection.getResponseCode();
        InputStream in = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
        String text = read(in);
        connection.disconnect();
        JSONObject answer = new JSONObject(text);
        if (status >= 400 || answer.has("error")) {
            String message = answer.optString("error_description",
                    answer.optString("error", "Google refused the connection"));
            throw new Exception(message);
        }
        return answer;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = in.read(buffer)) > 0) {
            out.write(buffer, 0, count);
        }
        in.close();
        return new String(out.toByteArray(), "UTF-8");
    }

    private static String enc(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8");
    }

    static Uri redirectUri() {
        return Uri.parse(REDIRECT);
    }
}
