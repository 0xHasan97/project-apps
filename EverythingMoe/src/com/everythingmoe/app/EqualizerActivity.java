package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * The equalizer. Every slider here writes a number into the settings and then hands
 * those settings to the effects on the sound the engine is making, so moving a band
 * changes what is heard in the same moment.
 */
public class EqualizerActivity extends Activity {

    private AudioFx fx;
    private LinearLayout bandRow;
    private LinearLayout presetRow;
    private TextView presetName;
    private TextView hint;
    private Switch power;
    private TextView routeView;
    private android.media.AudioDeviceCallback routeCallback;
    private int paintedTheme;
    private boolean painting;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        fx = AudioFx.load(this);
        build();
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 6));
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
        bar.addView(Ui.label(this, R.string.lbl_equalizer, 19f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView reset = Ui.label(this, R.string.lbl_reset, 12f, Ui.ACCENT, true);
        reset.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fx.reset();
                apply();
                recreate();
                Toast.makeText(EqualizerActivity.this, "Everything back to normal",
                        Toast.LENGTH_SHORT).show();
            }
        });
        bar.addView(reset);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));

        LinearLayout powerCard = new LinearLayout(this);
        powerCard.setOrientation(LinearLayout.HORIZONTAL);
        powerCard.setGravity(Gravity.CENTER_VERTICAL);
        powerCard.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 18f));
        powerCard.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
        LinearLayout powerText = new LinearLayout(this);
        powerText.setOrientation(LinearLayout.VERTICAL);
        powerText.addView(Ui.label(this, R.string.lbl_sound_effects, 15f, Ui.TEXT, true));
        hint = Ui.label(this, R.string.lbl_sym_blank, 11f, Ui.TEXT_DIM, false);
        hint.setPadding(0, Ui.dp(this, 2), Ui.dp(this, 10), 0);
        powerText.addView(hint);
        powerCard.addView(powerText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        power = new Switch(this);
        Ui.styleSwitch(power);
        power.setChecked(fx.enabled);
        power.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton button, boolean on) {
                if (painting) {
                    return;
                }
                fx.enabled = on;
                apply();
            }
        });
        powerCard.addView(power);
        body.addView(powerCard);
        routeView = Ui.label(this, getString(R.string.lbl_output_device, AudioRoute.label(this)), 11f, Ui.ACCENT, false);
        routeView.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), 0, 0);
        body.addView(routeView);
        routeCallback = AudioRoute.watch(this, new Runnable() {
            @Override
            public void run() {
                apply();
                if (routeView != null) {
                    routeView.setText(getString(R.string.lbl_output_device, AudioRoute.label(EqualizerActivity.this)));
                }
            }
        });

        LinearLayout presetHead = new LinearLayout(this);
        presetHead.setOrientation(LinearLayout.HORIZONTAL);
        presetHead.setGravity(Gravity.CENTER_VERTICAL);
        presetHead.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 6));
        presetHead.addView(Ui.label(this, R.string.lbl_preset, 13f, Ui.TEXT, true));
        presetName = Ui.label(this, R.string.lbl_sym_blank, 11f, Ui.ACCENT, true);
        presetName.setPadding(Ui.dp(this, 10), 0, 0, 0);
        presetHead.addView(presetName);
        body.addView(presetHead);

        HorizontalScrollView presetScroll = new HorizontalScrollView(this);
        presetScroll.setHorizontalScrollBarEnabled(false);
        presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetScroll.addView(presetRow);
        body.addView(presetScroll);

        LinearLayout bandCard = new LinearLayout(this);
        bandCard.setOrientation(LinearLayout.VERTICAL);
        bandCard.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 18f));
        bandCard.setPadding(Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 10));
        LinearLayout.LayoutParams bandCardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bandCardLp.topMargin = Ui.dp(this, 14);
        bandCard.setLayoutParams(bandCardLp);
        TextView scale = Ui.label(this, R.string.lbl_12_db, 9f, Ui.HINT, false);
        scale.setGravity(Gravity.CENTER);
        bandCard.addView(scale);
        bandRow = new LinearLayout(this);
        bandRow.setOrientation(LinearLayout.HORIZONTAL);
        bandRow.setGravity(Gravity.CENTER);
        bandRow.setPadding(0, Ui.dp(this, 6), 0, 0);
        bandCard.addView(bandRow);
        TextView floor = Ui.label(this, R.string.lbl_12_db_2, 9f, Ui.HINT, false);
        floor.setGravity(Gravity.CENTER);
        bandCard.addView(floor);
        body.addView(bandCard);

        body.addView(section("Bass boost"));
        body.addView(sliderCard("Strength", 1000, fx.bassBoost, new OnValue() {
            @Override
            public void at(int value) {
                fx.bassBoost = value;
                apply();
            }
        }));

        body.addView(section("Surround"));
        LinearLayout virtualCard = new LinearLayout(this);
        virtualCard.setOrientation(LinearLayout.HORIZONTAL);
        virtualCard.setGravity(Gravity.CENTER_VERTICAL);
        virtualCard.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 18f));
        virtualCard.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        virtualCard.addView(Ui.label(this, R.string.lbl_virtualizer, 13f, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch virtualSwitch = new Switch(this);
        Ui.styleSwitch(virtualSwitch);
        virtualSwitch.setChecked(fx.virtualizer);
        virtualSwitch.setOnCheckedChangeListener(
                new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(android.widget.CompoundButton button,
                                                 boolean on) {
                        fx.virtualizer = on;
                        apply();
                    }
                });
        virtualCard.addView(virtualSwitch);
        body.addView(virtualCard);

        body.addView(section("Balance"));
        body.addView(sliderCard("Left to right", 100, fx.balance, new OnValue() {
            @Override
            public void at(int value) {
                fx.balance = value;
                apply();
            }
        }));

        body.addView(section("Loudness"));
        body.addView(sliderCard("Extra gain", 2000, fx.loudness, new OnValue() {
            @Override
            public void at(int value) {
                fx.loudness = value;
                apply();
            }
        }));

        body.addView(section("Reverb"));
        final String[] rooms = {"Off", "Small room", "Medium room", "Large room",
                "Medium hall", "Large hall", "Plate"};
        LinearLayout reverbCard = new LinearLayout(this);
        reverbCard.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 18f));
        reverbCard.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        reverbCard.setOrientation(LinearLayout.HORIZONTAL);
        reverbCard.setGravity(Gravity.CENTER_VERTICAL);
        reverbCard.addView(Ui.label(this, rooms[Math.max(0, Math.min(6, fx.reverb))],
                13f, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView choose = Ui.label(this, R.string.lbl_change, 11f, Ui.ACCENT, true);
        choose.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        choose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Menus.sheet(EqualizerActivity.this, "Reverb", rooms,
                        Math.max(0, Math.min(6, fx.reverb)), new Menus.Choice() {
                            @Override
                            public void picked(int which) {
                                fx.reverb = which;
                                apply();
                                recreate();
                            }
                        });
            }
        });
        reverbCard.addView(choose);
        body.addView(reverbCard);

        TextView note = Ui.label(this, R.string.lbl_eq_note, 11f, Ui.HINT, false);
        note.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 4), 0);
        note.setLineSpacing(Ui.dp(this, 3), 1f);
        body.addView(note);

        List<String> missing = AudioFx.unavailable();
        if (!missing.isEmpty()) {
            StringBuilder text = new StringBuilder("This phone does not offer: ");
            for (int i = 0; i < missing.size(); i++) {
                if (i > 0) {
                    text.append(", ");
                }
                text.append(missing.get(i));
            }
            text.append(". The saved curve still plays through the app's own three-band shaping.");
            TextView missingView = Ui.label(this, text.toString(), 11f, Ui.RED_DIM, false);
            missingView.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), 0);
            body.addView(missingView);
        }

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
        paint();
    }

    private LinearLayout section(String title) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 6));
        row.addView(Ui.label(this, title, 13f, Ui.TEXT, true));
        return row;
    }

    private interface OnValue {
        void at(int value);
    }

    private LinearLayout sliderCard(String title, int max, int start, final OnValue onValue) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 18f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.label(this, title, 12f, Ui.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView value = Ui.label(this, String.valueOf(start), 11f, Ui.ACCENT, true);
        head.addView(value);
        card.addView(head);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(start);
        bar.setPadding(0, Ui.dp(this, 4), 0, 0);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                value.setText(String.valueOf(progress));
                if (fromUser) {
                    onValue.at(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        card.addView(bar);
        return card;
    }

    /** Writes the settings out and puts them on the sound that is playing now. */
    @Override
    protected void onDestroy() {
        if (routeCallback != null) {
            try {
                android.media.AudioManager manager = (android.media.AudioManager)
                        getSystemService(AUDIO_SERVICE);
                if (manager != null) {
                    manager.unregisterAudioDeviceCallback(routeCallback);
                }
            } catch (Throwable bad) {
            }
        }
        super.onDestroy();
    }

    private void apply() {
        fx.save(this);
        Engine.get(this).refreshEffects();
        if (presetName != null) {
            presetName.setText(fx.preset);
        }
    }

    private void paint() {
        painting = true;
        power.setChecked(fx.enabled);
        painting = false;
        presetName.setText(fx.preset);
        hint.setText(fx.enabled ? "On" : "Off");

        presetRow.removeAllViews();
        for (final String name : AudioFx.PRESETS) {
            TextView chip = Ui.label(this, name, 11f,
                    name.equals(fx.preset) ? Ui.ON_ACCENT : Ui.TEXT, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(Ui.rounded(this,
                    name.equals(fx.preset) ? Ui.ACCENT : Ui.SURFACE,
                    name.equals(fx.preset) ? Ui.ACCENT : Ui.STROKE, 12f));
            chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    fx.usePreset(name);
                    fx.enabled = true;
                    apply();
                    recreate();
                }
            });
            presetRow.addView(chip);
        }

        bandRow.removeAllViews();
        for (int i = 0; i < AudioFx.BAND_HZ.length; i++) {
            bandRow.addView(bandColumn(i));
        }
    }

    private LinearLayout bandColumn(final int index) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView value = Ui.label(this, AudioFx.gainLabel(fx.bands[index]), 9f,
                Ui.ACCENT, true);
        value.setGravity(Gravity.CENTER);
        column.addView(value);

        FrameLayout holder = new FrameLayout(this);
        int height = Ui.dp(this, 168);
        int width = Ui.dp(this, 30);
        holder.setLayoutParams(new LinearLayout.LayoutParams(width, height));
        SeekBar bar = new SeekBar(this);
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(height, Ui.dp(this, 30));
        barLp.gravity = Gravity.CENTER;
        bar.setLayoutParams(barLp);
        bar.setRotation(-90f);
        bar.setMax(240);
        bar.setProgress(Math.round((fx.bands[index] + 12f) * 10f));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                float db = progress / 10f - 12f;
                fx.bands[index] = db;
                fx.touched();
                value.setText(AudioFx.gainLabel(db));
                apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        holder.addView(bar);
        column.addView(holder);

        TextView label = Ui.label(this, AudioFx.bandLabel(AudioFx.BAND_HZ[index]), 9f,
                Ui.TEXT_DIM, false);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, Ui.dp(this, 3), 0, 0);
        column.addView(label);
        return column;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
        }
    }
}
