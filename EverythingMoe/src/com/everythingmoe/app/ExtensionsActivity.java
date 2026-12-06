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
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class ExtensionsActivity extends Activity {

    /** Curated third-party scripts, installed only when the user taps through. */
    private static final Suggestion[] SUGGESTIONS = new Suggestion[]{
            new Suggestion(
                    "Bypass.city userscript",
                    "Linkvertise bypass \u00b7 official script",
                    "bypass.city's official userscript skips Linkvertise, loot-link, adfoc.us, rekonise and similar shorteners while you browse. It runs only on the sites in its @match list.",
                    "https://api2.adbypass.org/userscript/download/bypass.user.js",
                    "https://bypass.city/how-to-install-userscript",
                    "How to install", false),
            new Suggestion(
                    "Bypass All Shortlinks Debloated",
                    "Shorteners, debloated \u00b7 keep the other bypassers off",
                    "Skips Linkvertise, loot-link, adfoc.us and dozens of other shorteners. This is the maintained debloated fork by gongchandang49, licensed 0BSD. Keep the other Bypass All Shortlinks variants off while this one is enabled; they target the same pages.",
                    "https://openuserjs.org/install/gongchandang49/Bypass_All_Shortlinks_Debloated.user.js",
                    "https://openuserjs.org/scripts/gongchandang49/Bypass_All_Shortlinks_Debloated",
                    "Open script page", false),
            new Suggestion(
                    "Bypass All Shortlinks Manual Captcha",
                    "Shorteners with manual captcha \u00b7 keep the others off",
                    "The manual-captcha version of Bypass All Shortlinks: skips supported shorteners and leaves captchas for you to solve. Licensed GPL-3.0-or-later and CC BY-NC-SA 4.0. Keep the other Bypass All Shortlinks variants off while this one is enabled.",
                    "https://openuserjs.org/install/Bloggerpemula/Bypass_All_Shortlinks_Manual_Captcha.user.js",
                    "https://openuserjs.org/scripts/Bloggerpemula/Bypass_All_Shortlinks_Manual_Captcha",
                    "Open script page", false),
            new Suggestion(
                    "Bypass All Shortlinks",
                    "Original shortener bypass \u00b7 keep the others off",
                    "The original Bypass All Shortlinks release. Skips Linkvertise, adfoc.us and similar shorteners. Keep the Debloated and Manual Captcha variants off while this one is enabled.",
                    "https://update.greasyfork.org/scripts/431691/Bypass%20All%20Shortlinks.user.js",
                    "https://greasyfork.org/en/scripts/431691-bypass-all-shortlinks",
                    "Open script page", false),
            new Suggestion(
                    "Remove Reddit Login Requirement",
                    "Read posts without the mature-content wall \u00b7 patched build",
                    "Removes the mature-content sheet that blocks NSFW Reddit posts for logged-out readers. This installs EverythingMoe's patched build of SoCuul's MIT-licensed script, because the upstream 1.0.13 release only clears the older modal and misses Reddit's current bottom sheet. It does not sign in for you; it only removes the prompt.",
                    "https://raw.githubusercontent.com/0xHasan97/project-apps/main/EverythingMoe/assets/userscript-reddit.user.js",
                    "https://github.com/0xHasan97/project-apps/blob/main/EverythingMoe/assets/userscript-reddit.user.js",
                    "Patched source", true),
            new Suggestion(
                    "Pixeldrain Tweaks",
                    "Direct-download links \u00b7 pixeldrain.com",
                    "Adds direct-download buttons and alternate proxy links to Pixeldrain file pages. It runs only on pixeldrain.com and the mirror domains in its @match list.",
                    "https://update.greasyfork.org/scripts/551561/Pixeldrain%20Tweaks.user.js",
                    "https://greasyfork.org/en/scripts/551561-pixeldrain-tweaks",
                    "Open script page", false)
    };

    private static final class Suggestion {
        final String name;
        final String detail;
        final String about;
        final String install;
        final String page;
        final String pageLabel;
        final boolean adult;

        Suggestion(String name, String detail, String about,
                String install, String page, String pageLabel, boolean adult) {
            this.name = name;
            this.detail = detail;
            this.about = about;
            this.install = install;
            this.page = page;
            this.pageLabel = pageLabel;
            this.adult = adult;
        }
    }

    private LinearLayout content;
    private boolean statsRefreshScheduled;
    private int statsRefreshTries;
    private boolean checkingScripts;

    /** The theme this screen was drawn with, so a change can rebuild it. */
    private int paintedTheme;

    @Override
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
        titles.addView(Ui.label(this, "Extensions", 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "Ad blocking and userscripts", 11f, Ui.TEXT_DIM, false));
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
        if (!checkingScripts && BuiltinScripts.checkDue(this)) {
            checkScriptUpdates(false);
        }
    }

    private void rebuild() {
        content.removeAllViews();
        addBlockingCard();
        addScriptsCard();
        addSuggestedCard();
        addAddUpdateCard();
        addInstalledCard();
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
        TextView badge = Ui.label(this, "18+", 10f, Ui.RED, true);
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
    /** The master switch. Three tables sit under it: suggested, tools, and the scripts in use. */
    private void addScriptsCard() {
        LinearLayout card = card("Userscripts");

        Switch toggle = new Switch(this);
        Ui.styleSwitch(toggle);
        toggle.setText("Run userscripts");
        toggle.setTextColor(Ui.TEXT);
        toggle.setTextSize(14f);
        toggle.setChecked(Extras.scriptsEnabled(this));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Extras.setScriptsEnabled(ExtensionsActivity.this, isChecked);
                Extras.bumpVersion(ExtensionsActivity.this);
            }
        });
        card.addView(toggle);

        TextView note = Ui.label(this,
                "Tampermonkey style scripts with GM_setValue, GM_addStyle, @match, @require and @run-at."
                        + " Rows marked 18+ only run on adult sites.",
                11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(this, 4), 0, 0);
        card.addView(note);

        content.addView(card);
    }

    private void addSuggestedCard() {
        LinearLayout card = card("Suggested userscripts");

        TextView note = Ui.label(this,
                "Curated third-party scripts. Nothing installs until you tap one.", 11f, Ui.TEXT_DIM,
                false);
        note.setPadding(0, 0, 0, Ui.dp(this, 2));
        card.addView(note);

        for (final Suggestion suggestion : SUGGESTIONS) {
            final boolean installed = hasScript(suggestion.install);
            card.addView(actionRow(suggestion.name,
                    installed
                            ? "Installed \u00b7 reinstall or open its script page"
                            : suggestion.detail,
                    suggestion.adult,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showSuggestionDialog(suggestion, installed);
                        }
                    }));
        }

        content.addView(card);
    }

    private void addAddUpdateCard() {
        LinearLayout card = card("Add and update userscripts");

        card.addView(actionRow("Add script from URL",
                "Greasy Fork page or raw .user.js link",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        addFromUrl();
                    }
                }));

        card.addView(actionRow("Paste script code",
                "Paste the ==UserScript== header and the body",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        addFromCode();
                    }
                }));

        card.addView(actionRow("Check for updates",
                BuiltinScripts.lastChecked(this) + ". The " + BuiltinScripts.BUILTINS.length
                        + " built in scripts are fetched from their own source.",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        checkScriptUpdates(true);
                    }
                }));

        content.addView(card);
    }

    private void addInstalledCard() {
        LinearLayout card = card("Added userscripts");
        List<Userscripts.Script> scripts = Userscripts.load(this);

        int adult = 0;
        for (Userscripts.Script script : scripts) {
            if (isAdult(script)) {
                adult++;
            }
        }
        String summary;
        if (scripts.isEmpty()) {
            summary = "No scripts installed yet.";
        } else {
            summary = scripts.size() + (scripts.size() == 1 ? " script" : " scripts") + " installed";
            if (adult > 0) {
                summary = summary + " \u00b7 " + adult + (adult == 1 ? " is 18+" : " are 18+");
            }
        }
        TextView detail = Ui.label(this, summary, 11f, Ui.TEXT_DIM, false);
        detail.setPadding(0, 0, 0, Ui.dp(this, 2));
        card.addView(detail);

        if (scripts.isEmpty()) {
            TextView empty = Ui.label(this,
                    "Install one from the first table, or add your own from a URL.", 12f, Ui.HINT,
                    false);
            empty.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
            card.addView(empty);
        } else {
            for (Userscripts.Script script : scripts) {
                card.addView(scriptRow(script));
            }
        }

        content.addView(card);
    }

    private View scriptRow(final Userscripts.Script script) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));

        boolean adult = isAdult(script);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.label(this, script.name, 13f, adult ? Ui.RED : Ui.TEXT, true));
        String subtitle = script.matchSummary();
        if (script.version != null && script.version.length() > 0) {
            subtitle = "v" + script.version + " \u00b7 " + subtitle;
        }
        if (script.builtin) {
            subtitle = "Built in \u00b7 " + subtitle;
        }
        texts.addView(Ui.label(this, subtitle, 10f, Ui.TEXT_DIM, false));
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(texts);
        if (adult) {
            row.addView(adultBadge());
        }

        Switch enabled = new Switch(this);
        Ui.styleSwitch(enabled);
        enabled.setChecked(script.enabled);
        enabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                List<Userscripts.Script> all = Userscripts.load(ExtensionsActivity.this);
                for (Userscripts.Script item : all) {
                    if (item.id.equals(script.id)) {
                        item.enabled = isChecked;
                    }
                }
                Userscripts.store(ExtensionsActivity.this, all);
                Extras.bumpVersion(ExtensionsActivity.this);
            }
        });
        row.addView(enabled);

        TextView remove = Ui.label(this, "\u2715", 15f, Ui.TEXT_DIM, false);
        remove.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
        remove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<Userscripts.Script> all = Userscripts.load(ExtensionsActivity.this);
                List<Userscripts.Script> kept = new ArrayList<Userscripts.Script>();
                for (Userscripts.Script item : all) {
                    if (!item.id.equals(script.id)) {
                        kept.add(item);
                    }
                }
                Userscripts.store(ExtensionsActivity.this, kept);
                Extras.bumpVersion(ExtensionsActivity.this);
                Toast.makeText(ExtensionsActivity.this, "Removed " + script.name,
                        Toast.LENGTH_SHORT).show();
                rebuild();
            }
        });
        if (!script.builtin) {
            row.addView(remove);
        }
        return row;
    }

    private void checkScriptUpdates(final boolean manual) {
        if (checkingScripts) {
            return;
        }
        checkingScripts = true;
        if (manual) {
            Toast.makeText(this, "Checking the script sites...", Toast.LENGTH_SHORT).show();
        }
        BuiltinScripts.checkUpdates(this, new BuiltinScripts.UpdateListener() {
            @Override
            public void onResult(String message) {
                checkingScripts = false;
                if (manual) {
                    Toast.makeText(ExtensionsActivity.this, message, Toast.LENGTH_LONG).show();
                }
                rebuild();
            }
        });
    }

    private void addFromUrl() {
        final EditText field = new EditText(this);
        field.setHint("https://greasyfork.org/scripts/.../code.user.js");
        field.setHintTextColor(Ui.HINT);
        field.setTextColor(Ui.TEXT);
        field.setSingleLine(true);
        field.setTextSize(12f);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        wrap.addView(field);
        Pop.of(this)
                .heading("Add script from URL")
                .extra(wrap)
                .action("Add", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        installFromUrl(field.getText().toString().trim());
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private void installFromUrl(final String url) {
        if (url.length() == 0) {
            return;
        }
        Toast.makeText(this, "Fetching script...", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String code = fetchText(url);
                if (code == null || code.trim().length() == 0) {
                    showResult("Could not download that script");
                    return;
                }
                Userscripts.Script script = Userscripts.parse(code, url);
                String missing = Userscripts.resolveRequires(script, new Userscripts.Fetcher() {
                    @Override
                    public String fetch(String address) {
                        return fetchText(address);
                    }
                });
                if (missing != null) {
                    showResult("Could not download a file this script requires");
                    return;
                }
                List<Userscripts.Script> all = Userscripts.load(ExtensionsActivity.this);
                // Installing the same source again updates in place instead of adding a twin.
                for (int i = all.size() - 1; i >= 0; i--) {
                    if (url.equals(all.get(i).source)) {
                        all.remove(i);
                    }
                }
                all.add(script);
                Userscripts.store(ExtensionsActivity.this, all);
                Extras.bumpVersion(ExtensionsActivity.this);
                showResult("Installed " + script.name);
            }
        }, "em-script-fetch").start();
    }

    private boolean hasScript(String source) {
        for (Userscripts.Script script : Userscripts.load(this)) {
            if (source != null && source.equals(script.source)) {
                return true;
            }
        }
        return false;
    }

    private void showSuggestionDialog(final Suggestion suggestion, boolean installed) {
        String text = suggestion.about
                + "\n\nEverythingMoe runs it in its own userscript engine, so no Tampermonkey is needed. "
                + "Third-party scripts are not reviewed by EverythingMoe and run only on the sites in their @match list.";
        Pop.of(this)
                .heading(suggestion.name)
                .body(text)
                .action(installed ? "Reinstall or update" : "Install script", Ui.ACCENT,
                        new Runnable() {
                            @Override
                            public void run() {
                                installFromUrl(suggestion.install);
                            }
                        })
                .action(suggestion.pageLabel, Ui.TEXT_DIM, new Runnable() {
                    @Override
                    public void run() {
                        openSuggestionPage(suggestion);
                    }
                })
                .action("Close", Ui.TEXT_DIM, null)
                .show();
    }

    private void openSuggestionPage(Suggestion suggestion) {
        Intent intent = new Intent(this, BrowserActivity.class);
        intent.putExtra(BrowserActivity.EXTRA_URL, suggestion.page);
        intent.putExtra(BrowserActivity.EXTRA_NAME, suggestion.name);
        startActivity(intent);
    }

    private void addFromCode() {
        final EditText nameField = new EditText(this);
        nameField.setHint("Name (optional)");
        nameField.setHintTextColor(Ui.HINT);
        nameField.setTextColor(Ui.TEXT);
        nameField.setSingleLine(true);
        nameField.setTextSize(13f);
        final EditText codeField = new EditText(this);
        codeField.setHint("// ==UserScript==");
        codeField.setHintTextColor(Ui.HINT);
        codeField.setTextColor(Ui.TEXT);
        codeField.setTypeface(Typeface.MONOSPACE);
        codeField.setTextSize(11f);
        codeField.setMinLines(8);
        codeField.setGravity(Gravity.TOP | Gravity.START);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        wrap.addView(nameField);
        wrap.addView(codeField);
        Pop.of(this)
                .heading("Paste script code")
                .extra(wrap)
                .action("Add", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        String code = codeField.getText().toString();
                        if (code.trim().length() == 0) {
                            return;
                        }
                        Userscripts.Script script = Userscripts.parse(code, "pasted");
                        String givenName = nameField.getText().toString().trim();
                        if (givenName.length() > 0) {
                            script.name = givenName;
                        }
                        List<Userscripts.Script> all = Userscripts.load(ExtensionsActivity.this);
                        all.add(script);
                        Userscripts.store(ExtensionsActivity.this, all);
                        Extras.bumpVersion(ExtensionsActivity.this);
                        Toast.makeText(ExtensionsActivity.this, "Added " + script.name,
                                Toast.LENGTH_SHORT).show();
                        rebuild();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private void showResult(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(ExtensionsActivity.this, message, Toast.LENGTH_SHORT).show();
                rebuild();
            }
        });
    }

    private String fetchText(String address) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(address);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.7339.207 Mobile Safari/537.36");
            connection.setInstanceFollowRedirects(true);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), "UTF-8"));
            StringBuilder text = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                text.append(line).append('\n');
                if (text.length() > 2000000) {
                    break;
                }
            }
            reader.close();
            return text.toString();
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private void addAboutCard() {
        LinearLayout card = card("About extensions");
        TextView text = Ui.label(this,
                "Android WebView cannot load Chrome extensions (.crx), so uBlock Origin Lite and "
                        + "Tampermonkey cannot be installed as extensions here. This app provides the "
                        + "same jobs natively: uBlock style network and element blocking from the "
                        + "EasyList and EasyPrivacy lists, and a Tampermonkey style userscript "
                        + "engine with the GM_* API. Filters, levels, per-site exceptions and every "
                        + "script can be turned on or off here at any time.",
                12f, Ui.TEXT_DIM, false);
        text.setLineSpacing(Ui.dp(this, 2), 1f);
        card.addView(text);
        content.addView(card);
    }
}