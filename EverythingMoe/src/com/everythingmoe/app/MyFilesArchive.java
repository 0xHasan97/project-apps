package com.everythingmoe.app;

import android.net.Uri;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The archive browser actions of My Files: open, load, close and open one entry. */
final class MyFilesArchive {

    private final MyFilesActivity host;

    MyFilesArchive(MyFilesActivity host) {
        this.host = host;
    }

    File source(MyFilesActivity.Row r) {
        if (r.type == MyFilesActivity.ROW_FILE && r.file != null && r.file.isFile()) {
            return r.file;
        }
        if (r.type == MyFilesActivity.ROW_ARCH) {
            return null;
        }
        if (r.path != null && r.path.length() > 0) {
            File f = new File(r.path);
            if (f.isFile()) {
                return f;
            }
        }
        MyFilesActivity.Entry e = host.entryForRow(r);
        if (e != null) {
            if (e.path.length() > 0) {
                File f = new File(e.path);
                if (f.isFile()) {
                    return f;
                }
            }
            File base = e.card ? AllFiles.cardRoot(host) : AllFiles.phoneRoot();
            if (base != null) {
                File guess = new File(base, e.folder + e.name);
                if (guess.isFile()) {
                    return guess;
                }
            }
        }
        return null;
    }

    void open(File source, String ext) {
        if (host.screen != MyFilesActivity.SC_ARCHIVE) {
            host.archiveReturn = host.screen;
        }
        host.archiveFile = source;
        host.archiveExt = ext;
        host.archiveSub = "";
        host.archivePassword = "";
        host.archiveError = "";
        host.archiveItems = new ArrayList<Archives.Item>();
        host.selected.clear();
        host.selecting = false;
        host.query = "";
        host.searchOpen = false;
        host.closeKeyboard();
        host.screen = MyFilesActivity.SC_ARCHIVE;
        load();
    }

    void close() {
        host.screen = host.archiveReturn;
        host.archiveFile = null;
        host.archiveExt = "";
        host.archiveSub = "";
        host.archivePassword = "";
        host.archiveError = "";
        host.archiveItems = new ArrayList<Archives.Item>();
        host.archiveLoading = false;
        host.selecting = false;
        host.selected.clear();
        host.query = "";
        host.render();
        if (host.scroll != null) {
            host.scroll.scrollTo(0, 0);
        }
    }

    void askPassword(final Runnable retry) {
        Menus.prompt(host, "Password", "Archive password", "", "OK", new Menus.Text() {
            @Override
            public void done(String value) {
                if (value == null || value.length() == 0) {
                    return;
                }
                host.archivePassword = value;
                if (retry != null) {
                    retry.run();
                }
            }
        });
    }

    void load() {
        final File source = host.archiveFile;
        final String ext = host.archiveExt;
        final String password = host.archivePassword;
        if (source == null) {
            return;
        }
        host.archiveLoading = true;
        host.archiveError = "";
        host.render();
        if (host.scroll != null) {
            host.scroll.scrollTo(0, 0);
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
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (host.screen != MyFilesActivity.SC_ARCHIVE || host.archiveFile != source) {
                            return;
                        }
                        host.archiveLoading = false;
                        if (pass) {
                            host.render();
                            if (wasWrong) {
                                Toast.makeText(host, "Wrong password",
                                        Toast.LENGTH_SHORT).show();
                            }
                            askPassword(new Runnable() {
                                @Override
                                public void run() {
                                    load();
                                }
                            });
                        } else if (list == null) {
                            host.archiveError = reason;
                            host.render();
                        } else {
                            host.archiveItems = list;
                            host.render();
                            if (host.scroll != null) {
                                host.scroll.scrollTo(0, 0);
                            }
                        }
                    }
                });
            }
        }, "em-mf-archive").start();
    }

    void openEntry(final MyFilesActivity.Row r) {
        final File source = host.archiveFile;
        final String ext = host.archiveExt;
        final String password = host.archivePassword;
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
                    out = new File(host.getCacheDir(), "arch_preview");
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
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (pass) {
                            if (wasWrong) {
                                Toast.makeText(host, "Wrong password",
                                        Toast.LENGTH_SHORT).show();
                            }
                            askPassword(new Runnable() {
                                @Override
                                public void run() {
                                    openEntry(r);
                                }
                            });
                        } else if (reason.length() > 0 || target == null || !target.isFile()) {
                            Toast.makeText(host,
                                    reason.length() > 0 ? reason : "Could not open the file",
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            try {
                                FileOpen.open(host, Uri.fromFile(target),
                                        MediaFile.mime(target.getName()), target.getName(), target);
                            } catch (Throwable t) {
                                Toast.makeText(host,
                                        "No app on this phone opens this file",
                                        Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
                });
            }
        }, "em-mf-archive").start();
    }
}
