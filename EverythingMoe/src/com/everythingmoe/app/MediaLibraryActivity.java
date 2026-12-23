package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Environment;
import android.os.StatFs;
import android.provider.MediaStore;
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
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The library: every video and every song the phone has, the ones this app saved, the
 * ones played recently, the favourites, the playlists and a browser for the folders.
 * Files are opened in the app's own player; the long press handles the file itself.
 */
public class MediaLibraryActivity extends Activity {

    static final int TAB_HOME = 0;
    static final int TAB_VIDEOS = 1;
    static final int TAB_MUSIC = 2;
    static final int TAB_RECENT = 3;
    static final int TAB_FAVOURITES = 4;
    static final int TAB_PLAYLISTS = 5;
    static final int TAB_FOLDERS = 6;
    static final int TAB_PHOTOS = 7;
    static final int TAB_FILES = 8;

    private static final int PICK_SUBTITLE = 7101;
    private static final int PICK_A_FILE = 7102;

    private int tab = TAB_HOME;
    private int paintedTheme;
    private String query = "";
    private float swipeDownX;
    private float swipeDownY;
    private boolean swipeTracking;
    private String folder;

    private static final int PAGE_SIZE = 200;

    private ScrollView scroll;
    private LinearLayout content;
    private ListView mediaList;
    private GridView photosGrid;
    private MediaAdapter mediaAdapter;
    private int mediaLimit;
    private int drawnTab = -1;
    private LinearLayout selectionDock;
    /** Picking mode for the photo wall. */
    private final Photos.Selection photoSelection = new Photos.Selection();
    /** Picking mode for video, audio, recent and favourite rows. */
    private boolean rowSelecting;
    private final LinkedHashSet<String> rowSelected = new LinkedHashSet<String>();
    private final List<MediaItem> shownItems = new ArrayList<MediaItem>();
    private EditText search;
    private TextView status;
    private LinearLayout searchRow;
    private TextView titleLabel;
    /** The storage volume the folder browser stands in, null at the very top. */
    private String storageRoot;

