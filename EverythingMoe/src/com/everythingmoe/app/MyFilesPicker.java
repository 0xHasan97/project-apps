package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Environment;
import android.os.StatFs;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The folder picker screen of My Files: device list, folder list and the bottom
 * paste button. State stays in the host activity; this class only builds views.
 * The file picker mode (PICK_FILES) lists files with type filters and sends the
 * chosen paths back to the caller (Wi-Fi file transfer) through the activity result.
 */
final class MyFilesPicker {

    private static final String[] TYPE_LABELS = {"All", "Photos", "Videos", "Audio", "Docs"};
    private static final String[] TYPE_KEYS = {"all", "image", "video", "audio", "doc"};

    private final MyFilesActivity host;
    private String typeFilter = "all";

    MyFilesPicker(MyFilesActivity host) {
        this.host = host;
    }

    File root(int vol) {
        return vol == 1 ? AllFiles.cardRoot(host) : AllFiles.phoneRoot();
    }

    /** Starts the file picker when the caller asked for it with the pickFiles extra. */
    void prepare(Intent intent) {
        if (intent == null || !intent.getBooleanExtra("pickFiles", false)) {
            return;
        }
        host.pickerStage = MyFilesActivity.PICK_FILES;
        host.pickerVolume = intent.getIntExtra("pickVolume", 0) == 1 ? 1 : 0;
        File start = root(host.pickerVolume);
        if (start == null || !start.isDirectory()) {
            host.pickerVolume = 0;
            start = root(0);
        }
        host.pickerDir = start;
        host.pickerMove = false;
        host.pickerExtract = false;
        host.selecting = true;
        host.selected.clear();
        typeFilter = "all";
        if (start == null || !start.isDirectory()) {
            Toast.makeText(host, "Turn on all files access to pick files",
                    Toast.LENGTH_LONG).show();
        }
    }

    private static String typeOf(File file) {
        String name = file == null ? "" : file.getName();
        return name;
    }

    private boolean matchesType(File file) {
        if ("all".equals(typeFilter)) {
            return true;
        }
        String name = typeOf(file);
        if ("image".equals(typeFilter)) {
            return MyFilesUtil.isImageName(name);
        }
        if ("video".equals(typeFilter)) {
            return MediaFile.isVideo(name);
        }
        if ("audio".equals(typeFilter)) {
            return MediaFile.isAudio(name);
        }
        if ("doc".equals(typeFilter)) {
            return MyFilesUtil.isDocName(name);
        }
        return true;
    }

    void buildRows() {
        host.rows = new ArrayList<MyFilesActivity.Row>();
        if (host.pickerDir == null || !host.pickerDir.isDirectory()) {
            return;
        }
        File[] kids = null;
        try {
            kids = host.pickerDir.listFiles();
        } catch (Throwable bad) {
        }
        if (host.pickerStage == MyFilesActivity.PICK_FILES) {
            List<File> dirs = new ArrayList<File>();
            List<File> files = new ArrayList<File>();
            if (kids != null) {
                for (File kid : kids) {
                    if (kid == null || kid.getName().startsWith(".")) {
                        continue;
                    }
                    if (kid.isDirectory()) {
                        dirs.add(kid);
                    } else if (kid.isFile() && matchesType(kid)) {
                        files.add(kid);
                    }
                }
            }
            Collections.sort(dirs, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            Collections.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            for (File folder : dirs) {
                host.rows.add(host.folderRow(folder));
            }
            for (File file : files) {
                MyFilesActivity.Row r = new MyFilesActivity.Row();
                r.type = MyFilesActivity.ROW_FILE;
                r.key = "f:" + file.getAbsolutePath();
                r.name = file.getName();
                r.path = file.getAbsolutePath();
                r.file = file;
                r.size = file.length();
                r.date = file.lastModified();
                r.mime = MediaFile.mime(file.getName());
                host.rows.add(r);
            }
            return;
        }
        List<File> dirs = new ArrayList<File>();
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
            host.rows.add(host.folderRow(folder));
        }
    }

