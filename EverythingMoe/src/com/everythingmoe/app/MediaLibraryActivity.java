package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The library: every video and every song the phone has, the ones this app saved, the
 * ones played recently, the favourites, the playlists and a browser for the folders.
 * Files are opened in the app's own player; the long press handles the file itself.
 */
public class MediaLibraryActivity extends Activity {

    static final int TAB_VIDEOS = 0;
    static final int TAB_MUSIC = 1;
    static final int TAB_RECENT = 2;
    static final int TAB_FAVOURITES = 3;
    static final int TAB_PLAYLISTS = 4;
    static final int TAB_FOLDERS = 5;

    private static final int PICK_SUBTITLE = 7101;
    private static final int PICK_A_FILE = 7102;

    private int tab = TAB_VIDEOS;
    private int paintedTheme;
    private String query = "";
    private String folder;

    private ScrollView scroll;
    private LinearLayout content;
    private LinearLayout tabs;
    private EditText search;
    private TextView status;

    private List<MediaItem> items = new ArrayList<MediaItem>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable reload = new Runnable() {
        @Override
        public void run() {
            load();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        String wanted = getIntent() == null ? null : getIntent().getStringExtra("tab");
        if ("music".equals(wanted)) {
            tab = TAB_MUSIC;
        } else if ("downloads".equals(wanted)) {
            tab = TAB_FOLDERS;
        }
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        load();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(reload);
        super.onDestroy();
    }

    // ------------------------------------------------------------------- ui

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));

        TextView back = Ui.label(this, "\u2190", 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, "Library", 20f, Ui.TEXT, true));
        status = Ui.label(this, "", 11f, Ui.TEXT_DIM, false);
        titles.addView(status);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView more = Ui.label(this, "\u22ee", 22f, Ui.TEXT_DIM, false);
        more.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        more.setContentDescription("Library options");
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showOptions();
            }
        });
        bar.addView(more);
        root.addView(bar);

        search = new EditText(this);
        search.setHint("Search this library");
        search.setHintTextColor(Ui.HINT);
        search.setTextColor(Ui.TEXT);
        search.setTextSize(13f);
        search.setSingleLine(true);
        search.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
        search.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                query = s.toString().trim();
                drawList();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 2), Ui.dp(this, 16), Ui.dp(this, 6));
        searchRow.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(searchRow);

        tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 6));
        root.addView(tabs);

        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
        drawTabs();
    }

    private void drawTabs() {
        tabs.removeAllViews();
        String[] names = {"Videos", "Music", "Recent", "Favourites", "Playlists", "Folders"};
        int[] values = {TAB_VIDEOS, TAB_MUSIC, TAB_RECENT, TAB_FAVOURITES,
                TAB_PLAYLISTS, TAB_FOLDERS};
        for (int i = 0; i < names.length; i++) {
            final int value = values[i];
            TextView chip = Ui.label(this, names[i], 12f,
                    tab == value ? Ui.ON_ACCENT : Ui.TEXT_DIM, tab == value);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(tab == value
                    ? Ui.solid(this, Ui.ACCENT, 14f)
                    : Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
            chip.setPadding(Ui.dp(this, 13), Ui.dp(this, 7), Ui.dp(this, 13), Ui.dp(this, 7));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    tab = value;
                    folder = null;
                    search.setText("");
                    drawTabs();
                    load();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 8);
            tabs.addView(chip, lp);
        }
    }

    // ----------------------------------------------------------------- data

    private void load() {
        if (content == null) {
            return;
        }
        if (!MediaItem.permitted(this) && tab != TAB_FOLDERS && tab != TAB_PLAYLISTS
                && tab != TAB_FAVOURITES) {
            items = new ArrayList<MediaItem>();
            drawPermission();
            return;
        }
        items = MediaItem.scan(this);
        drawList();
    }

    private void drawPermission() {
        content.removeAllViews();
        if (status != null) {
            status.setText("Permission needed");
        }
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 14));
        card.addView(Ui.label(this, "Let the app read your media", 15f, Ui.TEXT, true));
        TextView body = Ui.label(this,
                "Android keeps video and music behind a permission. Grant it and every "
                        + "file on this phone appears here, newest first.",
                12f, Ui.TEXT_DIM, false);
        body.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 14));
        body.setLineSpacing(Ui.dp(this, 2), 1f);
        card.addView(body);
        TextView ask = Ui.label(this, "Allow access", 13f, Ui.ON_ACCENT, true);
        ask.setGravity(Gravity.CENTER);
        ask.setBackground(Ui.solid(this, Ui.ACCENT, 12f));
        ask.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
        ask.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askPermission();
            }
        });
        card.addView(ask);
        TextView folders = Ui.label(this, "Or browse a folder instead", 12f, Ui.TEXT_DIM, false);
        folders.setGravity(Gravity.CENTER);
        folders.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        folders.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tab = TAB_FOLDERS;
                drawTabs();
                load();
            }
        });
        card.addView(folders);
        content.addView(card);
    }

    private void askPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.READ_MEDIA_VIDEO",
                    "android.permission.READ_MEDIA_AUDIO"}, 7100);
        } else if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE"}, 7100);
        } else {
            load();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 7100) {
            load();
        }
    }

    private void drawList() {
        if (content == null) {
            return;
        }
        content.removeAllViews();
        if (tab == TAB_PLAYLISTS) {
            drawPlaylists();
            return;
        }
        if (tab == TAB_FOLDERS) {
            drawFolders();
            return;
        }
        List<MediaItem> shown = new ArrayList<MediaItem>();
        if (tab == TAB_RECENT) {
            shown.addAll(MediaItem.recent(this, 60));
        } else if (tab == TAB_FAVOURITES) {
            Set<String> keys = MediaItem.favourites(this);
            for (MediaItem item : items) {
                if (keys.contains(item.key())) {
                    shown.add(item);
                }
            }
        } else {
            boolean wantVideo = tab == TAB_VIDEOS;
            for (MediaItem item : items) {
                if (item.video == wantVideo) {
                    shown.add(item);
                }
            }
        }
        if (query.length() > 0) {
            String needle = query.toLowerCase(java.util.Locale.US);
            List<MediaItem> filtered = new ArrayList<MediaItem>();
            for (MediaItem item : shown) {
                if (item.title.toLowerCase(java.util.Locale.US).contains(needle)
                        || item.name.toLowerCase(java.util.Locale.US).contains(needle)
                        || item.folderName().toLowerCase(java.util.Locale.US).contains(needle)) {
                    filtered.add(item);
                }
            }
            shown = filtered;
        }
        if (status != null) {
            status.setText(summary(shown));
        }
        if (shown.isEmpty()) {
            content.addView(empty("Nothing here yet", tab == TAB_VIDEOS
                    ? "Downloaded videos and the ones already on the phone show up here."
                    : tab == TAB_MUSIC
                    ? "Songs and other audio files show up here once the phone has them."
                    : tab == TAB_RECENT
                    ? "Files you play appear here, with the minute you stopped at."
                    : "Mark a file with the heart and it stays in this list."));
            return;
        }
        if (tab == TAB_RECENT) {
            for (MediaItem item : shown) {
                content.addView(row(item, true));
            }
            return;
        }
        boolean video = tab == TAB_VIDEOS;
        if (video) {
            for (MediaItem item : shown) {
                content.addView(row(item, false));
            }
        } else {
            addGrouped(shown);
        }
    }

    /** Music is grouped by album when the file says which album it came from. */
    private void addGrouped(List<MediaItem> shown) {
        String album = null;
        for (MediaItem item : shown) {
            String name = item.album == null || item.album.length() == 0 ? "Singles" : item.album;
            if (!name.equals(album)) {
                album = name;
                TextView head = Ui.label(this, album, 12f, Ui.TEXT_DIM, true);
                head.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
                content.addView(head);
            }
            content.addView(row(item, false));
        }
    }

    private String summary(List<MediaItem> shown) {
        long bytes = 0;
        long seconds = 0;
        for (MediaItem item : shown) {
            bytes += item.size;
            seconds += item.duration;
        }
        StringBuilder out = new StringBuilder();
        out.append(shown.size()).append(shown.size() == 1 ? " item" : " items");
        if (bytes > 0) {
            out.append("  \u00b7  ").append(MediaFile.size(bytes));
        }
        if (seconds > 0) {
            out.append("  \u00b7  ").append(MediaFile.clock(seconds));
        }
        return out.toString();
    }

    private View empty(String title, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20));
        card.addView(Ui.label(this, title, 14f, Ui.TEXT, true));
        TextView detail = Ui.label(this, body, 12f, Ui.TEXT_DIM, false);
        detail.setPadding(0, Ui.dp(this, 6), 0, 0);
        detail.setLineSpacing(Ui.dp(this, 2), 1f);
        card.addView(detail);
        return card;
    }

    private View row(final MediaItem item, boolean withPosition) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 9);
        card.setLayoutParams(lp);

        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (item.video) {
            art.setImageBitmap(Marks.reel(item.title, Ui.dp(this, 96), Ui.dp(this, 64)));
        } else {
            art.setImageBitmap(Marks.cover(item.title, Ui.dp(this, 64)));
        }
        card.addView(art, new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        TextView name = Ui.label(this, item.title, 13f, Ui.TEXT, false);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.addView(name);
        String detail = withPosition && item.position > 0
                ? "Stopped at " + MediaFile.clock(item.position) + "  \u00b7  " + item.detail()
                : item.detail();
        TextView sub = Ui.label(this, detail, 11f, Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 2), 0, 0);
        text.addView(sub);
        if (item.missing) {
            TextView gone = Ui.label(this, "This file is no longer on the phone", 10f,
                    Ui.RED_DIM, false);
            gone.setPadding(0, Ui.dp(this, 3), 0, 0);
            text.addView(gone);
        }
        card.addView(text, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView play = Ui.label(this, "\u25b6", 15f, Ui.ACCENT, true);
        play.setGravity(Gravity.CENTER);
        play.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 14f));
        play.setContentDescription("Play " + item.title);
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(Ui.dp(this, 36),
                Ui.dp(this, 36));
        card.addView(play, playLp);
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                play(item);
            }
        });

        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                play(item);
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showItemMenu(item);
                return true;
            }
        });
        return card;
    }

    // ------------------------------------------------------------ playlists

    private void drawPlaylists() {
        List<MediaItem.Playlist> lists = MediaItem.playlists(this);
        TextView create = Ui.label(this, "+  New playlist", 13f, Ui.ON_ACCENT, true);
        create.setGravity(Gravity.CENTER);
        create.setBackground(Ui.solid(this, Ui.ACCENT, 12f));
        create.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
        create.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                newPlaylist();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 14);
        content.addView(create, lp);
        if (lists.isEmpty()) {
            content.addView(empty("No playlists yet",
                    "A playlist keeps the files you pick together, in your own order."));
            return;
        }
        for (final MediaItem.Playlist list : lists) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
            card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = Ui.dp(this, 9);
            card.addView(Ui.label(this, list.name, 14f, Ui.TEXT, true));
            TextView sub = Ui.label(this, list.keys.size() + (list.keys.size() == 1
                    ? " item" : " items"), 11f, Ui.TEXT_DIM, false);
            sub.setPadding(0, Ui.dp(this, 2), 0, 0);
            card.addView(sub);
            card.setClickable(true);
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openPlaylist(list);
                }
            });
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    playlistMenu(list);
                    return true;
                }
            });
            content.addView(card, cardLp);
        }
    }

    private void newPlaylist() {
        final EditText field = input("Playlist name", "");
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("New playlist")
                .setView(field)
                .setPositiveButton("Create", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String name = field.getText().toString().trim();
                        if (name.length() == 0) {
                            return;
                        }
                        List<MediaItem.Playlist> lists = MediaItem.playlists(MediaLibraryActivity.this);
                        MediaItem.Playlist list = new MediaItem.Playlist();
                        list.name = name;
                        lists.add(list);
                        MediaItem.savePlaylists(MediaLibraryActivity.this, lists);
                        drawList();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openPlaylist(final MediaItem.Playlist list) {
        List<MediaItem> found = new ArrayList<MediaItem>();
        for (String key : list.keys) {
            MediaItem item = MediaItem.find(this, key);
            if (item != null) {
                found.add(item);
            }
        }
        if (found.isEmpty()) {
            Toast.makeText(this, "This playlist has nothing the phone can find",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        playQueue(found, 0);
    }

    private void playlistMenu(final MediaItem.Playlist list) {
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle(list.name)
                .setItems(new String[]{"Play", "Rename", "Delete"},
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                if (which == 0) {
                                    openPlaylist(list);
                                } else if (which == 1) {
                                    renamePlaylist(list);
                                } else {
                                    List<MediaItem.Playlist> lists =
                                            MediaItem.playlists(MediaLibraryActivity.this);
                                    for (int i = 0; i < lists.size(); i++) {
                                        if (lists.get(i).name.equals(list.name)) {
                                            lists.remove(i);
                                            break;
                                        }
                                    }
                                    MediaItem.savePlaylists(MediaLibraryActivity.this, lists);
                                    drawList();
                                }
                            }
                        })
                .show();
    }

    private void renamePlaylist(final MediaItem.Playlist list) {
        final EditText field = input("Playlist name", list.name);
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Rename playlist")
                .setView(field)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String name = field.getText().toString().trim();
                        if (name.length() == 0) {
                            return;
                        }
                        List<MediaItem.Playlist> lists = MediaItem.playlists(MediaLibraryActivity.this);
                        for (MediaItem.Playlist one : lists) {
                            if (one.name.equals(list.name)) {
                                one.name = name;
                                break;
                            }
                        }
                        MediaItem.savePlaylists(MediaLibraryActivity.this, lists);
                        drawList();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // -------------------------------------------------------------- folders

    private void drawFolders() {
        if (folder == null) {
            Set<String> seen = new HashSet<String>();
            List<String> folders = new ArrayList<String>();
            for (MediaItem item : items) {
                String path = item.folder;
                if (path != null && path.length() > 0 && seen.add(path)) {
                    folders.add(path);
                }
            }
            if (folders.isEmpty()) {
                content.addView(empty("No folders yet",
                        "A folder appears here once it holds a video or a song."));
                openFolderButton();
                return;
            }
            openFolderButton();
            for (final String path : folders) {
                int count = 0;
                long bytes = 0;
                for (MediaItem item : items) {
                    if (path.equals(item.folder)) {
                        count++;
                        bytes += item.size;
                    }
                }
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
                card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
                LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cardLp.bottomMargin = Ui.dp(this, 9);
                MediaItem probe = new MediaItem();
                probe.folder = path;
                card.addView(Ui.label(this, probe.folderName(), 14f, Ui.TEXT, true));
                TextView sub = Ui.label(this, count + (count == 1 ? " file" : " files")
                        + "  \u00b7  " + MediaFile.size(bytes), 11f, Ui.TEXT_DIM, false);
                sub.setPadding(0, Ui.dp(this, 2), 0, 0);
                card.addView(sub);
                card.setClickable(true);
                card.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        folder = path;
                        drawList();
                    }
                });
                content.addView(card, cardLp);
            }
            return;
        }
        List<MediaItem> inside = new ArrayList<MediaItem>();
        for (MediaItem item : items) {
            if (folder.equals(item.folder)) {
                inside.add(item);
            }
        }
        if (status != null) {
            status.setText(summary(inside));
        }
        TextView up = Ui.label(this, "\u2190  All folders", 12f, Ui.ACCENT, true);
        up.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 12));
        up.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                folder = null;
                drawList();
            }
        });
        content.addView(up);
        if (inside.isEmpty()) {
            content.addView(empty("This folder is empty",
                    "Nothing playable is in it right now."));
            return;
        }
        for (MediaItem item : inside) {
            content.addView(row(item, false));
        }
    }

    private void openFolderButton() {
        TextView pick = Ui.label(this, "Browse a folder", 12f, Ui.ACCENT, true);
        pick.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 12));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(MediaLibraryActivity.this, MediaFilesActivity.class);
                startActivity(intent);
            }
        });
        content.addView(pick);
    }

    // ---------------------------------------------------------------- menus

    private void showOptions() {
        String[] sortNames = {"Newest first", "Name", "Largest first", "Longest first"};
        int current = MediaItem.sortMode(this);
        String[] options = {"Sort: " + sortNames[current], "Open a file from storage",
                "Playback settings", "Equalizer"};
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Library")
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            sortMenu();
                        } else if (which == 1) {
                            pickFile();
                        } else if (which == 2) {
                            startActivity(new Intent(MediaLibraryActivity.this,
                                    PlayerSettingsActivity.class));
                        } else {
                            startActivity(new Intent(MediaLibraryActivity.this,
                                    EqualizerActivity.class));
                        }
                    }
                })
                .show();
    }

    private void sortMenu() {
        final String[] names = {"Newest first", "Name", "Largest first", "Longest first"};
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Sort by")
                .setSingleChoiceItems(names, MediaItem.sortMode(this),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                MediaItem.setSortMode(MediaLibraryActivity.this, which);
                                items = MediaItem.scan(MediaLibraryActivity.this);
                                drawList();
                                dialog.dismiss();
                            }
                        })
                .show();
    }

    private void showItemMenu(final MediaItem item) {
        final List<String> actions = new ArrayList<String>();
        actions.add(item.video ? "Play video" : "Play");
        actions.add(item.video ? "Play sound only" : "Add to queue");
        actions.add(MediaItem.favourite(this, item) ? "Remove from favourites"
                : "Add to favourites");
        actions.add("Add to playlist");
        if (item.video) {
            actions.add("Load a subtitle file");
        }
        actions.add("Details");
        actions.add("Share");
        actions.add("Open with another app");
        actions.add("Rename");
        actions.add("Delete");
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle(item.title)
                .setItems(actions.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String action = actions.get(which);
                        if (action.startsWith("Play")) {
                            if (action.contains("sound")) {
                                Player.audioOnly = true;
                                startAudio(item);
                            } else {
                                play(item);
                            }
                        } else if (action.contains("favourite")) {
                            MediaItem.setFavourite(MediaLibraryActivity.this, item,
                                    !MediaItem.favourite(MediaLibraryActivity.this, item));
                            drawList();
                        } else if (action.startsWith("Add to playlist")) {
                            addToPlaylist(item);
                        } else if (action.startsWith("Add to queue")) {
                            MediaItem current = Player.current;
                            if (current == null) {
                                play(item);
                            } else {
                                Player.queue.add(item);
                                Toast.makeText(MediaLibraryActivity.this, "Added to the queue",
                                        Toast.LENGTH_SHORT).show();
                            }
                        } else if (action.startsWith("Load a subtitle")) {
                            loadSubtitle(item);
                        } else if (action.equals("Details")) {
                            details(item);
                        } else if (action.equals("Share")) {
                            MediaFiles.share(MediaLibraryActivity.this, item);
                        } else if (action.startsWith("Open with")) {
                            MediaFiles.openWith(MediaLibraryActivity.this, item);
                        } else if (action.equals("Rename")) {
                            rename(item);
                        } else if (action.equals("Delete")) {
                            confirmDelete(item);
                        }
                    }
                })
                .show();
    }

    private void addToPlaylist(final MediaItem item) {
        final List<MediaItem.Playlist> lists = MediaItem.playlists(this);
        List<String> names = new ArrayList<String>();
        names.add("New playlist");
        for (MediaItem.Playlist list : lists) {
            names.add(list.name);
        }
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Add to playlist")
                .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            final EditText field = input("Playlist name", "");
                            new AlertDialog.Builder(Ui.dialog(MediaLibraryActivity.this))
                                    .setTitle("New playlist")
                                    .setView(field)
                                    .setPositiveButton("Add",
                                            new DialogInterface.OnClickListener() {
                                                @Override
                                                public void onClick(DialogInterface d, int w) {
                                                    String name = field.getText().toString().trim();
                                                    if (name.length() > 0) {
                                                        MediaItem.addToPlaylist(
                                                                MediaLibraryActivity.this, name, item);
                                                        Toast.makeText(MediaLibraryActivity.this,
                                                                "Added",
                                                                Toast.LENGTH_SHORT).show();
                                                    }
                                                }
                                            })
                                    .setNegativeButton("Cancel", null)
                                    .show();
                        } else {
                            MediaItem.addToPlaylist(MediaLibraryActivity.this,
                                    lists.get(which - 1).name, item);
                            Toast.makeText(MediaLibraryActivity.this, "Added",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .show();
    }

    private void details(MediaItem item) {
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Details")
                .setMessage(MediaFiles.describe(item))
                .setPositiveButton("Close", null)
                .show();
    }

    private void rename(final MediaItem item) {
        if (!MediaFiles.writable(item)) {
            Toast.makeText(this, "This file cannot be renamed from here",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        final EditText field = input("File name", item.name);
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Rename")
                .setView(field)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String name = field.getText().toString().trim();
                        if (name.length() == 0) {
                            return;
                        }
                        if (MediaFiles.rename(MediaLibraryActivity.this, item, name)) {
                            load();
                        } else {
                            Toast.makeText(MediaLibraryActivity.this,
                                    "Could not rename it: another file has that name, "
                                            + "or the phone will not let this folder change.",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(final MediaItem item) {
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Delete this file?")
                .setMessage("The file is removed from the phone, not just from this list:\n\n"
                        + item.name)
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (MediaFiles.delete(MediaLibraryActivity.this, item)) {
                            load();
                        } else {
                            Toast.makeText(MediaLibraryActivity.this,
                                    "The phone would not delete this file",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadSubtitle(final MediaItem item) {
        Player.audioOnly = false;
        Player.current = item;
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE), PICK_SUBTITLE);
    }

    private void pickFile() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE), PICK_A_FILE);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Throwable ignored) {
        }
        MediaItem item = MediaItem.fromUri(this, uri);
        if (item == null) {
            return;
        }
        if (request == PICK_SUBTITLE) {
            File saved = MediaFiles.importSubtitle(this, item, uri);
            if (saved == null) {
                Toast.makeText(this, "Could not copy that subtitle here",
                        Toast.LENGTH_SHORT).show();
            } else {
                Player.subtitleKey = saved.getAbsolutePath();
                Toast.makeText(this, "Subtitle loaded: " + saved.getName(),
                        Toast.LENGTH_SHORT).show();
                startVideo(item);
            }
            return;
        }
        play(item);
    }

    // ---------------------------------------------------------------- playing

    private void play(MediaItem item) {
        if (item.missing) {
            Toast.makeText(this, "This file is no longer on the phone", Toast.LENGTH_SHORT).show();
            return;
        }
        List<MediaItem> queue = new ArrayList<MediaItem>();
        for (MediaItem one : items) {
            if (one.video == item.video) {
                queue.add(one);
            }
        }
        playQueue(queue, Math.max(0, queue.indexOf(item)));
    }

    private void playQueue(List<MediaItem> queue, int index) {
        if (queue.isEmpty()) {
            return;
        }
        if (Player.shuffle) {
            queue = Player.shuffled(queue, queue.get(Math.min(index, queue.size() - 1)));
            index = 0;
        }
        Player.setQueue(queue, index);
        MediaItem target = queue.get(Math.max(0, Math.min(index, queue.size() - 1)));
        playTarget(target);
    }

    private void playTarget(MediaItem item) {
        if (item.video) {
            startVideo(item);
        } else {
            startAudio(item);
        }
    }

    private void startVideo(MediaItem item) {
        Intent intent = new Intent(this, VideoPlayerActivity.class);
        intent.putExtra("key", item.key());
        startActivity(intent);
    }

    private void startAudio(MediaItem item) {
        Intent intent = new Intent(this, MusicPlayerActivity.class);
        intent.putExtra("key", item.key());
        startActivity(intent);
    }

    private EditText input(String hint, String value) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setHintTextColor(Ui.HINT);
        field.setTextColor(Ui.TEXT);
        field.setTextSize(14f);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT);
        field.setText(value);
        field.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 10f));
        field.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        return field;
    }
}
