package com.everythingmoe.app;

import android.content.ClipData;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.graphics.drawable.Icon;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.provider.MediaStore;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Selected-row actions of My Files. */
final class MyFilesActions {

    private final MyFilesActivity host;

    MyFilesActions(MyFilesActivity host) {
        this.host = host;
    }

    List<MyFilesActivity.Row> selectedRows() {
        List<MyFilesActivity.Row> out = new ArrayList<MyFilesActivity.Row>();
        for (MyFilesActivity.Row r : host.rows) {
            if (host.selected.contains(r.key)) {
                out.add(r);
            }
        }
        return out;
    }

    void afterChange(int message) {
        host.selected.clear();
        host.selecting = false;
        host.entriesStale = true;
        host.photosStale = true;
        host.installedPkgs = null;
        if (message != 0) {
            Toast.makeText(host, message, Toast.LENGTH_SHORT).show();
        }
        host.render();
    }

    Uri shareUri(MyFilesActivity.Row r) {
        if (r.type == MyFilesActivity.ROW_PHOTO && r.photo != null) {
            return r.photo.uri();
        }
        if (r.type == MyFilesActivity.ROW_ENTRY && r.entry != null) {
            return r.entry.uri;
        }
        if (r.path != null && r.path.length() > 0) {
            return uriForPath(r.path);
        }
        return null;
    }