    void draw() {
        if (host.pickerStage == MyFilesActivity.PICK_FILES) {
            drawFiles();
            return;
        }
        if (host.pickerStage == MyFilesActivity.PICK_DEVICE) {
            host.content.addView(pickerTop("Cancel", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.cancelPicker();
                }
            }, "Select device", null, null));
            long total = 0;
            long free = 0;
            try {
                StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
                total = stat.getTotalBytes();
                free = stat.getAvailableBytes();
            } catch (Throwable bad) {
            }
            host.content.addView(deviceRow(0, "All files", MyFilesArt.PHONE, MyFilesArt.BLUE,
                    MyFilesUtil.freeLine(free, total)));
            File cardRoot = AllFiles.cardRoot(host);
            if (cardRoot != null) {
                long cTotal = 0;
                long cFree = 0;
                try {
                    StatFs stat = new StatFs(cardRoot.getAbsolutePath());
                    cTotal = stat.getTotalBytes();
                    cFree = stat.getAvailableBytes();
                } catch (Throwable bad) {
                }
                if (cTotal > 0) {
                    host.content.addView(deviceRow(1, "SD card", MyFilesArt.SD, 0xFF8E98A6,
                            MyFilesUtil.freeLine(cFree, cTotal)));
                }
            }
            return;
        }
        host.content.addView(pickerTop("Back", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.goBack();
            }
        }, pickerTitle(), "Create", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.newFolder();
            }
        }));
        host.content.addView(host.pickerCrumbBar());
        if (host.rows.isEmpty()) {
            host.content.addView(host.emptyCard("This folder is empty",
                    "Choose another folder or paste here."));
        } else {
            host.paintList(host.rows, new MyFilesActivity.TileMaker() {
                @Override
                public View make(MyFilesActivity.Row row, int index, int cell) {
                    return host.tiles.listRow(row);
                }
            });
        }
    }

    /** File picker: type chips, breadcrumb, folders and matching files with checkboxes. */
    private void drawFiles() {
        final File cardRoot = AllFiles.cardRoot(host);
        String right = cardRoot == null ? null : (host.pickerVolume == 1 ? "Internal" : "SD card");
        View.OnClickListener switchVolume = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.pickerVolume = host.pickerVolume == 1 ? 0 : 1;
                File next = root(host.pickerVolume);
                if (next == null || !next.isDirectory()) {
                    host.pickerVolume = host.pickerVolume == 1 ? 0 : 1;
                    next = root(host.pickerVolume);
                }
                host.pickerDir = next;
                host.render();
                host.scroll.scrollTo(0, 0);
            }
        };
        host.content.addView(pickerTop("Cancel", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closePicked(false);
            }
        }, "Pick files", right, right == null ? null : switchVolume));
        host.content.addView(typeRow());
        host.content.addView(host.pickerCrumbBar());
        if (host.rows.isEmpty()) {
            host.content.addView(host.emptyCard("No files here",
                    "Choose another folder or change the type."));
        } else {
            host.paintList(host.rows, new MyFilesActivity.TileMaker() {
                @Override
                public View make(MyFilesActivity.Row row, int index, int cell) {
                    return host.tiles.listRow(row);
                }
            });
        }
    }

    private View typeRow() {
        HorizontalScrollView scroll = new HorizontalScrollView(host);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setPadding(Ui.dp(host, 12), Ui.dp(host, 2), Ui.dp(host, 12), Ui.dp(host, 8));
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < TYPE_LABELS.length; i++) {
            final String key = TYPE_KEYS[i];
            boolean active = key.equals(typeFilter);
            TextView chip = host.serif(TYPE_LABELS[i], 12f, active ? Color.WHITE : Ui.TEXT, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(Ui.rounded(host, active ? MyFilesArt.BLUE : Ui.SURFACE_ALT,
                    active ? MyFilesArt.BLUE : Ui.STROKE, 12f));
            chip.setPadding(Ui.dp(host, 12), Ui.dp(host, 7), Ui.dp(host, 12), Ui.dp(host, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(host, 8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!key.equals(typeFilter)) {
                        typeFilter = key;
                        host.render();
                        host.scroll.scrollTo(0, 0);
                    }
                }
            });
            row.addView(chip);
        }
        scroll.addView(row);
        return scroll;
    }

    /** Tap in the file picker: a folder opens, a file toggles its checkbox. */
    void click(MyFilesActivity.Row r) {
        if (r == null) {
            return;
        }
        if (r.type == MyFilesActivity.ROW_FOLDER && r.file != null) {
            host.pickerDir = r.file;
            host.render();
            host.scroll.scrollTo(0, 0);
            return;
        }
        if (r.file != null && !r.folder) {
            if (!host.selected.remove(r.key)) {
                host.selected.add(r.key);
            }
            FrameLayout box = host.checkBoxes.get(r.key);
            if (box != null) {
                host.paintCheckBox(box, host.selected.contains(r.key));
            }
            drawDock();
        }
    }

    /** Back in the file picker: up one folder, or cancel at the storage root. */
    void back() {
        File base = root(host.pickerVolume);
        if (host.pickerDir != null && base != null && !host.pickerDir.equals(base)
                && MyFilesUtil.isInside(host.pickerDir, base)) {
            host.pickerDir = host.pickerDir.getParentFile();
            host.render();
            host.scroll.scrollTo(0, 0);
            return;
        }
        closePicked(false);
    }

    private int selectedCount() {
        int count = 0;
        for (MyFilesActivity.Row r : host.rows) {
            if (r.type == MyFilesActivity.ROW_FILE && r.file != null
                    && host.selected.contains(r.key)) {
                count++;
            }
        }
        return count;
    }

    private void closePicked(boolean picked) {
        Intent data = new Intent();
        if (picked) {
            ArrayList<String> paths = new ArrayList<String>();
            for (MyFilesActivity.Row r : host.rows) {
                if (r.type == MyFilesActivity.ROW_FILE && r.file != null
                        && host.selected.contains(r.key)) {
                    paths.add(r.file.getAbsolutePath());
                }
            }
            data.putStringArrayListExtra("paths", paths);
        }
        host.setResult(picked ? Activity.RESULT_OK : Activity.RESULT_CANCELED, data);
        host.finish();
    }

    String pickerTitle() {
        File base = root(host.pickerVolume);
        if (host.pickerDir == null || (base != null && host.pickerDir.equals(base))) {
            return host.pickerVolume == 1 ? "SD card" : "All files";
        }
        return host.pickerDir.getName();
    }


    View pickerTop(String left, View.OnClickListener leftClick,
                           String title, String right, View.OnClickListener rightClick) {
        FrameLayout bar = new FrameLayout(host);
        bar.setPadding(Ui.dp(host, 2), Ui.dp(host, 8), Ui.dp(host, 2), Ui.dp(host, 8));
        if (left != null) {
            TextView l = host.serif(left, 16f, MyFilesArt.BLUE, true);
            l.setPadding(Ui.dp(host, 10), Ui.dp(host, 8), Ui.dp(host, 10), Ui.dp(host, 8));
            l.setOnClickListener(leftClick);
            bar.addView(l, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.START | Gravity.CENTER_VERTICAL));
        }
        TextView t = host.serif(title, 19f, Ui.TEXT, true);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        bar.addView(t, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        if (right != null) {
            TextView r = host.serif(right, 16f, MyFilesArt.BLUE, true);
            r.setPadding(Ui.dp(host, 10), Ui.dp(host, 8), Ui.dp(host, 10), Ui.dp(host, 8));
            r.setOnClickListener(rightClick);
            bar.addView(r, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.END | Gravity.CENTER_VERTICAL));
        }
        return bar;
    }

    View deviceRow(final int which, String name, int glyph, int tileColor, String sub) {
        LinearLayout wrap = new LinearLayout(host);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(host, 4), Ui.dp(host, 14), Ui.dp(host, 4), Ui.dp(host, 14));
        FrameLayout box = new FrameLayout(host);
        box.setBackground(Ui.solid(host, tileColor, 10f));
        ImageView mark = MyFilesArt.mark(host, glyph, Color.WHITE, 22f);
        box.addView(mark, new FrameLayout.LayoutParams(Ui.dp(host, 22), Ui.dp(host, 22),
                Gravity.CENTER));
        row.addView(box, new LinearLayout.LayoutParams(Ui.dp(host, 38), Ui.dp(host, 38)));
        LinearLayout texts = new LinearLayout(host);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(host, 14), 0, Ui.dp(host, 6), 0);
        texts.addView(host.serif(name, 17f, Ui.TEXT, true));
        TextView subView = Ui.label(host, sub, 12f, Ui.TEXT_DIM, false);
        subView.setPadding(0, Ui.dp(host, 2), 0, 0);
        texts.addView(subView);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView chevron = MyFilesArt.mark(host, MyFilesArt.CHEVRON, Ui.TEXT_DIM, 18f);
        row.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(host, 18), Ui.dp(host, 18)));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                File root = root(which);
                if (root == null || !root.isDirectory()) {
                    Toast.makeText(host, "That storage is not on this phone",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                host.pickerVolume = which;
                host.pickerDir = root;
                host.pickerStage = MyFilesActivity.PICK_FOLDERS;
                host.render();
                host.scroll.scrollTo(0, 0);
            }
        });
        wrap.addView(row);
        wrap.addView(host.rowDivider(Ui.dp(host, 56)));
        return wrap;
    }

    void drawDock() {
        host.dock.removeAllViews();
        host.dock.setVisibility(View.VISIBLE);
        if (host.pickerStage == MyFilesActivity.PICK_FILES) {
            drawFilesDock();
            return;
        }
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(Ui.dp(host, 16), Ui.dp(host, 8), Ui.dp(host, 16), Ui.dp(host, 16));
        TextView paste = host.serif(host.pickerExtract ? "Use this folder"
                : (host.pickerMove ? "Move to here" : "Paste to here"), 16.5f, Color.WHITE, true);
        paste.setGravity(Gravity.CENTER);
        paste.setBackground(Ui.rounded(host, MyFilesArt.BLUE, MyFilesArt.BLUE, 26f));
        paste.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (host.pickerExtract) {
                    host.useExtractLocation();
                } else {
                    host.pasteClipboard();
                }
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(host, 52));
        lp.leftMargin = Ui.dp(host, 44);
        lp.rightMargin = Ui.dp(host, 44);
        box.addView(paste, lp);
        host.dock.addView(box);
    }

    private void drawFilesDock() {
        final int count = selectedCount();
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.dp(host, 18), Ui.dp(host, 8), Ui.dp(host, 18), Ui.dp(host, 16));
        TextView info = host.serif(count == 0 ? "Select files to send"
                : count + (count == 1 ? " file selected" : " files selected"),
                12.5f, Ui.TEXT_DIM, false);
        box.addView(info, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView add = host.serif("Add", 15f, Color.WHITE, true);
        add.setGravity(Gravity.CENTER);
        add.setPadding(Ui.dp(host, 24), Ui.dp(host, 10), Ui.dp(host, 24), Ui.dp(host, 10));
        add.setBackground(Ui.rounded(host, MyFilesArt.BLUE, MyFilesArt.BLUE, 22f));
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selectedCount() == 0) {
                    Toast.makeText(host, "Pick at least one file first",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                closePicked(true);
            }
        });
        box.addView(add);
        host.dock.addView(box);
    }
}
