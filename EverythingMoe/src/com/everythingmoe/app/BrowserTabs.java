package com.everythingmoe.app;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The tab strip of the in-app browser. Tabs live for as long as the browser window is
 * open: each one remembers its address and title, and switching loads the page again in
 * the same WebView, so the strip costs no extra memory. Private tabs are kept apart and
 * forget their entries when the strip is cleared.
 */
final class BrowserTabs {

    interface Listener {
        /** The reader picked another tab; load its address. */
        void onSwitch(Tab tab);

        /** The reader closed a tab. */
        void onClose(Tab tab);

        /** The reader asked for a new tab. */
        void onNewTab(boolean privateTab);
    }

    static final class Tab {
        String url = "";
        String title = "";
        boolean privateTab;
    }

    private final Activity host;
    private final Listener listener;
    private final List<Tab> tabs = new ArrayList<Tab>();
    private final LinearLayout strip;
    private final HorizontalScrollView scroller;
    private int current;

    BrowserTabs(Activity host, Listener listener) {
        this.host = host;
        this.listener = listener;
        scroller = new HorizontalScrollView(host);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setFillViewport(false);
        scroller.setVisibility(View.GONE);
        strip = new LinearLayout(host);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(Ui.dp(host, 6), Ui.dp(host, 4), Ui.dp(host, 6), Ui.dp(host, 4));
        strip.setBackground(Ui.rounded(host, 0xE6121A23, Ui.STROKE, 14f));
        scroller.addView(strip, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    View view() {
        return scroller;
    }

    int size() {
        return tabs.size();
    }

    int currentIndex() {
        return current;
    }

    Tab currentTab() {
        return tabs.isEmpty() ? null : tabs.get(current);
    }

    boolean hasMultiple() {
        return tabs.size() > 1;
    }

    /** Starts the first tab, or adds one when the browser opens a fresh window. */
    void start(String url, String title, boolean privateTab) {
        tabs.clear();
        Tab first = new Tab();
        first.url = url == null ? "" : url;
        first.title = title == null ? "" : title;
        first.privateTab = privateTab;
        tabs.add(first);
        current = 0;
        render();
    }

    /** Adds a tab and makes it the current one. */
    Tab add(String url, boolean privateTab) {
        Tab tab = new Tab();
        tab.url = url == null ? "" : url;
        tab.privateTab = privateTab;
        tabs.add(tab);
        current = tabs.size() - 1;
        render();
        return tab;
    }

    /** Records where the current tab is and what it is called. */
    void updateCurrent(String url, String title) {
        Tab tab = currentTab();
        if (tab == null) {
            return;
        }
        if (url != null && url.length() > 0 && !"about:blank".equals(url)) {
            tab.url = url;
        }
        if (title != null && title.length() > 0) {
            tab.title = title;
        }
        render();
    }

    void switchTo(int index) {
        if (index < 0 || index >= tabs.size() || index == current) {
            return;
        }
        current = index;
        render();
        listener.onSwitch(tabs.get(index));
    }

    void close(int index) {
        // The last tab stays: closing it would leave the window with no page.
        if (tabs.size() <= 1 || index < 0 || index >= tabs.size()) {
            return;
        }
        Tab removed = tabs.remove(index);
        listener.onClose(removed);
        if (tabs.isEmpty()) {
            current = 0;
            render();
            return;
        }
        if (current >= tabs.size()) {
            current = tabs.size() - 1;
        } else if (index < current) {
            current--;
        }
        render();
        Tab now = tabs.get(current);
        if (removed == null || !now.url.equals(removed.url)) {
            listener.onSwitch(now);
        }
    }

    /** Drops every private tab, used when the browser window closes. */
    void forgetPrivate() {
        for (int i = tabs.size() - 1; i >= 0; i--) {
            if (tabs.get(i).privateTab) {
                tabs.remove(i);
                if (i < current || current >= tabs.size()) {
                    current = Math.max(0, current - 1);
                }
            }
        }
        render();
    }

    /** Open non-private tabs as "url<TAB>title" lines for the next launch. */
    String dump() {
        StringBuilder out = new StringBuilder();
        for (Tab tab : tabs) {
            if (tab.privateTab || tab.url == null || tab.url.length() == 0
                    || tab.url.equals("about:blank")) {
                continue;
            }
            out.append(tab.url.replace("\n", " ").replace("\t", " ")).append('\t')
                    .append(tab.title == null ? "" : tab.title.replace("\n", " ")
                            .replace("\t", " ")).append('\n');
        }
        return out.toString();
    }

    /** Rebuilds the tabs saved by dump(); the last one becomes the current tab. */
    void restore(String raw) {
        tabs.clear();
        if (raw != null) {
            for (String line : raw.split("\n")) {
                int sep = line.indexOf('\t');
                if (sep <= 0) {
                    continue;
                }
                Tab tab = new Tab();
                tab.url = line.substring(0, sep);
                tab.title = line.substring(sep + 1);
                tabs.add(tab);
            }
        }
        current = Math.max(0, tabs.size() - 1);
        render();
    }

    private void render() {
        strip.removeAllViews();
        // A single tab needs no strip; the page menu is enough.
        scroller.setVisibility(tabs.size() > 1 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            Tab tab = tabs.get(i);
            LinearLayout pill = new LinearLayout(host);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setBackground(Ui.rounded(host,
                    i == current ? Ui.ACCENT : Ui.SURFACE_ALT,
                    i == current ? Ui.ACCENT : Ui.STROKE, 11f));
            pill.setPadding(Ui.dp(host, 10), Ui.dp(host, 5), Ui.dp(host, 4), Ui.dp(host, 5));
            String label = tab.title.length() > 0 ? tab.title
                    : (tab.url.length() > 0 ? tab.url : "New tab");
            if (label.length() > 18) {
                label = label.substring(0, 17) + "\u2026";
            }
            TextView name = Ui.label(host, (tab.privateTab ? "\u25CF " : "") + label, 11.5f,
                    i == current ? Ui.ON_ACCENT : Ui.TEXT, i == current);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            pill.addView(name);
            final TextView close = Ui.label(host, R.string.lbl_sym_d7, 13f,
                    i == current ? Ui.ON_ACCENT : Ui.TEXT_DIM, false);
            close.setPadding(Ui.dp(host, 7), 0, Ui.dp(host, 5), 0);
            close.setContentDescription("Close tab");
            close.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    close(index);
                }
            });
            pill.addView(close);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    switchTo(index);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(host, 6);
            strip.addView(pill, lp);
        }
        if (tabs.size() > 1) {
            final TextView plus = Ui.label(host, R.string.lbl_sym_ff0b, 15f, Ui.TEXT, true);
            plus.setGravity(Gravity.CENTER);
            plus.setBackground(Ui.circle(Ui.SURFACE_ALT, 14f));
            plus.setPadding(Ui.dp(host, 9), Ui.dp(host, 4), Ui.dp(host, 9), Ui.dp(host, 4));
            plus.setContentDescription("New tab");
            plus.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    listener.onNewTab(false);
                }
            });
            strip.addView(plus);
        }
    }
}
