package com.everythingmoe.app;

import android.app.Activity;
import android.content.Context;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * This phone and the card, folder by folder, read straight from the disk: every folder
 * and every file, hidden ones, empty folders and zero-byte files included. Tapping a
 * folder walks into it; tapping any file opens it inside the app. Select turns the rows
 * into a picker for folders and files, one or several or all of them, to rename, move,
 * copy or delete from a fixed dock that stays on screen while the list scrolls.
 */
public class FolderBrowser {

    String path = "";
    int limit = 80;
    private int mode;
    /** 0 is this phone, 1 is the card; each volume keeps its own tree. */
    int volume;
    boolean selecting;
    final LinkedHashSet<String> selected = new LinkedHashSet<String>();
    /** Lets the library drop its search text once a folder is opened from the results. */
    Runnable onFolderChosen;
    /** Fixed strip at the bottom of the library; selection actions live here. */
    LinearLayout dock;
    private String lastPaintKey = "";
    final FolderBrowserViews views = new FolderBrowserViews(this);
    final FolderBrowserActions acts = new FolderBrowserActions(this);

    void reset(int which) {
        if (which != volume) {
            volume = which;
            path = "";
            limit = 80;
            selecting = false;
            selected.clear();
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

    void paint(final Activity activity, final LinearLayout content, final String query,
            int which) {
        int filter = Extras.libraryFilter(activity);
        int shown = filter == 18 ? 0 : filter == 19 ? 1 : which;
        reset(shown);
        mode = MediaItem.sortMode(activity);
        final ScrollView scroller = content.getParent() instanceof ScrollView
                ? (ScrollView) content.getParent() : null;
        String paintKey = volume + "|" + path + "|" + (query == null ? "" : query);
        final int keepY = paintKey.equals(lastPaintKey) && scroller != null
                ? scroller.getScrollY() : 0;
        lastPaintKey = paintKey;
        content.removeAllViews();
        final File root = volume == 1 ? AllFiles.cardRoot(activity) : AllFiles.phoneRoot();
        content.addView(views.crumbs(activity, content, query));

        if (root == null || !root.isDirectory()) {
            views.messageCard(activity, content,
                    volume == 1 ? "No card found" : "This phone cannot be read",
                    "The volume is not mounted right now.");
            return;
        }
        if (!Extras.allFilesEnabled(activity)) {
            views.allFilesOffCard(activity, content);
            return;
        }
        if (!AllFiles.granted(activity)) {
            views.permissionCard(activity, content);
            return;
        }

        boolean searching = query != null && query.length() > 0;
        List<File> folders = new ArrayList<File>();
        List<String> folderPaths = new ArrayList<String>();
        List<File> files = new ArrayList<File>();
        if (searching) {
            search(root, query.toLowerCase(Locale.US), folders, folderPaths, files);
        } else {
            File dir = folderAt(root);
            File[] all = null;
            try {
                all = dir.listFiles();
            } catch (Throwable ignored) {
            }
            if (all != null) {
                for (File one : all) {
                    if (one.isDirectory()) {
                        folders.add(one);
                    } else if (one.isFile()) {
                        files.add(one);
                    }
                }
            }
            sortFolders(folders);
            sortFiles(files);
        }

        List<File> entries = new ArrayList<File>();
        entries.addAll(folders);
        entries.addAll(files);
        LinearLayout headRow = new LinearLayout(activity);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        headRow.setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 6));
        TextView head = Ui.label(activity, folders.size()
                + (folders.size() == 1 ? " folder" : " folders") + "  \u00b7  "
                + files.size() + (files.size() == 1 ? " file" : " files"), 10f, Ui.HINT,
                false);
        headRow.addView(head, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!searching) {
            final File here = folderAt(root);
            TextView mk = Ui.label(activity, R.string.lbl_new_folder, 11.5f, Ui.ACCENT, true);
            mk.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 3), Ui.dp(activity, 10),
                    Ui.dp(activity, 3));
            mk.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Menus.prompt(activity, "New folder", "Folder name", "", "Create",
                            new Menus.Text() {
                                @Override
                                public void done(String value) {
                                    String clean = value == null ? "" : value.trim();
                                    if (clean.length() == 0 || clean.contains("/")) {
                                        Toast.makeText(activity, "Enter a folder name",
                                                Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                    File made = new File(here, clean);
                                    if (made.exists()) {
                                        Toast.makeText(activity, "That name is already here",
                                                Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                    boolean ok;
                                    try {
                                        ok = made.mkdirs();
                                    } catch (Throwable e) {
                                        ok = false;
                                    }
                                    Toast.makeText(activity, ok ? "Folder created"
                                            : "Could not create the folder",
                                            Toast.LENGTH_SHORT).show();
                                    paint(activity, content, "");
                                }
                            });
                }
            });
            headRow.addView(mk);
        }
        TextView selToggle = Ui.label(activity, selecting ? "Cancel" : "Select", 11.5f,
                Ui.ACCENT, true);
        selToggle.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 3), Ui.dp(activity, 4),
                Ui.dp(activity, 3));
        selToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selecting) {
                    selecting = false;
                    selected.clear();
                } else {
                    selecting = true;
                }
                paint(activity, content, query == null ? "" : query);
            }
        });
        headRow.addView(selToggle);
        content.addView(headRow);

        updateDock(activity, content, entries);

        if (folders.isEmpty() && files.isEmpty()) {
            views.messageCard(activity, content, searching ? "Nothing matches" : "This folder is empty",
                    searching ? "No file or folder in this volume has that name."
                            : "There are no files or folders in here.");
            return;
        }

        for (int i = 0; i < folders.size(); i++) {
            String rel = searching ? folderPaths.get(i) : relative(root, folders.get(i));
            content.addView(views.folderRow(activity, content, folders.get(i), rel));
        }

        int shownCount = Math.min(files.size(), limit);
        for (int i = 0; i < shownCount; i++) {
            content.addView(views.fileRow(activity, content, root, files.get(i)));
        }
        if (files.size() > shownCount) {
            final int total = files.size();
            TextView more = Ui.label(activity,
                    activity.getString(R.string.lbl_show_more_files, total - shownCount),
                    12f, Ui.ACCENT, true);
            more.setGravity(Gravity.CENTER);
            more.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 12f));
            more.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
            more.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    limit += 200;
                    paint(activity, content, "");
                }
            });
            content.addView(more);
        }
        if (scroller != null && keepY > 0) {
            scroller.post(new Runnable() {
                @Override
                public void run() {
                    scroller.scrollTo(0, keepY);
                }
            });
        }
    }

    private void updateDock(final Activity activity, final LinearLayout content,
            final List<File> entries) {
        if (dock != null) {
            dock.removeAllViews();
            if (selecting) {
                View focus = activity.getCurrentFocus();
                InputMethodManager keyboard = (InputMethodManager) activity
                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (focus != null && keyboard != null) {
                    keyboard.hideSoftInputFromWindow(focus.getWindowToken(), 0);
                }
                dock.addView(views.selectionBar(activity, content, entries),
                        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT));
                dock.setVisibility(View.VISIBLE);
            } else {
                dock.setVisibility(View.GONE);
            }
        } else if (selecting) {
            content.addView(views.selectionBar(activity, content, entries));
        }
    }

    private File folderAt(File root) {
        File dir = path.length() == 0 ? root : new File(root, path);
        if (!dir.isDirectory()) {
            path = "";
            dir = root;
        }
        return dir;
    }

    void toggle(String abs) {
        if (!selected.remove(abs)) {
            selected.add(abs);
        }
    }

    List<File> selectedFiles() {
        List<File> out = new ArrayList<File>();
        for (String one : selected) {
            out.add(new File(one));
        }
        return out;
    }

    static String extensionOf(String name) {
        String base = name == null ? "" : name;
        String ext = base.startsWith(".") && base.indexOf('.', 1) < 0 ? ""
                : MediaFile.extension(base).toUpperCase(Locale.US);
        if (ext.length() == 0) {
            return "FILE";
        }
        return ext.length() > 4 ? ext.substring(0, 4) : ext;
    }

    // ---------------------------------------------------------------- data

    static String relative(File root, File target) {
        String r = root.getAbsolutePath();
        String t = target.getAbsolutePath();
        if (t.equals(r)) {
            return "";
        }
        if (t.startsWith(r)) {
            t = t.substring(r.length());
            while (t.startsWith("/")) {
                t = t.substring(1);
            }
        }
        return t;
    }

    private String parent(String value) {
        int cut = value.lastIndexOf((char) 47);
        return cut > 0 ? value.substring(0, cut) : "";
    }

    private void sortFolders(List<File> folders) {
        Collections.sort(folders, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
    }

    private void sortFiles(List<File> files) {
        Collections.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                switch (mode) {
                    case MediaItem.SORT_SIZE:
                        return Long.compare(b.length(), a.length());
                    case MediaItem.SORT_NEWEST:
                        return Long.compare(b.lastModified(), a.lastModified());
                    case MediaItem.SORT_TYPE:
                        int byType = MediaFile.extension(a.getName())
                                .compareToIgnoreCase(MediaFile.extension(b.getName()));
                        return byType != 0 ? byType
                                : a.getName().compareToIgnoreCase(b.getName());
                    default:
                        return a.getName().compareToIgnoreCase(b.getName());
                }
            }
        });
    }

    private void search(File root, String needle, List<File> folders, List<String> folderPaths,
            List<File> files) {
        long started = System.currentTimeMillis();
        List<File> queue = new ArrayList<File>();
        List<Integer> depths = new ArrayList<Integer>();
        queue.add(root);
        depths.add(0);
        int head = 0;
        int visited = 0;
        while (head < queue.size() && files.size() < 300 && folders.size() < 100
                && visited < 2000 && System.currentTimeMillis() - started < 900) {
            File dir = queue.get(head);
            int depth = depths.get(head);
            head++;
            File[] all = null;
            try {
                all = dir.listFiles();
            } catch (Throwable ignored) {
            }
            if (all == null) {
                continue;
            }
            visited++;
            List<File> deeper = new ArrayList<File>();
            for (File one : all) {
                String lower = one.getName().toLowerCase(Locale.US);
                if (one.isDirectory()) {
                    if (lower.contains(needle) && folders.size() < 100) {
                        folders.add(one);
                        folderPaths.add(relative(root, one));
                    }
                    if (depth < 12) {
                        deeper.add(one);
                    }
                } else if (one.isFile() && lower.contains(needle) && files.size() < 300) {
                    files.add(one);
                }
            }
            Collections.sort(deeper, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            for (File one : deeper) {
                queue.add(one);
                depths.add(depth + 1);
            }
        }
        sortFolders(folders);
        sortFiles(files);
    }
}
