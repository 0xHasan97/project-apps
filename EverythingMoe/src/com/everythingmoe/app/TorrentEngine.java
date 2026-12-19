package com.everythingmoe.app;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * A small BitTorrent client for .torrent files opened in the app. It asks the trackers
 * for peers, talks the peer wire protocol (BEP 3), checks every piece against its SHA-1
 * and writes the finished files into Downloads under the torrent's name.
 */
final class TorrentEngine {

    private static final int BLOCK = 16384;
    private static final int MAX_PEERS = 24;
    static final byte[] PEER_ID = makePeerId();

    private TorrentEngine() {
    }

    private static byte[] makePeerId() {
        byte[] id = new byte[20];
        byte[] prefix = "-EM1550-".getBytes();
        System.arraycopy(prefix, 0, id, 0, 8);
        Random random = new Random();
        String chars = "abcdefghijklmnopqrstuvwxyz0123456789";
        for (int i = 8; i < 20; i++) {
            id[i] = (byte) chars.charAt(random.nextInt(chars.length()));
        }
        return id;
    }

    /** Runs a torrent job from start to finish; pause throws Segments.Paused, cancel IOException. */
    static void fetch(Context context, Downloads.Job job, File dir) throws IOException {
        Torrent torrent;
        if (Magnet.looks(job.url)) {
            // A magnet link has only an info hash; the details come from peers first.
            torrent = Magnet.parse(job.url).fetch(job);
        } else {
            torrent = Torrent.read(new File(job.url));
        }
        int expected = (int) ((torrent.totalLength + torrent.pieceLength - 1)
                / torrent.pieceLength);
        int pieceCount = Math.min(torrent.pieceCount(), expected);
        if (pieceCount <= 0) {
            throw new IOException("The torrent has no usable pieces");
        }
        File dataDir = new File(dir, job.id + ".torrents");
        if (!dataDir.exists() && !dataDir.mkdirs()) {
            throw new IOException("Could not open the torrent cache");
        }
        job.total = torrent.totalLength;
        job.name = torrent.name;
        job.mime = "application/x-bittorrent";

        RandomAccessFile[] handles = new RandomAccessFile[torrent.files.size()];
        String[] paths = new String[torrent.files.size()];
        try {
            for (int i = 0; i < torrent.files.size(); i++) {
                String relative = safeRelative(torrent.files.get(i).path);
                paths[i] = relative;
                File target = new File(dataDir, relative);
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IOException("Could not create the torrent folders");
                }
                handles[i] = new RandomAccessFile(target, "rw");
            }
            Engine engine = new Engine(job, torrent, pieceCount, handles, dataDir,
                    Extras.torrentDownLimit(context), Extras.torrentUpLimit(context));
            int seedMinutes = Extras.torrentSeedMinutes(context);
            try {
                engine.run();
                if (engine.verified < pieceCount) {
                    throw new IOException("The torrent stopped before every piece was checked");
                }
                publish(context, job, torrent, dataDir, paths);
                if (seedMinutes > 0) {
                    engine.seed(seedMinutes * 60000L);
                }
            } finally {
                engine.stopWorkers();
                for (RandomAccessFile handle : handles) {
                    if (handle != null) {
                        try {
                            handle.close();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        } finally {
            deleteTree(dataDir);
        }
    }

    private static String safeRelative(String path) {
        StringBuilder out = new StringBuilder();
        for (String part : path.replace('\\', '/').split("/")) {
            if (part.length() == 0 || part.equals(".") || part.equals("..")) {
                continue;
            }
            if (out.length() > 0) {
                out.append('/');
            }
            out.append(part.replace('\0', '_'));
        }
        return out.length() == 0 ? "file" : out.toString();
    }

    private static final class PieceClaim {
        int index;
        byte[] buffer;
        int received;
    }

    private static final class Engine {
        final Downloads.Job job;
        final Torrent torrent;
        final int pieceCount;
        final RandomAccessFile[] handles;
        final File dataDir;
        final boolean[] have = new boolean[0];
        final boolean[] claimed;
        final Set<InetSocketAddress> peers =
                Collections.synchronizedSet(new LinkedHashSet<InetSocketAddress>());
        final Set<InetSocketAddress> dialed =
                Collections.synchronizedSet(new LinkedHashSet<InetSocketAddress>());
        final Set<InetSocketAddress> dead =
                Collections.synchronizedSet(new LinkedHashSet<InetSocketAddress>());
        final Object claimLock = new Object();
        final File haveFile;
        final Throttle downLimit;
        final Throttle upLimit;
        volatile boolean stop;
        volatile boolean seeding;
        volatile long uploaded;
        volatile long downloaded;
        volatile int activeWorkers;
        volatile int verified;
        final BitSet haveBits;

        Engine(Downloads.Job job, Torrent torrent, int pieceCount,
               RandomAccessFile[] handles, File dataDir, int downKbps, int upKbps) {
            this.job = job;
            this.torrent = torrent;
            this.pieceCount = pieceCount;
            this.handles = handles;
            this.dataDir = dataDir;
            this.downLimit = new Throttle(downKbps);
            this.upLimit = new Throttle(upKbps);
            this.haveBits = new BitSet(pieceCount);
            // A plain array is cheaper to read in the claim loop than a BitSet.
            this.claimed = new boolean[pieceCount];
            this.haveFile = new File(dataDir, "have.txt");
            loadHave();
        }

        private void loadHave() {
            if (!haveFile.exists()) {
                return;
            }
            try {
                java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(new FileInputStream(haveFile), "UTF-8"));
                String line;
                long done = 0;
                while ((line = reader.readLine()) != null) {
                    try {
                        int index = Integer.parseInt(line.trim());
                        if (index >= 0 && index < pieceCount && !haveBits.get(index)) {
                            haveBits.set(index);
                            verified++;
                            done += torrent.pieceSize(index);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
                reader.close();
                job.done = done;
            } catch (Throwable ignored) {
            }
        }

        private void saveHave(int index) {
            try {
                FileOutputStream out = new FileOutputStream(haveFile, true);
                out.write((index + "\n").getBytes("US-ASCII"));
                out.close();
            } catch (Throwable ignored) {
            }
        }

        void run() throws IOException {
            long lastAnnounce = 0;
            long lastTick = System.currentTimeMillis();
            long lastBytes = job.done;
            int event = 3; // started
            while (!allHave()) {
                if (job.cancelled) {
                    throw new IOException("cancelled");
                }
                if (job.paused) {
                    throw new Segments.Paused();
                }
                long now = System.currentTimeMillis();
                if (now - lastAnnounce > 12000 || (lastAnnounce == 0 && now > 0)) {
                    announceAll(event);
                    event = 0;
                    lastAnnounce = now;
                }
                int started = 0;
                while (activeWorkers < MAX_PEERS) {
                    InetSocketAddress peer = nextPeer();
                    if (peer == null) {
                        break;
                    }
                    startWorker(peer);
                    started++;
                }
                if (now - lastTick >= 1000) {
                    long delta = now - lastTick;
                    long bytes = job.done - lastBytes;
                    downloaded += Math.max(0, bytes);
                    job.speed = delta > 0 ? Math.max(0, bytes * 1000 / delta) : 0;
                    lastBytes = job.done;
                    lastTick = now;
                }
                try {
                    Thread.sleep(400);
                } catch (InterruptedException e) {
                    throw new IOException("cancelled");
                }
            }
            job.speed = 0;
        }

        /** Keeps the finished files available to peers for the chosen time. */
        void seed(long durationMs) {
            seeding = true;
            long deadline = System.currentTimeMillis() + durationMs;
            long lastAnnounce = 0;
            long lastTick = System.currentTimeMillis();
            long lastUp = uploaded;
            announceAll(2); // completed
            lastAnnounce = System.currentTimeMillis();
            while (!stop && !job.cancelled && !job.paused
                    && System.currentTimeMillis() < deadline) {
                while (activeWorkers < MAX_PEERS) {
                    InetSocketAddress peer = nextPeer();
                    if (peer == null) {
                        break;
                    }
                    startWorker(peer);
                }
                long now = System.currentTimeMillis();
                if (now - lastAnnounce > 15000) {
                    announceAll(0);
                    lastAnnounce = now;
                }
                if (now - lastTick >= 1000) {
                    long delta = now - lastTick;
                    long bytes = uploaded - lastUp;
                    job.speed = delta > 0 ? Math.max(0, bytes * 1000 / delta) : 0;
                    lastUp = uploaded;
                    lastTick = now;
                }
                try {
                    Thread.sleep(400);
                } catch (InterruptedException e) {
                    break;
                }
            }
            seeding = false;
            job.speed = 0;
        }

        boolean allHave() {
            synchronized (claimLock) {
                return verified >= pieceCount;
            }
        }

        InetSocketAddress nextPeer() {
            synchronized (peers) {
                List<InetSocketAddress> free = new ArrayList<InetSocketAddress>();
                for (InetSocketAddress peer : peers) {
                    if (!dialed.contains(peer) && !dead.contains(peer)) {
                        free.add(peer);
                    }
                }
                if (free.isEmpty()) {
                    return null;
                }
                InetSocketAddress pick = free.get(
                        new Random().nextInt(free.size()));
                dialed.add(pick);
                return pick;
            }
        }

        void announceAll(final int event) {
            for (final String tracker : torrent.trackers) {
                Bg.thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            List<InetSocketAddress> found = announce(tracker, torrent.infoHash,
                                    Math.max(0, torrent.totalLength - job.done), event,
                                    uploaded, downloaded);
                            if (found != null && !found.isEmpty()) {
                                peers.addAll(found);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }, "em-tracker").start();
            }
        }

        void startWorker(final InetSocketAddress address) {
            activeWorkers++;
            Bg.thread(new Runnable() {
                @Override
                public void run() {
                    boolean shook = false;
                    try {
                        shook = work(address);
                    } catch (Throwable ignored) {
                    } finally {
                        activeWorkers--;
                        dialed.remove(address);
                        // A peer that never answered the handshake is dead; do not
                        // keep a worker busy on it again for the rest of this job.
                        if (!shook) {
                            dead.add(address);
                        }
                    }
                }
            }, "em-peer").start();
        }

        void stopWorkers() {
            stop = true;
        }

        private int claimPiece(BitSet peerHas) {
            synchronized (claimLock) {
                for (int i = 0; i < pieceCount; i++) {
                    if (!haveBits.get(i) && !claimed[i] && peerHas.get(i)) {
                        claimed[i] = true;
                        return i;
                    }
                }
            }
            return -1;
        }

        private void releasePiece(int index) {
            synchronized (claimLock) {
                if (index >= 0 && index < pieceCount && !haveBits.get(index)) {
                    claimed[index] = false;
                }
            }
        }

        private void send(OutputStream out, byte[] message) throws IOException {
            synchronized (out) {
                out.write(message);
                out.flush();
            }
        }

        private byte[] message(int id, byte[] payload) {
            byte[] out = new byte[5 + payload.length];
            out[0] = (byte) ((payload.length + 1) >>> 24);
            out[1] = (byte) ((payload.length + 1) >>> 16);
            out[2] = (byte) ((payload.length + 1) >>> 8);
            out[3] = (byte) (payload.length + 1);
            out[4] = (byte) id;
            System.arraycopy(payload, 0, out, 5, payload.length);
            return out;
        }

        private boolean work(InetSocketAddress address) throws IOException {
            Socket socket = new Socket();
            RandomAccessFile unused = null;
            try {
                socket.connect(address, 7000);
                socket.setSoTimeout(12000);
                socket.setTcpNoDelay(true);
                OutputStream out = socket.getOutputStream();
                DataInputStream din = new DataInputStream(
                        new BufferedInputStream(socket.getInputStream()));
                byte[] handshake = new byte[68];
                handshake[0] = 19;
                byte[] protocol = "BitTorrent protocol".getBytes("US-ASCII");
                System.arraycopy(protocol, 0, handshake, 1, 19);
                // Set the extension bit (byte 5, 0x10) and DHT bit (byte 7, 0x01).
                handshake[25] = 0x10;
                handshake[27] = 0x01;
                System.arraycopy(torrent.infoHash, 0, handshake, 28, 20);
                System.arraycopy(PEER_ID, 0, handshake, 48, 20);
                send(out, handshake);
                byte[] reply = new byte[68];
                din.readFully(reply);
                if ((reply[0] & 0xff) != 19) {
                    return false;
                }
                for (int i = 0; i < 20; i++) {
                    if (reply[28 + i] != torrent.infoHash[i]) {
                        return false;
                    }
                }
                socket.setSoTimeout(45000);
                BitSet peerHas = new BitSet(pieceCount);
                // Show the peer which pieces we already hold, so it can ask for them
                // while the download runs and while the finished torrent seeds.
                byte[] mineBits = new byte[(pieceCount + 7) / 8];
                boolean anyMine = false;
                synchronized (claimLock) {
                    for (int i = haveBits.nextSetBit(0); i >= 0; i = haveBits.nextSetBit(i + 1)) {
                        if (i < pieceCount) {
                            mineBits[i / 8] |= (byte) (0x80 >>> (i % 8));
                            anyMine = true;
                        }
                    }
                }
                if (anyMine) {
                    send(out, message(5, mineBits));
                }
                if (allHave()) {
                    send(out, message(1, new byte[0])); // unchoke while seeding
                }
                send(out, message(2, new byte[0])); // interested
                boolean choked = true;
                PieceClaim current = null;
                while (!stop && !job.cancelled && !job.paused) {
                    if (current == null && !choked && !allHave()) {
                        int next = claimPiece(peerHas);
                        if (next < 0) {
                            if (seeding) {
                                // Keep the link open for uploads in the seed phase.
                                current = null;
                            } else {
                                // This peer has nothing we still need; leave it.
                                return true;
                            }
                        } else {
                            current = new PieceClaim();
                            current.index = next;
                            current.buffer = new byte[torrent.pieceSize(next)];
                            // Ask for every block of the piece at once; this keeps the pipe full.
                            int size = current.buffer.length;
                            for (int begin = 0; begin < size; begin += BLOCK) {
                                int length = Math.min(BLOCK, size - begin);
                                byte[] request = new byte[12];
                                ByteBuffer.wrap(request).putInt(next).putInt(begin).putInt(length);
                                send(out, message(6, request));
                            }
                        }
                    }
                    int length;
                    try {
                        length = din.readInt();
                    } catch (SocketTimeoutException timeout) {
                        if (current != null) {
                            releasePiece(current.index);
                        }
                        return true;
                    }
                    if (length <= 0 || length > 2 * 1024 * 1024) {
                        if (length == 0) {
                            continue;
                        }
                        return true;
                    }
                    int id = din.readUnsignedByte();
                    int payloadLength = length - 1;
                    if (id == 0) {
                        choked = true;
                    } else if (id == 1) {
                        choked = false;
                    } else if (id == 2) {
                        // A peer wants our pieces: let it download while we seed.
                        if (seeding || allHave()) {
                            send(out, message(1, new byte[0]));
                        }
                    } else if (id == 6 && payloadLength == 12) {
                        // A piece block another peer asked for: send it from our files.
                        int piece = din.readInt();
                        int begin = din.readInt();
                        int reqLength = din.readInt();
                        byte[] block = readPiece(piece, begin, reqLength);
                        if (block != null) {
                            upLimit.acquire(block.length);
                            byte[] payload = new byte[8 + block.length];
                            ByteBuffer.wrap(payload).putInt(piece).putInt(begin).put(block);
                            send(out, message(7, payload));
                            uploaded += block.length;
                        }
                    } else if (id == 4 && payloadLength == 4) {
                        int piece = din.readInt();
                        if (piece >= 0 && piece < pieceCount) {
                            peerHas.set(piece);
                        }
                    } else if (id == 5) {
                        byte[] bitfield = new byte[payloadLength];
                        din.readFully(bitfield);
                        for (int i = 0; i < payloadLength * 8; i++) {
                            if ((bitfield[i / 8] & (0x80 >>> (i % 8))) != 0 && i < pieceCount) {
                                peerHas.set(i);
                            }
                        }
                    } else if (id == 7 && payloadLength >= 8) {
                        int piece = din.readInt();
                        int begin = din.readInt();
                        int dataLength = payloadLength - 8;
                        if (current != null && piece == current.index && begin >= 0
                                && begin + dataLength <= current.buffer.length) {
                            din.readFully(current.buffer, begin, dataLength);
                            downLimit.acquire(dataLength);
                            downloaded += dataLength;
                            current.received += dataLength;
                            if (current.received >= current.buffer.length) {
                                boolean ok = storePiece(current.index, current.buffer);
                                if (ok) {
                                    byte[] haveMsg = new byte[4];
                                    ByteBuffer.wrap(haveMsg).putInt(current.index);
                                    try {
                                        send(out, message(4, haveMsg));
                                    } catch (Throwable ignored) {
                                    }
                                } else {
                                    releasePiece(current.index);
                                }
                                current = null;
                            }
                        } else {
                            // Skip a block we did not ask for.
                            skipFully(din, dataLength);
                        }
                    } else {
                        skipFully(din, payloadLength);
                    }
                }
                return true;
            } catch (SocketTimeoutException ignored) {
                return false;
            } catch (IOException ignored) {
                return false;
            } finally {
                if (unused != null) {
                    try {
                        unused.close();
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    socket.close();
                } catch (Throwable ignored) {
                }
            }
        }

        private void skipFully(DataInputStream in, int count) throws IOException {
            int left = count;
            byte[] scratch = new byte[Math.min(left, 65536)];
            while (left > 0) {
                int read = in.read(scratch, 0, Math.min(scratch.length, left));
                if (read <= 0) {
                    throw new IOException("closed");
                }
                left -= read;
            }
        }

        /** Reads one block of a piece we hold, for a peer that asks for it. */
        private synchronized byte[] readPiece(int index, int begin, int length) {
            if (index < 0 || index >= pieceCount || begin < 0 || length <= 0
                    || length > 65536) {
                return null;
            }
            synchronized (claimLock) {
                if (!haveBits.get(index)) {
                    return null;
                }
            }
            if (begin + length > torrent.pieceSize(index)) {
                return null;
            }
            long pieceStart = (long) index * torrent.pieceLength + begin;
            long pieceEnd = pieceStart + length;
            byte[] out = new byte[length];
            int filled = 0;
            try {
                for (int i = 0; i < torrent.files.size(); i++) {
                    Torrent.PieceFile file = torrent.files.get(i);
                    long fileStart = file.offset;
                    long fileEnd = file.offset + file.length;
                    long from = Math.max(pieceStart, fileStart);
                    long to = Math.min(pieceEnd, fileEnd);
                    if (to <= from) {
                        continue;
                    }
                    handles[i].seek(from - fileStart);
                    handles[i].readFully(out, (int) (from - pieceStart), (int) (to - from));
                    filled += (int) (to - from);
                }
            } catch (Throwable ignored) {
                return null;
            }
            return filled == length ? out : null;
        }

        private synchronized boolean storePiece(int index, byte[] buffer) {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-1").digest(buffer);
                if (!Arrays.equals(digest, torrent.pieceHash(index))) {
                    return false;
                }
                long pieceStart = (long) index * torrent.pieceLength;
                long pieceEnd = pieceStart + buffer.length;
                int written = 0;
                for (int i = 0; i < torrent.files.size(); i++) {
                    Torrent.PieceFile file = torrent.files.get(i);
                    long fileStart = file.offset;
                    long fileEnd = file.offset + file.length;
                    long from = Math.max(pieceStart, fileStart);
                    long to = Math.min(pieceEnd, fileEnd);
                    if (to <= from) {
                        continue;
                    }
                    int localStart = (int) (from - fileStart);
                    int count = (int) (to - from);
                    handles[i].seek(localStart);
                    handles[i].write(buffer, (int) (from - pieceStart), count);
                    written += count;
                }
                synchronized (claimLock) {
                    if (!haveBits.get(index)) {
                        haveBits.set(index);
                        verified++;
                        job.done += buffer.length;
                    }
                }
                saveHave(index);
                return written > 0;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    /** Simple token bucket: lets bytes through at the chosen KB/s, 0 is unlimited. */
    static final class Throttle {
        private final long bytesPerSec;
        private long nextFreeMs;

        Throttle(int kbps) {
            bytesPerSec = (long) Math.max(0, kbps) * 1024L;
        }

        void acquire(int bytes) {
            if (bytesPerSec <= 0 || bytes <= 0) {
                return;
            }
            long waitMs;
            synchronized (this) {
                long now = System.currentTimeMillis();
                if (nextFreeMs < now) {
                    nextFreeMs = now;
                }
                nextFreeMs += Math.max(1L, bytes * 1000L / bytesPerSec);
                waitMs = nextFreeMs - now - 1000L;
            }
            if (waitMs > 0) {
                try {
                    Thread.sleep(Math.min(waitMs, 2000L));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    // ------------------------------------------------------------ announce

    private static String encode(byte[] raw) {
        StringBuilder out = new StringBuilder();
        for (byte b : raw) {
            int c = b & 0xff;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~') {
                out.append((char) c);
            } else {
                out.append('%').append(String.format(Locale.US, "%02X", c));
            }
        }
        return out.toString();
    }

    static List<InetSocketAddress> announce(String tracker, byte[] infoHash, long left,
                                            int event) throws IOException {
        return announce(tracker, infoHash, left, event, 0, 0);
    }

    static List<InetSocketAddress> announce(String tracker, byte[] infoHash, long left,
                                            int event, long uploaded, long downloaded)
            throws IOException {
        if (tracker.startsWith("udp://")) {
            return announceUdp(tracker, infoHash, left, event, uploaded, downloaded);
        }
        return announceHttp(tracker, infoHash, left, event, uploaded, downloaded);
    }

    private static List<InetSocketAddress> announceHttp(String tracker, byte[] infoHash,
                                                        long left, int event,
                                                        long uploaded, long downloaded)
            throws IOException {
        String separator = tracker.indexOf('?') >= 0 ? "&" : "?";
        String eventName = event == 3 ? "started" : (event == 2 ? "completed" : "");
        String query = tracker + separator
                + "info_hash=" + encode(infoHash)
                + "&peer_id=" + encode(PEER_ID)
                + "&port=6881&uploaded=" + Math.max(0, uploaded)
                + "&downloaded=" + Math.max(0, downloaded)
                + "&left=" + Math.max(0, left)
                + "&compact=1&numwant=200"
                + (eventName.length() > 0 ? "&event=" + eventName : "");
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(query).openConnection();
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent", "EverythingMoe/1.0");
            connection.setRequestProperty("Accept-Encoding", "gzip");
            if (connection.getResponseCode() != 200) {
                return null;
            }
            InputStream in = connection.getInputStream();
            if ("gzip".equalsIgnoreCase(connection.getContentEncoding())) {
                in = new GZIPInputStream(in);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while (out.size() < 4 * 1024 * 1024
                    && (read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            in.close();
            Map<String, Object> response = Bencode.map(Bencode.decode(out.toByteArray()));
            List<InetSocketAddress> found = new ArrayList<InetSocketAddress>();
            Object peers = response.get("peers");
            if (peers instanceof byte[]) {
                byte[] compact = (byte[]) peers;
                for (int i = 0; i + 6 <= compact.length; i += 6) {
                    try {
                        InetAddress ip = InetAddress.getByAddress(
                                Arrays.copyOfRange(compact, i, i + 4));
                        int port = ((compact[i + 4] & 0xff) << 8) | (compact[i + 5] & 0xff);
                        if (port > 0) {
                            found.add(new InetSocketAddress(ip, port));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            } else if (peers instanceof List) {
                for (Object item : Bencode.list(peers)) {
                    Map<String, Object> peer = Bencode.map(item);
                    String ip = Bencode.string(peer.get("ip"));
                    long port = Bencode.number(peer.get("port"), 0);
                    if (ip.length() > 0 && port > 0 && port <= 65535) {
                        try {
                            found.add(new InetSocketAddress(InetAddress.getByName(ip), (int) port));
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
            return found;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static List<InetSocketAddress> announceUdp(String tracker, byte[] infoHash,
                                                       long left, int event,
                                                       long uploaded, long downloaded)
            throws IOException {
        String rest = tracker.substring("udp://".length());
        int slash = rest.indexOf('/');
        if (slash >= 0) {
            rest = rest.substring(0, slash);
        }
        int colon = rest.lastIndexOf(':');
        if (colon <= 0) {
            return null;
        }
        String host = rest.substring(0, colon);
        int port;
        try {
            port = Integer.parseInt(rest.substring(colon + 1));
        } catch (NumberFormatException e) {
            return null;
        }
        DatagramSocket socket = null;
        try {
            InetAddress address = InetAddress.getByName(host);
            socket = new DatagramSocket();
            socket.setSoTimeout(6000);
            int transaction = new Random().nextInt();
            ByteBuffer connectOut = ByteBuffer.allocate(16);
            connectOut.putLong(0x41727101980L).putInt(0).putInt(transaction);
            socket.send(new DatagramPacket(connectOut.array(), 16, address, port));
            byte[] response = new byte[4096];
            DatagramPacket packet = new DatagramPacket(response, response.length);
            socket.receive(packet);
            ByteBuffer connectIn = ByteBuffer.wrap(response, 0, packet.getLength());
            if (connectIn.capacity() < 16 || connectIn.getInt() != 0
                    || connectIn.getInt() != transaction) {
                return null;
            }
            long connectionId = connectIn.getLong();
            int transaction2 = new Random().nextInt();
            int eventCode = event == 3 ? 2 : (event == 2 ? 1 : 0);
            ByteBuffer announceOut = ByteBuffer.allocate(98);
            announceOut.putLong(connectionId).putInt(1).putInt(transaction2)
                    .put(infoHash).put(PEER_ID)
                    .putLong(Math.max(0, uploaded)).putLong(Math.max(0, left))
                    .putLong(Math.max(0, downloaded))
                    .putInt(eventCode).putInt(0).putInt(new Random().nextInt())
                    .putInt(-1).putShort((short) 6881);
            socket.send(new DatagramPacket(announceOut.array(), 98, address, port));
            packet = new DatagramPacket(response, response.length);
            socket.receive(packet);
            ByteBuffer announceIn = ByteBuffer.wrap(response, 0, packet.getLength());
            if (announceIn.capacity() < 20 || announceIn.getInt() != 1
                    || announceIn.getInt() != transaction2) {
                return null;
            }
            announceIn.getInt(); // interval
            announceIn.getInt(); // leechers
            announceIn.getInt(); // seeders
            List<InetSocketAddress> found = new ArrayList<InetSocketAddress>();
            while (announceIn.remaining() >= 6) {
                byte[] ipBytes = new byte[4];
                announceIn.get(ipBytes);
                int peerPort = announceIn.getShort() & 0xffff;
                if (peerPort > 0) {
                    try {
                        found.add(new InetSocketAddress(InetAddress.getByAddress(ipBytes), peerPort));
                    } catch (Throwable ignored) {
                    }
                }
            }
            return found;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (socket != null) {
                socket.close();
            }
        }
    }

    // ------------------------------------------------------------- publish

    private static String mimeOf(String name) {
        String mime = MediaFile.mime(name);
        if (mime != null && !mime.equals("application/octet-stream")) {
            return mime;
        }
        String ext = MediaFile.extension(name);
        String mapped = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return mapped == null ? "application/octet-stream" : mapped;
    }

    /** Copies the finished files into public Downloads under the torrent's name. */
    private static void publish(Context context, Downloads.Job job, Torrent torrent,
                                File dataDir, String[] relativePaths) throws IOException {
        String root = torrent.safeName();
        int main = 0;
        for (int i = 0; i < torrent.files.size(); i++) {
            if (torrent.files.get(i).length > torrent.files.get(main).length) {
                main = i;
            }
        }
        Uri mainUri = null;
        String mainName = root;
        if (Build.VERSION.SDK_INT >= 29) {
            for (int i = 0; i < torrent.files.size(); i++) {
                String relative = relativePaths[i];
                File source = new File(dataDir, relative);
                if (!source.exists()) {
                    continue;
                }
                int slash = relative.lastIndexOf('/');
                String folder = slash > 0 ? relative.substring(0, slash) : "";
                String fileName = slash >= 0 ? relative.substring(slash + 1) : relative;
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(fileName));
                values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/" + root
                                + (folder.length() > 0 ? "/" + folder : ""));
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri target = context.getContentResolver().insert(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (target == null) {
                    throw new IOException("Could not create " + fileName + " in Downloads");
                }
                OutputStream out = context.getContentResolver().openOutputStream(target);
                if (out == null) {
                    throw new IOException("Could not write " + fileName + " to Downloads");
                }
                copy(source, out);
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                context.getContentResolver().update(target, done, null, null);
                if (i == main) {
                    mainUri = target;
                    mainName = fileName;
                }
            }
        } else {
            File base = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), root);
            for (int i = 0; i < torrent.files.size(); i++) {
                File source = new File(dataDir, relativePaths[i]);
                if (!source.exists()) {
                    continue;
                }
                File target = new File(base, relativePaths[i]);
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IOException("Could not create the torrent folders");
                }
                FileOutputStream out = new FileOutputStream(target);
                copy(source, out);
                android.media.MediaScannerConnection.scanFile(context,
                        new String[]{target.getAbsolutePath()}, null, null);
                if (i == main) {
                    mainUri = Uri.fromFile(target);
                    mainName = target.getName();
                }
            }
        }
        if (mainUri == null) {
            throw new IOException("No file was saved from the torrent");
        }
        job.savedUri = mainUri.toString();
        job.savedName = mainName;
        job.mime = mimeOf(mainName);
    }

    private static void copy(File source, OutputStream out) throws IOException {
        FileInputStream in = new FileInputStream(source);
        try {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
            try {
                out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    static void deleteTree(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteTree(child);
                }
            }
        }
        file.delete();
    }
}
