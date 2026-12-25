package com.everythingmoe.app;

import android.graphics.Bitmap;
import android.widget.HorizontalScrollView;
import android.os.Environment;
import android.os.StatFs;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.content.Intent;
import android.widget.Toast;
import android.graphics.Color;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import android.content.ClipData;
import java.util.LinkedHashSet;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import android.content.pm.ResolveInfo;
import android.content.pm.PackageManager;
import java.util.List;
import java.util.Locale;

/**
 * View drawing for My Files: the home screen, sources, albums, tab strip, list/grid/
 * waterfall painting and the row icon helpers. State stays in the host activity.
 */
final class MyFilesViews {

    private final MyFilesActivity host;

    MyFilesViews(MyFilesActivity host) {
        this.host = host;
    }

    void drawContent() {
        if (host.screen == MyFilesActivity.SC_HOME) {
            drawHome();
            return;
        }
        if (host.screen == MyFilesActivity.SC_ARCHIVE) {
            if (host.archiveLoading) {
                host.content.addView(emptyCard("Reading archive",
                        "The files inside this archive show up in a moment."));
            } else if (host.archiveError.length() > 0) {
                host.content.addView(emptyCard("Could not open this archive", host.archiveError));
            } else if (host.rows.isEmpty()) {
                if (host.query.length() > 0) {
                    host.content.addView(emptyCard("Nothing matches",
                            "No item here has \u201c" + host.query + "\u201d in its name."));
                } else {
                    host.content.addView(emptyCard("This folder is empty",
                            "Files inside this archive show up here."));
                }
            } else {
                paintList(host.rows, new MyFilesActivity.TileMaker() {
                    @Override
                    public View make(MyFilesActivity.Row row, int index, int cell) {
                        return host.tiles.listRow(row);
                    }
                });
            }
            return;
        }
        if (host.screen == MyFilesActivity.SC_PHOTOS && host.album == null && host.query.length() == 0) {
            drawAlbums(false);
            return;
        }
        if (host.screen == MyFilesActivity.SC_CATEGORY && host.category == MyFilesActivity.CAT_VIDEOS && host.album == null
                && host.query.length() == 0) {
            drawAlbums(true);
            return;
        }
        if (host.screen == MyFilesActivity.SC_PHOTOS) {
            if (host.rows.isEmpty()) {
                host.content.addView(emptyCard("No photos here", "Nothing on this phone matches that name."));
                return;
            }
            final int width = host.getResources().getDisplayMetrics().widthPixels;
            if (host.albumView == MyFilesActivity.VIEW_LIST) {
                paintList(host.rows, new MyFilesActivity.TileMaker() {
                    @Override
                    public View make(MyFilesActivity.Row row, int index, int cell) {
                        return host.tiles.listRow(row);
                    }
                });
            } else if (host.albumView == MyFilesActivity.VIEW_GRID) {
                final int cell = Math.max(Ui.dp(host, 60),
                        (width - Ui.dp(host, 32) - Ui.dp(host, 12)) / 3);
                paintGrid(host.rows, 3, 6, new MyFilesActivity.TileMaker() {
                    @Override
                    public View make(MyFilesActivity.Row row, int index, int ignored) {
                        return host.tiles.photoTile(row, cell);
                    }
                });
            } else {
                paintWaterfall(host.rows, 8, new MyFilesActivity.WaterfallMaker() {
                    @Override
                    public View make(MyFilesActivity.Row row, int index, int colWidth, int[] outHeight) {
                        return host.tiles.photoWaveTile(row, colWidth, outHeight);
                    }
                });
            }
            return;
        }

        // Category, folder, recents and apps screens.
        if (host.screen == MyFilesActivity.SC_FOLDER) {
            if (!AllFiles.granted(host)) {
                host.addTop(permissionCard());
            }
        }
        if (host.screen == MyFilesActivity.SC_CATEGORY && host.category == MyFilesActivity.CAT_DOCS) {
            host.addTop(tabStrip(MyFilesActivity.DOC_TABS, host.docTab, 0));
        } else if (host.screen == MyFilesActivity.SC_CATEGORY && host.category == MyFilesActivity.CAT_ARCHIVES) {
            host.addTop(tabStrip(MyFilesActivity.ARCHIVE_TABS, host.archTab, 1));
        } else if (host.screen == MyFilesActivity.SC_CATEGORY && host.category == MyFilesActivity.CAT_APKS) {
            host.addTop(tabStrip(MyFilesActivity.APK_TABS, host.apkTab, 2));
        }
        int mode = host.screen == MyFilesActivity.SC_RECENTS || host.screen == MyFilesActivity.SC_APPS ? MyFilesActivity.VIEW_LIST
                : host.screen == MyFilesActivity.SC_FOLDER ? host.fileView : host.catView;
        if (host.rows.isEmpty()) {
            String title;
            String body;
            if (host.query.length() > 0) {
                title = "Nothing matches";
                body = "No item here has \u201c" + host.query + "\u201d in its name.";
            } else if (host.screen == MyFilesActivity.SC_FOLDER) {
                title = "This folder is empty";
                body = "Files you put here show up in this list.";
            } else if (host.screen == MyFilesActivity.SC_CATEGORY && host.category == MyFilesActivity.CAT_APKS && host.apkTab == 1) {
                title = "Nothing installed";
                body = "No APK on this phone belongs to an app that is already installed.";
            } else if (host.screen == MyFilesActivity.SC_APPS) {
                title = "No apps found";
                body = "Apps you can open from the home screen show up here.";
            } else {
                title = "Nothing here yet";
                body = "Files of this kind on this phone show up here.";
            }
            host.content.addView(emptyCard(title, body));
            return;
        }
        final int width = host.getResources().getDisplayMetrics().widthPixels;
        if (mode == MyFilesActivity.VIEW_LIST) {
            paintList(host.rows, new MyFilesActivity.TileMaker() {
                @Override
                public View make(MyFilesActivity.Row row, int index, int cell) {
                    return host.tiles.listRow(row);
                }
            });
        } else if (mode == MyFilesActivity.VIEW_GRID) {
            final int cell = Math.max(Ui.dp(host, 60),
                    (width - Ui.dp(host, 32) - Ui.dp(host, 20)) / 3);
            paintGrid(host.rows, 3, 10, new MyFilesActivity.TileMaker() {
                @Override
                public View make(MyFilesActivity.Row row, int index, int ignored) {
                    return host.tiles.gridTile(row, cell);
                }
            });
        } else {
            paintWaterfall(host.rows, 8, new MyFilesActivity.WaterfallMaker() {
                @Override
                public View make(MyFilesActivity.Row row, int index, int colWidth, int[] outHeight) {
                    return host.tiles.fileWaveTile(row, colWidth, outHeight);
                }
            });
        }
    }