    Uri uriForPath(String path) {
        MyFilesActivity.Entry known = host.byPath.get(path);
        if (known != null) {
            return known.uri;
        }
        Cursor c = null;
        try {
            c = host.getContentResolver().query(FilesPane.filesUri(),
                    new String[]{MediaStore.Files.FileColumns._ID},
                    MediaStore.Files.FileColumns.DATA + "=?", new String[]{path}, null);
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                Uri uri = ContentUris.withAppendedId(FilesPane.filesUri(), id);
                MyFilesActivity.Entry e = new MyFilesActivity.Entry();
                e.path = path;
                e.uri = uri;
                host.byPath.put(path, e);
                return uri;
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return null;
    }

    String mimeOf(MyFilesActivity.Row r) {
        if (r.mime != null && r.mime.length() > 0) {
            return r.mime;
        }
        String guess = MediaFile.mime(r.name);
        return guess == null || guess.length() == 0 ? "*/*" : guess;
    }

    File sourceFileFor(MyFilesActivity.Row r) {
        if (r.type == MyFilesActivity.ROW_FOLDER || r.type == MyFilesActivity.ROW_FILE) {
            return r.file;
        }
        if (r.path != null && r.path.length() > 0) {
            return new File(r.path);
        }
        return null;
    }

    void shareSelected() {
        List<MyFilesActivity.Row> sel = selectedRows();
        ArrayList<Uri> uris = new ArrayList<Uri>();
        String mime = null;
        boolean same = true;
        for (MyFilesActivity.Row r : sel) {
            if (r.type == MyFilesActivity.ROW_FOLDER) {
                continue;
            }
            Uri uri = shareUri(r);
            if (uri == null) {
                continue;
            }
            uris.add(uri);
            String m = mimeOf(r);
            if (mime == null) {
                mime = m;
            } else if (!mime.equals(m)) {
                same = false;
            }
        }
        if (uris.isEmpty()) {
            Toast.makeText(host, "Nothing to share here", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            boolean many = uris.size() > 1;
            Intent send = new Intent(many ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
            send.setType(same && mime != null && mime.length() > 0 ? mime : "*/*");
            if (many) {
                send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            } else {
                send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            }
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            host.startActivity(Intent.createChooser(send, "Share"));
        } catch (Throwable t) {
            Toast.makeText(host, "No app here can share these files", Toast.LENGTH_SHORT).show();
        }
    }

    void tagsSheet() {
        Menus.sheet(host, "Tags", MyFilesActivity.TAG_NAMES, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                List<MyFilesActivity.Row> sel = selectedRows();
                for (MyFilesActivity.Row r : sel) {
                    Set<String> gone = new HashSet<String>();
                    for (String tag : host.tags) {
                        int cut = tag.lastIndexOf('|');
                        if (cut > 0 && tag.substring(0, cut).equals(r.key)) {
                            gone.add(tag);
                        }
                    }
                    host.tags.removeAll(gone);
                    if (which >= 0 && which < MyFilesActivity.TAG_COLORS.length) {
                        host.tags.add(r.key + "|" + which);
                    }
                }
                host.saveTags();
                host.render();
            }
        });
    }

    int tagIndex(String key) {
        for (String tag : host.tags) {
            int cut = tag.lastIndexOf('|');
            if (cut > 0 && tag.substring(0, cut).equals(key)) {
                try {
                    int index = Integer.parseInt(tag.substring(cut + 1));
                    if (index >= 0 && index < MyFilesActivity.TAG_COLORS.length) {
                        return index;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return -1;
    }

    File transferStart() {
        if (host.dir != null && host.dir.isDirectory()) {
            return host.dir;
        }
        File root = AllFiles.phoneRoot();
        return root != null ? root : new File("/storage/emulated/0");
    }

    void transferSelected(final boolean move) {
        final List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        FolderPicker.show(host, move ? "Move to" : "Copy to",
                move ? "Move here" : "Copy here", transferStart(), new FolderPicker.Picked() {
                    @Override
                    public void at(File folder) {
                        doTransfer(sel, folder, move);
                    }
                });
    }

    void doTransfer(final List<MyFilesActivity.Row> sel, final File dest, final boolean move) {
        if (dest == null) {
            return;
        }
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                int done = 0;
                List<String> scanned = new ArrayList<String>();
                for (MyFilesActivity.Row r : sel) {
                    if (r.type == MyFilesActivity.ROW_APP) {
                        continue;
                    }
                    try {
                        File source = sourceFileFor(r);
                        File target = MyFilesUtil.uniqueTarget(dest, r.name);
                        boolean ok = false;
                        if (source != null && source.exists()) {
                            ok = move ? FileOps.move(source, target) : FileOps.copy(source, target);
                        } else {
                            Uri uri = shareUri(r);
                            if (uri != null && copyUriToFile(uri, target)) {
                                ok = true;
                                if (move) {
                                    try {
                                        host.getContentResolver().delete(uri, null, null);
                                    } catch (Throwable ignored) {
                                    }
                                }
                            }
                        }
                        if (ok) {
                            done++;
                            scanned.add(target.getAbsolutePath());
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (!scanned.isEmpty()) {
                    try {
                        MediaScannerConnection.scanFile(host,
                                scanned.toArray(new String[0]), null, null);
                    } catch (Throwable ignored) {
                    }
                }
                final int count = done;
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        host.selected.clear();
                        host.selecting = false;
                        host.entriesStale = true;
                        host.photosStale = true;
                        host.installedPkgs = null;
                        if (count > 0) {
                            Toast.makeText(host,
                                    (move ? "Moved " : "Copied ") + count
                                            + (count == 1 ? " item" : " items"),
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(host,
                                    "Nothing could be " + (move ? "moved" : "copied")
                                            + ". Turn on all files access for other folders.",
                                    Toast.LENGTH_LONG).show();
                        }
                        host.render();
                    }
                });
            }
        }, "em-myfiles-transfer").start();
    }


    boolean copyUriToFile(Uri uri, File target) {
        InputStream in = null;
        OutputStream out = null;
        try {
            File parent = target.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return false;
            }
            in = host.getContentResolver().openInputStream(uri);
            if (in == null) {
                return false;
            }
            out = new FileOutputStream(target);
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            out.flush();
            return target.length() > 0;
        } catch (Throwable t) {
            return false;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable ignored) {
            }
            try {
                if (out != null) {
                    out.close();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    void deleteSelected() {
        final List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        Menus.confirm(host, "Delete " + sel.size() + (sel.size() == 1 ? " item?" : " items?"),
                "They are removed from the phone, not just from this list.", "Delete",
                new Runnable() {
                    @Override
                    public void run() {
                        int done = 0;
                        for (MyFilesActivity.Row r : sel) {
                            try {
                                if (r.type == MyFilesActivity.ROW_FOLDER || r.type == MyFilesActivity.ROW_FILE) {
                                    if (r.file != null && FileOps.delete(r.file)) {
                                        done++;
                                    }
                                } else if (r.type == MyFilesActivity.ROW_PHOTO && r.photo != null) {
                                    if (host.getContentResolver().delete(r.photo.uri(), null, null) > 0) {
                                        done++;
                                    }
                                } else if (r.type == MyFilesActivity.ROW_ENTRY && r.entry != null) {
                                    if (host.getContentResolver().delete(r.entry.uri, null, null) > 0) {
                                        done++;
                                    }
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                        int failed = sel.size() - done;
                        host.selected.clear();
                        host.selecting = false;
                        host.entriesStale = true;
                        host.photosStale = true;
                        host.installedPkgs = null;
                        if (failed > 0) {
                            Toast.makeText(host,
                                    "Deleted " + done + ", Android refused " + failed,
                                    Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(host,
                                    "Deleted " + done + (done == 1 ? " item" : " items"),
                                    Toast.LENGTH_SHORT).show();
                        }
                        host.render();
                    }
                });
    }

    void copySelected() {
        List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        host.clip = new ArrayList<MyFilesActivity.Row>(sel);
        host.pickerMove = false;
        host.pickerStage = MyFilesActivity.PICK_DEVICE;
        host.render();
        host.scroll.scrollTo(0, 0);
    }

    void moveSelected() {
        List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        host.clip = new ArrayList<MyFilesActivity.Row>(sel);
        host.pickerMove = true;
        host.pickerStage = MyFilesActivity.PICK_DEVICE;
        host.render();
        host.scroll.scrollTo(0, 0);
    }

    void pasteClipboard() {
        if (host.clip.isEmpty() || host.pickerDir == null) {
            host.cancelPicker();
            return;
        }
        final List<MyFilesActivity.Row> items = new ArrayList<MyFilesActivity.Row>(host.clip);
        final boolean move = host.pickerMove;
        final File dest = host.pickerDir;
        host.pickerStage = MyFilesActivity.PICK_NONE;
        host.pickerMove = false;
        host.clip = new ArrayList<MyFilesActivity.Row>();
        host.selected.clear();
        host.selecting = false;
        host.render();
        doTransfer(items, dest, move);
    }

    void moreSheet() {
        Menus.sheet(host, host.selected.size() + " selected", MyFilesActivity.MORE_ITEMS, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    transferSelected(false);
                } else if (which == 1) {
                    detailsSelected();
                } else if (which == 2) {
                    compressSelected();
                } else if (which == 3) {
                    renameSelected();
                } else if (which == 4) {
                    lockSelected();
                } else if (which == 5) {
                    openWithSelected();
                } else if (which == 6) {
                    shortcutSelected();
                }
            }
        });
    }

    void detailsSelected() {
        List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        if (sel.size() == 1) {
            showDetails(sel.get(0));
            return;
        }
        long total = 0;
        for (MyFilesActivity.Row r : sel) {
            total += Math.max(0, r.size);
        }
        Menus.message(host, sel.size() + " items selected",
                "Total size: " + MediaFile.size(total));
    }

    void showDetails(MyFilesActivity.Row r) {
        if (r.type == MyFilesActivity.ROW_PHOTO && r.photo != null) {
            Photos.details(host, r.photo);
            return;
        }
        StringBuilder body = new StringBuilder();
        body.append("Name  ").append(r.name).append('\n');
        if (r.size > 0) {
            body.append("Size  ").append(MediaFile.size(r.size)).append('\n');
        }
        if (r.date > 0) {
            body.append("Date  ").append(new SimpleDateFormat("d MMM yyyy, HH:mm",
                    Locale.getDefault()).format(new Date(r.date))).append('\n');
        }
        if (r.type == MyFilesActivity.ROW_FOLDER) {
            body.append("Kind  Folder\n");
        } else {
            String mime = mimeOf(r);
            body.append("Type  ").append(mime).append('\n');
            String ext = MediaFile.extension(r.name).toUpperCase(Locale.US);
            body.append("Format  ").append(ext.length() == 0 ? "none" : ext).append('\n');
        }
        if (r.path != null && r.path.length() > 0) {
            body.append("Path  ").append(r.path).append('\n');
        }
        if (r.pkg != null && r.pkg.length() > 0) {
            body.append("Package  ").append(r.pkg).append('\n');
        }
        Menus.message(host, r.name, body.toString().trim());
    }

    void compressSelected() {
        final List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        final String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(new Date());
        final File outDir = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "EverythingMoe");
        final File target = new File(outDir, "Compressed_" + stamp + ".zip");
        Toast.makeText(host, "Compressing " + sel.size()
                + (sel.size() == 1 ? " item" : " items") + "\u2026", Toast.LENGTH_SHORT).show();
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String error = "";
                File tempDir = new File(host.getCacheDir(), "zip_" + stamp);
                List<File> temps = new ArrayList<File>();
                try {
                    List<File> sources = new ArrayList<File>();
                    int n = 1;
                    for (MyFilesActivity.Row r : sel) {
                        if (r.type == MyFilesActivity.ROW_APP) {
                            continue;
                        }
                        File source = sourceFileFor(r);
                        if (source != null && source.exists()) {
                            sources.add(source);
                            continue;
                        }
                        Uri uri = shareUri(r);
                        if (uri == null) {
                            continue;
                        }
                        if (!tempDir.exists() && !tempDir.mkdirs()) {
                            break;
                        }
                        File tmp = new File(tempDir, n++ + "_" + MediaFiles.sanitise(r.name));
                        if (copyUriToFile(uri, tmp)) {
                            sources.add(tmp);
                            temps.add(tmp);
                        }
                    }
                    if (sources.isEmpty()) {
                        error = "No files could be read";
                    } else {
                        if (!outDir.exists()) {
                            outDir.mkdirs();
                        }
                        Archives.zip(sources, target);
                        ok = true;
                    }
                } catch (Throwable e) {
                    error = e.getMessage() == null ? "Compress failed" : e.getMessage();
                }
                for (File t : temps) {
                    t.delete();
                }
                tempDir.delete();
                final boolean done = ok;
                final String reason = error;
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (done) {
                            try {
                                MediaScannerConnection.scanFile(host,
                                        new String[]{target.getAbsolutePath()}, null, null);
                            } catch (Throwable ignored) {
                            }
                            Toast.makeText(host,
                                    "Saved Download/EverythingMoe/" + target.getName(),
                                    Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(host,
                                    "Could not compress: " + reason, Toast.LENGTH_LONG).show();
                        }
                        host.entriesStale = true;
                        host.render();
                    }
                });
            }
        }, "em-myfiles-zip").start();
    }

