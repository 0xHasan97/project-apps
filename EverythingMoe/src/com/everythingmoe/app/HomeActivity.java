package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public class HomeActivity extends Activity {

    private EditText searchField;
    private ScrollView categoryScroll;
    private GridView resultsGrid;
    private TextView resultsEmpty;
    private SiteAdapter adapter;
    private TextView subtitle;
    private boolean shownNsfw;

    /** The theme this screen was drawn with, so a change can rebuild it. */
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        BuiltinScripts.seed(this);
        Downloads.init(getApplicationContext());
        AppUpdater.checkInBackground(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(Ui.dp(this, 20), Ui.dp(this, 26), Ui.dp(this, 20), Ui.dp(this, 10));

        TextView title = Ui.label(this, "EverythingMoe", 26f, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(titleRow);

        final boolean nsfw = Extras.nsfwEnabled(this);
        shownNsfw = nsfw;

        LinearLayout pills = new LinearLayout(this);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.setGravity(Gravity.END);
        pills.setPadding(0, Ui.dp(this, 12), 0, 0);

        final TextView nsfwBadge = Ui.label(this, "18+", 11f,
                nsfw ? 0xFF0A0E13 : Ui.TEXT_DIM, true);
        nsfwBadge.setGravity(Gravity.CENTER);
        nsfwBadge.setContentDescription(nsfw
                ? "Hide NSFW sections" : "Show NSFW sections");
        nsfwBadge.setBackground(nsfw ? Ui.solid(this, Ui.RED, 12f)
                : Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
        nsfwBadge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Extras.setNsfwEnabled(HomeActivity.this, !nsfw);
                recreate();
            }
        });
        pills.addView(nsfwBadge, iconSlot(0));

        ImageView extensions = icon(R.drawable.ic_extension, Ui.ACCENT, "Extensions",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(HomeActivity.this, ExtensionsActivity.class));
                    }
                });
        pills.addView(extensions, iconSlot(8));

        ImageView settings = icon(R.drawable.ic_settings, Ui.TEXT, "Settings",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(HomeActivity.this, SettingsActivity.class));
                    }
                });
        pills.addView(settings, iconSlot(8));
        header.addView(pills);

        subtitle = Ui.label(this, "", 12f, Ui.TEXT_DIM, false);
        subtitle.setPadding(0, Ui.dp(this, 4), 0, 0);
        header.addView(subtitle);
        root.addView(header);

        searchField = new EditText(this);
        searchField.setHint("Search sites, domains, tags");
        searchField.setHintTextColor(Ui.HINT);
        searchField.setTextColor(Ui.TEXT);
        searchField.setTextSize(14f);
        searchField.setSingleLine(true);
        searchField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchField.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
        searchField.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.leftMargin = Ui.dp(this, 20);
        searchLp.rightMargin = Ui.dp(this, 20);
        searchLp.bottomMargin = Ui.dp(this, 12);
        root.addView(searchField, searchLp);

        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        categoryScroll = new ScrollView(this);
        categoryScroll.setClipToPadding(false);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 24));
        buildCategoryTiles(grid);
        categoryScroll.addView(grid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(categoryScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        resultsGrid = new GridView(this);
        resultsGrid.setNumColumns(2);
        resultsGrid.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 16));
        resultsGrid.setClipToPadding(false);
        resultsGrid.setVerticalSpacing(0);
        resultsGrid.setVisibility(View.GONE);
        adapter = new SiteAdapter(this);
        adapter.setShowSection(true);
        resultsGrid.setAdapter(adapter);
        content.addView(resultsGrid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        resultsEmpty = Ui.centered(this, "No site matches that search", 13f, Ui.TEXT_DIM);
        resultsEmpty.setVisibility(View.GONE);
        content.addView(resultsEmpty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        setContentView(root);
        SystemBars.install(this, root);

        if (savedInstanceState == null) {
            // A first install has no icons at all; the catalogue fills itself once, and
            // an install that already holds them is left alone.
            LogoPack.firstRun(this);
        }

        int total = Catalog.totalSites(this, nsfw);
        int categories = Catalog.sections(this, nsfw).size();
        subtitle.setText(total + " sites across " + categories + " categories"
                + (nsfw ? " \u00b7 NSFW shown" : "") + " \u00b7 everythingmoe.com");

        searchField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void filter(String query) {
        if (query == null || query.trim().length() == 0) {
            categoryScroll.setVisibility(View.VISIBLE);
            resultsGrid.setVisibility(View.GONE);
            resultsEmpty.setVisibility(View.GONE);
            return;
        }
        List<Catalog.Site> matches = Catalog.search(this, query, Extras.nsfwEnabled(this));
        adapter.setItems(matches);
        categoryScroll.setVisibility(View.GONE);
        resultsGrid.setVisibility(View.VISIBLE);
        resultsEmpty.setVisibility(matches.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void buildCategoryTiles(LinearLayout grid) {
        List<Catalog.Section> sections = Catalog.sections(this, Extras.nsfwEnabled(this));
        for (int i = 0; i < sections.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.TOP);
            row.addView(tile(sections.get(i)), weight());
            if (i + 1 < sections.size()) {
                row.addView(tile(sections.get(i + 1)), weight());
            } else {
                View spacer = new View(this);
                row.addView(spacer, weight());
            }
            grid.addView(row);
        }
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5));
        return lp;
    }

    private View tile(final Catalog.Section section) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        card.setBackground(Ui.rounded(this,
                section.nsfw ? Ui.RED_SURFACE : Ui.SURFACE,
                section.nsfw ? Ui.RED_STROKE : Ui.STROKE, 16f));

        TextView name = Ui.label(this, section.shortName, 17f,
                section.nsfw ? Ui.RED : Ui.TEXT, true);
        card.addView(name);

        TextView count = Ui.label(this, section.sites.size() + " sites", 11f, Ui.ACCENT, true);
        count.setPadding(0, Ui.dp(this, 3), 0, 0);
        card.addView(count);

        StringBuilder preview = new StringBuilder();
        for (int i = 0; i < section.sites.size() && i < 3; i++) {
            if (preview.length() > 0) {
                preview.append(" \u00b7 ");
            }
            preview.append(section.sites.get(i).name);
        }
        TextView hint = Ui.label(this, preview.toString(), 10f, Ui.TEXT_DIM, false);
        hint.setMaxLines(2);
        hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hint.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(hint);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(HomeActivity.this, SitesActivity.class);
                intent.putExtra(SitesActivity.EXTRA_SECTION, section.id);
                startActivity(intent);
            }
        });
        return card;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // A theme picked in Settings rebuilds this screen on the way back.
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        getWindow().setStatusBarColor(Ui.BG);
        // Settings can flip NSFW while this screen is behind it.
        if (shownNsfw != Extras.nsfwEnabled(this)) {
            recreate();
        }
    }

    private ImageView icon(int drawable, int tint, String description,
            View.OnClickListener listener) {
        ImageView view = new ImageView(this);
        view.setImageResource(drawable);
        view.setColorFilter(tint);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
        int pad = Ui.dp(this, 10);
        view.setPadding(pad, pad, pad, pad);
        view.setContentDescription(description);
        view.setOnClickListener(listener);
        return view;
    }

    private LinearLayout.LayoutParams iconSlot(int leftMargin) {
        int size = Ui.dp(this, 40);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.leftMargin = Ui.dp(this, leftMargin);
        return lp;
    }
}