package com.everythingmoe.app;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A magnet link, and the metadata exchange (BEP 9) that turns its info hash into the
 * details of a torrent: name, size, pieces and files. Peers come from the link's own
 * trackers, a few public trackers and the DHT (BEP 5).
 */
final class Magnet {

    private static final int META_PIECE = 16384;
    private static final int MAX_METADATA = 8 * 1024 * 1024;
    private static final int MAX_PEER_WORKERS = 20;
    private static final long WAIT_MS = 90000;
    /** Public trackers tried as a fallback when the link carries none of its own. */
    private static final String[] EXTRA_TRACKERS = {
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://tracker.openbittorrent.com:6969/announce"
    };
    private static final String[] DHT_ROUTERS = {
            "router.bittorrent.com:6881",
            "router.utorrent.com:6881",
            "dht.transmissionbt.com:6881",
            "router.bitcomet.com:6881"
    };

    byte[] infoHash;
    String name = "";
    final List<String> trackers = new ArrayList<String>();

    private volatile byte[] metadata;
    private volatile boolean stop;

    private Magnet() {
    }

    static boolean looks(String link) {
        return link != null && link.trim().toLowerCase(Locale.US).startsWith("magnet:");
    }

    /** Reads the info hash, display name and trackers out of a magnet link. */
    static Magnet parse(String link) throws IOException {
        if (link == null || link.trim().length() == 0) {
            throw new IOException("Paste a magnet link first");
        }
        String raw = link.trim();
        if (!looks(raw)) {
            throw new IOException("This is not a magnet link");
        }
        Magnet magnet = new Magnet();
        int question = raw.indexOf('?');
        String query = question >= 0 ? raw.substring(question + 1) : "";
        boolean v2 = false;
        for (String part : query.split("&")) {
            if (part.length() == 0) {
                continue;
            }
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = part.substring(0, eq).toLowerCase(Locale.US);
            String value;
            try {
                value = URLDecoder.decode(part.substring(eq + 1), "UTF-8");
            } catch (Throwable e) {
                value = part.substring(eq + 1);
            }
            if (key.equals("xt")) {
                String low = value.toLowerCase(Locale.US);
                if (low.startsWith("urn:btih:")) {
                    if (magnet.infoHash == null) {
                        magnet.infoHash = decodeInfoHash(value.substring(9));
                    }
                } else if (low.startsWith("urn:btmh:")) {
                    v2 = true;
                }
            } else if (key.equals("dn")) {
                if (magnet.name.length() == 0) {
                    magnet.name = value.trim();
                }
            } else if (key.equals("tr")) {
                magnet.addTracker(value);
            }
        }
        if (magnet.infoHash == null) {
            throw new IOException(v2
                    ? "Only BitTorrent v1 magnet links (btih) work here"
                    : "This magnet link has no info hash");
        }
        return magnet;
    }

    private static byte[] decodeInfoHash(String text) throws IOException {
        String clean = text.trim();
        if (clean.length() == 40) {
            byte[] out = new byte[20];
            for (int i = 0; i < 20; i++) {
                int hi = Character.digit(clean.charAt(i * 2), 16);
                int lo = Character.digit(clean.charAt(i * 2 + 1), 16);
                if (hi < 0 || lo < 0) {
                    throw new IOException("This magnet link has a bad info hash");
                }
                out[i] = (byte) ((hi << 4) | lo);
            }
            return out;
        }
        if (clean.length() == 32) {
            String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
            byte[] out = new byte[20];
            int buffer = 0;
            int bits = 0;
            int at = 0;
            for (int i = 0; i < clean.length(); i++) {
                int value = alphabet.indexOf(Character.toUpperCase(clean.charAt(i)));
                if (value < 0) {
                    throw new IOException("This magnet link has a bad info hash");
                }
                buffer = (buffer << 5) | value;
                bits += 5;
                if (bits >= 8) {
                    bits -= 8;
                    if (at < 20) {
                        out[at++] = (byte) ((buffer >> bits) & 0xff);
                    }
                }
            }
            if (at == 20) {
                return out;
            }
        }
        throw new IOException("This magnet link has a bad info hash");
    }

    private void addTracker(String url) {
        String clean = url == null ? "" : url.trim();
        if (clean.length() == 0) {
            return;
        }
        String low = clean.toLowerCase(Locale.US);
        if (!low.startsWith("udp://") && !low.startsWith("http://")
                && !low.startsWith("https://")) {
            return;
        }
        if (!trackers.contains(clean)) {
            trackers.add(clean);
        }
    }

