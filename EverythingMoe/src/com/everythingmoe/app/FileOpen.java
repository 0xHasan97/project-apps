package com.everythingmoe.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * One doorway for every file the app lists. Sound and video play in the app's players,
 * pictures in its picture viewer, and every other kind of file opens in the in-app file
 * viewer, never in another app and never just a message.
 */
final class FileOpen {

    private FileOpen() {
    }

    static String size(long bytes) {
        if (bytes <= 0) {
            return "0 B";
        }
        return MediaFile.size(bytes);
    }

    static boolean isImage(String name) {
        String ext = MediaFile.extension(name);
        return ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png")
                || ext.equals("webp") || ext.equals("gif") || ext.equals("bmp")
                || ext.equals("heic") || ext.equals("heif") || ext.equals("avif")
                || ext.equals("tif") || ext.equals("tiff") || ext.equals("ico");
    }

    static void open(Activity activity, File file) {
        if (file == null) {
            return;
        }
        open(activity, Uri.fromFile(file), MediaFile.mime(file.getName()), file.getName(), file);
    }

    static void open(Activity activity, Uri uri, String mime, String name) {
        open(activity, uri, mime, name, null);
    }

    static void open(Activity activity, Uri uri, String mime, String name, File file) {
        if (uri == null) {
            return;
        }
        String safeName = name == null ? "" : name;
        String type = mime == null ? "" : mime;
        // Trust the real stream type first: an Opus track saved in a .webm file is
        // sound, even though .webm normally holds video.
        boolean playsVideo = type.startsWith("video/");
        boolean playsAudio = type.startsWith("audio/");
        if (!playsVideo && !playsAudio) {
            playsVideo = MediaFile.isVideo(safeName);
            playsAudio = !playsVideo && MediaFile.isAudio(safeName);
        }
        if (playsVideo) {
            play(activity, uri, safeName, type, true, file);
            return;
        }
        if (playsAudio) {
            play(activity, uri, safeName, type, false, file);
            return;
        }
        if (type.startsWith("image/") || isImage(safeName)) {
            if (file != null) {
                ImageViewerActivity.open(activity, file);
            } else {
                ImageViewerActivity.open(activity, uri.toString(), safeName);
            }
            return;
        }
        if (MediaFile.extension(safeName).equals("torrent")
                || type.toLowerCase(Locale.US).contains("bittorrent")) {
            TorrentActivity.open(activity, uri, safeName, file);
            return;
        }
        if (MediaFile.extension(safeName).equals("apk")
                || type.toLowerCase(Locale.US).contains("package-archive")) {
            install(activity, uri, file);
            return;
        }
        FileViewerActivity.open(activity, uri, safeName, type, file);
    }

