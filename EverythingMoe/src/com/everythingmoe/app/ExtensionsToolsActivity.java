package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Stylesheet extensions only. The userscripts have their own window now, so a person
 * looking for one kind of modification is not shown the other.
 */
public class ExtensionsToolsActivity extends Activity {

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
        root.setBackgroundColor(Ui.SURFACE);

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
        titles.addView(Ui.label(this, R.string.lbl_extensions, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_stylesheets_that_reshape_pages, 11f, Ui.TEXT_DIM, false));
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

        LinearLayout card = card("Stylesheet extensions");
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.label(this, R.string.lbl_run_extensions, 14f, Ui.TEXT, false));
        TextView note = Ui.label(this, "The built in cosmetic filters are added to every page "
                + "as one stylesheet, so empty frames and leftover banners go away without "
                + "the page being read twice.", 11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(note);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch toggle = new Switch(this);
        Ui.styleSwitch(toggle);
        toggle.setChecked(Extras.extensionsEnabled(this));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Extras.setExtensionsEnabled(ExtensionsToolsActivity.this, isChecked);
                Extras.bumpVersion(ExtensionsToolsActivity.this);
            }
        });
        row.addView(toggle);
        card.addView(row);
        content.addView(card);

        LinearLayout built = card("Built in");
        built.addView(item("Cosmetic filters", "Ad frames, placeholders and cookie leftovers "
                + "that the block list leaves behind."));
        built.addView(item("Your own selectors",
                "Selectors from the block settings, each turned into a hiding rule: "
                        + Extras.customSelectors(this).split("\n").length + " line(s) so far."));
        built.addView(item("Ad address patterns",
                Blocker.adPathCount() + " link paths and " + Blocker.adQueryCount()
                        + " tracking parameters are recognised by the blocker itself."));
        content.addView(built);

        LinearLayout more = card("Elsewhere");
        TextView where = Ui.label(this, "Ad and tracker blocking now lives under Ads & "
                + "trackers in the tool manager. Userscripts have their own window.", 12f,
                Ui.TEXT_DIM, false);
        more.addView(where);
        TextView open = Ui.label(this, R.string.lbl_your_own_selectors_and, 12f,
                Ui.ACCENT, true);
        open.setPadding(0, Ui.dp(this, 8), 0, 0);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(ExtensionsToolsActivity.this, ExtensionsActivity.class));
            }
        });
        more.addView(open);
        content.addView(more);
    }

    private View item(String title, String detail) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        row.addView(Ui.label(this, title, 13.5f, Ui.TEXT, false));
        TextView more = Ui.label(this, detail, 11f, Ui.TEXT_DIM, false);
        more.setPadding(0, Ui.dp(this, 2), 0, 0);
        row.addView(more);
        return row;
    }

    private LinearLayout card(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 14);
        card.setLayoutParams(lp);
        TextView head = Ui.label(this, title, 10f, Ui.HINT, true);
        head.setLetterSpacing(0.16f);
        head.setPadding(0, 0, 0, Ui.dp(this, 4));
        card.addView(head);
        return card;
    }
}
