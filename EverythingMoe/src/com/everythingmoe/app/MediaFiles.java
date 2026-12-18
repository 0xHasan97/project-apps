package com.everythingmoe.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * What a media list must do to a file it shows: open it in another app, rename it, delete
 * it, or edit it in place. Each works on the address the file has, which is either a
 * plain path on the card or a row in the system media store.
 */
final class MediaFiles {

    private MediaFiles() {
    }

    /** True when this app may change the bytes of the file, so it can be renamed. */
    static boolean writable(MediaItem item) {
        return item != null && item.path != null && item.path.length() > 0;
    }

    static void share(Activity activity, MediaItem item) {
        try {
            android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND);
            send.setType(MediaFile.mime(item.name));
            send.putExtra(android.content.Intent.EXTRA_STREAM, item.uri);
            send.putExtra(android.content.Intent.EXTRA_TITLE, item.title);
            send.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(android.content.Intent.createChooser(send,
                    "Share " + item.name));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, "Nothing here can share a file", Toast.LENGTH_SHORT).show();
        } catch (Throwable e) {
            Toast.makeText(activity, "This file cannot be shared", Toast.LENGTH_SHORT).show();
        }
    }

    static void openWith(Activity activity, MediaItem item) {
        try {
            android.content.Intent view = new android.content.Intent(android.content.Intent.ACTION_VIEW);
            view.setDataAndType(item.uri, MediaFile.mime(item.name));
            view.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(view);
        } catch (Throwable e) {
            Toast.makeText(activity, "No other app opens this file", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Deletes the file itself, not just its entry: the media store row, the bytes on the
     * card, and any subtitle that came with it. Returns false when the system refused.
     */
    static boolean delete(Context context, MediaItem item) {
        boolean done = false;
        try {
            ContentResolver resolver = context.getContentResolver();
            if (item.uri != null && "content".equals(item.uri.getScheme())
                    && MediaStore.AUTHORITY.equals(item.uri.getAuthority())) {
                // The system deletes the row and the bytes behind it in one step.
                done = resolver.delete(item.uri, null, null) > 0;
            }
            if (!done && item.path != null) {
                File file = new File(item.path);
                if (file.exists()) {
                    done = file.delete();
                }
            }
            File sidecar = Subtitles.sidecar(item);
            if (sidecar != null) {
                sidecar.delete();
            }
            if (done && item.path != null) {
                MediaScannerConnection.scanFile(context, new String[]{item.path}, null, null);
            }
        } catch (Throwable ignored) {
        }
        if (done) {
            MediaItem.forget(context, item);
            Player.clearIfGone(item.key());
        }
        return done;
    }

    /**
     * Renames a file on the card. The media store catches up through a scan, so the next
     * library listing shows the new name and the old entry is gone.
     */
    static boolean rename(Context context, MediaItem item, String newName) {
        String clean = sanitise(newName);
        if (clean.length() == 0 || item.path == null) {
            return false;
        }
        File from = new File(item.path);
        if (!from.exists()) {
            return false;
        }
        if (MediaFile.extension(clean).length() == 0) {
            String ext = MediaFile.extension(from.getName());
            if (ext.length() > 0) {
                clean = clean + "." + ext;
            }
        }
        File to = new File(from.getParentFile(), clean);
        if (to.exists()) {
            return false;
        }
        boolean done = from.renameTo(to);
        if (done) {
            MediaScannerConnection.scanFile(context,
                    new String[]{from.getAbsolutePath(), to.getAbsolutePath()}, null, null);
            MediaItem.forget(context, item);
            if (Player.current != null && Player.current.key().equals(item.key())) {
                Player.clearIfGone(item.key());
            }
        }
        return done;
    }

    /**
     * Copies a picked subtitle next to the video. Each pick keeps its own name (made
     * unique when needed), so several subtitle files can be loaded at the same time.
     */
    static File importSubtitle(Context context, MediaItem item, Uri source) {
        try {
            String name = item.title.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
            if (name.length() == 0) {
                name = "subtitle";
            }
            String ext = "srt";
            Cursor cursor = context.getContentResolver().query(source,
                    new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null) {
                try {
                    if (cursor.moveToFirst() && !cursor.isNull(0)) {
                        String picked = cursor.getString(0);
                        String pickedExt = MediaFile.extension(picked);
                        if (pickedExt.length() > 0) {
                            ext = pickedExt;
                        }
                        int dot = picked.lastIndexOf('.');
                        String stem = (dot > 0 ? picked.substring(0, dot) : picked)
                                .replaceAll("[\\\\/:*?\"<>|]", "_").trim();
                        if (stem.length() > 0) {
                            name = stem.length() > 80 ? stem.substring(0, 80).trim() : stem;
                        }
                    }
                } finally {
                    cursor.close();
                }
            }
            File folder = item.path != null ? new File(item.path).getParentFile()
                    : new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "EverythingMoe");
            if (folder == null || (!folder.exists() && !folder.mkdirs())) {
                return null;
            }
            File target = new File(folder, name + "." + ext);
            int suffix = 2;
            while (target.exists() && target.length() > 0) {
                target = new File(folder, name + "-" + suffix + "." + ext);
                suffix++;
            }
            InputStream in = context.getContentResolver().openInputStream(source);
            if (in == null) {
                return null;
            }
            OutputStream out = new FileOutputStream(target);
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            out.close();
            in.close();
            return target;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static String sanitise(String name) {
        if (name == null) {
            return "";
        }
        String clean = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return clean.length() > 120 ? clean.substring(0, 120) : clean;
    }

    /** The row a media store uri points at, for the details sheet. */
    static String describe(MediaItem item) {
        StringBuilder out = new StringBuilder();
        out.append("Name: ").append(item.name).append('\n');
        if (item.path != null) {
            out.append("Folder: ").append(item.folderName()).append('\n');
            out.append("Path: ").append(item.path).append('\n');
        }
        if (item.size > 0) {
            out.append("Size: ").append(MediaFile.size(item.size)).append('\n');
        }
        if (item.duration > 0) {
            out.append("Length: ").append(MediaFile.clock(item.duration)).append('\n');
        }
        if (item.width > 0 && item.height > 0) {
            out.append("Size on screen: ").append(item.width).append(" \u00d7 ")
                    .append(item.height).append('\n');
        }
        if (item.added > 0) {
            out.append("Added: ").append(new java.text.SimpleDateFormat("d MMM yyyy, HH:mm",
                    java.util.Locale.getDefault()).format(new java.util.Date(item.added)))
                    .append('\n');
        }
        out.append("Format: ").append(MediaFile.extension(item.name).toUpperCase(
                java.util.Locale.US)).append('\n');
        out.append("Kind: ").append(item.video ? "Video" : "Music");
        return out.toString();
    }

    static Uri documentUri(String tree) {
        try {
            Uri uri = Uri.parse(tree);
            String id = DocumentsContract.getTreeDocumentId(uri);
            return DocumentsContract.buildDocumentUriUsingTree(uri, id);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static ParcelFileDescriptor openDescriptor(ContentResolver resolver, Uri uri) {
        try {
            return resolver.openFileDescriptor(uri, "r");
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Uri withId(Uri table, long id) {
        return ContentUris.withAppendedId(table, id);
    }

    static ClipData clip(Uri uri) {
        return ClipData.newRawUri("media", uri);
    }
}