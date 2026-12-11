package com.everythingmoe.app;

import android.app.Activity;
import android.content.ContentUris;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * This phone, folder by folder: the directories Android has indexed, the files inside
 * them, and the same four actions every other list offers.
 */
public class FolderBrowser {

    private static final class Dir {
        String path = "";
        String name = "";
        long count;
        long bytes;
    }

    static final class Entry {
        long id;
        String name = "";
        String mime = "";
        String dir = "";
        long size;
        long date;
        int mediaType;
        Uri uri;
    }

    private final Map<String, Dir> dirs = new LinkedHashMap<String, Dir>();
    private final List<Entry> entries = new ArrayList<Entry>();
    private boolean loaded;
    private String path = "";
    private int limit = 80;
    private int filter;
    private int mode;
    /** 0 is this phone, 1 is the card; each volume keeps its own tree. */
    private int volume;

    void reset(int which) {
        if (which != volume) {
            volume = which;
            path = "";
            limit = 80;
            loaded = false;
            dirs.clear();
            entries.clear();
        }
    }

    /** Steps one folder up; false at the top, so back leaves the library. */
    boolean back() {
        if (path.length() == 0) {
            return false;
        }
        path = parent(path);
        limit = 80;
        return true;
    }

    void paint(final Activity activity, final LinearLayout content, String query) {
        paint(activity, content, query, volume);
    }

