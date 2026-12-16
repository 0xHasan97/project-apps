package com.everythingmoe.app;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Everything the player knows about a file, gathered once: where it lives, how big it is,
 * how long it plays, and how far into it the reader got. The scan fills the first four,
 * a played file adds the rest, and the library screen reads them all from here.
 */
final class MediaItem {

    Uri uri;
    String path;
    String name = "";
    String title = "";
    String folder = "";
    String mime = "";
    String artist = "";
    String album = "";
    long size;
    long duration;
    long added;
    int width;
    int height;
    boolean video;
    long position;
    long playedAt;
    boolean inDownloads;

    String key() {
        return path != null && path.length() > 0 ? path : uri.toString();
    }

    String folderName() {
        if (folder == null || folder.length() == 0) {
            return "Other";
        }
        int cut = Math.max(folder.lastIndexOf('/'), folder.lastIndexOf(':'));
        return cut >= 0 && cut < folder.length() - 1 ? folder.substring(cut + 1) : folder;
    }

    String detail() {
        StringBuilder out = new StringBuilder();
        if (duration > 0) {
            out.append(MediaFile.clock(duration));
        }
        if (size > 0) {
            out.append(out.length() > 0 ? "  ·  " : "").append(MediaFile.size(size));
        }
        String ext = MediaFile.extension(name);
        if (ext.length() > 0) {
            out.append(out.length() > 0 ? "  ·  " : "").append(ext.toUpperCase(Locale.US));
        }
        return out.toString();
    }

    // ------------------------------------------------------------- storage

