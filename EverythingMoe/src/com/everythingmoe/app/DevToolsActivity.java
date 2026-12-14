package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Developer tools. The console and the uncaught errors of the page you last opened are
 * real. Chrome's own inspector is a desktop tool and is offered as a hand over rather
 * than faked: this window says plainly what it can and cannot do here.
 */
public class DevToolsActivity extends Activity {

    private int paintedTheme;
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        rebuild();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        TextView back = Ui.label(this, "\u2190", 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, "DevTools", 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "Inspector for the pages you open here", 11f, Ui.TEXT_DIM,
                false));
        bar.addView(titles);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
        rebuild();
    }

    private void rebuild() {
        if (content == null) {
            return;
        }
        content.removeAllViews();

        LinearLayout about = card("What DevTools is");
        TextView text = Ui.label(this,
                "DevTools (developer tools) are built-in utilities, most commonly inside web "
                        + "browsers like Chrome DevTools and Microsoft Edge, that let you inspect, "
                        + "edit and debug websites and web apps live. You can usually open them by "
                        + "pressing F12 or Ctrl+Shift+I (Cmd+Option+I on Mac), or by right-clicking "
                        + "a page and picking Inspect.",
                12f, Ui.TEXT_DIM, false);
        text.setLineSpacing(Ui.dp(this, 2), 1f);
        about.addView(text);
        content.addView(about);

        addConsoleCard();
        addHandOverCard();
    }

    /** The page's own console, which is the part that can be read from the phone. */
    private void addConsoleCard() {
        final List<AndroidBridge.Entry> log = AndroidBridge.entries();
        String page = AndroidBridge.page();
        String host = page;
        int cut = page.indexOf("://");
        if (cut >= 0) {
            host = page.substring(cut + 3);
            int slash = host.indexOf('/');
            if (slash > 0) {
                host = host.substring(0, slash);
            }
        }

        LinearLayout card = card("Console" + (host.length() > 0 ? " \u00b7 " + host : ""));
        int errors = AndroidBridge.errorCount();
        String line;
        if (log.isEmpty()) {
            line = "No messages from the page yet.";
        } else {
            line = log.size() + (log.size() == 1 ? " message" : " messages")
                    + (errors > 0 ? " \u00b7 " + errors + (errors == 1 ? " error" : " errors")
                    : " \u00b7 no errors");
        }
        TextView summary = Ui.label(this, line, 11f,
                errors > 0 ? Ui.RED : (log.isEmpty() ? Ui.HINT : Ui.TEXT_DIM), false);
        card.addView(summary);

        if (log.isEmpty()) {
            TextView how = Ui.label(this,
                    "Open a page in the browser, then come back. Its console output and its "
                            + "uncaught errors are collected from that moment on, and cleared "
                            + "each time a new page starts loading, as on a desktop.",
                    11f, Ui.HINT, false);
            how.setPadding(0, Ui.dp(this, 6), 0, 0);
            card.addView(how);
        } else {
            LinearLayout lines = new LinearLayout(this);
            lines.setOrientation(LinearLayout.VERTICAL);
            lines.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
            lines.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
            for (AndroidBridge.Entry entry : log) {
                lines.addView(consoleLine(entry));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 8);
            lines.setLayoutParams(lp);
            card.addView(lines);
        }

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, Ui.dp(this, 10), 0, 0);
        buttons.addView(button("Clear", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AndroidBridge.clear();
                rebuild();
            }
        }));
        buttons.addView(button("Open the browser", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(DevToolsActivity.this, HomeActivity.class));
            }
        }));
        card.addView(buttons);
        content.addView(card);
    }

    private View consoleLine(AndroidBridge.Entry entry) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 3));

        TextView text = Ui.label(this, entry.text, 11.5f,
                "error".equals(entry.level) ? Ui.RED
                        : ("warning".equals(entry.level) ? Ui.ACCENT : Ui.TEXT), false);
        text.setTextIsSelectable(true);
        row.addView(text);

        String where = entry.source == null || entry.source.length() == 0
                ? entry.level
                : entry.level + " \u00b7 " + entry.source + (entry.line > 0 ? ":" + entry.line : "");
        row.addView(Ui.label(this, where, 9.5f, Ui.HINT, false));
        return row;
    }

    /** Chrome's inspector lives on a desktop; this says so and offers the page address. */
    private void addHandOverCard() {
        LinearLayout card = card("The full inspector");
        TextView text = Ui.label(this,
                AndroidBridge.inspectPossible()
                        ? "This is a " + AndroidBridge.buildKind() + ", so the page can be "
                        + "inspected from a desktop: connect the phone by USB, open "
                        + "chrome://inspect in desktop Chrome and pick this app's WebView."
                        : "This is a " + AndroidBridge.buildKind() + ", so chrome://inspect "
                        + "cannot attach to it. Device mirroring tools show the screen only, "
                        + "not the console.",
                12f, Ui.TEXT_DIM, false);
        text.setLineSpacing(Ui.dp(this, 2), 1f);
        card.addView(text);

        String page = AndroidBridge.page();
        if (page.length() > 0 && "local".equals(remote(page))) {
            card.addView(button("Open " + shortHost(page) + " in Chrome", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(page)));
                    } catch (Throwable error) {
                        Toast.makeText(DevToolsActivity.this,
                                "No browser is installed to open it.", Toast.LENGTH_LONG).show();
                    }
                }
            }));
        }
        content.addView(card);
    }

    private String remote(String address) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(
                address == null ? "https://" : address));
        PackageManager manager = getPackageManager();
        List<ResolveInfo> handlers = manager.queryIntentActivities(intent, 0);
        return handlers == null || handlers.isEmpty() ? "none" : "local";
    }

    private String shortHost(String address) {
        int cut = address.indexOf("://");
        String host = cut < 0 ? address : address.substring(cut + 3);
        int slash = host.indexOf('/');
        return slash > 0 ? host.substring(0, slash) : host;
    }

    private View button(String title, View.OnClickListener listener) {
        TextView view = Ui.label(this, title, 12.5f, Ui.TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        view.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 18f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 8);
        lp.topMargin = Ui.dp(this, 6);
        view.setLayoutParams(lp);
        view.setOnClickListener(listener);
        return view;
    }

    private LinearLayout card(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 16);
        card.setLayoutParams(lp);
        if (title != null) {
            card.addView(Ui.label(this, title, 15f, Ui.TEXT, true));
            View gap = new View(this);
            gap.setLayoutParams(new LinearLayout.LayoutParams(1, Ui.dp(this, 8)));
            card.addView(gap);
        }
        return card;
    }
}
