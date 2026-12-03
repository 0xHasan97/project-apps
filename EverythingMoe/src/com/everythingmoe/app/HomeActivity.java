package com.everythingmoe.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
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
    /** The category grid, rebuilt on the way back so its counts are current. */
    private LinearLayout grid;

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
        grid = new LinearLayout(this);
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
                + (nsfw ? " \u00b7 NSFW shown" : ""));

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
        // Favourite and History come first, as a pair of their own: they are the
        // collections the reader keeps, not a part of the catalogue.
        LinearLayout first = new LinearLayout(this);
        first.setOrientation(LinearLayout.HORIZONTAL);
        first.setGravity(Gravity.TOP);
        first.addView(collection(SitesActivity.FAVOURITES, "Favourite",
                Collections.favourites(this).size(), true), weight());
        first.addView(collection(SitesActivity.HISTORY, "History",
                Collections.history(this).size(), false), weight());
        grid.addView(first);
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

    /** Every card is this tall, so the grid is a grid and not a ragged column. */
    private static final int CARD_HEIGHT_DP = 100;

    /**
     * One card: the name and its mark on the top row, the count under the name, the
     * few site names at the foot. Drawn once for the sections and once for the two
     * collections, so all thirty-six boxes are the same box.
     */
    private View card(final String sectionId, String name, String count, String preview,
            String mark, boolean adult, int markTint) {
        // The two collections are not sections, so they do not wear a section's card:
        // each gets a surface of its own, mixed from its mark's hue into the surface the
        // current mode and effect already uses, so the pair stands out without leaving
        // the look in use. Adult sections keep the red they always had.
        boolean collection = SitesActivity.FAVOURITES.equals(sectionId)
                || SitesActivity.HISTORY.equals(sectionId);
        boolean soft = "ai".equals(sectionId) || "search".equals(sectionId);
        int surface = adult ? Ui.RED_SURFACE : Ui.SURFACE;
        int stroke = adult ? Ui.RED_STROKE : Ui.STROKE;
        int titleInk = adult ? Ui.RED : Ui.TEXT;
        int countInk = Ui.ACCENT;
        if (collection) {
            surface = Ui.blend(Ui.SURFACE, markTint, Ui.light ? 0.10f : 0.15f);
            stroke = Ui.withAlpha(markTint, Ui.light ? 0.40f : 0.45f);
            titleInk = Ui.blend(markTint, Ui.TEXT, Ui.light ? 0.42f : 0.28f);
            countInk = titleInk;
        } else if (soft) {
            // AI and Search carry a paler wash than the two collections: the same
            // custom surface, at half the strength, so they read as their own pair
            // under Favourite and History without rivaling them.
            surface = Ui.blend(Ui.SURFACE, markTint, Ui.light ? 0.05f : 0.08f);
            stroke = Ui.withAlpha(markTint, Ui.light ? 0.30f : 0.36f);
            titleInk = Ui.blend(markTint, Ui.TEXT, Ui.light ? 0.24f : 0.18f);
            countInk = titleInk;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        box.setBackground(Ui.rounded(this, surface, stroke, 16f));

        // The top row: the name takes the room it needs, the mark keeps its corner.
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.TOP);

        // One line for the name on every card, so the count keeps the same height
        // under it and the icons keep the same width: only a card's own height differs.
        TextView title = Ui.label(this, name, 16f, titleInk, true);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.rightMargin = Ui.dp(this, 6);
        top.addView(title, titleParams);

        Mark markView = new Mark(this, mark, markTint);
        top.addView(markView, new LinearLayout.LayoutParams(Ui.dp(this, 22),
                Ui.dp(this, 22)));
        box.addView(top);

        TextView total = Ui.label(this, count, 11f, countInk, true);
        total.setPadding(0, Ui.dp(this, 2), 0, 0);
        box.addView(total);

        // The count and the preview stay together at the top; an adult card's own
        // taller name leaves one line short, and the empty space falls to the foot.
        TextView hint = Ui.label(this, preview, 10f, Ui.TEXT_DIM, false);
        hint.setMaxLines(2);
        hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hint.setPadding(0, Ui.dp(this, 5), 0, 0);
        box.addView(hint);


        box.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(HomeActivity.this, SitesActivity.class);
                intent.putExtra(SitesActivity.EXTRA_SECTION, sectionId);
                startActivity(intent);
            }
        });
        box.setContentDescription(name + ", " + count);
        return box;
    }

    private View tile(final Catalog.Section section) {
        StringBuilder preview = new StringBuilder();
        for (int i = 0; i < section.sites.size() && i < 3; i++) {
            if (preview.length() > 0) {
                preview.append(" \u00b7 ");
            }
            preview.append(section.sites.get(i).name);
        }
        View box = card(section.id, section.shortName, section.sites.size() + " sites",
                preview.toString(), section.id, section.nsfw, Glyphs.tint(section.id));
        return sized(box);
    }

    private View collection(final String id, String name, int count, boolean heart) {
        View box = card(id, name, count + (count == 1 ? " site" : " sites"),
                heart ? "Sites you kept, in the order you kept them"
                        : "Sites you opened, newest first",
                heart ? "favourite" : "history", false,
                Glyphs.tint(heart ? "favourite" : "history"));
        return sized(box);
    }

    /** Half a row, with the card's one height, so the rows never stagger. */
    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                Ui.dp(this, CARD_HEIGHT_DP), 1f);
        lp.setMargins(Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5));
        return lp;
    }

    /** Kept for the height alone: the row's weight() gives the width. */
    private View sized(View card) {
        card.setMinimumHeight(Ui.dp(this, CARD_HEIGHT_DP));
        return card;
    }

    /** A category mark, or the heart and the clock, in the card's corner. */
    private static final class Mark extends View {

        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String glyph;

        Mark(Context context, String glyph, int tint) {
            super(context);
            this.glyph = glyph;
            ink.setColor(tint);
            // The card takes the tap, so the mark must not take it away.
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float size = Math.min(getWidth(), getHeight());
            // The same margin the drawn glyphs keep inside their 24 unit grid.
            float inset = size * 0.1f;
            float end = size - inset;
            if ("favourite".equals(glyph)) {
                Marks.heart(canvas, inset, inset, end, size * 0.92f, ink, true);
                return;
            }
            if ("history".equals(glyph)) {
                Marks.clock(canvas, inset, inset, end, end, ink, false);
                return;
            }
            Glyphs.draw(canvas, glyph, 0, 0, size, ink);
        }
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
        // Pinning, visiting and clearing history all happen behind this screen.
        if (grid != null) {
            grid.removeAllViews();
            buildCategoryTiles(grid);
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
    @Override
    protected void onStop() {
        super.onStop();
        Sync.autosave(this);
        DriveSync.autosave(this);
    }
}