package com.everythingmoe.app;

import com.github.junrar.Archive;
import com.github.junrar.rarfile.FileHeader;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * Reads the three archive kinds the app opens in place: zip (and jar/apk) with
 * commons-compress, rar with junrar and 7z with commons-compress. Each one can be
 * listed and extracted, one entry at a time or all at once. Password-protected RAR
 * and ZipCrypto ZIP archives open when the caller passes the password; AES ZIP is
 * refused with a clear message.
 */
final class Archives {

    private static final int MAX_LIST = 4000;

    static final class Item {
        String name = "";
        long size = -1;
        long date;
        boolean dir;
    }

    interface Sink {
        /** Opens the output for an entry; the caller closes it after writing. */
        OutputStream open(String name) throws Exception;
    }

    /** The archive needs a password, or the password given was not the right one. */
    static final class NeedsPassword extends Exception {
        final boolean wrong;

        NeedsPassword(boolean wrong, Throwable cause) {
            super(wrong ? "wrong password" : "password required", cause);
            this.wrong = wrong;
        }
    }

    private Archives() {
    }

    static boolean isArchive(String ext) {
        return ext.equals("zip") || ext.equals("jar") || ext.equals("apk")
                || ext.equals("rar") || ext.equals("7z");
    }

    // ------------------------------------------------------------------ listing

    static List<Item> list(File source, String ext) throws Exception {
        return list(source, ext, null);
    }

    static List<Item> list(File source, String ext, String password) throws Exception {
        List<Item> items = new ArrayList<Item>();
        if (ext.equals("rar")) {
            Archive archive = openRar(source, password);
            try {
                if (archive.isPasswordProtected() && empty(password)) {
                    throw new NeedsPassword(false, null);
                }
                for (FileHeader header : archive.getFileHeaders()) {
                    if (items.size() >= MAX_LIST) {
                        break;
                    }
                    Item item = new Item();
                    item.name = header.getFileName();
                    item.size = header.getFullUnpackSize();
                    item.dir = header.isDirectory();
                    try {
                        if (!item.dir && header.getMTime() != null) {
                            item.date = header.getMTime().getTime();
                        }
                    } catch (Throwable ignored) {
                    }
                    items.add(item);
                }
            } catch (NeedsPassword e) {
                throw e;
            } catch (Exception e) {
                if (e instanceof com.github.junrar.exception.RarException) {
                    if (looksLikePassword(e)) {
                        throw new NeedsPassword(!empty(password), e);
                    }
                }
                throw e;
            } finally {
                try {
                    archive.close();
                } catch (Throwable ignored) {
                }
            }
            return items;
        }
        if (ext.equals("7z")) {
            SevenZFile seven = openSeven(source, password);
            try {
                SevenZArchiveEntry entry;
                while ((entry = seven.getNextEntry()) != null && items.size() < MAX_LIST) {
                    Item item = new Item();
                    item.name = entry.getName();
                    item.size = entry.getSize();
                    item.dir = entry.isDirectory();
                    try {
                        java.util.Date when = entry.getLastModifiedDate();
                        if (when != null) {
                            item.date = when.getTime();
                        }
                    } catch (Throwable ignored) {
                    }
                    items.add(item);
                }
            } catch (Exception e) {
                if (looksLikePassword(e)) {
                    throw new NeedsPassword(!empty(password), e);
                }
                throw e;
            } finally {
                try {
                    seven.close();
                } catch (Throwable ignored) {
                }
            }
            return items;
        }
        org.apache.commons.compress.archivers.zip.ZipFile zip = openZip(source);
        try {
            Enumeration<ZipArchiveEntry> entries = zip.getEntries();
            ZipArchiveEntry lockedEntry = null;
            while (entries.hasMoreElements() && items.size() < MAX_LIST) {
                ZipArchiveEntry entry = entries.nextElement();
                Item item = new Item();
                item.name = entry.getName();
                item.size = entry.getSize();
                item.dir = entry.isDirectory();
                try {
                    item.date = Math.max(0, entry.getTime());
                } catch (Throwable ignored) {
                }
                items.add(item);
                if (!item.dir && encrypted(entry) && entry.getMethod() != 99
                        && lockedEntry == null) {
                    lockedEntry = entry;
                }
            }
            if (lockedEntry != null) {
                if (empty(password)) {
                    throw new NeedsPassword(false, null);
                }
                InputStream check = openZipEntry(source, zip, lockedEntry, password);
                try {
                    check.read();
                } finally {
                    closeQuietly(check);
                }
            }
        } finally {
            closeQuietly(zip);
        }
        return items;
    }

