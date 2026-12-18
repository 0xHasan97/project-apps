package com.everythingmoe.app;

import android.app.Activity;
import android.content.ContentValues;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Creates a new, empty document of one of the types the viewer edits - text, Word, Excel,
 * PowerPoint or PDF - inside Download/EverythingMoe, using a small valid starter file so
 * the result opens in the app and in the usual desktop apps.
 */
final class NewDocs {

    static final String[] EXT = {"txt", "docx", "xlsx", "pptx", "pdf"};
    static final String[] LABEL = {"Text document (.txt)", "Word document (.docx)",
            "Excel workbook (.xlsx)", "PowerPoint presentation (.pptx)",
            "PDF document (.pdf)"};

    interface Done {
        void created(Uri uri, String name, String mime, File file);
    }

    private NewDocs() {
    }

    static void create(final Activity activity, final String ext, String rawName,
                       final Done done) {
        String base = clean(rawName);
        if (base.length() == 0) {
            base = "Untitled";
        }
        String lower = base.toLowerCase(Locale.US);
        if (lower.endsWith("." + ext)) {
            base = base.substring(0, base.length() - ext.length() - 1).trim();
            if (base.length() == 0) {
                base = "Untitled";
            }
        }
        final String title = base;
        final String fileName = base + "." + ext;
        final String mime = mimeFor(ext);
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                Uri uri = null;
                File file = null;
                try {
                    byte[] data = body(ext, title);
                    if (Build.VERSION.SDK_INT >= 29) {
                        uri = writeMediaStore(activity, fileName, mime, data);
                    }
                    if (uri == null) {
                        file = writeFolder(activity, fileName, data);
                    }
                } catch (Throwable e) {
                    uri = null;
                    file = null;
                }
                final Uri madeUri = uri;
                final File madeFile = file;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing() || activity.isDestroyed()) {
                            return;
                        }
                        if (madeUri == null && madeFile == null) {
                            Toast.makeText(activity, "Could not create " + fileName,
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (done != null) {
                            done.created(madeUri, fileName, mime, madeFile);
                        }
                    }
                });
            }
        }, "em-new-doc").start();
    }

    private static byte[] body(String ext, String title) throws Exception {
        if (ext.equals("docx") || ext.equals("xlsx") || ext.equals("pptx")) {
            return Office.create(ext, title);
        }
        if (ext.equals("pdf")) {
            return PdfCreate.create(title);
        }
        return new byte[0];
    }

    private static Uri writeMediaStore(Activity activity, String fileName, String mime,
                                       byte[] data) throws Exception {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/EverythingMoe");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri target = activity.getContentResolver().insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (target == null) {
            return null;
        }
        OutputStream out = activity.getContentResolver().openOutputStream(target);
        if (out == null) {
            activity.getContentResolver().delete(target, null, null);
            return null;
        }
        try {
            out.write(data);
        } finally {
            out.close();
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        activity.getContentResolver().update(target, done, null, null);
        return target;
    }

    private static File writeFolder(Activity activity, String fileName, byte[] data)
            throws Exception {
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "EverythingMoe");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new java.io.IOException("no folder");
        }
        final File target = new File(dir, fileName);
        FileOutputStream out = new FileOutputStream(target);
        try {
            out.write(data);
        } finally {
            out.close();
        }
        try {
            MediaScannerConnection.scanFile(activity, new String[]{target.getAbsolutePath()},
                    null, null);
        } catch (Throwable ignored) {
        }
        return target;
    }

    private static String mimeFor(String ext) {
        if (ext.equals("txt")) {
            return "text/plain";
        }
        if (ext.equals("pdf")) {
            return "application/pdf";
        }
        if (ext.equals("docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        if (ext.equals("xlsx")) {
            return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }
        return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
    }

    /** Strips characters a file name cannot carry. */
    private static String clean(String raw) {
        String value = raw == null ? "" : raw.trim();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?' || c == '"'
                    || c == '<' || c == '>' || c == '|' || c < 32) {
                out.append(' ');
            } else {
                out.append(c);
            }
        }
        String cleaned = out.toString().trim();
        while (cleaned.startsWith(".")) {
            cleaned = cleaned.substring(1).trim();
        }
        return cleaned.length() > 80 ? cleaned.substring(0, 80).trim() : cleaned;
    }
}
