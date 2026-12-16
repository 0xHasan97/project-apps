package com.everythingmoe.app;

import android.content.Context;
import android.content.Intent;
import android.net.VpnService;

import com.wireguard.android.backend.BackendException;
import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;
import com.wireguard.crypto.KeyPair;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Full-tunnel Cloudflare WARP VPN for EverythingMoe only.
 *
 * The WireGuard config includes only this app's package name, so every site opened in
 * the app (browser, downloads, thumbnails, updates) uses WARP while other apps stay on
 * the phone's normal connection. This is a real IP tunnel, unlike the DNS-only mode in
 * DnsVpnService, so it also reaches sites whose addresses are blocked on the local ISP.
 */
final class WarpVpn {

    private static final String API = "https://api.cloudflareclient.com/v0a2158/reg";
    private static final String CF_VERSION = "a-6.10-2158";
    private static final String TUNNEL_NAME = "EverythingMoe";

    private static final Object LOCK = new Object();
    private static final Object BACKEND_LOCK = new Object();

    private static volatile boolean running;
    private static volatile boolean starting;
    private static volatile boolean stopping;
    private static volatile boolean stopRequested;
    private static volatile String lastError;
    private static volatile boolean startAfterStop;
    private static volatile GoBackend backend;
    private static volatile Tunnel tunnel;
    private static volatile Thread worker;

    private WarpVpn() {
    }

    static boolean supported() {
        return true;
    }

    static boolean isEnabled(Context context) {
        return Extras.warpEnabled(context);
    }

    static boolean isRunning() {
        return running;
    }

    static boolean isStarting() {
        return starting;
    }

    static boolean isActive() {
        return running || starting || stopping;
    }

    static String error() {
        return lastError;
    }

    static void clearError() {
        lastError = null;
    }

    /** One line for Settings and the DNS/WARP screen. */
    static String summary(Context context) {
        String err = lastError;
        if (!Extras.warpEnabled(context) && (err == null || err.isEmpty())) {
            return "Off \u00b7 using the normal connection";
        }
        if (!Extras.warpEnabled(context) && err != null && !err.isEmpty()) {
            return "Off \u00b7 " + err;
        }
        if (stopping) {
            return "Turning off\u2026";
        }
        if (running) {
            return "On \u00b7 Cloudflare WARP \u00b7 all sites, this app only";
        }
        if (starting) {
            return "Starting \u00b7 connecting to Cloudflare WARP\u2026";
        }
        if (err != null && !err.isEmpty()) {
            return "Off \u00b7 " + err;
        }
        return "On \u00b7 waiting to start";
    }

    static void start(Context context) {
        Context app = context.getApplicationContext();
        Extras.setWarpEnabled(app, true);
        begin(app, true);
    }

    /** Reconnects after the app process was restarted, without asking again. */
    static void resume(Context context) {
        Context app = context.getApplicationContext();
        if (!supported() || !Extras.warpEnabled(app)) {
            return;
        }
        if (isActive()) {
            return;
        }
        if (VpnService.prepare(app) != null) {
            lastError = "VPN permission was not granted";
            Extras.setWarpEnabled(app, false);
            return;
        }
        begin(app, false);
    }

