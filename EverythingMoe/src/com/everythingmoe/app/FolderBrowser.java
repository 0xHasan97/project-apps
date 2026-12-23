package com.everythingmoe.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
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

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * The folder browser on the Storage Access Framework. EverythingMoe never walks the
 * disk: it lists the folders the reader allowed with Android's own folder picker and
 * keeps that grant. The same rows open, search, rename, zip, move, copy and delete
 * through document addresses, so no broad storage permission is needed.
 */
public class FolderBrowser {

    /** Current folder document id; empty is the tree root. */
    private String path = "";
    /** Granted tree in use, as a string; empty when the volume has no grant yet. */
    private String tree = "";
    private int limit = 80;
    /** 0 is this phone, 1 is the card; each volume keeps its own granted tree. */
    private int volume;
    private boolean selecting;
    private final LinkedHashSet<String> selected = new LinkedHashSet<String>();
    private final List<AllFiles.Doc> listed = new ArrayList<AllFiles.Doc>();
    private int totalCount;
    /** Lets the library drop its search text once a folder is opened from the results. */
    Runnable onFolderChosen;
    /** Fixed strip at the bottom of the library; selection actions live here. */
    LinearLayout dock;
    private String lastPaintKey = "";
    /** Items waiting for a destination folder picked in the system folder picker. */
    private List<AllFiles.Doc> pending;
    private String pendingTree = "";
    private boolean pendingMove;

    /** Lets the File room open an archive from a granted folder in its own extract screen. */
    public interface ArchiveHook {
        boolean openArchive(Activity activity, Uri tree, AllFiles.Doc doc, String ext);
    }

    private static volatile ArchiveHook archiveHook;

    static void setArchiveHook(ArchiveHook hook) {
        archiveHook = hook;
    }

    /** True when a hook took over an archive file (zip, rar, 7z or jar). */
    private static boolean tryArchive(Activity activity, Uri tree, AllFiles.Doc doc) {
        ArchiveHook hook = archiveHook;
        if (hook == null || doc == null || doc.dir) {
            return false;
        }
        String ext = MediaFile.extension(doc.name == null ? "" : doc.name).toLowerCase(Locale.US);
        if (!ext.equals("zip") && !ext.equals("rar") && !ext.equals("7z") && !ext.equals("jar")) {
            return false;
        }
        return hook.openArchive(activity, tree, doc, ext);
    }

    private static String s(Activity activity, int id, Object... args) {
        return args.length == 0 ? activity.getString(id) : activity.getString(id, args);
    }

    private static String word(Activity activity, int count, int one, int many) {
        return activity.getString(count == 1 ? one : many);
    }

    void reset(int which) {
        if (which != volume) {
            volume = which;
            tree = "";
            path = "";
            limit = 80;
            selecting = false;
            selected.clear();
        }
    }

    /** Steps one folder up; false at the top, so back leaves the library. */
    boolean back() {
        if (path.length() == 0 || tree.length() == 0) {
            return false;
        }
        String root = AllFiles.rootId(Uri.parse(tree));
        if (path.equals(root)) {
            path = "";
            limit = 80;
            return true;
        }
        int slash = path.lastIndexOf('/');
        if (slash > 0) {
            path = path.substring(0, slash);
        } else {
            path = "";
        }
        limit = 80;
        return true;
    }

    /** Name of the folder on screen for a title bar. */
    String title(Activity activity) {
        if (tree.length() == 0) {
            return volume == 1 ? s(activity, R.string.lbl_fb_card) : s(activity, R.string.lbl_fb_this_phone);
        }
        if (path.length() == 0 || path.equals(AllFiles.rootId(Uri.parse(tree)))) {
            return AllFiles.treeName(activity, Uri.parse(tree));
        }
        return AllFiles.nameOf(path);
    }

    int count() {
        return totalCount;
    }

    /** Opens a folder by its name chain (e.g. "Download/Bluetooth") inside a volume. */
    boolean openNamed(Activity activity, int which, String... relPaths) {
        reset(which);
        treeOf(activity);
        if (tree.length() == 0) {
            return false;
        }
        AllFiles.Doc doc = AllFiles.findByPath(activity, Uri.parse(tree), relPaths);
        if (doc == null || !doc.dir) {
            return false;
        }
        path = doc.id;
        limit = 80;
        return true;
    }

