package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class ExtensionsActivity extends Activity {

    /** Ad and tracker blocking, the addresses it stops, and the lists it keeps. */
    private LinearLayout content;
    private boolean statsRefreshScheduled;
    private int statsRefreshTries;

    /** The theme this screen was drawn with, so a change can rebuild it. */
    private int paintedTheme;

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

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
        titles.addView(Ui.label(this, R.string.lbl_ads_trackers, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_the_block_settings_in, 11f, Ui.TEXT_DIM, false));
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

        Blocker.warmUp(getApplicationContext());
        rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        rebuild();
        if (BuiltinScripts.checkDue(this)) {
            // The scripts are no longer shown here, but they still get their updates.
            BuiltinScripts.checkUpdates(this, null);
        }
    }

    private void rebuild() {
        content.removeAllViews();
        addBlockingCard();
        addAboutCard();
        if (!Blocker.ready() && !statsRefreshScheduled && statsRefreshTries < 6) {
            statsRefreshTries++;
            statsRefreshScheduled = true;
            content.postDelayed(new Runnable() {
                @Override
                public void run() {
                    statsRefreshScheduled = false;
                    rebuild();
                }
            }, 900);
        }
    }
    private LinearLayout card(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 12));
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

    private View pill(String text, boolean selected, boolean standard) {
        TextView view = Ui.label(this, text, 12f, selected ? Ui.ON_ACCENT : Ui.TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
        view.setBackground(selected ? Ui.solid(this, Ui.ACCENT, 20f)
                : Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 20f));
        view.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final boolean aggressive = !standard;
        view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Extras.setAggressive(ExtensionsActivity.this, aggressive);
                Extras.bumpVersion(ExtensionsActivity.this);
                if (aggressive) {
                    Blocker.ensureLevel(getApplicationContext());
                }
                rebuild();
            }
        });
        return view;
    }
    private View actionRow(String title, String subtitle, View.OnClickListener listener) {
        return actionRow(title, subtitle, false, listener);
    }

    /** An 18+ row is painted with the theme's red and carries a small badge. */
    private View actionRow(String title, String subtitle, boolean adult,
            View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.label(this, title, 14f, adult ? Ui.RED : Ui.TEXT, false));
        TextView sub = Ui.label(this, subtitle, 11f, adult ? Ui.RED_DIM : Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (adult) {
            row.addView(adultBadge());
        }

        row.setOnClickListener(listener);
        row.setClickable(true);
        return row;
    }
    private TextView adultBadge() {
        TextView badge = Ui.label(this, R.string.lbl_18, 10f, Ui.RED, true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
        badge.setBackground(Ui.rounded(this, Ui.RED_SURFACE, Ui.RED_STROKE, 9f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = Ui.dp(this, 12);
        badge.setLayoutParams(params);
        return badge;
    }

    private boolean isAdult(Userscripts.Script script) {
        return Userscripts.adult(script) || BuiltinScripts.adultSource(script.source);
    }
    private void addBlockingCard() {
        LinearLayout card = card("Ad and tracker blocking");

        Switch toggle = new Switch(this);
        Ui.styleSwitch(toggle);
        toggle.setText("Block ads and trackers");
        toggle.setTextColor(Ui.TEXT);
        toggle.setTextSize(14f);
        toggle.setChecked(Extras.adBlockEnabled(this));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Extras.setAdBlockEnabled(ExtensionsActivity.this, isChecked);
                Extras.bumpVersion(ExtensionsActivity.this);
                Blocker.warmUp(getApplicationContext());
            }
        });
        card.addView(toggle);

        String stats;
        if (Blocker.ready()) {
            stats = Blocker.adHosts() + " ad hosts";
            if (Blocker.trackerHosts() > 0) {
                stats = stats + " and " + Blocker.trackerHosts() + " tracker hosts";
            }
        } else {
            stats = "Loading filter lists...";
        }
        TextView detail = Ui.label(this, stats, 11f, Ui.TEXT_DIM, false);
        detail.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        card.addView(detail);

        LinearLayout levels = new LinearLayout(this);
        levels.setOrientation(LinearLayout.HORIZONTAL);
        levels.addView(pill("Standard", !Extras.aggressive(this), true));
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 8), 0));
        levels.addView(gap);
        levels.addView(pill("Aggressive", Extras.aggressive(this), false));
        card.addView(levels);

        TextView note = Ui.label(this, Extras.aggressive(this)
                ? "Aggressive also cuts analytics and tracking beacons."
                : "Standard cuts ad networks and keeps analytics working.",
                11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        card.addView(note);

        card.addView(actionRow("Custom blocked domains",
                lineCount(Extras.customDomains(this)) + " added",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        editCustomDomains();
                    }
                }));

        card.addView(actionRow("Custom hide rules",
                lineCount(Extras.customSelectors(this)) + " selectors",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        editCustomSelectors();
                    }
                }));

        card.addView(actionRow("Sites with blocking off",
                Extras.sitesWithBlockingOff(this).size() + " sites",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showExceptions();
                    }
                }));

        content.addView(card);
    }

    private int lineCount(String raw) {
        int count = 0;
        for (String line : raw.split("\n")) {
            if (line.trim().length() > 0) {
                count++;
            }
        }
        return count;
    }

    private View dialogField(String value, String hint, boolean monospace) {
        EditText field = new EditText(this);
        field.setText(value);
        field.setTextSize(12f);
        field.setTextColor(Ui.TEXT);
        field.setHint(hint);
        field.setHintTextColor(Ui.HINT);
        field.setMinLines(6);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        if (monospace) {
            field.setTypeface(Typeface.MONOSPACE);
        }
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        wrap.addView(field);
        return wrap;
    }

    private void editCustomDomains() {
        final EditText field = new EditText(this);
        field.setText(Extras.customDomains(this));
        field.setHint("one domain per line, e.g. ads.example.com");
        field.setHintTextColor(Ui.HINT);
        field.setTextColor(Ui.TEXT);
        field.setMinLines(6);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setTypeface(Typeface.MONOSPACE);
        field.setTextSize(12f);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        wrap.addView(field);
        Pop.of(this)
                .heading("Custom blocked domains")
                .extra(wrap)
                .action("Save", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        Extras.setCustomDomains(ExtensionsActivity.this,
                                field.getText().toString());
                        Extras.bumpVersion(ExtensionsActivity.this);
                        rebuild();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private void editCustomSelectors() {
        final EditText field = new EditText(this);
        field.setText(Extras.customSelectors(this));
        field.setHint("one CSS selector per line, e.g. .ad-banner");
        field.setHintTextColor(Ui.HINT);
        field.setTextColor(Ui.TEXT);
        field.setMinLines(6);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setTypeface(Typeface.MONOSPACE);
        field.setTextSize(12f);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        wrap.addView(field);
        Pop.of(this)
                .heading("Custom hide rules")
                .extra(wrap)
                .action("Save", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        Extras.setCustomSelectors(ExtensionsActivity.this,
                                field.getText().toString());
                        Extras.bumpVersion(ExtensionsActivity.this);
                        rebuild();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private void showExceptions() {
        Set<String> sites = Extras.sitesWithBlockingOff(this);
        StringBuilder message = new StringBuilder();
        for (String site : sites) {
            if (message.length() > 0) {
                message.append('\n');
            }
            message.append(site);
        }
        if (message.length() == 0) {
            message.append("No sites yet. Open a page and use the menu item to turn blocking off for it.");
        }
        Pop.of(this)
                .heading("Sites with blocking off")
                .body(message.toString())
                .action("Clear all", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        Extras.prefs(ExtensionsActivity.this).edit()
                                .putString("exceptions", "").apply();
                        Extras.bumpVersion(ExtensionsActivity.this);
                        rebuild();
                    }
                })
                .action("Close", Ui.ACCENT, null)
                .show();
    }
    private void addAboutCard() {
        LinearLayout card = card("Where the rest lives");
        TextView text = Ui.label(this,
                "Android WebView cannot load Chrome extensions (.crx), so uBlock Origin Lite and "
                        + "Tampermonkey cannot be installed as extensions here. This app provides the "
                        + "same jobs natively, each in its own window of the tool manager: the ad "
                        + "and tracker lists under Ads & trackers, the stylesheet extensions under "
                        + "Extensions, and the Tampermonkey style userscript engine with the GM_* "
                        + "API under Userscripts.",
                12f, Ui.TEXT_DIM, false);
        text.setLineSpacing(Ui.dp(this, 2), 1f);
        card.addView(text);
        content.addView(card);
    }
}
