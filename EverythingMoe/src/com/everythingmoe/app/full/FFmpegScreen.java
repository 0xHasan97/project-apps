package com.everythingmoe.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Full build only: what the app itself can decode. The libraries are entries of the
 * installed package, so this screen reports what is actually inside this APK rather
 * than promising a download.
 */
public class FFmpegScreen extends Activity {

    /** What each library of FFmpegKit full does, in one line. */
    private static final String[][] LIBS = {
            {"libavcodec.so", "decoders and encoders: Dolby, DTS, TrueHD, Vorbis, Opus and the rest"},
            {"libavformat.so", "containers: MKV, WEBM, AVI, MOV, FLV and the rest"},
            {"libavfilter.so", "filters: scaling, cropping, overlays, audio chains"},
            {"libswresample.so", "sample rate and channel conversion"},
            {"libswscale.so", "pixel format conversion and scaling"},
            {"libavdevice.so", "capture and output devices"},
            {"libavutil.so", "shared helpers of the libraries above"},
            {"libffmpegkit.so", "the bridge that runs a command and reports back"},
            {"libffmpegkit_abidetect.so", "tells FFmpeg which architecture this phone is"},
            {"libc++_shared.so", "the C++ runtime the libraries are built against"}};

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
        titles.addView(Ui.label(this, R.string.lbl_ffmpeg, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_this_build_carries_its, 11f, Ui.TEXT_DIM, false));
        bar.addView(titles);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));

        String here = Packed.isArm64() ? "this phone is arm64-v8a" : "this phone is not arm64-v8a";
        int found = 0;
        for (String[] lib : LIBS) {
            if (Packed.shipped(this, lib[0])) {
                found++;
            }
        }

        LinearLayout state = card(content, "Where it lives");
        row(state, "Installed package", getPackageName());
        row(state, "Libraries inside the package", found + " of " + LIBS.length);
        row(state, "Architecture", here);
        row(state, "Native folder", Packed.nativeFolder(this).getAbsolutePath());
        if (found > 0) {
            row(state, "Loaded", Packed.loaded() ? "yes, into this app" : "not loaded yet; the first film that needs it loads it");
        }
        note(state, found == 0
                ? "No library was found inside this package. Something went wrong with this install; read the libraries below to see what is missing."
                : "These arrived inside the installed app, which is the only place Android 11 and newer let native code run from. Nothing is downloaded, and nothing is unpacked into the app's data folder.");

        LinearLayout list = card(content, "The libraries");
        for (String[] lib : LIBS) {
            boolean there = Packed.shipped(this, lib[0]);
            row(list, (there ? "" : "missing  ") + lib[0], lib[1]);
        }
        note(list, "Ten libraries, about 31 MB: that is why this build is large. Lite carries none of them and stays near 4 MB.");

        LinearLayout api = card(content, "Driving FFmpeg from code");
        TextView code = Ui.label(this,
                "FFmpegKit.execute(\"-i in.mkv -vn -c:a aac out.m4a\");\n"
                        + "FFprobeKit.getMediaInformation(\"in.mkv\");", 12f, Ui.TEXT, false);
        code.setTypeface(android.graphics.Typeface.MONOSPACE);
        code.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 8));
        api.addView(code);
        note(api, "The plain Java API (FFmpegKit, FFprobeKit, FFmpegSession) is part of this build, so a command can be run without loading a single library by hand. Every command reports its log, its return code and the statistics of the run.");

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
        title.setTextIsSelectable(true);
        line.addView(title);
        TextView more = Ui.label(this, detail, 11.5f, Ui.TEXT_DIM, false);
        more.setPadding(0, Ui.dp(this, 2), 0, 0);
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
}
