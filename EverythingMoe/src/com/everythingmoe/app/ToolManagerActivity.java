package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * One door for the tools. Each entry opens its own window, so a person looking for
 * userscripts is never shown the block lists and the other way round.
 */
public class ToolManagerActivity extends Activity {

    private int paintedTheme;
    private boolean resumedOnce;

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
        if (resumedOnce) {
            // Coming back from a tool window can change its one-line status (downloaded or not).
            buildUi();
        } else {
            resumedOnce = true;
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, false);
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
        titles.addView(Ui.label(this, R.string.lbl_tool_manager, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_each_tool_has_its, 11f, Ui.TEXT_DIM, false));
        bar.addView(titles);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4));

        card.addView(entry("Private DNS & VPN",
                DnsVpnService.networkSummary(this),
                DnsActivity.class));
        card.addView(divider());
        card.addView(entry("Ads & trackers",
                adState(),
                AdsToolsActivity.class));
        card.addView(divider());
        card.addView(entry("Extensions",
                Extras.extensionsEnabled(this)
                        ? "Stylesheet extensions that reshape pages \u00b7 on"
                        : "Stylesheet extensions that reshape pages \u00b7 off",
                ExtensionsToolsActivity.class));
        card.addView(divider());
        card.addView(entry("Userscripts",
                Extras.scriptsEnabled(this)
                        ? Userscripts.load(this).size() + " installed \u00b7 running"
                        : Userscripts.load(this).size() + " installed \u00b7 paused",
                UserscriptsActivity.class));
        card.addView(divider());
        card.addView(entry("Tools", "Catalog switches, logo and account packs",
                ToolsActivity.class));
        card.addView(divider());
        card.addView(entry("Offline Toolbox",
                OfflineToolbox.installed(this)
                        ? "549 browser tools \u00b7 on this phone, works offline"
                        : "549 browser tools \u00b7 download once, then offline",
                OfflineToolboxActivity.class));
        // The full build adds its FFmpeg window here; lite has no FFmpeg at all.
        if (Sounds.hasExtraTool()) {
            card.addView(divider());
            card.addView(entry(Sounds.extraToolTitle(), Sounds.extraToolDetail(this),
                    Sounds.extraToolIntent(this)));
        }

        content.addView(card);
        setContentView(root);
        SystemBars.install(this, root);
    }

    private String adState() {
        if (!Extras.adBlockEnabled(this)) {
            return "Block lists off";
        }
        if (!Blocker.ready()) {
            return "Block lists on \u00b7 preparing";
        }
        return Blocker.adHosts() + " ad hosts, " + Blocker.trackerHosts() + " tracker hosts";
    }

    private View entry(String title, String detail, final Class<?> target) {
        return buildEntry(title, detail, new Intent(this, target), true);
    }

    private View entry(String title, String detail, final Intent intent) {
        return buildEntry(title, detail, intent, true);
    }

    /**
     * Builds one row; opens false would leave it as an answer rather than a door.
     */
    private View buildEntry(String title, String detail, final Intent intent, boolean opens) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        row.setClickable(opens);
        row.setFocusable(opens);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.label(this, title, 15f, Ui.TEXT, false));
        TextView more = Ui.label(this, detail, 11f, Ui.TEXT_DIM, false);
        more.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(more);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (opens) {
            TextView arrow = Ui.label(this, R.string.lbl_sym_203a, 20f, Ui.HINT, false);
            arrow.setPadding(Ui.dp(this, 8), 0, 0, 0);
            row.addView(arrow);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(intent);
                }
            });
        }
        return row;
    }

    private View divider() {
        View line = new View(this);
        line.setBackgroundColor(Ui.STROKE);
        line.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 0.5f))));
        return line;
    }
}
