package com.everythingmoe.app;

import android.app.Activity;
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
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SitesActivity extends Activity {

    static final String EXTRA_SECTION = "section";

    private Catalog.Section section;
    private SiteAdapter adapter;
    private TextView countLabel;
    private TextView emptyLabel;

    /** The theme this screen was drawn with, so a change can rebuild it. */
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setNavigationBarColor(Ui.BG);

        String sectionId = getIntent().getStringExtra(EXTRA_SECTION);
        section = Catalog.byId(this, sectionId == null ? "" : sectionId,
                Extras.nsfwEnabled(this));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));

        TextView back = Ui.label(this, "\u2190", 24f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.label(this, section == null ? "Sites" : section.shortName, 20f,
                section != null && section.nsfw ? Ui.RED : Ui.TEXT, true);
        titles.addView(title);

        countLabel = Ui.label(this, section == null ? "" : section.sites.size() + " sites",
                11f, Ui.ACCENT, false);
        titles.addView(countLabel);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        EditText filter = new EditText(this);
        filter.setHint("Filter " + (section == null ? "sites" : section.shortName.toLowerCase(Locale.US)));
        filter.setHintTextColor(Ui.HINT);
        filter.setTextColor(Ui.TEXT);
        filter.setTextSize(14f);
        filter.setSingleLine(true);
        filter.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        filter.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
        filter.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        LinearLayout.LayoutParams filterLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        filterLp.leftMargin = Ui.dp(this, 20);
        filterLp.rightMargin = Ui.dp(this, 20);
        filterLp.bottomMargin = Ui.dp(this, 8);
        root.addView(filter, filterLp);

        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        GridView grid = new GridView(this);
        grid.setNumColumns(2);
        grid.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 16));
        grid.setClipToPadding(false);
        adapter = new SiteAdapter(this);
        adapter.setItems(section == null
                ? new ArrayList<Catalog.Site>() : section.sites);
        grid.setAdapter(adapter);
        content.addView(grid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyLabel = Ui.centered(this, "Nothing matches that filter", 13f, Ui.TEXT_DIM);
        emptyLabel.setVisibility(View.GONE);
        content.addView(emptyLabel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        setContentView(root);
        SystemBars.install(this, root);

        filter.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // A theme picked in Settings rebuilds this screen on the way back.
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
    }

    private void applyFilter(String query) {
        if (section == null) {
            return;
        }
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.US);
        if (needle.length() == 0) {
            adapter.setItems(section.sites);
            countLabel.setText(section.sites.size() + " sites");
            emptyLabel.setVisibility(View.GONE);
            return;
        }
        List<Catalog.Site> matches = new ArrayList<Catalog.Site>();
        for (Catalog.Site site : section.sites) {
            if (site.name.toLowerCase(Locale.US).contains(needle)
                    || site.domain().toLowerCase(Locale.US).contains(needle)
                    || site.tags.toLowerCase(Locale.US).contains(needle)) {
                matches.add(site);
            }
        }
        adapter.setItems(matches);
        countLabel.setText(matches.size() + " of " + section.sites.size() + " sites");
        emptyLabel.setVisibility(matches.isEmpty() ? View.VISIBLE : View.GONE);
    }
}