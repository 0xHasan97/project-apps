package com.everythingmoe.app;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.List;

/**
 * Floating popup cards for My Files: build one card from Pop rows, measure it, and show
 * it above an anchor or at a point on screen. The main card and the sort card are kept
 * apart so the 3-dot menu can stay open while the sort card closes.
 */
final class MyFilesPopups {

    private final MyFilesActivity host;
    private PopupWindow main;
    private PopupWindow sub;
    private int lastX;
    private int lastY;

    MyFilesPopups(MyFilesActivity host) {
        this.host = host;
    }

    PopupWindow main() {
        return main;
    }

    void setMain(PopupWindow window) {
        main = window;
    }

    PopupWindow sub() {
        return sub;
    }

    void setSub(PopupWindow window) {
        sub = window;
    }

    int lastX() {
        return lastX;
    }

    int lastY() {
        return lastY;
    }

    void dismissAll() {
        PopupWindow s = sub;
        PopupWindow m = main;
        sub = null;
        main = null;
        if (s != null) {
            try {
                s.dismiss();
            } catch (Throwable e) {
            }
        }
        if (m != null) {
            try {
                m.dismiss();
            } catch (Throwable e) {
            }
        }
    }

    /** Closes only the sort card, so the 3-dot menu stays on screen. */
    void dismissSub() {
        PopupWindow s = sub;
        sub = null;
        if (s != null) {
            try {
                s.dismiss();
            } catch (Throwable e) {
            }
        }
    }

    LinearLayout build(final List<MyFilesActivity.Pop> items, int widthDp,
            final View[] sectionHolder) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 16f));
        card.setPadding(0, Ui.dp(host, 6), 0, Ui.dp(host, 6));
        int width = Ui.dp(host, widthDp);
        for (final MyFilesActivity.Pop p : items) {
            if (p.type == MyFilesActivity.POP_LINE) {
                View line = new View(host);
                line.setBackgroundColor(Ui.light ? Ui.STROKE : 0xFF333333);
                card.addView(line, new LinearLayout.LayoutParams(width, 1));
                continue;
            }
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int padL = p.type == MyFilesActivity.POP_SECTION || widthDp >= 200 ? 17 : 13;
            int padR = p.type == MyFilesActivity.POP_SECTION || widthDp >= 200 ? 15 : 10;
            row.setPadding(Ui.dp(host, padL), Ui.dp(host, 12), Ui.dp(host, padR),
                    Ui.dp(host, 12));
            if (p.type == MyFilesActivity.POP_COLOR) {
                View dot = new View(host);
                dot.setBackground(Ui.solid(host, p.color, 7f));
                row.addView(dot, new LinearLayout.LayoutParams(Ui.dp(host, 14), Ui.dp(host, 14)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = Ui.dp(host, 12);
                row.addView(host.serif(p.label, 16f, p.selected ? MyFilesArt.BLUE : Ui.TEXT,
                        p.selected), lp);
            } else if (p.type == MyFilesActivity.POP_SECTION) {
                LinearLayout col = new LinearLayout(host);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(host.serif(p.label, 17f, Ui.TEXT, true));
                if (p.sub.length() > 0) {
                    TextView s = Ui.label(host, p.sub, 12f, Ui.TEXT_DIM, false);
                    s.setPadding(0, Ui.dp(host, 2), 0, 0);
                    col.addView(s);
                }
                row.addView(col, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (!p.plain) {
                    row.addView(MyFilesArt.mark(host, MyFilesArt.UPDOWN, MyFilesArt.BLUE, 18f),
                            new LinearLayout.LayoutParams(Ui.dp(host, 18), Ui.dp(host, 18)));
                }
            } else {
                boolean on = p.selected;
                int labelColor = p.disabled ? Ui.HINT : (on ? MyFilesArt.BLUE : Ui.TEXT);
                row.addView(host.serif(p.label, 16f, labelColor, on && !p.disabled),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT,
                                1f));
                if (p.arrow != 0) {
                    ImageView arrowView = MyFilesArt.mark(host,
                            p.arrow == 1 ? MyFilesArt.ARROW_DOWN : MyFilesArt.ARROW_UP,
                            p.disabled && p.arrowRun == null ? Ui.HINT : MyFilesArt.BLUE, 18f);
                    if (p.arrowRun != null) {
                        arrowView.setPadding(Ui.dp(host, 8), Ui.dp(host, 8),
                                Ui.dp(host, 8), Ui.dp(host, 8));
                        arrowView.setClickable(true);
                        arrowView.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                p.arrowRun.run();
                            }
                        });
                        row.addView(arrowView, new LinearLayout.LayoutParams(
                                Ui.dp(host, 34), Ui.dp(host, 34)));
                    } else {
                        row.addView(arrowView, new LinearLayout.LayoutParams(
                                Ui.dp(host, 18), Ui.dp(host, 18)));
                    }
                } else if (on) {
                    row.addView(MyFilesArt.mark(host, MyFilesArt.CHECK, MyFilesArt.BLUE, 18f),
                            new LinearLayout.LayoutParams(Ui.dp(host, 18), Ui.dp(host, 18)));
                }
            }
            if (p.disabled || (p.plain && p.run == null)) {
                card.addView(row, new LinearLayout.LayoutParams(width,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                continue;
            }
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (p.run != null) {
                        p.run.run();
                    } else {
                        host.dismissPopups();
                    }
                }
            });
            if (p.type == MyFilesActivity.POP_SECTION && "Sort".equals(p.label)
                    && sectionHolder != null) {
                sectionHolder[0] = row;
            }
            card.addView(row, new LinearLayout.LayoutParams(width,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return card;
    }

    void measure(LinearLayout card, int w) {
        try {
            card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        } catch (Throwable e) {
        }
    }

    PopupWindow showAtPoint(LinearLayout card, int widthDp, int x, int y) {
        int w = Ui.dp(host, widthDp);
        final PopupWindow win = new PopupWindow(card, w, ViewGroup.LayoutParams.WRAP_CONTENT,
                true);
        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        win.setElevation(Ui.dp(host, 8));
        win.setOutsideTouchable(true);
        win.setFocusable(true);
        measure(card, w);
        int h = Math.max(Ui.dp(host, 40), card.getMeasuredHeight());
        int sw = host.getResources().getDisplayMetrics().widthPixels;
        int sh = host.getResources().getDisplayMetrics().heightPixels;
        x = Math.max(Ui.dp(host, 8), Math.min(x, sw - w - Ui.dp(host, 8)));
        y = Math.max(Ui.dp(host, 32), Math.min(y, sh - h - Ui.dp(host, 24)));
        lastX = x;
        lastY = y;
        try {
            win.showAtLocation(host.rootView(), Gravity.NO_GRAVITY, x, y);
        } catch (Throwable e) {
        }
        return win;
    }

    PopupWindow showAt(View anchor, LinearLayout card, int widthDp,
            boolean alignEnd, boolean above) {
        int w = Ui.dp(host, widthDp);
        measure(card, w);
        int h = Math.max(Ui.dp(host, 40), card.getMeasuredHeight());
        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int x = alignEnd ? loc[0] + anchor.getWidth() - w : loc[0];
        int y = above ? loc[1] - h - Ui.dp(host, 8)
                : loc[1] + anchor.getHeight() + Ui.dp(host, 4);
        return showAtPoint(card, widthDp, x, y);
    }
}
