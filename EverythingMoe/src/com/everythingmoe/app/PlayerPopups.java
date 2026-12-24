package com.everythingmoe.app;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * The popups of the video and audio players, drawn as the same floating card as the
 * My Files 3-dot menu: rounded panel, hairline dividers, serif rows and a check mark
 * on the selected item.
 */
final class PlayerPopups {

    private PlayerPopups() {
    }

    private static LinearLayout card(Activity host) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 16f));
        card.setPadding(0, Ui.dp(host, 6), 0, Ui.dp(host, 6));
        return card;
    }

    private static int width(Activity host) {
        int screen = host.getResources().getDisplayMetrics().widthPixels;
        return Math.min(Ui.dp(host, 300), screen - Ui.dp(host, 32));
    }

    private static void divider(Activity host, LinearLayout card, int width) {
        View line = new View(host);
        line.setBackgroundColor(Ui.light ? Ui.STROKE : 0xFF333333);
        card.addView(line, new LinearLayout.LayoutParams(width, 1));
    }

    private static TextView title(Activity host, LinearLayout card, int width, String text) {
        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(Ui.dp(host, 17), Ui.dp(host, 12), Ui.dp(host, 15), Ui.dp(host, 12));
        TextView name = Ui.label(host, text, 17f, Ui.TEXT, true);
        name.setTypeface(Typeface.SERIF);
        head.addView(name);
        card.addView(head, new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT));
        return name;
    }

    private static PopupWindow show(Activity host, View content) {
        final PopupWindow window = new PopupWindow(content, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setElevation(Ui.dp(host, 8));
        window.setOutsideTouchable(true);
        window.setFocusable(true);
        window.setClippingEnabled(true);
        try {
            window.showAtLocation(host.getWindow().getDecorView(), Gravity.CENTER, 0, 0);
        } catch (Throwable bad) {
        }
        return window;
    }

    /** A list of choices in the My Files 3-dot card; index -1 means nothing is lit. */
    static PopupWindow sheet(final Activity host, String heading, final String[] items,
                             int selected, final Menus.Choice choice) {
        final int width = width(host);
        LinearLayout card = card(host);
        if (heading != null && heading.length() > 0) {
            title(host, card, width, heading);
            divider(host, card, width);
        }
        ScrollView scroll = new ScrollView(host);
        LinearLayout list = new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final int[] chosen = {-1};
        for (int i = 0; i < items.length; i++) {
            final int index = i;
            boolean on = i == selected;
            LinearLayout line = new LinearLayout(host);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(Ui.dp(host, 17), Ui.dp(host, 12), Ui.dp(host, 15), Ui.dp(host, 12));
            TextView label = Ui.label(host, items[i], 16f,
                    on ? MyFilesArt.BLUE : Ui.TEXT, on);
            label.setTypeface(Typeface.SERIF, on ? Typeface.BOLD : Typeface.NORMAL);
            line.addView(label, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (on) {
                ImageView mark = MyFilesArt.mark(host, MyFilesArt.CHECK, MyFilesArt.BLUE, 18f);
                line.addView(mark, new LinearLayout.LayoutParams(Ui.dp(host, 18), Ui.dp(host, 18)));
            }
            line.setClickable(true);
            line.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    chosen[0] = index;
                }
            });
            list.addView(line, new LinearLayout.LayoutParams(width,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        card.addView(scroll, new LinearLayout.LayoutParams(width,
                Math.min(Ui.dp(host, 420),
                        host.getResources().getDisplayMetrics().heightPixels * 6 / 10)));
        final PopupWindow window = show(host, card);
        window.setOnDismissListener(new PopupWindow.OnDismissListener() {
            @Override
            public void onDismiss() {
                if (chosen[0] >= 0 && choice != null) {
                    choice.picked(chosen[0]);
                }
            }
        });
        return window;
    }

    /** A titled message card with a Close row, same look as the 3-dot menu. */
    static PopupWindow message(final Activity host, String heading, String body) {
        final int width = width(host);
        LinearLayout card = card(host);
        title(host, card, width, heading);
        divider(host, card, width);
        TextView text = Ui.label(host, body, 13f, Ui.TEXT_DIM, false);
        text.setLineSpacing(Ui.dp(host, 3), 1f);
        text.setPadding(Ui.dp(host, 17), Ui.dp(host, 12), Ui.dp(host, 17), Ui.dp(host, 12));
        card.addView(text, new LinearLayout.LayoutParams(width,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        divider(host, card, width);
        final PopupWindow[] holder = new PopupWindow[1];
        LinearLayout closeLine = new LinearLayout(host);
        closeLine.setGravity(Gravity.CENTER);
        closeLine.setPadding(Ui.dp(host, 17), Ui.dp(host, 12), Ui.dp(host, 17), Ui.dp(host, 12));
        TextView close = Ui.label(host, R.string.lbl_close, 14f, MyFilesArt.BLUE, true);
        closeLine.addView(close);
        closeLine.setClickable(true);
        closeLine.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
            }
        });
        card.addView(closeLine, new LinearLayout.LayoutParams(width,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        holder[0] = show(host, card);
        return holder[0];
    }

    /** A title, a text field and a Save row, same floating card as the 3-dot menu. */
    static PopupWindow prompt(final Activity host, String heading, String hint, String text,
                              final String action, final Menus.Text done) {
        final int width = width(host);
        LinearLayout card = card(host);
        title(host, card, width, heading);
        divider(host, card, width);
        final EditText box = new EditText(host);
        box.setHint(hint);
        box.setHintTextColor(Ui.HINT);
        box.setTextColor(Ui.TEXT);
        box.setTextSize(14f);
        box.setSingleLine(true);
        if (hint != null && hint.toLowerCase(Locale.US).startsWith("https://")) {
            box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        } else {
            box.setInputType(InputType.TYPE_CLASS_TEXT);
        }
        box.setText(text);
        box.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 10f));
        box.setPadding(Ui.dp(host, 12), Ui.dp(host, 10), Ui.dp(host, 12), Ui.dp(host, 10));
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                width - Ui.dp(host, 24), ViewGroup.LayoutParams.WRAP_CONTENT);
        boxParams.leftMargin = Ui.dp(host, 12);
        boxParams.rightMargin = Ui.dp(host, 12);
        boxParams.topMargin = Ui.dp(host, 10);
        boxParams.bottomMargin = Ui.dp(host, 6);
        card.addView(box, boxParams);
        divider(host, card, width);
        final PopupWindow[] holder = new PopupWindow[1];
        LinearLayout actionLine = new LinearLayout(host);
        actionLine.setGravity(Gravity.CENTER);
        actionLine.setPadding(Ui.dp(host, 17), Ui.dp(host, 12), Ui.dp(host, 17), Ui.dp(host, 12));
        actionLine.addView(Ui.label(host, action, 14f, MyFilesArt.BLUE, true));
        actionLine.setClickable(true);
        actionLine.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String value = box.getText().toString();
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
                if (done != null) {
                    done.done(value);
                }
            }
        });
        card.addView(actionLine, new LinearLayout.LayoutParams(width,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        divider(host, card, width);
        LinearLayout cancelLine = new LinearLayout(host);
        cancelLine.setGravity(Gravity.CENTER);
        cancelLine.setPadding(Ui.dp(host, 17), Ui.dp(host, 12), Ui.dp(host, 17), Ui.dp(host, 12));
        cancelLine.addView(Ui.label(host, R.string.lbl_close, 14f, Ui.TEXT_DIM, true));
        cancelLine.setClickable(true);
        cancelLine.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
            }
        });
        card.addView(cancelLine, new LinearLayout.LayoutParams(width,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        holder[0] = show(host, card);
        return holder[0];
    }

    /** A short question card with a body and a row of actions; the 3-dot menu look. */
    static PopupWindow choices(final Activity host, String heading, String body,
                               String[] actions, final Runnable[] runs) {
        final int width = width(host);
        LinearLayout card = card(host);
        title(host, card, width, heading);
        if (body != null && body.length() > 0) {
            TextView text = Ui.label(host, body, 13f, Ui.TEXT_DIM, false);
            text.setLineSpacing(Ui.dp(host, 3), 1f);
            text.setPadding(Ui.dp(host, 17), 0, Ui.dp(host, 17), Ui.dp(host, 12));
            card.addView(text, new LinearLayout.LayoutParams(width,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        final PopupWindow[] holder = new PopupWindow[1];
        for (int i = 0; i < actions.length; i++) {
            final int index = i;
            divider(host, card, width);
            LinearLayout line = new LinearLayout(host);
            line.setGravity(Gravity.CENTER);
            line.setPadding(Ui.dp(host, 17), Ui.dp(host, 12), Ui.dp(host, 17), Ui.dp(host, 12));
            line.addView(Ui.label(host, actions[i], 14f, MyFilesArt.BLUE, true));
            line.setClickable(true);
            line.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (holder[0] != null) {
                        holder[0].dismiss();
                    }
                    if (runs != null && index < runs.length && runs[index] != null) {
                        runs[index].run();
                    }
                }
            });
            card.addView(line, new LinearLayout.LayoutParams(width,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        holder[0] = show(host, card);
        return holder[0];
    }
}
