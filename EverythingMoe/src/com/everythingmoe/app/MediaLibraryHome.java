package com.everythingmoe.app;

import android.app.Activity;
import android.content.ContentUris;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Draws the media library home dashboard: counts, volume bars and the room cards. */
final class MediaLibraryHome {
    private final MediaLibraryActivity host;

    MediaLibraryHome(MediaLibraryActivity host) {
        this.host = host;
    }

    /** The offline dashboard: what the phone holds and the rooms behind it. */
    void homePaint() {
        homeCount();
        if (host.status != null) {
            host.status.setText(MediaLibraryActivity.mediaPermitted(host)
                    ? "Everything this phone is holding"
                    : "Allow access to see what is on the phone");
        }
        homeStorage();
        if (!MediaLibraryActivity.mediaPermitted(host)) {
            homeAsk();
        }
        homeRooms();
        // The newest host.files themselves are no longer stacked on host page: what is new is
        // a tap into a room or into Recent, and the home page stays a way in.
    }

    private void homeCount() {
        host.photos = 0;
        host.videos = 0;
        host.audio = 0;
        host.files = 0;
        host.photoBytes = 0;
        host.videoBytes = 0;
        host.audioBytes = 0;
        host.fileBytes = 0;
        java.util.Arrays.fill(host.typeCounts, 0L);
        java.util.Arrays.fill(host.typeBytes, 0L);
        if (!MediaLibraryActivity.mediaPermitted(host)) {
            return;
        }
        Cursor cursor = null;
        try {
            cursor = host.getContentResolver().query(FilesPane.filesUri(), new String[]{
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.MIME_TYPE}, null, null, null);
            while (cursor != null && cursor.moveToNext()) {
                int type = cursor.getInt(0);
                long size = Math.max(0, cursor.getLong(1));
                String name = cursor.getString(2) == null ? "" : cursor.getString(2);
                String mime = cursor.getString(3) == null ? "" : cursor.getString(3);
                if (type == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE) {
                    host.photos++;
                    host.photoBytes += size;
                } else if (type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) {
                    host.videos++;
                    host.videoBytes += size;
                } else if (type == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO) {
                    host.audio++;
                    host.audioBytes += size;
                } else {
                    host.files++;
                    host.fileBytes += size;
                }
                for (int i = 0; i < host.typeCounts.length; i++) {
                    if (FilesPane.matches(i, name, mime, type)) {
                        host.typeCounts[i]++;
                        host.typeBytes[i] += size;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    /** Both volumes, each with its own bar and its own folder tree behind it. */
    private void homeStorage() {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 18f));
        card.setPadding(Ui.dp(host, 16), Ui.dp(host, 14), Ui.dp(host, 16), Ui.dp(host, 12));

        long total = 0;
        long free = 0;
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            total = stat.getTotalBytes();
            free = stat.getAvailableBytes();
        } catch (Throwable ignored) {
        }

        final long phoneTotal = total;
        final long phoneFree = free;
        card.addView(storageLine("This phone", free, total, Ui.ACCENT,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.folderVolume = 0;
                        host.open(MediaLibraryActivity.TAB_FOLDERS);
                    }
                }));

        File cardDir = null;
        try {
            File[] dirs = host.getExternalFilesDirs(null);
            if (dirs != null && dirs.length > 1) {
                cardDir = dirs[1];
            }
        } catch (Throwable ignored) {
        }
        if (cardDir != null) {
            try {
                final StatFs cardStat = new StatFs(cardDir.getAbsolutePath());
                final long cardTotal = cardStat.getTotalBytes();
                final long cardFree = cardStat.getAvailableBytes();
                card.addView(storageLine("Card", cardFree, cardTotal, 0xFF7FD1B0,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                host.folderVolume = 1;
                                host.open(MediaLibraryActivity.TAB_FOLDERS);
                            }
                        }));
            } catch (Throwable ignored) {
            }
        }
        if (phoneTotal <= 0 && cardDir == null) {
            card.addView(Ui.label(host, R.string.lbl_no_storage_to_read, 11f,
                    Ui.TEXT_DIM, false));
        } else {
            TextView hint = Ui.label(host, cardDir == null
                    ? "Tap a volume to open its folders"
                    : "Tap either volume to open its folders", 10.5f, Ui.ACCENT, false);
            hint.setPadding(0, Ui.dp(host, 10), 0, 0);
            card.addView(hint);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(host, 14);
        host.content.addView(card, lp);
    }

    /** A named volume with its own bar, so the card reads like the phone does. */
    private View storageLine(String name, long free, long total, int tint,
            View.OnClickListener onClick) {
        LinearLayout block = new LinearLayout(host);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, Ui.dp(host, 12), 0, 0);

        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.label(host, name, 13f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.label(host, MediaFile.size(free) + " free", 11f, tint, true));
        block.addView(head);

        LinearLayout track = new LinearLayout(host);
        track.setOrientation(LinearLayout.HORIZONTAL);
        int height = Ui.dp(host, 7);
        LinearLayout.LayoutParams trackParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height);
        trackParams.topMargin = Ui.dp(host, 10);
        trackParams.bottomMargin = Ui.dp(host, 8);
        View usedPart = new View(host);
        usedPart.setBackground(Ui.solid(host, tint, 4f));
        View freePart = new View(host);
        freePart.setBackground(Ui.solid(host, Ui.withAlpha(Ui.STROKE, 0.9f), 4f));
        float usedWeight = total > 0 ? (float) (total - free) / total : 0f;
        track.addView(usedPart, new LinearLayout.LayoutParams(0, height,
                Math.max(0.02f, usedWeight)));
        track.addView(freePart, new LinearLayout.LayoutParams(0, height,
                Math.max(0.02f, 1f - usedWeight)));
        block.addView(track, trackParams);

        block.addView(Ui.label(host, MediaFile.size(total - free) + " used  \u00b7  "
                + MediaFile.size(total) + " total", 11f, Ui.TEXT_DIM, false));
        if (onClick != null) {
            block.setClickable(true);
            block.setOnClickListener(onClick);
        }
        return block;
    }

    private void homeAsk() {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(host, 16), Ui.dp(host, 14), Ui.dp(host, 16), Ui.dp(host, 14));
        card.addView(Ui.label(host, R.string.lbl_let_the_app_see, 14f, Ui.TEXT, true));
        TextView note = Ui.label(host, R.string.lbl_media_note, 11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(host, 6), 0, Ui.dp(host, 10));
        card.addView(note);
        TextView allow = Ui.label(host, R.string.lbl_allow_access, 12f, Ui.ON_ACCENT, true);
        allow.setGravity(Gravity.CENTER);
        allow.setBackground(Ui.rounded(host, Ui.ACCENT, Ui.ACCENT, 10f));
        allow.setPadding(Ui.dp(host, 12), Ui.dp(host, 9), Ui.dp(host, 12), Ui.dp(host, 9));
        allow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.askPermission();
            }
        });
        card.addView(allow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(host, 14);
        host.content.addView(card, lp);
    }

    private void homeRooms() {
        TextView head = Ui.label(host, R.string.lbl_rooms, 10f, Ui.HINT, true);
        head.setLetterSpacing(0.16f);
        head.setPadding(0, Ui.dp(host, 2), 0, Ui.dp(host, 8));
        host.content.addView(head);

        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(homeCard(PlayerIcons.PHOTO, null, "Photos", host.photos + " photos",
                MediaFile.size(host.photoBytes), Ui.ACCENT, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.open(MediaLibraryActivity.TAB_PHOTOS);
                    }
                }), homeCell(0));
        row.addView(homeCard("\u25b6", "Videos", host.videos + " videos",
                MediaFile.size(host.videoBytes), 0xFF6FB6F0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.open(MediaLibraryActivity.TAB_VIDEOS);
                    }
                }), homeCell(1));
        host.content.addView(row);

        LinearLayout row2 = new LinearLayout(host);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(0, Ui.dp(host, 10), 0, 0);
        row2.addView(homeCard("\u266b", "Audio", host.audio + " tracks",
                MediaFile.size(host.audioBytes), 0xFFC58AF0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.open(MediaLibraryActivity.TAB_MUSIC);
                    }
                }), homeCell(0));
        row2.addView(homeCard(PlayerIcons.FOLDER, null, "Files", host.files + " other files",
                MediaFile.size(host.fileBytes), 0xFFF0A86F, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.open(MediaLibraryActivity.TAB_FILES);
                    }
                }), homeCell(1));
        host.content.addView(row2);

        java.util.List<MediaItem.Playlist> lists = MediaItem.playlists(host);
        long recentCount = 0;
        for (MediaItem item : MediaItem.recent(host, 200)) {
            recentCount++;
        }
        LinearLayout row3 = new LinearLayout(host);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.setPadding(0, Ui.dp(host, 10), 0, 0);
        row3.addView(homeCard("\u25f4", "Recent", recentCount + " played",
                "Newest first", 0xFF7FD1B0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.open(MediaLibraryActivity.TAB_RECENT);
                    }
                }), homeCell(0));
        row3.addView(homeCard("\u2630", "Playlists", lists.size()
                + (lists.size() == 1 ? " list" : " lists"), "Your own order", 0xFFE0C36A,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.open(MediaLibraryActivity.TAB_PLAYLISTS);
                    }
                }), homeCell(1));
        host.content.addView(row3);

    }

    private View typeCard(final int index) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 14f));
        card.setPadding(Ui.dp(host, 12), Ui.dp(host, 10), Ui.dp(host, 12), Ui.dp(host, 10));
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Extras.setLibraryFilter(host, index);
                host.filesPane.setFilter(index);
                host.open(MediaLibraryActivity.TAB_FILES);
            }
        });
        card.addView(Ui.label(host, FilesPane.FILTERS[index], 12.5f, Ui.TEXT, false));
        TextView count = Ui.label(host, host.typeCounts[index]
                + (host.typeCounts[index] == 1 ? " file" : " files") + "  \u00b7  "
                + MediaFile.size(host.typeBytes[index]), 10f, Ui.HINT, false);
        count.setPadding(0, Ui.dp(host, 3), 0, 0);
        card.addView(count);
        return card;
    }

    private LinearLayout.LayoutParams homeCell(int side) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (side == 0) {
            lp.rightMargin = Ui.dp(host, 5);
        } else {
            lp.leftMargin = Ui.dp(host, 5);
        }
        return lp;
    }

    private View homeCard(String mark, String title, String count, String size, int tint,
            View.OnClickListener tap) {
        return homeCard(0, mark, title, count, size, tint, tap);
    }

    private View homeCard(int icon, String mark, String title, String count, String size,
            int tint, View.OnClickListener tap) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 18f));
        card.setPadding(Ui.dp(host, 14), Ui.dp(host, 14), Ui.dp(host, 14), Ui.dp(host, 14));
        card.setClickable(true);
        card.setOnClickListener(tap);
        if (icon != 0) {
            PlayerIcons.IconView drawn = new PlayerIcons.IconView(host, icon, tint);
            card.addView(drawn, new LinearLayout.LayoutParams(Ui.dp(host, 26), Ui.dp(host, 26)));
        } else {
            card.addView(Ui.label(host, mark, 20f, tint, false));
        }
        TextView name = Ui.label(host, title, 15f, Ui.TEXT, true);
        name.setPadding(0, Ui.dp(host, 8), 0, 0);
        card.addView(name);
        card.addView(Ui.label(host, count, 11f, Ui.TEXT_DIM, false));
        TextView bytes = Ui.label(host, size, 11f, Ui.HINT, false);
        bytes.setPadding(0, Ui.dp(host, 2), 0, 0);
        card.addView(bytes);
        return card;
    }

    private void homeRecent() {
        TextView head = Ui.label(host, host.query.length() > 0 ? "MATCHING FILES" : "RECENT",
                10f, Ui.HINT, true);
        head.setLetterSpacing(0.16f);
        head.setPadding(0, Ui.dp(host, 20), 0, Ui.dp(host, 10));
        host.content.addView(head);

        if (!MediaLibraryActivity.mediaPermitted(host)) {
            host.content.addView(Ui.label(host, R.string.lbl_allow_access_to_see,
                    12f, Ui.TEXT_DIM, false));
            return;
        }
        List<String[]> found = new ArrayList<String[]>();
        Cursor cursor = null;
        try {
            String where = null;
            String[] args = null;
            if (host.query.length() > 0) {
                where = MediaStore.Files.FileColumns.DISPLAY_NAME + " LIKE ?";
                args = new String[]{"%" + host.query + "%"};
            }
            String relative = Build.VERSION.SDK_INT >= 29
                    ? MediaStore.Files.FileColumns.RELATIVE_PATH
                    : MediaStore.Files.FileColumns.DATA;
            cursor = host.getContentResolver().query(FilesPane.filesUri(), new String[]{
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.Files.FileColumns.MIME_TYPE,
                    relative}, where, args,
                    MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC");
            while (cursor != null && cursor.moveToNext() && found.size() < 40) {
                String name = cursor.getString(1);
                if (name == null) {
                    continue;
                }
                String folder = cursor.getString(5);
                found.add(new String[]{String.valueOf(cursor.getLong(0)), name,
                        String.valueOf(cursor.getLong(2)), String.valueOf(cursor.getInt(3)),
                        cursor.getString(4) == null ? "" : cursor.getString(4),
                        folder == null ? "" : folder});
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        if (found.isEmpty()) {
            host.content.addView(Ui.label(host, host.query.length() > 0
                    ? "Nothing on this phone matches \u201c" + host.query + "\u201d"
                    : "No files yet.", 12f, Ui.TEXT_DIM, false));
            return;
        }
        for (final String[] item : found) {
            host.content.addView(homeRow(item));
        }
    }

    private View homeRow(final String[] item) {
        final String name = item[1];
        final long size = Long.parseLong(item[2]);
        final int type = Integer.parseInt(item[3]);
        final String mime = item[4];
        final String folder = item[5];
        Uri uri = ContentUris.withAppendedId(FilesPane.filesUri(), Long.parseLong(item[0]));

        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 12f));
        row.setPadding(Ui.dp(host, 12), Ui.dp(host, 10), Ui.dp(host, 8), Ui.dp(host, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(host, 7);
        row.setLayoutParams(lp);

        TextView badge = Ui.label(host,
                MediaFile.extension(name).toUpperCase(new Locale("en")).length() > 4
                        ? MediaFile.extension(name).toUpperCase(new Locale("en")).substring(0, 4)
                        : MediaFile.extension(name).toUpperCase(new Locale("en")),
                9f, Ui.TEXT_DIM, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 7f));
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(host, 44), Ui.dp(host, 30)));

        LinearLayout texts = new LinearLayout(host);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(host, 10), 0, 0, 0);
        TextView title = Ui.label(host, name, 12.5f, Ui.TEXT, false);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        texts.addView(title);
        TextView sub = Ui.label(host, MediaFile.size(size) + (folder.length() > 0
                ? "  \u00b7  " + folder : ""), 10f, Ui.HINT, false);
        sub.setSingleLine(true);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Uri target = uri;
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FilesPane.open(host, target, mime, name);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                FilesPane.details(host, name, mime, size, folder);
                return true;
            }
        });
        return row;
    }
}