    /** Picks the granted tree for this volume, or clears it when there is none. */
    private void treeOf(Activity activity) {
        Uri granted = AllFiles.treeFor(activity, volume);
        String next = granted == null ? "" : granted.toString();
        if (!next.equals(tree)) {
            tree = next;
            if (path.length() > 0 && !path.startsWith(AllFiles.rootId(Uri.parse(tree)))) {
                path = "";
            }
        }
    }

    void paint(final Activity activity, final LinearLayout content, String query) {
        paint(activity, content, query, volume);
    }

    void paint(final Activity activity, final LinearLayout content, final String query,
            int which) {
        int filter = Extras.libraryFilter(activity);
        int shown = filter == 18 ? 0 : filter == 19 ? 1 : which;
        reset(shown);
        treeOf(activity);
        final ScrollView scroller = content.getParent() instanceof ScrollView
                ? (ScrollView) content.getParent() : null;
        String paintKey = volume + "|" + tree + "|" + path + "|" + (query == null ? "" : query);
        final int keepY = paintKey.equals(lastPaintKey) && scroller != null
                ? scroller.getScrollY() : 0;
        lastPaintKey = paintKey;
        content.removeAllViews();
        listed.clear();
        totalCount = 0;
        content.addView(crumbs(activity, content, query));

        if (tree.length() == 0) {
            chooseCard(activity, content);
            return;
        }
        final Uri treeUri = Uri.parse(tree);
        boolean searching = query != null && query.length() > 0;
        List<AllFiles.Doc> folders = new ArrayList<AllFiles.Doc>();
        List<AllFiles.Doc> files = new ArrayList<AllFiles.Doc>();
        if (searching) {
            search(activity, treeUri, query.toLowerCase(Locale.US), folders, files);
        } else {
            for (AllFiles.Doc doc : AllFiles.children(activity, treeUri, path)) {
                if (doc.dir) {
                    folders.add(doc);
                } else {
                    files.add(doc);
                }
            }
            sortFiles(activity, files);
        }

        List<AllFiles.Doc> entries = new ArrayList<AllFiles.Doc>();
        entries.addAll(folders);
        entries.addAll(files);
        listed.addAll(entries);
        totalCount = entries.size();
        LinearLayout headRow = new LinearLayout(activity);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        headRow.setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 6));
        TextView head = Ui.label(activity, s(activity, R.string.lbl_fb_count,
                folders.size(), word(activity, folders.size(), R.string.lbl_fb_folder,
                        R.string.lbl_fb_folders),
                files.size(), word(activity, files.size(), R.string.lbl_fb_file,
                        R.string.lbl_fb_files)), 10f, Ui.HINT, false);
        headRow.addView(head, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!searching) {
            TextView mk = Ui.label(activity, R.string.lbl_new_folder, 11.5f, Ui.ACCENT, true);
            mk.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 3), Ui.dp(activity, 10),
                    Ui.dp(activity, 3));
            mk.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    newFolder(activity, content);
                }
            });
            headRow.addView(mk);
        }
        TextView selToggle = Ui.label(activity, selecting ? activity.getString(R.string.lbl_cancel)
                : s(activity, R.string.lbl_fb_select), 11.5f, Ui.ACCENT, true);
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

        if (entries.isEmpty()) {
            messageCard(activity, content,
                    searching ? s(activity, R.string.lbl_fb_nothing_matches)
                            : s(activity, R.string.lbl_fb_empty),
                    searching ? s(activity, R.string.lbl_fb_nothing_matches_body)
                            : s(activity, R.string.lbl_fb_empty_body));
            return;
        }

        for (AllFiles.Doc folder : folders) {
            content.addView(folderRow(activity, content, treeUri, folder));
        }
        int shownCount = Math.min(files.size(), limit);
        for (int i = 0; i < shownCount; i++) {
            content.addView(fileRow(activity, content, treeUri, files.get(i)));
        }
        if (files.size() > shownCount) {
            final int total = files.size();
            TextView more = Ui.label(activity,
                    s(activity, R.string.lbl_fb_more, total - shownCount),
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

    /**
     * Continues after Android's folder picker. True when the result belonged to this
     * browser (a new grant, or the destination of a move or copy).
     */
    static boolean onTreeResult(final Activity activity, final LinearLayout content,
            int request, int result, Intent data) {
        Uri tree = AllFiles.take(activity, request, result, data);
        if (tree == null) {
            return request == AllFiles.REQ_TREE;
        }
        FolderBrowser target = pendingOwner;
        if (target != null) {
            FolderBrowser owner = target;
            pendingOwner = null;
            owner.finishTransfer(activity, content, tree);
        }
        return true;
    }

    /** The browser waiting for a destination tree; one at a time. */
    private static FolderBrowser pendingOwner;

    private void finishTransfer(final Activity activity, final LinearLayout content,
            final Uri destTree) {
        final List<AllFiles.Doc> items = pending == null
                ? new ArrayList<AllFiles.Doc>() : new ArrayList<AllFiles.Doc>(pending);
        final String src = pendingTree;
        final boolean move = pendingMove;
        pending = null;
        pendingTree = "";
        pendingMove = false;
        if (items.isEmpty() || src.length() == 0) {
            paint(activity, content, "");
            return;
        }
        final Uri srcTree = Uri.parse(src);
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                int done = 0;
                int skipped = 0;
                for (AllFiles.Doc one : items) {
                    boolean ok;
                    try {
                        ok = AllFiles.copy(activity, srcTree, one, destTree, "");
                        if (ok && move) {
                            ok = AllFiles.remove(activity, srcTree, one);
                        }
                    } catch (Throwable e) {
                        ok = false;
                    }
                    if (ok) {
                        done++;
                    } else {
                        skipped++;
                    }
                }
                final int finished = done;
                final int missed = skipped;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        selected.clear();
                        selecting = false;
                        String note = s(activity, move ? R.string.lbl_fb_moved : R.string.lbl_fb_copied)
                                + " " + finished + " "
                                + word(activity, finished, R.string.lbl_fb_item, R.string.lbl_fb_items);
                        if (missed > 0) {
                            note += "  \u00b7  " + s(activity, R.string.lbl_fb_skipped, missed);
                        }
                        Toast.makeText(activity, note, Toast.LENGTH_LONG).show();
                        treeOf(activity);
                        paint(activity, content, "");
                    }
                });
            }
        }).start();
    }

    private void updateDock(final Activity activity, final LinearLayout content,
            final List<AllFiles.Doc> entries) {
        if (dock != null) {
            dock.removeAllViews();
            if (selecting) {
                View focus = activity.getCurrentFocus();
                InputMethodManager keyboard = (InputMethodManager) activity
                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (focus != null && keyboard != null) {
                    keyboard.hideSoftInputFromWindow(focus.getWindowToken(), 0);
                }
                dock.addView(selectionBar(activity, content, entries),
                        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT));
                dock.setVisibility(View.VISIBLE);
            } else {
                dock.setVisibility(View.GONE);
            }
        } else if (selecting) {
            content.addView(selectionBar(activity, content, entries));
        }
    }

    private void newFolder(final Activity activity, final LinearLayout content) {
        Menus.prompt(activity, s(activity, R.string.lbl_fb_new_folder),
                s(activity, R.string.lbl_fb_folder_name), "", activity.getString(R.string.lbl_fb_create),
                new Menus.Text() {
                    @Override
                    public void done(String value) {
                        String clean = value == null ? "" : value.trim();
                        if (clean.length() == 0 || clean.contains("/")) {
                            Toast.makeText(activity, R.string.lbl_fb_enter_name,
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Uri treeUri = Uri.parse(tree);
                        if (AllFiles.child(activity, treeUri, path, clean) != null) {
                            Toast.makeText(activity, R.string.lbl_fb_name_here,
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        boolean ok = AllFiles.mkdir(activity, treeUri, path, clean) != null;
                        Toast.makeText(activity, ok ? activity.getString(R.string.lbl_fb_folder_made)
                                : activity.getString(R.string.lbl_fb_folder_failed),
                                Toast.LENGTH_SHORT).show();
                        paint(activity, content, "");
                    }
                });
    }

    // ------------------------------------------------------------- pieces

    private View crumbs(final Activity activity, final LinearLayout content,
            final String query) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        String rootText = tree.length() == 0
                ? (volume == 1 ? s(activity, R.string.lbl_fb_card) : s(activity, R.string.lbl_fb_this_phone))
                : AllFiles.treeName(activity, Uri.parse(tree));
        TextView root = Ui.label(activity, rootText, 11.5f,
                path.length() == 0 ? Ui.TEXT : Ui.ACCENT, path.length() == 0);
        root.setPadding(0, Ui.dp(activity, 4), Ui.dp(activity, 4), Ui.dp(activity, 4));
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onFolderChosen != null) {
                    onFolderChosen.run();
                }
                path = "";
                limit = 80;
                paint(activity, content, "");
            }
        });
        bar.addView(root);

        if (tree.length() > 0 && path.length() > 0) {
            final String rootId = AllFiles.rootId(Uri.parse(tree));
            if (!path.equals(rootId)) {
                String rel = path;
                if (rel.startsWith(rootId + "/")) {
                    rel = rel.substring(rootId.length() + 1);
                } else if (rel.startsWith(rootId + ":")) {
                    rel = rel.substring(rootId.length() + 1);
                }
                int colon = rel.indexOf(':');
                if (colon >= 0) {
                    rel = rel.substring(colon + 1);
                }
                String[] parts = rel.split("/");
                StringBuilder acc = new StringBuilder(rootId);
                for (int i = 0; i < parts.length; i++) {
                    if (parts[i].length() == 0) {
                        continue;
                    }
                    acc.append("/").append(parts[i]);
                    final String target = acc.toString();
                    bar.addView(Ui.label(activity, R.string.lbl_sym_203a, 11f, Ui.HINT, false));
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
                            if (onFolderChosen != null) {
                                onFolderChosen.run();
                            }
                            path = target;
                            limit = 80;
                            paint(activity, content, "");
                        }
                    });
                    bar.addView(step);
                }
            }
        }
        return bar;
    }

    private void messageCard(Activity activity, LinearLayout content, String title, String body) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16),
                Ui.dp(activity, 16));
        card.addView(Ui.label(activity, title, 14f, Ui.TEXT, true));
        TextView note = Ui.label(activity, body, 11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(activity, 6), 0, 0);
        card.addView(note);
        content.addView(card);
    }

    /** The card shown on a volume that has no granted folder yet. */
    private void chooseCard(final Activity activity, LinearLayout content) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16),
                Ui.dp(activity, 16));
        card.addView(Ui.label(activity, s(activity, R.string.lbl_fb_choose_title),
                15f, Ui.TEXT, true));
        TextView note = Ui.label(activity, s(activity, R.string.lbl_fb_choose_body),
                11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 12));
        card.addView(note);
        TextView allow = Ui.label(activity, s(activity, R.string.lbl_fb_choose_button), 12f,
                Ui.ON_ACCENT, true);
        allow.setGravity(Gravity.CENTER);
        allow.setBackground(Ui.rounded(activity, Ui.ACCENT, Ui.ACCENT, 10f));
        allow.setPadding(0, Ui.dp(activity, 12), 0, Ui.dp(activity, 12));
        allow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AllFiles.ask(activity);
            }
        });
        card.addView(allow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(card);
    }

    private View selectionBar(final Activity activity, final LinearLayout content,
            final List<AllFiles.Doc> entries) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(Ui.rounded(activity, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        bar.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12),
                Ui.dp(activity, 10));

        LinearLayout first = new LinearLayout(activity);
        first.setOrientation(LinearLayout.HORIZONTAL);
        first.setGravity(Gravity.CENTER_VERTICAL);
        first.addView(Ui.label(activity, s(activity, R.string.lbl_fb_selected, selected.size()),
                12f, Ui.ACCENT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView all = Ui.label(activity, R.string.lbl_select_all, 12f, Ui.ACCENT, true);
        all.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10),
                Ui.dp(activity, 4));
        all.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (AllFiles.Doc one : entries) {
                    selected.add(one.key());
                }
                paint(activity, content, "");
            }
        });
        first.addView(all);
        TextView none = Ui.label(activity, R.string.lbl_none, 12f, Ui.TEXT_DIM, true);
        none.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10),
                Ui.dp(activity, 4));
        none.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selected.clear();
                paint(activity, content, "");
            }
        });
        first.addView(none);
        TextView cancel = Ui.label(activity, R.string.lbl_cancel, 12f, Ui.TEXT_DIM, true);
        cancel.setPadding(Ui.dp(activity, 4), Ui.dp(activity, 4), Ui.dp(activity, 4),
                Ui.dp(activity, 4));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selecting = false;
                selected.clear();
                paint(activity, content, "");
            }
        });
        first.addView(cancel);
        bar.addView(first);

        LinearLayout second = new LinearLayout(activity);
        second.setOrientation(LinearLayout.HORIZONTAL);
        second.setPadding(0, Ui.dp(activity, 8), 0, 0);
        addPill(activity, second, s(activity, R.string.lbl_fb_rename), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<AllFiles.Doc> chosen = selectedDocs();
                if (chosen.size() != 1) {
                    Toast.makeText(activity, R.string.lbl_fb_rename_one,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                rename(activity, content, chosen.get(0));
            }
        }, 0);
        addPill(activity, second, s(activity, R.string.lbl_fb_move_to), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                transfer(activity, content, selectedDocs(), true);
            }
        }, Ui.dp(activity, 8));
        addPill(activity, second, s(activity, R.string.lbl_fb_copy_to), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                transfer(activity, content, selectedDocs(), false);
            }
        }, Ui.dp(activity, 8));
        addPill(activity, second, s(activity, R.string.lbl_fb_zip), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                zipSelected(activity, content);
            }
        }, Ui.dp(activity, 8));
        addPill(activity, second, s(activity, R.string.lbl_fb_delete), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                deleteSelected(activity, content, selectedDocs());
            }
        }, Ui.dp(activity, 8));
        bar.addView(second);
        return bar;
    }

    private void addPill(Activity activity, LinearLayout row, String text,
            View.OnClickListener click, int leftMargin) {
        TextView pill = Ui.label(activity, text, 11.5f, Ui.ACCENT, true);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 10f));
        pill.setPadding(0, Ui.dp(activity, 9), 0, Ui.dp(activity, 9));
        pill.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = leftMargin;
        row.addView(pill, lp);
    }

    private View folderRow(final Activity activity, final LinearLayout content,
            final Uri treeUri, final AllFiles.Doc dir) {
        final String key = dir.key();
        boolean on = selected.contains(key);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(activity,
                selecting && on ? Ui.SURFACE_ALT : Ui.SURFACE,
                selecting && on ? Ui.ACCENT : Ui.STROKE, 12f));
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 8),
                Ui.dp(activity, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(activity, 7);
        row.setLayoutParams(lp);

        if (selecting) {
            row.addView(checkBox(activity, on));
        }

        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_folder);
        icon.setColorFilter(Ui.ACCENT);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                Ui.dp(activity, 21), Ui.dp(activity, 21));
        ip.rightMargin = Ui.dp(activity, 10);
        row.addView(icon, ip);

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.label(activity, dir.name, 13f, Ui.TEXT, false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        int count = 0;
        long bytes = 0;
        for (AllFiles.Doc kid : AllFiles.children(activity, treeUri, dir.id)) {
            count++;
            if (!kid.dir) {
                bytes += kid.size;
            }
        }
        texts.addView(Ui.label(activity, s(activity, R.string.lbl_fb_items_line,
                count, word(activity, count, R.string.lbl_fb_item, R.string.lbl_fb_items),
                FileOpen.size(bytes)), 10f, Ui.HINT, false));
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = Ui.label(activity, R.string.lbl_sym_203a, 15f, Ui.HINT, false);
        arrow.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 8), Ui.dp(activity, 8),
                Ui.dp(activity, 8));
        arrow.setContentDescription(s(activity, R.string.lbl_fb_open_folder));
        arrow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openFolder(activity, content, dir.id);
            }
        });
        row.addView(arrow);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selecting) {
                    toggle(key);
                    paint(activity, content, "");
                } else {
                    openFolder(activity, content, dir.id);
                }
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!selecting) {
                    selecting = true;
                    selected.clear();
                }
                toggle(key);
                paint(activity, content, "");
                return true;
            }
        });
        return row;
    }

    private View checkBox(Activity activity, boolean on) {
        TextView check = Ui.label(activity, on ? "\u2713" : "", 13f,
                on ? Ui.ON_ACCENT : Ui.TEXT_DIM, true);
        check.setGravity(Gravity.CENTER);
        check.setBackground(Ui.rounded(activity,
                on ? Ui.ACCENT : Ui.SURFACE_ALT,
                on ? Ui.ACCENT : Ui.STROKE, 7f));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                Ui.dp(activity, 26), Ui.dp(activity, 26));
        cp.rightMargin = Ui.dp(activity, 9);
        check.setLayoutParams(cp);
        return check;
    }

    private void openFolder(Activity activity, LinearLayout content, String rel) {
        if (onFolderChosen != null) {
            onFolderChosen.run();
        }
        path = rel;
        limit = 80;
        paint(activity, content, "");
    }

    private View fileRow(final Activity activity, final LinearLayout content,
            final Uri treeUri, final AllFiles.Doc entry) {
        final String abs = entry.key();
        boolean on = selected.contains(abs);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(activity,
                selecting && on ? Ui.SURFACE_ALT : Ui.SURFACE,
                selecting && on ? Ui.ACCENT : Ui.STROKE, 12f));
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 8),
                Ui.dp(activity, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(activity, 7);
        row.setLayoutParams(lp);

        if (selecting) {
            row.addView(checkBox(activity, on));
        }

        String extension = extensionOf(entry.name);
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
        String detail = FileOpen.size(entry.size)
                + (entry.mtime > 0 ? "  \u00b7  " + DateFormat.format("d MMM", entry.mtime) : "");
        TextView sub = Ui.label(activity, detail, 10f, Ui.HINT, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.START);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!selecting) {
            TextView more = Ui.label(activity, R.string.lbl_sym_22ee, 16f, Ui.TEXT_DIM, false);
            more.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10),
                    Ui.dp(activity, 4));
            more.setContentDescription(s(activity, R.string.lbl_fb_file_options));
            more.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    actions(activity, content, treeUri, entry);
                }
            });
            row.addView(more);
        }

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selecting) {
                    toggle(abs);
                    paint(activity, content, "");
                } else if (!tryArchive(activity, treeUri, entry)) {
                    FileOpen.open(activity, AllFiles.docUri(treeUri, entry.id),
                            MediaFile.mime(entry.name), entry.name);
                }
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!selecting) {
                    selecting = true;
                    selected.clear();
                }
                toggle(abs);
                paint(activity, content, "");
                return true;
            }
        });
        return row;
    }

    private void toggle(String key) {
        if (!selected.remove(key)) {
            selected.add(key);
        }
    }

    private List<AllFiles.Doc> selectedDocs() {
        List<AllFiles.Doc> out = new ArrayList<AllFiles.Doc>();
        for (AllFiles.Doc doc : listed) {
            if (selected.contains(doc.key())) {
                out.add(doc);
            }
        }
        return out;
    }

    private static String extensionOf(String name) {
        String base = name == null ? "" : name;
        String ext = base.startsWith(".") && base.indexOf('.', 1) < 0 ? ""
                : MediaFile.extension(base).toUpperCase(Locale.US);
        if (ext.length() == 0) {
            return "FILE";
        }
        return ext.length() > 4 ? ext.substring(0, 4) : ext;
    }

    // ------------------------------------------------------------ actions

    private void actions(final Activity activity, final LinearLayout content, final Uri treeUri,
            final AllFiles.Doc doc) {
        Menus.sheet(activity, doc.name, new String[]{
                s(activity, R.string.lbl_fb_open), s(activity, R.string.lbl_fb_move_to),
                s(activity, R.string.lbl_fb_copy_to), s(activity, R.string.lbl_fb_details),
                s(activity, R.string.lbl_fb_rename), s(activity, R.string.lbl_fb_delete)},
                -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    if (!tryArchive(activity, treeUri, doc)) {
                        FileOpen.open(activity, AllFiles.docUri(treeUri, doc.id),
                                MediaFile.mime(doc.name), doc.name);
                    }
                } else if (which == 1) {
                    List<AllFiles.Doc> one = new ArrayList<AllFiles.Doc>();
                    one.add(doc);
                    transfer(activity, content, one, true);
                } else if (which == 2) {
                    List<AllFiles.Doc> one = new ArrayList<AllFiles.Doc>();
                    one.add(doc);
                    transfer(activity, content, one, false);
                } else if (which == 3) {
                    details(activity, treeUri, doc);
                } else if (which == 4) {
                    rename(activity, content, doc);
                } else if (which == 5) {
                    confirmDelete(activity, content, doc);
                }
            }
        });
    }

    /** Asks the system picker for a destination folder, then copies or moves the items. */
    private void transfer(final Activity activity, final LinearLayout content,
            final List<AllFiles.Doc> docs, final boolean move) {
        if (docs.isEmpty()) {
            Toast.makeText(activity, R.string.lbl_fb_pick_first, Toast.LENGTH_SHORT).show();
            return;
        }
        pending = new ArrayList<AllFiles.Doc>(docs);
        pendingTree = tree;
        pendingMove = move;
        pendingOwner = this;
        AllFiles.ask(activity);
    }

    private void deleteSelected(final Activity activity, final LinearLayout content,
            final List<AllFiles.Doc> docs) {
        if (docs.isEmpty()) {
            Toast.makeText(activity, R.string.lbl_fb_pick_first, Toast.LENGTH_SHORT).show();
            return;
        }
        Menus.confirm(activity, s(activity, docs.size() == 1
                        ? R.string.lbl_fb_delete_one_title : R.string.lbl_fb_delete_title,
                        docs.size()),
                s(activity, R.string.lbl_fb_delete_body), s(activity, R.string.lbl_fb_delete),
                new Runnable() {
                    @Override
                    public void run() {
                        final Uri treeUri = Uri.parse(tree);
                        Bg.thread(new Runnable() {
                            @Override
                            public void run() {
                                int done = 0;
                                int failed = 0;
                                for (AllFiles.Doc one : docs) {
                                    if (AllFiles.remove(activity, treeUri, one)) {
                                        done++;
                                    } else {
                                        failed++;
                                    }
                                }
                                final int removed = done;
                                final int missed = failed;
                                activity.runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        selected.clear();
                                        selecting = false;
                                        String note = s(activity, R.string.lbl_fb_deleted) + " "
                                                + removed + " " + word(activity, removed,
                                                R.string.lbl_fb_item, R.string.lbl_fb_items);
                                        if (missed > 0) {
                                            note += "  \u00b7  "
                                                    + s(activity, R.string.lbl_fb_failed, missed);
                                        }
                                        Toast.makeText(activity, note, Toast.LENGTH_LONG).show();
                                        paint(activity, content, "");
                                    }
                                });
                            }
                        }).start();
                    }
                });
    }

    private void details(Activity activity, Uri treeUri, AllFiles.Doc doc) {
        String mime = MediaFile.mime(doc.name);
        String type = "application/octet-stream".equals(mime) ? "unknown" : mime;
        String ext = MediaFile.extension(doc.name).toUpperCase(Locale.US);
        String format = ext.length() == 0 ? "none" : ext;
        String changed = doc.mtime > 0
                ? DateFormat.format("d MMM yyyy, HH:mm", doc.mtime).toString() : "";
        String body = s(activity, R.string.lbl_fb_details_body, FileOpen.size(doc.size), type, format,
                AllFiles.displayPath(activity, treeUri, doc.id), changed);
        Menus.message(activity, doc.name, body);
    }

    private void rename(final Activity activity, final LinearLayout content,
            final AllFiles.Doc doc) {
        final Uri treeUri = Uri.parse(tree);
        String base = doc.name;
        int dot = doc.dir ? -1 : base.lastIndexOf('.');
        final String extension = dot > 0 ? base.substring(dot) : "";
        String stem = dot > 0 ? base.substring(0, dot) : base;
        Menus.prompt(activity, s(activity, doc.dir ? R.string.lbl_fb_rename_folder
                        : R.string.lbl_fb_rename_file), s(activity, R.string.lbl_fb_new_name), stem,
                s(activity, R.string.lbl_fb_rename), new Menus.Text() {
                    @Override
                    public void done(String value) {
                        String clean = value == null ? "" : value.trim();
                        if (clean.length() == 0) {
                            return;
                        }
                        String target = clean + extension;
                        if (target.equals(doc.name)) {
                            return;
                        }
                        if (AllFiles.child(activity, treeUri, path, target) != null) {
                            Menus.message(activity, s(activity, R.string.lbl_fb_name_here),
                                    s(activity, R.string.lbl_fb_name_here_body));
                            return;
                        }
                        boolean ok = AllFiles.rename(activity, treeUri, doc, target);
                        if (!ok) {
                            Menus.message(activity, s(activity, R.string.lbl_fb_rename_refused),
                                    s(activity, R.string.lbl_fb_rename_refused_body));
                        }
                        selected.clear();
                        selecting = false;
                        paint(activity, content, "");
                    }
                });
    }

    /** Packs the picked items into a new zip in the folder they came from. */
    private void zipSelected(final Activity activity, final LinearLayout content) {
        final List<AllFiles.Doc> items = selectedDocs();
        if (items.isEmpty()) {
            Toast.makeText(activity, R.string.lbl_fb_pick_zip, Toast.LENGTH_SHORT).show();
            return;
        }
        final Uri treeUri = Uri.parse(tree);
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(new java.util.Date());
        final String zipName = "Archive_" + stamp + ".zip";
        Toast.makeText(activity, s(activity, R.string.lbl_fb_zipping, items.size()),
                Toast.LENGTH_SHORT).show();
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                String message;
                try {
                    AllFiles.Doc made = AllFiles.zip(activity, treeUri, items, path, zipName);
                    message = made == null ? s(activity, R.string.lbl_fb_zip_failed)
                            : s(activity, R.string.lbl_fb_zip_saved, made.name);
                } catch (Throwable e) {
                    message = s(activity, R.string.lbl_fb_zip_failed);
                }
                final String note = message;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(activity, note, Toast.LENGTH_LONG).show();
                        selected.clear();
                        selecting = false;
                        paint(activity, content, "");
                    }
                });
            }
        }).start();
    }

    private void confirmDelete(final Activity activity, final LinearLayout content,
            final AllFiles.Doc doc) {
        Menus.confirm(activity, s(activity, R.string.lbl_fb_delete_file_title, doc.name),
                s(activity, doc.dir ? R.string.lbl_fb_delete_folder_body
                        : R.string.lbl_fb_delete_file_body), s(activity, R.string.lbl_fb_delete),
                new Runnable() {
                    @Override
                    public void run() {
                        boolean ok = AllFiles.remove(activity, Uri.parse(tree), doc);
                        if (!ok) {
                            Menus.message(activity, s(activity, R.string.lbl_fb_delete_refused),
                                    s(activity, R.string.lbl_fb_delete_refused_body));
                        }
                        paint(activity, content, "");
                    }
                });
    }

    // ---------------------------------------------------------------- data

    private void sortFiles(Activity activity, List<AllFiles.Doc> files) {
        final int mode = MediaItem.sortMode(activity);
        java.util.Collections.sort(files, new java.util.Comparator<AllFiles.Doc>() {
            @Override
            public int compare(AllFiles.Doc a, AllFiles.Doc b) {
                switch (mode) {
                    case MediaItem.SORT_SIZE:
                        return Long.compare(b.size, a.size);
                    case MediaItem.SORT_NEWEST:
                        return Long.compare(b.mtime, a.mtime);
                    case MediaItem.SORT_TYPE:
                        int byType = MediaFile.extension(a.name)
                                .compareToIgnoreCase(MediaFile.extension(b.name));
                        return byType != 0 ? byType : a.name.compareToIgnoreCase(b.name);
                    default:
                        return a.name.compareToIgnoreCase(b.name);
                }
            }
        });
    }

    private void search(Activity activity, Uri treeUri, String needle,
            List<AllFiles.Doc> folders, List<AllFiles.Doc> files) {
        long started = System.currentTimeMillis();
        List<String> queue = new ArrayList<String>();
        List<Integer> depths = new ArrayList<Integer>();
        queue.add(path.length() == 0 ? AllFiles.rootId(treeUri) : path);
        depths.add(0);
        int head = 0;
        int visited = 0;
        while (head < queue.size() && files.size() < 300 && folders.size() < 100
                && visited < 2000 && System.currentTimeMillis() - started < 900) {
            String dirId = queue.get(head);
            int depth = depths.get(head);
            head++;
            List<AllFiles.Doc> all = AllFiles.children(activity, treeUri, dirId);
            if (all.isEmpty()) {
                continue;
            }
            visited++;
            List<AllFiles.Doc> deeper = new ArrayList<AllFiles.Doc>();
            for (AllFiles.Doc one : all) {
                String lower = one.name.toLowerCase(Locale.US);
                if (one.dir) {
                    if (lower.contains(needle) && folders.size() < 100) {
                        folders.add(one);
                    }
                    if (depth < 12) {
                        deeper.add(one);
                    }
                } else if (lower.contains(needle) && files.size() < 300) {
                    files.add(one);
                }
            }
            AllFiles.sortDocs(deeper);
            for (AllFiles.Doc one : deeper) {
                queue.add(one.id);
                depths.add(depth + 1);
            }
        }
        java.util.Collections.sort(folders, new java.util.Comparator<AllFiles.Doc>() {
            @Override
            public int compare(AllFiles.Doc a, AllFiles.Doc b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        sortFiles(activity, files);
    }
}
