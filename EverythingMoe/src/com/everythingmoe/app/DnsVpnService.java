package com.everythingmoe.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/**
 * Carries EverythingMoe's DNS lookups through a local VPN to Cloudflare or Google over HTTPS.
 *
 * The VPN is restricted to this app with addAllowedApplication, so other apps stay on the
 * phone's normal DNS and network. Only the dummy DNS address is routed into the TUN device,
 * so this app's browsing traffic stays on the normal connection. The DoH and fallback sockets
 * are protected so their own packets never re-enter the tunnel.
 */
public class DnsVpnService extends VpnService {

    static final int PROVIDER_CLOUDFLARE = 0;
    static final int PROVIDER_GOOGLE = 1;

    private static final String TAG = "EverythingMoeDns";
    private static final String ACTION_START = "com.everythingmoe.app.action.DNS_START";
    private static final String EXTRA_PROVIDER = "provider";
    private static final String CHANNEL = "private_dns";
    private static final int NOTIFY_ID = 4917;

    private static final String VPN_DNS_ADDRESS = "10.111.222.2";
    private static final int VPN_DNS_IP = 0x0A6FDE02; // 10.111.222.2
    private static final int DNS_MTU = 4096;
    private static final int MAX_DNS_RESPONSE = DNS_MTU - 28;

    private static final AtomicInteger IP_ID = new AtomicInteger(1);

    private static volatile boolean running;
    private static volatile boolean starting;
    private static volatile int activeProvider = -1;

    private volatile int generation;
    private volatile ParcelFileDescriptor tun;
    private volatile int provider = PROVIDER_CLOUDFLARE;
    private Thread worker;
    private ExecutorService resolverPool;
    private final Object writeLock = new Object();
    private final Handler main = new Handler(Looper.getMainLooper());

    private final Runnable strictCheck = new Runnable() {
        @Override
        public void run() {
            if (!isActive()) {
                return;
            }
            String strict = strictPrivateDns(DnsVpnService.this);
            if (strict != null) {
                Log.i(TAG, "Phone private DNS became strict: " + strict);
                fail(generation);
                return;
            }
            main.postDelayed(this, 4000);
        }
    };

