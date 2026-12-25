package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.net.HttpURLConnection;
import java.net.URL;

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
        return sheetPicture(activity, title, null, null, items, selected, choice);
    }

    /**
     * The same panel with a picture and a line of detail in its head. Used by the
     * downloader: the picture is the video's thumbnail or the site's logo, and the
     * download mark stands in until it arrives or when the site has none.
     */
    static AlertDialog sheetPicture(Activity activity, String title, String detail,
                                    String imageUrl, String[] items, int selected,
                                    Choice choice) {
        return sheetPicture(activity, title, detail, imageUrl, items, selected, choice,
                null, null, -1);
    }

    /**
     * The same panel with format tabs above the list. Each tab names a group of row
     * indexes (music, video, all formats) so the list can be narrowed without leaving
     * the popup. Passing null tabs keeps the plain single list.
     */
    static AlertDialog sheetPicture(Activity activity, String title, String detail,
                                    String imageUrl, String[] items, int selected,
                                    Choice choice, String[] tabs, int[][] tabRows,
                                    int selectedTab) {
        Context context = activity;
        android.widget.FrameLayout shell = new android.widget.FrameLayout(context);
        shell.setPadding(Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10),
                Ui.dp(context, 18));
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(context, 6), Ui.dp(context, 14), Ui.dp(context, 6),
                Ui.dp(context, 8));
        panel.setBackground(Ui.rounded(context, Ui.SURFACE_ALT, Ui.STROKE, 20f));

        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(context, 16), Ui.dp(context, 6), Ui.dp(context, 8),
                Ui.dp(context, 10));
        if (imageUrl != null) {
            ImageView picture = new ImageView(context);
            int size = Ui.dp(context, 54);
            int gap = Ui.dp(context, 12);
            LinearLayout.LayoutParams picParams = new LinearLayout.LayoutParams(size, size);
            picParams.rightMargin = gap;
            picture.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            picture.setBackground(Ui.rounded(context, Ui.SURFACE_ALT, Ui.STROKE, 12f));
            picture.setClipToOutline(true);
            picture.setImageResource(R.drawable.ic_download);
            picture.setColorFilter(Ui.ACCENT);
            int pad = Ui.dp(context, 13);
            picture.setPadding(pad, pad, pad, pad);
            picture.setContentDescription("Download");
            head.addView(picture, picParams);
            if (imageUrl.length() > 0) {
                loadPicture(picture, imageUrl);
            }
        }
        LinearLayout text = new LinearLayout(context);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.label(context, title, 17f, Ui.TEXT, true);
        name.setTypeface(android.graphics.Typeface.SERIF);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.addView(name);
        if (detail != null && detail.length() > 0) {
            TextView sub = Ui.label(context, detail, 11f, Ui.TEXT_DIM, false);
            sub.setMaxLines(2);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            sub.setPadding(0, Ui.dp(context, 3), 0, 0);
            text.addView(sub);
        }
        head.addView(text, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Ui.label(context, R.string.lbl_sym_d7, 22f, Ui.TEXT_DIM, false);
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
        panel.addView(divider(context), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        ScrollView scroller = new ScrollView(context);
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(rows);
        // A long list scrolls inside the panel instead of running off the screen.
        final int rowHeight = Ui.dp(context, 52);
        int tallest = (int) (context.getResources().getDisplayMetrics().heightPixels * 0.58f);
        final int maxListHeight = Math.max(rowHeight * 3, tallest);
        int wanted = Math.min(items.length * rowHeight, maxListHeight);
        panel.addView(scroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, wanted));
        final View[] rowViews = new View[items.length];
        final boolean hasTabs = tabs != null && tabs.length > 0 && tabRows != null
                && tabRows.length == tabs.length;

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
                row.setBackground(Ui.rounded(context, Ui.withAlpha(MyFilesArt.BLUE, 0.10f),
                        Color.TRANSPARENT, 12f));
            }
            TextView label = Ui.label(context, items[i], 16f,
                    on ? MyFilesArt.BLUE : Ui.TEXT, on);
            label.setTypeface(android.graphics.Typeface.SERIF, on
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            row.addView(label, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (on) {
                ImageView mark = MyFilesArt.mark(context, MyFilesArt.CHECK,
                        MyFilesArt.BLUE, 18f);
                row.addView(mark, new LinearLayout.LayoutParams(
                        Ui.dp(context, 18), Ui.dp(context, 18)));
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
            rowViews[i] = row;
            if (i > 0) {
                rows.addView(divider(context), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
            rows.addView(row, rowParams);
        }

        if (hasTabs) {
            // Three compact tabs above the list, styled like the panel's own rows.
            LinearLayout bar = new LinearLayout(context);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setPadding(Ui.dp(context, 8), 0, Ui.dp(context, 8), Ui.dp(context, 8));
            final int[] activeTab = {selectedTab >= 0 && selectedTab < tabs.length
                    ? selectedTab : tabs.length - 1};
            final TextView[] tabViews = new TextView[tabs.length];
            final Runnable[] refresh = new Runnable[1];
            refresh[0] = new Runnable() {
                @Override
                public void run() {
                    int active = activeTab[0];
                    int[] allowed = tabRows[active];
                    for (int i = 0; i < rowViews.length; i++) {
                        boolean show = false;
                        for (int j = 0; j < allowed.length; j++) {
                            if (allowed[j] == i) {
                                show = true;
                                break;
                            }
                        }
                        rowViews[i].setVisibility(show ? View.VISIBLE : View.GONE);
                    }
                    for (int t = 0; t < tabViews.length; t++) {
                        boolean on = t == active;
                        tabViews[t].setTextColor(on ? MyFilesArt.BLUE : Ui.TEXT_DIM);
                        tabViews[t].setTypeface(null, on ? android.graphics.Typeface.BOLD
                                : android.graphics.Typeface.NORMAL);
                        tabViews[t].setBackground(on
                                ? Ui.rounded(context, Ui.withAlpha(MyFilesArt.BLUE, 0.14f),
                                        Color.TRANSPARENT, 12f)
                                : null);
                    }
                    int count = Math.max(0, tabRows[active].length);
                    int height = Math.min(count * rowHeight, maxListHeight);
                    ViewGroup.LayoutParams lp = scroller.getLayoutParams();
                    lp.height = height;
                    scroller.setLayoutParams(lp);
                    scroller.scrollTo(0, 0);
                }
            };
            for (int t = 0; t < tabs.length; t++) {
                final int tabIndex = t;
                TextView tab = Ui.label(context, tabs[t], 13f, Ui.TEXT_DIM, false);
                tab.setGravity(Gravity.CENTER);
                tab.setPadding(0, Ui.dp(context, 9), 0, Ui.dp(context, 9));
                tab.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        activeTab[0] = tabIndex;
                        refresh[0].run();
                    }
                });
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tp.setMargins(Ui.dp(context, 4), 0, Ui.dp(context, 4), 0);
                tabViews[t] = tab;
                bar.addView(tab, tp);
            }
            panel.addView(bar, 1);
            refresh[0].run();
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

    /** Fetches a thumbnail or site logo in the background; the download mark stays on failure. */
    private static void loadPicture(final ImageView picture, final String imageUrl) {
        picture.setTag(imageUrl);
        Thread thread = Bg.thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bitmap = null;
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(imageUrl).openConnection();
                    connection.setConnectTimeout(8000);
                    connection.setReadTimeout(8000);
                    connection.setInstanceFollowRedirects(true);
                    connection.setRequestProperty("User-Agent", WebSetup.MOBILE_UA);
                    connection.setRequestProperty("Accept", "image/*,*/*;q=0.8");
                    if (connection.getResponseCode() == 200) {
                        bitmap = BitmapFactory.decodeStream(connection.getInputStream());
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
                final Bitmap loaded = bitmap;
                if (loaded == null) {
                    return;
                }
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!imageUrl.equals(picture.getTag())) {
                            return;
                        }
                        picture.setPadding(0, 0, 0, 0);
                        picture.setColorFilter(null);
                        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        picture.setImageBitmap(loaded);
                    }
                });
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    /** A panel that only states something, used where the app used to explain in a box. */
    static AlertDialog message(Activity activity, String title, String body) {
        Context context = activity;
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(context, 18), Ui.dp(context, 18), Ui.dp(context, 18),
                Ui.dp(context, 12));
        panel.setBackground(Ui.rounded(context, Ui.SURFACE_ALT, Ui.STROKE, 20f));
        TextView heading = Ui.label(context, title, 17f, Ui.TEXT, true);
        heading.setTypeface(android.graphics.Typeface.SERIF);
        panel.addView(heading);
        panel.addView(divider(context), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        TextView text = Ui.label(context, body, 13f, Ui.TEXT_DIM, false);
        text.setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 6));
        text.setLineSpacing(Ui.dp(context, 3), 1f);
        panel.addView(text);
        panel.addView(divider(context), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        TextView close = Ui.label(context, R.string.lbl_close, 14f, MyFilesArt.BLUE, true);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 12));
        panel.addView(close, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
        panel.setBackground(Ui.rounded(context, Ui.SURFACE_ALT, Ui.STROKE, 20f));
        TextView heading = Ui.label(context, title, 17f, Ui.TEXT, true);
        heading.setTypeface(android.graphics.Typeface.SERIF);
        panel.addView(heading);
        panel.addView(divider(context), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        final EditText box = new EditText(context);
        box.setHint(hint);
        box.setHintTextColor(Ui.HINT);
        box.setTextColor(Ui.TEXT);
        box.setTextSize(14f);
        box.setSingleLine(true);
        if (hint != null && hint.toLowerCase(java.util.Locale.US).startsWith("https://")) {
            box.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_URI);
        } else {
            box.setInputType(InputType.TYPE_CLASS_TEXT);
        }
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

        TextView cancel = Ui.label(context, R.string.lbl_cancel, 14f, Ui.TEXT_DIM, false);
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
        panel.setBackground(Ui.rounded(context, Ui.SURFACE_ALT, Ui.STROKE, 20f));
        TextView heading = Ui.label(context, title, 17f, Ui.TEXT, true);
        heading.setTypeface(android.graphics.Typeface.SERIF);
        panel.addView(heading);
        panel.addView(divider(context), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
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

        TextView cancel = Ui.label(context, R.string.lbl_cancel, 14f, Ui.TEXT_DIM, false);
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

    /** Hairline between the head and the rows, as in the My Files 3-dot card. */
    private static View divider(Context context) {
        View line = new View(context);
        line.setBackgroundColor(Ui.light ? Ui.STROKE : 0xFF333333);
        return line;
    }

    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private static AlertDialog current;

    private Menus() {
    }
}
