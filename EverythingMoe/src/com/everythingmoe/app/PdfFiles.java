package com.everythingmoe.app;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Saves PDF toolbox results into Download/EverythingMoe and copies content URIs to a
 * local cache file so the PDF engine can open them. The original file is never changed.
 */
final class PdfFiles {

    static final class Saved {
        String name = "";
        Uri uri;
        File file;
    }

    private PdfFiles() {
    }

    static String baseName(String name) {
        String base = name == null ? "document" : name;
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        if (base.trim().length() == 0) {
            base = "document";
        }
        return base.trim();
    }

    static String stamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
    }

    static Saved save(Context context, String fileName, String mime, byte[] data)
            throws Exception {
        Saved saved = new Saved();
        saved.name = fileName;
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/EverythingMoe");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri target = context.getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (target != null) {
                OutputStream out = context.getContentResolver().openOutputStream(target);
                if (out == null) {
                    context.getContentResolver().delete(target, null, null);
                    throw new java.io.IOException("Could not save the file");
                }
                try {
                    out.write(data);
                } finally {
                    out.close();
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                context.getContentResolver().update(target, done, null, null);
                saved.uri = target;
                return saved;
            }
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "EverythingMoe");
        if (!dir.exists() && !dir.mkdirs()) {
            dir = new File(context.getExternalFilesDir(null), "EverythingMoe");
            if (!dir.exists() && !dir.mkdirs()) {
                throw new java.io.IOException("Could not make the save folder");
            }
        }
        File target = new File(dir, fileName);
        FileOutputStream out = new FileOutputStream(target);
        try {
            out.write(data);
        } finally {
            out.close();
        }
        saved.file = target;
        saved.uri = Uri.fromFile(target);
        try {
            android.media.MediaScannerConnection.scanFile(context,
                    new String[]{target.getAbsolutePath()}, null, null);
        } catch (Throwable e) {
            // The file is saved; only the media index update did not run.
        }
        return saved;
    }

    /** A real local file for the PDF engine; content URIs are copied to the cache. */
    static File local(Context context, Uri uri) throws Exception {
        if (uri == null) {
            throw new java.io.IOException("No PDF given");
        }
        if ("file".equals(uri.getScheme())) {
            File direct = new File(uri.getPath());
            if (direct.exists() && direct.canRead()) {
                return direct;
            }
        }
        File dir = new File(context.getCacheDir(), "pdfwork");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new java.io.IOException("No cache folder");
        }
        File temp = new File(dir, "work-" + System.nanoTime() + ".pdf");
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new java.io.IOException("Could not open the PDF");
        }
        FileOutputStream out = new FileOutputStream(temp);
        try {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            try {
                in.close();
            } catch (Throwable e) {
                temp.delete();
            }
            out.close();
        }
        return temp;
    }

    static void deleteTemp(Context context, File local) {
        if (local == null) {
            return;
        }
        try {
            File dir = new File(context.getCacheDir(), "pdfwork");
            if (local.getAbsolutePath().startsWith(dir.getAbsolutePath())) {
                local.delete();
            }
        } catch (Throwable e) {
            local.delete();
        }
    }

    /** Reads a picked document into memory, up to a safe limit for a phone. */
    static byte[] readAll(Context context, Uri uri, int limit) throws Exception {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new java.io.IOException("Could not open the file");
        }
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                if (out.size() + read > limit) {
                    throw new java.io.IOException("The file is too large");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            try {
                in.close();
            } catch (Throwable e) {
                return null;
            }
        }
    }

    /** A display name for a picked URI, or a fallback. */
    static String displayName(Context context, Uri uri, String fallback) {
        String found = null;
        try {
            android.database.Cursor cursor = context.getContentResolver().query(uri,
                    new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null,
                    null);
            if (cursor != null) {
                try {
                    if (cursor.moveToFirst()) {
                        int at = cursor.getColumnIndex(
                                android.provider.OpenableColumns.DISPLAY_NAME);
                        if (at >= 0) {
                            found = cursor.getString(at);
                        }
                    }
                } finally {
                    cursor.close();
                }
            }
        } catch (Throwable e) {
            found = null;
        }
        if (found == null || found.length() == 0) {
            found = fallback;
        }
        return found;
    }

    /** Keeps a byte array close at hand for callers that only need the file bytes. */
    static byte[] bytes(File file) throws Exception {
        FileInputStream in = new FileInputStream(file);
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }
}
