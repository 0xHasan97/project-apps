package com.everythingmoe.app;

import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * My Files: the phone's media and folders in the layout of the phone's own file
 * manager. The home page shows the two storage cards, the category tiles and the
 * source folders; Photos shows albums with grid, waterfall and list views; the folder
 * and category screens show rows with long-press selection and the action bar.
 */
public class MyFilesActivity extends Activity {

    // Screens
    static final int SC_HOME = 0;
    static final int SC_PHOTOS = 1;
    static final int SC_CATEGORY = 2;
    static final int SC_FOLDER = 3;
    static final int SC_RECENTS = 4;
    static final int SC_APPS = 5;
    static final int SC_ARCHIVE = 6;

    // Categories
    static final int CAT_VIDEOS = 0;
    static final int CAT_AUDIO = 1;
    static final int CAT_DOCS = 2;
    static final int CAT_APKS = 3;
    static final int CAT_ARCHIVES = 4;
    static final String[] CAT_NAMES = {"Videos", "Audio", "Documents", "APKs", "Archives"};

    // View modes
    static final int VIEW_GRID = 0;
    static final int VIEW_WATERFALL = 1;
    static final int VIEW_LIST = 2;

    // Row kinds
    static final int ROW_PHOTO = 0;
    static final int ROW_ENTRY = 1;
    static final int ROW_FILE = 2;
    static final int ROW_FOLDER = 3;
    static final int ROW_APP = 4;
    static final int ROW_HEADER = 5;
    static final int ROW_VALBUM = 6;
    static final int ROW_ARCH = 7;

    // Picker stages for Copy and Move
    static final int PICK_NONE = 0;
    static final int PICK_DEVICE = 1;
    static final int PICK_FOLDERS = 2;
    static final int PICK_FILES = 3;

    // Popup row kinds
    static final int POP_ITEM = 0;
    static final int POP_SECTION = 1;
    static final int POP_LINE = 2;
    static final int POP_COLOR = 3;

    static final String[] VIEW_NAMES = {"Grid view", "Waterfall", "List view"};
    static final String[] DOC_TABS = {"All", "DOC", "XLS", "PPT", "PDF", "OFD", "TXT"};
    static final String[] ARCHIVE_TABS = {"All", "ZIP", "RAR", "7Z", "JAR"};
    static final String[] APK_TABS = {"Not installed", "Installed"};
    static final String RECENT_BUCKET = "__recent__";
    static final String[] PHOTO_SORT_NAMES = {"Date taken", "Date modified", "Size", "Filename",
            "Type"};
    static final String[] FILE_SORT_NAMES = {"Date modified", "Size", "Filename", "Type"};
    static final int[] TAG_COLORS = {0xFFF2555A, 0xFFFF9F43, 0xFFF7D154, 0xFF4CD964,
            0xFF3D9BFF, 0xFFA55BFF};
    static final String[] TAG_NAMES = {"Red", "Orange", "Yellow", "Green", "Blue",
            "Purple", "Remove tag"};
    static final String[] MORE_ITEMS = {"Copy", "Details", "Compress", "Rename", "Lock",
            "Open with", "Create Home screen shortcut"};

    interface TileMaker {
        View make(Row row, int index, int cell);
    }

    interface WaterfallMaker {
        View make(Row row, int index, int colWidth, int[] outHeight);
    }

    static final class Entry {
        long id;
        String name = "";
        String mime = "";
        String folder = "";
        String path = "";
        long size;
        long date;
        int mediaType;
        boolean card;
        Uri uri;
    }

    static final class Row {
        int type;
        String key = "";
        String name = "";
        String mime = "";
        String path = "";
        String pkg = "";
        String sub = "";
        long size;
        long date;
        Uri uri;
        boolean folder;
        Photos.Photo photo;
        Entry entry;
        File file;
        Drawable appIcon;
    }

    static final class ApkMeta {
        String label = "";
        String version = "";
        String pkg = "";
        Drawable icon;
    }

    static final class Album {
        String bucket = "";
        Photos.Photo cover;
        Entry coverEntry;
        int count;
        boolean video;
    }

    /** One row of a floating popup menu. */
    static final class Pop {
        int type = POP_ITEM;
        String label = "";
        String sub = "";
        int color;
        boolean selected;
        boolean disabled;
        boolean plain;
        int arrow;
        Runnable run;
        Runnable arrowRun;

        static Pop item(String label, Runnable run) {
            Pop p = new Pop();
            p.label = label;
            p.run = run;
            return p;
        }

        static Pop itemChecked(String label, boolean selected, Runnable run) {
            Pop p = item(label, run);
            p.selected = selected;
            return p;
        }

        static Pop itemArrow(String label, boolean selected, int arrow, Runnable run) {
            Pop p = item(label, run);
            p.selected = selected;
            p.arrow = arrow;
            return p;
        }

        static Pop section(String label, String sub, Runnable run) {
            Pop p = item(label, run);
            p.type = POP_SECTION;
            p.sub = sub == null ? "" : sub;
            return p;
        }

        static Pop line() {
            Pop p = new Pop();
            p.type = POP_LINE;
            return p;
        }

        static Pop color(String label, int color, Runnable run) {
            Pop p = item(label, run);
            p.type = POP_COLOR;
            p.color = color;
            return p;
        }
    }

    // State
    int screen = SC_HOME;
    String album;
    int category;
    File dir;
    int volume;
    String query = "";
    boolean searchOpen;
    boolean selecting;
    final LinkedHashSet<String> selected = new LinkedHashSet<String>();
    final Map<String, FrameLayout> checkBoxes = new HashMap<String, FrameLayout>();
    final List<View> rowChevrons = new ArrayList<View>();
    List<Row> rows = new ArrayList<Row>();
    List<Album> albums = new ArrayList<Album>();
    boolean sourcesOpen = true;
    int apkTab;
    int docTab;
    int archTab;
    private int paintedTheme;
    private int pendingScreen = -1;
    private int pendingCategory = -1;

    // Copy and Move picker
    int pickerStage = PICK_NONE;
    boolean pickerMove;
    int pickerVolume;
    File pickerDir;
    List<Row> clip = new ArrayList<Row>();

    // Archive browser and extract dialog
    File archiveFile;
    String archiveExt = "";
    String archiveSub = "";
    List<Archives.Item> archiveItems = new ArrayList<Archives.Item>();
    String archivePassword = "";
    String archiveError = "";
    boolean archiveLoading;
    int archiveReturn = SC_CATEGORY;
    boolean pickerExtract;
    private File extractDir;
    private String extractName = "";
    private final List<String> extractNames = new ArrayList<String>();

    // Floating popups
    private final MyFilesPopups popups = new MyFilesPopups(this);
    MyFilesTiles tiles = new MyFilesTiles(this);
    private final MyFilesViews views = new MyFilesViews(this);
    private final MyFilesActions actions = new MyFilesActions(this);
    private MyFilesPicker picker = new MyFilesPicker(this);
    private MyFilesArchive archives = new MyFilesArchive(this);
    private int sortMainX;
    private int sortMainY;
    private int sortSubY;
    private View moreDockView;
    private View tagsDockView;

    // Preferences
    private SharedPreferences prefs;
    int photoView;
    int albumView;
    private int photoSort;
    private boolean photoDesc;
    int fileView;
    private int fileSort;
    private boolean fileDesc;
    int catView;
    private boolean filterInternal = true;
    private boolean filterExternal = true;
    Set<String> tags = new HashSet<String>();
    Set<String> locked = new HashSet<String>();

    // Caches
    List<Entry> entries = new ArrayList<Entry>();
    boolean entriesStale = true;
    final Map<String, Entry> byPath = new HashMap<String, Entry>();
    List<Photos.Photo> photos = new ArrayList<Photos.Photo>();
    boolean photosStale = true;
    Set<String> installedPkgs;
    private final Map<String, ApkMeta> apkCache = new HashMap<String, ApkMeta>();

    private final Scan<EntryData> entryScan = new Scan<EntryData>();
    private final Scan<List<Photos.Photo>> photoScan = new Scan<List<Photos.Photo>>();
    private boolean entriesScanning;
    private boolean entriesAgain;
    private boolean photosScanning;
    private boolean photosAgain;
    private static final long SEARCH_DELAY_MS = 180L;

    /** The file index and its path lookup, built off the UI thread and swapped in at once. */
    private static final class EntryData {
        final List<Entry> entries;
        final Map<String, Entry> byPath;

        EntryData(List<Entry> entries, Map<String, Entry> byPath) {
            this.entries = entries;
            this.byPath = byPath;
        }
    }

    // Views
    private LinearLayout root;
    private LinearLayout headerBox;
    LinearLayout searchRow;
    private EditText searchField;
    ScrollView scroll;
    LinearLayout content;
    FrameLayout bodyLayer;
    LinearLayout dock;
    View fab;
    private LinearLayout scrollPill;
    /** Runs after the typing stops, so a search redraws once and not on every key. */
    private final Runnable searchTick = new Runnable() {
        @Override
        public void run() {
            renderContentOnly();
        }
    };
    private final Runnable hideScrollPill = new Runnable() {
        @Override
        public void run() {
            if (scrollPill != null) {
                scrollPill.setVisibility(View.GONE);
            }
        }
    };
    Runnable scrollMore;

    // List adapter (list view mode): rows recycle through a holder, 200 at a time.
    static final int PAGE_SIZE = 200;
    private LinearLayout listWrap;
    private LinearLayout listTop;
    ListView listView;
    BaseAdapter listAdapter;
    int listLimit;
    boolean listMode;
    private String drawnKey = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        prefs = getSharedPreferences("myFiles", MODE_PRIVATE);
        loadPrefs();
        buildUi();
        picker.prepare(getIntent());
        SystemBars.install(this, root);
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
        render();
        openFromShortcut(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        openFromShortcut(intent);
    }