    private static final String PREFS = "mediaLibrary";
    private static final String KEY_STATE = "state";
    private static final String KEY_FAVOURITES = "favourites";
    private static final String KEY_PLAYLISTS = "playlists";

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Where downloads land, so the library can point at the newest ones first. */
    static File downloadsFolder(Context context) {
        String tree = Downloads.folderUri(context);
        if (tree != null && tree.length() > 0) {
            return null;
        }
        return new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "EverythingMoe");
    }

    static String permissions(Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            return "android.permission.READ_MEDIA_VIDEO";
        }
        return "android.permission.READ_EXTERNAL_STORAGE";
    }

    static boolean permitted(Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            return context.checkSelfPermission("android.permission.READ_MEDIA_VIDEO")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED
                    || context.checkSelfPermission("android.permission.READ_MEDIA_AUDIO")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
        }
        if (Build.VERSION.SDK_INT >= 23) {
            return context.checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    /**
     * The phone indexes every media file it can see, so the library asks it rather than
     * walking the card. The downloads folder is added by hand as well: files the app
     * saved itself are playable whether or not the system has indexed them yet.
     */
    static List<MediaItem> scan(Context context) {
        Map<String, MediaItem> found = new LinkedHashMap<String, MediaItem>();
        if (permitted(context)) {
            readCollection(context, found, true);
            if (Build.VERSION.SDK_INT >= 33) {
                readCollection(context, found, false);
            }
        }
        readDownloads(context, found);
        List<MediaItem> list = new ArrayList<MediaItem>(found.values());
        for (MediaItem item : list) {
            restoreProgress(context, item);
        }
        sort(list, sortMode(context));
        return list;
    }

    private static void readCollection(Context context, Map<String, MediaItem> found, boolean video) {
        ContentResolver resolver = context.getContentResolver();
        Uri table = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : (Build.VERSION.SDK_INT >= 29 ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
        List<String> columns = new ArrayList<String>();
        columns.add(MediaStore.MediaColumns._ID);
        columns.add(MediaStore.MediaColumns.DISPLAY_NAME);
        columns.add(MediaStore.MediaColumns.DATA);
        columns.add(MediaStore.MediaColumns.SIZE);
        columns.add(MediaStore.MediaColumns.DATE_ADDED);
        columns.add(MediaStore.MediaColumns.MIME_TYPE);
        if (video) {
            columns.add(MediaStore.Video.VideoColumns.DURATION);
            columns.add(MediaStore.Video.VideoColumns.WIDTH);
            columns.add(MediaStore.Video.VideoColumns.HEIGHT);
            columns.add(MediaStore.Video.VideoColumns.BUCKET_DISPLAY_NAME);
        } else {
            columns.add(MediaStore.Audio.AudioColumns.DURATION);
            columns.add(MediaStore.Audio.AudioColumns.ARTIST);
            columns.add(MediaStore.Audio.AudioColumns.ALBUM);
        }
        Cursor cursor = null;
        try {
            cursor = resolver.query(table, columns.toArray(new String[0]), null, null,
                    MediaStore.MediaColumns.DATE_ADDED + " DESC");
            if (cursor == null) {
                return;
            }
            int idAt = cursor.getColumnIndex(MediaStore.MediaColumns._ID);
            int nameAt = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            int dataAt = cursor.getColumnIndex(MediaStore.MediaColumns.DATA);
            int sizeAt = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE);
            int addedAt = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED);
            int mimeAt = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE);
            int durAt = cursor.getColumnIndex(video ? MediaStore.Video.VideoColumns.DURATION
                    : MediaStore.Audio.AudioColumns.DURATION);
            int artistAt = video ? -1 : cursor.getColumnIndex(MediaStore.Audio.AudioColumns.ARTIST);
            int albumAt = video ? -1 : cursor.getColumnIndex(MediaStore.Audio.AudioColumns.ALBUM);
            int widthAt = video ? cursor.getColumnIndex(MediaStore.Video.VideoColumns.WIDTH) : -1;
            int heightAt = video ? cursor.getColumnIndex(MediaStore.Video.VideoColumns.HEIGHT) : -1;
            int bucketAt = video ? cursor.getColumnIndex(
                    MediaStore.Video.VideoColumns.BUCKET_DISPLAY_NAME) : -1;
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idAt);
                MediaItem item = new MediaItem();
                item.video = video;
                item.uri = ContentUris.withAppendedId(table, id);
                item.name = string(cursor, nameAt);
                item.path = string(cursor, dataAt);
                if (item.name.length() == 0 && item.path != null) {
                    item.name = item.path.substring(item.path.lastIndexOf('/') + 1);
                }
                if (!MediaFile.isMedia(item.name)) {
                    continue;
                }
                item.size = number(cursor, sizeAt);
                item.added = number(cursor, addedAt) * 1000L;
                item.duration = number(cursor, durAt);
                item.mime = string(cursor, mimeAt);
                item.artist = string(cursor, artistAt);
                if (widthAt >= 0) {
                    item.width = (int) number(cursor, widthAt);
                }
                if (heightAt >= 0) {
                    item.height = (int) number(cursor, heightAt);
                }
                item.folder = item.path != null ? dir(item.path) : string(cursor, bucketAt);
                item.title = item.artist.length() > 0 && !video
                        ? MediaFile.title(item.name) : MediaFile.title(item.name);
                item.album = string(cursor, albumAt);
                if (item.title.length() == 0) {
                    item.title = item.name;
                }
                String key = item.path != null && item.path.length() > 0 ? item.path : item.name;
                if (!found.containsKey(key)) {
                    found.put(key, item);
                }
            }
        } catch (Exception ignored) {
            // A permission revoked mid-scan just yields what was already found.
        } finally {
            close(cursor);
        }
    }

    private static void readDownloads(Context context, Map<String, MediaItem> found) {
        File folder = downloadsFolder(context);
        List<File> roots = new ArrayList<File>();
        if (folder != null) {
            roots.add(folder);
        }
        roots.add(new File(Environment.getExternalStorageDirectory(), "Download"));
        for (File root : roots) {
            if (root == null || !root.isDirectory()) {
                continue;
            }
            File[] files = root.listFiles();
            if (files == null) {
                continue;
            }
            for (File file : files) {
                if (file.isDirectory() || !MediaFile.isMedia(file.getName())) {
                    continue;
                }
                String full = file.getAbsolutePath();
                if (found.containsKey(full)) {
                    MediaItem known = found.get(full);
                    known.inDownloads = true;
                    continue;
                }
                MediaItem item = new MediaItem();
                item.path = full;
                item.uri = Uri.fromFile(file);
                item.name = file.getName();
                item.title = MediaFile.title(item.name);
                item.size = file.length();
                item.added = file.lastModified();
                item.folder = root.getName();
                item.video = MediaFile.isVideo(item.name);
                item.mime = MediaFile.mime(item.name);
                item.inDownloads = true;
                found.put(full, item);
            }
        }
    }

    // -------------------------------------------------------------- sorting

    static final int SORT_NEWEST = 0;
    static final int SORT_NAME = 1;
    static final int SORT_SIZE = 2;
    static final int SORT_LONGEST = 3;
    static final int SORT_TYPE = 4;

    static int sortMode(Context context) {
        return prefs(context).getInt("sort", SORT_NEWEST);
    }

    static void setSortMode(Context context, int mode) {
        prefs(context).edit().putInt("sort", mode).apply();
    }

    static void sort(List<MediaItem> list, final int mode) {
        Collections.sort(list, new Comparator<MediaItem>() {
            @Override
            public int compare(MediaItem a, MediaItem b) {
                switch (mode) {
                    case SORT_NAME:
                        return a.title.compareToIgnoreCase(b.title);
                    case SORT_SIZE:
                        return Long.compare(b.size, a.size);
                    case SORT_LONGEST:
                        return Long.compare(b.duration, a.duration);
                    case SORT_TYPE:
                        int byType = MediaFile.extension(a.name)
                                .compareToIgnoreCase(MediaFile.extension(b.name));
                        return byType != 0 ? byType : a.title.compareToIgnoreCase(b.title);
                    default:
                        return Long.compare(b.added, a.added);
                }
            }
        });
    }

    // ------------------------------------------------------ progress and history

    private static JSONObject state(Context context) {
        try {
            return new JSONObject(prefs(context).getString(KEY_STATE, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void saveState(Context context, JSONObject state) {
        prefs(context).edit().putString(KEY_STATE, state.toString()).apply();
    }

    private static void restoreProgress(Context context, MediaItem item) {
        JSONObject state = state(context);
        JSONObject one = state.optJSONObject(item.key());
        if (one == null) {
            return;
        }
        item.position = one.optLong("pos", 0);
        item.playedAt = one.optLong("at", 0);
        long savedDuration = one.optLong("dur", 0);
        if (item.duration <= 0) {
            item.duration = savedDuration;
        }
        long full = item.duration > 0 ? item.duration : savedDuration;
        // A finished track starts again from the beginning, never at its last frame.
        if (item.position < 0 || (full > 0 && item.position >= full - 1000)) {
            item.position = 0;
        }
    }

    /** The reader left this file here; the next visit can pick up where it stopped. */
    static void saveProgress(Context context, MediaItem item, long position, long duration) {
        if (item == null) {
            return;
        }
        if (position < 0) {
            position = 0;
        }
        // Finishing a file clears its place instead of remembering the very end.
        if (duration > 0 && position >= duration - 1000) {
            position = 0;
        }
        JSONObject state = state(context);
        try {
            JSONObject one = new JSONObject();
            one.put("pos", position);
            one.put("dur", duration);
            one.put("at", System.currentTimeMillis());
            one.put("name", item.name);
            one.put("uri", item.uri.toString());
            state.put(item.key(), one);
            // A long life of files would grow without limit; the oldest entries go.
            if (state.length() > 400) {
                List<String> keys = new ArrayList<String>();
                for (java.util.Iterator<String> it = state.keys(); it.hasNext(); ) {
                    keys.add(it.next());
                }
                Collections.sort(keys, new Comparator<String>() {
                    @Override
                    public int compare(String a, String b) {
                        long atA = state(context).optJSONObject(a) == null ? 0
                                : state(context).optJSONObject(a).optLong("at", 0);
                        long atB = state(context).optJSONObject(b) == null ? 0
                                : state(context).optJSONObject(b).optLong("at", 0);
                        return Long.compare(atB, atA);
                    }
                });
                for (int i = 250; i < keys.size(); i++) {
                    state.remove(keys.get(i));
                }
            }
        } catch (Exception ignored) {
        }
        saveState(context, state);
    }

    /** What was open last, in the order it was watched. */
    static List<MediaItem> recent(Context context, int limit) {
        List<MediaItem> all = scan(context);
        Map<String, MediaItem> byKey = new LinkedHashMap<String, MediaItem>();
        for (MediaItem item : all) {
            byKey.put(item.key(), item);
        }
        JSONObject state = state(context);
        List<MediaItem> played = new ArrayList<MediaItem>();
        for (MediaItem item : all) {
            if (item.playedAt > 0) {
                played.add(item);
            }
        }
        Collections.sort(played, new Comparator<MediaItem>() {
            @Override
            public int compare(MediaItem a, MediaItem b) {
                return Long.compare(b.playedAt, a.playedAt);
            }
        });
        // Files deleted from storage but still remembered keep their place by name.
        for (java.util.Iterator<String> it = state.keys(); it.hasNext(); ) {
            String key = it.next();
            if (byKey.containsKey(key) || played.size() >= limit) {
                continue;
            }
            JSONObject one = state.optJSONObject(key);
            if (one == null || one.optString("name").length() == 0) {
                continue;
            }
            MediaItem gone = new MediaItem();
            gone.name = one.optString("name");
            gone.title = MediaFile.title(gone.name);
            gone.duration = one.optLong("dur", 0);
            gone.position = one.optLong("pos", 0);
            gone.playedAt = one.optLong("at", 0);
            gone.uri = Uri.parse(one.optString("uri", "file:///"));
            gone.path = key.startsWith("/") ? key : null;
            gone.video = MediaFile.isVideo(gone.name);
            gone.missing = true;
            played.add(gone);
        }
        if (played.size() > limit) {
            played = new ArrayList<MediaItem>(played.subList(0, limit));
        }
        return played;
    }

    /** A file that was played before but no longer exists on the card. */
    boolean missing;

    static void forget(Context context, MediaItem item) {
        JSONObject state = state(context);
        state.remove(item.key());
        saveState(context, state);
    }

    // ------------------------------------------------------------ favourites

    static boolean favourite(Context context, MediaItem item) {
        return favourites(context).contains(item.key());
    }

    static void setFavourite(Context context, MediaItem item, boolean on) {
        Set<String> keys = favourites(context);
        if (on) {
            keys.add(item.key());
        } else {
            keys.remove(item.key());
        }
        JSONArray array = new JSONArray();
        for (String key : keys) {
            array.put(key);
        }
        prefs(context).edit().putString(KEY_FAVOURITES, array.toString()).apply();
    }

    static Set<String> favourites(Context context) {
        Set<String> keys = new HashSet<String>();
        try {
            JSONArray array = new JSONArray(prefs(context).getString(KEY_FAVOURITES, "[]"));
            for (int i = 0; i < array.length(); i++) {
                keys.add(array.getString(i));
            }
        } catch (Exception ignored) {
        }
        return keys;
    }

    // ------------------------------------------------------------- playlists

    static final class Playlist {
        String name = "";
        final List<String> keys = new ArrayList<String>();
    }

    static List<Playlist> playlists(Context context) {
        List<Playlist> out = new ArrayList<Playlist>();
        try {
            JSONArray array = new JSONArray(prefs(context).getString(KEY_PLAYLISTS, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject one = array.getJSONObject(i);
                Playlist playlist = new Playlist();
                playlist.name = one.optString("name", "Playlist");
                JSONArray keys = one.optJSONArray("keys");
                if (keys != null) {
                    for (int k = 0; k < keys.length(); k++) {
                        playlist.keys.add(keys.getString(k));
                    }
                }
                out.add(playlist);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static void savePlaylists(Context context, List<Playlist> playlists) {
        JSONArray array = new JSONArray();
        for (Playlist playlist : playlists) {
            JSONObject one = new JSONObject();
            try {
                one.put("name", playlist.name);
                JSONArray keys = new JSONArray();
                for (String key : playlist.keys) {
                    keys.put(key);
                }
                one.put("keys", keys);
            } catch (Exception ignored) {
            }
            array.put(one);
        }
        prefs(context).edit().putString(KEY_PLAYLISTS, array.toString()).apply();
    }

    static void addToPlaylist(Context context, String name, MediaItem item) {
        List<Playlist> playlists = playlists(context);
        Playlist target = null;
        for (Playlist playlist : playlists) {
            if (playlist.name.equalsIgnoreCase(name)) {
                target = playlist;
                break;
            }
        }
        if (target == null) {
            target = new Playlist();
            target.name = name;
            playlists.add(target);
        }
        if (!target.keys.contains(item.key())) {
            target.keys.add(item.key());
        }
        savePlaylists(context, playlists);
    }

    // ---------------------------------------------------------------- lookup

    /** Turns a saved key back into a playable item, wherever the file lives now. */
    static MediaItem find(Context context, String key) {
        if (key == null || key.length() == 0) {
            return null;
        }
        for (MediaItem item : scan(context)) {
            if (key.equals(item.key())) {
                return item;
            }
        }
        if (key.startsWith("/")) {
            File file = new File(key);
            if (file.exists()) {
                MediaItem item = fromUri(context, Uri.fromFile(file));
                return item;
            }
        }
        return null;
    }

    /** Any uri the reader picks or the app holds becomes an item, with its size read for free. */
    static MediaItem fromUri(Context context, Uri uri) {
        if (uri == null) {
            return null;
        }
        MediaItem item = new MediaItem();
        item.uri = uri;
        if ("file".equals(uri.getScheme())) {
            File file = new File(uri.getPath());
            item.path = file.getAbsolutePath();
            item.name = file.getName();
            item.size = file.length();
            item.added = file.lastModified();
            item.folder = file.getParent();
        } else {
            Cursor cursor = null;
            try {
                cursor = context.getContentResolver().query(uri,
                        new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                        null, null, null);
                if (cursor != null && cursor.moveToFirst()) {
                    int nameAt = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int sizeAt = cursor.getColumnIndex(OpenableColumns.SIZE);
                    if (nameAt >= 0) {
                        item.name = string(cursor, nameAt);
                    }
                    if (sizeAt >= 0) {
                        item.size = number(cursor, sizeAt);
                    }
                }
            } catch (Exception ignored) {
            } finally {
            
                close(cursor);
            }
            if (item.name.length() == 0) {
                String last = uri.getLastPathSegment();
                item.name = last == null ? "Media" : last;
                int cut = item.name.lastIndexOf(':');
                if (cut >= 0 && cut < item.name.length() - 1) {
                    item.name = item.name.substring(cut + 1);
                }
            }
        }
        item.title = MediaFile.title(item.name);
        item.video = MediaFile.isVideo(item.name);
        item.mime = MediaFile.mime(item.name);
        restoreProgress(context, item);
        return item;
    }

    /** A Cursor query for one column of text, tolerant of nulls and missing columns. */
    private static String string(Cursor cursor, int at) {
        if (cursor == null || at < 0 || cursor.isNull(at)) {
            return "";
        }
        String value = cursor.getString(at);
        return value == null ? "" : value;
    }

    private static long number(Cursor cursor, int at) {
        if (cursor == null || at < 0 || cursor.isNull(at)) {
            return 0;
        }
        return cursor.getLong(at);
    }

    private static void close(Cursor cursor) {
        if (cursor != null) {
            try {
                cursor.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static String dir(String path) {
        int cut = path.lastIndexOf('/');
        return cut > 0 ? path.substring(0, cut) : "";
    }
}