    /**
     * Finds peers and asks them for the torrent details. Pause throws Segments.Paused,
     * cancel and every failure throw IOException.
     */
    Torrent fetch(Downloads.Job job) throws IOException {
        final Set<InetSocketAddress> peers =
                Collections.synchronizedSet(new LinkedHashSet<InetSocketAddress>());
        final List<String> all = new ArrayList<String>(trackers);
        for (String extra : EXTRA_TRACKERS) {
            if (!all.contains(extra)) {
                all.add(extra);
            }
        }
        for (final String tracker : all) {
            Bg.thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        List<InetSocketAddress> found = TorrentEngine.announce(
                                tracker, infoHash, 1, 3);
                        if (found != null && !found.isEmpty() && !stop) {
                            peers.addAll(found);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }, "em-magnet-tracker").start();
        }
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                searchDht(peers);
            }
        }, "em-magnet-dht").start();

        final AtomicInteger active = new AtomicInteger();
        final Set<InetSocketAddress> dialed = new LinkedHashSet<InetSocketAddress>();
        long deadline = System.currentTimeMillis() + WAIT_MS;
        while (metadata == null) {
            if (job.cancelled) {
                stop = true;
                throw new IOException("cancelled");
            }
            if (job.paused) {
                stop = true;
                throw new Segments.Paused();
            }
            if (System.currentTimeMillis() > deadline) {
                stop = true;
                throw new IOException("No peer sent the torrent details in time. "
                        + "Check the link and your connection, then try again.");
            }
            List<InetSocketAddress> found;
            synchronized (peers) {
                found = new ArrayList<InetSocketAddress>(peers);
            }
            for (final InetSocketAddress peer : found) {
                if (active.get() >= MAX_PEER_WORKERS) {
                    break;
                }
                if (!dialed.add(peer)) {
                    continue;
                }
                active.incrementAndGet();
                Bg.thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            fetchFromPeer(peer);
                        } catch (Throwable ignored) {
                        } finally {
                            active.decrementAndGet();
                        }
                    }
                }, "em-magnet-peer").start();
            }
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                stop = true;
                throw new IOException("cancelled");
            }
        }
        stop = true;
        return Torrent.fromInfo(metadata, name, all);
    }

    // ------------------------------------------------------- metadata exchange

    private void fetchFromPeer(InetSocketAddress address) {
        Socket socket = new Socket();
        try {
            socket.connect(address, 6000);
            socket.setSoTimeout(15000);
            socket.setTcpNoDelay(true);
            OutputStream out = socket.getOutputStream();
            DataInputStream din = new DataInputStream(
                    new BufferedInputStream(socket.getInputStream()));
            byte[] handshake = new byte[68];
            handshake[0] = 19;
            byte[] protocol = "BitTorrent protocol".getBytes("US-ASCII");
            System.arraycopy(protocol, 0, handshake, 1, 19);
            // Extension protocol (BEP 10) and DHT bits, like the torrent downloader.
            handshake[25] = 0x10;
            handshake[27] = 0x01;
            System.arraycopy(infoHash, 0, handshake, 28, 20);
            System.arraycopy(TorrentEngine.PEER_ID, 0, handshake, 48, 20);
            send(out, handshake);
            byte[] reply = new byte[68];
            din.readFully(reply);
            if ((reply[0] & 0xff) != 19 || (reply[25] & 0x10) == 0) {
                return;
            }
            for (int i = 0; i < 20; i++) {
                if (reply[28 + i] != infoHash[i]) {
                    return;
                }
            }
            byte[] hello = "d1:md11:ut_metadatai1eee".getBytes("US-ASCII");
            byte[] helloPayload = new byte[1 + hello.length];
            helloPayload[0] = 0; // extended handshake
            System.arraycopy(hello, 0, helloPayload, 1, hello.length);
            send(out, message(20, helloPayload));

            int peerMetaId = 0;
            int metadataSize = 0;
            int pieceCount = 0;
            byte[][] pieces = null;
            int received = 0;
            int nextRequest = 0;
            while (!stop && metadata == null) {
                int length = din.readInt();
                if (length == 0) {
                    continue;
                }
                if (length < 0 || length > 2 * 1024 * 1024) {
                    return;
                }
                int id = din.readUnsignedByte();
                int payloadLength = length - 1;
                if (id != 20 || payloadLength < 1) {
                    skipFully(din, payloadLength);
                    continue;
                }
                int extId = din.readUnsignedByte();
                byte[] body = new byte[payloadLength - 1];
                din.readFully(body);
                if (extId == 0) {
                    if (pieces != null) {
                        continue;
                    }
                    Map<String, Object> hs = Bencode.map(Bencode.decode(body));
                    long advertised = Bencode.number(
                            Bencode.map(hs.get("m")).get("ut_metadata"), 0);
                    long size = Bencode.number(hs.get("metadata_size"), 0);
                    if (advertised <= 0 || advertised > 255 || size <= 0
                            || size > MAX_METADATA) {
                        continue;
                    }
                    peerMetaId = (int) advertised;
                    metadataSize = (int) size;
                    pieceCount = (int) ((size + META_PIECE - 1) / META_PIECE);
                    pieces = new byte[pieceCount][];
                    while (nextRequest < pieceCount && nextRequest < 8) {
                        requestMetaPiece(out, peerMetaId, nextRequest, metadataSize);
                        nextRequest++;
                    }
                } else if ((extId == 1 || extId == peerMetaId) && pieces != null) {
                    int headEnd = Bencode.valueEnd(body, 0);
                    if (headEnd <= 0) {
                        continue;
                    }
                    Map<String, Object> head = Bencode.map(
                            Bencode.decode(Arrays.copyOfRange(body, 0, headEnd)));
                    long type = Bencode.number(head.get("msg_type"), -1);
                    long piece = Bencode.number(head.get("piece"), -1);
                    if (type == 2) {
                        return; // the peer refused the request
                    }
                    if (type != 1 || piece < 0 || piece >= pieceCount) {
                        continue;
                    }
                    int index = (int) piece;
                    if (pieces[index] != null) {
                        continue;
                    }
                    int expected = Math.min(META_PIECE, metadataSize - index * META_PIECE);
                    if (body.length - headEnd != expected) {
                        continue;
                    }
                    pieces[index] = Arrays.copyOfRange(body, headEnd, body.length);
                    received++;
                    if (received == pieceCount) {
                        byte[] info = new byte[metadataSize];
                        int at = 0;
                        for (int i = 0; i < pieceCount; i++) {
                            System.arraycopy(pieces[i], 0, info, at, pieces[i].length);
                            at += pieces[i].length;
                        }
                        byte[] digest = MessageDigest.getInstance("SHA-1").digest(info);
                        if (Arrays.equals(digest, infoHash)) {
                            metadata = info;
                        }
                        return;
                    }
                    while (nextRequest < pieceCount && nextRequest - received < 8) {
                        requestMetaPiece(out, peerMetaId, nextRequest, metadataSize);
                        nextRequest++;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void requestMetaPiece(OutputStream out, int peerId, int piece,
                                         int totalSize) throws IOException {
        String header = "d8:msg_typei0e5:piecei" + piece + "e10:total_sizei"
                + totalSize + "ee";
        byte[] text = header.getBytes("US-ASCII");
        byte[] payload = new byte[1 + text.length];
        payload[0] = (byte) peerId;
        System.arraycopy(text, 0, payload, 1, text.length);
        send(out, message(20, payload));
    }

    private static byte[] message(int id, byte[] payload) {
        byte[] out = new byte[5 + payload.length];
        out[0] = (byte) ((payload.length + 1) >>> 24);
        out[1] = (byte) ((payload.length + 1) >>> 16);
        out[2] = (byte) ((payload.length + 1) >>> 8);
        out[3] = (byte) (payload.length + 1);
        out[4] = (byte) id;
        System.arraycopy(payload, 0, out, 5, payload.length);
        return out;
    }

    private static void send(OutputStream out, byte[] message) throws IOException {
        synchronized (out) {
            out.write(message);
            out.flush();
        }
    }

    private static void skipFully(DataInputStream in, int count) throws IOException {
        int left = count;
        byte[] scratch = new byte[Math.min(Math.max(left, 1), 65536)];
        while (left > 0) {
            int read = in.read(scratch, 0, Math.min(scratch.length, left));
            if (read <= 0) {
                throw new IOException("closed");
            }
            left -= read;
        }
    }

    // ---------------------------------------------------------------- DHT (BEP 5)

    private static final class DhtNode {
        byte[] id;
        InetSocketAddress address;
        boolean queried;
    }

    private void searchDht(final Set<InetSocketAddress> peers) {
        DatagramSocket socket = null;
        try {
            socket = new DatagramSocket();
            socket.setSoTimeout(1400);
            final byte[] nodeId = new byte[20];
            new Random().nextBytes(nodeId);
            final Map<String, DhtNode> nodes = new LinkedHashMap<String, DhtNode>();
            int routerIndex = 0;
            long deadline = System.currentTimeMillis() + WAIT_MS;
            long lastNew = System.currentTimeMillis();
            long lastSweep = 0;
            while (!stop && System.currentTimeMillis() < deadline) {
                long now = System.currentTimeMillis();
                if (now - lastSweep > 1200) {
                    lastSweep = now;
                    while (routerIndex < DHT_ROUTERS.length) {
                        InetSocketAddress router = addressOf(DHT_ROUTERS[routerIndex++]);
                        if (router != null) {
                            sendDht(socket, router, nodeId, encodeTx());
                        }
                    }
                    List<DhtNode> pending = new ArrayList<DhtNode>();
                    for (DhtNode node : nodes.values()) {
                        if (node.address != null && !node.queried) {
                            pending.add(node);
                        }
                    }
                    Collections.sort(pending, new Comparator<DhtNode>() {
                        @Override
                        public int compare(DhtNode a, DhtNode b) {
                            return compareDistance(a.id, b.id, infoHash);
                        }
                    });
                    int asked = 0;
                    for (DhtNode node : pending) {
                        if (asked >= 8) {
                            break;
                        }
                        node.queried = true;
                        sendDht(socket, node.address, nodeId, encodeTx());
                        asked++;
                    }
                    if (routerIndex >= DHT_ROUTERS.length && pending.isEmpty()
                            && now - lastNew > 12000) {
                        break;
                    }
                }
                try {
                    byte[] buffer = new byte[4096];
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);
                    Map<String, Object> msg = Bencode.map(Bencode.decode(
                            Arrays.copyOf(packet.getData(), packet.getLength())));
                    if (!"r".equals(Bencode.string(msg.get("y")))) {
                        continue;
                    }
                    Map<String, Object> answer = Bencode.map(msg.get("r"));
                    Object values = answer.get("values");
                    if (values instanceof byte[]) {
                        addCompactPeers((byte[]) values, peers);
                    } else if (values instanceof List) {
                        for (Object item : Bencode.list(values)) {
                            if (item instanceof byte[]) {
                                addCompactPeers((byte[]) item, peers);
                            }
                        }
                    }
                    Object rawNodes = answer.get("nodes");
                    if (rawNodes instanceof byte[]) {
                        byte[] list = (byte[]) rawNodes;
                        for (int i = 0; i + 26 <= list.length; i += 26) {
                            byte[] id = Arrays.copyOfRange(list, i, i + 20);
                            String key = Bencode.hexText(id);
                            if (nodes.containsKey(key) || nodes.size() >= 400) {
                                continue;
                            }
                            InetAddress ip = InetAddress.getByAddress(
                                    Arrays.copyOfRange(list, i + 20, i + 24));
                            int port = ((list[i + 24] & 0xff) << 8) | (list[i + 25] & 0xff);
                            if (port <= 0) {
                                continue;
                            }
                            DhtNode node = new DhtNode();
                            node.id = id;
                            node.address = new InetSocketAddress(ip, port);
                            nodes.put(key, node);
                            lastNew = System.currentTimeMillis();
                            lastSweep = 0; // ask the new nodes right away
                        }
                    }
                } catch (SocketTimeoutException ignored) {
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (socket != null) {
                socket.close();
            }
        }
    }

    private static InetSocketAddress addressOf(String hostPort) {
        int colon = hostPort.lastIndexOf(':');
        if (colon <= 0) {
            return null;
        }
        try {
            String host = hostPort.substring(0, colon);
            int port = Integer.parseInt(hostPort.substring(colon + 1));
            return new InetSocketAddress(InetAddress.getByName(host), port);
        } catch (Throwable e) {
            return null;
        }
    }

    private void sendDht(DatagramSocket socket, InetSocketAddress address,
                                byte[] nodeId, byte[] tx) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write('d');
            putAscii(out, "1:ad");
            out.write('d');
            putAscii(out, "2:id");
            putEncoded(out, nodeId);
            putAscii(out, "9:info_hash");
            putEncoded(out, infoHash);
            out.write('e');
            putAscii(out, "1:q9:get_peers1:t");
            putEncoded(out, tx);
            putAscii(out, "1:y1:q");
            out.write('e');
            byte[] query = out.toByteArray();
            socket.send(new DatagramPacket(query, query.length, address));
        } catch (Throwable ignored) {
        }
    }

    private static void putAscii(ByteArrayOutputStream out, String text) throws IOException {
        out.write(text.getBytes("US-ASCII"));
    }

    private static void putEncoded(ByteArrayOutputStream out, byte[] value) throws IOException {
        out.write(String.valueOf(value.length).getBytes("US-ASCII"));
        out.write(':');
        out.write(value);
    }

    private static byte[] encodeTx() {
        String tx = String.format(Locale.US, "%04x",
                new Random().nextInt(65536));
        return tx.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    }

    private static int compareDistance(byte[] a, byte[] b, byte[] target) {
        for (int i = 0; i < 20; i++) {
            int x = (a[i] ^ target[i]) & 0xff;
            int y = (b[i] ^ target[i]) & 0xff;
            if (x != y) {
                return x < y ? -1 : 1;
            }
        }
        return 0;
    }

    private static void addCompactPeers(byte[] compact, Set<InetSocketAddress> peers) {
        for (int i = 0; i + 6 <= compact.length; i += 6) {
            try {
                InetAddress ip = InetAddress.getByAddress(
                        Arrays.copyOfRange(compact, i, i + 4));
                int port = ((compact[i + 4] & 0xff) << 8) | (compact[i + 5] & 0xff);
                if (port > 0) {
                    peers.add(new InetSocketAddress(ip, port));
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