    /** Hands an APK to Android's own installer instead of reading it as an archive. */
    private static void install(final Activity activity, final Uri uri, final File file) {
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                try {
                    File target = UpdateProvider.fileFor(activity);
                    File dir = target.getParentFile();
                    if (dir != null && !dir.exists()) {
                        dir.mkdirs();
                    }
                    java.io.InputStream in = null;
                    if ("content".equals(uri.getScheme())) {
                        in = activity.getContentResolver().openInputStream(uri);
                    }
                    if (in == null) {
                        File source = file != null ? file : new File(uri.getPath());
                        in = new java.io.FileInputStream(source);
                    }
                    java.io.FileOutputStream out = new java.io.FileOutputStream(target);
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
                        out.close();
                    }
                    ok = true;
                } catch (Throwable ignored) {
                }
                final boolean copied = ok;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing() || activity.isDestroyed()) {
                            return;
                        }
                        if (!copied) {
                            Toast.makeText(activity, "This APK could not be opened for install",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (android.os.Build.VERSION.SDK_INT >= 26
                                && !activity.getPackageManager().canRequestPackageInstalls()) {
                            Toast.makeText(activity,
                                    "Allow installs from this app, then tap the APK again",
                                    Toast.LENGTH_LONG).show();
                            try {
                                Intent allow = new Intent(
                                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + activity.getPackageName()));
                                allow.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                activity.startActivity(allow);
                            } catch (Throwable ignored) {
                            }
                            return;
                        }
                        // A package installer session hands the APK straight to Android's
                        // installer instead of the "Open with" chooser on phones that have
                        // extra APK tools installed.
                        try {
                            android.content.pm.PackageInstaller installer =
                                    activity.getPackageManager().getPackageInstaller();
                            android.content.pm.PackageInstaller.SessionParams params =
                                    new android.content.pm.PackageInstaller.SessionParams(
                                            android.content.pm.PackageInstaller.SessionParams
                                                    .MODE_FULL_INSTALL);
                            int id = installer.createSession(params);
                            android.content.pm.PackageInstaller.Session session =
                                    installer.openSession(id);
                            try {
                                java.io.OutputStream out = session.openWrite(
                                        "update.apk", 0, UpdateProvider.fileFor(activity).length());
                                java.io.InputStream in = new java.io.FileInputStream(
                                        UpdateProvider.fileFor(activity));
                                try {
                                    byte[] buffer = new byte[65536];
                                    int read;
                                    while ((read = in.read(buffer)) != -1) {
                                        out.write(buffer, 0, read);
                                    }
                                    out.flush();
                                } finally {
                                    in.close();
                                    session.fsync(out);
                                    out.close();
                                }
                            } finally {
                                session.close();
                            }
                            Intent result = new Intent(activity, UpdateInstallReceiver.class)
                                    .setAction(AppUpdater.ACTION_INSTALL_RESULT);
                            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                            if (android.os.Build.VERSION.SDK_INT >= 31) {
                                flags |= PendingIntent.FLAG_MUTABLE;
                            }
                            PendingIntent callback = PendingIntent.getBroadcast(
                                    activity, id, result, flags);
                            session.commit(callback.getIntentSender());
                            return;
                        } catch (Throwable ignored) {
                        }
                        Intent view = new Intent(Intent.ACTION_VIEW);
                        view.setDataAndType(UpdateProvider.uriFor(activity),
                                "application/vnd.android.package-archive");
                        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_ACTIVITY_NEW_TASK);
                        try {
                            activity.startActivity(view);
                        } catch (Throwable e) {
                            Toast.makeText(activity,
                                    "No installer is available on this phone",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        }, "em-apk-install").start();
    }

    private static void play(Activity activity, Uri uri, String name, String mime,
            boolean video, File file) {
        List<MediaItem> queue = new ArrayList<MediaItem>();
        int index = 0;
        if (file != null) {
            final File current = file;
            List<File> siblings = new ArrayList<File>();
            File parent = file.getParentFile();
            File[] all = null;
            if (parent != null) {
                try {
                    all = parent.listFiles();
                } catch (Throwable ignored) {
                }
            }
            if (all != null) {
                for (File one : all) {
                    if (one.isFile() && (video ? MediaFile.isVideo(one.getName())
                            : MediaFile.isAudio(one.getName()))) {
                        siblings.add(one);
                    }
                }
            }
            Collections.sort(siblings, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            if (!siblings.contains(current)) {
                siblings.add(0, current);
            }
            for (File one : siblings) {
                MediaItem made = MediaItem.fromUri(activity, Uri.fromFile(one));
                if (made == null) {
                    continue;
                }
                made.video = video;
                made.mime = MediaFile.mime(one.getName());
                if (one.getAbsolutePath().equals(current.getAbsolutePath())) {
                    index = queue.size();
                }
                queue.add(made);
            }
        }
        MediaItem item;
        if (queue.isEmpty()) {
            item = MediaItem.fromUri(activity, uri);
            if (item == null) {
                return;
            }
            item.video = video;
            if (item.mime.length() == 0 || mime.length() > 0) {
                item.mime = mime;
            }
            if (item.name.length() == 0) {
                item.name = name;
                item.title = MediaFile.title(name);
            }
            queue.add(item);
            index = 0;
        } else {
            item = queue.get(index);
        }
        Player.setQueue(queue, index);
        Intent intent = new Intent(activity, video ? VideoPlayerActivity.class
                : MusicPlayerActivity.class);
        intent.putExtra("key", item.key());
        if (!video) {
            intent.putExtra("restart", true);
        }
        if (item.path == null || item.path.length() == 0) {
            intent.putExtra("uri", uri.toString());
        }
        activity.startActivity(intent);
    }
}
