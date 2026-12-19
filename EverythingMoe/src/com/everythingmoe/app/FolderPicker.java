package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** The folder chooser a copy or a move lands in. */
final class FolderPicker {

    interface Picked {
        void at(File folder);
    }

    private FolderPicker() {
    }

    static void show(final Activity activity, String title, String action, File start,
            final Picked picked) {
        File first = start != null && start.isDirectory() ? start : AllFiles.phoneRoot();
        if (first == null) {
            return;
        }
        final File[] current = {first};

        FrameLayout shell = new FrameLayout(activity);
        shell.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 10), Ui.dp(activity, 10),
                Ui.dp(activity, 18));
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 14), Ui.dp(activity, 6),
                Ui.dp(activity, 10));
        panel.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 22f));

        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 6), Ui.dp(activity, 8),
                Ui.dp(activity, 4));
        TextView name = Ui.label(activity, title, 16f, Ui.TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        head.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.label(activity, R.string.lbl_sym_d7, 22f, Ui.TEXT_DIM, false);
        close.setPadding(Ui.dp(activity, 12), 0, Ui.dp(activity, 12), 0);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
            }
        });
        head.addView(close);
        panel.addView(head);

        final TextView where = Ui.label(activity, R.string.lbl_sym_blank, 11f, Ui.TEXT_DIM, false);
        where.setSingleLine(true);
        where.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        where.setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), Ui.dp(activity, 8));
        panel.addView(where);

        LinearLayout roots = new LinearLayout(activity);
        roots.setOrientation(LinearLayout.HORIZONTAL);
        roots.setGravity(Gravity.CENTER_VERTICAL);
        roots.setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 14), Ui.dp(activity, 6));
        final Runnable[] fill = new Runnable[1];
        roots.addView(rootChip(activity, "This phone", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                File root = AllFiles.phoneRoot();
                if (root != null && root.isDirectory()) {
                    current[0] = root;
                    fill[0].run();
                }
            }
        }));
        final File card = AllFiles.cardRoot(activity);
        if (card != null && card.isDirectory()) {
            roots.addView(rootChip(activity, "Card", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    current[0] = card;
                    fill[0].run();
                }
            }));
        }
        panel.addView(roots);

        ScrollView scroller = new ScrollView(activity);
        final LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(Ui.dp(activity, 10), 0, Ui.dp(activity, 10), 0);
        scroller.addView(rows);
        int height = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.42f);
        panel.addView(scroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height));

        final TextView choose = Ui.label(activity, action, 13f, Ui.ON_ACCENT, true);
        choose.setGravity(Gravity.CENTER);
        choose.setBackground(Ui.rounded(activity, Ui.ACCENT, Ui.ACCENT, 12f));
        choose.setPadding(0, Ui.dp(activity, 12), 0, Ui.dp(activity, 12));
        LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chooseParams.setMargins(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12),
                Ui.dp(activity, 4));
        panel.addView(choose, chooseParams);

        shell.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final AlertDialog dialog = new AlertDialog.Builder(activity).setView(shell).create();
        dialog.setCanceledOnTouchOutside(true);

        fill[0] = new Runnable() {
            @Override
            public void run() {
                where.setText(current[0].getAbsolutePath());
                rows.removeAllViews();
                File root = AllFiles.phoneRoot();
                boolean atRoot = current[0].equals(root) || current[0].equals(card);
                File up = current[0].getParentFile();
                if (!atRoot && up != null && up.isDirectory()) {
                    rows.addView(dirRow(activity, "\u2026  up one folder", new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            File parent = current[0].getParentFile();
                            if (parent != null && parent.isDirectory()) {
                                current[0] = parent;
                                fill[0].run();
                            }
                        }
                    }, false));
                }
                List<File> dirs = new ArrayList<File>();
                File[] all = null;
                try {
                    all = current[0].listFiles();
                } catch (Throwable ignored) {
                }
                if (all != null) {
                    for (File one : all) {
                        if (one.isDirectory()) {
                            dirs.add(one);
                        }
                    }
                }
                Collections.sort(dirs, new Comparator<File>() {
                    @Override
                    public int compare(File a, File b) {
                        return a.getName().compareToIgnoreCase(b.getName());
                    }
                });
                for (final File dir : dirs) {
                    rows.addView(dirRow(activity, dir.getName(), new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            current[0] = dir;
                            fill[0].run();
                        }
                    }, true));
                }
                if (dirs.isEmpty() && (atRoot || up == null)) {
                    TextView none = Ui.label(activity, R.string.lbl_no_folders_inside_here,
                            11f, Ui.HINT, false);
                    none.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 10), 0, 0);
                    rows.addView(none);
                }
            }
        };
        fill[0].run();

        choose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final File target = current[0];
                dialog.dismiss();
                if (picked != null) {
                    picked.at(target);
                }
            }
        });

        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.55f;
            params.width = WindowManager.LayoutParams.MATCH_PARENT;
            window.setAttributes(params);
            window.setGravity(Gravity.BOTTOM);
        }
        holder[0] = dialog;
    }

    private static TextView rootChip(Activity activity, String text, View.OnClickListener click) {
        TextView chip = Ui.label(activity, text, 11.5f, Ui.ACCENT, true);
        chip.setBackground(Ui.rounded(activity, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        chip.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 6), Ui.dp(activity, 12),
                Ui.dp(activity, 6));
        chip.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(activity, 8);
        chip.setLayoutParams(lp);
        return chip;
    }

    private static View dirRow(Activity activity, String name, View.OnClickListener click,
            boolean folderIcon) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 11), Ui.dp(activity, 10),
                Ui.dp(activity, 11));
        row.setBackground(Ui.rounded(activity, Ui.SURFACE_ALT, Ui.STROKE, 10f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(activity, 5);
        row.setLayoutParams(lp);
        if (folderIcon) {
            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.ic_folder);
            icon.setColorFilter(Ui.ACCENT);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                    Ui.dp(activity, 20), Ui.dp(activity, 20));
            ip.rightMargin = Ui.dp(activity, 10);
            row.addView(icon, ip);
        }
        TextView label = Ui.label(activity, name, 12.5f, Ui.TEXT, false);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setClickable(true);
        row.setOnClickListener(click);
        return row;
    }
}
