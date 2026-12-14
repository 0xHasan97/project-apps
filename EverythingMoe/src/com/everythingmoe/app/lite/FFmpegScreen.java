package com.everythingmoe.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Lite: the player is Media3, whose containers are Java code and whose codecs are the
 * phone's own. Nothing native rides in this package, so there is nothing to download and
 * nothing to load. This window says where the formats the phone cannot decode do play,
 * rather than showing an empty page.
 */
public class FFmpegScreen extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);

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
        titles.addView(Ui.label(this, "FFmpeg", 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "Not part of this build", 11f, Ui.TEXT_DIM, false));
        bar.addView(titles);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));

        LinearLayout state = card(content, "What this build plays");
        row(state, "Player", "Media3, inside the app");
        row(state, "Files", "MP4, MKV, WEBM, AVI, MOV and FLV play as video, because Media3 reads their containers itself");
        row(state, "Sound", "whatever this phone decodes: AAC, MP3, Opus, Vorbis, FLAC and the phone's own codecs");
        note(state, "Nothing is downloaded, and there is no pack to install. This build carries no native code, which is why it stays near 4 MB.");

        LinearLayout gap = card(content, "What stays silent");
        row(gap, "Dolby (E-AC-3, AC-3)", "this phone has no decoder for it, and none rides in this build");
        row(gap, "DTS, TrueHD", "same: the track plays only if the phone already decodes it");
        note(gap, "When a film's sound is one of these, the player names the format in the Sound menu. The picture still plays; only that track is silent.");

        LinearLayout where = card(content, "Where those tracks do play");
        row(where, "EverythingMoe Lite", "the full build, a separate install from this one, carries FFmpeg (10 libraries, "
                + Packed.VERSION + ") so these tracks decode here too");
        if (Packed.isArm64()) {
            row(where, "This phone", "arm64-v8a, which is the build the full version carries");
        } else {
            row(where, "This phone", "not arm64-v8a, so the full build cannot run its libraries here");
        }
        content.addView(button(where, "Open the releases page", "https://github.com/0xHasan97/project-apps/releases/latest"));

        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
    }

    private LinearLayout card(LinearLayout content, String title) {
        TextView heading = Ui.label(this, title, 12f, Ui.TEXT_DIM, true);
        heading.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 6));
        content.addView(heading);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        content.addView(card);
        return card;
    }

    private void row(LinearLayout card, String name, String detail) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.VERTICAL);
        line.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
        TextView title = Ui.label(this, name, 14f, Ui.TEXT, false);
        line.addView(title);
        TextView more = Ui.label(this, detail, 11.5f, Ui.TEXT_DIM, false);
        more.setPadding(0, Ui.dp(this, 2), 0, 0);
        more.setLineSpacing(0f, 1.15f);
        line.addView(more);
        card.addView(line);
    }

    private void note(LinearLayout card, String text) {
        View line = new View(this);
        line.setBackgroundColor(Ui.STROKE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 0.6f)));
        lp.topMargin = Ui.dp(this, 8);
        card.addView(line, lp);
        TextView more = Ui.label(this, text, 11.5f, Ui.TEXT_DIM, false);
        more.setPadding(0, Ui.dp(this, 8), 0, 0);
        more.setLineSpacing(0f, 1.15f);
        card.addView(more);
    }

    private View button(LinearLayout card, String text, final String url) {
        TextView open = Ui.label(this, text, 13f, Ui.ACCENT, true);
        open.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 4));
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (ActivityNotFoundException missing) {
                    android.widget.Toast.makeText(FFmpegScreen.this,
                            "No browser found to open that page",
                            android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        });
        card.addView(open);
        return open;
    }
}
