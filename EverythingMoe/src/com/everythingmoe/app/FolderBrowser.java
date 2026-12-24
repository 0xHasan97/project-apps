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

    private String path = "";
    private int limit = 80;
    private int mode;
    /** 0 is this phone, 1 is the card; each volume keeps its own tree. */
    private int volume;
    private boolean selecting;
    private final LinkedHashSet<String> selected = new LinkedHashSet<String>();
    /** Lets the library drop its search text once a folder is opened from the results. */
    Runnable onFolderChosen;
    /** Fixed strip at the bottom of the library; selection actions live here. */
    LinearLayout dock;
    private String lastPaintKey = "";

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
        content.addView(crumbs(activity, content, query));

        if (root == null || !root.isDirectory()) {
            messageCard(activity, content,
                    volume == 1 ? "No card found" : "This phone cannot be read",
                    "The volume is not mounted right now.");
            return;
        }
        if (!Extras.allFilesEnabled(activity)) {
            allFilesOffCard(activity, content);
            return;
        }
        if (!AllFiles.granted(activity)) {
            permissionCard(activity, content);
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
            messageCard(activity, content, searching ? "Nothing matches" : "This folder is empty",
                    searching ? "No file or folder in this volume has that name."
                            : "There are no files or folders in here.");
            return;
        }

        for (int i = 0; i < folders.size(); i++) {
            String rel = searching ? folderPaths.get(i) : relative(root, folders.get(i));
            content.addView(folderRow(activity, content, folders.get(i), rel));
        }

        int shownCount = Math.min(files.size(), limit);
        for (int i = 0; i < shownCount; i++) {
            content.addView(fileRow(activity, content, root, files.get(i)));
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

    private File folderAt(File root) {
        File dir = path.length() == 0 ? root : new File(root, path);
        if (!dir.isDirectory()) {
            path = "";
            dir = root;
        }
        return dir;
    }

    // ------------------------------------------------------------- pieces

    private View crumbs(final Activity activity, final LinearLayout content,
            final String query) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        TextView root = Ui.label(activity, volume == 1 ? "Card" : "This phone", 11.5f,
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

    private void allFilesOffCard(final Activity activity, LinearLayout content) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16),
                Ui.dp(activity, 16));
        card.addView(Ui.label(activity, R.string.lbl_all_files_access_is, 15f, Ui.TEXT, true));
        TextView note = Ui.label(activity, "This folder browser walks the whole disk only after you "
                + "turn it on in Settings \u2192 Privacy \u2192 All files access. In the meantime the "
                + "Files screen can open folders with Android's system folder picker, with no "
                + "broad permission.", 11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 12));
        card.addView(note);
        TextView settings = Ui.label(activity, R.string.lbl_open_privacy_settings, 12f, Ui.ON_ACCENT, true);
        settings.setGravity(Gravity.CENTER);
        settings.setBackground(Ui.rounded(activity, Ui.ACCENT, Ui.ACCENT, 10f));
        settings.setPadding(0, Ui.dp(activity, 12), 0, Ui.dp(activity, 12));
        settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                activity.startActivity(new android.content.Intent(activity, SettingsActivity.class));
            }
        });
        card.addView(settings, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView saf = Ui.label(activity, R.string.lbl_use_system_folder_picker, 12f, Ui.ACCENT, true);
        saf.setGravity(Gravity.CENTER);
        saf.setPadding(0, Ui.dp(activity, 12), 0, Ui.dp(activity, 4));
        saf.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                activity.startActivity(new android.content.Intent(activity, MediaFilesActivity.class));
            }
        });
        card.addView(saf, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(card);
    }

    private void permissionCard(final Activity activity, LinearLayout content) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16),
                Ui.dp(activity, 16));
        card.addView(Ui.label(activity, R.string.lbl_show_every_folder_and, 15f, Ui.TEXT, true));
        TextView note = Ui.label(activity, "Android hides most folders from an app until it "
                + "has All files access. Allow it once and this phone and the card show "
                + "every folder and every file, even empty ones.", 11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 12));
        card.addView(note);
        TextView allow = Ui.label(activity, R.string.lbl_allow_all_files_access, 12f, Ui.ON_ACCENT, true);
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
            final List<File> entries) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(Ui.rounded(activity, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        bar.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12),
                Ui.dp(activity, 10));

        LinearLayout first = new LinearLayout(activity);
        first.setOrientation(LinearLayout.HORIZONTAL);
        first.setGravity(Gravity.CENTER_VERTICAL);
        first.addView(Ui.label(activity, selected.size() + " selected", 12f, Ui.ACCENT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView all = Ui.label(activity, R.string.lbl_select_all, 12f, Ui.ACCENT, true);
        all.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10),
                Ui.dp(activity, 4));
        all.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (File one : entries) {
                    selected.add(one.getAbsolutePath());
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
        addPill(activity, second, "Rename", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<File> chosen = selectedFiles();
                if (chosen.size() != 1) {
                    Toast.makeText(activity, "Select one file or folder to rename",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                rename(activity, content, chosen.get(0));
            }
        }, 0);
        addPill(activity, second, "Move to\u2026", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                transfer(activity, content, selectedFiles(), true);
            }
        }, Ui.dp(activity, 8));
        addPill(activity, second, "Copy to\u2026", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                transfer(activity, content, selectedFiles(), false);
            }
        }, Ui.dp(activity, 8));
        addPill(activity, second, "Zip", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                zipSelected(activity, content);
            }
        }, Ui.dp(activity, 8));
        addPill(activity, second, "Delete", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                deleteSelected(activity, content, selectedFiles());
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
            final File dir, final String rel) {
        final String abs = dir.getAbsolutePath();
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
            TextView check = Ui.label(activity, on ? "\u2713" : "", 13f,
                    on ? Ui.ON_ACCENT : Ui.TEXT_DIM, true);
            check.setGravity(Gravity.CENTER);
            check.setBackground(Ui.rounded(activity,
                    on ? Ui.ACCENT : Ui.SURFACE_ALT,
                    on ? Ui.ACCENT : Ui.STROKE, 7f));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    Ui.dp(activity, 26), Ui.dp(activity, 26));
            cp.rightMargin = Ui.dp(activity, 9);
            row.addView(check, cp);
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
        TextView name = Ui.label(activity, dir.getName(), 13f, Ui.TEXT, false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        File[] kids = null;
        try {
            kids = dir.listFiles();
        } catch (Throwable ignored) {
        }
        int count = kids == null ? 0 : kids.length;
        long bytes = 0;
        if (kids != null) {
            for (File kid : kids) {
                if (kid.isFile()) {
                    bytes += kid.length();
                }
            }
        }
        texts.addView(Ui.label(activity, count + (count == 1 ? " item" : " items")
                + "  \u00b7  " + FileOpen.size(bytes), 10f, Ui.HINT, false));
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = Ui.label(activity, R.string.lbl_sym_203a, 15f, Ui.HINT, false);
        arrow.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 8), Ui.dp(activity, 8),
                Ui.dp(activity, 8));
        arrow.setContentDescription("Open folder");
        arrow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openFolder(activity, content, rel);
            }
        });
        row.addView(arrow);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selecting) {
                    toggle(abs);
                    paint(activity, content, "");
                } else {
                    openFolder(activity, content, rel);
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

    private void openFolder(Activity activity, LinearLayout content, String rel) {
        if (onFolderChosen != null) {
            onFolderChosen.run();
        }
        path = rel;
        limit = 80;
        paint(activity, content, "");
    }

    private View fileRow(final Activity activity, final LinearLayout content,
            final File root, final File entry) {
        final String abs = entry.getAbsolutePath();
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
            TextView check = Ui.label(activity, on ? "\u2713" : "", 13f,
                    on ? Ui.ON_ACCENT : Ui.TEXT_DIM, true);
            check.setGravity(Gravity.CENTER);
            check.setBackground(Ui.rounded(activity,
                    on ? Ui.ACCENT : Ui.SURFACE_ALT,
                    on ? Ui.ACCENT : Ui.STROKE, 7f));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    Ui.dp(activity, 26), Ui.dp(activity, 26));
            cp.rightMargin = Ui.dp(activity, 9);
            row.addView(check, cp);
        }

        String extension = extensionOf(entry.getName());
        TextView badge = Ui.label(activity, extension, 9f, Ui.TEXT_DIM, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.rounded(activity, Ui.SURFACE_ALT, Ui.STROKE, 7f));
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(activity, 44),
                Ui.dp(activity, 30)));

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(activity, 10), 0, 0, 0);
        TextView name = Ui.label(activity, entry.getName(), 12.5f, Ui.TEXT, false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        File parent = entry.getParentFile();
        String where = parent == null ? "" : relative(root, parent);
        String detail = FileOpen.size(entry.length())
                + (entry.lastModified() > 0 ? "  \u00b7  " + DateFormat.format(
                "d MMM", entry.lastModified()) : "")
                + (where.length() > 0 ? "  \u00b7  " + where : "");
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
            more.setContentDescription("File options");
            more.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    actions(activity, content, entry);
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
                } else {
                    FileOpen.open(activity, entry);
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

    private void toggle(String abs) {
        if (!selected.remove(abs)) {
            selected.add(abs);
        }
    }

    private List<File> selectedFiles() {
        List<File> out = new ArrayList<File>();
        for (String one : selected) {
            out.add(new File(one));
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

    private void actions(final Activity activity, final LinearLayout content, final File file) {
        Menus.sheet(activity, file.getName(), new String[]{"Open", "Move to\u2026",
                "Copy to\u2026", "Details", "Rename", "Delete"}, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    FileOpen.open(activity, file);
                } else if (which == 1) {
                    List<File> one = new ArrayList<File>();
                    one.add(file);
                    transfer(activity, content, one, true);
                } else if (which == 2) {
                    List<File> one = new ArrayList<File>();
                    one.add(file);
                    transfer(activity, content, one, false);
                } else if (which == 3) {
                    details(activity, file);
                } else if (which == 4) {
                    rename(activity, content, file);
                } else if (which == 5) {
                    confirmDelete(activity, content, file);
                }
            }
        });
    }

    private void transfer(final Activity activity, final LinearLayout content,
            final List<File> files, final boolean move) {
        if (files.isEmpty()) {
            Toast.makeText(activity, "Select a file or folder first", Toast.LENGTH_SHORT).show();
            return;
        }
        File firstFolder = files.get(0).getParentFile();
        File start = firstFolder != null && firstFolder.isDirectory() ? firstFolder
                : AllFiles.phoneRoot();
        String title = (move ? "Move " : "Copy ")
                + (files.size() == 1 ? files.get(0).getName() : files.size() + " items");
        FolderPicker.show(activity, title, move ? "Move here" : "Copy here", start,
                new FolderPicker.Picked() {
                    @Override
                    public void at(final File destination) {
                        Bg.thread(new Runnable() {
                            @Override
                            public void run() {
                                int done = 0;
                                int skipped = 0;
                                String dst = destination.getAbsolutePath();
                                for (File one : files) {
                                    File target = new File(destination, one.getName());
                                    if (target.getAbsolutePath().equals(one.getAbsolutePath())) {
                                        skipped++;
                                        continue;
                                    }
                                    // Never copy or move a folder into itself or its own subtree.
                                    String src = one.getAbsolutePath();
                                    if (one.isDirectory()
                                            && (dst.equals(src) || dst.startsWith(src + "/"))) {
                                        skipped++;
                                        continue;
                                    }
                                    if (target.exists()) {
                                        skipped++;
                                        continue;
                                    }
                                    boolean ok = move ? FileOps.move(one, target)
                                            : FileOps.copy(one, target);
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
                                        String verb = move ? "Moved " : "Copied ";
                                        String note = verb + finished
                                                + (finished == 1 ? " item" : " items");
                                        if (missed > 0) {
                                            note += "  \u00b7  " + missed + " skipped";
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

    private void deleteSelected(final Activity activity, final LinearLayout content,
            final List<File> files) {
        if (files.isEmpty()) {
            Toast.makeText(activity, "Select a file or folder first", Toast.LENGTH_SHORT).show();
            return;
        }
        Menus.confirm(activity, "Delete " + files.size()
                        + (files.size() == 1 ? " item" : " items") + "?",
                "The selected items are removed from the "
                        + (volume == 1 ? "card." : "phone."), "Delete", new Runnable() {
                    @Override
                    public void run() {
                        Bg.thread(new Runnable() {
                            @Override
                            public void run() {
                                int done = 0;
                                int failed = 0;
                                for (File one : files) {
                                    if (FileOps.delete(one)) {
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
                                        String note = "Deleted " + removed
                                                + (removed == 1 ? " item" : " items");
                                        if (missed > 0) {
                                            note += "  \u00b7  " + missed + " failed";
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

    private void details(Activity activity, File file) {
        StringBuilder body = new StringBuilder();
        body.append("Size  ").append(FileOpen.size(file.length())).append("\n");
        String mime = MediaFile.mime(file.getName());
        body.append("Type  ").append("application/octet-stream".equals(mime) ? "unknown" : mime)
                .append("\n");
        String ext = MediaFile.extension(file.getName()).toUpperCase(Locale.US);
        body.append("Format  ").append(ext.length() == 0 ? "none" : ext).append("\n");
        body.append("Where  ").append(file.getAbsolutePath()).append("\n");
        if (file.lastModified() > 0) {
            body.append("Changed  ").append(DateFormat.format("d MMM yyyy, HH:mm",
                    file.lastModified()));
        }
        Menus.message(activity, file.getName(), body.toString());
    }

    private void rename(final Activity activity, final LinearLayout content, final File file) {
        final boolean folder = file.isDirectory();
        String base = file.getName();
        int dot = folder ? -1 : base.lastIndexOf('.');
        final String extension = dot > 0 ? base.substring(dot) : "";
        String stem = dot > 0 ? base.substring(0, dot) : base;
        Menus.prompt(activity, folder ? "Rename folder" : "Rename file", "New name", stem,
                "Rename", new Menus.Text() {
                    @Override
                    public void done(String value) {
                        String clean = value == null ? "" : value.trim();
                        if (clean.length() == 0) {
                            return;
                        }
                        File target = new File(file.getParentFile(), clean + extension);
                        if (target.getAbsolutePath().equals(file.getAbsolutePath())) {
                            return;
                        }
                        if (target.exists()) {
                            Menus.message(activity, "That name is already here",
                                    "Another file or folder in this folder already has "
                                            + "that name.");
                            return;
                        }
                        boolean ok;
                        try {
                            ok = file.renameTo(target);
                        } catch (Throwable e) {
                            ok = false;
                        }
                        if (!ok) {
                            Menus.message(activity, "Android refused the rename",
                                    "It could not be renamed here.");
                        }
                        selected.clear();
                        selecting = false;
                        paint(activity, content, "");
                    }
                });
    }

    /** Packs the picked items into a new zip in the folder they came from. */
    private void zipSelected(final Activity activity, final LinearLayout content) {
        final List<File> items = selectedFiles();
        if (items.isEmpty()) {
            Toast.makeText(activity, "Select files or folders to zip", Toast.LENGTH_SHORT).show();
            return;
        }
        File first = items.get(0);
        File parent = first.getParentFile();
        for (File one : items) {
            if (parent == null || one.getParentFile() == null
                    || !parent.getAbsolutePath().equals(one.getParentFile().getAbsolutePath())) {
                Toast.makeText(activity, "Select items from the same folder to zip",
                        Toast.LENGTH_SHORT).show();
                return;
            }
        }
        if (parent == null) {
            Toast.makeText(activity, "Could not write next to these files",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String base = "Archive";
        String stamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(new java.util.Date());
        File target = new File(parent, base + "_" + stamp + ".zip");
        int n = 1;
        while (target.exists()) {
            target = new File(parent, base + "_" + stamp + "_" + n + ".zip");
            n++;
        }
        try {
            Archives.zip(items, target);
            Toast.makeText(activity, "Saved " + target.getName() + " in this folder",
                    Toast.LENGTH_LONG).show();
        } catch (Throwable e) {
            try {
                if (target.exists()) {
                    target.delete();
                }
            } catch (Throwable ignored) {
            }
            Toast.makeText(activity, "Could not create the zip", Toast.LENGTH_SHORT).show();
        }
        selected.clear();
        selecting = false;
        paint(activity, content, "");
    }

    private void confirmDelete(final Activity activity, final LinearLayout content,
            final File file) {
        Menus.confirm(activity, "Delete " + file.getName(),
                (file.isDirectory()
                        ? "The folder and everything inside it is removed from the "
                        : "The file is removed from the ")
                        + (volume == 1 ? "card." : "phone."),
                "Delete", new Runnable() {
                    @Override
                    public void run() {
                        boolean ok;
                        try {
                            ok = FileOps.delete(file);
                        } catch (Throwable e) {
                            ok = false;
                        }
                        if (!ok) {
                            Menus.message(activity, "Android refused the delete",
                                    "It could not be deleted here.");
                        }
                        paint(activity, content, "");
                    }
                });
    }

    // ---------------------------------------------------------------- data

    private static String relative(File root, File target) {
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
