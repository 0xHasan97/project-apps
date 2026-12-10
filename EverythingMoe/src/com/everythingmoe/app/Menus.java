package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The small choice panels a player opens: one line per option, the current one lit in
 * the accent colour. They are built here rather than by the system so they keep the
 * same glass panel, corner and type as the rest of the app.
 */
final class Menus {

    interface Choice {
        void picked(int index);
    }

    interface Text {
        void done(String value);
    }

    /** Opens a panel of options; index -1 means nothing is selected yet. */
    static AlertDialog sheet(Activity activity, String title, String[] items, int selected,
                             Choice choice) {
        Context context = activity;
        android.widget.FrameLayout shell = new android.widget.FrameLayout(context);
        shell.setPadding(Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10),
                Ui.dp(context, 18));
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(context, 6), Ui.dp(context, 14), Ui.dp(context, 6),
                Ui.dp(context, 8));
        panel.setBackground(Ui.rounded(context, Ui.SURFACE, Ui.STROKE, 22f));

        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(context, 16), Ui.dp(context, 6), Ui.dp(context, 8),
                Ui.dp(context, 10));
        TextView name = Ui.label(context, title, 17f, Ui.TEXT, true);
        head.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.label(context, "\u00d7", 22f, Ui.TEXT_DIM, false);
        close.setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 12), 0);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (current != null) {
                    current.dismiss();
                }
            }
        });
        head.addView(close);
        panel.addView(head);

        ScrollView scroller = new ScrollView(context);
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(rows);
        // A long list scrolls inside the panel instead of running off the screen.
        int rowHeight = Ui.dp(context, 52);
        int tallest = (int) (context.getResources().getDisplayMetrics().heightPixels * 0.58f);
        int wanted = Math.min(items.length * rowHeight, Math.max(rowHeight * 3, tallest));
        panel.addView(scroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, wanted));

        shell.addView(panel, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final AlertDialog dialog = new AlertDialog.Builder(context).setView(shell).create();
        dialog.setCanceledOnTouchOutside(true);
        for (int i = 0; i < items.length; i++) {
            final int index = i;
            boolean on = i == selected;
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(context, 16), Ui.dp(context, 14), Ui.dp(context, 16),
                    Ui.dp(context, 14));
            if (on) {
                row.setBackground(Ui.rounded(context, Ui.withAlpha(Ui.ACCENT, 0.14f),
                        Color.TRANSPARENT, 14f));
            }
            TextView label = Ui.label(context, items[i], 15f,
                    on ? Ui.ACCENT : Ui.TEXT, on);
            row.addView(label, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (on) {
                row.addView(Ui.label(context, "\u2713", 14f, Ui.ACCENT, true));
            }
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    if (choice != null) {
                        // Let this panel leave the screen before the next one is laid
                        // out, so two windows never share the same frame. A handler on
                        // the main thread, because this row is detached from its window
                        // once the panel is dismissed.
                        MAIN.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                choice.picked(index);
                            }
                        }, 260);
                    }
                }
            });
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.setMargins(Ui.dp(context, 8), Ui.dp(context, 1), Ui.dp(context, 8),
                    Ui.dp(context, 1));
            rows.addView(row, rowParams);
        }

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
        current = dialog;
        return dialog;
    }

    /** A panel that only states something, used where the app used to explain in a box. */
    static AlertDialog message(Activity activity, String title, String body) {
        Context context = activity;
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(context, 18), Ui.dp(context, 18), Ui.dp(context, 18),
                Ui.dp(context, 12));
        panel.setBackground(Ui.rounded(context, Ui.SURFACE, Ui.STROKE, 22f));
        panel.addView(Ui.label(context, title, 16f, Ui.TEXT, true));
        TextView text = Ui.label(context, body, 13f, Ui.TEXT_DIM, false);
        text.setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 6));
        text.setLineSpacing(Ui.dp(context, 3), 1f);
        panel.addView(text);
        TextView close = Ui.label(context, "Close", 14f, Ui.ACCENT, true);
        close.setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 6));
        panel.addView(close);

        android.widget.FrameLayout shell = new android.widget.FrameLayout(context);
        shell.setPadding(Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10),
                Ui.dp(context, 18));
        shell.addView(panel, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final AlertDialog dialog = new AlertDialog.Builder(context).setView(shell).create();
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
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
        return dialog;
    }

    /** A panel that asks for one line of text, with the same skin as the rest. */
    static AlertDialog prompt(Activity activity, String title, String hint, String text,
                              String action, final Text done) {
        Context context = activity;
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(context, 18), Ui.dp(context, 16), Ui.dp(context, 18),
                Ui.dp(context, 10));
        panel.setBackground(Ui.rounded(context, Ui.SURFACE, Ui.STROKE, 22f));
        panel.addView(Ui.label(context, title, 16f, Ui.TEXT, true));

        final EditText box = new EditText(context);
        box.setHint(hint);
        box.setHintTextColor(Ui.HINT);
        box.setTextColor(Ui.TEXT);
        box.setTextSize(14f);
        box.setSingleLine(true);
        box.setInputType(InputType.TYPE_CLASS_TEXT);
        box.setText(text);
        box.setBackground(Ui.rounded(context, Ui.SURFACE_ALT, Ui.STROKE, 10f));
        box.setPadding(Ui.dp(context, 12), Ui.dp(context, 10), Ui.dp(context, 12),
                Ui.dp(context, 10));
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxParams.topMargin = Ui.dp(context, 12);
        panel.addView(box, boxParams);

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, Ui.dp(context, 14), 0, Ui.dp(context, 4));
        panel.addView(buttons);

        android.widget.FrameLayout shell = new android.widget.FrameLayout(context);
        shell.setPadding(Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10),
                Ui.dp(context, 18));
        shell.addView(panel, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final AlertDialog dialog = new AlertDialog.Builder(context).setView(shell).create();

        TextView cancel = Ui.label(context, "Cancel", 14f, Ui.TEXT_DIM, false);
        cancel.setPadding(Ui.dp(context, 14), Ui.dp(context, 8), Ui.dp(context, 18),
                Ui.dp(context, 8));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        buttons.addView(cancel);

        TextView go = Ui.label(context, action, 14f, Ui.ACCENT, true);
        go.setPadding(Ui.dp(context, 14), Ui.dp(context, 8), Ui.dp(context, 6),
                Ui.dp(context, 8));
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String value = box.getText().toString().trim();
                if (value.length() == 0) {
                    return;
                }
                dialog.dismiss();
                done.done(value);
            }
        });
        buttons.addView(go);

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
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        box.requestFocus();
        return dialog;
    }

    /** A panel that asks one question with an action and a way out. */
    static AlertDialog confirm(Activity activity, String title, String body, String action,
                               final Runnable yes) {
        Context context = activity;
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(context, 18), Ui.dp(context, 16), Ui.dp(context, 18),
                Ui.dp(context, 10));
        panel.setBackground(Ui.rounded(context, Ui.SURFACE, Ui.STROKE, 22f));
        panel.addView(Ui.label(context, title, 16f, Ui.TEXT, true));
        TextView text = Ui.label(context, body, 13f, Ui.TEXT_DIM, false);
        text.setPadding(0, Ui.dp(context, 10), 0, 0);
        text.setLineSpacing(Ui.dp(context, 3), 1f);
        panel.addView(text);

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, Ui.dp(context, 14), 0, Ui.dp(context, 4));
        panel.addView(buttons);

        android.widget.FrameLayout shell = new android.widget.FrameLayout(context);
        shell.setPadding(Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10),
                Ui.dp(context, 18));
        shell.addView(panel, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final AlertDialog dialog = new AlertDialog.Builder(context).setView(shell).create();

        TextView cancel = Ui.label(context, "Cancel", 14f, Ui.TEXT_DIM, false);
        cancel.setPadding(Ui.dp(context, 14), Ui.dp(context, 8), Ui.dp(context, 18),
                Ui.dp(context, 8));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        buttons.addView(cancel);

        TextView go = Ui.label(context, action, 14f, Ui.RED, true);
        go.setPadding(Ui.dp(context, 14), Ui.dp(context, 8), Ui.dp(context, 6),
                Ui.dp(context, 8));
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                yes.run();
            }
        });
        buttons.addView(go);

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
        return dialog;
    }

    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private static AlertDialog current;

    private Menus() {
    }
}
