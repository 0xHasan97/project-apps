package com.everythingmoe.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;

import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The file browser the library draws in its Files room: every file Android lets this
 * app see, under the wider filters as well as the familiar ones.
 */
public class FilesPane {

    static final String[] FILTERS = {"All files", "Images", "Videos", "Audio",
            "Documents", "PDF", "Word", "Excel", "PowerPoint", "Text", "APK",
            "Torrent", "ZIP", "RAR", "7Z", "Archives", "Fonts", "eBooks", "Other",
            "Internal only", "External only"};

    private static final String PREFS = "offlineFiles";
    private static final String KEY_SORT = "sort";

    private int filter;
    /** Lets the library keep its subtitle in step with the chip you picked. */
    Runnable afterFilter;
    private Activity activity;
    private LinearLayout body;
    private String query = "";
    private HorizontalScrollView chipStrip;
    private View selectedChip;

    static final class Entry {
        long id;
        String name = "";
        String mime = "";
        String folder = "";
        long size;
        long date;
        int mediaType;
        boolean card;
        Uri uri;
    }

    private static SharedPreferences prefs(Activity activity) {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    int filter() {
        return filter;
    }

    /** Draws the chips and the list into the library content, replacing what was there. */
    void paint(Activity host, LinearLayout content, String search) {
        activity = host;
        body = content;
        query = search == null ? "" : search;
        filter = Extras.filesCategory(host);
        if (filter < 0 || filter >= FILTERS.length) {
            filter = 0;
        }
        content.removeAllViews();
        content.addView(chips());
        content.addView(newFileRow());
        if (!AllFiles.granted(host)) {
            content.addView(allFilesCard(host));
        }

        List<Entry> entries = scan();
        TextView head = Ui.label(host, entries.size() + (entries.size() == 1 ? " file" : " files")
                + "  \u00b7  " + FILTERS[filter], 10f, Ui.HINT, false);
        head.setPadding(0, Ui.dp(host, 6), 0, Ui.dp(host, 6));
        content.addView(head);

        if (entries.isEmpty()) {
            LinearLayout card = new LinearLayout(host);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 16f));
            card.setPadding(Ui.dp(host, 16), Ui.dp(host, 16), Ui.dp(host, 16), Ui.dp(host, 16));
            card.addView(Ui.label(host, R.string.lbl_nothing_matches, 14f, Ui.TEXT, true));
            card.addView(Ui.label(host, AllFiles.granted(host)
                    ? "No file on this phone matches this filter and search."
                    : "Android lists only photos, videos and music until all files access "
                            + "is on, so documents in other formats stay out of reach.", 11f,
                    Ui.TEXT_DIM, false));
            content.addView(card);
            return;
        }
        final List<Entry> all = entries;
        final int[] next = {0};
        final ScrollView scroll = scrollerOf(content);
        final Runnable more = new Runnable() {
            @Override
            public void run() {
                int end = Math.min(all.size(), next[0] + 60);
                for (int i = next[0]; i < end; i++) {
                    content.addView(row(all.get(i)));
                }
                next[0] = end;
            }
        };
        more.run();
        if (scroll != null) {
            scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
                @Override
                public void onScrollChange(View v, int x, int y, int ox, int oy) {
                    if (next[0] >= all.size()) {
                        return;
                    }
                    View child = scroll.getChildAt(0);
                    if (child == null) {
                        return;
                    }
                    if (child.getHeight() - (y + scroll.getHeight())
                            < Ui.dp(activity, 900)) {
                        more.run();
                    }
                }
            });
        }
    }

    /**
     * Creates a new empty document of a type the in-app editor can open - text, Word,
     * Excel, PowerPoint or PDF - under Download/EverythingMoe, then opens it for editing.
     */
    private View newFileRow() {
        TextView make = Ui.label(activity, R.string.lbl_new_file, 12f, Ui.ON_ACCENT, true);
        make.setGravity(Gravity.CENTER);
        make.setBackground(Ui.rounded(activity, Ui.ACCENT, Ui.ACCENT, 12f));
        make.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
        make.setContentDescription("New file");
        make.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Menus.sheet(activity, "New file", NewDocs.LABEL, -1, new Menus.Choice() {
                    @Override
                    public void picked(final int which) {
                        Menus.prompt(activity, "New file", "File name", "Untitled", "Create",
                                new Menus.Text() {
                            @Override
                            public void done(String value) {
                                NewDocs.create(activity, NewDocs.EXT[which], value,
                                        new NewDocs.Done() {
                                    @Override
                                    public void created(Uri uri, String fileName,
                                                        String fileMime, java.io.File created) {
                                        Toast.makeText(activity,
                                                "Created Download/EverythingMoe/" + fileName,
                                                Toast.LENGTH_LONG).show();
                                        Uri target = uri != null ? uri : Uri.fromFile(created);
                                        FileOpen.open(activity, target, fileMime, fileName,
                                                created);
                                        if (body != null) {
                                            paint(activity, body, query);
                                        }
                                    }
                                });
                            }
                        });
                    }
                });
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(activity, 8);
        make.setLayoutParams(lp);
        return make;
    }

    /**
     * Android hides PDF, Word and other non-media files from this list until the app has
     * all-files access. The card explains that and offers the switch, so the room never
     * looks empty for a reader who has documents on the phone.
     */
    private View allFilesCard(final Activity host) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 14f));
        card.setPadding(Ui.dp(host, 14), Ui.dp(host, 12), Ui.dp(host, 14), Ui.dp(host, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(host, 8);
        lp.bottomMargin = Ui.dp(host, 8);
        card.setLayoutParams(lp);
        card.addView(Ui.label(host, R.string.lbl_pdf_word_excel_and, 13f,
                Ui.TEXT, true));
        TextView note = Ui.label(host,
                "Android lists only photos, videos and music here until this app has "
                        + "All files access. Tap the button to turn it on and allow it "
                        + "once, and every document on the phone shows up here.",
                11f, Ui.TEXT_DIM, false);
        note.setLineSpacing(Ui.dp(host, 2), 1f);
        note.setPadding(0, Ui.dp(host, 4), 0, Ui.dp(host, 8));
        card.addView(note);
        TextView open = Ui.label(host, R.string.lbl_turn_on_all_files, 12f, Ui.ON_ACCENT, true);
        open.setGravity(Gravity.CENTER);
        open.setBackground(Ui.rounded(host, Ui.ACCENT, Ui.ACCENT, 10f));
        open.setPadding(0, Ui.dp(host, 10), 0, Ui.dp(host, 10));
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // One tap from here: remember the opt-in, explain it, then hand straight
                // to Android's own permission screen. No detour through Settings.
                Extras.setAllFilesEnabled(host, true);
                AllFiles.ask(host);
            }
        });
        card.addView(open, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private static ScrollView scrollerOf(View view) {
        android.view.ViewParent parent = view.getParent();
        while (parent != null) {
            if (parent instanceof ScrollView) {
                return (ScrollView) parent;
            }
            parent = parent.getParent();
        }
        return null;
    }

    /** Moves one chip left or right from a sideways swipe; returns true when it changed. */
    boolean swipe(int direction) {
        int target = filter + direction;
        if (target < 0 || target >= FILTERS.length || activity == null || body == null) {
            return false;
        }
        selectFilter(target);
        return true;
    }

    private void selectFilter(int value) {
        filter = value;
        Extras.setFilesCategory(activity, value);
        paint(activity, body, query);
        if (afterFilter != null) {
            afterFilter.run();
        }
    }

    private View chips() {
        final HorizontalScrollView strip = new HorizontalScrollView(activity);
        chipStrip = strip;
        selectedChip = null;
        strip.setHorizontalScrollBarEnabled(false);
        strip.setClipToPadding(false);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < FILTERS.length; i++) {
            final int value = i;
            TextView chip = Ui.label(activity, FILTERS[i], 11.5f,
                    filter == value ? Ui.ON_ACCENT : Ui.TEXT_DIM, filter == value);
            chip.setBackground(filter == value
                    ? Ui.solid(activity, Ui.ACCENT, 13f)
                    : Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 13f));
            chip.setPadding(Ui.dp(activity, 11), Ui.dp(activity, 6),
                    Ui.dp(activity, 11), Ui.dp(activity, 6));
            chip.setTag(Integer.valueOf(value));
            if (filter == value) {
                selectedChip = chip;
            }
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectFilter(value);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(activity, 6);
            lp.topMargin = Ui.dp(activity, 2);
            lp.bottomMargin = Ui.dp(activity, 2);
            row.addView(chip, lp);
        }
        strip.addView(row);
        // Keep the picked chip on screen: the bar scrolls to it instead of jumping home.
        strip.post(new Runnable() {
            @Override
            public void run() {
                View target = selectedChip;
                if (target == null) {
                    return;
                }
                int left = target.getLeft() - Ui.dp(activity, 16);
                int right = target.getRight() + Ui.dp(activity, 16) - strip.getWidth();
                if (left < 0) {
                    left = 0;
                }
                if (strip.getScrollX() > left) {
                    strip.scrollTo(left, 0);
                } else if (strip.getScrollX() < right) {
                    strip.scrollTo(Math.max(0, right), 0);
                }
            }
        });
        return strip;
    }

    // ---------------------------------------------------------------- data

    /** One rule for every file, shared by the list and the counts on the home room. */
    static boolean matches(int filter, String name, String mime, int mediaType) {
        String type = mime == null ? "" : mime.toLowerCase(Locale.US);
        String lower = name == null ? "" : name.toLowerCase(Locale.US);
        switch (filter) {
            case 1:
                return mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
                        || type.startsWith("image/");
            case 2:
                return mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO;
            case 3:
                return mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO;
            case 4:
                return type.contains("word") || type.contains("sheet")
                        || type.contains("presentation") || type.equals("application/pdf")
                        || type.startsWith("text/") || type.contains("epub")
                        || type.contains("rtf");
            case 5:
                return type.equals("application/pdf");
            case 6:
                return type.contains("word") || lower.endsWith(".doc")
                        || lower.endsWith(".docx");
            case 7:
                return type.contains("sheet") || lower.endsWith(".xls")
                        || lower.endsWith(".xlsx");
            case 8:
                return type.contains("presentation") || lower.endsWith(".ppt")
                        || lower.endsWith(".pptx");
            case 9:
                return type.startsWith("text/");
            case 10:
                return type.contains("package-archive") || lower.endsWith(".apk");
            case 11:
                return lower.endsWith(".torrent") || type.contains("bittorrent");
            case 12:
                return lower.endsWith(".zip");
            case 13:
                return lower.endsWith(".rar");
            case 14:
                return lower.endsWith(".7z");
            case 15:
                return lower.endsWith(".zip") || lower.endsWith(".rar")
                        || lower.endsWith(".7z") || lower.endsWith(".tar")
                        || lower.contains(".tar.");
            case 16:
                return type.contains("font") || lower.endsWith(".ttf")
                        || lower.endsWith(".otf");
            case 17:
                return lower.endsWith(".epub") || lower.endsWith(".mobi")
                        || lower.contains(".azw") || lower.endsWith(".fb2");
            case 18:
                return mediaType == 0;
            default:
                return true;
        }
    }

    /** Internal only (19) keeps this phone, External only (20) keeps the card. */
    static boolean sourceMatches(Activity activity, int filter, String path) {
        if (filter == 19) {
            return !AllFiles.isExternal(activity, path);
        }
        if (filter == 20) {
            return AllFiles.isExternal(activity, path);
        }
        return true;
    }

    void setFilter(int index) {
        if (index >= 0 && index < FILTERS.length) {
            filter = index;
        }
    }

    private List<Entry> scan() {
        List<Entry> found = new ArrayList<Entry>();
        String where = null;
        String[] args = null;
        String relative = Build.VERSION.SDK_INT >= 29
                ? MediaStore.Files.FileColumns.RELATIVE_PATH
                : MediaStore.Files.FileColumns.DATA;
        String[] columns = Build.VERSION.SDK_INT >= 29
                ? new String[]{MediaStore.Files.FileColumns._ID,
                        MediaStore.Files.FileColumns.DISPLAY_NAME,
                        MediaStore.Files.FileColumns.MIME_TYPE,
                        MediaStore.Files.FileColumns.SIZE,
                        MediaStore.Files.FileColumns.DATE_MODIFIED,
                        MediaStore.Files.FileColumns.MEDIA_TYPE,
                        relative, "volume_name"}
                : new String[]{MediaStore.Files.FileColumns._ID,
                        MediaStore.Files.FileColumns.DISPLAY_NAME,
                        MediaStore.Files.FileColumns.MIME_TYPE,
                        MediaStore.Files.FileColumns.SIZE,
                        MediaStore.Files.FileColumns.DATE_MODIFIED,
                        MediaStore.Files.FileColumns.MEDIA_TYPE,
                        relative};
        Cursor cursor = null;
        try {
            cursor = activity.getContentResolver().query(filesUri(), columns,
                    where, args, null);
            while (cursor != null && cursor.moveToNext()) {
                Entry entry = new Entry();
                entry.id = cursor.getLong(0);
                entry.name = cursor.getString(1) == null ? "" : cursor.getString(1);
                entry.mime = cursor.getString(2) == null ? "" : cursor.getString(2);
                entry.size = cursor.getLong(3);
                entry.date = cursor.getLong(4) * 1000L;
                entry.mediaType = cursor.getInt(5);
                String place = cursor.getString(6) == null ? "" : cursor.getString(6);
                entry.folder = place;
                if (Build.VERSION.SDK_INT >= 29) {
                    String volume = cursor.getString(7);
                    entry.card = volume != null && !volume.equals("external_primary");
                } else {
                    entry.card = place.startsWith("/storage/")
                            && !place.startsWith("/storage/emulated/")
                            && !place.startsWith("/storage/self/");
                }
                entry.uri = ContentUris.withAppendedId(filesUri(), entry.id);
                if (filter == 18 && entry.card) {
                    continue;
                }
                if (filter == 19 && !entry.card) {
                    continue;
                }
                if (!matches(filter, entry.name, entry.mime, entry.mediaType)) {
                    continue;
                }
                if (query.length() > 0 && !entry.name.toLowerCase(Locale.US).contains(query)) {
                    continue;
                }
                found.add(entry);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        final int mode = MediaItem.sortMode(activity);
        Collections.sort(found, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                switch (mode) {
                    case MediaItem.SORT_NEWEST:
                        return Long.compare(b.date, a.date);
                    case MediaItem.SORT_SIZE:
                        return Long.compare(b.size, a.size);
                    case MediaItem.SORT_TYPE:
                        int byType = MediaFile.extension(a.name)
                                .compareToIgnoreCase(MediaFile.extension(b.name));
                        return byType != 0 ? byType : a.name.compareToIgnoreCase(b.name);
                    default:
                        return a.name.compareToIgnoreCase(b.name);
                }
            }
        });
        return found;
    }

    static Uri filesUri() {
        if (Build.VERSION.SDK_INT >= 29) {
            return MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL);
        }
        return MediaStore.Files.getContentUri("external");
    }

    // ------------------------------------------------------------ rows

    private View row(final Entry entry) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 12f));
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10),
                Ui.dp(activity, 8), Ui.dp(activity, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(activity, 7);
        row.setLayoutParams(lp);

        TextView badge = Ui.label(activity, extensionOf(entry.name), 9f, Ui.TEXT_DIM, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.rounded(activity, Ui.SURFACE_ALT, Ui.STROKE, 7f));
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(activity, 44),
                Ui.dp(activity, 30)));

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(activity, 10), 0, 0, 0);
        TextView name = Ui.label(activity, entry.name, 12.5f, Ui.TEXT, false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        String detail = MediaFile.size(entry.size)
                + (entry.date > 0 ? "  \u00b7  " + android.text.format.DateFormat.format(
                "d MMM", entry.date) : "")
                + (entry.folder.length() > 0 ? "  \u00b7  " + entry.folder : "");
        TextView sub = Ui.label(activity, detail, 10f, Ui.HINT, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.START);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView more = Ui.label(activity, R.string.lbl_sym_22ee, 16f, Ui.TEXT_DIM, false);
        more.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4),
                Ui.dp(activity, 10), Ui.dp(activity, 4));
        more.setContentDescription("File options");
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                menu(entry);
            }
        });
        row.addView(more);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(activity, entry.uri, entry.mime, entry.name);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                menu(entry);
                return true;
            }
        });
        return row;
    }

    private static String extensionOf(String name) {
        String ext = MediaFile.extension(name).toUpperCase(Locale.US);
        if (ext.length() == 0) {
            return "FILE";
        }
        return ext.length() > 4 ? ext.substring(0, 4) : ext;
    }

    // ------------------------------------------------------------ operations

    private void menu(final Entry entry) {
        Menus.sheet(activity, entry.name, new String[]{"Open", "Share", "Details",
                "Rename", "Delete"}, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    open(activity, entry.uri, entry.mime, entry.name);
                } else if (which == 1) {
                    share(entry);
                } else if (which == 2) {
                    details(activity, entry.name, entry.mime, entry.size, entry.folder);
                } else if (which == 3) {
                    rename(entry);
                } else if (which == 4) {
                    Menus.confirm(activity, "Delete " + entry.name,
                            "The file is removed from the phone.", "Delete",
                            new Runnable() {
                                @Override
                                public void run() {
                                    remove(entry);
                                }
                            });
                }
            }
        });
    }

    private void share(Entry entry) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(entry.mime.length() > 0 ? entry.mime : "*/*");
        send.putExtra(Intent.EXTRA_STREAM, entry.uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        activity.startActivity(Intent.createChooser(send, "Share file"));
    }

    private void rename(final Entry entry) {
        String base = entry.name;
        int dot = base.lastIndexOf((char) 46);
        final String extension = dot > 0 ? base.substring(dot) : "";
        String stem = dot > 0 ? base.substring(0, dot) : base;
        Menus.prompt(activity, "Rename file", "New name", stem, "Rename", new Menus.Text() {
            @Override
            public void done(String value) {
                String clean = value == null ? "" : value.trim();
                if (clean.length() == 0) {
                    return;
                }
                try {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Files.FileColumns.DISPLAY_NAME, clean + extension);
                    activity.getContentResolver().update(entry.uri, values, null, null);
                    paint(activity, body, query);
                } catch (Throwable e) {
                    Menus.message(activity, "Android refused the rename",
                            "Only the app that owns a file may rename it on this Android.");
                }
            }
        });
    }

    private void remove(final Entry entry) {
        try {
            activity.getContentResolver().delete(entry.uri, null, null);
            paint(activity, body, query);
        } catch (Throwable e) {
            Menus.message(activity, "Android refused the delete",
                    "This file belongs to another app, so only that app may remove it.");
        }
    }

    // ------------------------------------------------------------ open & info

    static void details(Activity activity, String name, String mime, long size, String folder) {
        StringBuilder body = new StringBuilder();
        body.append("Size  ").append(MediaFile.size(size)).append("\n");
        body.append("Type  ").append(mime == null || mime.length() == 0 ? "unknown" : mime)
                .append("\n");
        String extension = MediaFile.extension(name).toUpperCase(Locale.US);
        body.append("Format  ").append(extension.length() == 0 ? "none" : extension)
                .append("\n");
        if (folder != null && folder.length() > 0) {
            body.append("Where  ").append(folder);
        }
        Menus.message(activity, name, body.toString());
    }

    static void open(Activity activity, Uri uri, String mime, String name) {
        FileOpen.open(activity, uri, mime, name);
    }

    private static void play(Activity activity, Uri uri, String name, String mime,
            boolean video) {
        MediaItem item = new MediaItem();
        item.uri = uri;
        item.path = uri.toString();
        item.name = name;
        item.title = MediaFile.title(name);
        item.mime = mime;
        item.video = video;
        List<MediaItem> queue = new ArrayList<MediaItem>();
        queue.add(item);
        Player.setQueue(queue, 0);
        Intent intent = new Intent(activity, video ? VideoPlayerActivity.class
                : MusicPlayerActivity.class);
        intent.putExtra("key", item.key());
        if (!video) {
            intent.putExtra("restart", true);
        }
        activity.startActivity(intent);
    }

    /** A small text file reads in the app; a long one is handed to a real editor. */
    private static void read(Activity activity, Uri uri, String name) {
        StringBuilder text = new StringBuilder();
        try {
            java.io.InputStream stream = activity.getContentResolver().openInputStream(uri);
            if (stream == null) {
                throw new java.io.IOException("empty");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null && text.length() < 4000) {
                text.append(line).append((char) 10);
            }
            reader.close();
        } catch (Throwable e) {
            Menus.message(activity, name, "This file could not be read. Android may be "
                    + "holding it open, or the file may be damaged.");
            return;
        }
        if (text.length() == 0) {
            Menus.message(activity, name, "The file is empty.");
            return;
        }
        Menus.message(activity, name, text.toString());
    }

    private static void external(Activity activity, Uri uri, String mime, String name) {
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(uri, mime == null || mime.length() == 0 ? "*/*" : mime);
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(Intent.createChooser(view, "Open " + name));
        } catch (ActivityNotFoundException e) {
            Menus.message(activity, name, "No app on this phone opens this format. "
                    + "The file is still here and can be shared, renamed or deleted.");
        } catch (Throwable e) {
            Menus.message(activity, name, "This file could not be opened.");
        }
    }

    /** The same four actions, for a row that belongs to another list. */
    static void actions(final Activity activity, final Uri uri, final String name,
            final String mime, final long size, final String folder, final Runnable after) {
        Menus.sheet(activity, name, new String[]{"Open", "Share", "Details", "Rename",
                "Delete"}, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    open(activity, uri, mime, name);
                } else if (which == 1) {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType(mime.length() > 0 ? mime : "*/*");
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    activity.startActivity(Intent.createChooser(send, "Share file"));
                } else if (which == 2) {
                    details(activity, name, mime, size, folder);
                } else if (which == 3) {
                    renameFile(activity, uri, name, after);
                } else if (which == 4) {
                    Menus.confirm(activity, "Delete " + name,
                            "The file is removed from the phone.", "Delete",
                            new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        activity.getContentResolver().delete(uri, null, null);
                                        if (after != null) {
                                            after.run();
                                        }
                                    } catch (Throwable e) {
                                        Menus.message(activity, "Android refused the delete",
                                                "This file belongs to another app, so only "
                                                        + "that app may remove it.");
                                    }
                                }
                            });
                }
            }
        });
    }

    private static void renameFile(final Activity activity, final Uri uri, String name,
            final Runnable after) {
        int dot = name.lastIndexOf((char) 46);
        final String extension = dot > 0 ? name.substring(dot) : "";
        String stem = dot > 0 ? name.substring(0, dot) : name;
        Menus.prompt(activity, "Rename file", "New name", stem, "Rename", new Menus.Text() {
            @Override
            public void done(String value) {
                String clean = value == null ? "" : value.trim();
                if (clean.length() == 0) {
                    return;
                }
                try {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Files.FileColumns.DISPLAY_NAME, clean + extension);
                    activity.getContentResolver().update(uri, values, null, null);
                    if (after != null) {
                        after.run();
                    }
                } catch (Throwable e) {
                    Menus.message(activity, "Android refused the rename",
                            "Only the app that owns a file may rename it on this Android.");
                }
            }
        });
    }
}