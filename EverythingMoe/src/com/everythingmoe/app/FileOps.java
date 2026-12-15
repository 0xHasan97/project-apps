package com.everythingmoe.app;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Copying, moving and deleting real files and folders on the phone and the card. */
final class FileOps {

    private FileOps() {
    }

    static boolean copy(File source, File target) {
        if (source == null || target == null || !source.exists()) {
            return false;
        }
        try {
            if (source.isDirectory()) {
                if (!target.exists() && !target.mkdirs()) {
                    return false;
                }
                File[] kids = source.listFiles();
                if (kids != null) {
                    for (File kid : kids) {
                        if (!copy(kid, new File(target, kid.getName()))) {
                            return false;
                        }
                    }
                }
                return true;
            }
            File parent = target.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return false;
            }
            InputStream in = new FileInputStream(source);
            OutputStream out = new FileOutputStream(target);
            try {
                byte[] buffer = new byte[65536];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
                out.flush();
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
            if (source.length() != target.length()) {
                target.delete();
                return false;
            }
            target.setLastModified(source.lastModified());
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    static boolean delete(File source) {
        if (source == null || !source.exists()) {
            return false;
        }
        try {
            if (source.isDirectory()) {
                File[] kids = source.listFiles();
                if (kids != null) {
                    for (File kid : kids) {
                        delete(kid);
                    }
                }
            }
            return source.delete();
        } catch (Throwable e) {
            return false;
        }
    }

    static boolean move(File source, File target) {
        if (source == null || target == null || !source.exists()) {
            return false;
        }
        try {
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            if (source.renameTo(target)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (copy(source, target)) {
            if (delete(source)) {
                return true;
            }
            delete(target);
        }
        return false;
    }
}
