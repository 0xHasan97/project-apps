package com.everythingmoe.app;

import android.app.Activity;
import android.text.format.DateFormat;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Actions of FolderBrowser: row menu, copy, move, delete, zip, rename and details. */
final class FolderBrowserActions {

    private final FolderBrowser host;

    FolderBrowserActions(FolderBrowser host) {
        this.host = host;
    }

    // ------------------------------------------------------------ actions

    void actions(final Activity activity, final LinearLayout content, final File file) {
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

    void transfer(final Activity activity, final LinearLayout content,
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
                                        host.selected.clear();
                                        host.selecting = false;
                                        String verb = move ? "Moved " : "Copied ";
                                        String note = verb + finished
                                                + (finished == 1 ? " item" : " items");
                                        if (missed > 0) {
                                            note += "  \u00b7  " + missed + " skipped";
                                        }
                                        Toast.makeText(activity, note, Toast.LENGTH_LONG).show();
                                        host.paint(activity, content, "");
                                    }
                                });
                            }
                        }).start();
                    }
                });
    }

    void deleteSelected(final Activity activity, final LinearLayout content,
            final List<File> files) {
        if (files.isEmpty()) {
            Toast.makeText(activity, "Select a file or folder first", Toast.LENGTH_SHORT).show();
            return;
        }
        Menus.confirm(activity, "Delete " + files.size()
                        + (files.size() == 1 ? " item" : " items") + "?",
                "The selected items are removed from the "
                        + (host.volume == 1 ? "card." : "phone."), "Delete", new Runnable() {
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
                                        host.selected.clear();
                                        host.selecting = false;
                                        String note = "Deleted " + removed
                                                + (removed == 1 ? " item" : " items");
                                        if (missed > 0) {
                                            note += "  \u00b7  " + missed + " failed";
                                        }
                                        Toast.makeText(activity, note, Toast.LENGTH_LONG).show();
                                        host.paint(activity, content, "");
                                    }
                                });
                            }
                        }).start();
                    }
                });
    }

    void details(Activity activity, File file) {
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

    void rename(final Activity activity, final LinearLayout content, final File file) {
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
                        host.selected.clear();
                        host.selecting = false;
                        host.paint(activity, content, "");
                    }
                });
    }

    /** Packs the picked items into a new zip in the folder they came from. */
    void zipSelected(final Activity activity, final LinearLayout content) {
        final List<File> items = host.selectedFiles();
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
        host.selected.clear();
        host.selecting = false;
        host.paint(activity, content, "");
    }

    void confirmDelete(final Activity activity, final LinearLayout content,
            final File file) {
        Menus.confirm(activity, "Delete " + file.getName(),
                (file.isDirectory()
                        ? "The folder and everything inside it is removed from the "
                        : "The file is removed from the ")
                        + (host.volume == 1 ? "card." : "phone."),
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
                        host.paint(activity, content, "");
                    }
                });
    }
}
