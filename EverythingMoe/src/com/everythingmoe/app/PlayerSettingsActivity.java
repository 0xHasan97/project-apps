package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** What the player does by default, kept in one short list instead of scattered menus. */
public class PlayerSettingsActivity extends Activity {

    private LinearLayout body;
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 6));
        TextView back = Ui.label(this, "\u2190", 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);
        bar.addView(Ui.label(this, "Player settings", 19f, Ui.TEXT, true));
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
        fill();
    }

    private void fill() {
        body.removeAllViews();

        heading("Controls");
        choice("Double tap seeks", Extras.seekStep(this) + " seconds",
                new String[]{"5 seconds", "10 seconds", "15 seconds", "20 seconds",
                        "30 seconds"}, new int[]{5, 10, 15, 20, 30},
                new Picked() {
                    @Override
                    public void at(int index, int value) {
                        Extras.setSeekStep(PlayerSettingsActivity.this, value);
                        fill();
                    }
                });
        choice("Default speed", Extras.playbackSpeed(this) + "x",
                new String[]{"0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x"},
                new int[]{0, 0, 0, 0, 0, 0}, new Picked() {
                    @Override
                    public void at(int index, int value) {
                        float[] speeds = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
                        Extras.setPlaybackSpeed(PlayerSettingsActivity.this, speeds[index]);
                        fill();
                    }
                });

        heading("Playback");
        toggle("Resume where I stopped", Extras.resumeEnabled(this),
                new Toggled() {
                    @Override
                    public void at(boolean on) {
                        Extras.setResumeEnabled(PlayerSettingsActivity.this, on);
                    }
                });
        toggle("Keep playing in the background", Extras.backgroundPlayback(this),
                new Toggled() {
                    @Override
                    public void at(boolean on) {
                        Extras.setBackgroundPlayback(PlayerSettingsActivity.this, on);
                    }
                });
        note("Background sound needs notifications allowed on Android 13 and newer.");

        heading("Subtitles");
        choice("Subtitle size", Math.round(Extras.subtitleSize(this)) + "",
                new String[]{"Small", "Normal", "Large", "Very large"},
                new int[]{12, 15, 19, 24}, new Picked() {
                    @Override
                    public void at(int index, int value) {
                        Extras.setSubtitleSize(PlayerSettingsActivity.this, value);
                        fill();
                    }
                });

        heading("Sound and library");
        link("Equalizer", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(PlayerSettingsActivity.this, EqualizerActivity.class));
            }
        });
        link("Video and music library", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(PlayerSettingsActivity.this,
                        MediaLibraryActivity.class));
            }
        });
        link("Browse folders", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(PlayerSettingsActivity.this,
                        MediaFilesActivity.class));
            }
        });

        heading("What this phone can and cannot do");
        note("Videos play with the phone's own decoder, so MP4, MKV, WebM, 3GP and TS "
                + "files work when the phone supports the codecs inside them. Formats such "
                + "as AVI, WMV and FLV usually need codecs phones do not ship; those files "
                + "open with a message instead of a black screen.");
        note("Casting to a television and Android Auto need the Google Cast and car "
                + "libraries, which would add several megabytes and a dependency this "
                + "build does not carry, so neither is offered. Picture in picture, "
                + "lock screen controls and Bluetooth controls use the system features.");
        note("Gapless playback and crossfade are not possible with the phone's decoder "
                + "pipeline, which restarts between files; the engine starts the next "
                + "song immediately after the last one ends instead.");
    }

    private interface Picked {
        void at(int index, int value);
    }

    private interface Toggled {
        void at(boolean on);
    }

    private void heading(String text) {
        TextView view = Ui.label(this, text, 12f, Ui.TEXT_DIM, true);
        view.setPadding(Ui.dp(this, 4), Ui.dp(this, 18), 0, Ui.dp(this, 6));
        body.addView(view);
    }

    private void note(String text) {
        TextView view = Ui.label(this, text, 11f, Ui.HINT, false);
        view.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), 0);
        view.setLineSpacing(Ui.dp(this, 3), 1f);
        body.addView(view);
    }

    private LinearLayout row(String title, String value) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 16), Ui.dp(this, 13));
        card.addView(Ui.label(this, title, 13f, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null) {
            card.addView(Ui.label(this, value, 11f, Ui.ACCENT, true));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        card.setLayoutParams(lp);
        body.addView(card);
        return card;
    }

    private void choice(String title, String value, final String[] names,
                        final int[] values, final Picked picked) {
        LinearLayout card = row(title, value);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(Ui.dialog(PlayerSettingsActivity.this))
                        .setTitle(title)
                        .setItems(names, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                int value = which < values.length ? values[which] : which;
                                picked.at(which, value);
                            }
                        })
                        .show();
            }
        });
    }

    private void toggle(String title, boolean on, final Toggled toggled) {
        LinearLayout card = row(title, null);
        Switch toggle = new Switch(this);
        Ui.styleSwitch(toggle);
        toggle.setChecked(on);
        toggle.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton button, boolean value) {
                toggled.at(value);
            }
        });
        card.addView(toggle);
    }

    private void link(String title, View.OnClickListener listener) {
        LinearLayout card = row(title, "\u203a");
        card.setOnClickListener(listener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
        }
    }
}
