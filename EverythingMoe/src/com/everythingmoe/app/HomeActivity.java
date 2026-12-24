package com.everythingmoe.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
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

import java.util.ArrayList;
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
    /** The frame that holds the grid; a dragged card floats over it. */
    private FrameLayout contentHost;

    /** The sections in the order shown, and the cards that stand for them. */
    private final List<Catalog.Section> categorySections =
            new ArrayList<Catalog.Section>();
    private final List<View> categoryCards = new ArrayList<View>();

    private final Handler dragHandler = new Handler(Looper.getMainLooper());
    private View dragCard;
    private ImageView dragGhost;
    private View dragTargetCard;
    private int dragFromIndex = -1;
    private int dragTargetIndex = -1;
    private float dragGrabX;
    private float dragGrabY;
    private float touchRawX;
    private float touchRawY;
    private boolean pointerDown;
    private boolean categoryDragActive;

    /** Scrolls while a card is held at the top or the bottom edge of the list. */
    private final Runnable dragAutoScroll = new Runnable() {
        @Override
        public void run() {
            if (!categoryDragActive || categoryScroll == null) {
                return;
            }
            int[] at = new int[2];
            categoryScroll.getLocationOnScreen(at);
            int edge = Ui.dp(HomeActivity.this, 64);
            int step = Ui.dp(HomeActivity.this, 9);
            boolean scrolled = false;
            if (touchRawY < at[1] + edge) {
                categoryScroll.scrollBy(0, -step);
                scrolled = true;
            } else if (touchRawY > at[1] + categoryScroll.getHeight() - edge) {
                categoryScroll.scrollBy(0, step);
                scrolled = true;
            }
            if (scrolled) {
                updateDragTarget();
            }
            dragHandler.postDelayed(this, 16);
        }
    };

    /** The theme this screen was drawn with, so a change can rebuild it. */
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (handleShare()) {
            return;
        }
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

        TextView title = Ui.label(this, Brand.appName(this), 26f, Ui.TEXT, true);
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

        final TextView nsfwBadge = Ui.label(this, R.string.lbl_18, 11f,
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

        ImageView player = icon(R.drawable.ic_offline, Ui.TEXT, "Offline files and media",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(HomeActivity.this,
                                MyFilesActivity.class));
                    }
                });
        pills.addView(player, iconSlot(8));

        ImageView settings = icon(R.drawable.ic_settings, Ui.TEXT, "Settings",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(HomeActivity.this, SettingsActivity.class));
                    }
                });
        pills.addView(settings, iconSlot(8));
        header.addView(pills);

        subtitle = Ui.label(this, R.string.lbl_sym_blank, 12f, Ui.TEXT_DIM, false);
        subtitle.setPadding(0, Ui.dp(this, 4), 0, 0);
        header.addView(subtitle);
        TextView moveHint = Ui.label(this, R.string.lbl_long_press_a_category, 10f,
                Ui.TEXT_DIM, false);
        moveHint.setPadding(0, Ui.dp(this, 3), 0, 0);
        header.addView(moveHint);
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
        contentHost = content;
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
        AppUpdater.maybeShowKeyNotice(this);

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
        openShortcut(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openShortcut(intent);
    }

    /** A launcher long-press shortcut opens its screen straight away. */
    private void openShortcut(Intent intent) {
        if (intent == null) {
            return;
        }
        String shortcut = intent.getStringExtra("shortcut");
        if (shortcut == null) {
            return;
        }
        intent.removeExtra("shortcut");
        if ("downloads".equals(shortcut)) {
            startActivity(new Intent(this, DownloadsActivity.class));
        } else if ("toolbox".equals(shortcut)) {
            startActivity(new Intent(this, OfflineToolboxActivity.class));
        }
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
        finishCategoryDrag(true);
        categorySections.clear();
        categoryCards.clear();
        List<Catalog.Section> sections = HomeOrder.apply(this,
                Catalog.sections(this, Extras.nsfwEnabled(this)));
        categorySections.addAll(sections);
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
            row.addView(categoryTile(sections.get(i), i), weight());
            if (i + 1 < sections.size()) {
                row.addView(categoryTile(sections.get(i + 1), i + 1), weight());
            } else {
                View spacer = new View(this);
                row.addView(spacer, weight());
            }
            grid.addView(row);
        }
    }

    /**
     * A section card that can be picked up. The two collections above it never
     * take this path, so Favourite and History stay where they are.
     */
    private View categoryTile(Catalog.Section section, final int index) {
        final View box = tile(section);
        box.setContentDescription(section.shortName + ", " + section.sites.size()
                + " sites. Long-press to swap.");
        box.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                startCategoryDrag(v, index);
                return true;
            }
        });
        categoryCards.add(box);
        return box;
    }

    private void startCategoryDrag(View card, int index) {
        if (categoryDragActive || !pointerDown || card == null || index < 0
                || index >= categorySections.size() || categorySections.size() < 2) {
            return;
        }
        if (card.getWidth() <= 0 || card.getHeight() <= 0 || contentHost == null) {
            return;
        }
        Bitmap snapshot = Bitmap.createBitmap(card.getWidth(), card.getHeight(),
                Bitmap.Config.ARGB_8888);
        card.draw(new Canvas(snapshot));
        int[] cardAt = new int[2];
        card.getLocationOnScreen(cardAt);
        int[] hostAt = new int[2];
        contentHost.getLocationOnScreen(hostAt);
        dragCard = card;
        dragFromIndex = index;
        dragTargetIndex = index;
        dragGrabX = touchRawX - cardAt[0];
        dragGrabY = touchRawY - cardAt[1];
        ImageView ghost = new ImageView(this);
        ghost.setImageBitmap(snapshot);
        ghost.setScaleType(ImageView.ScaleType.FIT_XY);
        ghost.setAlpha(0.96f);
        ghost.setElevation(Ui.dp(this, 14));
        ghost.setPivotX(card.getWidth() / 2f);
        ghost.setPivotY(card.getHeight() / 2f);
        ghost.setScaleX(1.03f);
        ghost.setScaleY(1.03f);
        ghost.setClickable(false);
        ghost.setFocusable(false);
        ghost.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        contentHost.addView(ghost, new FrameLayout.LayoutParams(
                card.getWidth(), card.getHeight()));
        ghost.setX(cardAt[0] - hostAt[0]);
        ghost.setY(cardAt[1] - hostAt[1]);
        dragGhost = ghost;
        card.setAlpha(0.28f);
        categoryDragActive = true;
        categoryScroll.requestDisallowInterceptTouchEvent(true);
        card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        dragHandler.post(dragAutoScroll);
    }

    private void updateCategoryDrag() {
        if (!categoryDragActive || dragGhost == null || contentHost == null) {
            return;
        }
        int[] hostAt = new int[2];
        contentHost.getLocationOnScreen(hostAt);
        dragGhost.setX(touchRawX - hostAt[0] - dragGrabX);
        dragGhost.setY(touchRawY - hostAt[1] - dragGrabY);
        updateDragTarget();
    }

    /** The card under the finger; ties go to the nearest centre, so gaps work. */
    private void updateDragTarget() {
        if (!categoryDragActive) {
            return;
        }
        int best = dragFromIndex;
        float bestScore = Float.MAX_VALUE;
        for (int i = 0; i < categoryCards.size(); i++) {
            View card = categoryCards.get(i);
            int[] at = new int[2];
            card.getLocationOnScreen(at);
            float dx = touchRawX - (at[0] + card.getWidth() / 2f);
            float dy = touchRawY - (at[1] + card.getHeight() / 2f);
            float score = dx * dx + dy * dy;
            boolean inside = touchRawX >= at[0] && touchRawX <= at[0] + card.getWidth()
                    && touchRawY >= at[1] && touchRawY <= at[1] + card.getHeight();
            if (inside) {
                score = -1f;
            }
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best == dragTargetIndex) {
            return;
        }
        dragTargetIndex = best;
        if (dragTargetCard != null) {
            dragTargetCard.setScaleX(1f);
            dragTargetCard.setScaleY(1f);
            dragTargetCard.setElevation(0f);
            dragTargetCard = null;
        }
        if (best != dragFromIndex && best >= 0 && best < categoryCards.size()) {
            View card = categoryCards.get(best);
            card.setScaleX(1.035f);
            card.setScaleY(1.035f);
            card.setElevation(Ui.dp(this, 8));
            dragTargetCard = card;
        }
    }

    private void finishCategoryDrag(boolean cancel) {
        if (!categoryDragActive) {
            return;
        }
        categoryDragActive = false;
        pointerDown = false;
        dragHandler.removeCallbacks(dragAutoScroll);
        if (categoryScroll != null) {
            categoryScroll.requestDisallowInterceptTouchEvent(false);
        }
        if (dragCard != null) {
            dragCard.setAlpha(1f);
        }
        if (dragTargetCard != null) {
            dragTargetCard.setScaleX(1f);
            dragTargetCard.setScaleY(1f);
            dragTargetCard.setElevation(0f);
        }
        if (dragGhost != null && contentHost != null) {
            contentHost.removeView(dragGhost);
        }
        int from = dragFromIndex;
        int to = dragTargetIndex;
        dragGhost = null;
        dragTargetCard = null;
        dragCard = null;
        dragFromIndex = -1;
        dragTargetIndex = -1;
        if (cancel || from < 0 || to < 0 || from == to
                || from >= categorySections.size() || to >= categorySections.size()) {
            return;
        }
        String movedId = categorySections.get(from).id;
        String targetId = categorySections.get(to).id;
        HomeOrder.swap(this, movedId, targetId);
        final int keepScroll = categoryScroll.getScrollY();
        grid.post(new Runnable() {
            @Override
            public void run() {
                grid.removeAllViews();
                buildCategoryTiles(grid);
                categoryScroll.scrollTo(0, keepScroll);
            }
        });
    }

    /** Every card is this tall, so the grid is a grid and not a ragged column. */
    private static final int CARD_HEIGHT_DP = 100;

    /**
     * One card: the name and its mark on the top row, the count under the name, the
     * few site names at the foot. Drawn once for the sections and once for the two
     * collections, so all thirty-eight boxes are the same box.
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
        boolean tinted = "social".equals(sectionId) || "cloud".equals(sectionId);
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
            // AI and Search carry the palest wash, the same custom surface at half
            // strength, so the pair reads above the catalogue without rivaling the
            // two collections.
            surface = Ui.blend(Ui.SURFACE, markTint, Ui.light ? 0.05f : 0.08f);
            stroke = Ui.withAlpha(markTint, Ui.light ? 0.30f : 0.36f);
            titleInk = Ui.blend(markTint, Ui.TEXT, Ui.light ? 0.24f : 0.18f);
            countInk = titleInk;
        } else if (tinted) {
            // Social and Cloud take a wash of their own: Social pink, Cloud cyan,
            // deeper than the paler pair so the four never read as one stripe.
            surface = Ui.blend(Ui.SURFACE, markTint, Ui.light ? 0.15f : 0.24f);
            stroke = Ui.withAlpha(markTint, Ui.light ? 0.55f : 0.60f);
            titleInk = Ui.blend(markTint, Ui.TEXT, Ui.light ? 0.42f : 0.30f);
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

    /**
     * The card that started a drag may be scrolled away, rebuilt or handed a
     * cancel before it sees the finger lift. The activity sees every event, so
     * the ghost and the drop are finished here instead of on the card alone.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        touchRawX = event.getRawX();
        touchRawY = event.getRawY();
        if (action == MotionEvent.ACTION_DOWN) {
            pointerDown = true;
        }
        boolean handled = super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            pointerDown = false;
        }
        if (categoryDragActive) {
            if (action == MotionEvent.ACTION_MOVE) {
                updateCategoryDrag();
            } else if (action == MotionEvent.ACTION_UP) {
                finishCategoryDrag(false);
            } else if (action == MotionEvent.ACTION_CANCEL) {
                finishCategoryDrag(true);
            }
        }
        return handled;
    }

    @Override
    protected void onPause() {
        finishCategoryDrag(true);
        super.onPause();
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

    /** Opens a link shared from another app straight in the in-app browser. */
    private boolean handleShare() {
        Intent intent = getIntent();
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return false;
        }
        String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (shared == null) {
            return false;
        }
        java.util.regex.Matcher found = java.util.regex.Pattern
                .compile("https://[^\\s]+").matcher(shared);
        if (!found.find()) {
            return false;
        }
        Intent open = new Intent(this, BrowserActivity.class);
        open.putExtra(BrowserActivity.EXTRA_URL, found.group());
        startActivity(open);
        finish();
        return true;
    }
}