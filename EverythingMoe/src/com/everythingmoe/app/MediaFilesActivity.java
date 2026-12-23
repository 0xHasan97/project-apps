package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * The folder doors the reader allowed with Android's system folder picker. Each granted
 * folder opens in the chosen-folder screen, which lists and plays every file through
 * the same grant. No broad storage permission is used.
 */
public class MediaFilesActivity extends Activity {

    private LinearLayout content;
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        draw();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, R.string.lbl_files, 20f, Ui.TEXT, true));
        pathLabel(titles, getString(R.string.lbl_fb_choose_button), 20f);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pick = Ui.label(this, R.string.lbl_folder, 11f, Ui.ACCENT, true);
        pick.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        pick.setContentDescription("Choose another folder");
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AllFiles.ask(MediaFilesActivity.this);
            }
        });
        bar.addView(pick);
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
    }

    private void pathLabel(LinearLayout titles, String text, float size) {
        TextView sub = Ui.label(this, text, 11f, Ui.TEXT_DIM, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.START);
        titles.addView(sub);
    }

    private void draw() {
        if (content == null) {
            return;
        }
        content.removeAllViews();
        List<Uri> trees = AllFiles.trees(this);
        if (trees.isEmpty()) {
            accessCard(getString(R.string.lbl_fb_choose_title),
                    getString(R.string.lbl_fb_choose_body));
            return;
        }
        for (final Uri tree : trees) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
            row.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 8);
            ImageView icon = new ImageView(this);
            icon.setImageResource(R.drawable.ic_folder);
            icon.setColorFilter(Ui.ACCENT);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                    Ui.dp(this, 22), Ui.dp(this, 22));
            ip.rightMargin = Ui.dp(this, 12);
            row.addView(icon, ip);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(Ui.label(this, AllFiles.treeName(this, tree), 13f, Ui.TEXT, false));
            TextView sub = Ui.label(this,
                    getString(R.string.lbl_fb_allowed_line, AllFiles.rootId(tree)),
                    11f, Ui.TEXT_DIM, false);
            sub.setPadding(0, Ui.dp(this, 2), 0, 0);
            texts.addView(sub);
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    open(tree);
                }
            });
            content.addView(row, lp);
        }
        TextView add = Ui.label(this, R.string.lbl_fb_choose_button, 12f, Ui.ACCENT, true);
        add.setGravity(Gravity.CENTER);
        add.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AllFiles.ask(MediaFilesActivity.this);
            }
        });
        content.addView(add);
    }

    private void accessCard(String title, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16),
                Ui.dp(this, 16));
        card.addView(Ui.label(this, title, 15f, Ui.TEXT, true));
        TextView note = Ui.label(this, body, 11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        card.addView(note);
        TextView allow = Ui.label(this, R.string.lbl_fb_choose_button, 12f, Ui.ON_ACCENT, true);
        allow.setGravity(Gravity.CENTER);
        allow.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 10f));
        allow.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        allow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AllFiles.ask(MediaFilesActivity.this);
            }
        });
        card.addView(allow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void open(Uri tree) {
        startActivity(new Intent(this, TreeFolderActivity.class).putExtra("tree",
                tree.toString()));
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != AllFiles.REQ_TREE) {
            return;
        }
        Uri tree = AllFiles.take(this, request, result, data);
        if (tree == null) {
            return;
        }
        draw();
        open(tree);
    }
}