    void paint(final Activity activity, final LinearLayout content, String query, int which) {
        reset(which);
        if (!loaded) {
            load(activity);
        }
        filter = Extras.libraryFilter(activity);
        mode = MediaItem.sortMode(activity);
        content.removeAllViews();
        content.addView(crumbs(activity, content, query));

        boolean searching = query != null && query.length() > 0;
        List<Dir> folders = searching ? new ArrayList<Dir>() : children(path);
        List<Entry> files = files(path, query);

        TextView head = Ui.label(activity, folders.size()
                + (folders.size() == 1 ? " folder" : " folders") + "  \u00b7  "
                + files.size() + (files.size() == 1 ? " file" : " files"), 10f, Ui.HINT,
                false);
        head.setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 6));
        content.addView(head);

        if (folders.isEmpty() && files.isEmpty()) {
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 16f));
            card.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16),
                    Ui.dp(activity, 16));
            card.addView(Ui.label(activity, searching ? "Nothing matches"
                    : volume == 1 ? "Nothing on the card here" : "This folder is empty",
                    14f, Ui.TEXT, true));
            card.addView(Ui.label(activity, "Android only indexes the files it knows, so a "
                    + "folder can look emptier here than it is on the disk.", 11f, Ui.TEXT_DIM,
                    false));
            content.addView(card);
            return;
        }

        for (Dir dir : folders) {
            content.addView(folderRow(activity, content, query, dir));
        }

        int shown = Math.min(files.size(), limit);
        for (int i = 0; i < shown; i++) {
            content.addView(fileRow(activity, content, query, files.get(i)));
        }
        if (files.size() > shown) {
            final int total = files.size();
            TextView more = Ui.label(activity, "Show " + (total - shown) + " more files", 12f,
                    Ui.ACCENT, true);
            more.setGravity(Gravity.CENTER);
            more.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 12f));
            more.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
            more.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    limit += 120;
                    paint(activity, content, "");
                }
            });
            content.addView(more);
        }
    }

    // ------------------------------------------------------------- pieces

    private View crumbs(final Activity activity, final LinearLayout content,
            final String query) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        TextView root = Ui.label(activity, volume == 1 ? "Card" : "This phone", 11.5f,
                path.length() == 0
                ? Ui.TEXT : Ui.ACCENT, path.length() == 0);
        root.setPadding(0, Ui.dp(activity, 4), Ui.dp(activity, 4), Ui.dp(activity, 4));
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                path = "";
                limit = 80;
                paint(activity, content, query);
            }
        });
        bar.addView(root);

        if (path.length() > 0) {
            StringBuilder acc = new StringBuilder();
            String[] parts = path.split("/");
            for (int i = 0; i < parts.length; i++) {
                if (parts[i].length() == 0) {
                    continue;
                }
                if (acc.length() > 0) {
                    acc.append("/");
                }
                acc.append(parts[i]);
                final String target = acc.toString();
                bar.addView(Ui.label(activity, "\u203a", 11f, Ui.HINT, false));
                TextView step = Ui.label(activity, parts[i], 11.5f,
                        i == parts.length - 1 ? Ui.TEXT : Ui.ACCENT,
                        i == parts.length - 1);
                step.setSingleLine(true);
                step.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                step.setPadding(Ui.dp(activity, 4), Ui.dp(activity, 4), Ui.dp(activity, 4),
                        Ui.dp(activity, 4));
                step.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        path = target;
                        limit = 80;
                        paint(activity, content, query);
                    }
                });
                bar.addView(step);
            }
        }
        return bar;
    }

    private View folderRow(final Activity activity, final LinearLayout content,
            final String query, final Dir dir) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 12f));
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12),
                Ui.dp(activity, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(activity, 7);
        row.setLayoutParams(lp);

        TextView glyph = Ui.label(activity, "\u25a3", 15f, Ui.ACCENT, false);
        glyph.setPadding(0, 0, Ui.dp(activity, 10), 0);
        row.addView(glyph);

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.label(activity, dir.name, 13f, Ui.TEXT, false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        texts.addView(Ui.label(activity, dir.count
                + (dir.count == 1 ? " file" : " files") + "  \u00b7  "
                + MediaFile.size(dir.bytes), 10f, Ui.HINT, false));
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.addView(Ui.label(activity, "\u203a", 15f, Ui.HINT, false));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                path = dir.path;
                limit = 80;
                paint(activity, content, query);
            }
        });
        return row;
    }

    private View fileRow(final Activity activity, final LinearLayout content,
            final String query, final Entry entry) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 12f));
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 8),
                Ui.dp(activity, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(activity, 7);
        row.setLayoutParams(lp);

        String extension = MediaFile.extension(entry.name).toUpperCase(Locale.US);
        if (extension.length() > 4) {
            extension = extension.substring(0, 4);
        }
        if (extension.length() == 0) {
            extension = "FILE";
        }
        TextView badge = Ui.label(activity, extension, 9f, Ui.TEXT_DIM, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.rounded(activity, Ui.SURFACE_ALT, Ui.STROKE, 7f));
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(activity, 44),
                Ui.dp(activity, 30)));

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(activity, 10), 0, 0, 0);
        TextView name = Ui.label(activity, entry.name, 12.5f, Ui.TEXT, false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        String detail = MediaFile.size(entry.size)
                + (entry.date > 0 ? "  \u00b7  " + android.text.format.DateFormat.format(
                "d MMM", entry.date) : "")
                + (entry.dir.length() > 0 ? "  \u00b7  " + entry.dir : "");
        TextView sub = Ui.label(activity, detail, 10f, Ui.HINT, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.START);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView more = Ui.label(activity, "\u22ee", 16f, Ui.TEXT_DIM, false);
        more.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10),
                Ui.dp(activity, 4));
        more.setContentDescription("File options");
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions(activity, content, query, entry);
            }
        });
        row.addView(more);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FilesPane.open(activity, entry.uri, entry.mime, entry.name);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                actions(activity, content, query, entry);
                return true;
            }
        });
        return row;
    }

    private void actions(final Activity activity, final LinearLayout content,
            final String query, final Entry entry) {
        FilesPane.actions(activity, entry.uri, entry.name, entry.mime, entry.size,
                entry.dir, new Runnable() {
                    @Override
                    public void run() {
                        loaded = false;
                        dirs.clear();
                        entries.clear();
                        paint(activity, content, query);
                    }
                });
    }

    // ---------------------------------------------------------------- data

    private void load(Activity activity) {
        dirs.clear();
        entries.clear();
        String column = Build.VERSION.SDK_INT >= 29
                ? MediaStore.Files.FileColumns.RELATIVE_PATH
                : MediaStore.Files.FileColumns.DATA;
        Cursor cursor = null;
        try {
            String volumeName = Build.VERSION.SDK_INT >= 29 ? "volume_name" : null;
            String[] columns = volumeName == null
                    ? new String[]{MediaStore.Files.FileColumns._ID,
                            MediaStore.Files.FileColumns.DISPLAY_NAME,
                            MediaStore.Files.FileColumns.MIME_TYPE,
                            MediaStore.Files.FileColumns.SIZE,
                            MediaStore.Files.FileColumns.DATE_MODIFIED,
                            MediaStore.Files.FileColumns.MEDIA_TYPE,
                            column}
                    : new String[]{MediaStore.Files.FileColumns._ID,
                            MediaStore.Files.FileColumns.DISPLAY_NAME,
                            MediaStore.Files.FileColumns.MIME_TYPE,
                            MediaStore.Files.FileColumns.SIZE,
                            MediaStore.Files.FileColumns.DATE_MODIFIED,
                            MediaStore.Files.FileColumns.MEDIA_TYPE,
                            column, volumeName};
            cursor = activity.getContentResolver().query(FilesPane.filesUri(), columns,
                    null, null, null);
            while (cursor != null && cursor.moveToNext()) {
                String raw = cursor.getString(6);
                boolean card = volume == 1;
                if (Build.VERSION.SDK_INT >= 29) {
                    String name = cursor.getString(7);
                    boolean onCard = name != null && !name.equals("external_primary");
                    if (onCard != card) {
                        continue;
                    }
                } else {
                    boolean onCard = raw != null && raw.startsWith("/storage/")
                            && !raw.startsWith("/storage/emulated/");
                    if (onCard != card) {
                        continue;
                    }
                }
                Entry entry = new Entry();
                entry.id = cursor.getLong(0);
                entry.name = cursor.getString(1) == null ? "" : cursor.getString(1);
                entry.mime = cursor.getString(2) == null ? "" : cursor.getString(2);
                entry.size = Math.max(0, cursor.getLong(3));
                entry.date = cursor.getLong(4) * 1000L;
                entry.mediaType = cursor.getInt(5);
                entry.uri = ContentUris.withAppendedId(FilesPane.filesUri(), entry.id);
                entry.dir = folderOf(raw, entry.name);
                entries.add(entry);
                String[] parts = entry.dir.split("/");
                String acc = "";
                for (String part : parts) {
                    if (part.length() == 0) {
                        continue;
                    }
                    acc = acc.length() == 0 ? part : acc + "/" + part;
                    Dir dir = dirs.get(acc);
                    if (dir == null) {
                        dir = new Dir();
                        dir.path = acc;
                        dir.name = part;
                        dirs.put(acc, dir);
                    }
                    dir.count++;
                    dir.bytes += entry.size;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        loaded = true;
    }

    private static String folderOf(String raw, String name) {
        String value = raw == null ? "" : raw;
        if (Build.VERSION.SDK_INT < 29 && value.length() > 0) {
            String prefix = "/storage/emulated/0/";
            if (value.startsWith(prefix)) {
                value = value.substring(prefix.length());
            }
            int cut = value.lastIndexOf((char) 47);
            value = cut > 0 ? value.substring(0, cut) : "";
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private String parent(String value) {
        int cut = value.lastIndexOf((char) 47);
        return cut > 0 ? value.substring(0, cut) : "";
    }

    private List<Dir> children(String path) {
        List<Dir> out = new ArrayList<Dir>();
        for (Dir dir : dirs.values()) {
            if (parent(dir.path).equals(path)) {
                out.add(dir);
            }
        }
        Collections.sort(out, new Comparator<Dir>() {
            @Override
            public int compare(Dir a, Dir b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return out;
    }

    private List<Entry> files(String path, String query) {
        String needle = query == null ? "" : query.toLowerCase(Locale.US);
        List<Entry> out = new ArrayList<Entry>();
        for (Entry entry : entries) {
            if (filter != 0 && !FilesPane.matches(filter, entry.name, entry.mime,
                    entry.mediaType)) {
                continue;
            }
            if (needle.length() > 0) {
                if (entry.name.toLowerCase(Locale.US).contains(needle)) {
                    out.add(entry);
                }
            } else if (entry.dir.equals(path)) {
                out.add(entry);
            }
        }
        Collections.sort(out, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                switch (mode) {
                    case MediaItem.SORT_SIZE:
                        return Long.compare(b.size, a.size);
                    case MediaItem.SORT_NEWEST:
                        return Long.compare(b.date, a.date);
                    case MediaItem.SORT_TYPE:
                        int byType = MediaFile.extension(a.name)
                                .compareToIgnoreCase(MediaFile.extension(b.name));
                        return byType != 0 ? byType : a.name.compareToIgnoreCase(b.name);
                    default:
                        return a.name.compareToIgnoreCase(b.name);
                }
            }
        });
        return out;
    }
}