    private static void begin(final Context context, boolean fresh) {
        synchronized (LOCK) {
            if (running || starting || worker != null) {
                return;
            }
            if (stopping) {
                startAfterStop = true;
                return;
            }
            if (fresh) {
                lastError = null;
            }
            startAfterStop = false;
            stopRequested = false;
            starting = true;
            final Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    runStart(context);
                }
            }, "em-warp");
            thread.setDaemon(true);
            worker = thread;
            thread.start();
        }
    }

    static void stop(final Context context) {
        Context app = context.getApplicationContext();
        Extras.setWarpEnabled(app, false);
        GoBackend oldBackend = null;
        Tunnel oldTunnel = null;
        boolean needStopThread = false;
        synchronized (LOCK) {
            stopRequested = true;
            startAfterStop = false;
            lastError = null;
            if (worker != null || starting || running || backend != null) {
                stopping = true;
            }
            if (starting || worker != null) {
                // The start worker checks stopRequested at every stage and tears down
                // anything it already created before it exits.
                if (worker != null) {
                    worker.interrupt();
                }
            } else if (running || backend != null) {
                oldBackend = backend;
                oldTunnel = tunnel;
                backend = null;
                tunnel = null;
                running = false;
                needStopThread = oldBackend != null && oldTunnel != null;
                if (!needStopThread) {
                    stopping = false;
                }
            } else {
                stopping = false;
            }
        }
        if (needStopThread) {
            final GoBackend stopBackend = oldBackend;
            final Tunnel stopTunnel = oldTunnel;
            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        synchronized (BACKEND_LOCK) {
                            stopBackend.setState(stopTunnel, Tunnel.State.DOWN, null);
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        boolean restart;
                        synchronized (LOCK) {
                            running = false;
                            stopping = false;
                            restart = startAfterStop && Extras.warpEnabled(app);
                            startAfterStop = false;
                        }
                        if (!restart) {
                            safeStopService(app);
                        } else {
                            begin(app, false);
                        }
                    }
                }
            }, "em-warp-stop");
            thread.setDaemon(true);
            thread.start();
        }
    }

    private static void runStart(final Context context) {
        boolean bringUpSucceeded = false;
        try {
            waitForDnsOff(context);
            if (isCancelled()) {
                return;
            }
            Profile profile = ensureProfile(context);
            if (profile == null) {
                throw new WarpException("Cloudflare WARP registration did not return a profile");
            }
            if (isCancelled()) {
                return;
            }
            Throwable firstFailure = null;
            try {
                bringUpSucceeded = bringUp(context, profile, profile.endpoint);
            } catch (Throwable first) {
                firstFailure = first;
            }
            if (bringUpSucceeded) {
                return;
            }
            if (isCancelled()) {
                return;
            }
            String fallback = profile.fallback;
            if (fallback != null && !fallback.isEmpty() && !fallback.equals(profile.endpoint)) {
                try {
                    bringUpSucceeded = bringUp(context, profile, fallback);
                } catch (Throwable second) {
                    if (firstFailure != null) {
                        second.addSuppressed(firstFailure);
                    }
                    throw second;
                }
            }
            if (!bringUpSucceeded && firstFailure != null) {
                throw firstFailure;
            }
            if (!bringUpSucceeded) {
                throw new WarpException("WARP did not start");
            }
        } catch (Throwable failure) {
            if (!stopRequested) {
                String message = describe(failure);
                boolean clearProfile = failure instanceof WarpException
                        && String.valueOf(failure.getMessage()).contains("invalid config");
                synchronized (LOCK) {
                    if (!stopRequested) {
                        running = false;
                        lastError = message;
                        Extras.setWarpEnabled(context, false);
                    }
                }
                if (clearProfile) {
                    Extras.clearWarpProfile(context);
                }
                safeStopService(context);
            }
        } finally {
            GoBackend leftoverBackend = null;
            Tunnel leftoverTunnel = null;
            synchronized (LOCK) {
                boolean needCleanup = stopRequested && running && backend != null && tunnel != null;
                if (needCleanup) {
                    leftoverBackend = backend;
                    leftoverTunnel = tunnel;
                    backend = null;
                    tunnel = null;
                    running = false;
                }
                starting = false;
                if (Thread.currentThread() == worker) {
                    worker = null;
                }
                if (needCleanup) {
                    stopping = true;
                } else if (!running && (backend == null || tunnel == null)) {
                    stopping = false;
                }
            }
            if (leftoverBackend != null && leftoverTunnel != null) {
                stopBackendQuietly(leftoverBackend, leftoverTunnel);
                synchronized (LOCK) {
                    stopping = false;
                }
            }
            boolean restart;
            synchronized (LOCK) {
                restart = startAfterStop && Extras.warpEnabled(context)
                        && !running && !starting && worker == null;
                if (restart) {
                    startAfterStop = false;
                }
                if (!restart && stopRequested && !running && !starting && worker == null) {
                    safeStopService(context);
                }
            }
            if (restart) {
                begin(context, false);
            }
        }
    }

    private static boolean isCancelled() {
        return stopRequested || Thread.currentThread().isInterrupted();
    }

    private static void waitForDnsOff(Context context) throws WarpException {
        try {
            DnsVpnService.stop(context);
        } catch (Throwable ignored) {
        }
        for (int i = 0; i < 50 && DnsVpnService.isActive(); i++) {
            if (isCancelled()) {
                return;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        if (DnsVpnService.isActive() && !isCancelled()) {
            throw new WarpException("Private DNS is still turning off; try again");
        }
    }

    private static void stopBackendQuietly(GoBackend b, Tunnel t) {
        if (b != null && t != null) {
            synchronized (BACKEND_LOCK) {
                try {
                    b.setState(t, Tunnel.State.DOWN, null);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void safeStopService(Context context) {
        try {
            context.stopService(new Intent(context, GoBackend.VpnService.class));
        } catch (Throwable ignored) {
        }
    }

    private static boolean bringUp(final Context context, Profile profile, String endpoint)
            throws Exception {
        final Config config;
        try {
            config = Config.parse(new BufferedReader(new StringReader(buildConfig(
                    context, profile, endpoint))));
        } catch (Throwable bad) {
            throw new WarpException("invalid config: " + String.valueOf(bad.getMessage()));
        }
        GoBackend b = null;
        Tunnel t = null;
        try {
            b = new GoBackend(context.getApplicationContext());
            t = new Tunnel() {
                @Override
                public String getName() {
                    return TUNNEL_NAME;
                }

                @Override
                public void onStateChange(State newState) {
                    synchronized (LOCK) {
                        if (tunnel == this) {
                            if (newState == State.UP) {
                                running = true;
                            } else if (newState == State.DOWN) {
                                running = false;
                            }
                        }
                    }
                }
            };
            Tunnel.State result;
            synchronized (BACKEND_LOCK) {
                if (isCancelled()) {
                    return false;
                }
                result = b.setState(t, Tunnel.State.UP, config);
            }
            if (result != Tunnel.State.UP) {
                throw new WarpException("WARP did not connect");
            }
            boolean accept;
            synchronized (LOCK) {
                accept = !stopRequested && !Thread.currentThread().isInterrupted();
                if (accept) {
                    backend = b;
                    tunnel = t;
                    running = true;
                    starting = false;
                }
            }
            if (!accept) {
                stopBackendQuietly(b, t);
                return false;
            }
            return true;
        } catch (Throwable failure) {
            if (b != null && t != null) {
                stopBackendQuietly(b, t);
            }
            throw failure;
        }
    }

    private static String buildConfig(Context context, Profile p, String endpoint) {
        StringBuilder sb = new StringBuilder();
        sb.append("[Interface]\n");
        sb.append("PrivateKey = ").append(p.privateKey).append('\n');
        sb.append("Address = ").append(cidr(p.v4, "32"));
        if (p.v6 != null && !p.v6.isEmpty()) {
            sb.append(", ").append(cidr(p.v6, "128"));
        }
        sb.append('\n');
        sb.append("DNS = 1.1.1.1\n");
        sb.append("MTU = 1280\n");
        sb.append("IncludedApplications = ").append(context.getPackageName()).append('\n');
        sb.append("\n[Peer]\n");
        sb.append("PublicKey = ").append(p.peerKey).append('\n');
        sb.append("AllowedIPs = 0.0.0.0/0, ::/0\n");
        sb.append("Endpoint = ").append(endpoint).append('\n');
        sb.append("PersistentKeepalive = 25\n");
        return sb.toString();
    }

    private static String cidr(String address, String prefix) {
        String value = address == null ? "" : address.trim();
        if (value.isEmpty()) {
            return "";
        }
        return value.contains("/") ? value : value + "/" + prefix;
    }

    private static Profile ensureProfile(Context context) throws IOException, WarpException {
        Profile existing = loadProfile(context);
        if (existing != null) {
            return existing;
        }
        Profile created = register(context);
        Extras.setWarpProfile(context, created.privateKey, created.publicKey,
                created.peerKey, created.endpoint, created.fallback, created.v4, created.v6);
        return created;
    }

    private static Profile loadProfile(Context context) {
        String priv = Extras.warpPrivateKey(context);
        String pub = Extras.warpPublicKey(context);
        String peer = Extras.warpPeerKey(context);
        String endpoint = Extras.warpEndpoint(context);
        String fallback = Extras.warpEndpointFallback(context);
        String v4 = Extras.warpV4(context);
        String v6 = Extras.warpV6(context);
        if (priv == null || priv.isEmpty() || peer == null || peer.isEmpty()
                || endpoint == null || endpoint.isEmpty()
                || v4 == null || v4.isEmpty()) {
            return null;
        }
        return new Profile(priv, pub == null ? "" : pub, peer, endpoint,
                fallback == null ? "" : fallback, v4, v6 == null ? "" : v6);
    }

    private static Profile register(Context context) throws IOException, WarpException {
        KeyPair keys = new KeyPair();
        String privateKey = keys.getPrivateKey().toBase64();
        String publicKey = keys.getPublicKey().toBase64();

        JSONObject body = new JSONObject();
        try {
            SimpleDateFormat format = new SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            body.put("install_id", "");
            body.put("fcm_token", "");
            body.put("tos", format.format(new Date()));
            body.put("key", publicKey);
            body.put("type", "Android");
            body.put("locale", "en_US");
        } catch (Exception e) {
            throw new WarpException("Could not prepare WARP registration");
        }

        byte[] payload;
        try {
            payload = body.toString().getBytes("UTF-8");
        } catch (Exception e) {
            payload = body.toString().getBytes();
        }

        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(API).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(15000);
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(payload.length);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("CF-Client-Version", CF_VERSION);
            connection.setRequestProperty("User-Agent", "okhttp/3.12.1");
            OutputStream out = connection.getOutputStream();
            try {
                out.write(payload);
                out.flush();
            } finally {
                out.close();
            }
            int code = connection.getResponseCode();
            InputStream in = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String text = readAll(in);
            if (code < 200 || code >= 300) {
                throw new WarpException("Cloudflare WARP registration failed (HTTP " + code + ")");
            }
            JSONObject root = new JSONObject(text);
            JSONObject config = root.getJSONObject("config");
            JSONObject iface = config.getJSONObject("interface");
            JSONObject addresses = iface.getJSONObject("addresses");
            String v4 = addresses.optString("v4", "").trim();
            String v6 = addresses.optString("v6", "").trim();
            if (v4.isEmpty()) {
                throw new WarpException("Cloudflare WARP registration returned no address");
            }
            JSONArray peers = config.getJSONArray("peers");
            if (peers.length() == 0) {
                throw new WarpException("Cloudflare WARP registration returned no peer");
            }
            JSONObject peer = peers.getJSONObject(0);
            String peerKey = peer.optString("public_key", "").trim();
            if (peerKey.isEmpty()) {
                throw new WarpException("Cloudflare WARP registration returned no peer key");
            }
            JSONObject ep = peer.getJSONObject("endpoint");
            String endpoint = normalizeEndpoint(ep.optString("host", ""), 2408);
            String fallback = fallbackEndpoint(ep.optString("v4", ""), 2408);
            if (endpoint.isEmpty()) {
                endpoint = fallback;
            }
            if (endpoint.isEmpty()) {
                throw new WarpException("Cloudflare WARP registration returned no endpoint");
            }
            if (fallback.equals(endpoint)) {
                fallback = "";
            }
            return new Profile(privateKey, publicKey, peerKey, endpoint, fallback, v4, v6);
        } catch (WarpException e) {
            throw e;
        } catch (IOException e) {
            throw new WarpException("WARP network error: " + safeMessage(e));
        } catch (Exception e) {
            throw new WarpException("Cloudflare WARP registration failed: " + safeMessage(e));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String fallbackEndpoint(String raw, int defaultPort) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return "";
        }
        if (value.startsWith("[")) {
            return normalizeEndpoint(value, defaultPort);
        }
        int colon = value.indexOf(':');
        int last = value.lastIndexOf(':');
        if (colon == last && colon > 0) {
            // IPv4 with an assigned placeholder port (:0) or a real port.
            String host = value.substring(0, colon);
            String port = value.substring(colon + 1);
            if (port.isEmpty() || "0".equals(port)) {
                port = String.valueOf(defaultPort);
            }
            return host + ":" + port;
        }
        return normalizeEndpoint(value, defaultPort);
    }

    private static String normalizeEndpoint(String raw, int defaultPort) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return "";
        }
        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            if (close > 0 && close + 1 < value.length() && value.charAt(close + 1) == ':') {
                return value;
            }
            if (close > 0) {
                return value + ":" + defaultPort;
            }
            return value;
        }
        int colon = value.indexOf(':');
        int last = value.lastIndexOf(':');
        if (colon == -1) {
            return value + ":" + defaultPort;
        }
        if (colon == last) {
            String port = value.substring(colon + 1);
            if (port.isEmpty() || "0".equals(port)) {
                return value.substring(0, colon) + ":" + defaultPort;
            }
            return value;
        }
        // Bare IPv6 without brackets.
        return "[" + value + "]:" + defaultPort;
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int length;
            while ((length = in.read(buffer)) != -1) {
                out.write(buffer, 0, length);
            }
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static String describe(Throwable failure) {
        if (failure == null) {
            return "WARP failed to start";
        }
        if (failure instanceof WarpException) {
            String message = failure.getMessage();
            if (message != null && !message.isEmpty()) {
                return message;
            }
        }
        if (failure instanceof BackendException) {
            BackendException.Reason reason = ((BackendException) failure).getReason();
            if (reason == BackendException.Reason.VPN_NOT_AUTHORIZED) {
                return "VPN permission was not granted";
            }
            if (reason == BackendException.Reason.DNS_RESOLUTION_FAILURE) {
                return "Could not resolve the WARP server";
            }
            if (reason == BackendException.Reason.TUN_CREATION_ERROR) {
                return "Android could not create the VPN interface";
            }
            if (reason == BackendException.Reason.UNABLE_TO_START_VPN) {
                return "Android did not start the VPN service";
            }
        }
        String simple = failure.getClass().getSimpleName();
        String message = safeMessage(failure);
        if (simple.contains("UnsatisfiedLink") || simple.contains("NoClassDefFound")) {
            return "WARP VPN is not available in this build";
        }
        return message.isEmpty() ? "WARP failed to start" : "WARP failed: " + message;
    }

    private static String safeMessage(Throwable failure) {
        String message = failure.getMessage();
        return message == null ? "" : message;
    }

    private static final class Profile {
        final String privateKey;
        final String publicKey;
        final String peerKey;
        final String endpoint;
        final String fallback;
        final String v4;
        final String v6;

        Profile(String privateKey, String publicKey, String peerKey, String endpoint,
                String fallback, String v4, String v6) {
            this.privateKey = privateKey;
            this.publicKey = publicKey;
            this.peerKey = peerKey;
            this.endpoint = endpoint;
            this.fallback = fallback;
            this.v4 = v4;
            this.v6 = v6;
        }
    }

    private static final class WarpException extends Exception {
        WarpException(String message) {
            super(message);
        }
    }
}
