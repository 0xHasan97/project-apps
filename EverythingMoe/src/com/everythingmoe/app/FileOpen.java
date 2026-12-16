package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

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
        FileViewerActivity.open(activity, uri, safeName, type, file);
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