    /**
     * Returns the hostname when Android's own Private DNS is in strict mode.
     * Android applies that hostname to VPN networks too, where it sends DoT to
     * the VPN's DNS server, so the local DoH resolver cannot answer it.
     */
    static String strictPrivateDns(Context context) {
        if (Build.VERSION.SDK_INT < 28) {
            return null;
        }
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(
                    Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return null;
            }
            Network active = cm.getActiveNetwork();
            LinkProperties lp = active == null ? null : cm.getLinkProperties(active);
            if (lp == null || !lp.isPrivateDnsActive()) {
                return null;
            }
            String name = lp.getPrivateDnsServerName();
            if (name == null) {
                return null;
            }
            name = name.trim();
            return name.isEmpty() ? null : name;
        } catch (Exception ignored) {
            return null;
        }
    }

    static boolean isRunning() {
        return running;
    }

    static boolean isStarting() {
        return starting;
    }

    static boolean isActive() {
        return running || starting;
    }

    static String providerName(int provider) {
        return provider == PROVIDER_GOOGLE ? "Google" : "Cloudflare";
    }

    static String providerDetail(int provider) {
        return provider == PROVIDER_GOOGLE ? "8.8.8.8 \u00b7 DNS over HTTPS"
                : "1.1.1.1 \u00b7 DNS over HTTPS";
    }

    /** One line for Settings: whichever app-only network mode is on. */
    static String networkSummary(Context context) {
        if (WarpVpn.supported()
                && (Extras.warpEnabled(context) || WarpVpn.isActive())) {
            return WarpVpn.summary(context);
        }
        return summary(context);
    }

    /** One line for Settings and the DNS screen. */
    static String summary(Context context) {
        int chosen = Extras.dnsProvider(context);
        if (!Extras.dnsEnabled(context)) {
            return "Off \u00b7 using this phone's DNS";
        }
        String strict = strictPrivateDns(context);
        if (strict != null) {
            return "Blocked \u00b7 phone Private DNS is " + strict;
        }
        if (running) {
            return "On \u00b7 " + providerName(chosen) + " \u00b7 this app only";
        }
        if (starting) {
            return "Starting \u00b7 " + providerName(chosen) + " \u00b7 this app only";
        }
        return "On \u00b7 not running, tap to start";
    }

    static void start(Context context, int chosen) {
        Intent intent = new Intent(context, DnsVpnService.class);
        intent.setAction(ACTION_START);
        intent.putExtra(EXTRA_PROVIDER,
                chosen == PROVIDER_GOOGLE ? PROVIDER_GOOGLE : PROVIDER_CLOUDFLARE);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    static void stop(Context context) {
        Intent intent = new Intent(context, DnsVpnService.class);
        intent.setAction("com.everythingmoe.app.action.DNS_STOP");
        try {
            context.startService(intent);
        } catch (Exception e) {
            context.stopService(intent);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        resolverPool = Executors.newFixedThreadPool(4);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "com.everythingmoe.app.action.DNS_STOP".equals(intent.getAction())) {
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!Extras.dnsEnabled(this)) {
            if (intent == null) {
                stopSelf();
                return START_NOT_STICKY;
            }
            // An explicit start is the user's choice; keep the stored switch in step.
            Extras.setDnsEnabled(this, true);
        }
        int chosen = intent != null && intent.hasExtra(EXTRA_PROVIDER)
                ? intent.getIntExtra(EXTRA_PROVIDER, Extras.dnsProvider(this))
                : Extras.dnsProvider(this);
        if (chosen != PROVIDER_GOOGLE) {
            chosen = PROVIDER_CLOUDFLARE;
        }

        String strict = strictPrivateDns(this);
        if (strict != null) {
            Log.i(TAG, "Not starting, phone private DNS is strict: " + strict);
            Extras.setDnsEnabled(this, false);
            showNotification(chosen);
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        // startForegroundService expects a foreground notification on every start,
        // including a restart already in progress with the same provider.
        showNotification(chosen);

        if (running && activeProvider == chosen && worker != null && worker.isAlive()) {
            return START_STICKY;
        }
        begin(chosen);
        return START_STICKY;
    }

    private synchronized void begin(int chosen) {
        generation++;
        final int gen = generation;
        provider = chosen;
        starting = true;
        running = false;
        activeProvider = chosen;

        ParcelFileDescriptor old = tun;
        tun = null;
        if (old != null) {
            closeQuietly(old);
        }

        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                runTunnel(gen, chosen);
            }
        }, "em-dns-tunnel");
        worker = thread;
        thread.start();
        main.removeCallbacks(strictCheck);
        main.postDelayed(strictCheck, 4000);
    }

    private void runTunnel(final int gen, final int chosen) {
        ParcelFileDescriptor fd = null;
        try {
            VpnService.Builder builder = new VpnService.Builder();
            builder.setSession("EverythingMoe Private DNS");
            builder.setMtu(DNS_MTU);
            builder.addAddress("10.111.222.1", 32);
            builder.addDnsServer(VPN_DNS_ADDRESS);
            builder.addRoute(VPN_DNS_ADDRESS, 32);
            // Keep this tunnel scoped to EverythingMoe so other apps keep the phone's DNS.
            builder.addAllowedApplication(getPackageName());
            builder.setBlocking(true);
            fd = builder.establish();
            if (fd == null) {
                fail(gen);
                return;
            }

            synchronized (this) {
                if (gen != generation) {
                    closeQuietly(fd);
                    return;
                }
                tun = fd;
                running = true;
                starting = false;
                activeProvider = chosen;
            }

            FileInputStream in = new FileInputStream(fd.getFileDescriptor());
            FileOutputStream out = new FileOutputStream(fd.getFileDescriptor());
            byte[] packet = new byte[65536];
            while (gen == generation) {
                int count;
                try {
                    count = in.read(packet);
                } catch (IOException e) {
                    if (gen == generation) {
                        Log.w(TAG, "DNS tunnel read failed", e);
                    }
                    break;
                }
                if (count <= 0) {
                    if (gen == generation) {
                        Log.w(TAG, "DNS tunnel read ended: " + count);
                    }
                    break;
                }
                handlePacket(packet, count, out, chosen, gen);
            }
        } catch (Throwable t) {
            Log.w(TAG, "DNS tunnel stopped", t);
            fail(gen);
        } finally {
            synchronized (this) {
                if (tun == fd) {
                    tun = null;
                }
                if (gen == generation) {
                    running = false;
                    starting = false;
                    activeProvider = -1;
                }
            }
            if (fd != null) {
                closeQuietly(fd);
            }
        }
    }

    private void fail(int gen) {
        main.removeCallbacks(strictCheck);
        boolean current;
        synchronized (this) {
            current = gen == generation;
            if (current) {
                starting = false;
                running = false;
                activeProvider = -1;
            }
        }
        if (!current) {
            return;
        }
        Extras.setDnsEnabled(this, false);
        shutdown();
        stopSelf();
    }

    private void shutdown() {
        main.removeCallbacks(strictCheck);
        synchronized (this) {
            generation++;
            running = false;
            starting = false;
            activeProvider = -1;
            ParcelFileDescriptor old = tun;
            tun = null;
            if (old != null) {
                closeQuietly(old);
            }
        }
        stopForeground(true);
    }

    @Override
    public void onRevoke() {
        Extras.setDnsEnabled(this, false);
        shutdown();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        Extras.setDnsEnabled(this, false);
        shutdown();
        if (resolverPool != null) {
            resolverPool.shutdownNow();
        }
        main.removeCallbacks(strictCheck);
        super.onDestroy();
    }

    private void showNotification(int chosen) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = (NotificationManager)
                    getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                NotificationChannel channel = new NotificationChannel(CHANNEL,
                        "Private DNS", NotificationManager.IMPORTANCE_LOW);
                channel.setDescription("Shown while private DNS is on");
                channel.setShowBadge(false);
                manager.createNotificationChannel(channel);
            }
        }

        Intent open = new Intent(this, DnsActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent content = PendingIntent.getActivity(this, 0, open, flags);

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.ic_dns);
        builder.setContentTitle("EverythingMoe Private DNS");
        builder.setContentText(providerName(chosen) + " (" + (chosen == PROVIDER_GOOGLE
                ? "8.8.8.8" : "1.1.1.1") + ") \u00b7 this app only");
        builder.setContentIntent(content);
        builder.setOngoing(true);
        builder.setOnlyAlertOnce(true);
        builder.setShowWhen(false);
        builder.setCategory(Notification.CATEGORY_SERVICE);
        Notification notification = builder.build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFY_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFY_ID, notification);
        }
    }

    private void handlePacket(final byte[] packet, int length, final OutputStream out,
                              final int chosen, final int gen) {
        if (length < 28) {
            return;
        }
        if (((packet[0] & 0xF0) >> 4) != 4) {
            return;
        }
        int ihl = (packet[0] & 0x0F) * 4;
        if (ihl < 20 || length < ihl + 8) {
            return;
        }
        if ((packet[9] & 0xFF) != 17) { // UDP only; DNS arrives over UDP
            return;
        }
        int destination = ((packet[16] & 0xFF) << 24)
                | ((packet[17] & 0xFF) << 16)
                | ((packet[18] & 0xFF) << 8)
                | (packet[19] & 0xFF);
        if (destination != VPN_DNS_IP) {
            return;
        }

        int udp = ihl;
        int sourcePort = ((packet[udp] & 0xFF) << 8) | (packet[udp + 1] & 0xFF);
        int destinationPort = ((packet[udp + 2] & 0xFF) << 8) | (packet[udp + 3] & 0xFF);
        if (destinationPort != 53) {
            return;
        }
        int udpLength = ((packet[udp + 4] & 0xFF) << 8) | (packet[udp + 5] & 0xFF);
        int dnsLength = udpLength - 8;
        if (dnsLength < 12 || udp + 8 + dnsLength > length) {
            return;
        }

        final byte[] query = Arrays.copyOfRange(packet, udp + 8, udp + 8 + dnsLength);
        final byte[] clientIp = Arrays.copyOfRange(packet, 12, 16);
        final int clientPort = sourcePort;
        final ExecutorService pool = resolverPool;
        if (pool == null || pool.isShutdown()) {
            return;
        }
        try {
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    if (gen != generation) {
                        return;
                    }
                    byte[] answer = resolve(query, chosen);
                    if (answer == null || answer.length < 12 || gen != generation) {
                        return;
                    }
                    if (answer.length > MAX_DNS_RESPONSE) {
                        answer = truncateDns(answer);
                        if (answer == null || answer.length < 12) {
                            return;
                        }
                    }
                    byte[] response = buildResponse(clientIp, clientPort, answer);
                    try {
                        synchronized (writeLock) {
                            if (gen != generation) {
                                return;
                            }
                            out.write(response);
                            out.flush();
                        }
                    } catch (IOException ignored) {
                        // The tunnel was closed while the answer was being written.
                    }
                }
            });
        } catch (RuntimeException ignored) {
            // The pool was shut down as the service stopped.
        }
    }

    private byte[] resolve(byte[] query, int chosen) {
        byte[] answer = doh(query, chosen);
        if (answer == null) {
            answer = plainDns(query, chosen);
        }
        if (answer != null && answer.length >= 12 && query.length >= 2) {
            // Every resolver should echo the ID; enforce it in case a proxy changed it.
            answer[0] = query[0];
            answer[1] = query[1];
        }
        return answer;
    }

    private byte[] doh(byte[] query, int chosen) {
        String endpoint = chosen == PROVIDER_GOOGLE
                ? "https://8.8.8.8/dns-query"
                : "https://1.1.1.1/dns-query";
        HttpsURLConnection connection = null;
        try {
            URL url = new URL(endpoint);
            connection = (HttpsURLConnection) url.openConnection(Proxy.NO_PROXY);
            connection.setSSLSocketFactory(new ProtectedSocketFactory(this));
            connection.setConnectTimeout(4500);
            connection.setReadTimeout(4500);
            connection.setUseCaches(false);
            connection.setDoOutput(true);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/dns-message");
            connection.setRequestProperty("Accept", "application/dns-message");
            connection.setFixedLengthStreamingMode(query.length);

            OutputStream out = connection.getOutputStream();
            out.write(query);
            out.close();

            if (connection.getResponseCode() != 200) {
                InputStream error = connection.getErrorStream();
                if (error != null) {
                    try {
                        error.close();
                    } catch (IOException ignored) {
                    }
                }
                connection.disconnect();
                return null;
            }

            InputStream in = connection.getInputStream();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
            int read;
            while ((read = in.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
                if (bytes.size() > 65535) {
                    in.close();
                    connection.disconnect();
                    return null;
                }
            }
            in.close();
            if (bytes.size() < 12) {
                connection.disconnect();
                return null;
            }
            return bytes.toByteArray();
        } catch (Throwable ignored) {
            if (connection != null) {
                try {
                    connection.disconnect();
                } catch (Throwable ignoredAgain) {
                }
            }
            return null;
        }
    }

    /** Cleartext fallback only if the HTTPS endpoint cannot be reached. */
    private byte[] plainDns(byte[] query, int chosen) {
        DatagramSocket socket = null;
        try {
            socket = new DatagramSocket();
            protect(socket);
            socket.setSoTimeout(4000);
            byte[] address = chosen == PROVIDER_GOOGLE
                    ? new byte[]{8, 8, 8, 8}
                    : new byte[]{1, 1, 1, 1};
            InetAddress target = InetAddress.getByAddress(address);
            socket.send(new DatagramPacket(query, query.length, target, 53));
            byte[] buffer = new byte[4096];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);
            return Arrays.copyOf(response.getData(), response.getLength());
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (socket != null) {
                socket.close();
            }
        }
    }

    private static byte[] buildResponse(byte[] clientIp, int clientPort, byte[] dns) {
        int udpLength = 8 + dns.length;
        int total = 20 + udpLength;
        byte[] out = new byte[total];

        out[0] = 0x45; // IPv4, 20 byte header
        out[1] = 0;
        out[2] = (byte) ((total >> 8) & 0xFF);
        out[3] = (byte) (total & 0xFF);
        int id = IP_ID.getAndIncrement() & 0xFFFF;
        out[4] = (byte) ((id >> 8) & 0xFF);
        out[5] = (byte) (id & 0xFF);
        out[6] = 0x40; // don't fragment
        out[7] = 0;
        out[8] = 64; // TTL
        out[9] = 17; // UDP

        out[12] = 10;
        out[13] = 111;
        out[14] = (byte) 222;
        out[15] = 2;
        System.arraycopy(clientIp, 0, out, 16, 4);

        int checksum = ipChecksum(out, 0, 20);
        out[10] = (byte) ((checksum >> 8) & 0xFF);
        out[11] = (byte) (checksum & 0xFF);

        out[20] = 0;
        out[21] = 53; // source port: DNS
        out[22] = (byte) ((clientPort >> 8) & 0xFF);
        out[23] = (byte) (clientPort & 0xFF);
        out[24] = (byte) ((udpLength >> 8) & 0xFF);
        out[25] = (byte) (udpLength & 0xFF);
        out[26] = 0; // UDP checksum is optional for IPv4
        out[27] = 0;
        System.arraycopy(dns, 0, out, 28, dns.length);
        return out;
    }

    private static int ipChecksum(byte[] data, int offset, int length) {
        int sum = 0;
        for (int i = offset; i < offset + length; i += 2) {
            sum += ((data[i] & 0xFF) << 8) | (data[i + 1] & 0xFF);
        }
        while ((sum >> 16) != 0) {
            sum = (sum & 0xFFFF) + (sum >> 16);
        }
        return (~sum) & 0xFFFF;
    }

    /** Keeps the question and marks the answer truncated if it would not fit the MTU. */
    private static byte[] truncateDns(byte[] response) {
        if (response.length < 12) {
            return null;
        }
        int end = 12;
        int questions = ((response[4] & 0xFF) << 8) | (response[5] & 0xFF);
        try {
            for (int i = 0; i < questions; i++) {
                end = skipName(response, end);
                end += 4;
                if (end > response.length) {
                    end = 12;
                    break;
                }
            }
        } catch (RuntimeException ignored) {
            end = 12;
        }
        byte[] out = Arrays.copyOf(response, end);
        out[2] = (byte) (out[2] | 0x02); // TC
        out[6] = 0;
        out[7] = 0;
        out[8] = 0;
        out[9] = 0;
        out[10] = 0;
        out[11] = 0;
        return out;
    }

    private static int skipName(byte[] data, int offset) {
        int at = offset;
        while (at < data.length) {
            int length = data[at] & 0xFF;
            if (length == 0) {
                return at + 1;
            }
            if ((length & 0xC0) == 0xC0) {
                return at + 2;
            }
            if (length > 63) {
                throw new IllegalArgumentException("bad DNS name");
            }
            at += 1 + length;
        }
        throw new IllegalArgumentException("short DNS name");
    }

    private static void closeQuietly(ParcelFileDescriptor fd) {
        if (fd == null) {
            return;
        }
        try {
            fd.close();
        } catch (IOException ignored) {
        }
    }

    /** Connects through a socket already marked as protected from the VPN. */
    private static final class ProtectedSocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory delegate;
        private final VpnService vpn;

        ProtectedSocketFactory(VpnService vpn) {
            this.delegate = (SSLSocketFactory) SSLSocketFactory.getDefault();
            this.vpn = vpn;
        }

        private Socket protectedRaw() {
            Socket raw = new Socket();
            if (vpn != null) {
                vpn.protect(raw);
            }
            return raw;
        }

        private Socket connect(String host, int port) throws IOException {
            Socket raw = protectedRaw();
            try {
                raw.connect(new InetSocketAddress(host, port), 4500);
                return delegate.createSocket(raw, host, port, true);
            } catch (IOException e) {
                try {
                    raw.close();
                } catch (IOException ignored) {
                }
                throw e;
            }
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return delegate.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return delegate.getSupportedCipherSuites();
        }

        @Override
        public Socket createSocket(Socket socket, String host, int port, boolean autoClose)
                throws IOException {
            if (socket != null && vpn != null) {
                vpn.protect(socket);
            }
            return delegate.createSocket(socket, host, port, autoClose);
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return connect(host, port);
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort)
                throws IOException {
            Socket raw = protectedRaw();
            try {
                if (localHost != null || localPort != 0) {
                    raw.bind(new InetSocketAddress(localHost, localPort));
                }
                raw.connect(new InetSocketAddress(host, port), 4500);
                return delegate.createSocket(raw, host, port, true);
            } catch (IOException e) {
                try {
                    raw.close();
                } catch (IOException ignored) {
                }
                throw e;
            }
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return connect(host.getHostAddress(), port);
        }

        @Override
        public Socket createSocket(InetAddress address, int port,
                                   InetAddress localAddress, int localPort) throws IOException {
            Socket raw = protectedRaw();
            try {
                if (localAddress != null || localPort != 0) {
                    raw.bind(new InetSocketAddress(localAddress, localPort));
                }
                raw.connect(new InetSocketAddress(address, port), 4500);
                return delegate.createSocket(raw, address.getHostAddress(), port, true);
            } catch (IOException e) {
                try {
                    raw.close();
                } catch (IOException ignored) {
                }
                throw e;
            }
        }
    }
}