    // --------------------------------------------------------------- creating

    /**
     * Packs the given files and folders into a new zip. Every selected item keeps its
     * own name at the top of the archive; folders keep their tree.
     */
    static void zip(List<File> sources, File target) throws IOException {
        ZipOutputStream out = new ZipOutputStream(new java.io.BufferedOutputStream(
                new FileOutputStream(target)));
        try {
            byte[] buffer = new byte[32768];
            for (File source : sources) {
                addToZip(out, source, source.getName(), buffer);
            }
        } finally {
            out.close();
        }
    }

    private static void addToZip(ZipOutputStream out, File file, String name,
                                 byte[] buffer) throws IOException {
        if (file.isDirectory()) {
            ZipEntry dir = new ZipEntry(name.endsWith("/") ? name : name + "/");
            dir.setTime(file.lastModified());
            out.putNextEntry(dir);
            out.closeEntry();
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    addToZip(out, child, name + "/" + child.getName(), buffer);
                }
            }
            return;
        }
        if (!file.isFile()) {
            return;
        }
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(file.lastModified());
        out.putNextEntry(entry);
        InputStream in = new java.io.BufferedInputStream(new java.io.FileInputStream(file));
        try {
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
        } finally {
            in.close();
        }
        out.closeEntry();
    }

    // --------------------------------------------------------------- extracting

    static void extractAll(File source, String ext, Sink sink) throws Exception {
        extractAll(source, ext, null, sink);
    }

    static void extractAll(File source, String ext, String password, Sink sink)
            throws Exception {
        if (ext.equals("rar")) {
            Archive archive = openRar(source, password);
            try {
                if (archive.isPasswordProtected() && empty(password)) {
                    throw new NeedsPassword(false, null);
                }
                for (FileHeader header : archive.getFileHeaders()) {
                    if (header.isDirectory()) {
                        continue;
                    }
                    OutputStream out = sink.open(header.getFileName());
                    try {
                        archive.extractFile(header, out);
                    } catch (Exception e) {
                        if (looksLikePassword(e) || !empty(password)) {
                            throw new NeedsPassword(!empty(password), e);
                        }
                        throw e;
                    } finally {
                        closeQuietly(out);
                    }
                }
            } catch (NeedsPassword e) {
                throw e;
            } catch (Exception e) {
                if (looksLikePassword(e)) {
                    throw new NeedsPassword(!empty(password), e);
                }
                throw e;
            } finally {
                try {
                    archive.close();
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        if (ext.equals("7z")) {
            SevenZFile seven = openSeven(source, password);
            try {
                SevenZArchiveEntry entry;
                while ((entry = seven.getNextEntry()) != null) {
                    if (entry.isDirectory()) {
                        continue;
                    }
                    InputStream in = seven.getInputStream(entry);
                    OutputStream out = sink.open(entry.getName());
                    try {
                        copy(in, out);
                    } catch (Exception e) {
                        if (looksLikePassword(e)) {
                            throw new NeedsPassword(!empty(password), e);
                        }
                        throw e;
                    } finally {
                        closeQuietly(in);
                        closeQuietly(out);
                    }
                }
            } catch (NeedsPassword e) {
                throw e;
            } catch (Exception e) {
                if (looksLikePassword(e)) {
                    throw new NeedsPassword(!empty(password), e);
                }
                throw e;
            } finally {
                try {
                    seven.close();
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        org.apache.commons.compress.archivers.zip.ZipFile zip = openZip(source);
        try {
            Enumeration<ZipArchiveEntry> entries = zip.getEntries();
            while (entries.hasMoreElements()) {
                ZipArchiveEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                InputStream in = openZipEntry(source, zip, entry, password);
                OutputStream out = sink.open(entry.getName());
                try {
                    copy(in, out);
                } catch (Exception e) {
                    if (encrypted(entry)) {
                        throw new NeedsPassword(!empty(password), e);
                    }
                    throw e;
                } finally {
                    closeQuietly(in);
                    closeQuietly(out);
                }
            }
        } finally {
            closeQuietly(zip);
        }
    }

    static boolean extractOne(File source, String ext, String name, File target)
            throws Exception {
        return extractOne(source, ext, name, target, null);
    }

    static boolean extractOne(File source, String ext, String name, File target,
                              String password) throws Exception {
        if (ext.equals("rar")) {
            Archive archive = openRar(source, password);
            try {
                if (archive.isPasswordProtected() && empty(password)) {
                    throw new NeedsPassword(false, null);
                }
                for (FileHeader header : archive.getFileHeaders()) {
                    if (header.isDirectory() || !header.getFileName().equals(name)) {
                        continue;
                    }
                    FileOutputStream out = new FileOutputStream(target);
                    try {
                        archive.extractFile(header, out);
                    } catch (Exception e) {
                        if (looksLikePassword(e) || !empty(password)) {
                            throw new NeedsPassword(!empty(password), e);
                        }
                        throw e;
                    } finally {
                        closeQuietly(out);
                    }
                    return true;
                }
            } catch (NeedsPassword e) {
                throw e;
            } catch (Exception e) {
                if (looksLikePassword(e)) {
                    throw new NeedsPassword(!empty(password), e);
                }
                throw e;
            } finally {
                try {
                    archive.close();
                } catch (Throwable ignored) {
                }
            }
            return false;
        }
        if (ext.equals("7z")) {
            SevenZFile seven = openSeven(source, password);
            try {
                SevenZArchiveEntry entry;
                while ((entry = seven.getNextEntry()) != null) {
                    if (entry.isDirectory() || !entry.getName().equals(name)) {
                        continue;
                    }
                    InputStream in = seven.getInputStream(entry);
                    FileOutputStream out = new FileOutputStream(target);
                    try {
                        copy(in, out);
                    } catch (Exception e) {
                        if (looksLikePassword(e)) {
                            throw new NeedsPassword(!empty(password), e);
                        }
                        throw e;
                    } finally {
                        closeQuietly(in);
                        closeQuietly(out);
                    }
                    return true;
                }
            } catch (NeedsPassword e) {
                throw e;
            } catch (Exception e) {
                if (looksLikePassword(e)) {
                    throw new NeedsPassword(!empty(password), e);
                }
                throw e;
            } finally {
                try {
                    seven.close();
                } catch (Throwable ignored) {
                }
            }
            return false;
        }
        org.apache.commons.compress.archivers.zip.ZipFile zip = openZip(source);
        try {
            ZipArchiveEntry entry = zip.getEntry(name);
            if (entry == null || entry.isDirectory()) {
                return false;
            }
            InputStream in = openZipEntry(source, zip, entry, password);
            FileOutputStream out = new FileOutputStream(target);
            try {
                copy(in, out);
            } catch (Exception e) {
                if (encrypted(entry)) {
                    throw new NeedsPassword(!empty(password), e);
                }
                throw e;
            } finally {
                closeQuietly(in);
                closeQuietly(out);
            }
            return true;
        } finally {
            closeQuietly(zip);
        }
    }

    // -------------------------------------------------------------------- seven zip

    private static SevenZFile openSeven(File source, String password) throws Exception {
        try {
            if (empty(password)) {
                return new SevenZFile(source);
            }
            return new SevenZFile(source, password.toCharArray());
        } catch (Exception e) {
            if (needsPassword(e) || looksLikePassword(e)) {
                throw new NeedsPassword(!empty(password), e);
            }
            throw e;
        }
    }

    // -------------------------------------------------------------------- zip

    private static org.apache.commons.compress.archivers.zip.ZipFile openZip(File source)
            throws Exception {
        return org.apache.commons.compress.archivers.zip.ZipFile.builder()
                .setFile(source).get();
    }

    private static boolean encrypted(ZipArchiveEntry entry) {
        return entry.getGeneralPurposeBit() != null
                && entry.getGeneralPurposeBit().usesEncryption();
    }

    /** One entry's bytes as text: plain entries stream directly, locked ones decrypt. */
    private static InputStream openZipEntry(File source,
            org.apache.commons.compress.archivers.zip.ZipFile zip,
            ZipArchiveEntry entry, String password) throws Exception {
        if (entry.getMethod() == 99) {
            throw new IOException("aes");
        }
        if (!encrypted(entry)) {
            return zip.getInputStream(entry);
        }
        if (empty(password)) {
            throw new NeedsPassword(false, null);
        }
        // Traditional PKWARE (ZipCrypto) encryption: 12 header bytes, then the data.
        RandomAccessFile raf = new RandomAccessFile(source, "r");
        try {
            long headerAt = entry.getLocalHeaderOffset();
            raf.seek(headerAt);
            byte[] head = new byte[30];
            raf.readFully(head);
            int nameLen = (head[26] & 0xff) | ((head[27] & 0xff) << 8);
            int extraLen = (head[28] & 0xff) | ((head[29] & 0xff) << 8);
            raf.seek(headerAt + 30 + nameLen + extraLen);
            ZipCrypto crypto = new ZipCrypto(password);
            byte[] check = new byte[12];
            raf.readFully(check);
            crypto.decrypt(check, 0, 12);
            boolean descriptor = entry.getGeneralPurposeBit().usesDataDescriptor();
            if (!descriptor) {
                int expected = (int) ((entry.getCrc() >>> 24) & 0xff);
                if ((check[11] & 0xff) != expected) {
                    throw new NeedsPassword(true, null);
                }
            }
            long remaining = entry.getCompressedSize();
            if (remaining < 12) {
                remaining = raf.length() - raf.getFilePointer();
            } else {
                remaining -= 12;
            }
            InputStream raw = new ZipCryptoStream(raf, crypto, remaining);
            int method = entry.getMethod();
            if (method == 0) {
                return raw;
            }
            if (method == 8) {
                return new InflaterInputStream(raw, new Inflater(true), 65536);
            }
            throw new IOException("This ZIP uses a packing method this app cannot open");
        } catch (Exception e) {
            try {
                raf.close();
            } catch (Throwable ignored) {
            }
            throw e;
        }
    }

    private static final int[] CRC = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            int c = i;
            for (int j = 0; j < 8; j++) {
                c = (c & 1) != 0 ? (c >>> 1) ^ 0xEDB88320 : c >>> 1;
            }
            CRC[i] = c;
        }
    }

    /** The ZipCrypto key schedule, per the PKWARE APPNOTE. */
    private static final class ZipCrypto {
        private int k0 = 0x12345678;
        private int k1 = 0x23456789;
        private int k2 = 0x34567890;

        ZipCrypto(String password) {
            for (int i = 0; i < password.length(); i++) {
                update((byte) password.charAt(i));
            }
        }

        private void update(byte b) {
            k0 = CRC[(k0 ^ b) & 0xff] ^ (k0 >>> 8);
            k1 = (k1 + (k0 & 0xff)) * 134775813 + 1;
            k2 = CRC[(k2 ^ (k1 >>> 24)) & 0xff] ^ (k2 >>> 8);
        }

        void decrypt(byte[] data, int offset, int length) {
            for (int i = offset; i < offset + length; i++) {
                int temp = k2 | 2;
                int k = ((temp * (temp ^ 1)) >>> 8) & 0xff;
                byte plain = (byte) (data[i] ^ k);
                update(plain);
                data[i] = plain;
            }
        }
    }

    /** Reads encrypted bytes from the file and decrypts them as they pass. */
    private static final class ZipCryptoStream extends InputStream {
        private final RandomAccessFile file;
        private final ZipCrypto crypto;
        private long remaining;
        private final byte[] buffer = new byte[8192];
        private int at;
        private int len;

        ZipCryptoStream(RandomAccessFile file, ZipCrypto crypto, long remaining) {
            this.file = file;
            this.crypto = crypto;
            this.remaining = remaining;
        }

        private int fill() throws IOException {
            if (len > 0) {
                return len;
            }
            if (remaining <= 0) {
                return -1;
            }
            int want = (int) Math.min(buffer.length, remaining);
            int read = file.read(buffer, 0, want);
            if (read <= 0) {
                return -1;
            }
            crypto.decrypt(buffer, 0, read);
            remaining -= read;
            at = 0;
            len = read;
            return read;
        }

        @Override
        public int read() throws IOException {
            if (fill() < 0) {
                return -1;
            }
            int value = buffer[at++] & 0xff;
            len--;
            if (len == 0) {
                at = 0;
            }
            return value;
        }

        @Override
        public int read(byte[] target, int offset, int count) throws IOException {
            if (count == 0) {
                return 0;
            }
            if (fill() < 0) {
                return -1;
            }
            int take = Math.min(count, len);
            System.arraycopy(buffer, at, target, offset, take);
            at += take;
            len -= take;
            if (len == 0) {
                at = 0;
            }
            return take;
        }

        @Override
        public void close() {
            try {
                file.close();
            } catch (Throwable ignored) {
            }
        }
    }

    // -------------------------------------------------------------------- rar

    private static Archive openRar(File source, String password) throws Exception {
        Archive archive = new Archive(source);
        if (!empty(password)) {
            archive.setPassword(password);
        }
        return archive;
    }

    // ---------------------------------------------------------------- errors

    private static boolean empty(String value) {
        return value == null || value.length() == 0;
    }

    /** True when an archive failed because it is locked or the password was wrong. */
    static boolean needsPassword(Throwable e) {
        Throwable at = e;
        int depth = 0;
        while (at != null && depth++ < 8) {
            if (at instanceof NeedsPassword) {
                return true;
            }
            String className = at.getClass().getName();
            if (className.contains("PasswordRequired") || className.contains("Crypt")
                    || className.contains("Encrypted")) {
                return true;
            }
            String message = at.getMessage() == null ? ""
                    : at.getMessage().toLowerCase(Locale.US);
            if (message.contains("aes")) {
                return false;
            }
            if (message.contains("password") || message.contains("encrypt")
                    || message.contains("cannot read encrypted") || message.contains("wrong")) {
                return true;
            }
            at = at.getCause();
        }
        return false;
    }

    /** True when the archive is locked or the password given was not right. */
    static boolean locked(Throwable e) {
        return needsPassword(e) || looksLikePassword(e);
    }

    private static boolean looksLikePassword(Throwable e) {
        if (needsPassword(e)) {
            return true;
        }
        Throwable at = e;
        int depth = 0;
        while (at != null && depth++ < 8) {
            String message = at.getMessage() == null ? ""
                    : at.getMessage().toLowerCase(Locale.US);
            if (message.contains("checksum") || message.contains("bad password")
                    || message.contains("decrypt") || message.contains("crc")
                    || message.contains("invalid password") || message.contains("wrong password")
                    || message.contains("corrupt") || message.contains("header")
                    || message.contains("password") || message.contains("encrypted")) {
                return true;
            }
            at = at.getCause();
        }
        return false;
    }

    static String friendlyError(Throwable e) {
        String message = e == null ? null : e.getMessage();
        String text = message == null ? "" : message.toLowerCase(Locale.US);
        if (text.contains("aes")) {
            return "This ZIP uses AES encryption, which this app cannot open yet.";
        }
        if (needsPassword(e)) {
            return "This archive is password protected, so it cannot be opened here.";
        }
        return "This archive could not be read. It may be damaged or use a newer format.";
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536];
        int read;
        while ((read = in.read(buffer)) > 0) {
            out.write(buffer, 0, read);
        }
    }

    private static void closeQuietly(OutputStream out) {
        try {
            if (out != null) {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void closeQuietly(InputStream in) {
        try {
            if (in != null) {
                in.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void closeQuietly(org.apache.commons.compress.archivers.zip.ZipFile zip) {
        try {
            if (zip != null) {
                zip.close();
            }
        } catch (Throwable ignored) {
        }
    }
}
