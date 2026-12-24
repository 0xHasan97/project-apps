package com.everythingmoe.app;

import android.app.Activity;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.Locale;

/** Cards, rows and the selection bar of FolderBrowser. */
final class FolderBrowserViews {

    private final FolderBrowser host;

    FolderBrowserViews(FolderBrowser host) {
        this.host = host;
    }

    // ------------------------------------------------------------- pieces

    View crumbs(final Activity activity, final LinearLayout content,
            final String query) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        TextView root = Ui.label(activity, host.volume == 1 ? "Card" : "This phone", 11.5f,
                host.path.length() == 0 ? Ui.TEXT : Ui.ACCENT, host.path.length() == 0);
        root.setPadding(0, Ui.dp(activity, 4), Ui.dp(activity, 4), Ui.dp(activity, 4));
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (host.onFolderChosen != null) {
                    host.onFolderChosen.run();
                }
                host.path = "";
                host.limit = 80;
                host.paint(activity, content, "");
            }
        });
        bar.addView(root);

        if (host.path.length() > 0) {
            StringBuilder acc = new StringBuilder();
            String[] parts = host.path.split("/");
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
                        if (host.onFolderChosen != null) {
                            host.onFolderChosen.run();
                        }
                        host.path = target;
                        host.limit = 80;
                        host.paint(activity, content, "");
                    }
                });
                bar.addView(step);
            }
        }
        return bar;
    }

    void messageCard(Activity activity, LinearLayout content, String title, String body) {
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

    void allFilesOffCard(final Activity activity, LinearLayout content) {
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

    void permissionCard(final Activity activity, LinearLayout content) {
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

    View selectionBar(final Activity activity, final LinearLayout content,
            final List<File> entries) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(Ui.rounded(activity, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        bar.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8), Ui.dp(activity, 12),
                Ui.dp(activity, 10));

        LinearLayout first = new LinearLayout(activity);
        first.setOrientation(LinearLayout.HORIZONTAL);
        first.setGravity(Gravity.CENTER_VERTICAL);
        first.addView(Ui.label(activity, host.selected.size() + " selected", 12f, Ui.ACCENT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView all = Ui.label(activity, R.string.lbl_select_all, 12f, Ui.ACCENT, true);
        all.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10),
                Ui.dp(activity, 4));
        all.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (File one : entries) {
                    host.selected.add(one.getAbsolutePath());
                }
                host.paint(activity, content, "");
            }
        });
        first.addView(all);
        TextView none = Ui.label(activity, R.string.lbl_none, 12f, Ui.TEXT_DIM, true);
        none.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10),
                Ui.dp(activity, 4));
        none.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.selected.clear();
                host.paint(activity, content, "");
            }
        });
        first.addView(none);
        TextView cancel = Ui.label(activity, R.string.lbl_cancel, 12f, Ui.TEXT_DIM, true);
        cancel.setPadding(Ui.dp(activity, 4), Ui.dp(activity, 4), Ui.dp(activity, 4),
                Ui.dp(activity, 4));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.selecting = false;
                host.selected.clear();
                host.paint(activity, content, "");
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
                List<File> chosen = host.selectedFiles();
                if (chosen.size() != 1) {
                    Toast.makeText(activity, "Select one file or folder to rename",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                host.acts.rename(activity, content, chosen.get(0));
            }
        }, 0);
        addPill(activity, second, "Move to\u2026", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.acts.transfer(activity, content, host.selectedFiles(), true);
            }
        }, Ui.dp(activity, 8));
        addPill(activity, second, "Copy to\u2026", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.acts.transfer(activity, content, host.selectedFiles(), false);
            }
        }, Ui.dp(activity, 8));
        addPill(activity, second, "Zip", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.acts.zipSelected(activity, content);
            }
        }, Ui.dp(activity, 8));
        addPill(activity, second, "Delete", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.acts.deleteSelected(activity, content, host.selectedFiles());
            }
        }, Ui.dp(activity, 8));
        bar.addView(second);
        return bar;
    }

    void addPill(Activity activity, LinearLayout row, String text,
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

    View folderRow(final Activity activity, final LinearLayout content,
            final File dir, final String rel) {
        final String abs = dir.getAbsolutePath();
        boolean on = host.selected.contains(abs);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(activity,
                host.selecting && on ? Ui.SURFACE_ALT : Ui.SURFACE,
                host.selecting && on ? Ui.ACCENT : Ui.STROKE, 12f));
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 8),
                Ui.dp(activity, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(activity, 7);
        row.setLayoutParams(lp);

        if (host.selecting) {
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
                if (host.selecting) {
                    host.toggle(abs);
                    host.paint(activity, content, "");
                } else {
                    openFolder(activity, content, rel);
                }
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!host.selecting) {
                    host.selecting = true;
                    host.selected.clear();
                }
                host.toggle(abs);
                host.paint(activity, content, "");
                return true;
            }
        });
        return row;
    }

    void openFolder(Activity activity, LinearLayout content, String rel) {
        if (host.onFolderChosen != null) {
            host.onFolderChosen.run();
        }
        host.path = rel;
        host.limit = 80;
        host.paint(activity, content, "");
    }

    View fileRow(final Activity activity, final LinearLayout content,
            final File root, final File entry) {
        final String abs = entry.getAbsolutePath();
        boolean on = host.selected.contains(abs);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.rounded(activity,
                host.selecting && on ? Ui.SURFACE_ALT : Ui.SURFACE,
                host.selecting && on ? Ui.ACCENT : Ui.STROKE, 12f));
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 8),
                Ui.dp(activity, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(activity, 7);
        row.setLayoutParams(lp);

        if (host.selecting) {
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

        String extension = FolderBrowser.extensionOf(entry.getName());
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
        String where = parent == null ? "" : host.relative(root, parent);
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

        if (!host.selecting) {
            TextView more = Ui.label(activity, R.string.lbl_sym_22ee, 16f, Ui.TEXT_DIM, false);
            more.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 4), Ui.dp(activity, 10),
                    Ui.dp(activity, 4));
            more.setContentDescription("File options");
            more.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.acts.actions(activity, content, entry);
                }
            });
            row.addView(more);
        }

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (host.selecting) {
                    host.toggle(abs);
                    host.paint(activity, content, "");
                } else {
                    FileOpen.open(activity, entry);
                }
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!host.selecting) {
                    host.selecting = true;
                    host.selected.clear();
                }
                host.toggle(abs);
                host.paint(activity, content, "");
                return true;
            }
        });
        return row;
    }
}
