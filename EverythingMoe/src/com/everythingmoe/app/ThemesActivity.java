package com.everythingmoe.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The theme manager: every theme shown with its own colours, one tap to use it. */
public class ThemesActivity extends Activity {

    private LinearLayout content;

    /** The theme this screen was drawn with, so picking another one rebuilds it. */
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
        titles.addView(Ui.label(this, R.string.lbl_theme_manager, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_the_colours_of_every, 11f, Ui.TEXT_DIM, false));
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

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
        }
    }

    private void rebuild() {
        content.removeAllViews();
        content.addView(section("Mode"));
        content.addView(modeSwitch());
        content.addView(section("Effect", 20));
        content.addView(effectSwitch());
        content.addView(section("Preview", 20));

        View card = previewCard(Themes.current(this), Themes.currentEffect(this));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = Ui.dp(this, 2);
        content.addView(card, cardLp);

        TextView note = Ui.label(this,
                "The mode and the effect change here and on every other screen as soon as "
                        + "one is picked, and the next launch opens in them.",
                11f, Ui.TEXT_DIM, false);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), 0);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        content.addView(note);
    }

    private TextView section(String text) {
        return section(text, 4);
    }

    private TextView section(String text, int topDp) {
        TextView view = Ui.label(this, text.toUpperCase(), 11f, Ui.TEXT_DIM, true);
        view.setLetterSpacing(0.14f);
        view.setPadding(Ui.dp(this, 4), Ui.dp(this, topDp), Ui.dp(this, 4), Ui.dp(this, 8));
        return view;
    }

    private interface Pick {
        void on(int index);
    }

    /** Dark mode and Light mode, then Normal and the two glass effects, the way the system settings do it. */
    private View modeSwitch() {
        return group(new String[]{Themes.name(Themes.MIDNIGHT), Themes.name(Themes.GLASS)},
                Themes.current(this), new Pick() {
                    @Override
                    public void on(int index) {
                        Themes.select(ThemesActivity.this, index);
                        recreate();
                    }
                });
    }

    private View effectSwitch() {
        String[] labels = new String[Themes.effectCount()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Themes.effectName(i);
        }
        return group(labels, Themes.currentEffect(this), new Pick() {
                    @Override
                    public void on(int index) {
                        Themes.selectEffect(ThemesActivity.this, index);
                        recreate();
                    }
                });
    }

    private View group(String[] labels, final int current, final Pick pick) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 14f));
        group.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            boolean on = i == current;
            TextView segment = Ui.label(this, labels[i], 14f,
                    on ? Ui.ON_ACCENT : Ui.TEXT_DIM, on);
            segment.setGravity(Gravity.CENTER);
            segment.setPadding(Ui.dp(this, 6), Ui.dp(this, 11), Ui.dp(this, 6), Ui.dp(this, 11));
            if (on) {
                segment.setBackground(Ui.solid(this, Ui.ACCENT, 11f));
            }
            segment.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (current == index) {
                        return;
                    }
                    pick.on(index);
                }
            });
            group.addView(segment, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return group;
    }

    /** The mode in use: a strip of its screen, its name and what it is. */
    private View previewCard(int id, int effect) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 2));

        card.addView(preview(id));

        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12));
        block.addView(Ui.label(this, Themes.name(id) + " \u00b7 " + Themes.effectName(effect),
                15f, Ui.TEXT, true));
        TextView sub = Ui.label(this, Themes.subtitle(id), 11f, Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        block.addView(sub);
        TextView about = Ui.label(this, Themes.effectSubtitle(effect), 11f, Ui.TEXT_DIM, false);
        about.setPadding(0, Ui.dp(this, 2), 0, 0);
        block.addView(about);
        card.addView(block);
        return card;
    }

    /** A strip of that theme's screen: its backdrop, one card, its text and its accent. */
    private View preview(int id) {
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.HORIZONTAL);
        screen.setGravity(Gravity.CENTER_VERTICAL);
        screen.setBackground(Ui.rounded(this, Themes.color(id, Themes.SLOT_BG),
                Themes.color(id, Themes.SLOT_STROKE), 12f));
        screen.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.HORIZONTAL);
        inner.setGravity(Gravity.CENTER_VERTICAL);
        inner.setBackground(Ui.rounded(this, Themes.color(id, Themes.SLOT_SURFACE),
                Themes.color(id, Themes.SLOT_STROKE), 10f));
        inner.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.label(this, R.string.lbl_anime, 14f, Themes.color(id, Themes.SLOT_TEXT), true));
        TextView count = Ui.label(this, R.string.lbl_109_sites, 11f,
                Themes.color(id, Themes.SLOT_ACCENT), false);
        count.setPadding(0, Ui.dp(this, 3), 0, 0);
        texts.addView(count);
        inner.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View pill = new View(this);
        pill.setBackground(Ui.circle(Themes.color(id, Themes.SLOT_ACCENT), 9f));
        inner.addView(pill, new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 18)));

        screen.addView(inner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return screen;
    }
}