    private void openFromShortcut(Intent intent) {
        if (intent == null) {
            return;
        }
        final String uri = intent.getStringExtra("shortcutUri");
        if (uri == null) {
            return;
        }
        final String mime = intent.getStringExtra("shortcutMime");
        final String name = intent.getStringExtra("shortcutName");
        scroll.post(new Runnable() {
            @Override
            public void run() {
                try {
                    FileOpen.open(MyFilesActivity.this, Uri.parse(uri), mime, name);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        entriesStale = true;
        photosStale = true;
        installedPkgs = null;
        if (content != null) {
            render();
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        views.beforeTouch(event);
        boolean handled = super.dispatchTouchEvent(event);
        views.afterTouch(event);
        return handled;
    }

    @Override
    protected void onDestroy() {
        views.cancelDrag();
        entryScan.cancel();
        photoScan.cancel();
        if (searchField != null) {
            searchField.removeCallbacks(searchTick);
        }
        super.onDestroy();
    }

    private void loadPrefs() {
        photoView = prefs.getInt("photoView", VIEW_GRID);
        albumView = prefs.getInt("albumView", VIEW_GRID);
        photoSort = prefs.getInt("photoSort", 0);
        photoDesc = prefs.getBoolean("photoDesc", true);
        fileView = prefs.getInt("fileView", VIEW_LIST);
        fileSort = prefs.getInt("fileSort", 0);
        fileDesc = prefs.getBoolean("fileDesc", true);
        catView = prefs.getInt("catView", VIEW_LIST);
        filterInternal = prefs.getBoolean("filterInternal", true);
        filterExternal = prefs.getBoolean("filterExternal", true);
        tags = new HashSet<String>(prefs.getStringSet("tags", new HashSet<String>()));
        locked = new HashSet<String>(prefs.getStringSet("locked", new HashSet<String>()));
    }

    void saveTags() {
        prefs.edit().putStringSet("tags", new HashSet<String>(tags)).apply();
    }

    void saveLocked() {
        prefs.edit().putStringSet("locked", new HashSet<String>(locked)).apply();
    }

    // ------------------------------------------------------------------- ui

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        headerBox = new LinearLayout(this);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(headerBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(Ui.dp(this, 16), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 8));
        searchRow.setVisibility(View.GONE);
        searchField = new EditText(this);
        searchField.setHint("Search");
        searchField.setHintTextColor(Ui.HINT);
        searchField.setTextColor(Ui.TEXT);
        searchField.setTextSize(14f);
        searchField.setSingleLine(true);
        searchField.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
        searchField.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        searchField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                String next = s.toString().trim();
                if (!next.equals(query)) {
                    query = next;
                    searchField.removeCallbacks(searchTick);
                    searchField.postDelayed(searchTick, SEARCH_DELAY_MS);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        searchRow.addView(searchField, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView closeSearch = Ui.label(this, R.string.lbl_sym_2715, 16f, Ui.TEXT_DIM, false);
        closeSearch.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        closeSearch.setContentDescription("Close search");
        closeSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSearch();
            }
        });
        searchRow.addView(closeSearch);
        root.addView(searchRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout body = new FrameLayout(this);
        bodyLayer = body;
        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setHorizontalScrollBarEnabled(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 96));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        listWrap = new LinearLayout(this);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        listWrap.setVisibility(View.GONE);
        listTop = new LinearLayout(this);
        listTop.setOrientation(LinearLayout.VERTICAL);
        listTop.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), 0);
        listWrap.addView(listTop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(new android.graphics.drawable.ColorDrawable(0));
        listView.setCacheColorHint(0);
        listView.setVerticalScrollBarEnabled(false);
        listView.setClipToPadding(false);
        listView.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 96));
        listWrap.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        body.addView(listWrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrollPill = new LinearLayout(this);
        scrollPill.setOrientation(LinearLayout.VERTICAL);
        scrollPill.setGravity(Gravity.CENTER_HORIZONTAL);
        scrollPill.setBackground(Ui.rounded(this, Ui.light ? 0xCCE9E9E9 : 0xE62C2C2C, 0, 10f));
        scrollPill.setContentDescription("Scroll position");
        scrollPill.addView(MyFilesArt.mark(this, MyFilesArt.TRI_UP,
                        Ui.light ? 0xFF444444 : 0xFFE6E6E6, 8f),
                new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8)));
        View pillGap = new View(this);
        scrollPill.addView(pillGap, new LinearLayout.LayoutParams(1, Ui.dp(this, 3)));
        scrollPill.addView(MyFilesArt.mark(this, MyFilesArt.TRI_DOWN,
                        Ui.light ? 0xFF444444 : 0xFFE6E6E6, 8f),
                new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8)));
        scrollPill.setVisibility(View.GONE);
        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                Ui.dp(this, 20), Ui.dp(this, 38), Gravity.TOP | Gravity.END);
        pillLp.rightMargin = Ui.dp(this, 3);
        body.addView(scrollPill, pillLp);

        FrameLayout fabBox = new FrameLayout(this);
        fabBox.setBackground(Ui.solid(this, MyFilesArt.BLUE, 28f));
        fabBox.setElevation(Ui.dp(this, 6));
        ImageView broom = MyFilesArt.mark(this, MyFilesArt.BROOM, Color.WHITE, 26f);
        fabBox.addView(broom, new FrameLayout.LayoutParams(
                Ui.dp(this, 26), Ui.dp(this, 26), Gravity.CENTER));
        fabBox.setContentDescription("Clean up");
        fabBox.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MyFilesActivity.this, StorageActivity.class));
            }
        });
        FrameLayout.LayoutParams fabLp = new FrameLayout.LayoutParams(
                Ui.dp(this, 56), Ui.dp(this, 56), Gravity.BOTTOM | Gravity.END);
        fabLp.rightMargin = Ui.dp(this, 18);
        fabLp.bottomMargin = Ui.dp(this, 18);
        body.addView(fabBox, fabLp);
        fab = fabBox;
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        root.addView(dock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    /** The root view, so the popup helper can show cards over the screen. */
    View rootView() {
        return root;
    }

    TextView serif(String text, float sp, int color, boolean bold) {
        TextView view = Ui.label(this, text, sp, color, false);
        view.setTypeface(Typeface.create(Typeface.SERIF, bold ? Typeface.BOLD : Typeface.NORMAL));
        return view;
    }

    private ImageView iconButton(int kind, String what, View.OnClickListener click) {
        ImageView view = MyFilesArt.mark(this, kind, Ui.TEXT, 22f);
        int pad = Ui.dp(this, 11);
        view.setPadding(pad, pad, pad, pad);
        view.setContentDescription(what);
        view.setOnClickListener(click);
        return view;
    }

    private boolean isSelectableView() {
        if (screen == SC_HOME || screen == SC_APPS) {
            return false;
        }
        if (screen == SC_PHOTOS && album == null && query.length() == 0) {
            return false;
        }
        return true;
    }

    void render() {
        if (content == null) {
            return;
        }
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        dismissPopups();
        scrollMore = null;
        scroll.setOnScrollChangeListener(null);
        scrollPill.setVisibility(View.GONE);
        checkBoxes.clear();
        rowChevrons.clear();
        final String beforeKey = drawnKey;
        final boolean beforeList = listMode;
        final int keepY = scroll.getScrollY();
        final int keepPos = listView == null ? 0 : listView.getFirstVisiblePosition();
        final int keepTop = listView == null || listView.getChildCount() == 0 ? 0
                : listView.getChildAt(0).getTop();
        if (pickerStage != PICK_NONE) {
            listMode = false;
            drawnKey = "picker";
            listWrap.setVisibility(View.GONE);
            scroll.setVisibility(View.VISIBLE);
            listView.setAdapter(null);
            listAdapter = null;
            picker.buildRows();
            headerBox.removeAllViews();
            headerBox.setVisibility(View.GONE);
            searchRow.setVisibility(View.GONE);
            fab.setVisibility(View.GONE);
            content.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.SURFACE, 24f));
            content.removeAllViews();
            picker.draw();
            if (pickerStage == PICK_FOLDERS || pickerStage == PICK_FILES) {
                picker.drawDock();
            } else {
                dock.removeAllViews();
                dock.setVisibility(View.GONE);
            }
            views.hookScroll(null);
            return;
        }
        headerBox.setVisibility(View.VISIBLE);
        content.setBackground(null);
        buildRows();
        buildHeader();
        searchRow.setVisibility(searchOpen && !selecting ? View.VISIBLE : View.GONE);
        if (selecting) {
            fab.setVisibility(View.GONE);
        } else {
            fab.setVisibility(screen == SC_HOME ? View.VISIBLE : View.GONE);
        }
        content.removeAllViews();
        listTop.removeAllViews();
        listMode = usesListAdapter();
        scroll.setVisibility(listMode ? View.GONE : View.VISIBLE);
        listWrap.setVisibility(listMode ? View.VISIBLE : View.GONE);
        if (!listMode) {
            listView.setAdapter(null);
            listAdapter = null;
        }
        views.drawContent();
        drawDock();
        views.hookScroll(null);
        scroll.removeCallbacks(hideScrollPill);
        scrollPill.setVisibility(View.GONE);
        if (beforeKey.equals(currentViewKey())) {
            if (listMode && beforeList) {
                final int pos = keepPos;
                final int top = keepTop;
                listView.post(new Runnable() {
                    @Override
                    public void run() {
                        listView.setSelectionFromTop(pos, top);
                    }
                });
            } else if (!listMode && !beforeList && keepY > 0) {
                scroll.post(new Runnable() {
                    @Override
                    public void run() {
                        scroll.scrollTo(0, keepY);
                    }
                });
            }
        }
        drawnKey = currentViewKey();
    }

    /** What the current screen shows, so a redraw on the same screen keeps the place. */
    private String currentViewKey() {
        return screen + "|" + (album == null ? "" : album) + "|" + category + "|"
                + (dir == null ? "" : dir.getAbsolutePath()) + "|" + query + "|" + docTab
                + "|" + archTab + "|" + apkTab + "|" + fileView + "|" + catView + "|"
                + albumView + "|" + pickerStage + ";" + volume + "|" + archiveSub;
    }

    /** True when the rows go into the recycling ListView instead of the scroller. */
    private boolean usesListAdapter() {
        if (pickerStage != PICK_NONE || rows.isEmpty()) {
            return false;
        }
        if (screen == SC_ARCHIVE || screen == SC_RECENTS || screen == SC_APPS) {
            return true;
        }
        if (screen == SC_PHOTOS) {
            if (album == null && query.length() == 0) {
                return false;
            }
            return albumView == VIEW_LIST;
        }
        if (screen == SC_CATEGORY) {
            if (category == CAT_VIDEOS && album == null && query.length() == 0) {
                return false;
            }
            return catView == VIEW_LIST;
        }
        return screen == SC_FOLDER && fileView == VIEW_LIST;
    }

    /** Adds a strip or card above the rows, into the ListView header or the scroller. */
    void addTop(View view) {
        if (listMode) {
            listTop.addView(view);
        } else {
            content.addView(view);
        }
    }

    private void renderContentOnly() {
        if (content == null) {
            return;
        }
        render();
        if (listMode && listView != null) {
            listView.setSelection(0);
        }
        if (scroll != null) {
            scroll.scrollTo(0, 0);
        }
    }

    void updateScrollPill() {
        if (scroll == null) {
            return;
        }
        View child = scroll.getChildAt(0);
        if (child == null || pickerStage != PICK_NONE || child.getHeight() - scroll.getHeight() <= 0) {
            scrollPill.setVisibility(View.GONE);
            return;
        }
        int max = child.getHeight() - scroll.getHeight();
        if (max <= Ui.dp(this, 48)) {
            scrollPill.setVisibility(View.GONE);
            return;
        }
        int bodyH = ((View) scroll.getParent()).getHeight();
        int range = Math.max(1, bodyH - Ui.dp(this, 76) - scrollPill.getHeight());
        float frac = Math.max(0f, Math.min(1f, (float) scroll.getScrollY() / max));
        scrollPill.setVisibility(View.VISIBLE);
        scrollPill.setTranslationY(Ui.dp(this, 12) + frac * range);
        scroll.removeCallbacks(hideScrollPill);
        scroll.postDelayed(hideScrollPill, 1000);
    }

    void buildHeader() {
        headerBox.removeAllViews();
        if (selecting) {
            if (screen == SC_FOLDER || screen == SC_ARCHIVE) {
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.addView(selectionBar());
                box.addView(screen == SC_ARCHIVE ? archiveCrumbBar() : crumbBar());
                headerBox.addView(box);
            } else {
                headerBox.addView(selectionBar());
            }
            return;
        }
        if (screen == SC_HOME || screen == SC_RECENTS) {
            // The search and 3-dot icons sit on the first line; the title is smaller and
            // sits below them, with a gap before the first boxes.
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.VERTICAL);
            LinearLayout tools = new LinearLayout(this);
            tools.setOrientation(LinearLayout.HORIZONTAL);
            tools.setGravity(Gravity.END);
            tools.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 8), 0);
            tools.addView(iconButton(MyFilesArt.SEARCH, "Search", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toggleSearch();
                }
            }));
            tools.addView(iconButton(MyFilesArt.DOTS, "More options", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    homePopup(v);
                }
            }));
            bar.addView(tools, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setPadding(Ui.dp(this, 20), Ui.dp(this, 0), Ui.dp(this, 20), Ui.dp(this, 14));
            TextView title = serif(screen == SC_HOME ? "My Files" : "Recents", 22f, Ui.TEXT, true);
            titleRow.addView(title);
            bar.addView(titleRow);
            headerBox.addView(bar);
            return;
        }

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 4));
        bar.addView(iconButton(MyFilesArt.BACK, "Back", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goBack();
            }
        }));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = serif(titleText(), 22f, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(title);
        int count = headerCount();
        TextView sub = Ui.label(this, count + (count == 1 ? " item" : " items") + " in total", 12f,
                Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 1), 0, 0);
        titles.addView(sub);
        bar.addView(titles, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View.OnClickListener searchClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleSearch();
            }
        };
        if (screen == SC_ARCHIVE) {
            bar.addView(iconButton(MyFilesArt.ROWS, "Select items", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selecting = true;
                    selected.clear();
                    render();
                }
            }));
            headerBox.addView(bar);
            headerBox.addView(archiveCrumbBar());
            return;
        }
        if (screen == SC_FOLDER) {
            bar.addView(iconButton(MyFilesArt.PLUS, "New folder or file", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    plusPopup(v);
                }
            }));
            bar.addView(iconButton(MyFilesArt.SEARCH, "Search", searchClick));
            bar.addView(iconButton(MyFilesArt.DOTS, "More options", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openOverflow(v, false);
                }
            }));
        } else {
            final boolean asPhotos = screen == SC_PHOTOS;
            bar.addView(iconButton(viewKind(currentView()), "View", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openViewPopup(v, asPhotos);
                }
            }));
            bar.addView(iconButton(MyFilesArt.SEARCH, "Search", searchClick));
            if (screen != SC_APPS) {
                bar.addView(iconButton(MyFilesArt.DOTS, "More options", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOverflow(v, asPhotos);
                    }
                }));
            }
        }
        headerBox.addView(bar);
        if (screen == SC_FOLDER) {
            headerBox.addView(crumbBar());
        }
    }

    private int viewKind(int mode) {
        if (mode == VIEW_WATERFALL) {
            return MyFilesArt.MASONRY;
        }
        if (mode == VIEW_LIST) {
            return MyFilesArt.ROWS;
        }
        return MyFilesArt.VIEW;
    }

    private int currentView() {
        if (screen == SC_PHOTOS) {
            return album == null ? photoView : albumView;
        }
        if (screen == SC_FOLDER) {
            return fileView;
        }
        return catView;
    }

    private int headerCount() {
        if (screen == SC_PHOTOS && album == null && query.length() == 0) {
            return totalPhotos();
        }
        if (screen == SC_CATEGORY && category == CAT_VIDEOS && album == null && query.length() == 0) {
            int videos = 0;
            for (Album a : albums) {
                if (!RECENT_BUCKET.equals(a.bucket)) {
                    videos += a.count;
                }
            }
            return videos;
        }
        int count = 0;
        for (Row r : rows) {
            if (r.type != ROW_HEADER) {
                count++;
            }
        }
        return count;
    }

    private String titleText() {
        if (screen == SC_ARCHIVE) {
            if (archiveSub.length() == 0) {
                return archiveFile == null ? "Archive" : archiveFile.getName();
            }
            String sub = archiveSub.endsWith("/")
                    ? archiveSub.substring(0, archiveSub.length() - 1) : archiveSub;
            int cut = sub.lastIndexOf('/');
            return cut >= 0 ? sub.substring(cut + 1) : sub;
        }
        if (screen == SC_PHOTOS) {
            return album == null ? "Photos" : (RECENT_BUCKET.equals(album) ? "Recent" : album);
        }
        if (screen == SC_CATEGORY) {
            if (category == CAT_VIDEOS && album != null) {
                return RECENT_BUCKET.equals(album) ? "Recent" : albumDisplay(album);
            }
            return CAT_NAMES[category];
        }
        if (screen == SC_APPS) {
            return "Apps";
        }
        if (screen == SC_FOLDER) {
            File base = rootDir();
            if (base != null && dir != null && dir.equals(base)) {
                return volume == 1 ? "SD card" : "All files";
            }
            return dir == null ? (volume == 1 ? "SD card" : "All files") : dir.getName();
        }
        return "My Files";
    }

    private View selectionBar() {
        FrameLayout bar = new FrameLayout(this);
        bar.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
        TextView cancel = Ui.label(this, R.string.lbl_cancel, 15f, MyFilesArt.BLUE, true);
        cancel.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelSelection();
            }
        });
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL);
        bar.addView(cancel, clp);

        TextView count = serif(selected.size() + " selected", 17f, Ui.TEXT, true);
        bar.addView(count, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        TextView all = Ui.label(this, R.string.lbl_select_all, 15f, MyFilesArt.BLUE, true);
        all.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        all.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selecting = true;
                for (Row r : rows) {
                    if (r.type != ROW_HEADER && r.type != ROW_VALBUM && r.type != ROW_APP) {
                        selected.add(r.key);
                    }
                }
                views.refreshSelection();
            }
        });
        bar.addView(all, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL));
        return bar;
    }

    private View crumbBar() {
        return crumbBar(dir, volume, false);
    }

    View pickerCrumbBar() {
        return crumbBar(pickerDir, pickerVolume, true);
    }

    private View crumbBar(File at0, int vol, final boolean picker) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 16), Ui.dp(this, 6));
        File base = vol == 1 ? AllFiles.cardRoot(this) : AllFiles.phoneRoot();
        List<File> chain = new ArrayList<File>();
        File at = at0;
        int guard = 0;
        while (at != null && guard++ < 40) {
            chain.add(0, at);
            if (base != null && at.equals(base)) {
                break;
            }
            File parent = at.getParentFile();
            if (parent == null || (base != null && !MyFilesUtil.isInside(parent, base))) {
                if (base != null && !at.equals(base)) {
                    chain.add(0, base);
                }
                break;
            }
            at = parent;
        }
        String rootName = vol == 1 ? "SD card" : "All files";
        bar.addView(crumbSegment(rootName, base, at0, picker));
        for (final File part : chain) {
            if (base != null && part.equals(base)) {
                continue;
            }
            TextView arrow = Ui.label(this, R.string.lbl_space_203a_space, 13f, MyFilesArt.BLUE, true);
            bar.addView(arrow);
            bar.addView(crumbSegment(part.getName(), part, at0, picker));
        }
        return bar;
    }


    private TextView crumbSegment(String label, final File target, File at, final boolean picker) {
        boolean last = target != null && at != null && target.equals(at);
        TextView view = serif(label, 13.5f, MyFilesArt.BLUE, true);
        view.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        if (!last && target != null) {
            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (picker) {
                        pickerDir = target;
                        render();
                    } else {
                        dir = target;
                        selecting = false;
                        selected.clear();
                        render();
                    }
                    scroll.scrollTo(0, 0);
                }
            });
        }
        return view;
    }

    private View archiveCrumbBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 16), Ui.dp(this, 6));
        String rootName = archiveFile == null ? "Archive" : archiveFile.getName();
        bar.addView(archiveCrumb(rootName, "", archiveSub.length() == 0));
        if (archiveSub.length() == 0) {
            return bar;
        }
        String trimmed = archiveSub.substring(0, archiveSub.length() - 1);
        String[] parts = trimmed.split("/");
        int last = -1;
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].length() > 0) {
                last = i;
            }
        }
        String path = "";
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].length() == 0) {
                continue;
            }
            path = path + parts[i] + "/";
            bar.addView(Ui.label(this, R.string.lbl_space_203a_space, 13f, MyFilesArt.BLUE, true));
            bar.addView(archiveCrumb(parts[i], path, i == last));
        }
        return bar;
    }

    private TextView archiveCrumb(String label, final String target, boolean last) {
        TextView view = serif(label, 13.5f, MyFilesArt.BLUE, true);
        view.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        if (!last) {
            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    archiveSub = target;
                    selecting = false;
                    selected.clear();
                    render();
                    scroll.scrollTo(0, 0);
                }
            });
        }
        return view;
    }

    // ---------------------------------------------------------------- data

    private File rootDir() {
        if (volume == 1) {
            return AllFiles.cardRoot(this);
        }
        return AllFiles.phoneRoot();
    }

    /** Reads the MediaStore file index; safe off the UI thread and touches no fields. */
    private EntryData loadEntries() {
        List<Entry> found = new ArrayList<Entry>();
        Map<String, Entry> paths = new HashMap<String, Entry>();
        Cursor c = null;
        try {
            boolean modern = Build.VERSION.SDK_INT >= 29;
            String[] cols = modern
                    ? new String[]{MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.MIME_TYPE,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.DATE_MODIFIED,
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.Files.FileColumns.RELATIVE_PATH,
                    "volume_name",
                    MediaStore.Files.FileColumns.DATA}
                    : new String[]{MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.MIME_TYPE,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.DATE_MODIFIED,
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.Files.FileColumns.DATA};
            try {
                c = getContentResolver().query(FilesPane.filesUri(), cols, null, null, null);
            } catch (Throwable t) {
                c = null;
            }
            boolean hasData = true;
            if (c == null) {
                hasData = false;
                cols = modern
                        ? new String[]{MediaStore.Files.FileColumns._ID,
                        MediaStore.Files.FileColumns.DISPLAY_NAME,
                        MediaStore.Files.FileColumns.MIME_TYPE,
                        MediaStore.Files.FileColumns.SIZE,
                        MediaStore.Files.FileColumns.DATE_MODIFIED,
                        MediaStore.Files.FileColumns.MEDIA_TYPE,
                        MediaStore.Files.FileColumns.RELATIVE_PATH,
                        "volume_name"}
                        : new String[]{MediaStore.Files.FileColumns._ID,
                        MediaStore.Files.FileColumns.DISPLAY_NAME,
                        MediaStore.Files.FileColumns.MIME_TYPE,
                        MediaStore.Files.FileColumns.SIZE,
                        MediaStore.Files.FileColumns.DATE_MODIFIED,
                        MediaStore.Files.FileColumns.MEDIA_TYPE};
                try {
                    c = getContentResolver().query(FilesPane.filesUri(), cols, null, null, null);
                } catch (Throwable t) {
                    c = null;
                }
            }
            if (c != null) {
                boolean isModern = Build.VERSION.SDK_INT >= 29;
                int idCol = c.getColumnIndex(MediaStore.Files.FileColumns._ID);
                int nameCol = c.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
                int mimeCol = c.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE);
                int sizeCol = c.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
                int dateCol = c.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED);
                int typeCol = c.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE);
                int relCol = isModern ? c.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH) : -1;
                int volCol = isModern ? c.getColumnIndex("volume_name") : -1;
                int dataCol = hasData ? c.getColumnIndex(MediaStore.Files.FileColumns.DATA) : -1;
                while (c.moveToNext()) {
                    Entry e = new Entry();
                    e.id = c.getLong(idCol);
                    e.name = c.getString(nameCol) == null ? "" : c.getString(nameCol);
                    e.mime = c.getString(mimeCol) == null ? "" : c.getString(mimeCol);
                    e.size = Math.max(0, c.getLong(sizeCol));
                    e.date = c.getLong(dateCol) * 1000L;
                    e.mediaType = c.getInt(typeCol);
                    String rel = relCol >= 0 ? c.getString(relCol) : null;
                    e.folder = rel == null ? "" : rel;
                    String data = dataCol >= 0 ? c.getString(dataCol) : null;
                    if (volCol >= 0) {
                        String vol = c.getString(volCol);
                        e.card = vol != null && !vol.equals("external_primary");
                    } else {
                        e.card = data != null && AllFiles.isExternal(this, data);
                    }
                    if (data == null || data.length() == 0) {
                        File base = e.card ? AllFiles.cardRoot(this) : AllFiles.phoneRoot();
                        if (base != null) {
                            data = new File(base, e.folder + e.name).getAbsolutePath();
                        }
                    }
                    e.path = data == null ? "" : data;
                    e.uri = ContentUris.withAppendedId(FilesPane.filesUri(), e.id);
                    found.add(e);
                    if (e.path.length() > 0) {
                        paths.put(e.path, e);
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return new EntryData(found, paths);
    }

    /** Blocking load for helpers that need the index right now; rows use the cached copy. */
    void ensureEntries() {
        if (!entriesStale) {
            return;
        }
        EntryData data = loadEntries();
        entries = data.entries;
        byPath.clear();
        byPath.putAll(data.byPath);
        entriesStale = false;
    }

    /**
     * Paints the old rows at once and refreshes a stale index on the shared scan queue.
     * When the result lands on the main thread, the rows are swapped and drawn again.
     */
    void refreshEntries() {
        if (!entriesStale) {
            return;
        }
        entriesStale = false;
        if (entriesScanning) {
            entriesAgain = true;
            return;
        }
        entriesScanning = true;
        entryScan.start(new Scan.Job<EntryData>() {
            @Override
            public EntryData run() {
                return loadEntries();
            }
        }, new Scan.Result<EntryData>() {
            @Override
            public void onResult(EntryData data) {
                entriesScanning = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                entries = data.entries;
                byPath.clear();
                byPath.putAll(data.byPath);
                if (content != null) {
                    render();
                }
                if (entriesAgain) {
                    entriesAgain = false;
                    entriesStale = true;
                    refreshEntries();
                }
            }
        });
    }

    void ensurePhotos() {
        if (!photosStale) {
            return;
        }
        photos = Photos.scan(this, "");
        photosStale = false;
    }

    /** Same rule as the file index: cached photos first, fresh scan after. */
    private void refreshPhotos() {
        if (!photosStale) {
            return;
        }
        photosStale = false;
        if (photosScanning) {
            photosAgain = true;
            return;
        }
        photosScanning = true;
        photoScan.start(new Scan.Job<List<Photos.Photo>>() {
            @Override
            public List<Photos.Photo> run() {
                return Photos.scan(MyFilesActivity.this, "");
            }
        }, new Scan.Result<List<Photos.Photo>>() {
            @Override
            public void onResult(List<Photos.Photo> result) {
                photosScanning = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                photos = result;
                if (content != null) {
                    render();
                }
                if (photosAgain) {
                    photosAgain = false;
                    photosStale = true;
                    refreshPhotos();
                }
            }
        });
    }

    private Set<String> installedPackages() {
        if (installedPkgs == null) {
            installedPkgs = new HashSet<String>();
            try {
                for (ApplicationInfo info : getPackageManager().getInstalledApplications(0)) {
                    if (info.packageName != null) {
                        installedPkgs.add(info.packageName);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return installedPkgs;
    }

    ApkMeta apkFor(Entry e) {
        if (e == null) {
            return null;
        }
        String key = e.path.length() > 0 ? e.path : "id:" + e.id;
        if (apkCache.containsKey(key)) {
            return apkCache.get(key);
        }
        ApkMeta meta = null;
        try {
            String path = e.path;
            if (path == null || path.length() == 0 || !new File(path).exists()) {
                File base = e.card ? AllFiles.cardRoot(this) : AllFiles.phoneRoot();
                if (base != null) {
                    File guess = new File(base, e.folder + e.name);
                    if (guess.exists()) {
                        path = guess.getAbsolutePath();
                    }
                }
            }
            if (path != null && new File(path).exists()) {
                PackageManager pm = getPackageManager();
                PackageInfo pi = pm.getPackageArchiveInfo(path, 0);
                if (pi != null) {
                    meta = new ApkMeta();
                    meta.pkg = pi.packageName == null ? "" : pi.packageName;
                    meta.version = pi.versionName == null ? "" : pi.versionName;
                    ApplicationInfo ai = pi.applicationInfo;
                    if (ai != null) {
                        ai.sourceDir = path;
                        ai.publicSourceDir = path;
                        try {
                            CharSequence label = pm.getApplicationLabel(ai);
                            if (label != null) {
                                meta.label = label.toString();
                            }
                        } catch (Throwable ignored) {
                        }
                        try {
                            meta.icon = pm.getApplicationIcon(ai);
                        } catch (Throwable ignored) {
                            try {
                                meta.icon = ai.loadIcon(pm);
                            } catch (Throwable ignored2) {
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
            meta = null;
        }
        apkCache.put(key, meta);
        return meta;
    }

    private String bucketOf(Photos.Photo p) {
        return p.bucket == null || p.bucket.length() == 0 ? "Other" : p.bucket;
    }

    private int totalPhotos() {
        int count = 0;
        for (Photos.Photo p : photos) {
            if (!locked.contains("p:" + p.id) && passesFilter(p.card)) {
                count++;
            }
        }
        return count;
    }

    private boolean inCategory(Entry e) {
        String mime = e.mime == null ? "" : e.mime.toLowerCase(Locale.US);
        switch (category) {
            case CAT_VIDEOS:
                return e.mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                        || mime.startsWith("video/");
            case CAT_AUDIO:
                return e.mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO
                        || mime.startsWith("audio/");
            case CAT_DOCS:
                return FilesPane.matches(4, e.name, e.mime, e.mediaType);
            case CAT_APKS:
                return e.name.toLowerCase(Locale.US).endsWith(".apk")
                        || mime.contains("package-archive");
            case CAT_ARCHIVES:
                return MyFilesUtil.isArchiveName(e.name, e.mime);
            default:
                return false;
        }
    }




    private boolean matchesDocTab(Entry e) {
        if (docTab == 0) {
            return true;
        }
        String ext = MediaFile.extension(e.name).toLowerCase(Locale.US);
        if (docTab == 1) {
            return ext.equals("doc") || ext.equals("docx") || ext.equals("rtf") || ext.equals("odt");
        }
        if (docTab == 2) {
            return ext.equals("xls") || ext.equals("xlsx") || ext.equals("csv") || ext.equals("ods");
        }
        if (docTab == 3) {
            return ext.equals("ppt") || ext.equals("pptx") || ext.equals("odp");
        }
        if (docTab == 4) {
            return ext.equals("pdf");
        }
        if (docTab == 5) {
            return ext.equals("ofd");
        }
        return ext.equals("txt") || ext.equals("md") || ext.equals("json") || ext.equals("xml")
                || ext.equals("log");
    }

    private boolean matchesArchiveTab(Entry e) {
        if (archTab == 0) {
            return true;
        }
        String ext = MediaFile.extension(e.name).toLowerCase(Locale.US);
        if (archTab == 1) {
            return ext.equals("zip");
        }
        if (archTab == 2) {
            return ext.equals("rar");
        }
        if (archTab == 3) {
            return ext.equals("7z");
        }
        return ext.equals("jar");
    }

    private String bucketOfEntry(Entry e) {
        String folder = e.folder == null ? "" : e.folder;
        while (folder.endsWith("/")) {
            folder = folder.substring(0, folder.length() - 1);
        }
        return folder.length() == 0 ? "Other" : folder;
    }

    String albumName(Album a, boolean video) {
        if (RECENT_BUCKET.equals(a.bucket)) {
            return "Recent";
        }
        return video ? albumDisplay(a.bucket) : a.bucket;
    }

    private String albumDisplay(String bucket) {
        if (bucket == null || bucket.length() == 0) {
            return "Other";
        }
        int cut = bucket.lastIndexOf('/');
        String name = cut >= 0 ? bucket.substring(cut + 1) : bucket;
        return name.length() == 0 ? bucket : name;
    }

    private List<Row> withDateGroups(List<Row> found) {
        List<Row> out = new ArrayList<Row>();
        String last = null;
        for (Row r : found) {
            String group = MyFilesUtil.dayGroup(r.date);
            if (!group.equals(last)) {
                Row head = new Row();
                head.type = ROW_HEADER;
                head.name = group;
                out.add(head);
                last = group;
            }
            out.add(r);
        }
        return out;
    }


    private Row photoRow(Photos.Photo p) {
        Row r = new Row();
        r.type = ROW_PHOTO;
        r.key = "p:" + p.id;
        r.name = p.name;
        r.mime = p.mime;
        r.size = p.size;
        r.date = p.date;
        r.uri = p.uri();
        r.photo = p;
        return r;
    }

    private Row entryRow(Entry e) {
        Row r = new Row();
        r.type = ROW_ENTRY;
        r.key = "e:" + e.id;
        r.name = e.name;
        r.mime = e.mime;
        r.path = e.path;
        r.size = e.size;
        r.date = e.date;
        r.uri = e.uri;
        r.entry = e;
        return r;
    }

    private void buildRows() {
        rows = new ArrayList<Row>();
        albums = new ArrayList<Album>();
        String q = query.toLowerCase(Locale.US);
        if (screen == SC_ARCHIVE) {
            rows = archiveRows(q);
            return;
        }
        if (screen == SC_PHOTOS) {
            refreshPhotos();
            List<Photos.Photo> sorted = new ArrayList<Photos.Photo>();
            for (Photos.Photo p : photos) {
                if (!locked.contains("p:" + p.id) && passesFilter(p.card)) {
                    sorted.add(p);
                }
            }
            sortPhotos(sorted);
            if (album == null && query.length() == 0) {
                LinkedHashMap<String, Album> map = new LinkedHashMap<String, Album>();
                for (Photos.Photo p : sorted) {
                    String b = bucketOf(p);
                    Album a = map.get(b);
                    if (a == null) {
                        a = new Album();
                        a.bucket = b;
                        a.cover = p;
                        a.count = 1;
                        map.put(b, a);
                    } else {
                        a.count++;
                    }
                }
                List<Album> list = new ArrayList<Album>(map.values());
                MyFilesOrder.orderAlbums(MyFilesActivity.this, "photos", list);
                if (!sorted.isEmpty()) {
                    Album recent = new Album();
                    recent.bucket = RECENT_BUCKET;
                    recent.cover = sorted.get(0);
                    recent.count = sorted.size();
                    list.add(0, recent);
                }
                albums = list;
                return;
            }
            if (RECENT_BUCKET.equals(album)) {
                Collections.sort(sorted, new Comparator<Photos.Photo>() {
                    @Override
                    public int compare(Photos.Photo a, Photos.Photo b) {
                        int base = Long.compare(b.date, a.date);
                        if (base == 0) {
                            base = a.name.compareToIgnoreCase(b.name);
                        }
                        return base;
                    }
                });
            }
            for (Photos.Photo p : sorted) {
                if (album != null && !RECENT_BUCKET.equals(album) && !album.equals(bucketOf(p))) {
                    continue;
                }
                if (q.length() > 0 && !p.name.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                rows.add(photoRow(p));
            }
        } else if (screen == SC_CATEGORY) {
            refreshEntries();
            if (category == CAT_VIDEOS && album == null && q.length() == 0) {
                List<Entry> vids = new ArrayList<Entry>();
                for (Entry e : entries) {
                    if (inCategory(e) && !locked.contains("e:" + e.id) && passesFilter(e.card)) {
                        vids.add(e);
                    }
                }
                sortEntries(vids);
                LinkedHashMap<String, Album> map = new LinkedHashMap<String, Album>();
                for (Entry e : vids) {
                    String b = bucketOfEntry(e);
                    Album a = map.get(b);
                    if (a == null) {
                        a = new Album();
                        a.bucket = b;
                        a.video = true;
                        a.coverEntry = e;
                        a.count = 1;
                        map.put(b, a);
                    } else {
                        a.count++;
                    }
                }
                List<Album> list = new ArrayList<Album>(map.values());
                Collections.sort(list, new Comparator<Album>() {
                    @Override
                    public int compare(Album a, Album b) {
                        return albumDisplay(a.bucket).compareToIgnoreCase(albumDisplay(b.bucket));
                    }
                });
                MyFilesOrder.orderAlbums(MyFilesActivity.this, "videos", list);
                if (!vids.isEmpty()) {
                    Entry cover = vids.get(0);
                    for (Entry e : vids) {
                        if (e.date > cover.date) {
                            cover = e;
                        }
                    }
                    Album recent = new Album();
                    recent.bucket = RECENT_BUCKET;
                    recent.video = true;
                    recent.coverEntry = cover;
                    recent.count = vids.size();
                    list.add(0, recent);
                }
                albums = list;
                return;
            }
            List<Row> found = new ArrayList<Row>();
            for (Entry e : entries) {
                if (!inCategory(e)) {
                    continue;
                }
                if (!passesFilter(e.card)) {
                    continue;
                }
                if (locked.contains("e:" + e.id)) {
                    continue;
                }
                if (q.length() > 0 && !e.name.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                if (category == CAT_VIDEOS && album != null && !RECENT_BUCKET.equals(album)
                        && !album.equals(bucketOfEntry(e))) {
                    continue;
                }
                if (category == CAT_DOCS && !matchesDocTab(e)) {
                    continue;
                }
                if (category == CAT_ARCHIVES && !matchesArchiveTab(e)) {
                    continue;
                }
                Row r = entryRow(e);
                if (category == CAT_APKS) {
                    ApkMeta meta = apkFor(e);
                    boolean installed = meta != null && meta.pkg.length() > 0
                            && installedPackages().contains(meta.pkg);
                    if ((apkTab == 1) != installed) {
                        continue;
                    }
                }
                found.add(r);
            }
            if (category == CAT_VIDEOS && RECENT_BUCKET.equals(album)) {
                Collections.sort(found, new Comparator<Row>() {
                    @Override
                    public int compare(Row a, Row b) {
                        int base = Long.compare(b.date, a.date);
                        if (base == 0) {
                            base = a.name.compareToIgnoreCase(b.name);
                        }
                        return base;
                    }
                });
            } else {
                sortRows(found);
            }
            if (category == CAT_DOCS && catView == VIEW_LIST && fileSort == 0) {
                rows = withDateGroups(found);
            } else {
                rows = found;
            }
        } else if (screen == SC_FOLDER) {
            rows = folderRows(q);
        } else if (screen == SC_RECENTS) {
            refreshEntries();
            List<Entry> found = new ArrayList<Entry>();
            for (Entry e : entries) {
                if (locked.contains("e:" + e.id)) {
                    continue;
                }
                if (q.length() > 0 && !e.name.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                found.add(e);
            }
            Collections.sort(found, new Comparator<Entry>() {
                @Override
                public int compare(Entry a, Entry b) {
                    return Long.compare(b.date, a.date);
                }
            });
            int limit = Math.min(found.size(), 200);
            for (int i = 0; i < limit; i++) {
                rows.add(entryRow(found.get(i)));
            }
        } else if (screen == SC_APPS) {
            buildAppRows(q);
        }
    }

    private boolean passesFilter(boolean card) {
        return card ? filterExternal : filterInternal;
    }

    private List<Row> archiveRows(String q) {
        List<Row> dirs = new ArrayList<Row>();
        List<Row> files = new ArrayList<Row>();
        String prefix = archiveSub;
        LinkedHashMap<String, Row> dirMap = new LinkedHashMap<String, Row>();
        for (Archives.Item item : archiveItems) {
            String full = item.name == null ? "" : item.name.replace('\\', '/');
            if (!full.startsWith(prefix)) {
                continue;
            }
            String rest = full.substring(prefix.length());
            if (rest.length() == 0) {
                continue;
            }
            int slash = rest.indexOf('/');
            if (item.dir || slash >= 0) {
                String name = slash >= 0 ? rest.substring(0, slash) : rest;
                if (name.length() == 0) {
                    continue;
                }
                String childPath = prefix + name + "/";
                if (!dirMap.containsKey(childPath)) {
                    Row r = new Row();
                    r.type = ROW_ARCH;
                    r.key = "a:" + childPath;
                    r.name = name;
                    r.path = childPath;
                    r.folder = true;
                    dirMap.put(childPath, r);
                }
                continue;
            }
            if (q.length() > 0 && !rest.toLowerCase(Locale.US).contains(q)) {
                continue;
            }
            Row r = new Row();
            r.type = ROW_ARCH;
            r.key = "a:" + full;
            r.name = rest;
            r.path = full;
            r.size = Math.max(0, item.size);
            r.date = item.date;
            r.mime = MediaFile.mime(rest);
            files.add(r);
        }
        dirs.addAll(dirMap.values());
        Collections.sort(dirs, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                int base = MyFilesUtil.compareBy(fileSort, a.name, a.date, 0, b.name, b.date, 0);
                return fileDesc ? -base : base;
            }
        });
        Collections.sort(files, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                int base = MyFilesUtil.compareBy(fileSort, a.name, a.date, a.size,
                        b.name, b.date, b.size);
                return fileDesc ? -base : base;
            }
        });
        List<Row> out = new ArrayList<Row>();
        out.addAll(dirs);
        out.addAll(files);
        return out;
    }

    Row folderRow(File folder) {
        Row r = new Row();
        r.type = ROW_FOLDER;
        r.key = "f:" + folder.getAbsolutePath();
        r.name = folder.getName();
        r.path = folder.getAbsolutePath();
        r.file = folder;
        r.folder = true;
        r.date = folder.lastModified();
        int count = 0;
        try {
            File[] inside = folder.listFiles();
            if (inside != null) {
                for (File one : inside) {
                    if (one != null && !one.getName().startsWith(".")) {
                        count++;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        r.sub = count + (count == 1 ? " item" : " items")
                + (r.date > 0 ? " | " + MyFilesUtil.monthDay(r.date) : "");
        return r;
    }


    private List<Row> folderRows(String q) {
        List<Row> out = new ArrayList<Row>();
        if (dir == null || !dir.isDirectory()) {
            return out;
        }
        List<File> dirs = new ArrayList<File>();
        List<File> files = new ArrayList<File>();
        File[] kids = null;
        try {
            kids = dir.listFiles();
        } catch (Throwable ignored) {
        }
        if (kids != null) {
            for (File kid : kids) {
                if (kid == null || kid.getName().startsWith(".")) {
                    continue;
                }
                if (locked.contains("f:" + kid.getAbsolutePath())) {
                    continue;
                }
                if (q.length() > 0 && !kid.getName().toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                if (kid.isDirectory()) {
                    dirs.add(kid);
                } else {
                    files.add(kid);
                }
            }
        }
        Collections.sort(dirs, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                int base = MyFilesUtil.compareBy(fileSort, a.getName(), a.lastModified(), 0,
                        b.getName(), b.lastModified(), 0);
                return fileDesc ? -base : base;
            }
        });
        Collections.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                int base = MyFilesUtil.compareBy(fileSort, a.getName(), a.lastModified(), a.length(),
                        b.getName(), b.lastModified(), b.length());
                return fileDesc ? -base : base;
            }
        });
        for (File folder : dirs) {
            out.add(folderRow(folder));
        }
        for (File file : files) {
            Row r = new Row();
            r.type = ROW_FILE;
            r.key = "f:" + file.getAbsolutePath();
            r.name = file.getName();
            r.path = file.getAbsolutePath();
            r.file = file;
            r.size = file.length();
            r.date = file.lastModified();
            r.mime = MediaFile.mime(file.getName());
            out.add(r);
        }
        return out;
    }

    private void sortEntries(List<Entry> list) {
        Collections.sort(list, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                int base = MyFilesUtil.compareBy(fileSort, a.name, a.date, a.size, b.name, b.date, b.size);
                return fileDesc ? -base : base;
            }
        });
    }

    private void buildAppRows(String q) {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found;
        try {
            found = pm.queryIntentActivities(main, 0);
        } catch (Throwable t) {
            found = new ArrayList<ResolveInfo>();
        }
        LinkedHashMap<String, Row> map = new LinkedHashMap<String, Row>();
        if (found != null) {
            for (ResolveInfo ri : found) {
                if (ri == null || ri.activityInfo == null) {
                    continue;
                }
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || map.containsKey(pkg)) {
                    continue;
                }
                String label = "";
                try {
                    CharSequence value = ri.loadLabel(pm);
                    if (value != null) {
                        label = value.toString();
                    }
                } catch (Throwable ignored) {
                }
                if (label.length() == 0) {
                    label = pkg;
                }
                if (q.length() > 0 && !label.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                Row r = new Row();
                r.type = ROW_APP;
                r.key = "a:" + pkg;
                r.pkg = pkg;
                r.name = label;
                try {
                    r.appIcon = ri.loadIcon(pm);
                } catch (Throwable ignored) {
                }
                String version = "";
                try {
                    PackageInfo info = pm.getPackageInfo(pkg, 0);
                    version = info.versionName == null ? "" : info.versionName;
                } catch (Throwable ignored) {
                }
                r.sub = version.length() > 0 ? "Version: " + version : "";
                map.put(pkg, r);
            }
        }
        List<Row> out = new ArrayList<Row>(map.values());
        Collections.sort(out, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        rows = out;
    }

    private void sortPhotos(List<Photos.Photo> list) {
        final int mode = photoSort;
        final boolean desc = photoDesc;
        Collections.sort(list, new Comparator<Photos.Photo>() {
            @Override
            public int compare(Photos.Photo a, Photos.Photo b) {
                int base;
                if (mode == 1) {
                    base = Long.compare(a.date, b.date);
                } else if (mode == 2) {
                    base = Long.compare(a.size, b.size);
                } else if (mode == 3) {
                    base = a.name.compareToIgnoreCase(b.name);
                } else if (mode == 4) {
                    base = MediaFile.extension(a.name).compareToIgnoreCase(MediaFile.extension(b.name));
                    if (base == 0) {
                        base = a.name.compareToIgnoreCase(b.name);
                    }
                } else {
                    base = Long.compare(a.date, b.date);
                }
                return desc ? -base : base;
            }
        });
    }

    private void sortRows(List<Row> list) {
        final int mode = fileSort;
        final boolean desc = fileDesc;
        Collections.sort(list, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                int base = MyFilesUtil.compareBy(mode, a.name, a.date, a.size, b.name, b.date, b.size);
                return desc ? -base : base;
            }
        });
    }


    // ------------------------------------------------------------- drawing

    // Thin wrappers so the tile helper keeps calling the activity for these views.
    void loadPhoto(ImageView view, Photos.Photo photo, int px) {
        views.loadPhoto(view, photo, px);
    }

    View rowDivider(int leftMargin) {
        return views.rowDivider(leftMargin);
    }

    FrameLayout makeCheckBox(String key, boolean on) {
        return views.makeCheckBox(key, on);
    }

    void paintCheckBox(FrameLayout box, boolean on) {
        views.paintCheckBox(box, on);
    }

    View rowIcon(Row r, int sizeDp) {
        return views.rowIcon(r, sizeDp);
    }

    String subFor(Row r) {
        return views.subFor(r);
    }

    Entry entryForRow(Row r) {
        return views.entryForRow(r);
    }

    int tagIndex(String key) {
        return actions.tagIndex(key);
    }

    View emptyCard(String title, String body) {
        return views.emptyCard(title, body);
    }

    void paintList(final List<Row> items, final TileMaker maker) {
        views.paintList(items, maker);
    }

    void pasteClipboard() {
        actions.pasteClipboard();
    }

    void drawDock() {
        if (pickerStage == PICK_FILES) {
            picker.drawDock();
            return;
        }
        dock.removeAllViews();
        if (pickerStage == PICK_NONE && screen == SC_ARCHIVE) {
            dock.setVisibility(View.VISIBLE);
            dock.addView(extractDock());
            return;
        }
        if (selecting) {
            dock.setVisibility(View.VISIBLE);
            dock.addView(selectionDock());
            return;
        }
        if (screen == SC_HOME || screen == SC_RECENTS) {
            dock.setVisibility(View.VISIBLE);
            dock.addView(bottomNav());
            return;
        }
        dock.setVisibility(View.GONE);
    }

    private View selectionDock() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(Ui.solid(this, Ui.SURFACE, 0f));
        bar.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        int[] kinds = {MyFilesArt.SHARE, MyFilesArt.TAG, MyFilesArt.MOVE, MyFilesArt.TRASH,
                MyFilesArt.DOTS};
        String[] labels = {"Share", "Tags", "Move", "Delete", "More"};
        View.OnClickListener[] clicks = {
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        actions.shareSelected();
                    }
                },
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        tagsPopup(v);
                    }
                },
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        actions.moveSelected();
                    }
                },
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        actions.deleteSelected();
                    }
                },
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        morePopup(v);
                    }
                }};
        for (int i = 0; i < kinds.length; i++) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
            ImageView icon = MyFilesArt.mark(this, kinds[i], Ui.TEXT, 23f);
            item.addView(icon);
            TextView label = Ui.label(this, labels[i], 10.5f, Ui.TEXT_DIM, false);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, Ui.dp(this, 4), 0, 0);
            item.addView(label);
            item.setContentDescription(labels[i]);
            item.setClickable(true);
            item.setOnClickListener(clicks[i]);
            if (i == 1) {
                tagsDockView = item;
            } else if (i == 4) {
                moreDockView = item;
            }
            bar.addView(item, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return bar;
    }

    private View bottomNav() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(Ui.solid(this, Ui.SURFACE, 0f));
        bar.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        bar.addView(navTab(MyFilesArt.CLOCK, "Recents", screen == SC_RECENTS,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openRecents();
                    }
                }));
        bar.addView(navTab(MyFilesArt.FOLDER, "Files", screen == SC_HOME || screen == SC_FOLDER,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        goHome();
                    }
                }));
        return bar;
    }

    private View navTab(int kind, String label, boolean active, View.OnClickListener click) {
        LinearLayout tab = new LinearLayout(this);
        tab.setOrientation(LinearLayout.VERTICAL);
        tab.setGravity(Gravity.CENTER_HORIZONTAL);
        tab.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 4));
        int color = active ? Ui.TEXT : Ui.HINT;
        ImageView icon = MyFilesArt.mark(this, kind, color, 22f);
        tab.addView(icon);
        TextView text = Ui.label(this, label, 10.5f, color, active);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, Ui.dp(this, 3), 0, 0);
        tab.addView(text);
        tab.setClickable(true);
        tab.setOnClickListener(click);
        tab.setContentDescription(label);
        tab.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return tab;
    }

    // ---------------------------------------------------------- interactions

    private void toggleSearch() {
        searchOpen = !searchOpen;
        if (!searchOpen) {
            query = "";
            if (searchField != null) {
                searchField.setText("");
            }
            closeKeyboard();
        }
        render();
        if (searchOpen && searchField != null) {
            searchField.requestFocus();
            InputMethodManager keyboard = (InputMethodManager) getSystemService(
                    INPUT_METHOD_SERVICE);
            if (keyboard != null) {
                keyboard.showSoftInput(searchField, 0);
            }
        }
    }

    private void closeSearch() {
        searchOpen = false;
        query = "";
        if (searchField != null) {
            searchField.setText("");
            searchField.clearFocus();
        }
        closeKeyboard();
        render();
    }

    void closeKeyboard() {
        if (searchField == null) {
            return;
        }
        InputMethodManager keyboard = (InputMethodManager) getSystemService(
                INPUT_METHOD_SERVICE);
        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(searchField.getWindowToken(), 0);
        }
    }

    void openPhotos() {
        if (!MediaLibraryActivity.mediaPermitted(this)) {
            pendingScreen = SC_PHOTOS;
            pendingCategory = -1;
            requestMediaPermission();
            return;
        }
        screen = SC_PHOTOS;
        album = null;
        selecting = false;
        selected.clear();
        query = "";
        searchOpen = false;
        closeKeyboard();
        render();
        scroll.scrollTo(0, 0);
    }

    void openCategory(int which) {
        if ((which == CAT_VIDEOS || which == CAT_AUDIO)
                && !MediaLibraryActivity.mediaPermitted(this)) {
            pendingScreen = SC_CATEGORY;
            pendingCategory = which;
            requestMediaPermission();
            return;
        }
        screen = SC_CATEGORY;
        category = which;
        apkTab = 0;
        docTab = 0;
        archTab = 0;
        album = null;
        selecting = false;
        selected.clear();
        query = "";
        searchOpen = false;
        closeKeyboard();
        render();
        scroll.scrollTo(0, 0);
    }

    private void openRecents() {
        screen = SC_RECENTS;
        album = null;
        selecting = false;
        selected.clear();
        query = "";
        searchOpen = false;
        closeKeyboard();
        render();
        scroll.scrollTo(0, 0);
    }

    private void requestMediaPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.READ_MEDIA_IMAGES",
                    "android.permission.READ_MEDIA_VIDEO",
                    "android.permission.READ_MEDIA_AUDIO"}, 7701);
        } else if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE"}, 7701);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code != 7701) {
            return;
        }
        entriesStale = true;
        photosStale = true;
        if (pendingScreen == SC_PHOTOS) {
            pendingScreen = -1;
            openPhotos();
        } else if (pendingScreen == SC_CATEGORY) {
            int which = pendingCategory;
            pendingScreen = -1;
            pendingCategory = -1;
            openCategory(which);
        } else {
            render();
        }
    }

    private void goHome() {
        screen = SC_HOME;
        album = null;
        selecting = false;
        selected.clear();
        query = "";
        searchOpen = false;
        closeKeyboard();
        render();
        if (scroll != null) {
            scroll.scrollTo(0, 0);
        }
    }

    void cancelPicker() {
        boolean wasExtract = pickerExtract;
        pickerExtract = false;
        pickerStage = PICK_NONE;
        pickerMove = false;
        clip = new ArrayList<Row>();
        render();
        scroll.scrollTo(0, 0);
        if (wasExtract) {
            showExtractDialog();
        }
    }

    void goBack() {
        if (pickerStage == PICK_FILES) {
            picker.back();
            return;
        }
        if (pickerStage == PICK_FOLDERS) {
            File base = pickerVolume == 1 ? AllFiles.cardRoot(this) : AllFiles.phoneRoot();
            if (pickerDir != null && base != null && !pickerDir.equals(base)
                    && MyFilesUtil.isInside(pickerDir, base)) {
                pickerDir = pickerDir.getParentFile();
                render();
                scroll.scrollTo(0, 0);
            } else {
                pickerStage = PICK_DEVICE;
                render();
                scroll.scrollTo(0, 0);
            }
            return;
        }
        if (pickerStage == PICK_DEVICE) {
            cancelPicker();
            return;
        }
        if (selecting) {
            cancelSelection();
            return;
        }
        if (searchOpen) {
            closeSearch();
            return;
        }
        if (screen == SC_ARCHIVE) {
            if (archiveSub.length() > 0) {
                String sub = archiveSub.substring(0, archiveSub.length() - 1);
                int cut = sub.lastIndexOf('/');
                archiveSub = cut >= 0 ? sub.substring(0, cut + 1) : "";
                render();
                scroll.scrollTo(0, 0);
                return;
            }
            archives.close();
            return;
        }
        if (screen == SC_PHOTOS && album != null) {
            album = null;
            render();
            scroll.scrollTo(0, 0);
            return;
        }
        if (screen == SC_CATEGORY && category == CAT_VIDEOS && album != null) {
            album = null;
            render();
            scroll.scrollTo(0, 0);
            return;
        }
        if (screen == SC_FOLDER) {
            File base = rootDir();
            if (dir != null && base != null && !dir.equals(base) && MyFilesUtil.isInside(dir, base)) {
                dir = dir.getParentFile();
                selecting = false;
                selected.clear();
                render();
                scroll.scrollTo(0, 0);
                return;
            }
        }
        if (screen != SC_HOME) {
            goHome();
            return;
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        goBack();
    }

    private void cancelSelection() {
        selecting = false;
        selected.clear();
        views.refreshSelection();
    }

    void onRowClick(Row r) {
        if (pickerStage == PICK_FILES) {
            picker.click(r);
            return;
        }
        if (pickerStage == PICK_FOLDERS) {
            if (r.type == ROW_FOLDER && r.file != null) {
                pickerDir = r.file;
                render();
                scroll.scrollTo(0, 0);
            }
            return;
        }
        if (r.type == ROW_HEADER) {
            return;
        }
        if (selecting) {
            toggle(r);
            return;
        }
        if (r.type == ROW_ARCH) {
            if (r.folder) {
                archiveSub = r.path;
                render();
                scroll.scrollTo(0, 0);
            } else {
                archives.openEntry(r);
            }
            return;
        }
        if (r.type == ROW_VALBUM && r.entry != null) {
            album = r.path;
            selecting = false;
            selected.clear();
            query = "";
            searchOpen = false;
            closeKeyboard();
            render();
            scroll.scrollTo(0, 0);
            return;
        }
        if (r.type == ROW_FOLDER && r.file != null) {
            dir = r.file;
            selecting = false;
            selected.clear();
            render();
            scroll.scrollTo(0, 0);
            return;
        }
        if (r.type == ROW_APP) {
            launchApp(r.pkg);
            return;
        }
        if (r.type == ROW_PHOTO && r.photo != null) {
            List<Long> ids = new ArrayList<Long>();
            int at = 0;
            for (Row x : rows) {
                if (x.type == ROW_PHOTO && x.photo != null) {
                    if (x == r) {
                        at = ids.size();
                    }
                    ids.add(x.photo.id);
                }
            }
            if (ids.isEmpty()) {
                return;
            }
            long[] arr = new long[ids.size()];
            for (int i = 0; i < arr.length; i++) {
                arr[i] = ids.get(i);
            }
            startActivity(new Intent(this, PhotoViewerActivity.class)
                    .putExtra("ids", arr).putExtra("index", Math.max(0, at)));
            return;
        }
        openRow(r);
    }

    private void openRow(Row r) {
        try {
            String ext = MediaFile.extension(r.name == null ? "" : r.name).toLowerCase(Locale.US);
            if (ext.equals("zip") || ext.equals("rar") || ext.equals("7z") || ext.equals("jar")) {
                File source = archives.source(r);
                if (source != null) {
                    archives.open(source, ext);
                    return;
                }
            }
            if (r.type == ROW_ENTRY && r.entry != null) {
                FileOpen.open(this, r.entry.uri, r.mime, r.name);
            } else if (r.type == ROW_FILE && r.file != null) {
                Uri uri = actions.shareUri(r);
                if (uri == null) {
                    uri = Uri.fromFile(r.file);
                }
                FileOpen.open(this, uri, r.mime, r.name, r.file);
            }
        } catch (Throwable t) {
            Toast.makeText(this, "This file could not be opened", Toast.LENGTH_SHORT).show();
        }
    }

    void onRowLong(Row r) {
        if (!isSelectableView() || pickerStage != PICK_NONE) {
            return;
        }
        if (r.type == ROW_HEADER || r.type == ROW_VALBUM) {
            return;
        }
        if (r.type == ROW_APP) {
            appSheet(r);
            return;
        }
        if (!selecting) {
            selecting = true;
            selected.clear();
        }
        selected.add(r.key);
        views.refreshSelection();
    }

    private void toggle(Row r) {
        if (!selected.remove(r.key)) {
            selected.add(r.key);
        }
        if (selected.isEmpty()) {
            cancelSelection();
            return;
        }
        views.refreshSelection();
    }

    private void launchApp(String pkg) {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch == null) {
                Toast.makeText(this, "This app cannot be opened", Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(launch);
        } catch (Throwable t) {
            Toast.makeText(this, "This app cannot be opened", Toast.LENGTH_SHORT).show();
        }
    }

    void appSheet(final Row r) {
        String[] items = {"Open", "App info", "Uninstall"};
        Menus.sheet(this, r.name, items, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    launchApp(r.pkg);
                } else if (which == 1) {
                    try {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + r.pkg)));
                    } catch (Throwable ignored) {
                    }
                } else if (which == 2) {
                    try {
                        startActivity(new Intent(Intent.ACTION_DELETE,
                                Uri.parse("package:" + r.pkg)));
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    // ------------------------------------------------------------- actions

    // -------------------------------------------------------------- sheets

    void dismissPopups() {
        popups.dismissAll();
    }

    private void dismissSub() {
        popups.dismissSub();
    }

    private LinearLayout buildPopup(final List<Pop> items, int widthDp,
            final View[] sectionHolder) {
        return popups.build(items, widthDp, sectionHolder);
    }

    private PopupWindow showPopupAtPoint(LinearLayout card, int widthDp, int x, int y) {
        return popups.showAtPoint(card, widthDp, x, y);
    }

    private PopupWindow showPopupAt(View anchor, LinearLayout card, int widthDp,
            boolean alignEnd, boolean above) {
        return popups.showAt(anchor, card, widthDp, alignEnd, above);
    }

    private void homePopup(View anchor) {
        dismissPopups();
        List<Pop> items = new ArrayList<Pop>();
        items.add(Pop.item("Locked files", new Runnable() {
            @Override
            public void run() {
                actions.lockedSheet();
            }
        }));
        items.add(Pop.line());
        items.add(Pop.item("Storage and cache", new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(MyFilesActivity.this, StorageActivity.class));
            }
        }));
        items.add(Pop.line());
        items.add(Pop.item("Refresh", new Runnable() {
            @Override
            public void run() {
                entriesStale = true;
                photosStale = true;
                installedPkgs = null;
                render();
            }
        }));
        LinearLayout card = buildPopup(items, 224, null);
        popups.setMain(showPopupAt(anchor, card, 224, true, false));
    }

    private void setViewMode(boolean photos, int mode) {
        if (photos) {
            if (album == null) {
                photoView = mode;
                prefs.edit().putInt("photoView", photoView).apply();
            } else {
                albumView = mode;
                prefs.edit().putInt("albumView", albumView).apply();
            }
        } else if (screen == SC_FOLDER) {
            fileView = mode;
            prefs.edit().putInt("fileView", fileView).apply();
        } else {
            catView = mode;
            prefs.edit().putInt("catView", catView).apply();
        }
    }

    private void openViewPopup(View anchor, final boolean photos) {
        dismissPopups();
        final int current = currentView();
        List<Pop> items = new ArrayList<Pop>();
        for (int i = 0; i < 3; i++) {
            final int mode = i;
            items.add(Pop.itemChecked(VIEW_NAMES[i], current == i, new Runnable() {
                @Override
                public void run() {
                    setViewMode(photos, mode);
                    render();
                }
            }));
        }
        LinearLayout card = buildPopup(items, 205, null);
        popups.setMain(showPopupAt(anchor, card, 205, true, false));
    }

    private void openOverflow(View anchor, final boolean photos) {
        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int x = loc[0] + anchor.getWidth() - Ui.dp(this, 214);
        int y = loc[1] + anchor.getHeight() + Ui.dp(this, 4);
        openOverflowAt(x, y, photos);
    }

    private void openOverflowAt(final int x, final int y, final boolean photos) {
        dismissPopups();
        final boolean albumsOnly = photos && album == null;
        List<Pop> items = new ArrayList<Pop>();
        items.add(Pop.itemChecked("Internal storage", filterInternal, new Runnable() {
            @Override
            public void run() {
                toggleFilter(false, x, y, photos);
            }
        }));
        items.add(Pop.itemChecked("External storage", filterExternal, new Runnable() {
            @Override
            public void run() {
                toggleFilter(true, x, y, photos);
            }
        }));
        if (!albumsOnly) {
            items.add(Pop.line());
            items.add(Pop.item("Edit", new Runnable() {
                @Override
                public void run() {
                    selecting = true;
                    selected.clear();
                    render();
                }
            }));
        }
        items.add(Pop.line());
        final View[] holder = new View[1];
        items.add(Pop.section("Sort", (photos ? photoDesc : fileDesc) ? "Descending" : "Ascending",
                new Runnable() {
                    @Override
                    public void run() {
                        View row = holder[0];
                        if (row == null) {
                            return;
                        }
                        int[] loc = new int[2];
                        row.getLocationOnScreen(loc);
                        openSortPopup(photos, loc[1] - Ui.dp(MyFilesActivity.this, 12));
                    }
                }));
        LinearLayout card = buildPopup(items, 214, holder);
        popups.setMain(showPopupAtPoint(card, 214, x, y));
        sortMainX = popups.lastX();
        sortMainY = popups.lastY();
        PopupWindow mainWindow = popups.main();
        if (mainWindow != null) {
            mainWindow.setOnDismissListener(new PopupWindow.OnDismissListener() {
                @Override
                public void onDismiss() {
                    if (popups.main() != null) {
                        dismissSub();
                        popups.setMain(null);
                    }
                }
            });
        }
    }

    private void toggleFilter(boolean card, int x, int y, boolean photos) {
        if (card) {
            filterExternal = !filterExternal;
            prefs.edit().putBoolean("filterExternal", filterExternal).apply();
        } else {
            filterInternal = !filterInternal;
            prefs.edit().putBoolean("filterInternal", filterInternal).apply();
        }
        render();
        openOverflowAt(x, y, photos);
    }

    private void plusPopup(View anchor) {
        dismissPopups();
        List<Pop> items = new ArrayList<Pop>();
        items.add(Pop.item("New folder", new Runnable() {
            @Override
            public void run() {
                newFolder();
            }
        }));
        items.add(Pop.line());
        items.add(Pop.item("New file", new Runnable() {
            @Override
            public void run() {
                newFile();
            }
        }));
        LinearLayout card = buildPopup(items, 192, null);
        popups.setMain(showPopupAt(anchor, card, 192, true, false));
    }

    private void setSort(boolean photos, int index) {
        if (photos) {
            photoSort = index;
            photoDesc = true;
            prefs.edit().putInt("photoSort", photoSort).putBoolean("photoDesc", true).apply();
        } else {
            fileSort = index;
            fileDesc = true;
            prefs.edit().putInt("fileSort", fileSort).putBoolean("fileDesc", true).apply();
        }
    }

    private void setSortDirection(boolean photos, boolean desc) {
        if (photos) {
            photoDesc = desc;
            prefs.edit().putBoolean("photoDesc", desc).apply();
        } else {
            fileDesc = desc;
            prefs.edit().putBoolean("fileDesc", desc).apply();
        }
    }

    /** Opens the sort card to the left of the 3-dot menu; the 3-dot menu stays visible. */
    private void openSortPopup(final boolean photos, final int anchorY) {
        dismissSub();
        final boolean desc = photos ? photoDesc : fileDesc;
        final String[] names = photos ? PHOTO_SORT_NAMES : FILE_SORT_NAMES;
        final int cur = photos ? photoSort : fileSort;
        List<Pop> items = new ArrayList<Pop>();
        Pop header = Pop.section("Sort", desc ? "Descending" : "Ascending", null);
        header.plain = true;
        items.add(header);
        items.add(Pop.line());
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            final boolean active = i == cur;
            Pop p = Pop.itemArrow(names[i], active, active ? (desc ? 1 : 2) : 0, active ? null :
                    new Runnable() {
                        @Override
                        public void run() {
                            setSort(photos, idx);
                            dismissPopups();
                            render();
                        }
                    });
            if (active) {
                p.disabled = true;
                p.arrowRun = new Runnable() {
                    @Override
                    public void run() {
                        setSortDirection(photos, !desc);
                        dismissPopups();
                        render();
                        final int mx = sortMainX;
                        final int my = sortMainY;
                        final int sy = sortSubY;
                        openOverflowAt(mx, my, photos);
                        openSortPopup(photos, sy);
                    }
                };
            }
            items.add(p);
        }
        LinearLayout card = buildPopup(items, 214, null);
        PopupWindow sub = showPopupAtPoint(card, 214, sortMainX, anchorY);
        popups.setSub(sub);
        sortSubY = popups.lastY();
        if (sub != null) {
            sub.setOnDismissListener(new PopupWindow.OnDismissListener() {
                @Override
                public void onDismiss() {
                    if (popups.sub() == sub) {
                        popups.setSub(null);
                    }
                }
            });
        }
    }

    private void tagsPopup(View anchor) {
        dismissPopups();
        final List<Row> sel = actions.selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        int current = actions.tagIndex(sel.get(0).key);
        boolean same = true;
        for (Row r : sel) {
            if (actions.tagIndex(r.key) != current) {
                same = false;
            }
        }
        final int shown = same ? current : -1;
        List<Pop> items = new ArrayList<Pop>();
        for (int i = 0; i < TAG_COLORS.length; i++) {
            final int idx = i;
            Pop p = Pop.color(TAG_NAMES[i], TAG_COLORS[i], new Runnable() {
                @Override
                public void run() {
                    applyTag(idx);
                }
            });
            p.selected = shown == i;
            items.add(p);
        }
        items.add(Pop.line());
        items.add(Pop.item("Remove tag", new Runnable() {
            @Override
            public void run() {
                applyTag(-1);
            }
        }));
        LinearLayout card = buildPopup(items, 210, null);
        View target = tagsDockView != null ? tagsDockView : anchor;
        popups.setMain(showPopupAt(target, card, 210, false, true));
    }

    private void applyTag(int which) {
        for (Row r : actions.selectedRows()) {
            Set<String> gone = new HashSet<String>();
            for (String tag : tags) {
                int cut = tag.lastIndexOf('|');
                if (cut > 0 && tag.substring(0, cut).equals(r.key)) {
                    gone.add(tag);
                }
            }
            tags.removeAll(gone);
            if (which >= 0 && which < TAG_COLORS.length) {
                tags.add(r.key + "|" + which);
            }
        }
        saveTags();
        render();
    }

    private void morePopup(View anchor) {
        dismissPopups();
        final List<Row> sel = actions.selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        List<Pop> items = new ArrayList<Pop>();
        items.add(Pop.item("Copy", new Runnable() {
            @Override
            public void run() {
                actions.copySelected();
            }
        }));
        items.add(Pop.line());
        items.add(Pop.item("Details", new Runnable() {
            @Override
            public void run() {
                actions.detailsSelected();
            }
        }));
        items.add(Pop.line());
        items.add(Pop.item("Compress", new Runnable() {
            @Override
            public void run() {
                actions.compressSelected();
            }
        }));
        if (sel.size() == 1) {
            items.add(Pop.line());
            items.add(Pop.item("Rename", new Runnable() {
                @Override
                public void run() {
                    actions.renameSelected();
                }
            }));
            items.add(Pop.line());
            items.add(Pop.item("Lock", new Runnable() {
                @Override
                public void run() {
                    actions.lockSelected();
                }
            }));
            items.add(Pop.line());
            items.add(Pop.item("Open with", new Runnable() {
                @Override
                public void run() {
                    actions.openWithSelected();
                }
            }));
            items.add(Pop.line());
            items.add(Pop.item("Create Home screen shortcut", new Runnable() {
                @Override
                public void run() {
                    actions.shortcutSelected();
                }
            }));
        } else {
            items.add(Pop.line());
            items.add(Pop.item("Lock", new Runnable() {
                @Override
                public void run() {
                    actions.lockSelected();
                }
            }));
        }
        LinearLayout card = buildPopup(items, 254, null);
        View target = moreDockView != null ? moreDockView : anchor;
        popups.setMain(showPopupAt(target, card, 254, true, true));
    }

    private void homeOverflow() {
        final String[] items = {"Locked files", "Storage and cache", "Refresh"};
        Menus.sheet(this, "More", items, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    actions.lockedSheet();
                } else if (which == 1) {
                    startActivity(new Intent(MyFilesActivity.this, StorageActivity.class));
                } else {
                    entriesStale = true;
                    photosStale = true;
                    installedPkgs = null;
                    render();
                }
            }
        });
    }

    private void categoryOverflow() {
        final String[] items = {"Sort", "Select all", "Refresh"};
        Menus.sheet(this, "More", items, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    sortSheet(false);
                } else if (which == 1) {
                    selecting = true;
                    for (Row r : rows) {
                        selected.add(r.key);
                    }
                    render();
                } else {
                    entriesStale = true;
                    photosStale = true;
                    apkCache.clear();
                    installedPkgs = null;
                    render();
                }
            }
        });
    }

    private void folderOverflow() {
        final String[] items = {"Grid view", "Waterfall", "List view", "Edit",
                "Sort (" + (fileDesc ? "Descending" : "Ascending") + ")"};
        Menus.sheet(this, "", items, fileView, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0 || which == 1 || which == 2) {
                    fileView = which;
                    prefs.edit().putInt("fileView", fileView).apply();
                    render();
                } else if (which == 3) {
                    selecting = true;
                    selected.clear();
                    render();
                } else {
                    sortSheet(false);
                }
            }
        });
    }

    private void viewSheet(final boolean forPhotos) {
        final int current = forPhotos ? photoView
                : (screen == SC_FOLDER ? fileView : catView);
        String[] items = new String[3];
        for (int i = 0; i < 3; i++) {
            items[i] = (i == current ? "\u2713  " : "     ") + VIEW_NAMES[i];
        }
        Menus.sheet(this, "", items, current, new Menus.Choice() {
            @Override
            public void picked(int index) {
                if (forPhotos) {
                    photoView = index;
                    prefs.edit().putInt("photoView", photoView).apply();
                } else if (screen == SC_FOLDER) {
                    fileView = index;
                    prefs.edit().putInt("fileView", fileView).apply();
                } else {
                    catView = index;
                    prefs.edit().putInt("catView", catView).apply();
                }
                render();
            }
        });
    }

    private void sortSheet(final boolean forPhotos) {
        if (forPhotos) {
            final String[] names = {"Date taken", "Date modified", "Size", "Filename", "Type"};
            String[] items = new String[names.length];
            for (int i = 0; i < names.length; i++) {
                String arrow = "";
                if (i == photoSort) {
                    arrow = photoDesc ? "  \u2193" : "  \u2191";
                }
                items[i] = (i == photoSort ? "\u2713  " : "     ") + names[i] + arrow;
            }
            Menus.sheet(this, "", items, photoSort, new Menus.Choice() {
                @Override
                public void picked(int index) {
                    if (index == photoSort) {
                        photoDesc = !photoDesc;
                    } else {
                        photoSort = index;
                        photoDesc = index == 0 || index == 1 || index == 2;
                    }
                    prefs.edit().putInt("photoSort", photoSort)
                            .putBoolean("photoDesc", photoDesc).apply();
                    render();
                    sortSheet(true);
                }
            });
        } else {
            final String[] names = {"Name", "Date modified", "Size", "Type"};
            String[] items = new String[names.length + 1];
            for (int i = 0; i < names.length; i++) {
                items[i] = (i == fileSort ? "\u2713  " : "     ") + names[i];
            }
            items[names.length] = "Sort direction: "
                    + (fileDesc ? "Descending" : "Ascending");
            Menus.sheet(this, "", items, fileSort, new Menus.Choice() {
                @Override
                public void picked(int index) {
                    if (index == names.length) {
                        fileDesc = !fileDesc;
                    } else {
                        fileSort = index;
                    }
                    prefs.edit().putInt("fileSort", fileSort)
                            .putBoolean("fileDesc", fileDesc).apply();
                    render();
                    sortSheet(false);
                }
            });
        }
    }

    private View extractDock() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 16));
        TextView btn = serif("Extract files", 16f, Color.WHITE, true);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(Ui.rounded(this, MyFilesArt.BLUE, MyFilesArt.BLUE, 26f));
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startExtract();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48));
        lp.leftMargin = Ui.dp(this, 36);
        lp.rightMargin = Ui.dp(this, 36);
        box.addView(btn, lp);
        return box;
    }

    private void startExtract() {
        if (archiveFile == null) {
            return;
        }
        extractNames.clear();
        LinkedHashSet<String> wanted = new LinkedHashSet<String>();
        if (selecting && !selected.isEmpty()) {
            for (String key : selected) {
                if (key.startsWith("a:")) {
                    wanted.add(key.substring(2));
                }
            }
        } else {
            for (Archives.Item item : archiveItems) {
                if (!item.dir) {
                    wanted.add(item.name);
                }
            }
        }
        for (Archives.Item item : archiveItems) {
            if (item.dir) {
                continue;
            }
            String name = item.name == null ? "" : item.name.replace('\\', '/');
            if (!name.startsWith(archiveSub)) {
                continue;
            }
            for (String key : wanted) {
                if (name.equals(key) || (key.endsWith("/") && name.startsWith(key))) {
                    extractNames.add(item.name);
                    break;
                }
            }
        }
        if (extractNames.isEmpty()) {
            Toast.makeText(this, "There is nothing to extract here", Toast.LENGTH_SHORT).show();
            return;
        }
        String base = archiveFile.getName();
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        if (base.length() > 50) {
            base = base.substring(0, 50);
        }
        extractName = base;
        if (extractDir == null) {
            extractDir = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS);
        }
        showExtractDialog();
    }

    private String locationLabel(File target) {
        if (target == null) {
            return "All files";
        }
        File phone = AllFiles.phoneRoot();
        if (phone != null && MyFilesUtil.isInside(target, phone)) {
            String rel = target.getAbsolutePath().substring(phone.getAbsolutePath().length())
                    .replace('\\', '/');
            while (rel.startsWith("/")) {
                rel = rel.substring(1);
            }
            return rel.length() == 0 ? "All files" : "All files/" + rel;
        }
        File card = AllFiles.cardRoot(this);
        if (card != null && MyFilesUtil.isInside(target, card)) {
            String rel = target.getAbsolutePath().substring(card.getAbsolutePath().length())
                    .replace('\\', '/');
            while (rel.startsWith("/")) {
                rel = rel.substring(1);
            }
            return rel.length() == 0 ? "SD card" : "SD card/" + rel;
        }
        return target.getAbsolutePath();
    }

    private void openExtractPicker() {
        File base = extractDir != null ? extractDir
                : Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File cardRoot = AllFiles.cardRoot(this);
        int vol = cardRoot != null && base != null && MyFilesUtil.isInside(base, cardRoot) ? 1 : 0;
        File root = picker.root(vol);
        if (root == null) {
            vol = 0;
            root = picker.root(0);
        }
        if (root == null) {
            showExtractDialog();
            return;
        }
        pickerExtract = true;
        clip = new ArrayList<Row>();
        pickerMove = false;
        pickerVolume = vol;
        pickerDir = base != null && base.isDirectory() && MyFilesUtil.isInside(base, root) ? base : root;
        pickerStage = PICK_FOLDERS;
        render();
        if (scroll != null) {
            scroll.scrollTo(0, 0);
        }
    }

    void useExtractLocation() {
        if (pickerDir != null) {
            extractDir = pickerDir;
        }
        pickerExtract = false;
        pickerStage = PICK_NONE;
        render();
        showExtractDialog();
    }

    private void showExtractDialog() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 22f));
        card.setPadding(Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 14));
        TextView title = serif("Extract files", 20f, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        card.addView(title);

        TextView nameLabel = serif("Filename", 15f, Ui.TEXT, true);
        nameLabel.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 4));
        card.addView(nameLabel);

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText field = new EditText(this);
        field.setText(extractName);
        field.setSelection(field.getText().length());
        field.setTextColor(Ui.TEXT);
        field.setTextSize(17f);
        field.setSingleLine(true);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(50)});
        field.setBackground(null);
        field.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        nameRow.addView(field, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView counter = Ui.label(this, extractName.length() + "/50", 12f,
                Ui.TEXT_DIM, false);
        counter.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 8), 0);
        nameRow.addView(counter);
        final TextView clear = Ui.label(this, R.string.lbl_sym_2715, 12f, Ui.TEXT, true);
        clear.setGravity(Gravity.CENTER);
        clear.setBackground(Ui.solid(this, 0xFF4A4A4A, 10f));
        clear.setContentDescription("Clear name");
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                field.setText("");
            }
        });
        nameRow.addView(clear, new LinearLayout.LayoutParams(
                Ui.dp(this, 22), Ui.dp(this, 22)));
        card.addView(nameRow);
        View underline = new View(this);
        underline.setBackgroundColor(MyFilesArt.BLUE);
        card.addView(underline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1.5f))));
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                counter.setText(s.length() + "/50");
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        TextView locLabel = serif("Location", 15f, Ui.TEXT, true);
        locLabel.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 6));
        card.addView(locLabel);
        LinearLayout locRow = new LinearLayout(this);
        locRow.setOrientation(LinearLayout.HORIZONTAL);
        locRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView loc = Ui.label(this, locationLabel(extractDir), 13.5f, Ui.TEXT_DIM, false);
        loc.setSingleLine(true);
        loc.setEllipsize(android.text.TextUtils.TruncateAt.START);
        locRow.addView(loc, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView edit = serif("Edit", 14f, MyFilesArt.BLUE, true);
        edit.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        edit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String typed = field.getText().toString().trim();
                if (typed.length() > 0) {
                    extractName = typed;
                }
                dialog.dismiss();
                openExtractPicker();
            }
        });
        locRow.addView(edit);
        card.addView(locRow);
        View locLine = new View(this);
        locLine.setBackgroundColor(Ui.withAlpha(Ui.STROKE, 1f));
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lineLp.topMargin = Ui.dp(this, 8);
        card.addView(locLine, lineLp);

        TextView ok = serif("OK", 16f, Color.WHITE, true);
        ok.setGravity(Gravity.CENTER);
        ok.setBackground(Ui.rounded(this, MyFilesArt.BLUE, MyFilesArt.BLUE, 26f));
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String clean = MediaFiles.sanitise(field.getText().toString().trim());
                if (clean.length() == 0) {
                    Toast.makeText(MyFilesActivity.this, "Type a folder name",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                extractName = clean;
                dialog.dismiss();
                if (selecting) {
                    selecting = false;
                    selected.clear();
                    render();
                }
                runExtract(clean);
            }
        });
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 46));
        okLp.topMargin = Ui.dp(this, 20);
        card.addView(ok, okLp);
        TextView cancel = serif("Cancel", 15.5f, MyFilesArt.BLUE, true);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 4));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        card.addView(cancel);
        dialog.setContentView(card);
        dialog.show();
        android.view.Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            int w = Math.min(Ui.dp(this, 360),
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.88f));
            win.setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void runExtract(final String folderName) {
        final File archive = archiveFile;
        final String ext = archiveExt;
        final String password = archivePassword;
        final File parent = extractDir;
        if (archive == null || parent == null) {
            return;
        }
        final String sub = archiveSub;
        final List<String> names = new ArrayList<String>(extractNames);
        Toast.makeText(this, "Extracting " + names.size()
                + (names.size() == 1 ? " file\u2026" : " files\u2026"),
                Toast.LENGTH_SHORT).show();
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                int done = 0;
                String error = "";
                boolean needPass = false;
                boolean wrong = false;
                File dest = new File(parent, folderName);
                try {
                    if (!dest.exists() && !dest.mkdirs()) {
                        throw new IOException("Could not make the folder");
                    }
                    for (String name : names) {
                        String rel = name;
                        if (sub.length() > 0) {
                            if (!name.startsWith(sub)) {
                                continue;
                            }
                            rel = name.substring(sub.length());
                        }
                        rel = rel.replace('\\', '/');
                        if (rel.length() == 0 || rel.endsWith("/")) {
                            continue;
                        }
                        File out = dest;
                        boolean bad = false;
                        String[] parts = rel.split("/");
                        for (String part : parts) {
                            if (part.length() == 0 || part.equals(".")) {
                                continue;
                            }
                            if (part.equals("..")) {
                                bad = true;
                                break;
                            }
                            out = new File(out, MediaFiles.sanitise(part));
                        }
                        if (bad) {
                            continue;
                        }
                        File up = out.getParentFile();
                        if (up != null && !up.exists()) {
                            up.mkdirs();
                        }
                        if (Archives.extractOne(archive, ext, name, out, password)) {
                            done++;
                        }
                    }
                } catch (Archives.NeedsPassword e) {
                    needPass = true;
                    wrong = e.wrong;
                } catch (Throwable t) {
                    error = t.getMessage() == null ? "Extract failed" : t.getMessage();
                }
                final int count = done;
                final String reason = error;
                final boolean pass = needPass;
                final boolean wasWrong = wrong;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (pass) {
                            if (wasWrong) {
                                Toast.makeText(MyFilesActivity.this, "Wrong password",
                                        Toast.LENGTH_SHORT).show();
                            }
                            archives.askPassword(new Runnable() {
                                @Override
                                public void run() {
                                    runExtract(folderName);
                                }
                            });
                        } else if (reason.length() > 0) {
                            Toast.makeText(MyFilesActivity.this,
                                    "Could not extract: " + reason, Toast.LENGTH_LONG).show();
                        } else {
                            try {
                                MediaScannerConnection.scanFile(MyFilesActivity.this,
                                        new String[]{dest.getAbsolutePath()}, null, null);
                            } catch (Throwable ignored) {
                            }
                            entriesStale = true;
                            Toast.makeText(MyFilesActivity.this,
                                    "Extracted " + count + (count == 1 ? " file to "
                                            : " files to ") + locationLabel(dest),
                                    Toast.LENGTH_LONG).show();
                            if (screen != SC_ARCHIVE) {
                                render();
                            }
                        }
                    }
                });
            }
        }, "em-mf-extract").start();
    }

    void newFolder() {
        final File base = pickerStage == PICK_FOLDERS ? pickerDir : dir;
        if (base == null) {
            return;
        }
        Menus.prompt(this, "New folder", "Folder name", "", "Create", new Menus.Text() {
            @Override
            public void done(String value) {
                String clean = MediaFiles.sanitise(value == null ? "" : value);
                if (clean.length() == 0) {
                    return;
                }
                File folder = new File(base, clean);
                if (folder.exists()) {
                    Toast.makeText(MyFilesActivity.this,
                            "A folder with that name already exists", Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = false;
                try {
                    ok = folder.mkdirs();
                } catch (Throwable ignored) {
                }
                if (ok) {
                    entriesStale = true;
                    render();
                } else {
                    Toast.makeText(MyFilesActivity.this,
                            "Android refused to make the folder. Turn on all files access.",
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void newFile() {
        final File base = pickerStage == PICK_FOLDERS ? pickerDir : dir;
        if (base == null) {
            return;
        }
        Menus.prompt(this, "New file", "File name", "", "Create", new Menus.Text() {
            @Override
            public void done(String value) {
                String clean = MediaFiles.sanitise(value == null ? "" : value);
                if (clean.length() == 0) {
                    return;
                }
                if (!clean.contains(".")) {
                    clean = clean + ".txt";
                }
                File file = new File(base, clean);
                if (file.exists()) {
                    Toast.makeText(MyFilesActivity.this,
                            "A file with that name already exists", Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = false;
                try {
                    ok = file.createNewFile();
                } catch (Throwable ignored) {
                }
                if (ok) {
                    try {
                        MediaScannerConnection.scanFile(MyFilesActivity.this,
                                new String[]{file.getAbsolutePath()}, null, null);
                    } catch (Throwable ignored) {
                    }
                    entriesStale = true;
                    render();
                } else {
                    Toast.makeText(MyFilesActivity.this,
                            "Android refused to make the file. Turn on all files access.",
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }
}
