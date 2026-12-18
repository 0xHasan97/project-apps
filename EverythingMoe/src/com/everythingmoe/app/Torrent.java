package com.everythingmoe.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One parsed .torrent: its name, trackers, pieces and the files it stands for. */
final class Torrent {

    static final class PieceFile {
        String path = "";
        long length;
        long offset;
    }

    String name = "";
    String comment = "";
    String createdBy = "";
    byte[] infoHash;
    long pieceLength;
    byte[] pieces = new byte[0];
    long totalLength;
    final List<PieceFile> files = new ArrayList<PieceFile>();
    final List<String> trackers = new ArrayList<String>();

    int pieceCount() {
        return pieces.length / 20;
    }

    int pieceSize(int index) {
        long start = (long) index * pieceLength;
        return (int) Math.min(pieceLength, totalLength - start);
    }

    byte[] pieceHash(int index) {
        byte[] hash = new byte[20];
        System.arraycopy(pieces, index * 20, hash, 0, 20);
        return hash;
    }

    static Torrent read(byte[] data) throws IOException {
        Object decoded = Bencode.decode(data);
        Map<String, Object> root = Bencode.map(decoded);
        if (root.isEmpty()) {
            throw new IOException("This is not a valid torrent file");
        }
        Map<String, Object> info = Bencode.map(root.get("info"));
        if (info.isEmpty()) {
            throw new IOException("The torrent has no file information");
        }
        Torrent torrent = new Torrent();
        torrent.name = Bencode.string(info.get("name"));
        if (torrent.name.length() == 0) {
            torrent.name = "torrent";
        }
        torrent.pieceLength = Bencode.number(info.get("piece length"), 0);
        Object pieces = info.get("pieces");
        if (pieces instanceof byte[]) {
            torrent.pieces = (byte[]) pieces;
        }
        if (torrent.pieceLength <= 0 || torrent.pieces.length < 20) {
            throw new IOException("The torrent has no piece list");
        }
        // Single-file torrents carry length on info; multi-file carry a files list.
        if (info.containsKey("length")) {
            PieceFile one = new PieceFile();
            one.path = torrent.name;
            one.length = Bencode.number(info.get("length"), 0);
            one.offset = 0;
            torrent.files.add(one);
            torrent.totalLength = one.length;
        } else {
            long offset = 0;
            for (Object item : Bencode.list(info.get("files"))) {
                Map<String, Object> entry = Bencode.map(item);
                long length = Bencode.number(entry.get("length"), 0);
                StringBuilder path = new StringBuilder();
                for (Object part : Bencode.list(entry.get("path"))) {
                    if (path.length() > 0) {
                        path.append('/');
                    }
                    path.append(Bencode.string(part));
                }
                PieceFile file = new PieceFile();
                file.path = path.length() == 0 ? "file" : path.toString();
                file.length = length;
                file.offset = offset;
                torrent.files.add(file);
                offset += length;
            }
            torrent.totalLength = offset;
        }
        if (torrent.files.isEmpty() || torrent.totalLength <= 0) {
            throw new IOException("The torrent lists no files");
        }
        torrent.comment = Bencode.string(root.get("comment"));
        torrent.createdBy = Bencode.string(root.get("created by"));
        Object announce = root.get("announce");
        if (announce instanceof byte[]) {
            addTracker(torrent, Bencode.string(announce));
        }
        for (Object tier : Bencode.list(root.get("announce-list"))) {
            for (Object one : Bencode.list(tier)) {
                addTracker(torrent, Bencode.string(one));
            }
        }
        byte[] infoBytes = Bencode.rawValue(data, "info");
        if (infoBytes == null) {
            throw new IOException("The torrent has no info block");
        }
        try {
            torrent.infoHash = MessageDigest.getInstance("SHA-1").digest(infoBytes);
        } catch (Exception e) {
            throw new IOException("Could not hash the torrent");
        }
        return torrent;
    }

    /** Builds a torrent from the bencoded info dictionary a magnet link resolves to. */
    static Torrent fromInfo(byte[] infoBytes, String fallbackName, List<String> extraTrackers)
            throws IOException {
        if (infoBytes == null || infoBytes.length == 0) {
            throw new IOException("The torrent details are empty");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write("d4:info".getBytes("US-ASCII"));
        out.write(infoBytes);
        out.write('e');
        Torrent torrent = read(out.toByteArray());
        if (torrent.name.length() == 0 || torrent.name.equals("torrent")) {
            String fallback = fallbackName == null ? "" : fallbackName.trim();
            if (fallback.length() > 0) {
                torrent.name = fallback;
            }
        }
        if (extraTrackers != null) {
            for (String tracker : extraTrackers) {
                addTracker(torrent, tracker);
            }
        }
        return torrent;
    }

    private static void addTracker(Torrent torrent, String url) {
        String clean = url == null ? "" : url.trim();
        if (clean.length() == 0) {
            return;
        }
        String low = clean.toLowerCase(Locale.US);
        // WebRTC (wss) trackers only talk to browsers; the app needs udp or http.
        if (!low.startsWith("udp://") && !low.startsWith("http://")
                && !low.startsWith("https://")) {
            return;
        }
        if (!torrent.trackers.contains(clean)) {
            torrent.trackers.add(clean);
        }
    }

    static Torrent read(File file) throws IOException {
        if (file == null || !file.exists()) {
            throw new IOException("The torrent file is gone");
        }
        if (file.length() > 16L * 1024 * 1024) {
            throw new IOException("This file is too large to be a torrent");
        }
        FileInputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return read(out.toByteArray());
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    String safeName() {
        String clean = name.replace('/', '_').replace('\\', '_').replace(':', '_')
                .replace('*', '_').replace('?', '_').replace('"', '_').replace('<', '_')
                .replace('>', '_').replace('|', '_').trim();
        if (clean.length() == 0 || clean.equals(".") || clean.equals("..")) {
            return "torrent-download";
        }
        return clean.length() > 100 ? clean.substring(0, 100) : clean;
    }
}
