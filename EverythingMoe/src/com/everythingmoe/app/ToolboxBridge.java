package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * The EMTool JavaScript bridge used by the offline toolbox. Kept out of the activity so
 * the WebView host only worries about serving the local bundle; this class owns the
 * token checks, streaming writes and Downloads/EverythingMoe destinations.
 *
 * With "Ask where to save" on, the chunks go to a cache temp file and the host opens
 * Android's create-document picker. The picked file is written from the temp file.
 */
final class ToolboxBridge {

    private final OfflineToolboxWebActivity host;
    private OutputStream out;
    private Uri mediaUri;
    private File fileTarget;
    private File tempTarget;
    private String displayName = "";
    private String mime = "application/octet-stream";
    // A finished temp save that waits for the create-document picker result.
    private File pendingTemp;
    private String pendingName = "";
    private String pendingMime = "application/octet-stream";

    ToolboxBridge(OfflineToolboxWebActivity host) {
        this.host = host;
    }

    @JavascriptInterface
    public synchronized boolean beginSave(String name, String type, String token) {
        if (!host.validToken(token) || !host.touchedRecently()) {
            return false;
        }
        abortQuietly();
        displayName = safeName(name, type);
        mime = (type == null || type.length() == 0) ? "application/octet-stream" : type;
        if (Extras.toolboxAskSave(host)) {
            try {
                File dir = new File(host.getCacheDir(), "saved");
                if (!dir.isDirectory() && !dir.mkdirs()) {
                    return false;
                }
                File temp = new File(dir, "save-" + System.currentTimeMillis() + ".bin");
                tempTarget = temp;
                out = new BufferedOutputStream(new FileOutputStream(temp), 65536);
                return true;
            } catch (Throwable e) {
                abortQuietly();
                return false;
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                Uri target = createMedia("Download/EverythingMoe");
                if (target == null) {
                    target = createMedia(Environment.DIRECTORY_DOWNLOADS);
                }
                if (target == null) {
                    return false;
                }
                OutputStream stream = host.getContentResolver().openOutputStream(target);
                if (stream == null) {
                    host.getContentResolver().delete(target, null, null);
                    return false;
                }
                mediaUri = target;
                out = new BufferedOutputStream(stream, 65536);
                return true;
            }
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "EverythingMoe");
            if (!dir.exists() && !dir.mkdirs()) {
                return false;
            }
            File target = uniqueFile(dir, displayName);
            fileTarget = target;
            displayName = target.getName();
            out = new BufferedOutputStream(new FileOutputStream(target), 65536);
            return true;
        } catch (Throwable e) {
            abortQuietly();
            return false;
        }
    }

    @JavascriptInterface
    public synchronized boolean writeSaveChunk(String base64, String token) {
        if (!host.validToken(token) || out == null) {
            return false;
        }
        try {
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            out.write(bytes);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    @JavascriptInterface
    public synchronized String finishSave(String token) {
        if (!host.validToken(token) || out == null) {
            return "ERR:Nothing to save";
        }
        try {
            out.flush();
            out.close();
            out = null;
            final String saved = displayName;
            final String openMime = mime;
            if (tempTarget != null) {
                final File temp = tempTarget;
                tempTarget = null;
                pendingTemp = temp;
                pendingName = saved;
                pendingMime = openMime;
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (host.isFinishing()) {
                            return;
                        }
                        host.startSavePicker(saved, openMime);
                    }
                });
                return saved;
            }
            final Uri savedUri = mediaUri;
            final File savedFile = fileTarget;
            if (mediaUri != null && Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                host.getContentResolver().update(mediaUri, done, null, null);
                mediaUri = null;
            } else if (fileTarget != null) {
                MediaScannerConnection.scanFile(host.getApplicationContext(),
                        new String[]{fileTarget.getAbsolutePath()}, null, null);
                fileTarget = null;
            }
            final Uri openUri = sharedUri(savedFile, savedUri);
            host.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (host.isFinishing()) {
                        return;
                    }
                    // Offer to open the file now. For API 29+ it is a MediaStore URI;
                    // older phones hand it over through the app's FileProvider.
                    showSavedDialog(host, openUri, openMime, saved, savedFile,
                            "Saved to Downloads/EverythingMoe/" + saved);
                }
            });
            return saved;
        } catch (Throwable e) {
            abortQuietly();
            String message = e.getMessage();
            return "ERR:" + (message == null || message.length() == 0
                    ? "Could not write the file" : message);
        }
    }

    @JavascriptInterface
    public synchronized void abortSave(String token) {
        if (host.validToken(token)) {
            abortQuietly();
        }
    }

    /** The create-document picker came back; copy the temp file to the picked place. */
    void onSaveResult(int resultCode, Intent data) {
        final File temp = pendingTemp;
        final String saved = pendingName == null || pendingName.length() == 0
                ? "download" : pendingName;
        final String savedMime = pendingMime == null || pendingMime.length() == 0
                ? "application/octet-stream" : pendingMime;
        pendingTemp = null;
        pendingName = "";
        pendingMime = "application/octet-stream";
        if (temp == null) {
            return;
        }
        final Uri dest = (resultCode == Activity.RESULT_OK && data != null)
                ? data.getData() : null;
        if (dest == null) {
            temp.delete();
            Toast.makeText(host, "Save cancelled", Toast.LENGTH_SHORT).show();
            return;
        }
        Bg.io(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                InputStream in = null;
                OutputStream stream = null;
                try {
                    in = new FileInputStream(temp);
                    stream = host.getContentResolver().openOutputStream(dest);
                    if (stream != null) {
                        byte[] buffer = new byte[65536];
                        int read;
                        while ((read = in.read(buffer)) > 0) {
                            stream.write(buffer, 0, read);
                        }
                        stream.flush();
                        ok = true;
                    }
                } catch (Throwable e) {
                    ok = false;
                } finally {
                    if (stream != null) {
                        try {
                            stream.close();
                        } catch (Exception e) {
                        }
                    }
                    if (in != null) {
                        try {
                            in.close();
                        } catch (Exception e) {
                        }
                    }
                    temp.delete();
                }
                final boolean done = ok;
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (host.isFinishing()) {
                            return;
                        }
                        if (done) {
                            showSavedDialog(host, dest, savedMime, saved, null,
                                    "Saved as " + saved);
                        } else {
                            Toast.makeText(host, "Could not write the file",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });
    }

    private Uri sharedUri(File savedFile, Uri savedUri) {
        if (savedFile == null) {
            return savedUri;
        }
        try {
            return SavedFiles.uriFor(host, savedFile);
        } catch (Throwable e) {
            return Uri.fromFile(savedFile);
        }
    }

    private static void showSavedDialog(final OfflineToolboxWebActivity host,
            final Uri openUri, final String openMime, final String saved,
            final File savedFile, final String message) {
        new AlertDialog.Builder(host)
                .setTitle("Saved")
                .setMessage(message)
                .setPositiveButton("Open", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (openUri != null) {
                            FileOpen.open(host, openUri, openMime, saved, savedFile);
                        }
                    }
                })
                .setNegativeButton("Done", null)
                .show();
    }

    @JavascriptInterface
    public void showError(final String message, String token) {
        if (!host.validToken(token)) {
            return;
        }
        host.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                String text = message == null ? "" : message;
                if (text.length() > 160) {
                    text = text.substring(0, 160) + "\u2026";
                }
                Toast.makeText(host, "Could not save: " + text, Toast.LENGTH_LONG).show();
            }
        });
    }

    @JavascriptInterface
    public void copyText(String text, String token) {
        if (!host.validToken(token)) {
            return;
        }
        try {
            android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) host.getSystemService(
                            android.content.Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("Toolbox",
                        text == null ? "" : text));
            }
        } catch (Throwable ignored) {
        }
    }

    private Uri createMedia(String relativePath) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        try {
            return host.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    values);
        } catch (Throwable e) {
            return null;
        }
    }

    private void abortQuietly() {
        if (out != null) {
            try {
                out.close();
            } catch (Throwable ignored) {
            }
            out = null;
        }
        if (mediaUri != null) {
            try {
                host.getContentResolver().delete(mediaUri, null, null);
            } catch (Throwable ignored) {
            }
            mediaUri = null;
        }
        if (fileTarget != null) {
            try {
                fileTarget.delete();
            } catch (Throwable ignored) {
            }
            fileTarget = null;
        }
        if (tempTarget != null) {
            try {
                tempTarget.delete();
            } catch (Throwable e) {
            }
            tempTarget = null;
        }
    }

    private static String safeName(String name, String mime) {
        String clean = name == null ? "" : name;
        int slash = Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\'));
        if (slash >= 0) {
            clean = clean.substring(slash + 1);
        }
        StringBuilder safe = new StringBuilder();
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (c < 32 || c == '<' || c == '>' || c == ':' || c == '"' || c == '|'
                    || c == '?' || c == '*') {
                safe.append('_');
            } else {
                safe.append(c);
            }
        }
        clean = safe.toString().trim();
        while (clean.startsWith(".")) {
            clean = clean.substring(1);
        }
        if (clean.length() == 0) {
            clean = "download";
        }
        if (clean.length() > 120) {
            clean = clean.substring(0, 120);
        }
        if (clean.indexOf('.') < 0) {
            clean += extensionFor(mime);
        }
        return clean;
    }

    private static String extensionFor(String mime) {
        String type = mime == null ? "" : mime.toLowerCase(Locale.US);
        int semi = type.indexOf(';');
        if (semi >= 0) {
            type = type.substring(0, semi);
        }
        if (type.equals("image/png")) return ".png";
        if (type.equals("image/jpeg")) return ".jpg";
        if (type.equals("image/gif")) return ".gif";
        if (type.equals("image/webp")) return ".webp";
        if (type.equals("image/svg+xml")) return ".svg";
        if (type.equals("image/x-icon")) return ".ico";
        if (type.equals("application/pdf")) return ".pdf";
        if (type.equals("application/zip")) return ".zip";
        if (type.equals("application/json")) return ".json";
        if (type.equals("text/plain")) return ".txt";
        if (type.equals("text/csv")) return ".csv";
        if (type.equals("video/mp4")) return ".mp4";
        if (type.equals("video/webm")) return ".webm";
        if (type.equals("audio/mpeg")) return ".mp3";
        if (type.equals("audio/wav") || type.equals("audio/x-wav")) return ".wav";
        return "";
    }

    private static File uniqueFile(File dir, String name) {
        File target = new File(dir, name);
        if (!target.exists()) {
            return target;
        }
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i < 500; i++) {
            File next = new File(dir, stem + " (" + i + ")" + ext);
            if (!next.exists()) {
                return next;
            }
        }
        return new File(dir, System.currentTimeMillis() + "-" + name);
    }
}
