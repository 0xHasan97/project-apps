package com.everythingmoe.app;

import com.github.junrar.Archive;
import com.github.junrar.rarfile.FileHeader;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads the three archive kinds the app opens in place: zip (and jar/apk) with the
 * platform zip classes, rar with junrar and 7z with commons-compress. Each one can be
 * listed and extracted, one entry at a time or all at once.
 */
final class Archives {

    private static final int MAX_LIST = 4000;

    static final class Item {
        String name = "";
        long size = -1;
        boolean dir;
    }

    interface Sink {
        /** Opens the output for an entry; the caller closes it after writing. */
        OutputStream open(String name) throws Exception;
    }

    private Archives() {
    }

    static boolean isArchive(String ext) {
        return ext.equals("zip") || ext.equals("jar") || ext.equals("apk")
                || ext.equals("rar") || ext.equals("7z");
    }

    static List<Item> list(File source, String ext) throws Exception {
        List<Item> items = new ArrayList<Item>();
        if (ext.equals("rar")) {
            Archive archive = new Archive(source);
            try {
                for (FileHeader header : archive.getFileHeaders()) {
                    if (items.size() >= MAX_LIST) {
                        break;
                    }
                    Item item = new Item();
                    item.name = header.getFileName();
                    item.size = header.getFullUnpackSize();
                    item.dir = header.isDirectory();
                    items.add(item);
                }
            } finally {
                try {
                    archive.close();
                } catch (Throwable ignored) {
                }
            }
            return items;
        }
        if (ext.equals("7z")) {
            SevenZFile seven = new SevenZFile(source);
            try {
                SevenZArchiveEntry entry;
                while ((entry = seven.getNextEntry()) != null && items.size() < MAX_LIST) {
                    Item item = new Item();
                    item.name = entry.getName();
                    item.size = entry.getSize();
                    item.dir = entry.isDirectory();
                    items.add(item);
                }
            } finally {
                try {
                    seven.close();
                } catch (Throwable ignored) {
                }
            }
            return items;
        }
        ZipFile zip = new ZipFile(source);
        try {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements() && items.size() < MAX_LIST) {
                ZipEntry entry = entries.nextElement();
                Item item = new Item();
                item.name = entry.getName();
                item.size = entry.getSize();
                item.dir = entry.isDirectory();
                items.add(item);
            }
        } finally {
            try {
                zip.close();
            } catch (Throwable ignored) {
            }
        }
        return items;
    }

    static void extractAll(File source, String ext, Sink sink) throws Exception {
        if (ext.equals("rar")) {
            Archive archive = new Archive(source);
            try {
                for (FileHeader header : archive.getFileHeaders()) {
                    if (header.isDirectory()) {
                        continue;
                    }
                    OutputStream out = sink.open(header.getFileName());
                    try {
                        archive.extractFile(header, out);
                    } finally {
                        closeQuietly(out);
                    }
                }
            } finally {
                try {
                    archive.close();
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        if (ext.equals("7z")) {
            SevenZFile seven = new SevenZFile(source);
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
                    } finally {
                        closeQuietly(out);
                    }
                }
            } finally {
                try {
                    seven.close();
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        ZipFile zip = new ZipFile(source);
        try {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                InputStream in = zip.getInputStream(entry);
                OutputStream out = sink.open(entry.getName());
                try {
                    copy(in, out);
                } finally {
                    closeQuietly(out);
                }
            }
        } finally {
            try {
                zip.close();
            } catch (Throwable ignored) {
            }
        }
    }

    static boolean extractOne(File source, String ext, String name, File target) throws Exception {
        if (ext.equals("rar")) {
            Archive archive = new Archive(source);
            try {
                for (FileHeader header : archive.getFileHeaders()) {
                    if (header.isDirectory() || !header.getFileName().equals(name)) {
                        continue;
                    }
                    FileOutputStream out = new FileOutputStream(target);
                    try {
                        archive.extractFile(header, out);
                    } finally {
                        closeQuietly(out);
                    }
                    return true;
                }
            } finally {
                try {
                    archive.close();
                } catch (Throwable ignored) {
                }
            }
            return false;
        }
        if (ext.equals("7z")) {
            SevenZFile seven = new SevenZFile(source);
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
                    } finally {
                        closeQuietly(out);
                    }
                    return true;
                }
            } finally {
                try {
                    seven.close();
                } catch (Throwable ignored) {
                }
            }
            return false;
        }
        ZipFile zip = new ZipFile(source);
        try {
            ZipEntry entry = zip.getEntry(name);
            if (entry == null || entry.isDirectory()) {
                return false;
            }
            InputStream in = zip.getInputStream(entry);
            FileOutputStream out = new FileOutputStream(target);
            try {
                copy(in, out);
            } finally {
                closeQuietly(out);
            }
            return true;
        } finally {
            try {
                zip.close();
            } catch (Throwable ignored) {
            }
        }
    }

    static String friendlyError(Throwable e) {
        String message = e == null ? null : e.getMessage();
        String text = message == null ? "" : message.toLowerCase(Locale.US);
        String className = e == null ? "" : e.getClass().getName();
        if (text.contains("password") || text.contains("encrypt")
                || className.contains("PasswordRequired") || className.contains("Crypt")) {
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
}