    void drawHome() {
        host.refreshEntries();
        host.content.removeAllViews();

        // Storage cards.
        long total = 0;
        long free = 0;
        long freeAll = 0;
        try {
            StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
            total = stat.getTotalBytes();
            free = stat.getAvailableBytes();
            freeAll = stat.getFreeBytes();
        } catch (Throwable ignored) {
        }
        File cardRoot = AllFiles.cardRoot(host);
        long cardTotal = 0;
        long cardFree = 0;
        long cardFreeAll = 0;
        boolean hasCard = false;
        if (cardRoot != null) {
            try {
                StatFs stat = new StatFs(cardRoot.getAbsolutePath());
                cardTotal = stat.getTotalBytes();
                cardFree = stat.getAvailableBytes();
                cardFreeAll = stat.getFreeBytes();
                hasCard = cardTotal > 0;
            } catch (Throwable ignored) {
            }
        }
        LinearLayout storageRow = new LinearLayout(host);
        storageRow.setOrientation(LinearLayout.HORIZONTAL);
        storageRow.setPadding(0, Ui.dp(host, 12), 0, Ui.dp(host, 18));
        boolean swapped = host.getSharedPreferences("myfiles_storage", android.content.Context.MODE_PRIVATE)
                .getBoolean("swapped", false);
        if (!swapped) {
            storageRow.addView(storageCard("All files", free, freeAll, total, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openFolderRoot(0, AllFiles.phoneRoot());
                }
            }), cellParams(0, 2, 8));
            if (hasCard) {
                storageRow.addView(storageCard("SD card", cardFree, cardFreeAll, cardTotal,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                openFolderRoot(1, AllFiles.cardRoot(host));
                            }
                        }), cellParams(1, 2, 8));
            } else {
                View spacer = new View(host);
                storageRow.addView(spacer, cellParams(1, 2, 8));
            }
        } else {
            if (hasCard) {
                storageRow.addView(storageCard("SD card", cardFree, cardFreeAll, cardTotal,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                openFolderRoot(1, AllFiles.cardRoot(host));
                            }
                        }), cellParams(0, 2, 8));
            } else {
                View spacer = new View(host);
                storageRow.addView(spacer, cellParams(0, 2, 8));
            }
            storageRow.addView(storageCard("All files", free, freeAll, total, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openFolderRoot(0, AllFiles.phoneRoot());
                }
            }), cellParams(1, 2, 8));
        }
        host.content.addView(storageRow);

        // Counts for the host.category host.tiles.
        int photoCount = 0;
        int videoCount = 0;
        int audioCount = 0;
        int docCount = 0;
        int apkCount = 0;
        int archiveCount = 0;
        for (MyFilesActivity.Entry e : host.entries) {
            if (e.mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE) {
                photoCount++;
            }
            if (e.mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) {
                videoCount++;
            } else if (e.mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO) {
                audioCount++;
            }
            if (FilesPane.matches(4, e.name, e.mime, e.mediaType)) {
                docCount++;
            }
            if (e.name.toLowerCase(Locale.US).endsWith(".apk")) {
                apkCount++;
            }
            if (FilesPane.matches(15, e.name, e.mime, e.mediaType)) {
                archiveCount++;
            }
        }
        int appCount = buildAppCount();

        // A clear gap after the two storage boxes, then the category boxes in the
        // order the user set with a long press.
        View gap = new View(host);
        host.content.addView(gap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(host, 10)));
        final String[] ids = MyFilesOrder.IDS;
        int[] kinds = {MyFilesArt.IMAGE, MyFilesArt.VIDEO, MyFilesArt.AUDIO, MyFilesArt.DOC,
                MyFilesArt.APK, MyFilesArt.ARCHIVE, MyFilesArt.APPS};
        int[] colors = {0xFF2E7DFF, 0xFF7A58E8, 0xFFFF8A2E, 0xFF2E9DFF, 0xFF4CAF5F,
                0xFFA9744F, 0xFF4C6FFF};
        String[] names = {"Photos", "Videos", "Audio", "Documents", "APKs", "Archives", "Apps"};
        int[] counts = {photoCount, videoCount, audioCount, docCount, apkCount, archiveCount,
                appCount};
        View[] tiles = new View[ids.length];
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            tiles[i] = categoryTile(kinds[i], colors[i], names[i], counts[i], id,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            openTile(id);
                        }
                    });
        }
        List<String> order = MyFilesOrder.order(host);
        for (int start = 0; start < order.size(); start += 3) {
            View a = tileById(tiles, ids, order.get(start));
            View b = start + 1 < order.size() ? tileById(tiles, ids, order.get(start + 1)) : null;
            View c = start + 2 < order.size() ? tileById(tiles, ids, order.get(start + 2)) : null;
            addTileRow(a, b, c);
        }
    }

    /** A box of one category, found by its id. */
    View tileById(View[] tiles, String[] ids, String id) {
        for (int i = 0; i < ids.length; i++) {
            if (ids[i].equals(id)) {
                return tiles[i];
            }
        }
        return null;
    }

    /** The box a long press lifted, waiting for a second box to swap with. */
    static String pendingSwap;

    void openTile(String id) {
        if ("photos".equals(id)) {
            host.openPhotos();
        } else if ("videos".equals(id)) {
            host.openCategory(MyFilesActivity.CAT_VIDEOS);
        } else if ("audio".equals(id)) {
            host.openCategory(MyFilesActivity.CAT_AUDIO);
        } else if ("docs".equals(id)) {
            host.openCategory(MyFilesActivity.CAT_DOCS);
        } else if ("apks".equals(id)) {
            host.openCategory(MyFilesActivity.CAT_APKS);
        } else if ("archives".equals(id)) {
            host.openCategory(MyFilesActivity.CAT_ARCHIVES);
        } else if ("apps".equals(id)) {
            host.screen = MyFilesActivity.SC_APPS;
            host.selecting = false;
            host.selected.clear();
            host.query = "";
            host.searchOpen = false;
            host.render();
            host.scroll.scrollTo(0, 0);
        }
    }

    int buildAppCount() {
        PackageManager pm = host.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        int count = 0;
        try {
            List<ResolveInfo> list = pm.queryIntentActivities(main, 0);
            Set<String> pkgs = new HashSet<String>();
            if (list != null) {
                for (ResolveInfo ri : list) {
                    if (ri != null && ri.activityInfo != null) {
                        pkgs.add(ri.activityInfo.packageName);
                    }
                }
            }
            count = pkgs.size();
        } catch (Throwable ignored) {
        }
        return count;
    }

    LinearLayout.LayoutParams cellParams(int column, int columns, int gapDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (column > 0) {
            lp.leftMargin = Ui.dp(host, gapDp);
        }
        return lp;
    }

    void addTileRow(View a, View b, View c) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 0, 0, Ui.dp(host, 8));
        int tileH = Ui.dp(host, 112);
        LinearLayout.LayoutParams p0 = cellParams(0, 3, 8);
        p0.height = tileH;
        row.addView(a, p0);
        LinearLayout.LayoutParams p1 = cellParams(1, 3, 8);
        p1.height = tileH;
        row.addView(b != null ? b : new View(host), p1);
        LinearLayout.LayoutParams p2 = cellParams(2, 3, 8);
        p2.height = tileH;
        row.addView(c != null ? c : new View(host), p2);
        host.content.addView(row);
    }


    /** The storage size the phone advertises: 64, 128, 256 GB and so on. */


    /** The phone's real capacity: the advertised size unless the partition is almost full size (SD card). */

    View storageCard(String name, long free, long freeAll, long total,
                             View.OnClickListener tap) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 18f));
        card.setPadding(Ui.dp(host, 14), Ui.dp(host, 14), Ui.dp(host, 14), Ui.dp(host, 16));
        card.setClickable(true);
        card.setOnClickListener(tap);
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                android.content.SharedPreferences sp = host.getSharedPreferences("myfiles_storage", android.content.Context.MODE_PRIVATE);
                boolean cur = sp.getBoolean("swapped", false);
                sp.edit().putBoolean("swapped", !cur).apply();
                host.render();
                return true;
            }
        });
        card.setMinimumHeight(Ui.dp(host, 148));
        card.addView(host.serif(name, 16f, Ui.TEXT, true));
        long nominal = MyFilesUtil.nominalBytes(total);
        long effective = MyFilesUtil.effectiveTotal(total, nominal);
        long freeBytes = freeAll > 0 ? freeAll : free;
        long used = effective > freeBytes ? effective - freeBytes : 0;
        LinearLayout line = new LinearLayout(host);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.BOTTOM);
        line.setPadding(0, Ui.dp(host, 6), 0, Ui.dp(host, 12));
        TextView big = host.serif(nominal > 0 ? MyFilesUtil.usedSize(used) : "0 GB", 26f, Ui.TEXT, true);
        big.setSingleLine(true);
        line.addView(big);
        TextView of = Ui.label(host, nominal > 0 ? "  |  " + MyFilesUtil.totalSize(total) : "", 12f,
                Ui.TEXT_DIM, false);
        of.setSingleLine(true);
        of.setPadding(0, 0, 0, Ui.dp(host, 3));
        line.addView(of);
        card.addView(line);
        LinearLayout track = new LinearLayout(host);
        track.setOrientation(LinearLayout.HORIZONTAL);
        int h = Ui.dp(host, 4);
        View fill = new View(host);
        fill.setBackground(Ui.solid(host, MyFilesArt.BLUE, 2f));
        View rest = new View(host);
        rest.setBackground(Ui.solid(host, Ui.withAlpha(Ui.STROKE, 1f), 2f));
        float ratio = effective > 0 ? (float) used / effective : 0f;
        track.addView(fill, new LinearLayout.LayoutParams(0, h, Math.max(0.02f, ratio)));
        track.addView(rest, new LinearLayout.LayoutParams(0, h, Math.max(0.02f, 1f - ratio)));
        card.addView(track, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));
        return card;
    }

    View categoryTile(int kind, int color, String name, int count, final String id,
                              View.OnClickListener tap) {
        LinearLayout tile = new LinearLayout(host);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        if (id != null && id.equals(pendingSwap)) {
            tile.setBackground(Ui.rounded(host, Ui.withAlpha(MyFilesArt.BLUE, 0.20f),
                    MyFilesArt.BLUE, 20f));
        } else {
            tile.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 20f));
        }
        tile.setPadding(Ui.dp(host, 6), Ui.dp(host, 15), Ui.dp(host, 6), Ui.dp(host, 12));
        tile.setClickable(true);
        tile.setOnClickListener(tap);
        tile.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (pendingSwap == null) {
                    pendingSwap = id;
                    android.widget.Toast.makeText(host, "Long press another box to swap",
                            android.widget.Toast.LENGTH_SHORT).show();
                } else if (pendingSwap.equals(id)) {
                    pendingSwap = null;
                } else {
                    MyFilesOrder.swap(host, pendingSwap, id);
                    pendingSwap = null;
                }
                host.render();
                return true;
            }
        });
        View icon = MyFilesArt.tile(host, kind, color, 40f);
        tile.addView(icon, new LinearLayout.LayoutParams(Ui.dp(host, 40), Ui.dp(host, 40)));
        TextView label = host.serif(name, 14f, Ui.TEXT, true);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, Ui.dp(host, 9), 0, 0);
        tile.addView(label);
        TextView number = Ui.label(host, String.valueOf(count), 11.5f, Ui.TEXT_DIM, false);
        number.setGravity(Gravity.CENTER);
        number.setPadding(0, Ui.dp(host, 2), 0, 0);
        tile.addView(number);
        return tile;
    }

    void drawSources() {
        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, Ui.dp(host, 8), 0, Ui.dp(host, 6));
        head.addView(host.serif("Sources", 17f, Ui.TEXT, true), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView arrow = MyFilesArt.mark(host,
                host.sourcesOpen ? MyFilesArt.CHEVRON_UP : MyFilesArt.CHEVRON_DOWN, Ui.TEXT_DIM, 18f);
        arrow.setPadding(Ui.dp(host, 10), Ui.dp(host, 6), Ui.dp(host, 10), Ui.dp(host, 6));
        arrow.setContentDescription("Show or hide sources");
        arrow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.sourcesOpen = !host.sourcesOpen;
                host.render();
            }
        });
        head.addView(arrow);
        host.content.addView(head);
        if (!host.sourcesOpen) {
            return;
        }
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 16f));
        box.addView(sourceRow(MyFilesArt.BLUETOOTH, 0xFF2E7DFF, "Bluetooth", 0));
        box.addView(sourceDivider());
        box.addView(sourceRow(MyFilesArt.DOWNLOAD, 0xFF2EBE6E, "Downloads", 1));
        box.addView(sourceDivider());
        box.addView(sourceRow(MyFilesArt.CHAT, 0xFFA64DFF, "Messenger", 2));
        host.content.addView(box);
    }

    View sourceDivider() {
        View line = new View(host);
        line.setBackgroundColor(Ui.withAlpha(Ui.STROKE, 0.8f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = Ui.dp(host, 58);
        line.setLayoutParams(lp);
        return line;
    }

    View sourceRow(int kind, int color, String name, final int which) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(host, 14), Ui.dp(host, 11), Ui.dp(host, 12), Ui.dp(host, 11));
        View icon = MyFilesArt.tile(host, kind, color, 34f);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(host, 34), Ui.dp(host, 34)));
        TextView label = host.serif(name, 15f, Ui.TEXT, false);
        label.setPadding(Ui.dp(host, 12), 0, 0, 0);
        row.addView(label, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView chevron = MyFilesArt.mark(host, MyFilesArt.CHEVRON, Ui.TEXT_DIM, 18f);
        row.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(host, 18), Ui.dp(host, 18)));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSource(which);
            }
        });
        return row;
    }

    void openSource(int which) {
        File root = AllFiles.phoneRoot();
        if (root == null) {
            return;
        }
        File target = null;
        if (which == 0) {
            target = firstDir(root, "Bluetooth", "Download/Bluetooth");
        } else if (which == 1) {
            target = firstDir(root, "Download", "Downloads");
        } else {
            target = firstDir(root, "Messenger", "Download/Messenger",
                    "Android/media/com.facebook.orca", "Pictures/Messenger",
                    "Android/media/com.facebook.lite");
        }
        if (target == null || !target.isDirectory()) {
            Toast.makeText(host, "That folder is not on this phone", Toast.LENGTH_SHORT).show();
            return;
        }
        openFolderRoot(0, target);
    }

    File firstDir(File root, String... names) {
        for (String name : names) {
            File f = new File(root, name);
            if (f.isDirectory()) {
                return f;
            }
        }
        return null;
    }

    void openFolderRoot(int whichVolume, File target) {
        host.volume = whichVolume;
        host.dir = target;
        host.screen = MyFilesActivity.SC_FOLDER;
        host.album = null;
        host.selecting = false;
        host.selected.clear();
        host.query = "";
        host.searchOpen = false;
        host.closeKeyboard();
        host.render();
        host.scroll.scrollTo(0, 0);
    }

    void drawAlbums(final boolean video) {
        if (host.albums.isEmpty()) {
            host.content.addView(emptyCard(video ? "No videos yet" : "No photos yet",
                    video ? "Videos on this phone show up here as folders."
                            : "Pictures on this phone show up here as albums."));
            return;
        }
        final int width = host.getResources().getDisplayMetrics().widthPixels;
        final int mode = video ? host.catView : host.photoView;
        if (mode == MyFilesActivity.VIEW_LIST) {
            for (final MyFilesActivity.Album a : host.albums) {
                LinearLayout wrap = new LinearLayout(host);
                wrap.setOrientation(LinearLayout.VERTICAL);
                LinearLayout row = new LinearLayout(host);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(host, 2), Ui.dp(host, 9), Ui.dp(host, 4), Ui.dp(host, 9));
                FrameLayout thumb = new FrameLayout(host);
                thumb.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 10f));
                thumb.setClipToOutline(true);
                ImageView img = new ImageView(host);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb.addView(img, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                loadCover(img, a, 160);
                row.addView(thumb, new LinearLayout.LayoutParams(
                        Ui.dp(host, 52), Ui.dp(host, 52)));
                LinearLayout texts = new LinearLayout(host);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(Ui.dp(host, 12), 0, 0, 0);
                TextView name = host.serif(host.albumName(a, video), 15.5f, Ui.TEXT, false);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(name);
                TextView count = Ui.label(host, a.count + (a.count == 1 ? " item" : " items"),
                        11.5f, Ui.TEXT_DIM, false);
                count.setPadding(0, Ui.dp(host, 2), 0, 0);
                texts.addView(count);
                row.addView(texts, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                ImageView chevron = MyFilesArt.mark(host, MyFilesArt.CHEVRON, Ui.HINT, 17f);
                row.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(host, 17), Ui.dp(host, 17)));
                row.setClickable(true);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openAlbumFrom(a, video);
                    }
                });
                wrap.addView(row);
                wrap.addView(rowDivider(Ui.dp(host, 66)));
                host.content.addView(wrap);
            }
            return;
        }
        if (mode == MyFilesActivity.VIEW_WATERFALL) {
            final int gap = 8;
            int avail = width - Ui.dp(host, 32) - Ui.dp(host, gap);
            final int colW = Math.max(Ui.dp(host, 80), avail / 2);
            LinearLayout holder = new LinearLayout(host);
            holder.setOrientation(LinearLayout.HORIZONTAL);
            final LinearLayout[] cols = {new LinearLayout(host), new LinearLayout(host)};
            for (int i = 0; i < 2; i++) {
                cols[i].setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i == 1) {
                    lp.leftMargin = Ui.dp(host, gap);
                }
                holder.addView(cols[i], lp);
            }
            final int[] heights = {0, 0};
            for (final MyFilesActivity.Album a : host.albums) {
                float ratio = 1f;
                if (a.cover != null && a.cover.width > 0 && a.cover.height > 0) {
                    ratio = (float) a.cover.height / a.cover.width;
                }
                ratio = Math.max(0.8f, Math.min(1.45f, ratio));
                int coverH = Math.round(colW * ratio);
                LinearLayout cell = new LinearLayout(host);
                cell.setOrientation(LinearLayout.VERTICAL);
                FrameLayout cover = new FrameLayout(host);
                cover.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 16f));
                cover.setClipToOutline(true);
                ImageView img = new ImageView(host);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cover.addView(img, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                loadCover(img, a, colW);
                cell.addView(cover, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, coverH));
                TextView name = host.serif(host.albumName(a, video), 13.5f, Ui.TEXT, false);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setPadding(0, Ui.dp(host, 7), 0, 0);
                cell.addView(name);
                TextView count = Ui.label(host, String.valueOf(a.count), 11f, Ui.TEXT_DIM, false);
                count.setPadding(0, Ui.dp(host, 1), 0, 0);
                cell.addView(count);
                cell.setClickable(true);
                cell.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openAlbumFrom(a, video);
                    }
                });
                int which = heights[0] <= heights[1] ? 0 : 1;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = Ui.dp(host, 14);
                cols[which].addView(cell, lp);
                heights[which] += coverH + Ui.dp(host, 68);
            }
            host.content.addView(holder);
            return;
        }
        // Grid view: three host.album covers in a row.
        final int gap = Ui.dp(host, 10);
        final int cell = Math.max(Ui.dp(host, 60), (width - Ui.dp(host, 32) - gap * 2) / 3);
        int index = 0;
        while (index < host.albums.size()) {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(host, 16);
            for (int c = 0; c < 3; c++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) {
                    lp.leftMargin = gap;
                }
                if (index < host.albums.size()) {
                    final MyFilesActivity.Album a = host.albums.get(index++);
                    LinearLayout cellBox = new LinearLayout(host);
                    cellBox.setOrientation(LinearLayout.VERTICAL);
                    FrameLayout cover = new FrameLayout(host);
                    cover.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 16f));
                    cover.setClipToOutline(true);
                    ImageView img = new ImageView(host);
                    img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    cover.addView(img, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
                    loadCover(img, a, cell);
                    cellBox.addView(cover, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, cell));
                    TextView name = host.serif(host.albumName(a, video), 13.5f, Ui.TEXT, false);
                    name.setSingleLine(true);
                    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    name.setPadding(0, Ui.dp(host, 7), 0, 0);
                    cellBox.addView(name);
                    TextView count = Ui.label(host, String.valueOf(a.count), 11f, Ui.TEXT_DIM,
                            false);
                    count.setPadding(0, Ui.dp(host, 1), 0, 0);
                    cellBox.addView(count);
                    cellBox.setClickable(true);
                    cellBox.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            openAlbumFrom(a, video);
                        }
                    });
                    row.addView(cellBox, lp);
                } else {
                    row.addView(new View(host), lp);
                }
            }
            host.content.addView(row, rlp);
        }
    }

    void loadCover(final ImageView view, MyFilesActivity.Album a, int px) {
        if (a.video) {
            if (a.coverEntry != null) {
                loadVideoThumbEntry(view, a.coverEntry, px);
            }
            return;
        }
        loadPhoto(view, a.cover, px);
    }

    void loadVideoThumbEntry(final ImageView view, MyFilesActivity.Entry e, int px) {
        MediaItem item = new MediaItem();
        item.uri = e.uri;
        item.path = e.path;
        item.name = e.name;
        item.title = MediaFile.title(e.name);
        item.mime = e.mime;
        item.video = true;
        final Object tag = item.key();
        view.setTag(tag);
        VideoThumbs.load(host, item, px, px, new VideoThumbs.Loaded() {
            @Override
            public void got(Bitmap bitmap) {
                if (bitmap != null && tag.equals(view.getTag())) {
                    view.setImageBitmap(bitmap);
                }
            }
        });
    }

    void openAlbumFrom(MyFilesActivity.Album a, boolean video) {
        if (video) {
            host.album = a.bucket;
            host.selecting = false;
            host.selected.clear();
            host.query = "";
            host.searchOpen = false;
            host.closeKeyboard();
            host.render();
            host.scroll.scrollTo(0, 0);
            return;
        }
        openAlbum(a.bucket);
    }

    void loadPhoto(ImageView view, Photos.Photo photo, int px) {
        if (photo == null) {
            return;
        }
        final Object tag = Long.valueOf(photo.id);
        view.setTag(tag);
        Photos.load(host, photo, px, new Photos.Loaded() {
            @Override
            public void got(Bitmap bitmap) {
                if (bitmap != null && tag.equals(view.getTag())) {
                    view.setImageBitmap(bitmap);
                }
            }
        });
    }

    void openAlbum(String bucket) {
        host.album = bucket;
        host.selecting = false;
        host.selected.clear();
        host.query = "";
        host.searchOpen = false;
        host.closeKeyboard();
        host.render();
        host.scroll.scrollTo(0, 0);
    }

    View permissionCard() {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 14f));
        card.setPadding(Ui.dp(host, 14), Ui.dp(host, 12), Ui.dp(host, 14), Ui.dp(host, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(host, 10);
        card.setLayoutParams(lp);
        card.addView(host.serif("Turn on all files access", 14f, Ui.TEXT, true));
        TextView note = Ui.label(host, R.string.lbl_views_folder_note, 11.5f, Ui.TEXT_DIM, false);
        note.setLineSpacing(Ui.dp(host, 2), 1f);
        note.setPadding(0, Ui.dp(host, 4), 0, Ui.dp(host, 10));
        card.addView(note);
        TextView button = Ui.label(host, R.string.lbl_turn_on, 12.5f, Ui.ON_ACCENT, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(Ui.rounded(host, Ui.ACCENT, Ui.ACCENT, 10f));
        button.setPadding(Ui.dp(host, 16), Ui.dp(host, 9), Ui.dp(host, 16), Ui.dp(host, 9));
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Extras.setAllFilesEnabled(host, true);
                AllFiles.ask(host);
            }
        });
        card.addView(button);
        return card;
    }

    View tabStrip(String[] names, final int current, final int which) {
        LinearLayout strip = new LinearLayout(host);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(Ui.dp(host, 2), Ui.dp(host, 2), 0, Ui.dp(host, 8));
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            final boolean on = current == i;
            LinearLayout tab = new LinearLayout(host);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER_HORIZONTAL);
            tab.setPadding(Ui.dp(host, 10), 0, Ui.dp(host, 10), 0);
            TextView label = Ui.label(host, names[i], 15f, on ? Ui.TEXT : Ui.TEXT_DIM, on);
            label.setPadding(0, Ui.dp(host, 8), 0, Ui.dp(host, 8));
            tab.addView(label);
            View underline = new View(host);
            underline.setBackground(Ui.solid(host, Ui.TEXT, 1.5f));
            tab.addView(underline, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(host, 2.5f)));
            underline.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            tab.setClickable(true);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (which == 0) {
                        host.docTab = index;
                    } else if (which == 1) {
                        host.archTab = index;
                    } else {
                        host.apkTab = index;
                    }
                    host.selecting = false;
                    host.selected.clear();
                    host.render();
                    host.scroll.scrollTo(0, 0);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(host, 2);
            strip.addView(tab, lp);
        }
        HorizontalScrollView scroller = new HorizontalScrollView(host);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.addView(strip);
        return scroller;
    }

    View emptyCard(String title, String body) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(host, 18), Ui.dp(host, 20), Ui.dp(host, 18), Ui.dp(host, 20));
        card.addView(host.serif(title, 16f, Ui.TEXT, true));
        TextView detail = Ui.label(host, body, 12f, Ui.TEXT_DIM, false);
        detail.setPadding(0, Ui.dp(host, 6), 0, 0);
        detail.setLineSpacing(Ui.dp(host, 2), 1f);
        card.addView(detail);
        return card;
    }

    // ------------------------------------------------------------ lazy lists

    void hookScroll(final Runnable more) {
        if (host.scroll == null) {
            return;
        }
        if (more != null) {
            host.scrollMore = more;
        }
        host.scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                if (y != oy) {
                    host.updateScrollPill();
                }
                View child = host.scroll.getChildAt(0);
                if (child == null || host.scrollMore == null) {
                    return;
                }
                if (child.getHeight() - (y + host.scroll.getHeight()) < Ui.dp(host, 900)) {
                    host.scrollMore.run();
                }
            }
        });
    }

    void paintList(final List<MyFilesActivity.Row> items, final MyFilesActivity.TileMaker maker) {
        if (host.listMode) {
            showList(items);
            return;
        }
        final int[] next = {0};
        final Runnable more = new Runnable() {
            @Override
            public void run() {
                int end = Math.min(items.size(), next[0] + 40);
                for (int i = next[0]; i < end; i++) {
                    host.content.addView(maker.make(items.get(i), i, 0));
                }
                next[0] = end;
            }
        };
        more.run();
        hookScroll(more);
    }

    /** Hands the host.rows to the ListView; the next 200 host.rows join near the end of the list. */
    void showList(final List<MyFilesActivity.Row> items) {
        host.listLimit = Math.min(items.size(), MyFilesActivity.PAGE_SIZE);
        host.listAdapter = new FilesAdapter(items);
        host.listView.setAdapter(host.listAdapter);
        host.listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int state) {
            }

            @Override
            public void onScroll(AbsListView view, int first, int visible, int total) {
                if (host.listAdapter != null && total > 0 && first + visible >= host.listAdapter.getCount() - 20
                        && host.listLimit < items.size()) {
                    host.listLimit = Math.min(items.size(), host.listLimit + MyFilesActivity.PAGE_SIZE);
                    host.listAdapter.notifyDataSetChanged();
                }
            }
        });
        host.listView.setSelection(0);
    }

    /** Recycles list host.rows; a row keeps its views in a holder and its shape in a tag. */
    final class FilesAdapter extends BaseAdapter {
        private final List<MyFilesActivity.Row> items;

        FilesAdapter(List<MyFilesActivity.Row> items) {
            this.items = items;
        }

        @Override
        public int getCount() {
            return Math.min(host.listLimit, items.size());
        }

        @Override
        public MyFilesActivity.Row getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).type == MyFilesActivity.ROW_HEADER ? 0 : 1;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int position) {
            return getItemViewType(position) != 0;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            return host.tiles.listRow(items.get(position), convertView);
        }
    }

    void paintGrid(final List<MyFilesActivity.Row> items, final int cols, final int gapDp,
                           final MyFilesActivity.TileMaker maker) {
        final int gap = Ui.dp(host, gapDp);
        final int[] next = {0};
        final Runnable more = new Runnable() {
            @Override
            public void run() {
                int end = Math.min(items.size(), next[0] + cols * 10);
                while (next[0] < end) {
                    LinearLayout row = new LinearLayout(host);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = gap;
                    int took = 0;
                    for (int c = 0; c < cols && next[0] < end; c++) {
                        int idx = next[0]++;
                        View cell = maker.make(items.get(idx), idx, 0);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                        if (c > 0) {
                            lp.leftMargin = gap;
                        }
                        row.addView(cell, lp);
                        took++;
                    }
                    for (int c = took; c < cols; c++) {
                        View spacer = new View(host);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
                        if (c > 0) {
                            lp.leftMargin = gap;
                        }
                        row.addView(spacer, lp);
                    }
                    host.content.addView(row, rlp);
                }
            }
        };
        more.run();
        hookScroll(more);
    }

    void paintWaterfall(final List<MyFilesActivity.Row> items, final int gapDp,
                                final MyFilesActivity.WaterfallMaker maker) {
        final int gap = Ui.dp(host, gapDp);
        int width = host.getResources().getDisplayMetrics().widthPixels;
        final int colW = Math.max(Ui.dp(host, 80),
                (width - Ui.dp(host, 32) - gap) / 2);
        LinearLayout holder = new LinearLayout(host);
        holder.setOrientation(LinearLayout.HORIZONTAL);
        final LinearLayout[] cols = {new LinearLayout(host), new LinearLayout(host)};
        for (int i = 0; i < 2; i++) {
            cols[i].setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i == 1) {
                lp.leftMargin = gap;
            }
            holder.addView(cols[i], lp);
        }
        host.content.addView(holder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final int[] heights = {0, 0};
        final int[] next = {0};
        final Runnable more = new Runnable() {
            @Override
            public void run() {
                int end = Math.min(items.size(), next[0] + 16);
                while (next[0] < end) {
                    int idx = next[0]++;
                    int[] h = new int[1];
                    View view = maker.make(items.get(idx), idx, colW, h);
                    int which = heights[0] <= heights[1] ? 0 : 1;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = gap;
                    cols[which].addView(view, lp);
                    heights[which] += h[0] + gap;
                }
            }
        };
        more.run();
        hookScroll(more);
    }

    // ------------------------------------------------------------ row views

    View rowDivider(int leftMargin) {
        View line = new View(host);
        line.setBackgroundColor(Ui.withAlpha(Ui.STROKE, 0.6f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = leftMargin;
        line.setLayoutParams(lp);
        return line;
    }

    FrameLayout makeCheckBox(String key, boolean on) {
        FrameLayout box = new FrameLayout(host);
        paintCheckBox(box, on);
        if (key != null) {
            host.checkBoxes.put(key, box);
        }
        return box;
    }

    void paintCheckBox(FrameLayout box, boolean on) {
        box.removeAllViews();
        if (on) {
            box.setBackground(Ui.solid(host, MyFilesArt.BLUE, 6f));
            ImageView tick = MyFilesArt.mark(host, MyFilesArt.CHECK, Color.WHITE, 15f);
            box.addView(tick, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER));
        } else {
            box.setBackground(Ui.rounded(host, 0x33000000, 0xFFC9D1DB, 6f));
        }
    }

    /** Shows or hides the check marks and repaints the selection bar without rebuilding the list. */
    void refreshSelection() {
        for (Map.Entry<String, FrameLayout> entry : host.checkBoxes.entrySet()) {
            FrameLayout box = entry.getValue();
            box.setVisibility(host.selecting ? View.VISIBLE : View.GONE);
            paintCheckBox(box, host.selecting && host.selected.contains(entry.getKey()));
        }
        for (View chevron : host.rowChevrons) {
            chevron.setVisibility(host.selecting ? View.GONE : View.VISIBLE);
        }
        if (host.listMode && host.listAdapter != null) {
            host.listAdapter.notifyDataSetChanged();
        }
        if (host.searchRow != null) {
            host.searchRow.setVisibility(host.searchOpen && !host.selecting ? View.VISIBLE : View.GONE);
        }
        if (host.fab != null) {
            host.fab.setVisibility(View.GONE);
        }
        host.buildHeader();
        host.drawDock();
    }

    int folderGlyph(String name) {
        if (name == null) {
            return 0;
        }
        String n = name.toLowerCase(Locale.US);
        if (n.equals("documents") || n.equals("my documents")) {
            return MyFilesArt.DOC;
        }
        if (n.equals("download") || n.equals("downloads")) {
            return MyFilesArt.DOWNLOAD;
        }
        if (n.equals("movies") || n.equals("videos")) {
            return MyFilesArt.VIDEO;
        }
        if (n.equals("music") || n.equals("audio")) {
            return MyFilesArt.AUDIO;
        }
        if (n.equals("pictures") || n.equals("dcim")) {
            return MyFilesArt.IMAGE;
        }
        return 0;
    }

    MyFilesActivity.Entry entryForRow(MyFilesActivity.Row r) {
        if (r.entry != null) {
            return r.entry;
        }
        if (r.path != null && r.path.length() > 0) {
            host.ensureEntries();
            return host.byPath.get(r.path);
        }
        return null;
    }

    void loadUriThumb(final ImageView view, final Uri uri, final int px) {
        if (uri == null) {
            return;
        }
        final Object tag = uri;
        view.setTag(tag);
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        bmp = host.getContentResolver().loadThumbnail(uri,
                                new android.util.Size(px, px), null);
                    }
                } catch (Throwable ignored) {
                }
                final Bitmap out = bmp;
                if (out != null) {
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (tag.equals(view.getTag())) {
                                view.setImageBitmap(out);
                            }
                        }
                    });
                }
            }
        }, "em-mf-thumb").start();
    }

    FrameLayout thumbBox(final int px, final MyFilesActivity.Row r, final MyFilesActivity.Entry ent, final boolean video) {
        FrameLayout thumb = new FrameLayout(host);
        thumb.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 9f));
        thumb.setClipToOutline(true);
        ImageView img = new ImageView(host);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.addView(img, new FrameLayout.LayoutParams(px, px));
        if (video) {
            if (ent != null) {
                loadVideoThumbEntry(img, ent, px);
            } else if (r != null) {
                loadVideoThumb(img, r, px);
            }
        } else if (ent != null) {
            loadUriThumb(img, ent.uri, px);
        }
        return thumb;
    }

    View rowIcon(MyFilesActivity.Row r, int sizeDp) {
        FrameLayout box = new FrameLayout(host);
        int px = Ui.dp(host, sizeDp);
        if (r.type == MyFilesActivity.ROW_FOLDER || (r.type == MyFilesActivity.ROW_ARCH && r.folder)) {
            box.addView(MyFilesArt.folder(host, sizeDp, folderGlyph(r.name)),
                    new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
        } else if (r.type == MyFilesActivity.ROW_VALBUM) {
            box.addView(thumbBox(px, null, r.entry, true),
                    new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
        } else if (r.type == MyFilesActivity.ROW_APP && r.appIcon != null) {
            ImageView app = new ImageView(host);
            app.setImageDrawable(r.appIcon);
            app.setScaleType(ImageView.ScaleType.FIT_CENTER);
            box.addView(app, new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
        } else if (r.type == MyFilesActivity.ROW_PHOTO && r.photo != null) {
            box.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 9f));
            box.setClipToOutline(true);
            ImageView img = new ImageView(host);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            box.addView(img, new FrameLayout.LayoutParams(px, px));
            loadPhoto(img, r.photo, px);
        } else {
            MyFilesActivity.Entry ent = entryForRow(r);
            boolean apk = r.name.toLowerCase(Locale.US).endsWith(".apk");
            MyFilesActivity.ApkMeta meta = apk && ent != null ? host.apkFor(ent) : null;
            boolean video = (r.mime != null && r.mime.toLowerCase(Locale.US).startsWith("video/"))
                    || (ent != null && ent.mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO);
            if (meta != null && meta.icon != null) {
                ImageView app = new ImageView(host);
                app.setImageDrawable(meta.icon);
                app.setScaleType(ImageView.ScaleType.FIT_CENTER);
                box.addView(app, new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
            } else if (video) {
                box.addView(thumbBox(px, r, ent, true),
                        new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
            } else if (MyFilesUtil.isImageName(r.name)) {
                box.addView(thumbBox(px, r, ent, false),
                        new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
            } else if ((host.screen == MyFilesActivity.SC_CATEGORY && host.category == MyFilesActivity.CAT_DOCS) || MyFilesUtil.isDocName(r.name)) {
                float side = sizeDp * 0.94f;
                box.addView(MyFilesArt.page(host, side), new FrameLayout.LayoutParams(
                        Ui.dp(host, side), Ui.dp(host, side), Gravity.CENTER));
            } else {
                View badge = MyFilesArt.badge(host, r.name, r.mime, sizeDp * 0.92f);
                box.addView(badge, new FrameLayout.LayoutParams(
                        Ui.dp(host, sizeDp * 0.92f), Ui.dp(host, sizeDp * 0.92f),
                        Gravity.CENTER));
            }
        }
        return box;
    }

    void loadVideoThumb(final ImageView view, MyFilesActivity.Row r, int px) {
        if (r.entry == null) {
            return;
        }
        MediaItem item = new MediaItem();
        item.uri = r.entry.uri;
        item.path = r.entry.path;
        item.name = r.entry.name;
        item.title = MediaFile.title(r.entry.name);
        item.mime = r.mime;
        item.video = true;
        videoThumbsLoad(item, px, view);
    }

    void videoThumbsLoad(MediaItem item, int px, final ImageView view) {
        final Object tag = item.key();
        view.setTag(tag);
        VideoThumbs.load(host, item, px, px, new VideoThumbs.Loaded() {
            @Override
            public void got(Bitmap bitmap) {
                if (bitmap != null && tag.equals(view.getTag())) {
                    view.setImageBitmap(bitmap);
                }
            }
        });
    }

    String subFor(MyFilesActivity.Row r) {
        if (r.type == MyFilesActivity.ROW_FOLDER || r.type == MyFilesActivity.ROW_APP || r.type == MyFilesActivity.ROW_VALBUM) {
            return r.sub;
        }
        if (r.type == MyFilesActivity.ROW_ARCH && r.folder) {
            return r.date > 0 ? MyFilesUtil.monthDay(r.date) : "";
        }
        if (r.type == MyFilesActivity.ROW_ENTRY && host.screen == MyFilesActivity.SC_CATEGORY && host.category == MyFilesActivity.CAT_APKS) {
            MyFilesActivity.ApkMeta meta = host.apkFor(r.entry);
            StringBuilder text = new StringBuilder();
            if (meta != null && meta.label.length() > 0) {
                text.append(meta.label);
            }
            String size = MediaFile.size(r.size);
            if (size.length() > 0) {
                if (text.length() > 0) {
                    text.append(" | ");
                }
                text.append(size);
            }
            if (meta != null && meta.version.length() > 0) {
                if (text.length() > 0) {
                    text.append(" | ");
                }
                text.append("Version: ").append(meta.version);
            }
            if (text.length() > 0) {
                return text.toString();
            }
        }
        String size = MediaFile.size(r.size);
        String date = MyFilesUtil.monthDay(r.date);
        if (size.length() > 0 && date.length() > 0) {
            return size + " | " + date;
        }
        return size.length() > 0 ? size : date;
    }
}
