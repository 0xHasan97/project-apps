package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.PresetReverb;
import android.media.audiofx.Virtualizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class VideoSubtitles {

    private final VideoPlayerActivity host;

    VideoSubtitles(VideoPlayerActivity host) {
        this.host = host;
    }

    /** The per-file settings of this video: style, timing and which subtitles were on. */
    void loadSubtitleStyle() {
        if (host.item == null) {
            return;
        }
        host.subtitleOffset = 0;
        host.subtitleLift = 0;
        for (String line : Extras.subtitleMemory(host, host.item.key()).split("\n")) {
            if (line.startsWith("lift:")) {
                try {
                    host.subtitleLift = Math.max(0, Math.min(8, Integer.parseInt(line.substring(5).trim())));
                } catch (NumberFormatException bad) {
                }
                continue;
            }
            if (line.startsWith("timing:")) {
                try {
                    host.subtitleOffset = Math.max(-60000,
                            Math.min(60000, Long.parseLong(line.substring(7).trim())));
                } catch (NumberFormatException bad) {
                }
                continue;
            }
            if (!line.startsWith("style:")) {
                continue;
            }
            String[] parts = line.substring(6).split(",");
            if (parts.length == 3) {
                try {
                    host.subtitleSize = Math.max(0, Math.min(3, Integer.parseInt(parts[0].trim())));
                    host.subtitleColour = Math.max(0, Math.min(6, Integer.parseInt(parts[1].trim())));
                    host.subtitleFont = Math.max(0, Math.min(5, Integer.parseInt(parts[2].trim())));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    /** Reads the stored subtitle choice for this file before the tracks are loaded. */
    void readSubtitleMemory() {
        if (host.item == null) {
            return;
        }
        host.subtitlesOff = false;
        boolean hadFiles = false;
        for (String line : Extras.subtitleMemory(host, host.item.key()).split("\n")) {
            if (line.equals("off")) {
                host.subtitlesOff = true;
            } else if (line.startsWith("file:")) {
                String path = line.substring(5);
                if (host.item.key().equals(Player.subtitleOwner) || !hadFiles) {
                    if (!host.item.key().equals(Player.subtitleOwner)) {
                        Player.subtitleKeys.clear();
                        Player.subtitleOwner = host.item.key();
                    }
                }
                if (!Player.subtitleKeys.contains(path)) {
                    Player.subtitleKeys.add(path);
                }
                hadFiles = true;
            }
        }
        if (host.subtitlesOff) {
            Player.subtitleKeys.clear();
            Player.subtitleOwner = host.item.key();
        }
    }

    /** Writes the subtitle choice for this file so the next open keeps it. */
    void saveSubtitleMemory() {
        if (host.item == null) {
            return;
        }
        StringBuilder out = new StringBuilder();
        out.append("style:").append(host.subtitleSize).append(',').append(host.subtitleColour)
                .append(',').append(host.subtitleFont);
        if (host.subtitleOffset != 0) {
            out.append("\ntiming:").append(host.subtitleOffset);
        }
        if (host.subtitleLift != 0) {
            out.append("\nlift:").append(host.subtitleLift);
        }
        if (host.subtitlesOff) {
            out.append("\noff");
        }
        if (!host.subtitles.isEmpty()) {
            for (File active : host.loadedSubFiles) {
                out.append("\nfile:").append(active.getAbsolutePath());
            }
        } else if (host.player != null && !host.subtitlesOff) {
            String names = host.player.playing(androidx.media3.common.C.TRACK_TYPE_TEXT);
            if (names != null && names.length() > 0) {
                for (String name : names.split(" \\+ ")) {
                    String clean = name.trim();
                    if (clean.startsWith("Subtitle: ")) {
                        clean = clean.substring("Subtitle: ".length());
                    }
                    if (clean.length() > 0) {
                        out.append("\ntrack:").append(clean);
                    }
                }
            }
        }
        Extras.setSubtitleMemory(host, host.item.key(), out.toString());
    }

    /** Re-applies the text tracks chosen last time once the file's tracks are known. */
    void applySavedTracks() {
        if (host.item == null || host.player == null || !host.subtitles.isEmpty() || host.subtitlesOff) {
            return;
        }
        List<String> wanted = new ArrayList<String>();
        for (String line : Extras.subtitleMemory(host, host.item.key()).split("\n")) {
            if (line.startsWith("track:")) {
                wanted.add(line.substring(6));
            }
        }
        if (wanted.isEmpty()) {
            return;
        }
        for (ExoPicture.Choice choice : host.player.textChoices()) {
            String base = choice.name;
            if (base.endsWith("   on")) {
                base = base.substring(0, base.length() - 5);
            }
            if (base.startsWith("Subtitle: ")) {
                base = base.substring("Subtitle: ".length());
            }
            boolean on = wanted.contains(base);
            boolean playing = choice.name.endsWith("   on");
            if (on != playing) {
                host.player.pick(choice, on);
            }
        }
    }

    void loadSubtitles() {
        host.subtitles.clear();
        host.loadedSubFiles.clear();
        readSubtitleMemory();
        if (host.subtitlesOff || host.item == null) {
            return;
        }
        // Files the reader picked for this video all show together.
        if (host.item.key().equals(Player.subtitleOwner)) {
            for (String key : Player.subtitleKeys) {
                addSubtitleFile(new File(key));
            }
        }
        if (host.subtitles.isEmpty() && !hasSavedSubtitleState()) {
            // No picks yet: every subtitle file next to the video that belongs to it is on.
            for (File one : Subtitles.candidates(host.item)) {
                addSubtitleFile(one);
            }
            if (host.subtitles.isEmpty()) {
                addSubtitleFile(Subtitles.sidecar(host.item));
            }
        }
    }

    /** True when this file has a stored subtitle choice (tracks on, or none chosen). */
    boolean hasSavedSubtitleState() {
        if (host.item == null) {
            return false;
        }
        String memory = Extras.subtitleMemory(host, host.item.key());
        return memory.contains("\nfile:") || memory.contains("\ntrack:")
                || memory.contains("\noff") || memory.startsWith("off");
    }

    /** Imports one or more picked subtitle files and turns all readable ones on together. */
    int importSubtitles(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) {
            return 0;
        }
        if (host.item != null && !host.item.key().equals(Player.subtitleOwner)) {
            Player.subtitleKeys.clear();
            Player.subtitleOwner = host.item.key();
        }
        int added = 0;
        for (Uri uri : uris) {
            if (uri == null) {
                continue;
            }
            final File saved = MediaFiles.importSubtitle(host, host.item, uri);
            if (saved == null) {
                continue;
            }
            Subtitles loaded = Subtitles.load(saved);
            if (loaded == null || loaded.cues == null || loaded.cues.isEmpty()) {
                saved.delete();
                continue;
            }
            String path = saved.getAbsolutePath();
            if (!Player.subtitleKeys.contains(path)) {
                Player.subtitleKeys.add(path);
            }
            added++;
        }
        if (added == 0) {
            return 0;
        }
        host.subtitlesOff = false;
        clearEmbeddedCues();
        if (host.player != null) {
            host.player.textOff();
        }
        loadSubtitles();
        renderSubtitles(host.currentPosition());
        saveSubtitleMemory();
        host.refreshTrackBadges();
        return added;
    }

    boolean addSubtitleFile(File file) {
        if (file == null || !file.exists() || file.length() == 0
                || host.loadedSubFiles.contains(file)) {
            return false;
        }
        Subtitles loaded = Subtitles.load(file);
        if (loaded == null || loaded.cues == null || loaded.cues.isEmpty()) {
            return false;
        }
        host.subtitles.add(loaded);
        host.loadedSubFiles.add(file);
        return true;
    }

    TextView makeSubtitleView() {
        TextView view = new TextView(host);
        view.setGravity(Gravity.CENTER);
        view.setShadowLayer(4f, 0f, 2f, Color.BLACK);
        view.setPadding(Ui.dp(host, 18), Ui.dp(host, 6), Ui.dp(host, 18), Ui.dp(host, 6));
        view.setVisibility(View.GONE);
        return view;
    }

    /** Applies the chosen size, colour and font to both subtitle lanes at once. */
    void applySubtitleStyle() {
        float[] sizes = {12f, 15f, 19f, 24f};
        Typeface[] fonts = {Typeface.DEFAULT, Typeface.SANS_SERIF, Typeface.SERIF,
                Typeface.MONOSPACE, Typeface.DEFAULT_BOLD,
                Typeface.create(Typeface.SERIF, Typeface.BOLD)};
        int colour = VideoPlayerActivity.SUBTITLE_COLOURS[Math.max(0, Math.min(VideoPlayerActivity.SUBTITLE_COLOURS.length - 1, host.subtitleColour))];
        Typeface font = fonts[Math.max(0, Math.min(fonts.length - 1, host.subtitleFont))];
        for (TextView view : new TextView[]{host.subtitleView, host.subtitleSecond}) {
            if (view == null) {
                continue;
            }
            view.setTextColor(colour);
            view.setTextSize(sizes[Math.max(0, Math.min(3, host.subtitleSize))]);
            view.setTypeface(font);
            view.setTranslationY(-Ui.dp(host, host.subtitleLift * 18));
        }
    }

    void clearEmbeddedCues() {
        host.embeddedCues[0] = null;
        host.embeddedCues[1] = null;
        host.embeddedBitmaps[0] = null;
        host.embeddedBitmaps[1] = null;
    }

    void setLane(TextView view, String text) {
        if (view == null) {
            return;
        }
        if (text == null || text.length() == 0) {
            view.setText("");
            if (view.getVisibility() != View.GONE) {
                view.setVisibility(View.GONE);
            }
        } else {
            if (!text.equals(view.getText().toString())) {
                view.setText(text);
            }
            if (view.getVisibility() != View.VISIBLE) {
                view.setVisibility(View.VISIBLE);
            }
        }
    }

    /**
     * Draws the active host.subtitles. Up to two lines are shown at once, each in its own
     * lane, so the second subtitle sits above the first instead of covering it. When
     * external files are on they take the lanes; otherwise the file's own embedded
     * tracks (up to two) fill them.
     */
    void renderSubtitles(long at) {
        if (host.subtitleView == null) {
            return;
        }
        String first = null;
        String second = null;
        Bitmap picture = null;
        if (!host.subtitles.isEmpty()) {
            StringBuilder a = new StringBuilder();
            StringBuilder b = new StringBuilder();
            long when = at + host.subtitleOffset;
            for (int i = 0; i < host.subtitles.size(); i++) {
                String line = host.subtitles.get(i).at(when);
                if (line == null || line.length() == 0) {
                    continue;
                }
                StringBuilder target = i == 0 ? a : b;
                if (target.length() > 0) {
                    target.append('\n');
                }
                target.append(line);
            }
            first = a.length() == 0 ? null : a.toString();
            second = b.length() == 0 ? null : b.toString();
        } else {
            first = host.embeddedCues[0];
            second = host.embeddedCues[1];
            picture = host.embeddedBitmaps[0] != null ? host.embeddedBitmaps[0] : host.embeddedBitmaps[1];
        }
        setLane(host.subtitleView, first);
        setLane(host.subtitleSecond, second);
        if (host.subtitleImage != null) {
            if (picture != null) {
                host.subtitleImage.setImageBitmap(picture);
                if (host.subtitleImage.getVisibility() != View.VISIBLE) {
                    host.subtitleImage.setVisibility(View.VISIBLE);
                }
            } else if (host.subtitleImage.getVisibility() != View.GONE) {
                host.subtitleImage.setImageDrawable(null);
                host.subtitleImage.setVisibility(View.GONE);
            }
        }
    }

}