    void renameSelected() {
        List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.size() != 1) {
            Toast.makeText(host, "Pick one item to rename", Toast.LENGTH_SHORT).show();
            return;
        }
        final MyFilesActivity.Row r = sel.get(0);
        if (r.type == MyFilesActivity.ROW_APP) {
            Toast.makeText(host, "Apps cannot be renamed here", Toast.LENGTH_SHORT).show();
            return;
        }
        String base = r.name;
        int dot = base.lastIndexOf('.');
        final String ext = dot > 0 ? base.substring(dot) : "";
        String stem = dot > 0 ? base.substring(0, dot) : base;
        Menus.prompt(host, "Rename", "New name", stem, "Rename", new Menus.Text() {
            @Override
            public void done(String value) {
                String clean = value == null ? "" : value.trim();
                if (clean.length() == 0) {
                    return;
                }
                String full = MediaFile.extension(clean).length() == 0 ? clean + ext : clean;
                boolean ok = false;
                try {
                    if (r.type == MyFilesActivity.ROW_PHOTO && r.photo != null) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.Images.Media.DISPLAY_NAME, full);
                        ok = host.getContentResolver().update(r.photo.uri(), values, null, null) > 0;
                    } else if (r.type == MyFilesActivity.ROW_ENTRY && r.entry != null) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.Files.FileColumns.DISPLAY_NAME, full);
                        ok = host.getContentResolver().update(r.entry.uri, values, null, null) > 0;
                    } else if (r.file != null) {
                        File to = new File(r.file.getParentFile(), MediaFiles.sanitise(full));
                        if (!to.exists()) {
                            ok = r.file.renameTo(to);
                            if (ok && r.type == MyFilesActivity.ROW_FILE) {
                                MediaScannerConnection.scanFile(host,
                                        new String[]{r.file.getAbsolutePath(),
                                                to.getAbsolutePath()}, null, null);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                    ok = false;
                }
                if (ok) {
                    afterChange(0);
                } else {
                    Toast.makeText(host,
                            "Could not rename it. Pick another name or turn on all files access.",
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    void lockSelected() {
        List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        for (MyFilesActivity.Row r : sel) {
            host.locked.add(r.key);
        }
        host.saveLocked();
        host.selected.clear();
        host.selecting = false;
        host.entriesStale = true;
        host.photosStale = true;
        host.render();
        Toast.makeText(host, "Locked. Find it in \u22ee \u203a Locked files.",
                Toast.LENGTH_LONG).show();
    }

    void openWithSelected() {
        List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.size() != 1) {
            Toast.makeText(host, "Pick one file to open", Toast.LENGTH_SHORT).show();
            return;
        }
        MyFilesActivity.Row r = sel.get(0);
        if (r.type == MyFilesActivity.ROW_FOLDER) {
            Toast.makeText(host, "Folders cannot be opened in another app",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (r.type == MyFilesActivity.ROW_APP) {
            host.appSheet(r);
            return;
        }
        Uri uri = shareUri(r);
        if (uri == null) {
            Toast.makeText(host, "This file cannot be opened in another app",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, mimeOf(r));
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            host.startActivity(Intent.createChooser(view, "Open with"));
        } catch (Throwable t) {
            Toast.makeText(host, "No app on this phone opens this file",
                    Toast.LENGTH_SHORT).show();
        }
    }

    void shortcutSelected() {
        List<MyFilesActivity.Row> sel = selectedRows();
        if (sel.size() != 1) {
            Toast.makeText(host, "Pick one item for the shortcut", Toast.LENGTH_SHORT).show();
            return;
        }
        final MyFilesActivity.Row r = sel.get(0);
        if (Build.VERSION.SDK_INT < 26) {
            Toast.makeText(host, "Shortcuts need Android 8 or newer", Toast.LENGTH_SHORT).show();
            return;
        }
        if (r.type == MyFilesActivity.ROW_APP || r.type == MyFilesActivity.ROW_FOLDER) {
            Toast.makeText(host, "Pick a file for the shortcut", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = shareUri(r);
        if (uri == null) {
            Toast.makeText(host, "This item cannot be pinned", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            ShortcutManager manager = host.getSystemService(ShortcutManager.class);
            if (manager == null || !manager.isRequestPinShortcutSupported()) {
                Toast.makeText(host, "This phone does not support pinned shortcuts",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            Intent launch = new Intent(host, MyFilesActivity.class);
            launch.setAction(Intent.ACTION_MAIN);
            launch.putExtra("shortcutUri", uri.toString());
            launch.putExtra("shortcutMime", mimeOf(r));
            launch.putExtra("shortcutName", r.name);
            Bitmap image = null;
            if (r.type == MyFilesActivity.ROW_PHOTO && r.photo != null) {
                image = Photos.decode(host, r.photo.uri(), 128);
            }
            Icon icon = image != null ? Icon.createWithBitmap(image)
                    : Icon.createWithResource(host, R.mipmap.ic_launcher);
            String label = r.name.length() > 24 ? r.name.substring(0, 24) : r.name;
            ShortcutInfo info = new ShortcutInfo.Builder(host,
                    "mf_" + Math.abs(r.key.hashCode()))
                    .setShortLabel(label)
                    .setIcon(icon)
                    .setIntent(launch)
                    .build();
            PendingIntent pin = PendingIntent.getActivity(host, 0, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            manager.requestPinShortcut(info, pin.getIntentSender());
            Toast.makeText(host, "Shortcut requested", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(host, "Could not create the shortcut", Toast.LENGTH_SHORT).show();
        }
    }

    void lockedSheet() {
        if (host.locked.isEmpty()) {
            Menus.message(host, "Locked files",
                    "No locked files. Long-press items, open More and pick Lock to hide "
                            + "them here.");
            return;
        }
        host.ensureEntries();
        final List<String> keys = new ArrayList<String>(host.locked);
        String[] names = new String[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            names[i] = lockedName(keys.get(i));
        }
        Menus.sheet(host, "Locked files", names, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                final String key = keys.get(which);
                Menus.confirm(host, "Unlock " + lockedName(key) + "?",
                        "It shows up in the lists again.", "Unlock", new Runnable() {
                            @Override
                            public void run() {
                                host.locked.remove(key);
                                host.saveLocked();
                                host.selected.clear();
                                host.selecting = false;
                                host.render();
                            }
                        });
            }
        });
    }

    String lockedName(String key) {
        if (key.startsWith("f:")) {
            File f = new File(key.substring(2));
            return f.getName();
        }
        if (key.startsWith("p:")) {
            host.ensurePhotos();
            for (Photos.Photo p : host.photos) {
                if (("p:" + p.id).equals(key)) {
                    return p.name;
                }
            }
            return "Photo";
        }
        if (key.startsWith("e:")) {
            host.ensureEntries();
            for (MyFilesActivity.Entry e : host.entries) {
                if (("e:" + e.id).equals(key)) {
                    return e.name;
                }
            }
            return "File";
        }
        return key;
    }
}