    private List<MediaItem> items = new ArrayList<MediaItem>();
    private final Scan<List<MediaItem>> scan = new Scan<List<MediaItem>>();
    private static final long SEARCH_DELAY_MS = 180L;
    private final Runnable searchTick = new Runnable() {
        @Override
        public void run() {
            drawList();
        }
    };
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
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        String wanted = getIntent() == null ? null : getIntent().getStringExtra("tab");
        if ("music".equals(wanted)) {
            tab = TAB_MUSIC;
        } else if ("downloads".equals(wanted)) {
            tab = TAB_FOLDERS;
        } else if ("photos".equals(wanted)) {
            tab = TAB_PHOTOS;
        } else if ("files".equals(wanted)) {
            tab = TAB_FILES;
        }
        buildUi();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    new android.window.OnBackInvokedCallback() {
                        @Override
                        public void onBackInvoked() {
                            goBack();
                        }
                    });
        }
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
        scan.cancel();
        if (search != null) {
            search.removeCallbacks(searchTick);
        }
        super.onDestroy();
    }

    /**
     * Catches a sideways flick in the Files room before the rows see it, so the list
     * pages between subcategories and the chip bar follows the one in view.
     */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        int action = event.getActionMasked();
        if (tab == TAB_FILES) {
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                swipeDownX = event.getX();
                swipeDownY = event.getY();
                swipeTracking = true;
            } else if (action == android.view.MotionEvent.ACTION_UP && swipeTracking) {
                swipeTracking = false;
                float dx = event.getX() - swipeDownX;
                float dy = event.getY() - swipeDownY;
                float threshold = Ui.dp(this, 64);
                if (Math.abs(dx) > threshold && Math.abs(dx) > Math.abs(dy) * 1.8f
                        && Math.abs(dy) < Ui.dp(this, 90)) {
                    if (filesPane.swipe(dx < 0 ? 1 : -1)) {
                        return true;
                    }
                }
            } else if (action == android.view.MotionEvent.ACTION_CANCEL) {
                swipeTracking = false;
            }
        } else {
            swipeTracking = false;
        }
        return super.dispatchTouchEvent(event);
    }

    // ------------------------------------------------------------------- ui

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 2));

        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goBack();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titleLabel = Ui.label(this, R.string.lbl_media, 21f, Ui.TEXT, true);
        titles.addView(titleLabel);
        status = Ui.label(this, R.string.lbl_sym_blank, 11f, Ui.TEXT_DIM, false);
        titles.addView(status);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        bar.addView(glyph("\u2315", "Search this library", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean open = searchRow.getVisibility() != View.VISIBLE;
                searchRow.setVisibility(open ? View.VISIBLE : View.GONE);
                if (open) {
                    search.requestFocus();
                } else {
                    search.setText("");
                }
            }
        }));
        bar.addView(glyph("\u2665\uFE0E", "Favourites", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(TAB_FAVOURITES);
            }
        }));
        bar.addView(glyph("\u2261", "Sorting, filtering and layout", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                viewSheet();
            }
        }));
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
                search.removeCallbacks(searchTick);
                search.postDelayed(searchTick, SEARCH_DELAY_MS);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        searchRow = new LinearLayout(this);
        searchRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 2), Ui.dp(this, 16), Ui.dp(this, 6));
        searchRow.setVisibility(View.GONE);
        searchRow.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(searchRow);

        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        mediaList = new ListView(this);
        mediaList.setDivider(null);
        mediaList.setDividerHeight(0);
        mediaList.setSelector(new android.graphics.drawable.ColorDrawable(0));
        mediaList.setCacheColorHint(0);
        mediaList.setVerticalScrollBarEnabled(false);
        mediaList.setClipToPadding(false);
        mediaList.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        mediaList.setVisibility(View.GONE);
        root.addView(mediaList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        photosGrid = new GridView(this);
        photosGrid.setNumColumns(3);
        photosGrid.setHorizontalSpacing(Ui.dp(this, 6));
        photosGrid.setVerticalSpacing(Ui.dp(this, 6));
        photosGrid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        photosGrid.setCacheColorHint(0);
        photosGrid.setVerticalScrollBarEnabled(false);
        photosGrid.setClipToPadding(false);
        photosGrid.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        photosGrid.setVisibility(View.GONE);
        root.addView(photosGrid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        selectionDock = new LinearLayout(this);
        selectionDock.setOrientation(LinearLayout.VERTICAL);
        selectionDock.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12),
                Ui.dp(this, 10));
        selectionDock.setVisibility(View.GONE);
        root.addView(selectionDock);

        setContentView(root);
        SystemBars.install(this, root);
        folderBrowser.dock = selectionDock;
        folderBrowser.onFolderChosen = new Runnable() {
            @Override
            public void run() {
                query = "";
                if (search != null) {
                    if (search.getText().length() > 0) {
                        search.setText("");
                    }
                    search.clearFocus();
                    InputMethodManager keyboard = (InputMethodManager) getSystemService(
                            INPUT_METHOD_SERVICE);
                    if (keyboard != null) {
                        keyboard.hideSoftInputFromWindow(search.getWindowToken(), 0);
                    }
                }
                if (searchRow != null) {
                    searchRow.setVisibility(View.GONE);
                }
            }
        };
        drawTabs();
    }

    /** The small icon buttons the top bar and the bottom bar draw with. */
    private TextView glyph(String mark, String what, View.OnClickListener click) {
        TextView button = Ui.label(this, mark, 19f, Ui.TEXT, false);
        button.setGravity(Gravity.CENTER);
        button.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        button.setContentDescription(what);
        button.setOnClickListener(click);
        return button;
    }

    /** A small pill of fact, the way a file browser writes size and date. */
    private TextView chip(String text) {
        TextView pill = Ui.label(this, text, 9.5f, Ui.TEXT_DIM, false);
        pill.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 5f));
        pill.setPadding(Ui.dp(this, 5), Ui.dp(this, 1), Ui.dp(this, 5), Ui.dp(this, 1));
        return pill;
    }

    private String prefixOf(String path) {
        String[] parts = path.split("/");
        if (parts.length >= 4 && "storage".equals(parts[1])) {
            return "/" + parts[1] + "/" + parts[2];
        }
        int cut = path.lastIndexOf('/');
        return cut > 0 ? path.substring(0, cut) : path;
    }

    private String prefixName(String prefix) {
        String[] parts = prefix.split("/");
        if (parts.length >= 3 && "emulated".equals(parts[2])) {
            return "Internal memory";
        }
        if (parts.length >= 3) {
            return parts[2];
        }
        return prefix;
    }

    private String folderName(String path) {
        int cut = path.lastIndexOf('/');
        return cut >= 0 && cut < path.length() - 1 ? path.substring(cut + 1) : path;
    }

    /** The bar names the room you are in, so a level never hides behind "Media". */
    private void updateCrumb() {
        if (titleLabel != null) {
            titleLabel.setText(roomName(tab));
        }
    }

    /** The bar says where you are, not where you came from. */
    private String roomName(int room) {
        switch (room) {
            case TAB_VIDEOS:
                return "Videos";
            case TAB_PHOTOS:
                return "Photos";
            case TAB_MUSIC:
                return "Music";
            case TAB_RECENT:
                return "Recent";
            case TAB_FAVOURITES:
                return "Favourites";
            case TAB_PLAYLISTS:
                return "Playlists";
            case TAB_FOLDERS:
                return folderVolume == 1 ? "Card" : "This phone";
            case TAB_FILES:
                return "Files";
            default:
                return "Media";
        }
    }

    private void drawTabs() {
        updateCrumb();
    }

    // ----------------------------------------------------------------- data

    private void load() {
        if (content == null) {
            return;
        }
        if (tab == TAB_HOME || tab == TAB_FILES || tab == TAB_FOLDERS) {
            drawList();
            return;
        }
        if (tab == TAB_PHOTOS && !mediaPermitted(this)) {
            items = new ArrayList<MediaItem>();
            drawPermission();
            return;
        }
        if (!MediaItem.permitted(this)) {
            items = new ArrayList<MediaItem>();
            drawPermission();
            return;
        }
        drawList();
        startScan();
    }

    /**
     * Paints the last rows at once and asks for a fresh scan off the UI thread. The fresh
     * list replaces the old one on the main thread when it arrives.
     */
    private void startScan() {
        final Context app = getApplicationContext();
        scan.start(new Scan.Job<List<MediaItem>>() {
            @Override
            public List<MediaItem> run() {
                return MediaItem.scan(app);
            }
        }, new Scan.Result<List<MediaItem>>() {
            @Override
            public void onResult(List<MediaItem> result) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                items = result;
                drawList();
            }
        });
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
        card.addView(Ui.label(this, R.string.lbl_let_the_app_read, 15f, Ui.TEXT, true));
        TextView body = Ui.label(this,
                "Android keeps video and music behind a permission. Grant it and every "
                        + "file on this phone appears here, newest first.",
                12f, Ui.TEXT_DIM, false);
        body.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 14));
        body.setLineSpacing(Ui.dp(this, 2), 1f);
        card.addView(body);
        TextView ask = Ui.label(this, R.string.lbl_allow_access, 13f, Ui.ON_ACCENT, true);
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
        TextView folders = Ui.label(this, R.string.lbl_or_browse_a_folder, 12f, Ui.TEXT_DIM, false);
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
                    "android.permission.READ_MEDIA_AUDIO",
                    "android.permission.READ_MEDIA_IMAGES"}, 7100);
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

    /** Redraws the current tab and keeps the place in the list, grid or scroller. */
    private void drawList() {
        if (content == null) {
            return;
        }
        final boolean same = drawnTab == tab;
        final int keepY = scroll.getScrollY();
        final int keepList = mediaList == null ? 0 : mediaList.getFirstVisiblePosition();
        final int keepListTop = mediaList == null || mediaList.getChildCount() == 0 ? 0
                : mediaList.getChildAt(0).getTop();
        final int keepGrid = photosGrid == null ? 0 : photosGrid.getFirstVisiblePosition();
        drawListBody();
        drawnTab = tab;
        if (same) {
            scroll.post(new Runnable() {
                @Override
                public void run() {
                    scroll.scrollTo(0, keepY);
                }
            });
            if (mediaList != null) {
                mediaList.post(new Runnable() {
                    @Override
                    public void run() {
                        mediaList.setSelectionFromTop(keepList, keepListTop);
                    }
                });
            }
            if (photosGrid != null) {
                photosGrid.post(new Runnable() {
                    @Override
                    public void run() {
                        photosGrid.setSelection(keepGrid);
                    }
                });
            }
        }
    }

    private void drawListBody() {
        content.removeAllViews();
        scroll.setVisibility(View.VISIBLE);
        if (mediaList != null) {
            mediaList.setVisibility(View.GONE);
        }
        if (photosGrid != null) {
            photosGrid.setVisibility(View.GONE);
        }
        if (selectionDock != null) {
            selectionDock.removeAllViews();
            selectionDock.setVisibility(View.GONE);
        }
        // Photos and Files attach lazy-load listeners to the shared scroller; drop the
        // old one before drawing a room or folder so it cannot append its rows here.
        if (scroll != null) {
            scroll.setOnScrollChangeListener(null);
            scroll.setOnTouchListener(null);
        }
        updateCrumb();
        if (tab == TAB_HOME) {
            homePaint();
            return;
        }
        if (tab == TAB_FILES) {
            filesPane.afterFilter = new Runnable() {
                @Override
                public void run() {
                    if (status != null) {
                        status.setText(FilesPane.FILTERS[filesPane.filter()]);
                    }
                }
            };
            filesPane.paint(this, content, query);
            if (status != null) {
                status.setText(FilesPane.FILTERS[filesPane.filter()]);
            }
            return;
        }
        if (tab != TAB_PHOTOS && photoSelection.active) {
            photoSelection.active = false;
            photoSelection.ids.clear();
        }
        if (tab == TAB_PHOTOS) {
            rowSelecting = false;
            rowSelected.clear();
            int count = Photos.grid(this, photosGrid, query, photoSelection, new Runnable() {
                @Override
                public void run() {
                    drawList();
                }
            });
            if (count > 0) {
                scroll.setVisibility(View.GONE);
                photosGrid.setVisibility(View.VISIBLE);
            } else {
                content.addView(empty("No photos in reach", query.length() > 0
                        ? "Nothing on this phone matches that name."
                        : "Android shows this app only the pictures it is allowed to read."));
            }
            updatePhotoDock();
            if (status != null) {
                status.setText(count + (count == 1 ? " photo" : " photos"));
            }
            return;
        }
        if (tab == TAB_PLAYLISTS) {
            drawPlaylists();
            return;
        }
        if (tab == TAB_FOLDERS) {
            folderBrowser.paint(this, content, query, folderVolume);
            if (status != null) {
                status.setText(folderVolume == 1 ? "Card, folder by folder"
                        : "This phone, folder by folder");
            }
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
        int keep = Extras.libraryFilter(this);
        if (keep != 0) {
            List<MediaItem> narrowed = new ArrayList<MediaItem>();
            for (MediaItem item : shown) {
                int mediaType = item.video ? 2 : 3;
                if (FilesPane.matches(keep, item.name, item.mime, mediaType)
                        && FilesPane.sourceMatches(this, keep, item.path)) {
                    narrowed.add(item);
                }
            }
            shown = narrowed;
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
        if (tab != TAB_VIDEOS && tab != TAB_MUSIC && tab != TAB_RECENT
                && tab != TAB_FAVOURITES) {
            rowSelecting = false;
            rowSelected.clear();
        }
        shownItems.clear();
        shownItems.addAll(shown);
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
            showMediaRows(shown, true, false);
            updateRowDock();
            return;
        }
        if (tab == TAB_VIDEOS) {
            showMediaRows(shown, false, false);
            updateRowDock();
            return;
        }
        showMediaRows(shown, false, true);
        updateRowDock();
    }

    private List<MediaItem> selectedRowItems() {
        List<MediaItem> out = new ArrayList<MediaItem>();
        for (MediaItem item : shownItems) {
            if (rowSelected.contains(item.key())) {
                out.add(item);
            }
        }
        return out;
    }

    /** The fixed bottom bar: count, All / None / Cancel and one pill per action. */
    private void showDock(String label, String[] pills, Runnable[] runs, Runnable onAll,
                          Runnable onNone, Runnable onCancel) {
        if (selectionDock == null) {
            return;
        }
        selectionDock.removeAllViews();
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout first = new LinearLayout(this);
        first.setOrientation(LinearLayout.HORIZONTAL);
        first.setGravity(Gravity.CENTER_VERTICAL);
        first.addView(Ui.label(this, label, 12f, Ui.ACCENT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        first.addView(dockText("All", onAll));
        first.addView(dockText("None", onNone));
        first.addView(dockText("Cancel", onCancel));
        bar.addView(first);
        if (pills != null && pills.length > 0) {
            LinearLayout second = new LinearLayout(this);
            second.setOrientation(LinearLayout.HORIZONTAL);
            second.setPadding(0, Ui.dp(this, 8), 0, 0);
            for (int i = 0; i < pills.length; i++) {
                final Runnable run = runs != null && i < runs.length ? runs[i] : null;
                TextView pill = Ui.label(this, pills[i], 11.5f, Ui.ACCENT, true);
                pill.setGravity(Gravity.CENTER);
                pill.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 10f));
                pill.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
                pill.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (run != null) {
                            run.run();
                        }
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = i > 0 ? Ui.dp(this, 8) : 0;
                second.addView(pill, lp);
            }
            bar.addView(second);
        }
        selectionDock.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        selectionDock.setVisibility(View.VISIBLE);
    }

    private TextView dockText(String text, final Runnable run) {
        TextView view = Ui.label(this, text, 12f, Ui.ACCENT, true);
        view.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (run != null) {
                    run.run();
                }
            }
        });
        return view;
    }

    /** Bottom bar for the picture wall: Share, Favourite, Details and Delete. */
    private void updatePhotoDock() {
        if (selectionDock == null) {
            return;
        }
        if (!photoSelection.active) {
            selectionDock.removeAllViews();
            selectionDock.setVisibility(View.GONE);
            return;
        }
        final List<Long> ids = new ArrayList<Long>(photoSelection.ids);
        Runnable onAll = new Runnable() {
            @Override
            public void run() {
                for (Photos.Photo photo : Photos.scan(MediaLibraryActivity.this, query)) {
                    photoSelection.ids.add(photo.id);
                }
                drawList();
            }
        };
        Runnable onNone = new Runnable() {
            @Override
            public void run() {
                photoSelection.ids.clear();
                drawList();
            }
        };
        Runnable onCancel = new Runnable() {
            @Override
            public void run() {
                photoSelection.active = false;
                photoSelection.ids.clear();
                drawList();
            }
        };
        String[] pills = {"Share", "Favourite", "Details", "Delete"};
        Runnable[] runs = {
                new Runnable() {
                    @Override
                    public void run() {
                        Photos.shareMany(MediaLibraryActivity.this, ids);
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        boolean all = true;
                        for (Long id : ids) {
                            if (!Photos.favourite(MediaLibraryActivity.this, id)) {
                                all = false;
                                break;
                            }
                        }
                        Photos.setFavourite(MediaLibraryActivity.this, ids, !all);
                        drawList();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        if (ids.isEmpty()) {
                            return;
                        }
                        Photos.Photo first = new Photos.Photo();
                        first.id = ids.get(0);
                        if (ids.size() == 1) {
                            Photos.details(MediaLibraryActivity.this, first);
                        } else {
                            Menus.message(MediaLibraryActivity.this, ids.size() + " photos selected",
                                    "Tap one photo to see all its details, camera settings "
                                            + "and place.");
                        }
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        if (ids.isEmpty()) {
                            return;
                        }
                        Menus.confirm(MediaLibraryActivity.this,
                                "Delete " + ids.size() + (ids.size() == 1
                                        ? " picture?" : " pictures?"),
                                "They are removed from the phone, not just from this list.",
                                "Delete", new Runnable() {
                                    @Override
                                    public void run() {
                                        Photos.deleteMany(MediaLibraryActivity.this, ids);
                                        photoSelection.ids.clear();
                                        photoSelection.active = false;
                                    }
                                });
                    }
                }};
        showDock(ids.size() + (ids.size() == 1 ? " photo selected" : " photos selected"),
                pills, runs, onAll, onNone, onCancel);
    }

    /** Bottom bar for media rows: Share, Favourite, Rename and Delete. */
    private void updateRowDock() {
        if (selectionDock == null) {
            return;
        }
        if (!rowSelecting) {
            selectionDock.removeAllViews();
            selectionDock.setVisibility(View.GONE);
            return;
        }
        final List<MediaItem> chosen = selectedRowItems();
        Runnable onAll = new Runnable() {
            @Override
            public void run() {
                for (MediaItem item : shownItems) {
                    rowSelected.add(item.key());
                }
                drawList();
            }
        };
        Runnable onNone = new Runnable() {
            @Override
            public void run() {
                rowSelected.clear();
                drawList();
            }
        };
        Runnable onCancel = new Runnable() {
            @Override
            public void run() {
                rowSelecting = false;
                rowSelected.clear();
                drawList();
            }
        };
        String[] pills = {"Share", "Favourite", "Rename", "Delete"};
        Runnable[] runs = {
                new Runnable() {
                    @Override
                    public void run() {
                        if (chosen.isEmpty()) {
                            return;
                        }
                        if (chosen.size() == 1) {
                            MediaFiles.share(MediaLibraryActivity.this, chosen.get(0));
                            return;
                        }
                        try {
                            ArrayList<Uri> uris = new ArrayList<Uri>();
                            for (MediaItem item : chosen) {
                                uris.add(item.uri);
                            }
                            Intent send = new Intent(Intent.ACTION_SEND_MULTIPLE);
                            send.setType(chosen.get(0).video ? "video/*" : "audio/*");
                            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(Intent.createChooser(send, "Share " + chosen.size()
                                    + " files"));
                        } catch (Throwable e) {
                            Toast.makeText(MediaLibraryActivity.this,
                                    "No app here can share these files", Toast.LENGTH_SHORT).show();
                        }
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        boolean all = true;
                        for (MediaItem item : chosen) {
                            if (!MediaItem.favourite(MediaLibraryActivity.this, item)) {
                                all = false;
                                break;
                            }
                        }
                        for (MediaItem item : chosen) {
                            MediaItem.setFavourite(MediaLibraryActivity.this, item, !all);
                        }
                        drawList();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        if (chosen.size() != 1) {
                            Toast.makeText(MediaLibraryActivity.this,
                                    "Pick one file to rename", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        rename(chosen.get(0));
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        if (chosen.isEmpty()) {
                            return;
                        }
                        Menus.confirm(MediaLibraryActivity.this,
                                "Delete " + chosen.size() + (chosen.size() == 1
                                        ? " file?" : " files?"),
                                "They are removed from the phone, not just from this list.",
                                "Delete", new Runnable() {
                                    @Override
                                    public void run() {
                                        final List<MediaItem> gone = chosen;
                                        Bg.thread(new Runnable() {
                                            @Override
                                            public void run() {
                                                for (MediaItem item : gone) {
                                                    MediaFiles.delete(MediaLibraryActivity.this,
                                                            item);
                                                }
                                                runOnUiThread(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        rowSelected.clear();
                                                        rowSelecting = false;
                                                        load();
                                                    }
                                                });
                                            }
                                        }, "em-delete-media").start();
                                    }
                                });
                    }
                }};
        showDock(chosen.size() + (chosen.size() == 1 ? " selected" : " selected"),
                pills, runs, onAll, onNone, onCancel);
    }

    /** One line of the media list: a header text (item null) or one media item. */
    private static final class RowLine {
        final String head;
        final MediaItem item;

        RowLine(String head, MediaItem item) {
            this.head = head;
            this.item = item;
        }
    }

    /** Recycles media rows; the row view is filled again for the next item. */
    private final class MediaAdapter extends BaseAdapter {
        private final List<RowLine> lines;
        private final boolean withPosition;

        MediaAdapter(List<RowLine> lines, boolean withPosition) {
            this.lines = lines;
            this.withPosition = withPosition;
        }

        @Override
        public int getCount() {
            return Math.min(mediaLimit, lines.size());
        }

        @Override
        public RowLine getItem(int position) {
            return lines.get(position);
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
            return lines.get(position).item == null ? 0 : 1;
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
            RowLine line = lines.get(position);
            if (line.item == null) {
                TextView head = convertView instanceof TextView ? (TextView) convertView
                        : Ui.label(MediaLibraryActivity.this, R.string.lbl_sym_blank, 12f, Ui.TEXT_DIM, true);
                head.setText(line.head);
                head.setPadding(0, Ui.dp(MediaLibraryActivity.this, 14), 0,
                        Ui.dp(MediaLibraryActivity.this, 6));
                head.setLayoutParams(new AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return head;
            }
            LinearLayout reuse = convertView instanceof LinearLayout
                    ? (LinearLayout) convertView : null;
            return row(reuse, line.item, withPosition);
        }
    }

    /** Hands the rows to the ListView; the next 200 rows join near the end of the list. */
    private void showMediaRows(final List<MediaItem> shown, final boolean withPosition,
            final boolean grouped) {
        final List<RowLine> lines = new ArrayList<RowLine>();
        String album = null;
        for (MediaItem item : shown) {
            if (grouped) {
                String name = item.album == null || item.album.length() == 0 ? "Singles" : item.album;
                if (!name.equals(album)) {
                    album = name;
                    lines.add(new RowLine(name, null));
                }
            }
            lines.add(new RowLine(null, item));
        }
        scroll.setVisibility(View.GONE);
        mediaList.setVisibility(View.VISIBLE);
        mediaLimit = Math.min(lines.size(), PAGE_SIZE);
        mediaAdapter = new MediaAdapter(lines, withPosition);
        mediaList.setAdapter(mediaAdapter);
        mediaList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int state) {
            }

            @Override
            public void onScroll(AbsListView view, int first, int visible, int total) {
                if (mediaAdapter != null && total > 0
                        && first + visible >= mediaAdapter.getCount() - 20
                        && mediaLimit < lines.size()) {
                    mediaLimit = Math.min(lines.size(), mediaLimit + PAGE_SIZE);
                    mediaAdapter.notifyDataSetChanged();
                }
            }
        });
        mediaList.setSelection(0);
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
        return row(null, item, withPosition);
    }

    private View row(LinearLayout reuse, final MediaItem item, boolean withPosition) {
        int fields = Extras.libraryFields(this);
        boolean tight = Extras.libraryLayout(this) == 1;
        int artHeight = Ui.dp(this, tight ? 44 : 62);
        int artWidth = (int) (artHeight * 1.62f);

        LinearLayout card = reuse != null ? reuse : new LinearLayout(this);
        if (reuse != null) {
            card.removeAllViews();
        }
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.rounded(this, withPosition ? Ui.SURFACE : Color.TRANSPARENT,
                Color.TRANSPARENT, 10f));
        card.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 6));
        card.setLayoutParams(new AbsListView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final boolean picking = rowSelecting;
        final boolean ticked = picking && rowSelected.contains(item.key());
        if (picking) {
            card.setBackground(Ui.rounded(this, ticked ? Ui.SURFACE_ALT : Color.TRANSPARENT,
                    ticked ? Ui.ACCENT : Color.TRANSPARENT, 10f));
            TextView check = Ui.label(this, ticked ? "\u2713" : "", 13f,
                    ticked ? Ui.ON_ACCENT : Ui.TEXT_DIM, true);
            check.setGravity(Gravity.CENTER);
            check.setBackground(Ui.rounded(this, ticked ? Ui.ACCENT : Ui.SURFACE_ALT,
                    ticked ? Ui.ACCENT : Ui.STROKE, 7f));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    Ui.dp(this, 26), Ui.dp(this, 26));
            cp.leftMargin = Ui.dp(this, 6);
            cp.rightMargin = Ui.dp(this, 6);
            card.addView(check, cp);
        }

        if ((fields & 1) != 0) {
            FrameLayout frame = new FrameLayout(this);
            ImageView art = new ImageView(this);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (item.video) {
                // The drawn reel stays until the real frame arrives, and remains the
                // fallback for a file whose picture cannot be read.
                art.setImageBitmap(Marks.reel(item.title, artWidth, artHeight));
                // The tag check keeps a frame that arrives late out of a reused row.
                final Object artTag = "media:" + item.key();
                art.setTag(artTag);
                VideoThumbs.load(this, item, artWidth, artHeight,
                        new VideoThumbs.Loaded() {
                            @Override
                            public void got(Bitmap bitmap) {
                                if (bitmap != null && artTag.equals(art.getTag())) {
                                    art.setImageBitmap(bitmap);
                                }
                            }
                        });
            } else {
                art.setImageBitmap(Marks.cover(item.title, artHeight));
            }
            if (!item.video) {
                frame.addView(art, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            }
            if (item.video) {
                // The kind of file, drawn over the top left corner of the frame. The
                // picture and its labels sit in a stack so a frame holds one child.
                FrameLayout stack = new FrameLayout(this);
                stack.addView(art, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                // Which kind of file this is: mp4, mkv, avi and the rest. It is the name
                // the player has to open, so it is worth seeing before the tap.
                // The title of a row is the file's name without its ending, so the kind of
                // file has to come from the path or, for a download, from the address.
                String source = item.path != null && item.path.length() > 0 ? item.path
                        : item.uri == null ? "" : item.uri.toString();
                String kind = MediaFile.extension(source);
                if (kind.length() == 0) {
                    kind = MediaFile.extension(item.title);
                }
                kind = kind.toUpperCase(Locale.US);
                if (kind.length() > 0) {
                    TextView badge = Ui.label(this, kind, 9f, Color.WHITE, true);
                    badge.setBackground(Ui.solid(this, Ui.SURFACE, 4f));
                    badge.setPadding(Ui.dp(this, 4), Ui.dp(this, 1), Ui.dp(this, 4), Ui.dp(this, 1));
                    FrameLayout.LayoutParams badgeLp2 = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    badgeLp2.gravity = Gravity.TOP | Gravity.START;
                    badgeLp2.leftMargin = Ui.dp(this, 4);
                    badgeLp2.topMargin = Ui.dp(this, 4);
                    stack.addView(badge, badgeLp2);
                }
                frame.addView(stack, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            }
            if ((fields & 2) != 0 && item.duration > 0) {
                TextView clock = Ui.label(this, MediaFile.clock(item.duration), 9f,
                        Color.WHITE, true);
                clock.setBackground(Ui.solid(this, Color.parseColor("#B3000000"), 4f));
                clock.setPadding(Ui.dp(this, 4), Ui.dp(this, 1), Ui.dp(this, 4), Ui.dp(this, 1));
                FrameLayout.LayoutParams clockLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clockLp.gravity = Gravity.BOTTOM | Gravity.END;
                clockLp.rightMargin = Ui.dp(this, 4);
                clockLp.bottomMargin = Ui.dp(this, 4);
                frame.addView(clock, clockLp);
            }
            card.addView(frame, new LinearLayout.LayoutParams(artWidth, artHeight));
        }

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(Ui.dp(this, (fields & 1) != 0 ? 12 : 6), 0, Ui.dp(this, 4), 0);
        TextView name = Ui.label(this, item.title, tight ? 12f : 12.5f, Ui.TEXT, false);
        name.setMaxLines(tight ? 1 : 2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.addView(name);

        LinearLayout facts = new LinearLayout(this);
        facts.setOrientation(LinearLayout.HORIZONTAL);
        facts.setGravity(Gravity.CENTER_VERTICAL);
        facts.setPadding(0, Ui.dp(this, 3), 0, 0);
        boolean wrote = false;
        // The kind of file sits with the size and the date, so a row says what it is
        // before it is opened: mkv, mp4, avi and the rest.
        String kind = MediaFile.extension(item.path != null && item.path.length() > 0
                ? item.path : item.uri == null ? "" : item.uri.toString());
        if (kind.length() == 0) {
            kind = MediaFile.extension(item.title);
        }
        if (kind.length() > 0) {
            TextView type = chip(kind.toUpperCase(Locale.US));
            facts.addView(type);
            wrote = true;
        }
        if (withPosition && item.position > 0) {
            TextView stopped = Ui.label(this, MediaFile.clock(item.position), 9.5f,
                    Ui.ACCENT, false);
            facts.addView(stopped);
            wrote = true;
        }
        if ((fields & 4) != 0) {
            TextView size = chip(MediaFile.size(item.size));
            LinearLayout.LayoutParams sizeLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sizeLp.leftMargin = Ui.dp(this, wrote ? 6 : 0);
            facts.addView(size, sizeLp);
            wrote = true;
        }
        if ((fields & 8) != 0 && item.added > 0) {
            TextView when = chip(android.text.format.DateFormat.format("d/M/yyyy",
                    item.added).toString());
            LinearLayout.LayoutParams whenLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            whenLp.leftMargin = Ui.dp(this, wrote ? 6 : 0);
            facts.addView(when, whenLp);
            wrote = true;
        }
        if (!wrote) {
            TextView sub = Ui.label(this, item.detail(), 10.5f, Ui.TEXT_DIM, false);
            facts.addView(sub);
        }
        text.addView(facts);
        if (item.missing) {
            TextView gone = Ui.label(this, R.string.lbl_this_file_is_no, 10f,
                    Ui.RED_DIM, false);
            gone.setPadding(0, Ui.dp(this, 3), 0, 0);
            text.addView(gone);
        }
        card.addView(text, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView more = Ui.label(this, R.string.lbl_sym_22ee, 17f, Ui.TEXT_DIM, true);
        more.setGravity(Gravity.CENTER);
        more.setContentDescription("Options for " + item.title);
        more.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        card.addView(more, new LinearLayout.LayoutParams(Ui.dp(this, 34),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (picking) {
            more.setVisibility(View.GONE);
        }
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showItemMenu(item);
            }
        });

        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (rowSelecting) {
                    if (!rowSelected.remove(item.key())) {
                        rowSelected.add(item.key());
                    }
                    drawList();
                    return;
                }
                play(item);
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!rowSelecting) {
                    rowSelecting = true;
                    rowSelected.clear();
                }
                if (!rowSelected.remove(item.key())) {
                    rowSelected.add(item.key());
                }
                drawList();
                return true;
            }
        });
        return card;
    }

    // ------------------------------------------------------------ playlists

    private void drawPlaylists() {
        List<MediaItem.Playlist> lists = MediaItem.playlists(this);
        TextView create = Ui.label(this, R.string.lbl_new_playlist, 13f, Ui.ON_ACCENT, true);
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
        Menus.prompt(this, "New playlist", "Playlist name", "", "Create",
                new Menus.Text() {
                    @Override
                    public void done(String name) {
                        List<MediaItem.Playlist> lists = MediaItem.playlists(MediaLibraryActivity.this);
                        MediaItem.Playlist list = new MediaItem.Playlist();
                        list.name = name;
                        lists.add(list);
                        MediaItem.savePlaylists(MediaLibraryActivity.this, lists);
                        drawList();
                    }
                });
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
        Menus.sheet(this, list.name, new String[]{"Play", "Rename", "Delete"}, -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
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
                });
    }

    private void renamePlaylist(final MediaItem.Playlist list) {
        Menus.prompt(this, "Rename playlist", "Playlist name", list.name, "Save",
                new Menus.Text() {
                    @Override
                    public void done(String name) {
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
                });
    }

    // -------------------------------------------------------------- folders

    private void drawFolders() {
        if (storageRoot == null) {
            drawStorages();
            return;
        }
        if (folder == null) {
            Set<String> seen = new HashSet<String>();
            List<String> folders = new ArrayList<String>();
            for (MediaItem item : items) {
                String path = item.folder;
                if (path != null && path.length() > 0 && storageRoot.equals(prefixOf(path))
                        && seen.add(path)) {
                    folders.add(path);
                }
            }
            if (folders.isEmpty()) {
                content.addView(empty("No folders yet",
                        "A folder appears here once it holds a video or a song."));
                openFolderButton();
                return;
            }
            TextView back = Ui.label(this, R.string.lbl_all_storage, 12f, Ui.ACCENT, true);
            back.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 10));
            back.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    storageRoot = null;
                    folder = null;
                    drawList();
                }
            });
            content.addView(back);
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
        TextView up = Ui.label(this, R.string.lbl_all_folders, 12f, Ui.ACCENT, true);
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

    /** The storage volumes, the way the reference library opens: a badge of folders
     * and the space they take. */
    private void drawStorages() {
        Map<String, List<String>> volumes = new LinkedHashMap<String, List<String>>();
        Map<String, Long> bytes = new LinkedHashMap<String, Long>();
        for (MediaItem item : items) {
            if (item.folder == null || item.folder.length() == 0) {
                continue;
            }
            String prefix = prefixOf(item.folder);
            List<String> folders = volumes.get(prefix);
            if (folders == null) {
                folders = new ArrayList<String>();
                volumes.put(prefix, folders);
            }
            if (!folders.contains(item.folder)) {
                folders.add(item.folder);
            }
            Long at = bytes.get(prefix);
            bytes.put(prefix, (at == null ? 0L : at) + item.size);
        }
        if (volumes.isEmpty()) {
            content.addView(empty("Nothing to play yet",
                    "Videos and songs appear here once the phone has some."));
            openFolderButton();
            return;
        }
        for (final String prefix : volumes.keySet()) {
            int folders = volumes.get(prefix).size();
            Long total = bytes.get(prefix);
            content.addView(storageCard(prefix, folders, total == null ? 0L : total));
        }
        openFolderButton();
    }

    private View storageCard(final String prefix, int folders, long bytes) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 9);

        FrameLayout icon = new FrameLayout(this);
        TextView mark = Ui.label(this, R.string.lbl_sym_25a4, 30f, Ui.TEXT_DIM, false);
        mark.setGravity(Gravity.CENTER);
        icon.addView(mark, new FrameLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 52),
                Gravity.CENTER));
        TextView badge = Ui.label(this, String.valueOf(folders), 9.5f, Color.WHITE, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.solid(this, Color.parseColor("#E0506B"), 9f));
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(Ui.dp(this, 19),
                Ui.dp(this, 19));
        badgeLp.gravity = Gravity.TOP | Gravity.END;
        badgeLp.topMargin = Ui.dp(this, 2);
        icon.addView(badge, badgeLp);
        card.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 62), Ui.dp(this, 54)));

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.label(this, prefixName(prefix), 14.5f, Ui.TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.addView(name);
        LinearLayout facts = new LinearLayout(this);
        facts.setOrientation(LinearLayout.HORIZONTAL);
        facts.setGravity(Gravity.CENTER_VERTICAL);
        facts.setPadding(0, Ui.dp(this, 3), 0, 0);
        TextView count = Ui.label(this, folders + (folders == 1 ? " folder" : " folders"),
                11f, Ui.TEXT_DIM, false);
        facts.addView(count);
        TextView size = chip(MediaFile.size(bytes));
        LinearLayout.LayoutParams sizeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sizeLp.leftMargin = Ui.dp(this, 7);
        facts.addView(size, sizeLp);
        text.addView(facts);
        card.addView(text, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                storageRoot = prefix;
                folder = null;
                drawList();
            }
        });
        return card;
    }

    private void openFolderButton() {
        TextView pick = Ui.label(this, R.string.lbl_browse_a_folder, 12f, Ui.ACCENT, true);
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
        String[] options = {"View: layout, sort, what a row shows",
                "Open a file from storage", "Playback settings", "Equalizer"};
        Menus.sheet(this, "Media", options, -1, new Menus.Choice() {
            @Override
            public void picked(int index) {
                if (index == 0) {
                    viewSheet();
                } else if (index == 1) {
                    pickFile();
                } else if (index == 2) {
                    startActivity(new Intent(MediaLibraryActivity.this,
                            PlayerSettingsActivity.class));
                } else {
                    startActivity(new Intent(MediaLibraryActivity.this,
                            EqualizerActivity.class));
                }
            }
        });
    }

    /** Layout, sorting and the facts a row carries, the way a file browser offers them. */
    private void viewSheet() {
        String[] rows = {
                "Layout: " + (Extras.libraryLayout(this) == 0 ? "List" : "Compact"),
                "Sort: " + sortNames()[Math.min(MediaItem.sortMode(this),
                        sortNames().length - 1)],
                "Filter: " + FilesPane.FILTERS[Extras.libraryFilter(this)],
                "Show: " + fieldSummary()
        };
        Menus.sheet(this, "View", rows, -1, new Menus.Choice() {
            @Override
            public void picked(int index) {
                if (index == 0) {
                    layoutMenu();
                } else if (index == 1) {
                    sortMenu();
                } else if (index == 2) {
                    filterMenu();
                } else {
                    fieldsMenu();
                }
            }
        });
    }

    private String[] sortNames() {
        return new String[]{"Newest first", "Name", "Largest first", "Longest first",
                "Type"};
    }

    private String fieldSummary() {
        int on = Extras.libraryFields(this);
        String[] names = {"Thumbnail", "Length", "Size", "Date"};
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if ((on & (1 << i)) == 0) {
                continue;
            }
            if (text.length() > 0) {
                text.append(", ");
            }
            text.append(names[i]);
        }
        return text.length() == 0 ? "title only" : text.toString();
    }

    private void layoutMenu() {
        final int on = Extras.libraryLayout(this);
        String[] rows = {(on == 0 ? "\u2713  " : "     ") + "List",
                (on == 1 ? "\u2713  " : "     ") + "Compact"};
        Menus.sheet(this, "Layout", rows, -1, new Menus.Choice() {
            @Override
            public void picked(int index) {
                Extras.setLibraryLayout(MediaLibraryActivity.this, index);
                drawList();
                viewSheet();
            }
        });
    }

    private void fieldsMenu() {
        final int on = Extras.libraryFields(this);
        String[] names = {"Thumbnail", "Length", "Size", "Date"};
        String[] rows = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            rows[i] = ((on & (1 << i)) != 0 ? "\u2713  " : "     ") + names[i];
        }
        Menus.sheet(this, "Show in a row", rows, -1, new Menus.Choice() {
            @Override
            public void picked(int index) {
                Extras.setLibraryFields(MediaLibraryActivity.this, on ^ (1 << index));
                drawList();
                fieldsMenu();
            }
        });
    }

    /** One filter for every list: pick a type and the rooms keep only those files. */
    private void filterMenu() {
        final int on = Extras.libraryFilter(this);
        String[] rows = new String[FilesPane.FILTERS.length];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = (i == on ? "\u2713  " : "     ") + FilesPane.FILTERS[i];
        }
        Menus.sheet(this, "Show only", rows, on, new Menus.Choice() {
            @Override
            public void picked(int index) {
                Extras.setLibraryFilter(MediaLibraryActivity.this, index);
                if (tab == TAB_FILES) {
                    Extras.setFilesCategory(MediaLibraryActivity.this, index);
                    filesPane.setFilter(index);
                }
                startScan();
                viewSheet();
            }
        });
    }

    private void sortMenu() {
        final String[] names = sortNames();
        Menus.sheet(this, "Sort by", names, MediaItem.sortMode(this), new Menus.Choice() {
            @Override
            public void picked(int index) {
                MediaItem.setSortMode(MediaLibraryActivity.this, index);
                startScan();
                viewSheet();
            }
        });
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
        Menus.sheet(this, item.title, actions.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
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
                });
    }

    private void addToPlaylist(final MediaItem item) {
        final List<MediaItem.Playlist> lists = MediaItem.playlists(this);
        List<String> names = new ArrayList<String>();
        names.add("New playlist");
        for (MediaItem.Playlist list : lists) {
            names.add(list.name);
        }
        Menus.sheet(this, "Add to playlist", names.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        if (which == 0) {
                            Menus.prompt(MediaLibraryActivity.this, "New playlist",
                                    "Playlist name", "", "Add", new Menus.Text() {
                                        @Override
                                        public void done(String name) {
                                            MediaItem.addToPlaylist(
                                                    MediaLibraryActivity.this, name, item);
                                            Toast.makeText(MediaLibraryActivity.this,
                                                    "Added", Toast.LENGTH_SHORT).show();
                                        }
                                    });
                        } else {
                            MediaItem.addToPlaylist(MediaLibraryActivity.this,
                                    lists.get(which - 1).name, item);
                            Toast.makeText(MediaLibraryActivity.this, "Added",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    private void details(MediaItem item) {
        Menus.message(this, "Details", MediaFiles.describe(item));
    }

    private void rename(final MediaItem item) {
        if (!MediaFiles.writable(item)) {
            Toast.makeText(this, "This file cannot be renamed from here",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Menus.prompt(this, "Rename", "File name", item.name, "Save",
                new Menus.Text() {
                    @Override
                    public void done(String name) {
                        if (MediaFiles.rename(MediaLibraryActivity.this, item, name)) {
                            load();
                        } else {
                            Toast.makeText(MediaLibraryActivity.this,
                                    "Could not rename it: another file has that name, "
                                            + "or the phone will not let this folder change.",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
    }

    private void confirmDelete(final MediaItem item) {
        Menus.confirm(this, "Delete this file?",
                "The file is removed from the phone, not just from this list:\n\n" + item.name,
                "Delete", new Runnable() {
                    @Override
                    public void run() {
                        if (MediaFiles.delete(MediaLibraryActivity.this, item)) {
                            load();
                        } else {
                            Toast.makeText(MediaLibraryActivity.this,
                                    "The phone would not delete this file",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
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
        if (request == 7403) {
            photoSelection.active = false;
            photoSelection.ids.clear();
            drawList();
            return;
        }
        if (request == AllFiles.REQ_TREE) {
            // A folder grant, or the destination picked for a move or copy.
            FolderBrowser.onTreeResult(this, content, request, result, data);
            drawList();
            return;
        }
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
                if (!item.key().equals(Player.subtitleOwner)) {
                    Player.subtitleKeys.clear();
                    Player.subtitleOwner = item.key();
                }
                if (!Player.subtitleKeys.contains(saved.getAbsolutePath())) {
                    Player.subtitleKeys.add(saved.getAbsolutePath());
                }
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
        if (!item.video) {
            intent.putExtra("restart", true);
        }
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

    // -------------------------------------------------------------- home room

    private long photos;
    private long videos;
    private long audio;
    private long files;
    private long photoBytes;
    private long videoBytes;
    private long audioBytes;
    private long fileBytes;
    private final long[] typeCounts = new long[FilesPane.FILTERS.length];
    private final long[] typeBytes = new long[FilesPane.FILTERS.length];
    private final FilesPane filesPane = new FilesPane();
    private final FolderBrowser folderBrowser = new FolderBrowser();
    /** 0 opens this phone\u2019s folders, 1 opens the card\u2019s. */
    private int folderVolume;

    static boolean mediaPermitted(Activity activity) {
        String permission = Build.VERSION.SDK_INT >= 33
                ? "android.permission.READ_MEDIA_IMAGES"
                : "android.permission.READ_EXTERNAL_STORAGE";
        return activity.checkSelfPermission(permission)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void open(int target) {
        tab = target;
        storageRoot = null;
        folder = null;
        if (search != null) {
            search.setText("");
            query = "";
        }
        drawTabs();
        load();
        // A new room always starts at its top rather than at the last screen's offset.
        if (scroll != null) {
            scroll.scrollTo(0, 0);
        }
    }

    @Override
    public void onBackPressed() {
        goBack();
    }

    /** Every room leads back to this library\u2019s own home, never straight out to the app. */
    private void goBack() {
        if (tab == TAB_FOLDERS && folderBrowser.back()) {
            drawList();
            return;
        }
        if (tab != TAB_HOME) {
            open(TAB_HOME);
            return;
        }
        finish();
    }

    /** The offline dashboard: what the phone holds and the rooms behind it. */
    private void homePaint() {
        homeCount();
        if (status != null) {
            status.setText(mediaPermitted(this)
                    ? "Everything this phone is holding"
                    : "Allow access to see what is on the phone");
        }
        homeStorage();
        if (!mediaPermitted(this)) {
            homeAsk();
        }
        homeRooms();
        // The newest files themselves are no longer stacked on this page: what is new is
        // a tap into a room or into Recent, and the home page stays a way in.
    }

    private void homeCount() {
        photos = 0;
        videos = 0;
        audio = 0;
        files = 0;
        photoBytes = 0;
        videoBytes = 0;
        audioBytes = 0;
        fileBytes = 0;
        java.util.Arrays.fill(typeCounts, 0L);
        java.util.Arrays.fill(typeBytes, 0L);
        if (!mediaPermitted(this)) {
            return;
        }
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(FilesPane.filesUri(), new String[]{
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
                    photos++;
                    photoBytes += size;
                } else if (type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) {
                    videos++;
                    videoBytes += size;
                } else if (type == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO) {
                    audio++;
                    audioBytes += size;
                } else {
                    files++;
                    fileBytes += size;
                }
                for (int i = 0; i < typeCounts.length; i++) {
                    if (FilesPane.matches(i, name, mime, type)) {
                        typeCounts[i]++;
                        typeBytes[i] += size;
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
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 18f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 12));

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
                        folderVolume = 0;
                        open(TAB_FOLDERS);
                    }
                }));

        File cardDir = null;
        try {
            File[] dirs = getExternalFilesDirs(null);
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
                                folderVolume = 1;
                                open(TAB_FOLDERS);
                            }
                        }));
            } catch (Throwable ignored) {
            }
        }
        if (phoneTotal <= 0 && cardDir == null) {
            card.addView(Ui.label(this, R.string.lbl_no_storage_to_read, 11f,
                    Ui.TEXT_DIM, false));
        } else {
            TextView hint = Ui.label(this, cardDir == null
                    ? "Tap a volume to open its folders"
                    : "Tap either volume to open its folders", 10.5f, Ui.ACCENT, false);
            hint.setPadding(0, Ui.dp(this, 10), 0, 0);
            card.addView(hint);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 14);
        content.addView(card, lp);
    }

    /** A named volume with its own bar, so the card reads like the phone does. */
    private View storageLine(String name, long free, long total, int tint,
            View.OnClickListener onClick) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, Ui.dp(this, 12), 0, 0);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.label(this, name, 13f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.label(this, MediaFile.size(free) + " free", 11f, tint, true));
        block.addView(head);

        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        int height = Ui.dp(this, 7);
        LinearLayout.LayoutParams trackParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height);
        trackParams.topMargin = Ui.dp(this, 10);
        trackParams.bottomMargin = Ui.dp(this, 8);
        View usedPart = new View(this);
        usedPart.setBackground(Ui.solid(this, tint, 4f));
        View freePart = new View(this);
        freePart.setBackground(Ui.solid(this, Ui.withAlpha(Ui.STROKE, 0.9f), 4f));
        float usedWeight = total > 0 ? (float) (total - free) / total : 0f;
        track.addView(usedPart, new LinearLayout.LayoutParams(0, height,
                Math.max(0.02f, usedWeight)));
        track.addView(freePart, new LinearLayout.LayoutParams(0, height,
                Math.max(0.02f, 1f - usedWeight)));
        block.addView(track, trackParams);

        block.addView(Ui.label(this, MediaFile.size(total - free) + " used  \u00b7  "
                + MediaFile.size(total) + " total", 11f, Ui.TEXT_DIM, false));
        if (onClick != null) {
            block.setClickable(true);
            block.setOnClickListener(onClick);
        }
        return block;
    }

    private void homeAsk() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        card.addView(Ui.label(this, R.string.lbl_let_the_app_see, 14f, Ui.TEXT, true));
        TextView note = Ui.label(this, R.string.lbl_media_stay_note, 11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
        card.addView(note);
        TextView allow = Ui.label(this, R.string.lbl_allow_access, 12f, Ui.ON_ACCENT, true);
        allow.setGravity(Gravity.CENTER);
        allow.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 10f));
        allow.setPadding(Ui.dp(this, 12), Ui.dp(this, 9), Ui.dp(this, 12), Ui.dp(this, 9));
        allow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askPermission();
            }
        });
        card.addView(allow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 14);
        content.addView(card, lp);
    }

    private void homeRooms() {
        TextView head = Ui.label(this, R.string.lbl_rooms, 10f, Ui.HINT, true);
        head.setLetterSpacing(0.16f);
        head.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 8));
        content.addView(head);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(homeCard(PlayerIcons.PHOTO, null, "Photos", photos + " photos",
                MediaFile.size(photoBytes), Ui.ACCENT, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        open(TAB_PHOTOS);
                    }
                }), homeCell(0));
        row.addView(homeCard("\u25b6", "Videos", videos + " videos",
                MediaFile.size(videoBytes), 0xFF6FB6F0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        open(TAB_VIDEOS);
                    }
                }), homeCell(1));
        content.addView(row);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setPadding(0, Ui.dp(this, 10), 0, 0);
        row2.addView(homeCard("\u266b", "Audio", audio + " tracks",
                MediaFile.size(audioBytes), 0xFFC58AF0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        open(TAB_MUSIC);
                    }
                }), homeCell(0));
        row2.addView(homeCard(PlayerIcons.FOLDER, null, "Files", files + " other files",
                MediaFile.size(fileBytes), 0xFFF0A86F, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        open(TAB_FILES);
                    }
                }), homeCell(1));
        content.addView(row2);

        java.util.List<MediaItem.Playlist> lists = MediaItem.playlists(this);
        long recentCount = 0;
        for (MediaItem item : MediaItem.recent(this, 200)) {
            recentCount++;
        }
        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.setPadding(0, Ui.dp(this, 10), 0, 0);
        row3.addView(homeCard("\u25f4", "Recent", recentCount + " played",
                "Newest first", 0xFF7FD1B0, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        open(TAB_RECENT);
                    }
                }), homeCell(0));
        row3.addView(homeCard("\u2630", "Playlists", lists.size()
                + (lists.size() == 1 ? " list" : " lists"), "Your own order", 0xFFE0C36A,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        open(TAB_PLAYLISTS);
                    }
                }), homeCell(1));
        content.addView(row3);

    }

    private View typeCard(final int index) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Extras.setLibraryFilter(MediaLibraryActivity.this, index);
                filesPane.setFilter(index);
                open(TAB_FILES);
            }
        });
        card.addView(Ui.label(this, FilesPane.FILTERS[index], 12.5f, Ui.TEXT, false));
        TextView count = Ui.label(this, typeCounts[index]
                + (typeCounts[index] == 1 ? " file" : " files") + "  \u00b7  "
                + MediaFile.size(typeBytes[index]), 10f, Ui.HINT, false);
        count.setPadding(0, Ui.dp(this, 3), 0, 0);
        card.addView(count);
        return card;
    }

    private LinearLayout.LayoutParams homeCell(int side) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (side == 0) {
            lp.rightMargin = Ui.dp(this, 5);
        } else {
            lp.leftMargin = Ui.dp(this, 5);
        }
        return lp;
    }

    private View homeCard(String mark, String title, String count, String size, int tint,
            View.OnClickListener tap) {
        return homeCard(0, mark, title, count, size, tint, tap);
    }

    private View homeCard(int icon, String mark, String title, String count, String size,
            int tint, View.OnClickListener tap) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 18f));
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        card.setClickable(true);
        card.setOnClickListener(tap);
        if (icon != 0) {
            PlayerIcons.IconView drawn = new PlayerIcons.IconView(this, icon, tint);
            card.addView(drawn, new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26)));
        } else {
            card.addView(Ui.label(this, mark, 20f, tint, false));
        }
        TextView name = Ui.label(this, title, 15f, Ui.TEXT, true);
        name.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(name);
        card.addView(Ui.label(this, count, 11f, Ui.TEXT_DIM, false));
        TextView bytes = Ui.label(this, size, 11f, Ui.HINT, false);
        bytes.setPadding(0, Ui.dp(this, 2), 0, 0);
        card.addView(bytes);
        return card;
    }

    private void homeRecent() {
        TextView head = Ui.label(this, query.length() > 0 ? "MATCHING FILES" : "RECENT",
                10f, Ui.HINT, true);
        head.setLetterSpacing(0.16f);
        head.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 10));
        content.addView(head);

        if (!mediaPermitted(this)) {
            content.addView(Ui.label(this, R.string.lbl_allow_access_to_see,
                    12f, Ui.TEXT_DIM, false));
            return;
        }
        List<String[]> found = new ArrayList<String[]>();
        Cursor cursor = null;
        try {
            String where = null;
            String[] args = null;
            if (query.length() > 0) {
                where = MediaStore.Files.FileColumns.DISPLAY_NAME + " LIKE ?";
                args = new String[]{"%" + query + "%"};
            }
            String relative = Build.VERSION.SDK_INT >= 29
                    ? MediaStore.Files.FileColumns.RELATIVE_PATH
                    : MediaStore.Files.FileColumns.DATA;
            cursor = getContentResolver().query(FilesPane.filesUri(), new String[]{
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
            content.addView(Ui.label(this, query.length() > 0
                    ? "Nothing on this phone matches \u201c" + query + "\u201d"
                    : "No files yet.", 12f, Ui.TEXT_DIM, false));
            return;
        }
        for (final String[] item : found) {
            content.addView(homeRow(item));
        }
    }

    private View homeRow(final String[] item) {
        final String name = item[1];
        final long size = Long.parseLong(item[2]);
        final int type = Integer.parseInt(item[3]);
        final String mime = item[4];
        final String folder = item[5];
        Uri uri = ContentUris.withAppendedId(FilesPane.filesUri(), Long.parseLong(item[0]));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 7);
        row.setLayoutParams(lp);

        TextView badge = Ui.label(this,
                MediaFile.extension(name).toUpperCase(new Locale("en")).length() > 4
                        ? MediaFile.extension(name).toUpperCase(new Locale("en")).substring(0, 4)
                        : MediaFile.extension(name).toUpperCase(new Locale("en")),
                9f, Ui.TEXT_DIM, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 7f));
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 30)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(this, 10), 0, 0, 0);
        TextView title = Ui.label(this, name, 12.5f, Ui.TEXT, false);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        texts.addView(title);
        TextView sub = Ui.label(this, MediaFile.size(size) + (folder.length() > 0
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
                FilesPane.open(MediaLibraryActivity.this, target, mime, name);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                FilesPane.details(MediaLibraryActivity.this, name, mime, size, folder);
                return true;
            }
        });
        return row;
    }
}

