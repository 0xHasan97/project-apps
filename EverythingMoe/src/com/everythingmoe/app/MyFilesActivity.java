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
    private int screen = SC_HOME;
    private String album;
    private int category;
    private File dir;
    private int volume;
    private String query = "";
    private boolean searchOpen;
    private boolean selecting;
    private final LinkedHashSet<String> selected = new LinkedHashSet<String>();
    private final Map<String, FrameLayout> checkBoxes = new HashMap<String, FrameLayout>();
    private final List<View> rowChevrons = new ArrayList<View>();
    private List<Row> rows = new ArrayList<Row>();
    private List<Album> albums = new ArrayList<Album>();
    private boolean sourcesOpen = true;
    private int apkTab;
    private int docTab;
    private int archTab;
    private int paintedTheme;
    private int pendingScreen = -1;
    private int pendingCategory = -1;

    // Copy and Move picker
    private int pickerStage = PICK_NONE;
    private boolean pickerMove;
    private int pickerVolume;
    private File pickerDir;
    private List<Row> clip = new ArrayList<Row>();

    // Folder screen on the Storage Access Framework (no broad storage permission).
    private final FolderBrowser folderBrowser = new FolderBrowser();
    private List<Row> safClip = new ArrayList<Row>();
    private boolean safMove;
    private boolean extractAsk;
    private Uri extractTree;
    private int archiveSeq;

    // Archive browser and extract dialog
    private File archiveFile;
    private String archiveExt = "";
    private String archiveSub = "";
    private List<Archives.Item> archiveItems = new ArrayList<Archives.Item>();
    private String archivePassword = "";
    private String archiveError = "";
    private boolean archiveLoading;
    private int archiveReturn = SC_CATEGORY;
    private boolean pickerExtract;
    private String extractName = "";
    private final List<String> extractNames = new ArrayList<String>();

    // Floating popups
    private PopupWindow popupMain;
    private PopupWindow popupSub;
    private int lastPopupX;
    private int lastPopupY;
    private int sortMainX;
    private int sortMainY;
    private int sortSubY;
    private View moreDockView;
    private View tagsDockView;

    // Preferences
    private SharedPreferences prefs;
    private int photoView;
    private int albumView;
    private int photoSort;
    private boolean photoDesc;
    private int fileView;
    private int fileSort;
    private boolean fileDesc;
    private int catView;
    private boolean filterInternal = true;
    private boolean filterExternal = true;
    private Set<String> tags = new HashSet<String>();
    private Set<String> locked = new HashSet<String>();

    // Caches
    private List<Entry> entries = new ArrayList<Entry>();
    private boolean entriesStale = true;
    private final Map<String, Entry> byPath = new HashMap<String, Entry>();
    private List<Photos.Photo> photos = new ArrayList<Photos.Photo>();
    private boolean photosStale = true;
    private Set<String> installedPkgs;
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
    private LinearLayout searchRow;
    private EditText searchField;
    private ScrollView scroll;
    private LinearLayout content;
    private LinearLayout dock;
    private View fab;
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
    private Runnable scrollMore;

    // List adapter (list view mode): rows recycle through a holder, 200 at a time.
    private static final int PAGE_SIZE = 200;
    private LinearLayout listWrap;
    private LinearLayout listTop;
    private ListView listView;
    private FilesAdapter listAdapter;
    private int listLimit;
    private boolean listMode;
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
        FolderBrowser.setArchiveHook(new FolderBrowser.ArchiveHook() {
            @Override
            public boolean openArchive(Activity activity, Uri tree, AllFiles.Doc doc, String ext) {
                return openSafArchive(tree, doc, ext);
            }
        });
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
    protected void onDestroy() {
        entryScan.cancel();
        photoScan.cancel();
        if (searchField != null) {
            searchField.removeCallbacks(searchTick);
        }
        FolderBrowser.setArchiveHook(null);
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

    private void saveTags() {
        prefs.edit().putStringSet("tags", new HashSet<String>(tags)).apply();
    }

    private void saveLocked() {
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

    private TextView serif(String text, float sp, int color, boolean bold) {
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

    private void render() {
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
            buildPickerRows();
            headerBox.removeAllViews();
            headerBox.setVisibility(View.GONE);
            searchRow.setVisibility(View.GONE);
            fab.setVisibility(View.GONE);
            content.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.SURFACE, 24f));
            content.removeAllViews();
            drawPicker();
            if (pickerStage == PICK_FOLDERS) {
                drawPickerDock();
            } else {
                dock.removeAllViews();
                dock.setVisibility(View.GONE);
            }
            hookScroll(null);
            return;
        }
        if (screen == SC_FOLDER) {
            drawnKey = currentViewKey();
            headerBox.setVisibility(View.VISIBLE);
            content.setBackground(null);
            buildHeader();
            searchRow.setVisibility(searchOpen && !selecting ? View.VISIBLE : View.GONE);
            fab.setVisibility(View.GONE);
            content.removeAllViews();
            listTop.removeAllViews();
            listMode = false;
            scroll.setVisibility(View.VISIBLE);
            listWrap.setVisibility(View.GONE);
            listView.setAdapter(null);
            listAdapter = null;
            dock.removeAllViews();
            dock.setVisibility(View.GONE);
            folderBrowser.paint(this, content, query, volume);
            hookScroll(null);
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
        drawContent();
        drawDock();
        hookScroll(null);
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
                + albumView + "|" + pickerStage + ";" + volume + "|" + archiveSub
                + "|" + folderBrowser.title(this) + "|" + folderBrowser.count();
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
        return false;
    }

    /** Adds a strip or card above the rows, into the ListView header or the scroller. */
    private void addTop(View view) {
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

    private void updateScrollPill() {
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

    private void buildHeader() {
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
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 12));
            TextView title = serif(screen == SC_HOME ? "My Files" : "Recents", 30f, Ui.TEXT, true);
            bar.addView(title, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            bar.addView(iconButton(MyFilesArt.SEARCH, "Search", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toggleSearch();
                }
            }));
            bar.addView(iconButton(MyFilesArt.DOTS, "More options", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    homePopup(v);
                }
            }));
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
        if (screen == SC_FOLDER) {
            return folderBrowser.count();
        }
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
            return folderBrowser.title(this);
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
                refreshSelection();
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

    private View pickerCrumbBar() {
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
            if (parent == null || (base != null && !isInside(parent, base))) {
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
            TextView arrow = Ui.label(this, R.string.lbl_sym_rsaquo, 13f, MyFilesArt.BLUE, true);
            bar.addView(arrow);
            bar.addView(crumbSegment(part.getName(), part, at0, picker));
        }
        return bar;
    }

    private boolean isInside(File path, File base) {
        String p = path.getAbsolutePath();
        String b = base.getAbsolutePath();
        return p.equals(b) || p.startsWith(b + "/");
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
            bar.addView(Ui.label(this, R.string.lbl_sym_rsaquo, 13f, MyFilesArt.BLUE, true));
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
    private void ensureEntries() {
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
    private void refreshEntries() {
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

    private void ensurePhotos() {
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

    private ApkMeta apkFor(Entry e) {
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
                return isArchiveName(e.name, e.mime);
            default:
                return false;
        }
    }

    private boolean isArchiveName(String name, String mime) {
        String ext = MediaFile.extension(name == null ? "" : name).toLowerCase(Locale.US);
        String type = mime == null ? "" : mime.toLowerCase(Locale.US);
        return ext.equals("zip") || ext.equals("rar") || ext.equals("7z") || ext.equals("jar")
                || ext.equals("tar") || ext.equals("gz") || ext.equals("bz2") || ext.equals("xz")
                || ext.equals("tgz") || type.contains("zip") || type.contains("rar")
                || type.contains("7z") || type.contains("java-archive");
    }

    private boolean isDocName(String name) {
        String ext = MediaFile.extension(name == null ? "" : name).toLowerCase(Locale.US);
        return ext.equals("pdf") || ext.equals("doc") || ext.equals("docx") || ext.equals("xls")
                || ext.equals("xlsx") || ext.equals("ppt") || ext.equals("pptx") || ext.equals("txt")
                || ext.equals("md") || ext.equals("csv") || ext.equals("rtf") || ext.equals("ofd")
                || ext.equals("xml") || ext.equals("json") || ext.equals("log") || ext.equals("odt")
                || ext.equals("ods") || ext.equals("odp");
    }

    private boolean isImageName(String name) {
        String ext = MediaFile.extension(name == null ? "" : name).toLowerCase(Locale.US);
        return ext.equals("png") || ext.equals("jpg") || ext.equals("jpeg") || ext.equals("webp")
                || ext.equals("gif") || ext.equals("bmp") || ext.equals("heic") || ext.equals("heif");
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

    private String albumName(Album a, boolean video) {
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
            String group = dayGroup(r.date);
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

    private String dayGroup(long ms) {
        Calendar today = Calendar.getInstance();
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(ms);
        then.set(Calendar.HOUR_OF_DAY, 0);
        then.set(Calendar.MINUTE, 0);
        then.set(Calendar.SECOND, 0);
        then.set(Calendar.MILLISECOND, 0);
        long days = Math.round((today.getTimeInMillis() - then.getTimeInMillis()) / 86400000.0);
        if (days <= 0) {
            return "Today";
        }
        if (days == 1) {
            return "1 day ago";
        }
        if (days < 7) {
            return days + " days ago";
        }
        return new SimpleDateFormat("yyyy/MM/dd", Locale.US).format(new Date(ms));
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
            rows = new ArrayList<Row>();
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
                int base = compareBy(fileSort, a.name, a.date, 0, b.name, b.date, 0);
                return fileDesc ? -base : base;
            }
        });
        Collections.sort(files, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                int base = compareBy(fileSort, a.name, a.date, a.size,
                        b.name, b.date, b.size);
                return fileDesc ? -base : base;
            }
        });
        List<Row> out = new ArrayList<Row>();
        out.addAll(dirs);
        out.addAll(files);
        return out;
    }

    private Row folderRow(File folder) {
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
                + (r.date > 0 ? " | " + monthDay(r.date) : "");
        return r;
    }

    private int compareBy(int mode, String an, long ad, long as, String bn, long bd, long bs) {
        int base;
        if (mode == 0) {
            base = Long.compare(ad, bd);
        } else if (mode == 1) {
            base = Long.compare(as, bs);
        } else if (mode == 2) {
            base = an.compareToIgnoreCase(bn);
        } else {
            base = MediaFile.extension(an).compareToIgnoreCase(MediaFile.extension(bn));
            if (base == 0) {
                base = an.compareToIgnoreCase(bn);
            }
        }
        if (base == 0) {
            base = an.compareToIgnoreCase(bn);
        }
        return base;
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
                int base = compareBy(fileSort, a.getName(), a.lastModified(), 0,
                        b.getName(), b.lastModified(), 0);
                return fileDesc ? -base : base;
            }
        });
        Collections.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                int base = compareBy(fileSort, a.getName(), a.lastModified(), a.length(),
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
                int base = compareBy(fileSort, a.name, a.date, a.size, b.name, b.date, b.size);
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
                int base = compareBy(mode, a.name, a.date, a.size, b.name, b.date, b.size);
                return desc ? -base : base;
            }
        });
    }

    private String monthDay(long ms) {
        if (ms <= 0) {
            return "";
        }
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(ms);
        SimpleDateFormat format = new SimpleDateFormat(
                now.get(Calendar.YEAR) == then.get(Calendar.YEAR) ? "MMMM d" : "MMMM d, yyyy",
                Locale.US);
        return format.format(new Date(ms));
    }

    // ------------------------------------------------------------- drawing

    private void drawContent() {
        if (screen == SC_HOME) {
            drawHome();
            return;
        }
        if (screen == SC_ARCHIVE) {
            if (archiveLoading) {
                content.addView(emptyCard("Reading archive",
                        "The files inside this archive show up in a moment."));
            } else if (archiveError.length() > 0) {
                content.addView(emptyCard("Could not open this archive", archiveError));
            } else if (rows.isEmpty()) {
                if (query.length() > 0) {
                    content.addView(emptyCard("Nothing matches",
                            "No item here has \u201c" + query + "\u201d in its name."));
                } else {
                    content.addView(emptyCard("This folder is empty",
                            "Files inside this archive show up here."));
                }
            } else {
                paintList(rows, new TileMaker() {
                    @Override
                    public View make(Row row, int index, int cell) {
                        return listRow(row);
                    }
                });
            }
            return;
        }
        if (screen == SC_PHOTOS && album == null && query.length() == 0) {
            drawAlbums(false);
            return;
        }
        if (screen == SC_CATEGORY && category == CAT_VIDEOS && album == null
                && query.length() == 0) {
            drawAlbums(true);
            return;
        }
        if (screen == SC_PHOTOS) {
            if (rows.isEmpty()) {
                content.addView(emptyCard("No photos here", "Nothing on this phone matches that name."));
                return;
            }
            final int width = getResources().getDisplayMetrics().widthPixels;
            if (albumView == VIEW_LIST) {
                paintList(rows, new TileMaker() {
                    @Override
                    public View make(Row row, int index, int cell) {
                        return listRow(row);
                    }
                });
            } else if (albumView == VIEW_GRID) {
                final int cell = Math.max(Ui.dp(this, 60),
                        (width - Ui.dp(this, 32) - Ui.dp(this, 12)) / 3);
                paintGrid(rows, 3, 6, new TileMaker() {
                    @Override
                    public View make(Row row, int index, int ignored) {
                        return photoTile(row, cell);
                    }
                });
            } else {
                paintWaterfall(rows, 8, new WaterfallMaker() {
                    @Override
                    public View make(Row row, int index, int colWidth, int[] outHeight) {
                        return photoWaveTile(row, colWidth, outHeight);
                    }
                });
            }
            return;
        }

        // Category, folder, recents and apps screens.
        if (screen == SC_CATEGORY && category == CAT_DOCS) {
            addTop(tabStrip(DOC_TABS, docTab, 0));
        } else if (screen == SC_CATEGORY && category == CAT_ARCHIVES) {
            addTop(tabStrip(ARCHIVE_TABS, archTab, 1));
        } else if (screen == SC_CATEGORY && category == CAT_APKS) {
            addTop(tabStrip(APK_TABS, apkTab, 2));
        }
        int mode = screen == SC_RECENTS || screen == SC_APPS ? VIEW_LIST
                : screen == SC_FOLDER ? fileView : catView;
        if (rows.isEmpty()) {
            String title;
            String body;
            if (query.length() > 0) {
                title = "Nothing matches";
                body = "No item here has \u201c" + query + "\u201d in its name.";
            } else if (screen == SC_FOLDER) {
                title = "This folder is empty";
                body = "Files you put here show up in this list.";
            } else if (screen == SC_CATEGORY && category == CAT_APKS && apkTab == 1) {
                title = "Nothing installed";
                body = "No APK on this phone belongs to an app that is already installed.";
            } else if (screen == SC_APPS) {
                title = "No apps found";
                body = "Apps you can open from the home screen show up here.";
            } else {
                title = "Nothing here yet";
                body = "Files of this kind on this phone show up here.";
            }
            content.addView(emptyCard(title, body));
            return;
        }
        final int width = getResources().getDisplayMetrics().widthPixels;
        if (mode == VIEW_LIST) {
            paintList(rows, new TileMaker() {
                @Override
                public View make(Row row, int index, int cell) {
                    return listRow(row);
                }
            });
        } else if (mode == VIEW_GRID) {
            final int cell = Math.max(Ui.dp(this, 60),
                    (width - Ui.dp(this, 32) - Ui.dp(this, 20)) / 3);
            paintGrid(rows, 3, 10, new TileMaker() {
                @Override
                public View make(Row row, int index, int ignored) {
                    return gridTile(row, cell);
                }
            });
        } else {
            paintWaterfall(rows, 8, new WaterfallMaker() {
                @Override
                public View make(Row row, int index, int colWidth, int[] outHeight) {
                    return fileWaveTile(row, colWidth, outHeight);
                }
            });
        }
    }

    private void drawHome() {
        refreshEntries();
        content.removeAllViews();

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
        File cardRoot = AllFiles.cardRoot(this);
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
        LinearLayout storageRow = new LinearLayout(this);
        storageRow.setOrientation(LinearLayout.HORIZONTAL);
        storageRow.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 16));
        storageRow.addView(storageCard("All files", free, freeAll, total, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openFolderRoot(0);
            }
        }), cellParams(0, 2, 8));
        if (hasCard) {
            storageRow.addView(storageCard("SD card", cardFree, cardFreeAll, cardTotal,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            openFolderRoot(1);
                        }
                    }), cellParams(1, 2, 8));
        } else {
            View spacer = new View(this);
            storageRow.addView(spacer, cellParams(1, 2, 8));
        }
        content.addView(storageRow);

        // Counts for the category tiles.
        int photoCount = 0;
        int videoCount = 0;
        int audioCount = 0;
        int docCount = 0;
        int apkCount = 0;
        int archiveCount = 0;
        for (Entry e : entries) {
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

        addTileRow(categoryTile(MyFilesArt.IMAGE, 0xFF2E7DFF, "Photos", photoCount,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openPhotos();
                    }
                }), categoryTile(MyFilesArt.VIDEO, 0xFF7A58E8, "Videos", videoCount,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openCategory(CAT_VIDEOS);
                    }
                }), categoryTile(MyFilesArt.AUDIO, 0xFFFF8A2E, "Audio", audioCount,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openCategory(CAT_AUDIO);
                    }
                }));
        addTileRow(categoryTile(MyFilesArt.DOC, 0xFF2E9DFF, "Documents", docCount,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openCategory(CAT_DOCS);
                    }
                }), categoryTile(MyFilesArt.APK, 0xFF4CAF5F, "APKs", apkCount,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openCategory(CAT_APKS);
                    }
                }), categoryTile(MyFilesArt.ARCHIVE, 0xFFA9744F, "Archives", archiveCount,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openCategory(CAT_ARCHIVES);
                    }
                }));
        addTileRow(categoryTile(MyFilesArt.APPS, 0xFF4C6FFF, "Apps", appCount,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        screen = SC_APPS;
                        selecting = false;
                        selected.clear();
                        query = "";
                        searchOpen = false;
                        render();
                        scroll.scrollTo(0, 0);
                    }
                }), null, null);
    }

    private int buildAppCount() {
        PackageManager pm = getPackageManager();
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

    private LinearLayout.LayoutParams cellParams(int column, int columns, int gapDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (column > 0) {
            lp.leftMargin = Ui.dp(this, gapDp);
        }
        return lp;
    }

    private void addTileRow(View a, View b, View c) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 0, 0, Ui.dp(this, 8));
        int tileH = Ui.dp(this, 112);
        LinearLayout.LayoutParams p0 = cellParams(0, 3, 8);
        p0.height = tileH;
        row.addView(a, p0);
        LinearLayout.LayoutParams p1 = cellParams(1, 3, 8);
        p1.height = tileH;
        row.addView(b != null ? b : new View(this), p1);
        LinearLayout.LayoutParams p2 = cellParams(2, 3, 8);
        p2.height = tileH;
        row.addView(c != null ? c : new View(this), p2);
        content.addView(row);
    }

    private String usedSize(long bytes) {
        if (bytes <= 0) {
            return "0 GB";
        }
        double gb = bytes / 1000000000.0;
        if (gb >= 0.1) {
            return String.format(Locale.US, "%.1f GB", gb);
        }
        return MediaFile.size(bytes);
    }

    /** The storage size the phone advertises: 64, 128, 256 GB and so on. */
    private long nominalBytes(long totalBytes) {
        if (totalBytes <= 0) {
            return 0;
        }
        double gb = totalBytes / 1000000000.0;
        long cap = 8;
        while (cap < gb && cap < 4096) {
            cap *= 2;
        }
        if (cap < gb) {
            cap = ((long) Math.ceil(gb / 128.0)) * 128;
        }
        return (long) (cap * 1000000000.0);
    }

    private String totalSize(long bytes) {
        long nominal = nominalBytes(bytes);
        if (nominal <= 0) {
            return "0 GB";
        }
        return Math.round(nominal / 1000000000.0) + " GB";
    }

    /** The phone's real capacity: the advertised size unless the partition is almost full size (SD card). */
    private long effectiveTotal(long totalBytes, long nominal) {
        if (totalBytes > 0 && nominal > 0 && (nominal - totalBytes) <= 1000000000L) {
            return totalBytes;
        }
        return nominal;
    }

    private View storageCard(String name, long free, long freeAll, long total,
                             View.OnClickListener tap) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 18f));
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 16));
        card.setClickable(true);
        card.setOnClickListener(tap);
        card.setMinimumHeight(Ui.dp(this, 112));
        card.addView(serif(name, 14f, Ui.TEXT, true));
        long nominal = nominalBytes(total);
        long effective = effectiveTotal(total, nominal);
        long freeBytes = freeAll > 0 ? freeAll : free;
        long used = effective > freeBytes ? effective - freeBytes : 0;
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.BOTTOM);
        line.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        TextView big = serif(nominal > 0 ? usedSize(used) : "0 GB", 22f, Ui.TEXT, true);
        big.setSingleLine(true);
        line.addView(big);
        TextView of = Ui.label(this, nominal > 0 ? "  |  " + totalSize(total) : "", 12f,
                Ui.TEXT_DIM, false);
        of.setSingleLine(true);
        of.setPadding(0, 0, 0, Ui.dp(this, 3));
        line.addView(of);
        card.addView(line);
        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        int h = Ui.dp(this, 4);
        View fill = new View(this);
        fill.setBackground(Ui.solid(this, MyFilesArt.BLUE, 2f));
        View rest = new View(this);
        rest.setBackground(Ui.solid(this, Ui.withAlpha(Ui.STROKE, 1f), 2f));
        float ratio = effective > 0 ? (float) used / effective : 0f;
        track.addView(fill, new LinearLayout.LayoutParams(0, h, Math.max(0.02f, ratio)));
        track.addView(rest, new LinearLayout.LayoutParams(0, h, Math.max(0.02f, 1f - ratio)));
        card.addView(track, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));
        return card;
    }

    private View categoryTile(int kind, int color, String name, int count,
                              View.OnClickListener tap) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 20f));
        tile.setPadding(Ui.dp(this, 6), Ui.dp(this, 15), Ui.dp(this, 6), Ui.dp(this, 12));
        tile.setClickable(true);
        tile.setOnClickListener(tap);
        View icon = MyFilesArt.tile(this, kind, color, 40f);
        tile.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        TextView label = serif(name, 14f, Ui.TEXT, true);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, Ui.dp(this, 9), 0, 0);
        tile.addView(label);
        TextView number = Ui.label(this, String.valueOf(count), 11.5f, Ui.TEXT_DIM, false);
        number.setGravity(Gravity.CENTER);
        number.setPadding(0, Ui.dp(this, 2), 0, 0);
        tile.addView(number);
        return tile;
    }

    private void drawSources() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
        head.addView(serif("Sources", 17f, Ui.TEXT, true), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView arrow = MyFilesArt.mark(this,
                sourcesOpen ? MyFilesArt.CHEVRON_UP : MyFilesArt.CHEVRON_DOWN, Ui.TEXT_DIM, 18f);
        arrow.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        arrow.setContentDescription("Show or hide sources");
        arrow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sourcesOpen = !sourcesOpen;
                render();
            }
        });
        head.addView(arrow);
        content.addView(head);
        if (!sourcesOpen) {
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        box.addView(sourceRow(MyFilesArt.BLUETOOTH, 0xFF2E7DFF, "Bluetooth", 0));
        box.addView(sourceDivider());
        box.addView(sourceRow(MyFilesArt.DOWNLOAD, 0xFF2EBE6E, "Downloads", 1));
        box.addView(sourceDivider());
        box.addView(sourceRow(MyFilesArt.CHAT, 0xFFA64DFF, "Messenger", 2));
        content.addView(box);
    }

    private View sourceDivider() {
        View line = new View(this);
        line.setBackgroundColor(Ui.withAlpha(Ui.STROKE, 0.8f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = Ui.dp(this, 58);
        line.setLayoutParams(lp);
        return line;
    }

    private View sourceRow(int kind, int color, String name, final int which) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 12), Ui.dp(this, 11));
        View icon = MyFilesArt.tile(this, kind, color, 34f);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
        TextView label = serif(name, 15f, Ui.TEXT, false);
        label.setPadding(Ui.dp(this, 12), 0, 0, 0);
        row.addView(label, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView chevron = MyFilesArt.mark(this, MyFilesArt.CHEVRON, Ui.TEXT_DIM, 18f);
        row.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSource(which);
            }
        });
        return row;
    }

    private void openSource(int which) {
        String[] wanted;
        if (which == 0) {
            wanted = new String[]{"Bluetooth", "Download/Bluetooth"};
        } else if (which == 1) {
            wanted = new String[]{"Download", "Downloads"};
        } else {
            wanted = new String[]{"Messenger", "Download/Messenger",
                    "Android/media/com.facebook.orca", "Pictures/Messenger",
                    "Android/media/com.facebook.lite"};
        }
        if (!folderBrowser.openNamed(this, 0, wanted)) {
            Toast.makeText(this, "That folder is not in an allowed folder yet",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        volume = 0;
        dir = null;
        screen = SC_FOLDER;
        album = null;
        selecting = false;
        selected.clear();
        query = "";
        searchOpen = false;
        closeKeyboard();
        render();
        scroll.scrollTo(0, 0);
    }

    private void openFolderRoot(int whichVolume) {
        volume = whichVolume;
        dir = null;
        screen = SC_FOLDER;
        album = null;
        selecting = false;
        selected.clear();
        query = "";
        searchOpen = false;
        closeKeyboard();
        render();
        scroll.scrollTo(0, 0);
    }

    private void drawAlbums(final boolean video) {
        if (albums.isEmpty()) {
            content.addView(emptyCard(video ? "No videos yet" : "No photos yet",
                    video ? "Videos on this phone show up here as folders."
                            : "Pictures on this phone show up here as albums."));
            return;
        }
        final int width = getResources().getDisplayMetrics().widthPixels;
        final int mode = video ? catView : photoView;
        if (mode == VIEW_LIST) {
            for (final Album a : albums) {
                LinearLayout wrap = new LinearLayout(this);
                wrap.setOrientation(LinearLayout.VERTICAL);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(this, 2), Ui.dp(this, 9), Ui.dp(this, 4), Ui.dp(this, 9));
                FrameLayout thumb = new FrameLayout(this);
                thumb.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 10f));
                thumb.setClipToOutline(true);
                ImageView img = new ImageView(this);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb.addView(img, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                loadCover(img, a, 160);
                row.addView(thumb, new LinearLayout.LayoutParams(
                        Ui.dp(this, 52), Ui.dp(this, 52)));
                LinearLayout texts = new LinearLayout(this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(Ui.dp(this, 12), 0, 0, 0);
                TextView name = serif(albumName(a, video), 15.5f, Ui.TEXT, false);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(name);
                TextView count = Ui.label(this, a.count + (a.count == 1 ? " item" : " items"),
                        11.5f, Ui.TEXT_DIM, false);
                count.setPadding(0, Ui.dp(this, 2), 0, 0);
                texts.addView(count);
                row.addView(texts, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                ImageView chevron = MyFilesArt.mark(this, MyFilesArt.CHEVRON, Ui.HINT, 17f);
                row.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(this, 17), Ui.dp(this, 17)));
                row.setClickable(true);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openAlbumFrom(a, video);
                    }
                });
                wrap.addView(row);
                wrap.addView(rowDivider(Ui.dp(this, 66)));
                content.addView(wrap);
            }
            return;
        }
        if (mode == VIEW_WATERFALL) {
            final int gap = 8;
            int avail = width - Ui.dp(this, 32) - Ui.dp(this, gap);
            final int colW = Math.max(Ui.dp(this, 80), avail / 2);
            LinearLayout holder = new LinearLayout(this);
            holder.setOrientation(LinearLayout.HORIZONTAL);
            final LinearLayout[] cols = {new LinearLayout(this), new LinearLayout(this)};
            for (int i = 0; i < 2; i++) {
                cols[i].setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i == 1) {
                    lp.leftMargin = Ui.dp(this, gap);
                }
                holder.addView(cols[i], lp);
            }
            final int[] heights = {0, 0};
            for (final Album a : albums) {
                float ratio = 1f;
                if (a.cover != null && a.cover.width > 0 && a.cover.height > 0) {
                    ratio = (float) a.cover.height / a.cover.width;
                }
                ratio = Math.max(0.8f, Math.min(1.45f, ratio));
                int coverH = Math.round(colW * ratio);
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                FrameLayout cover = new FrameLayout(this);
                cover.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 16f));
                cover.setClipToOutline(true);
                ImageView img = new ImageView(this);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cover.addView(img, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                loadCover(img, a, colW);
                cell.addView(cover, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, coverH));
                TextView name = serif(albumName(a, video), 13.5f, Ui.TEXT, false);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setPadding(0, Ui.dp(this, 7), 0, 0);
                cell.addView(name);
                TextView count = Ui.label(this, String.valueOf(a.count), 11f, Ui.TEXT_DIM, false);
                count.setPadding(0, Ui.dp(this, 1), 0, 0);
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
                lp.bottomMargin = Ui.dp(this, 14);
                cols[which].addView(cell, lp);
                heights[which] += coverH + Ui.dp(this, 68);
            }
            content.addView(holder);
            return;
        }
        // Grid view: three album covers in a row.
        final int gap = Ui.dp(this, 10);
        final int cell = Math.max(Ui.dp(this, 60), (width - Ui.dp(this, 32) - gap * 2) / 3);
        int index = 0;
        while (index < albums.size()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(this, 16);
            for (int c = 0; c < 3; c++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) {
                    lp.leftMargin = gap;
                }
                if (index < albums.size()) {
                    final Album a = albums.get(index++);
                    LinearLayout cellBox = new LinearLayout(this);
                    cellBox.setOrientation(LinearLayout.VERTICAL);
                    FrameLayout cover = new FrameLayout(this);
                    cover.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 16f));
                    cover.setClipToOutline(true);
                    ImageView img = new ImageView(this);
                    img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    cover.addView(img, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
                    loadCover(img, a, cell);
                    cellBox.addView(cover, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, cell));
                    TextView name = serif(albumName(a, video), 13.5f, Ui.TEXT, false);
                    name.setSingleLine(true);
                    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    name.setPadding(0, Ui.dp(this, 7), 0, 0);
                    cellBox.addView(name);
                    TextView count = Ui.label(this, String.valueOf(a.count), 11f, Ui.TEXT_DIM,
                            false);
                    count.setPadding(0, Ui.dp(this, 1), 0, 0);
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
                    row.addView(new View(this), lp);
                }
            }
            content.addView(row, rlp);
        }
    }

    private void loadCover(final ImageView view, Album a, int px) {
        if (a.video) {
            if (a.coverEntry != null) {
                loadVideoThumbEntry(view, a.coverEntry, px);
            }
            return;
        }
        loadPhoto(view, a.cover, px);
    }

    private void loadVideoThumbEntry(final ImageView view, Entry e, int px) {
        MediaItem item = new MediaItem();
        item.uri = e.uri;
        item.path = e.path;
        item.name = e.name;
        item.title = MediaFile.title(e.name);
        item.mime = e.mime;
        item.video = true;
        final Object tag = item.key();
        view.setTag(tag);
        VideoThumbs.load(this, item, px, px, new VideoThumbs.Loaded() {
            @Override
            public void got(Bitmap bitmap) {
                if (bitmap != null && tag.equals(view.getTag())) {
                    view.setImageBitmap(bitmap);
                }
            }
        });
    }

    private void openAlbumFrom(Album a, boolean video) {
        if (video) {
            album = a.bucket;
            selecting = false;
            selected.clear();
            query = "";
            searchOpen = false;
            closeKeyboard();
            render();
            scroll.scrollTo(0, 0);
            return;
        }
        openAlbum(a.bucket);
    }

    private void loadPhoto(ImageView view, Photos.Photo photo, int px) {
        if (photo == null) {
            return;
        }
        final Object tag = Long.valueOf(photo.id);
        view.setTag(tag);
        Photos.load(this, photo, px, new Photos.Loaded() {
            @Override
            public void got(Bitmap bitmap) {
                if (bitmap != null && tag.equals(view.getTag())) {
                    view.setImageBitmap(bitmap);
                }
            }
        });
    }

    private void openAlbum(String bucket) {
        album = bucket;
        selecting = false;
        selected.clear();
        query = "";
        searchOpen = false;
        closeKeyboard();
        render();
        scroll.scrollTo(0, 0);
    }

    private View tabStrip(String[] names, final int current, final int which) {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), 0, Ui.dp(this, 8));
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            final boolean on = current == i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER_HORIZONTAL);
            tab.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
            TextView label = Ui.label(this, names[i], 15f, on ? Ui.TEXT : Ui.TEXT_DIM, on);
            label.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            tab.addView(label);
            View underline = new View(this);
            underline.setBackground(Ui.solid(this, Ui.TEXT, 1.5f));
            tab.addView(underline, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 2.5f)));
            underline.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            tab.setClickable(true);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (which == 0) {
                        docTab = index;
                    } else if (which == 1) {
                        archTab = index;
                    } else {
                        apkTab = index;
                    }
                    selecting = false;
                    selected.clear();
                    render();
                    scroll.scrollTo(0, 0);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 2);
            strip.addView(tab, lp);
        }
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.addView(strip);
        return scroller;
    }

    private View emptyCard(String title, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20));
        card.addView(serif(title, 16f, Ui.TEXT, true));
        TextView detail = Ui.label(this, body, 12f, Ui.TEXT_DIM, false);
        detail.setPadding(0, Ui.dp(this, 6), 0, 0);
        detail.setLineSpacing(Ui.dp(this, 2), 1f);
        card.addView(detail);
        return card;
    }

    // ------------------------------------------------------------ lazy lists

    private interface TileMaker {
        View make(Row row, int index, int cell);
    }

    private interface WaterfallMaker {
        View make(Row row, int index, int colWidth, int[] outHeight);
    }

    private void hookScroll(final Runnable more) {
        if (scroll == null) {
            return;
        }
        if (more != null) {
            scrollMore = more;
        }
        scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                if (y != oy) {
                    updateScrollPill();
                }
                View child = scroll.getChildAt(0);
                if (child == null || scrollMore == null) {
                    return;
                }
                if (child.getHeight() - (y + scroll.getHeight()) < Ui.dp(MyFilesActivity.this, 900)) {
                    scrollMore.run();
                }
            }
        });
    }

    private void paintList(final List<Row> items, final TileMaker maker) {
        if (listMode) {
            showList(items);
            return;
        }
        final int[] next = {0};
        final Runnable more = new Runnable() {
            @Override
            public void run() {
                int end = Math.min(items.size(), next[0] + 40);
                for (int i = next[0]; i < end; i++) {
                    content.addView(maker.make(items.get(i), i, 0));
                }
                next[0] = end;
            }
        };
        more.run();
        hookScroll(more);
    }

    /** Hands the rows to the ListView; the next 200 rows join near the end of the list. */
    private void showList(final List<Row> items) {
        listLimit = Math.min(items.size(), PAGE_SIZE);
        listAdapter = new FilesAdapter(items);
        listView.setAdapter(listAdapter);
        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int state) {
            }

            @Override
            public void onScroll(AbsListView view, int first, int visible, int total) {
                if (listAdapter != null && total > 0 && first + visible >= listAdapter.getCount() - 20
                        && listLimit < items.size()) {
                    listLimit = Math.min(items.size(), listLimit + PAGE_SIZE);
                    listAdapter.notifyDataSetChanged();
                }
            }
        });
        listView.setSelection(0);
    }

    /** Recycles list rows; a row keeps its views in a holder and its shape in a tag. */
    private final class FilesAdapter extends BaseAdapter {
        private final List<Row> items;

        FilesAdapter(List<Row> items) {
            this.items = items;
        }

        @Override
        public int getCount() {
            return Math.min(listLimit, items.size());
        }

        @Override
        public Row getItem(int position) {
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
            return items.get(position).type == ROW_HEADER ? 0 : 1;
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
            return listRow(items.get(position), convertView);
        }
    }

    private void paintGrid(final List<Row> items, final int cols, final int gapDp,
                           final TileMaker maker) {
        final int gap = Ui.dp(this, gapDp);
        final int[] next = {0};
        final Runnable more = new Runnable() {
            @Override
            public void run() {
                int end = Math.min(items.size(), next[0] + cols * 10);
                while (next[0] < end) {
                    LinearLayout row = new LinearLayout(MyFilesActivity.this);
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
                        View spacer = new View(MyFilesActivity.this);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
                        if (c > 0) {
                            lp.leftMargin = gap;
                        }
                        row.addView(spacer, lp);
                    }
                    content.addView(row, rlp);
                }
            }
        };
        more.run();
        hookScroll(more);
    }

    private void paintWaterfall(final List<Row> items, final int gapDp,
                                final WaterfallMaker maker) {
        final int gap = Ui.dp(this, gapDp);
        int width = getResources().getDisplayMetrics().widthPixels;
        final int colW = Math.max(Ui.dp(this, 80),
                (width - Ui.dp(this, 32) - gap) / 2);
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.HORIZONTAL);
        final LinearLayout[] cols = {new LinearLayout(this), new LinearLayout(this)};
        for (int i = 0; i < 2; i++) {
            cols[i].setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i == 1) {
                lp.leftMargin = gap;
            }
            holder.addView(cols[i], lp);
        }
        content.addView(holder, new LinearLayout.LayoutParams(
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

    private View rowDivider(int leftMargin) {
        View line = new View(this);
        line.setBackgroundColor(Ui.withAlpha(Ui.STROKE, 0.6f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = leftMargin;
        line.setLayoutParams(lp);
        return line;
    }

    private FrameLayout makeCheckBox(String key, boolean on) {
        FrameLayout box = new FrameLayout(this);
        paintCheckBox(box, on);
        if (key != null) {
            checkBoxes.put(key, box);
        }
        return box;
    }

    private void paintCheckBox(FrameLayout box, boolean on) {
        box.removeAllViews();
        if (on) {
            box.setBackground(Ui.solid(this, MyFilesArt.BLUE, 6f));
            ImageView tick = MyFilesArt.mark(this, MyFilesArt.CHECK, Color.WHITE, 15f);
            box.addView(tick, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER));
        } else {
            box.setBackground(Ui.rounded(this, 0x33000000, 0xFFC9D1DB, 6f));
        }
    }

    /** Shows or hides the check marks and repaints the selection bar without rebuilding the list. */
    private void refreshSelection() {
        for (Map.Entry<String, FrameLayout> entry : checkBoxes.entrySet()) {
            FrameLayout box = entry.getValue();
            box.setVisibility(selecting ? View.VISIBLE : View.GONE);
            paintCheckBox(box, selecting && selected.contains(entry.getKey()));
        }
        for (View chevron : rowChevrons) {
            chevron.setVisibility(selecting ? View.GONE : View.VISIBLE);
        }
        if (listMode && listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
        if (searchRow != null) {
            searchRow.setVisibility(searchOpen && !selecting ? View.VISIBLE : View.GONE);
        }
        if (fab != null) {
            fab.setVisibility(View.GONE);
        }
        buildHeader();
        drawDock();
    }

    private int folderGlyph(String name) {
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

    private Entry entryForRow(Row r) {
        if (r.entry != null) {
            return r.entry;
        }
        if (r.path != null && r.path.length() > 0) {
            ensureEntries();
            return byPath.get(r.path);
        }
        return null;
    }

    private void loadUriThumb(final ImageView view, final Uri uri, final int px) {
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
                        bmp = getContentResolver().loadThumbnail(uri,
                                new android.util.Size(px, px), null);
                    }
                } catch (Throwable ignored) {
                }
                final Bitmap out = bmp;
                if (out != null) {
                    runOnUiThread(new Runnable() {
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

    private FrameLayout thumbBox(final int px, final Row r, final Entry ent, final boolean video) {
        FrameLayout thumb = new FrameLayout(this);
        thumb.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 9f));
        thumb.setClipToOutline(true);
        ImageView img = new ImageView(this);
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

    private View rowIcon(Row r, int sizeDp) {
        FrameLayout box = new FrameLayout(this);
        int px = Ui.dp(this, sizeDp);
        if (r.type == ROW_FOLDER || (r.type == ROW_ARCH && r.folder)) {
            box.addView(MyFilesArt.folder(this, sizeDp, folderGlyph(r.name)),
                    new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
        } else if (r.type == ROW_VALBUM) {
            box.addView(thumbBox(px, null, r.entry, true),
                    new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
        } else if (r.type == ROW_APP && r.appIcon != null) {
            ImageView app = new ImageView(this);
            app.setImageDrawable(r.appIcon);
            app.setScaleType(ImageView.ScaleType.FIT_CENTER);
            box.addView(app, new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
        } else if (r.type == ROW_PHOTO && r.photo != null) {
            box.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 9f));
            box.setClipToOutline(true);
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            box.addView(img, new FrameLayout.LayoutParams(px, px));
            loadPhoto(img, r.photo, px);
        } else {
            Entry ent = entryForRow(r);
            boolean apk = r.name.toLowerCase(Locale.US).endsWith(".apk");
            ApkMeta meta = apk && ent != null ? apkFor(ent) : null;
            boolean video = (r.mime != null && r.mime.toLowerCase(Locale.US).startsWith("video/"))
                    || (ent != null && ent.mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO);
            if (meta != null && meta.icon != null) {
                ImageView app = new ImageView(this);
                app.setImageDrawable(meta.icon);
                app.setScaleType(ImageView.ScaleType.FIT_CENTER);
                box.addView(app, new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
            } else if (video) {
                box.addView(thumbBox(px, r, ent, true),
                        new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
            } else if (isImageName(r.name)) {
                box.addView(thumbBox(px, r, ent, false),
                        new FrameLayout.LayoutParams(px, px, Gravity.CENTER));
            } else if ((screen == SC_CATEGORY && category == CAT_DOCS) || isDocName(r.name)) {
                float side = sizeDp * 0.94f;
                box.addView(MyFilesArt.page(this, side), new FrameLayout.LayoutParams(
                        Ui.dp(this, side), Ui.dp(this, side), Gravity.CENTER));
            } else {
                View badge = MyFilesArt.badge(this, r.name, r.mime, sizeDp * 0.92f);
                box.addView(badge, new FrameLayout.LayoutParams(
                        Ui.dp(this, sizeDp * 0.92f), Ui.dp(this, sizeDp * 0.92f),
                        Gravity.CENTER));
            }
        }
        return box;
    }

    private void loadVideoThumb(final ImageView view, Row r, int px) {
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

    private void videoThumbsLoad(MediaItem item, int px, final ImageView view) {
        final Object tag = item.key();
        view.setTag(tag);
        VideoThumbs.load(this, item, px, px, new VideoThumbs.Loaded() {
            @Override
            public void got(Bitmap bitmap) {
                if (bitmap != null && tag.equals(view.getTag())) {
                    view.setImageBitmap(bitmap);
                }
            }
        });
    }

    private String subFor(Row r) {
        if (r.type == ROW_FOLDER || r.type == ROW_APP || r.type == ROW_VALBUM) {
            return r.sub;
        }
        if (r.type == ROW_ARCH && r.folder) {
            return r.date > 0 ? monthDay(r.date) : "";
        }
        if (r.type == ROW_ENTRY && screen == SC_CATEGORY && category == CAT_APKS) {
            ApkMeta meta = apkFor(r.entry);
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
        String date = monthDay(r.date);
        if (size.length() > 0 && date.length() > 0) {
            return size + " | " + date;
        }
        return size.length() > 0 ? size : date;
    }

    /** The views of one recycled list row. */
    private static final class RowHolder {
        FrameLayout iconBox;
        TextView name;
        TextView sub;
        FrameLayout check;
        ImageView chevron;
    }

    private View listRow(final Row r) {
        return listRow(r, null);
    }

    private View listRow(final Row r, View convertView) {
        if (r.type == ROW_HEADER) {
            TextView head = convertView instanceof TextView ? (TextView) convertView
                    : serif(r.name, 15.5f, Ui.TEXT, true);
            head.setText(r.name);
            head.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 4));
            head.setLayoutParams(new AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return head;
        }
        final int iconSize = r.type == ROW_APP ? 44 : 46;
        final boolean folderLike = r.type == ROW_FOLDER || r.type == ROW_VALBUM
                || (r.type == ROW_ARCH && r.folder);
        final boolean boldName = r.type == ROW_FOLDER || r.type == ROW_VALBUM
                || (r.type == ROW_ARCH && r.folder);
        final boolean canPick = pickerStage == PICK_NONE;
        final String shape = r.type + "/" + iconSize + "/" + folderLike + "/" + canPick;
        LinearLayout wrap;
        RowHolder holder;
        if (convertView instanceof LinearLayout && shape.equals(convertView.getTag())
                && ((LinearLayout) convertView).getChildCount() > 0) {
            wrap = (LinearLayout) convertView;
            LinearLayout oldRow = (LinearLayout) wrap.getChildAt(0);
            holder = (RowHolder) oldRow.getTag();
        } else {
            wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setLayoutParams(new AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout rowView = new LinearLayout(this);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setGravity(Gravity.CENTER_VERTICAL);
            rowView.setPadding(Ui.dp(this, 2), Ui.dp(this, 9), Ui.dp(this, 2), Ui.dp(this, 9));
            holder = new RowHolder();
            holder.iconBox = new FrameLayout(this);
            rowView.addView(holder.iconBox, new LinearLayout.LayoutParams(
                    Ui.dp(this, 48), Ui.dp(this, 48)));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
            holder.name = serif(r.name, boldName ? 16.5f : 15.5f, Ui.TEXT, boldName);
            holder.name.setMaxLines(2);
            holder.name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(holder.name);
            holder.sub = Ui.label(this, R.string.lbl_sym_blank, 12f, Ui.TEXT_DIM, false);
            holder.sub.setSingleLine(true);
            holder.sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            holder.sub.setPadding(0, Ui.dp(this, 2), 0, 0);
            texts.addView(holder.sub);
            rowView.addView(texts, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (canPick) {
                holder.check = makeCheckBox(null, false);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        Ui.dp(this, 22), Ui.dp(this, 22));
                clp.rightMargin = Ui.dp(this, 6);
                rowView.addView(holder.check, clp);
            }
            if (folderLike) {
                holder.chevron = MyFilesArt.mark(this, MyFilesArt.CHEVRON, Ui.TEXT_DIM, 18f);
                LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(
                        Ui.dp(this, 18), Ui.dp(this, 18));
                chlp.rightMargin = Ui.dp(this, 6);
                rowView.addView(holder.chevron, chlp);
            }
            rowView.setTag(holder);
            wrap.setTag(shape);
            wrap.addView(rowView);
            wrap.addView(rowDivider(Ui.dp(this, 64)));
        }
        LinearLayout rowView = (LinearLayout) wrap.getChildAt(0);
        // The icon view is built again on each bind; its thumbnail loader checks the tag,
        // so a picture that arrives late cannot land on another row.
        holder.iconBox.removeAllViews();
        holder.iconBox.addView(rowIcon(r, iconSize), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        holder.name.setText(r.name);
        holder.name.setTypeface(Typeface.create(Typeface.SERIF,
                boldName ? Typeface.BOLD : Typeface.NORMAL));
        holder.name.setTextSize(boldName ? 16.5f : 15.5f);
        holder.sub.setText(subFor(r));
        if (holder.check != null) {
            checkBoxes.put(r.key, holder.check);
            holder.check.setVisibility(selecting ? View.VISIBLE : View.GONE);
            paintCheckBox(holder.check, selecting && selected.contains(r.key));
        }
        if (holder.chevron != null) {
            holder.chevron.setVisibility(selecting && canPick ? View.GONE : View.VISIBLE);
            if (!listMode) {
                rowChevrons.add(holder.chevron);
            }
        }
        rowView.setClickable(true);
        rowView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onRowClick(r);
            }
        });
        rowView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onRowLong(r);
                return true;
            }
        });
        return wrap;
    }

    private View gridTile(final Row r, final int cell) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        FrameLayout visual = new FrameLayout(this);
        visual.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        visual.setClipToOutline(true);
        if (r.type == ROW_PHOTO && r.photo != null) {
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            visual.addView(img, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            loadPhoto(img, r.photo, cell);
        } else {
            View icon = rowIcon(r, r.type == ROW_FOLDER ? 52 : 46);
            visual.addView(icon, new FrameLayout.LayoutParams(
                    Ui.dp(this, 52), Ui.dp(this, 52), Gravity.CENTER));
        }
        View cb = makeCheckBox(r.key, selected.contains(r.key));
        cb.setVisibility(selecting ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Ui.dp(this, 22), Ui.dp(this, 22), Gravity.TOP | Gravity.END);
        clp.topMargin = Ui.dp(this, 6);
        clp.rightMargin = Ui.dp(this, 6);
        visual.addView(cb, clp);
        box.addView(visual, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, cell));
        TextView name = serif(r.name, 12.5f, Ui.TEXT, false);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0, Ui.dp(this, 6), 0, 0);
        box.addView(name);
        TextView sub = Ui.label(this, subFor(r), 10f, Ui.TEXT_DIM, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setPadding(0, Ui.dp(this, 1), 0, 0);
        box.addView(sub);
        box.setClickable(true);
        box.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onRowClick(r);
            }
        });
        box.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onRowLong(r);
                return true;
            }
        });
        return box;
    }

    private View photoTile(final Row r, final int cell) {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        frame.setClipToOutline(true);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(img, new FrameLayout.LayoutParams(cell, cell));
        frame.setMinimumHeight(cell);
        loadPhoto(img, r.photo, cell);
        int tag = tagIndex(r.key);
        if (tag >= 0) {
            View dot = new View(this);
            dot.setBackground(Ui.solid(this, TAG_COLORS[tag], 5f));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    Ui.dp(this, 10), Ui.dp(this, 10), Gravity.TOP | Gravity.START);
            dlp.leftMargin = Ui.dp(this, 6);
            dlp.topMargin = Ui.dp(this, 6);
            frame.addView(dot, dlp);
        }
        View cb = makeCheckBox(r.key, selected.contains(r.key));
        cb.setVisibility(selecting ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Ui.dp(this, 22), Ui.dp(this, 22), Gravity.BOTTOM | Gravity.END);
        clp.rightMargin = Ui.dp(this, 6);
        clp.bottomMargin = Ui.dp(this, 6);
        frame.addView(cb, clp);
        frame.setClickable(true);
        frame.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onRowClick(r);
            }
        });
        frame.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onRowLong(r);
                return true;
            }
        });
        frame.setLayoutParams(new LinearLayout.LayoutParams(cell, cell));
        return frame;
    }

    private void extTag(FrameLayout frame, String name) {
        String ext = MediaFile.extension(name == null ? "" : name).toUpperCase(Locale.US);
        if (ext.length() > 4) {
            ext = ext.substring(0, 4);
        }
        if (ext.length() == 0) {
            return;
        }
        TextView tag = new TextView(this);
        tag.setText(ext);
        tag.setTextColor(Color.WHITE);
        tag.setTextSize(9f);
        tag.setTypeface(Typeface.DEFAULT_BOLD);
        tag.setSingleLine(true);
        tag.setBackground(Ui.solid(this, MyFilesArt.BLUE, 4f));
        tag.setPadding(Ui.dp(this, 5), Ui.dp(this, 1), Ui.dp(this, 5), Ui.dp(this, 2));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        lp.topMargin = Ui.dp(this, 6);
        lp.rightMargin = Ui.dp(this, 6);
        frame.addView(tag, lp);
    }

    private View photoWaveTile(final Row r, final int colWidth, final int[] outHeight) {
        float ratio = 1f;
        if (r.photo != null && r.photo.width > 0 && r.photo.height > 0) {
            ratio = (float) r.photo.height / r.photo.width;
        }
        ratio = Math.max(0.75f, Math.min(1.6f, ratio));
        int height = Math.round(colWidth * ratio);
        outHeight[0] = height;
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        frame.setClipToOutline(true);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(img, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        loadPhoto(img, r.photo, colWidth);
        extTag(frame, r.name);
        int tag = tagIndex(r.key);
        if (tag >= 0) {
            View dot = new View(this);
            dot.setBackground(Ui.solid(this, TAG_COLORS[tag], 5f));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    Ui.dp(this, 10), Ui.dp(this, 10), Gravity.TOP | Gravity.START);
            dlp.leftMargin = Ui.dp(this, 6);
            dlp.topMargin = Ui.dp(this, 6);
            frame.addView(dot, dlp);
        }
        View cb = makeCheckBox(r.key, selected.contains(r.key));
        cb.setVisibility(selecting ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Ui.dp(this, 22), Ui.dp(this, 22), Gravity.BOTTOM | Gravity.END);
        clp.rightMargin = Ui.dp(this, 6);
        clp.bottomMargin = Ui.dp(this, 6);
        frame.addView(cb, clp);
        frame.setClickable(true);
        frame.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onRowClick(r);
            }
        });
        frame.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onRowLong(r);
                return true;
            }
        });
        frame.setLayoutParams(new LinearLayout.LayoutParams(colWidth, height));
        return frame;
    }

    private View fileWaveTile(final Row r, final int colWidth, final int[] outHeight) {
        int visual = Math.round(colWidth * 0.72f);
        outHeight[0] = visual + Ui.dp(this, 52);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        FrameLayout top = new FrameLayout(this);
        top.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        top.setClipToOutline(true);
        View icon = rowIcon(r, r.type == ROW_FOLDER ? 54 : 48);
        top.addView(icon, new FrameLayout.LayoutParams(
                Ui.dp(this, 54), Ui.dp(this, 54), Gravity.CENTER));
        if (isImageName(r.name) || r.type == ROW_PHOTO || r.type == ROW_VALBUM) {
            extTag(top, r.name);
        }
        View cb = makeCheckBox(r.key, selected.contains(r.key));
        cb.setVisibility(selecting ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Ui.dp(this, 22), Ui.dp(this, 22), Gravity.TOP | Gravity.END);
        clp.topMargin = Ui.dp(this, 6);
        clp.rightMargin = Ui.dp(this, 6);
        top.addView(cb, clp);
        box.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, visual));
        TextView name = serif(r.name, 12.5f, Ui.TEXT, false);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0, Ui.dp(this, 6), 0, 0);
        box.addView(name);
        TextView sub = Ui.label(this, subFor(r), 10f, Ui.TEXT_DIM, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setPadding(0, Ui.dp(this, 1), 0, 0);
        box.addView(sub);
        box.setClickable(true);
        box.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onRowClick(r);
            }
        });
        box.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                onRowLong(r);
                return true;
            }
        });
        return box;
    }

    private void drawDock() {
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
                        shareSelected();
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
                        moveSelected();
                    }
                },
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        deleteSelected();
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

    private void closeKeyboard() {
        if (searchField == null) {
            return;
        }
        InputMethodManager keyboard = (InputMethodManager) getSystemService(
                INPUT_METHOD_SERVICE);
        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(searchField.getWindowToken(), 0);
        }
    }

    private void openPhotos() {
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

    private void openCategory(int which) {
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

    private void cancelPicker() {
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

    private void goBack() {
        if (pickerStage == PICK_FOLDERS) {
            File base = pickerVolume == 1 ? AllFiles.cardRoot(this) : AllFiles.phoneRoot();
            if (pickerDir != null && base != null && !pickerDir.equals(base)
                    && isInside(pickerDir, base)) {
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
            closeArchive();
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
            if (folderBrowser.back()) {
                render();
                scroll.scrollTo(0, 0);
                return;
            }
            goHome();
            return;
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
        refreshSelection();
    }

    private void onRowClick(Row r) {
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
                openArchiveEntry(r);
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
                File source = archiveSource(r);
                if (source != null) {
                    openArchive(source, ext);
                    return;
                }
            }
            if (r.type == ROW_ENTRY && r.entry != null) {
                FileOpen.open(this, r.entry.uri, r.mime, r.name);
            } else if (r.type == ROW_FILE && r.file != null) {
                Uri uri = shareUri(r);
                if (uri == null) {
                    uri = Uri.fromFile(r.file);
                }
                FileOpen.open(this, uri, r.mime, r.name, r.file);
            }
        } catch (Throwable t) {
            Toast.makeText(this, "This file could not be opened", Toast.LENGTH_SHORT).show();
        }
    }

    private void onRowLong(Row r) {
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
        refreshSelection();
    }

    private void toggle(Row r) {
        if (!selected.remove(r.key)) {
            selected.add(r.key);
        }
        if (selected.isEmpty()) {
            cancelSelection();
            return;
        }
        refreshSelection();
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

    private void appSheet(final Row r) {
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

    private List<Row> selectedRows() {
        List<Row> out = new ArrayList<Row>();
        for (Row r : rows) {
            if (selected.contains(r.key)) {
                out.add(r);
            }
        }
        return out;
    }

    private void afterChange(int message) {
        selected.clear();
        selecting = false;
        entriesStale = true;
        photosStale = true;
        installedPkgs = null;
        if (message != 0) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
        render();
    }

    private Uri shareUri(Row r) {
        if (r.type == ROW_PHOTO && r.photo != null) {
            return r.photo.uri();
        }
        if (r.type == ROW_ENTRY && r.entry != null) {
            return r.entry.uri;
        }
        if (r.path != null && r.path.length() > 0) {
            return uriForPath(r.path);
        }
        return null;
    }

    private Uri uriForPath(String path) {
        Entry known = byPath.get(path);
        if (known != null) {
            return known.uri;
        }
        Cursor c = null;
        try {
            c = getContentResolver().query(FilesPane.filesUri(),
                    new String[]{MediaStore.Files.FileColumns._ID},
                    MediaStore.Files.FileColumns.DATA + "=?", new String[]{path}, null);
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                Uri uri = ContentUris.withAppendedId(FilesPane.filesUri(), id);
                Entry e = new Entry();
                e.path = path;
                e.uri = uri;
                byPath.put(path, e);
                return uri;
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return null;
    }

    private String mimeOf(Row r) {
        if (r.mime != null && r.mime.length() > 0) {
            return r.mime;
        }
        String guess = MediaFile.mime(r.name);
        return guess == null || guess.length() == 0 ? "*/*" : guess;
    }

    private File sourceFileFor(Row r) {
        if (r.type == ROW_FOLDER || r.type == ROW_FILE) {
            return r.file;
        }
        if (r.path != null && r.path.length() > 0) {
            return new File(r.path);
        }
        return null;
    }

    private void shareSelected() {
        List<Row> sel = selectedRows();
        ArrayList<Uri> uris = new ArrayList<Uri>();
        String mime = null;
        boolean same = true;
        for (Row r : sel) {
            if (r.type == ROW_FOLDER) {
                continue;
            }
            Uri uri = shareUri(r);
            if (uri == null) {
                continue;
            }
            uris.add(uri);
            String m = mimeOf(r);
            if (mime == null) {
                mime = m;
            } else if (!mime.equals(m)) {
                same = false;
            }
        }
        if (uris.isEmpty()) {
            Toast.makeText(this, "Nothing to share here", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            boolean many = uris.size() > 1;
            Intent send = new Intent(many ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
            send.setType(same && mime != null && mime.length() > 0 ? mime : "*/*");
            if (many) {
                send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            } else {
                send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            }
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Share"));
        } catch (Throwable t) {
            Toast.makeText(this, "No app here can share these files", Toast.LENGTH_SHORT).show();
        }
    }

    private void tagsSheet() {
        Menus.sheet(this, "Tags", TAG_NAMES, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                List<Row> sel = selectedRows();
                for (Row r : sel) {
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
        });
    }

    private int tagIndex(String key) {
        for (String tag : tags) {
            int cut = tag.lastIndexOf('|');
            if (cut > 0 && tag.substring(0, cut).equals(key)) {
                try {
                    int index = Integer.parseInt(tag.substring(cut + 1));
                    if (index >= 0 && index < TAG_COLORS.length) {
                        return index;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return -1;
    }

    private File transferStart() {
        if (dir != null && dir.isDirectory()) {
            return dir;
        }
        File root = AllFiles.phoneRoot();
        return root != null ? root : new File("/storage/emulated/0");
    }

    private void transferSelected(final boolean move) {
        beginSafTransfer(move);
    }

    private void doTransfer(final List<Row> sel, final File dest, final boolean move) {
        if (dest == null) {
            return;
        }
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                int done = 0;
                List<String> scanned = new ArrayList<String>();
                for (Row r : sel) {
                    if (r.type == ROW_APP) {
                        continue;
                    }
                    try {
                        File source = sourceFileFor(r);
                        File target = uniqueTarget(dest, r.name);
                        boolean ok = false;
                        if (source != null && source.exists()) {
                            ok = move ? FileOps.move(source, target) : FileOps.copy(source, target);
                        } else {
                            Uri uri = shareUri(r);
                            if (uri != null && copyUriToFile(uri, target)) {
                                ok = true;
                                if (move) {
                                    try {
                                        getContentResolver().delete(uri, null, null);
                                    } catch (Throwable ignored) {
                                    }
                                }
                            }
                        }
                        if (ok) {
                            done++;
                            scanned.add(target.getAbsolutePath());
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (!scanned.isEmpty()) {
                    try {
                        MediaScannerConnection.scanFile(MyFilesActivity.this,
                                scanned.toArray(new String[0]), null, null);
                    } catch (Throwable ignored) {
                    }
                }
                final int count = done;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        selected.clear();
                        selecting = false;
                        entriesStale = true;
                        photosStale = true;
                        installedPkgs = null;
                        if (count > 0) {
                            Toast.makeText(MyFilesActivity.this,
                                    (move ? "Moved " : "Copied ") + count
                                            + (count == 1 ? " item" : " items"),
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(MyFilesActivity.this,
                                    "Nothing could be " + (move ? "moved" : "copied")
                                            + ". Turn on all files access for other folders.",
                                    Toast.LENGTH_LONG).show();
                        }
                        render();
                    }
                });
            }
        }, "em-myfiles-transfer").start();
    }

    private File uniqueTarget(File dir, String name) {
        String safe = MediaFiles.sanitise(name);
        if (safe.length() == 0) {
            safe = "file";
        }
        File target = new File(dir, safe);
        if (!target.exists()) {
            return target;
        }
        int dot = safe.lastIndexOf('.');
        String stem = dot > 0 ? safe.substring(0, dot) : safe;
        String ext = dot > 0 ? safe.substring(dot) : "";
        int n = 1;
        while (target.exists() && n < 500) {
            target = new File(dir, stem + " (" + n + ")" + ext);
            n++;
        }
        return target;
    }

    private boolean copyUriToFile(Uri uri, File target) {
        InputStream in = null;
        OutputStream out = null;
        try {
            File parent = target.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return false;
            }
            in = getContentResolver().openInputStream(uri);
            if (in == null) {
                return false;
            }
            out = new FileOutputStream(target);
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            out.flush();
            return target.length() > 0;
        } catch (Throwable t) {
            return false;
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable ignored) {
            }
            try {
                if (out != null) {
                    out.close();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void deleteSelected() {
        final List<Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        Menus.confirm(this, "Delete " + sel.size() + (sel.size() == 1 ? " item?" : " items?"),
                "They are removed from the phone, not just from this list.", "Delete",
                new Runnable() {
                    @Override
                    public void run() {
                        int done = 0;
                        for (Row r : sel) {
                            try {
                                if (r.type == ROW_FOLDER || r.type == ROW_FILE) {
                                    if (r.file != null && FileOps.delete(r.file)) {
                                        done++;
                                    }
                                } else if (r.type == ROW_PHOTO && r.photo != null) {
                                    if (getContentResolver().delete(r.photo.uri(), null, null) > 0) {
                                        done++;
                                    }
                                } else if (r.type == ROW_ENTRY && r.entry != null) {
                                    if (getContentResolver().delete(r.entry.uri, null, null) > 0) {
                                        done++;
                                    }
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                        int failed = sel.size() - done;
                        selected.clear();
                        selecting = false;
                        entriesStale = true;
                        photosStale = true;
                        installedPkgs = null;
                        if (failed > 0) {
                            Toast.makeText(MyFilesActivity.this,
                                    "Deleted " + done + ", Android refused " + failed,
                                    Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(MyFilesActivity.this,
                                    "Deleted " + done + (done == 1 ? " item" : " items"),
                                    Toast.LENGTH_SHORT).show();
                        }
                        render();
                    }
                });
    }

    private void copySelected() {
        beginSafTransfer(false);
    }

    private void moveSelected() {
        beginSafTransfer(true);
    }

    /** Asks Android's folder picker for the destination; the copy runs on the result. */
    private void beginSafTransfer(boolean move) {
        List<Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        safClip = new ArrayList<Row>(sel);
        safMove = move;
        AllFiles.ask(this);
    }

    private void doTransferToTree(final List<Row> sel, final Uri tree, final boolean move) {
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                int done = 0;
                for (Row r : sel) {
                    if (r.type == ROW_APP) {
                        continue;
                    }
                    try {
                        String name = r.name == null ? "file" : r.name;
                        String unique = AllFiles.uniqueName(MyFilesActivity.this, tree, "", name);
                        boolean ok = false;
                        File source = sourceFileFor(r);
                        if (source != null && source.exists()) {
                            java.io.InputStream in = null;
                            try {
                                in = new java.io.FileInputStream(source);
                                ok = AllFiles.writeFile(MyFilesActivity.this, tree, "",
                                        MediaFile.mime(name), unique, in) != null;
                            } finally {
                                if (in != null) {
                                    try {
                                        in.close();
                                    } catch (Throwable ignored) {
                                    }
                                }
                            }
                            if (ok && move) {
                                ok = FileOps.delete(source);
                            }
                        } else {
                            Uri uri = shareUri(r);
                            if (uri != null) {
                                java.io.InputStream in = null;
                                try {
                                    in = getContentResolver().openInputStream(uri);
                                    ok = in != null && AllFiles.writeFile(MyFilesActivity.this, tree,
                                            "", MediaFile.mime(name), unique, in) != null;
                                } finally {
                                    if (in != null) {
                                        try {
                                            in.close();
                                        } catch (Throwable ignored) {
                                        }
                                    }
                                }
                                if (ok && move) {
                                    try {
                                        getContentResolver().delete(uri, null, null);
                                    } catch (Throwable ignored) {
                                    }
                                }
                            }
                        }
                        if (ok) {
                            done++;
                        }
                    } catch (Throwable ignored) {
                    }
                }
                final int finished = done;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        entriesStale = true;
                        photosStale = true;
                        Toast.makeText(MyFilesActivity.this, (move ? "Moved " : "Copied ")
                                + finished + (finished == 1 ? " item" : " items") + " to "
                                + AllFiles.displayPath(MyFilesActivity.this, tree, ""),
                                Toast.LENGTH_LONG).show();
                        render();
                    }
                });
            }
        }).start();
    }

    private File pickerRoot(int vol) {
        return vol == 1 ? AllFiles.cardRoot(this) : AllFiles.phoneRoot();
    }

    private void buildPickerRows() {
        rows = new ArrayList<Row>();
        if (pickerDir == null || !pickerDir.isDirectory()) {
            return;
        }
        List<File> dirs = new ArrayList<File>();
        File[] kids = null;
        try {
            kids = pickerDir.listFiles();
        } catch (Throwable ignored) {
        }
        if (kids != null) {
            for (File kid : kids) {
                if (kid != null && !kid.getName().startsWith(".") && kid.isDirectory()) {
                    dirs.add(kid);
                }
            }
        }
        Collections.sort(dirs, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File folder : dirs) {
            rows.add(folderRow(folder));
        }
    }

    private void drawPicker() {
        if (pickerStage == PICK_DEVICE) {
            content.addView(pickerTop("Cancel", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cancelPicker();
                }
            }, "Select device", null, null));
            long total = 0;
            long free = 0;
            try {
                StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
                total = stat.getTotalBytes();
                free = stat.getAvailableBytes();
            } catch (Throwable ignored) {
            }
            content.addView(deviceRow(0, "All files", MyFilesArt.PHONE, MyFilesArt.BLUE,
                    freeLine(free, total)));
            File cardRoot = AllFiles.cardRoot(this);
            if (cardRoot != null) {
                long cTotal = 0;
                long cFree = 0;
                try {
                    StatFs stat = new StatFs(cardRoot.getAbsolutePath());
                    cTotal = stat.getTotalBytes();
                    cFree = stat.getAvailableBytes();
                } catch (Throwable ignored) {
                }
                if (cTotal > 0) {
                    content.addView(deviceRow(1, "SD card", MyFilesArt.SD, 0xFF8E98A6,
                            freeLine(cFree, cTotal)));
                }
            }
            return;
        }
        content.addView(pickerTop("Back", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goBack();
            }
        }, pickerTitle(), "Create", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                newFolder();
            }
        }));
        content.addView(pickerCrumbBar());
        if (rows.isEmpty()) {
            content.addView(emptyCard("This folder is empty",
                    "Choose another folder or paste here."));
        } else {
            paintList(rows, new TileMaker() {
                @Override
                public View make(Row row, int index, int cell) {
                    return listRow(row);
                }
            });
        }
    }

    private String pickerTitle() {
        File base = pickerRoot(pickerVolume);
        if (pickerDir == null || (base != null && pickerDir.equals(base))) {
            return pickerVolume == 1 ? "SD card" : "All files";
        }
        return pickerDir.getName();
    }

    private String freeLine(long free, long total) {
        if (total <= 0) {
            return "No storage found";
        }
        return usedSize(free) + " free of " + totalSize(total);
    }

    private View pickerTop(String left, View.OnClickListener leftClick,
                           String title, String right, View.OnClickListener rightClick) {
        FrameLayout bar = new FrameLayout(this);
        bar.setPadding(Ui.dp(this, 2), Ui.dp(this, 8), Ui.dp(this, 2), Ui.dp(this, 8));
        if (left != null) {
            TextView l = serif(left, 16f, MyFilesArt.BLUE, true);
            l.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            l.setOnClickListener(leftClick);
            bar.addView(l, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.START | Gravity.CENTER_VERTICAL));
        }
        TextView t = serif(title, 19f, Ui.TEXT, true);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        bar.addView(t, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        if (right != null) {
            TextView r = serif(right, 16f, MyFilesArt.BLUE, true);
            r.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            r.setOnClickListener(rightClick);
            bar.addView(r, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.END | Gravity.CENTER_VERTICAL));
        }
        return bar;
    }

    private View deviceRow(final int which, String name, int glyph, int tileColor, String sub) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14));
        FrameLayout box = new FrameLayout(this);
        box.setBackground(Ui.solid(this, tileColor, 10f));
        ImageView mark = MyFilesArt.mark(this, glyph, Color.WHITE, 22f);
        box.addView(mark, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22),
                Gravity.CENTER));
        row.addView(box, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 6), 0);
        texts.addView(serif(name, 17f, Ui.TEXT, true));
        TextView subView = Ui.label(this, sub, 12f, Ui.TEXT_DIM, false);
        subView.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(subView);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView chevron = MyFilesArt.mark(this, MyFilesArt.CHEVRON, Ui.TEXT_DIM, 18f);
        row.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                File root = pickerRoot(which);
                if (root == null || !root.isDirectory()) {
                    Toast.makeText(MyFilesActivity.this, "That storage is not on this phone",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                pickerVolume = which;
                pickerDir = root;
                pickerStage = PICK_FOLDERS;
                render();
                scroll.scrollTo(0, 0);
            }
        });
        wrap.addView(row);
        wrap.addView(rowDivider(Ui.dp(this, 56)));
        return wrap;
    }

    private void drawPickerDock() {
        dock.removeAllViews();
        dock.setVisibility(View.VISIBLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 16));
        TextView paste = serif(pickerExtract ? "Use this folder"
                : (pickerMove ? "Move to here" : "Paste to here"), 16.5f, Color.WHITE, true);
        paste.setGravity(Gravity.CENTER);
        paste.setBackground(Ui.rounded(this, MyFilesArt.BLUE, MyFilesArt.BLUE, 26f));
        paste.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (pickerExtract) {
                    askExtractTree();
                } else {
                    pasteClipboard();
                }
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52));
        lp.leftMargin = Ui.dp(this, 44);
        lp.rightMargin = Ui.dp(this, 44);
        box.addView(paste, lp);
        dock.addView(box);
    }

    private void pasteClipboard() {
        if (clip.isEmpty() || pickerDir == null) {
            cancelPicker();
            return;
        }
        final List<Row> items = new ArrayList<Row>(clip);
        final boolean move = pickerMove;
        final File dest = pickerDir;
        pickerStage = PICK_NONE;
        pickerMove = false;
        clip = new ArrayList<Row>();
        selected.clear();
        selecting = false;
        render();
        doTransfer(items, dest, move);
    }

    private void moreSheet() {
        Menus.sheet(this, selected.size() + " selected", MORE_ITEMS, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    transferSelected(false);
                } else if (which == 1) {
                    detailsSelected();
                } else if (which == 2) {
                    compressSelected();
                } else if (which == 3) {
                    renameSelected();
                } else if (which == 4) {
                    lockSelected();
                } else if (which == 5) {
                    openWithSelected();
                } else if (which == 6) {
                    shortcutSelected();
                }
            }
        });
    }

    private void detailsSelected() {
        List<Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        if (sel.size() == 1) {
            showDetails(sel.get(0));
            return;
        }
        long total = 0;
        for (Row r : sel) {
            total += Math.max(0, r.size);
        }
        Menus.message(this, sel.size() + " items selected",
                "Total size: " + MediaFile.size(total));
    }

    private void showDetails(Row r) {
        if (r.type == ROW_PHOTO && r.photo != null) {
            Photos.details(this, r.photo);
            return;
        }
        StringBuilder body = new StringBuilder();
        body.append("Name  ").append(r.name).append('\n');
        if (r.size > 0) {
            body.append("Size  ").append(MediaFile.size(r.size)).append('\n');
        }
        if (r.date > 0) {
            body.append("Date  ").append(new SimpleDateFormat("d MMM yyyy, HH:mm",
                    Locale.getDefault()).format(new Date(r.date))).append('\n');
        }
        if (r.type == ROW_FOLDER) {
            body.append("Kind  Folder\n");
        } else {
            String mime = mimeOf(r);
            body.append("Type  ").append(mime).append('\n');
            String ext = MediaFile.extension(r.name).toUpperCase(Locale.US);
            body.append("Format  ").append(ext.length() == 0 ? "none" : ext).append('\n');
        }
        if (r.path != null && r.path.length() > 0) {
            body.append("Path  ").append(r.path).append('\n');
        }
        if (r.pkg != null && r.pkg.length() > 0) {
            body.append("Package  ").append(r.pkg).append('\n');
        }
        Menus.message(this, r.name, body.toString().trim());
    }

    private void compressSelected() {
        final List<Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        final String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(new Date());
        final File outDir = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "EverythingMoe");
        final File target = new File(outDir, "Compressed_" + stamp + ".zip");
        Toast.makeText(this, "Compressing " + sel.size()
                + (sel.size() == 1 ? " item" : " items") + "\u2026", Toast.LENGTH_SHORT).show();
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String error = "";
                File tempDir = new File(getCacheDir(), "zip_" + stamp);
                List<File> temps = new ArrayList<File>();
                try {
                    List<File> sources = new ArrayList<File>();
                    int n = 1;
                    for (Row r : sel) {
                        if (r.type == ROW_APP) {
                            continue;
                        }
                        File source = sourceFileFor(r);
                        if (source != null && source.exists()) {
                            sources.add(source);
                            continue;
                        }
                        Uri uri = shareUri(r);
                        if (uri == null) {
                            continue;
                        }
                        if (!tempDir.exists() && !tempDir.mkdirs()) {
                            break;
                        }
                        File tmp = new File(tempDir, n++ + "_" + MediaFiles.sanitise(r.name));
                        if (copyUriToFile(uri, tmp)) {
                            sources.add(tmp);
                            temps.add(tmp);
                        }
                    }
                    if (sources.isEmpty()) {
                        error = "No files could be read";
                    } else {
                        if (!outDir.exists()) {
                            outDir.mkdirs();
                        }
                        Archives.zip(sources, target);
                        ok = true;
                    }
                } catch (Throwable e) {
                    error = e.getMessage() == null ? "Compress failed" : e.getMessage();
                }
                for (File t : temps) {
                    t.delete();
                }
                tempDir.delete();
                final boolean done = ok;
                final String reason = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (done) {
                            try {
                                MediaScannerConnection.scanFile(MyFilesActivity.this,
                                        new String[]{target.getAbsolutePath()}, null, null);
                            } catch (Throwable ignored) {
                            }
                            Toast.makeText(MyFilesActivity.this,
                                    "Saved Download/EverythingMoe/" + target.getName(),
                                    Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(MyFilesActivity.this,
                                    "Could not compress: " + reason, Toast.LENGTH_LONG).show();
                        }
                        entriesStale = true;
                        render();
                    }
                });
            }
        }, "em-myfiles-zip").start();
    }

    private void renameSelected() {
        List<Row> sel = selectedRows();
        if (sel.size() != 1) {
            Toast.makeText(this, "Pick one item to rename", Toast.LENGTH_SHORT).show();
            return;
        }
        final Row r = sel.get(0);
        if (r.type == ROW_APP) {
            Toast.makeText(this, "Apps cannot be renamed here", Toast.LENGTH_SHORT).show();
            return;
        }
        String base = r.name;
        int dot = base.lastIndexOf('.');
        final String ext = dot > 0 ? base.substring(dot) : "";
        String stem = dot > 0 ? base.substring(0, dot) : base;
        Menus.prompt(this, "Rename", "New name", stem, "Rename", new Menus.Text() {
            @Override
            public void done(String value) {
                String clean = value == null ? "" : value.trim();
                if (clean.length() == 0) {
                    return;
                }
                String full = MediaFile.extension(clean).length() == 0 ? clean + ext : clean;
                boolean ok = false;
                try {
                    if (r.type == ROW_PHOTO && r.photo != null) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.Images.Media.DISPLAY_NAME, full);
                        ok = getContentResolver().update(r.photo.uri(), values, null, null) > 0;
                    } else if (r.type == ROW_ENTRY && r.entry != null) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.Files.FileColumns.DISPLAY_NAME, full);
                        ok = getContentResolver().update(r.entry.uri, values, null, null) > 0;
                    } else if (r.file != null) {
                        File to = new File(r.file.getParentFile(), MediaFiles.sanitise(full));
                        if (!to.exists()) {
                            ok = r.file.renameTo(to);
                            if (ok && r.type == ROW_FILE) {
                                MediaScannerConnection.scanFile(MyFilesActivity.this,
                                        new String[]{r.file.getAbsolutePath(),
                                                to.getAbsolutePath()}, null, null);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                    ok = false;
                }
                if (ok) {
                    afterChange(0);
                } else {
                    Toast.makeText(MyFilesActivity.this,
                            "Could not rename it. Pick another name or turn on all files access.",
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void lockSelected() {
        List<Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        for (Row r : sel) {
            locked.add(r.key);
        }
        saveLocked();
        selected.clear();
        selecting = false;
        entriesStale = true;
        photosStale = true;
        render();
        Toast.makeText(this, "Locked. Find it in \u22ee \u203a Locked files.",
                Toast.LENGTH_LONG).show();
    }

    private void openWithSelected() {
        List<Row> sel = selectedRows();
        if (sel.size() != 1) {
            Toast.makeText(this, "Pick one file to open", Toast.LENGTH_SHORT).show();
            return;
        }
        Row r = sel.get(0);
        if (r.type == ROW_FOLDER) {
            Toast.makeText(this, "Folders cannot be opened in another app",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (r.type == ROW_APP) {
            appSheet(r);
            return;
        }
        Uri uri = shareUri(r);
        if (uri == null) {
            Toast.makeText(this, "This file cannot be opened in another app",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, mimeOf(r));
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(view, "Open with"));
        } catch (Throwable t) {
            Toast.makeText(this, "No app on this phone opens this file",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void shortcutSelected() {
        List<Row> sel = selectedRows();
        if (sel.size() != 1) {
            Toast.makeText(this, "Pick one item for the shortcut", Toast.LENGTH_SHORT).show();
            return;
        }
        final Row r = sel.get(0);
        if (Build.VERSION.SDK_INT < 26) {
            Toast.makeText(this, "Shortcuts need Android 8 or newer", Toast.LENGTH_SHORT).show();
            return;
        }
        if (r.type == ROW_APP || r.type == ROW_FOLDER) {
            Toast.makeText(this, "Pick a file for the shortcut", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = shareUri(r);
        if (uri == null) {
            Toast.makeText(this, "This item cannot be pinned", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            ShortcutManager manager = getSystemService(ShortcutManager.class);
            if (manager == null || !manager.isRequestPinShortcutSupported()) {
                Toast.makeText(this, "This phone does not support pinned shortcuts",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            Intent launch = new Intent(this, MyFilesActivity.class);
            launch.setAction(Intent.ACTION_MAIN);
            launch.putExtra("shortcutUri", uri.toString());
            launch.putExtra("shortcutMime", mimeOf(r));
            launch.putExtra("shortcutName", r.name);
            Bitmap image = null;
            if (r.type == ROW_PHOTO && r.photo != null) {
                image = Photos.decode(this, r.photo.uri(), 128);
            }
            Icon icon = image != null ? Icon.createWithBitmap(image)
                    : Icon.createWithResource(this, R.mipmap.ic_launcher);
            String label = r.name.length() > 24 ? r.name.substring(0, 24) : r.name;
            ShortcutInfo info = new ShortcutInfo.Builder(this,
                    "mf_" + Math.abs(r.key.hashCode()))
                    .setShortLabel(label)
                    .setIcon(icon)
                    .setIntent(launch)
                    .build();
            PendingIntent pin = PendingIntent.getActivity(this, 0, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            manager.requestPinShortcut(info, pin.getIntentSender());
            Toast.makeText(this, "Shortcut requested", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Could not create the shortcut", Toast.LENGTH_SHORT).show();
        }
    }

    private void lockedSheet() {
        if (locked.isEmpty()) {
            Menus.message(this, "Locked files",
                    "No locked files. Long-press items, open More and pick Lock to hide "
                            + "them here.");
            return;
        }
        ensureEntries();
        final List<String> keys = new ArrayList<String>(locked);
        String[] names = new String[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            names[i] = lockedName(keys.get(i));
        }
        Menus.sheet(this, "Locked files", names, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                final String key = keys.get(which);
                Menus.confirm(MyFilesActivity.this, "Unlock " + lockedName(key) + "?",
                        "It shows up in the lists again.", "Unlock", new Runnable() {
                            @Override
                            public void run() {
                                locked.remove(key);
                                saveLocked();
                                selected.clear();
                                selecting = false;
                                render();
                            }
                        });
            }
        });
    }

    private String lockedName(String key) {
        if (key.startsWith("f:")) {
            File f = new File(key.substring(2));
            return f.getName();
        }
        if (key.startsWith("p:")) {
            ensurePhotos();
            for (Photos.Photo p : photos) {
                if (("p:" + p.id).equals(key)) {
                    return p.name;
                }
            }
            return "Photo";
        }
        if (key.startsWith("e:")) {
            ensureEntries();
            for (Entry e : entries) {
                if (("e:" + e.id).equals(key)) {
                    return e.name;
                }
            }
            return "File";
        }
        return key;
    }

    // -------------------------------------------------------------- sheets

    private void dismissPopups() {
        PopupWindow sub = popupSub;
        PopupWindow main = popupMain;
        popupSub = null;
        popupMain = null;
        if (sub != null) {
            try {
                sub.dismiss();
            } catch (Throwable ignored) {
            }
        }
        if (main != null) {
            try {
                main.dismiss();
            } catch (Throwable ignored) {
            }
        }
    }

    /** Closes only the sort card, so the 3-dot menu stays on screen. */
    private void dismissSub() {
        PopupWindow sub = popupSub;
        popupSub = null;
        if (sub != null) {
            try {
                sub.dismiss();
            } catch (Throwable ignored) {
            }
        }
    }

    private LinearLayout buildPopup(final List<Pop> items, int widthDp, final View[] sectionHolder) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 16f));
        card.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        int width = Ui.dp(this, widthDp);
        for (final Pop p : items) {
            if (p.type == POP_LINE) {
                View line = new View(this);
                line.setBackgroundColor(Ui.light ? Ui.STROKE : 0xFF333333);
                card.addView(line, new LinearLayout.LayoutParams(width, 1));
                continue;
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int padL = p.type == POP_SECTION || widthDp >= 200 ? 17 : 13;
            int padR = p.type == POP_SECTION || widthDp >= 200 ? 15 : 10;
            row.setPadding(Ui.dp(this, padL), Ui.dp(this, 12), Ui.dp(this, padR), Ui.dp(this, 12));
            if (p.type == POP_COLOR) {
                View dot = new View(this);
                dot.setBackground(Ui.solid(this, p.color, 7f));
                row.addView(dot, new LinearLayout.LayoutParams(Ui.dp(this, 14), Ui.dp(this, 14)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = Ui.dp(this, 12);
                row.addView(serif(p.label, 16f, p.selected ? MyFilesArt.BLUE : Ui.TEXT,
                        p.selected), lp);
            } else if (p.type == POP_SECTION) {
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(serif(p.label, 17f, Ui.TEXT, true));
                if (p.sub.length() > 0) {
                    TextView s = Ui.label(this, p.sub, 12f, Ui.TEXT_DIM, false);
                    s.setPadding(0, Ui.dp(this, 2), 0, 0);
                    col.addView(s);
                }
                row.addView(col, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (!p.plain) {
                    row.addView(MyFilesArt.mark(this, MyFilesArt.UPDOWN, MyFilesArt.BLUE, 18f),
                            new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
                }
            } else {
                boolean on = p.selected;
                int labelColor = p.disabled ? Ui.HINT : (on ? MyFilesArt.BLUE : Ui.TEXT);
                row.addView(serif(p.label, 16f, labelColor, on && !p.disabled),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (p.arrow != 0) {
                    ImageView arrowView = MyFilesArt.mark(this,
                            p.arrow == 1 ? MyFilesArt.ARROW_DOWN : MyFilesArt.ARROW_UP,
                            p.disabled && p.arrowRun == null ? Ui.HINT : MyFilesArt.BLUE, 18f);
                    if (p.arrowRun != null) {
                        arrowView.setPadding(Ui.dp(this, 8), Ui.dp(this, 8),
                                Ui.dp(this, 8), Ui.dp(this, 8));
                        arrowView.setClickable(true);
                        arrowView.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                p.arrowRun.run();
                            }
                        });
                        row.addView(arrowView, new LinearLayout.LayoutParams(
                                Ui.dp(this, 34), Ui.dp(this, 34)));
                    } else {
                        row.addView(arrowView, new LinearLayout.LayoutParams(
                                Ui.dp(this, 18), Ui.dp(this, 18)));
                    }
                } else if (on) {
                    row.addView(MyFilesArt.mark(this, MyFilesArt.CHECK, MyFilesArt.BLUE, 18f),
                            new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
                }
            }
            if (p.disabled || (p.plain && p.run == null)) {
                card.addView(row, new LinearLayout.LayoutParams(width,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                continue;
            }
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (p.run != null) {
                        p.run.run();
                    } else {
                        dismissPopups();
                    }
                }
            });
            if (p.type == POP_SECTION && "Sort".equals(p.label) && sectionHolder != null) {
                sectionHolder[0] = row;
            }
            card.addView(row, new LinearLayout.LayoutParams(width,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return card;
    }

    private void measurePopup(LinearLayout card, int w) {
        try {
            card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        } catch (Throwable ignored) {
        }
    }

    private PopupWindow showPopupAtPoint(LinearLayout card, int widthDp, int x, int y) {
        int w = Ui.dp(this, widthDp);
        final PopupWindow win = new PopupWindow(card, w, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        win.setElevation(Ui.dp(this, 8));
        win.setOutsideTouchable(true);
        win.setFocusable(true);
        measurePopup(card, w);
        int h = Math.max(Ui.dp(this, 40), card.getMeasuredHeight());
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        x = Math.max(Ui.dp(this, 8), Math.min(x, sw - w - Ui.dp(this, 8)));
        y = Math.max(Ui.dp(this, 32), Math.min(y, sh - h - Ui.dp(this, 24)));
        lastPopupX = x;
        lastPopupY = y;
        try {
            win.showAtLocation(root, Gravity.NO_GRAVITY, x, y);
        } catch (Throwable ignored) {
        }
        return win;
    }

    private PopupWindow showPopupAt(View anchor, LinearLayout card, int widthDp,
                                    boolean alignEnd, boolean above) {
        int w = Ui.dp(this, widthDp);
        measurePopup(card, w);
        int h = Math.max(Ui.dp(this, 40), card.getMeasuredHeight());
        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int x = alignEnd ? loc[0] + anchor.getWidth() - w : loc[0];
        int y = above ? loc[1] - h - Ui.dp(this, 8)
                : loc[1] + anchor.getHeight() + Ui.dp(this, 4);
        return showPopupAtPoint(card, widthDp, x, y);
    }

    private void homePopup(View anchor) {
        dismissPopups();
        List<Pop> items = new ArrayList<Pop>();
        items.add(Pop.item("Locked files", new Runnable() {
            @Override
            public void run() {
                lockedSheet();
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
        popupMain = showPopupAt(anchor, card, 224, true, false);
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
        popupMain = showPopupAt(anchor, card, 205, true, false);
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
        popupMain = showPopupAtPoint(card, 214, x, y);
        sortMainX = lastPopupX;
        sortMainY = lastPopupY;
        if (popupMain != null) {
            popupMain.setOnDismissListener(new PopupWindow.OnDismissListener() {
                @Override
                public void onDismiss() {
                    if (popupMain != null) {
                        dismissSub();
                        popupMain = null;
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
        popupMain = showPopupAt(anchor, card, 192, true, false);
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
        popupSub = sub;
        sortSubY = lastPopupY;
        if (sub != null) {
            sub.setOnDismissListener(new PopupWindow.OnDismissListener() {
                @Override
                public void onDismiss() {
                    if (popupSub == sub) {
                        popupSub = null;
                    }
                }
            });
        }
    }

    private void tagsPopup(View anchor) {
        dismissPopups();
        final List<Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        int current = tagIndex(sel.get(0).key);
        boolean same = true;
        for (Row r : sel) {
            if (tagIndex(r.key) != current) {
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
        popupMain = showPopupAt(target, card, 210, false, true);
    }

    private void applyTag(int which) {
        for (Row r : selectedRows()) {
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
        final List<Row> sel = selectedRows();
        if (sel.isEmpty()) {
            return;
        }
        List<Pop> items = new ArrayList<Pop>();
        items.add(Pop.item("Copy", new Runnable() {
            @Override
            public void run() {
                copySelected();
            }
        }));
        items.add(Pop.line());
        items.add(Pop.item("Details", new Runnable() {
            @Override
            public void run() {
                detailsSelected();
            }
        }));
        items.add(Pop.line());
        items.add(Pop.item("Compress", new Runnable() {
            @Override
            public void run() {
                compressSelected();
            }
        }));
        if (sel.size() == 1) {
            items.add(Pop.line());
            items.add(Pop.item("Rename", new Runnable() {
                @Override
                public void run() {
                    renameSelected();
                }
            }));
            items.add(Pop.line());
            items.add(Pop.item("Lock", new Runnable() {
                @Override
                public void run() {
                    lockSelected();
                }
            }));
            items.add(Pop.line());
            items.add(Pop.item("Open with", new Runnable() {
                @Override
                public void run() {
                    openWithSelected();
                }
            }));
            items.add(Pop.line());
            items.add(Pop.item("Create Home screen shortcut", new Runnable() {
                @Override
                public void run() {
                    shortcutSelected();
                }
            }));
        } else {
            items.add(Pop.line());
            items.add(Pop.item("Lock", new Runnable() {
                @Override
                public void run() {
                    lockSelected();
                }
            }));
        }
        LinearLayout card = buildPopup(items, 254, null);
        View target = moreDockView != null ? moreDockView : anchor;
        popupMain = showPopupAt(target, card, 254, true, true);
    }

    private void homeOverflow() {
        final String[] items = {"Locked files", "Storage and cache", "Refresh"};
        Menus.sheet(this, "More", items, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    lockedSheet();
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

    // -------------------------------------------------------- archive browser

    private File archiveSource(Row r) {
        if (r.type == ROW_FILE && r.file != null && r.file.isFile()) {
            return r.file;
        }
        if (r.type == ROW_ARCH) {
            return null;
        }
        if (r.path != null && r.path.length() > 0) {
            File f = new File(r.path);
            if (f.isFile()) {
                return f;
            }
        }
        Entry e = entryForRow(r);
        if (e != null) {
            if (e.path.length() > 0) {
                File f = new File(e.path);
                if (f.isFile()) {
                    return f;
                }
            }
            File base = e.card ? AllFiles.cardRoot(this) : AllFiles.phoneRoot();
            if (base != null) {
                File guess = new File(base, e.folder + e.name);
                if (guess.isFile()) {
                    return guess;
                }
            }
        }
        return null;
    }

    private void openArchive(File source, String ext) {
        if (screen != SC_ARCHIVE) {
            archiveReturn = screen;
        }
        archiveFile = source;
        archiveExt = ext;
        archiveSub = "";
        archivePassword = "";
        archiveError = "";
        archiveItems = new ArrayList<Archives.Item>();
        selected.clear();
        selecting = false;
        query = "";
        searchOpen = false;
        closeKeyboard();
        screen = SC_ARCHIVE;
        loadArchive();
    }

    /**
     * Opens an archive from a granted folder. The document is copied to the private
     * cache so the archive reader can seek in it, then the extract card writes the
     * files back into an allowed folder with the folder picker.
     */
    private boolean openSafArchive(final Uri tree, final AllFiles.Doc doc, final String ext) {
        if (tree == null || doc == null || doc.dir) {
            return false;
        }
        final String name = doc.name == null || doc.name.length() == 0
                ? "archive." + ext : doc.name;
        final Uri uri = AllFiles.docUri(tree, doc.id);
        final int seq = ++archiveSeq;
        if (screen != SC_ARCHIVE) {
            archiveReturn = screen;
        }
        archiveFile = null;
        archiveExt = ext;
        archiveSub = "";
        archivePassword = "";
        archiveError = "";
        archiveLoading = true;
        archiveItems = new ArrayList<Archives.Item>();
        selected.clear();
        selecting = false;
        query = "";
        searchOpen = false;
        closeKeyboard();
        screen = SC_ARCHIVE;
        render();
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                File dir = new File(getCacheDir(), "saf-archives");
                File target = new File(dir, MediaFiles.sanitise(name));
                boolean ready = false;
                String error = "";
                InputStream in = null;
                OutputStream out = null;
                try {
                    FileOps.delete(dir);
                    if (!dir.mkdirs() && !dir.isDirectory()) {
                        throw new IOException("Could not make the cache folder");
                    }
                    in = getContentResolver().openInputStream(uri);
                    if (in == null) {
                        throw new IOException("This archive cannot be read");
                    }
                    out = new FileOutputStream(target);
                    byte[] buffer = new byte[65536];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                    }
                    ready = true;
                } catch (Throwable t) {
                    error = t.getMessage() == null ? "This archive cannot be read" : t.getMessage();
                } finally {
                    if (out != null) {
                        try {
                            out.close();
                        } catch (IOException e) {
                            error = "This archive cannot be read";
                        }
                    }
                    if (in != null) {
                        try {
                            in.close();
                        } catch (IOException e) {
                            error = "This archive cannot be read";
                        }
                    }
                }
                final boolean ok = ready;
                final String reason = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != archiveSeq || screen != SC_ARCHIVE) {
                            return;
                        }
                        if (!ok) {
                            archiveLoading = false;
                            archiveError = reason.length() > 0 ? reason
                                    : "This archive cannot be read";
                            render();
                            return;
                        }
                        archiveFile = target;
                        loadArchive();
                    }
                });
            }
        }, "em-mf-saf-archive").start();
        return true;
    }

    private void closeArchive() {
        archiveSeq++;
        screen = archiveReturn;
        archiveFile = null;
        archiveExt = "";
        archiveSub = "";
        archivePassword = "";
        archiveError = "";
        archiveItems = new ArrayList<Archives.Item>();
        archiveLoading = false;
        selecting = false;
        selected.clear();
        query = "";
        render();
        if (scroll != null) {
            scroll.scrollTo(0, 0);
        }
    }

    private void askArchivePassword(final Runnable retry) {
        Menus.prompt(this, "Password", "Archive password", "", "OK", new Menus.Text() {
            @Override
            public void done(String value) {
                if (value == null || value.length() == 0) {
                    return;
                }
                archivePassword = value;
                if (retry != null) {
                    retry.run();
                }
            }
        });
    }

    private void loadArchive() {
        final File source = archiveFile;
        final String ext = archiveExt;
        final String password = archivePassword;
        if (source == null) {
            return;
        }
        archiveLoading = true;
        archiveError = "";
        render();
        if (scroll != null) {
            scroll.scrollTo(0, 0);
        }
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                List<Archives.Item> found = null;
                boolean needPass = false;
                boolean wrong = false;
                String error = "";
                try {
                    found = Archives.list(source, ext, password);
                } catch (Archives.NeedsPassword e) {
                    needPass = true;
                    wrong = e.wrong;
                } catch (Throwable t) {
                    error = t.getMessage() == null ? "This archive cannot be read" : t.getMessage();
                }
                final List<Archives.Item> list = found;
                final boolean pass = needPass;
                final boolean wasWrong = wrong;
                final String reason = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (screen != SC_ARCHIVE || archiveFile != source) {
                            return;
                        }
                        archiveLoading = false;
                        if (pass) {
                            render();
                            if (wasWrong) {
                                Toast.makeText(MyFilesActivity.this, "Wrong password",
                                        Toast.LENGTH_SHORT).show();
                            }
                            askArchivePassword(new Runnable() {
                                @Override
                                public void run() {
                                    loadArchive();
                                }
                            });
                        } else if (list == null) {
                            archiveError = reason;
                            render();
                        } else {
                            archiveItems = list;
                            render();
                            if (scroll != null) {
                                scroll.scrollTo(0, 0);
                            }
                        }
                    }
                });
            }
        }, "em-mf-archive").start();
    }

    private void openArchiveEntry(final Row r) {
        final File source = archiveFile;
        final String ext = archiveExt;
        final String password = archivePassword;
        if (source == null || r == null) {
            return;
        }
        final String name = r.path;
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                String error = "";
                boolean needPass = false;
                boolean wrong = false;
                File out = null;
                try {
                    out = new File(getCacheDir(), "arch_preview");
                    String[] parts = name.split("/");
                    for (String part : parts) {
                        if (part.length() == 0 || part.equals(".") || part.equals("..")) {
                            continue;
                        }
                        out = new File(out, MediaFiles.sanitise(part));
                    }
                    File parent = out.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    if (!Archives.extractOne(source, ext, name, out, password)) {
                        error = "This file is not in the archive";
                    }
                } catch (Archives.NeedsPassword e) {
                    needPass = true;
                    wrong = e.wrong;
                } catch (Throwable t) {
                    error = t.getMessage() == null ? "Could not open the file" : t.getMessage();
                }
                final File target = out;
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
                            askArchivePassword(new Runnable() {
                                @Override
                                public void run() {
                                    openArchiveEntry(r);
                                }
                            });
                        } else if (reason.length() > 0 || target == null || !target.isFile()) {
                            Toast.makeText(MyFilesActivity.this,
                                    reason.length() > 0 ? reason : "Could not open the file",
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            try {
                                FileOpen.open(MyFilesActivity.this, Uri.fromFile(target),
                                        MediaFile.mime(target.getName()), target.getName(), target);
                            } catch (Throwable t) {
                                Toast.makeText(MyFilesActivity.this,
                                        "No app on this phone opens this file",
                                        Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
                });
            }
        }, "em-mf-archive").start();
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
        showExtractDialog();
    }

    private String locationLabel(Uri tree) {
        if (tree == null) {
            return getString(R.string.lbl_fb_choose_button);
        }
        return AllFiles.displayPath(this, tree, "");
    }

    private void askExtractTree() {
        extractAsk = true;
        AllFiles.ask(MyFilesActivity.this);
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
        extractTree = AllFiles.hasTree(this, extractTree) ? extractTree : null;
        TextView loc = Ui.label(this, locationLabel(extractTree), 13.5f, Ui.TEXT_DIM, false);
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
                askExtractTree();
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
                if (extractTree == null) {
                    askExtractTree();
                    return;
                }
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
        final Uri tree = extractTree;
        if (archive == null || tree == null) {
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
                File dest = new File(getCacheDir(), "extract/" + folderName);
                try {
                    FileOps.delete(dest);
                    if (!dest.mkdirs()) {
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
                    int sent = uploadDir(dest, tree, folderName);
                    if (sent < 0) {
                        error = "Could not write to the allowed folder";
                    } else {
                        done = sent;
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
                            askArchivePassword(new Runnable() {
                                @Override
                                public void run() {
                                    runExtract(folderName);
                                }
                            });
                        } else if (reason.length() > 0) {
                            Toast.makeText(MyFilesActivity.this,
                                    "Could not extract: " + reason, Toast.LENGTH_LONG).show();
                        } else {
                            entriesStale = true;
                            Toast.makeText(MyFilesActivity.this,
                                    "Extracted " + count + (count == 1 ? " file to "
                                            : " files to ") + locationLabel(tree),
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

    /** Copies the extracted files from the private temp folder into the granted folder. */
    private int uploadDir(File dir, Uri tree, String folderName) {
        String parentId = AllFiles.rootId(tree);
        String name = AllFiles.uniqueName(this, tree, parentId, folderName);
        AllFiles.Doc made = AllFiles.mkdir(this, tree, parentId, name);
        if (made == null) {
            FileOps.delete(dir);
            return -1;
        }
        int count = uploadInto(dir, tree, made.id);
        FileOps.delete(dir);
        return count;
    }

    private int uploadInto(File dir, Uri tree, String parentId) {
        int count = 0;
        File[] kids = dir.listFiles();
        if (kids == null) {
            return 0;
        }
        for (File kid : kids) {
            if (kid.isDirectory()) {
                AllFiles.Doc sub = AllFiles.mkdir(this, tree, parentId, kid.getName());
                if (sub != null) {
                    count += uploadInto(kid, tree, sub.id);
                }
                continue;
            }
            java.io.InputStream in = null;
            try {
                in = new java.io.FileInputStream(kid);
                if (AllFiles.writeFile(this, tree, parentId, MediaFile.mime(kid.getName()),
                        kid.getName(), in) != null) {
                    count++;
                }
            } catch (Throwable ignored) {
            } finally {
                if (in != null) {
                    try {
                        in.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return count;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != AllFiles.REQ_TREE) {
            return;
        }
        if (extractAsk) {
            extractAsk = false;
            Uri tree = AllFiles.take(this, requestCode, resultCode, data);
            if (tree != null) {
                extractTree = tree;
                showExtractDialog();
            }
            return;
        }
        if (!safClip.isEmpty()) {
            Uri tree = AllFiles.take(this, requestCode, resultCode, data);
            List<Row> items = new ArrayList<Row>(safClip);
            boolean move = safMove;
            safClip = new ArrayList<Row>();
            safMove = false;
            if (tree != null) {
                selected.clear();
                selecting = false;
                doTransferToTree(items, tree, move);
            }
            return;
        }
        FolderBrowser.onTreeResult(this, content, requestCode, resultCode, data);
        render();
    }

    private void newFolder() {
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
