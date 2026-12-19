package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The music screen: the cover, the clock, the controls that belong to a song, and the
 * words when the album came with them. The sound itself comes from the engine, which is
 * why the equalizer and the speed controls change what is actually heard.
 */
public class MusicPlayerActivity extends Activity implements Engine.Screen {

    private MediaItem item;
    private ImageView art;
    private TextView title;
    private TextView albumView;
    private TextView subtitle;
    private TextView clock;
    private TextView totalView;
    private TextView playButton;
    private TextView shuffleButton;
    private TextView repeatButton;
    private TextView lyricView;
    private SeekBar seekBar;
    private LinearLayout root;
    private ScrollView scroll;

    private Lyrics lyrics;
    private int paintedTheme;
    private boolean dragging;
    private int accent;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            update();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        item = resolve();
        if (item == null) {
            Toast.makeText(this, "That file is no longer here", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        buildUi();
        Engine engine = Engine.get(this);
        engine.attach(this);
        boolean restart = getIntent() != null && getIntent().getBooleanExtra("restart", false);
        final boolean resumed = !restart && item.position >= 3000;
        if (restart) {
            // A track picked from the library or file list starts again from 0:00.
            play(item, 0);
        } else if (Player.current == null || !Player.current.key().equals(item.key())) {
            play(item, item.position);
        } else if (Player.kind == Player.VIDEO) {
            // A film was playing: this song takes over the same engine.
            play(item, item.position);
        }
        lyrics = Lyrics.load(item);
        drawLyrics();
        handler.post(tick);
        if (resumed) {
            promptContinue(item.position);
        }
    }

    /** Offers to pick up where the song stopped, or to start again from the top. */
    private void promptContinue(final long at) {
        final String clock = MediaFile.clock(at);
        Pop.of(this)
                .heading("Continue listening?")
                .body(item.title + " stopped at " + clock
                        + ". Continue from there, or start over from the beginning.")
                .action("Continue from " + clock, Ui.ACCENT, null)
                .action("Start over", Ui.TEXT_DIM, new Runnable() {
                    @Override
                    public void run() {
                        play(item, 0);
                    }
                })
                .show();
    }

    private MediaItem resolve() {
        Intent intent = getIntent();
        String key = intent == null ? null : intent.getStringExtra("key");
        String uri = intent == null ? null : intent.getStringExtra("uri");
        if (uri != null && uri.length() > 0) {
            return MediaItem.fromUri(this, Uri.parse(uri));
        }
        if (Player.current != null && (key == null || Player.current.key().equals(key))) {
            return Player.current;
        }
        return MediaItem.find(this, key);
    }

    private void play(MediaItem target, long at) {
        Player.kind = Player.MUSIC;
        Engine.get(this).play(target, Math.max(0, at), false);
        Player.playing = true;
    }

    // --------------------------------------------------------------------- ui

    private void buildUi() {
        accent = Ui.paletteColor(item.title);
        FrameLayout shell = new FrameLayout(this);
        shell.setBackground(Ui.background(this));
        EqualizerView backdrop = new EqualizerView(this, true);
        shell.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.TRANSPARENT);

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
        titles.addView(Ui.label(this, R.string.lbl_now_playing, 18f, Ui.TEXT, true));
        subtitle = Ui.label(this, item.artist.length() > 0 ? item.artist : Brand.appName(this),
                11f, Ui.TEXT_DIM, false);
        titles.addView(subtitle);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView more = Ui.label(this, R.string.lbl_sym_22ee, 20f, Ui.TEXT_DIM, false);
        more.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        more.setContentDescription("Song options");
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                moreMenu();
            }
        });
        bar.addView(more);
        root.addView(bar);

        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 22), Ui.dp(this, 6), Ui.dp(this, 22), Ui.dp(this, 24));

        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 22f));
        EqualizerView meter = new EqualizerView(this, false);
        hero.addView(meter, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        body.addView(hero, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 290)));

        LinearLayout trackRow = new LinearLayout(this);
        trackRow.setOrientation(LinearLayout.HORIZONTAL);
        trackRow.setGravity(Gravity.CENTER_VERTICAL);
        trackRow.setPadding(0, Ui.dp(this, 16), 0, 0);
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImageBitmap(Marks.cover(item.title, 180));
        art.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
        art.setClipToOutline(true);
        LinearLayout.LayoutParams artLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 56), Ui.dp(this, 56));
        artLp.rightMargin = Ui.dp(this, 12);
        trackRow.addView(art, artLp);
        LinearLayout trackText = new LinearLayout(this);
        trackText.setOrientation(LinearLayout.VERTICAL);
        title = Ui.label(this, item.title, 19f, Ui.TEXT, true);
        title.setMaxLines(2);
        trackText.addView(title);
        albumView = Ui.label(this,
                item.album.length() > 0 ? item.album : item.folderName(),
                12f, Ui.TEXT_DIM, false);
        albumView.setPadding(0, Ui.dp(this, 3), 0, 0);
        trackText.addView(albumView);
        trackRow.addView(trackText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(trackRow);

        seekBar = new SeekBar(this);
        seekBar.setMax(1000);
        seekBar.setPadding(0, Ui.dp(this, 14), 0, 0);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    long total = duration();
                    clock.setText(MediaFile.clock(total * progress / 1000));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                seekTo(duration() * bar.getProgress() / 1000);
            }
        });
        body.addView(seekBar);

        LinearLayout times = new LinearLayout(this);
        times.setOrientation(LinearLayout.HORIZONTAL);
        clock = Ui.label(this, R.string.lbl_0_00, 11f, Ui.TEXT_DIM, false);
        times.addView(clock, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        totalView = Ui.label(this, MediaFile.clock(item.duration), 11f, Ui.TEXT_DIM, false);
        times.addView(totalView);
        body.addView(times);

        LinearLayout transport = new LinearLayout(this);
        transport.setGravity(Gravity.CENTER);
        transport.setOrientation(LinearLayout.HORIZONTAL);
        transport.setPadding(0, Ui.dp(this, 10), 0, 0);
        shuffleButton = control("\u21c4", "Shuffle", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Player.shuffle = !Player.shuffle;
                if (Player.shuffle && !Player.queue.isEmpty()) {
                    List<MediaItem> shuffled = Player.shuffled(Player.queue, Player.current);
                    int at = Player.current == null ? 0 : shuffled.indexOf(Player.current);
                    Player.setQueue(shuffled, Math.max(0, at));
                }
                paintModes();
            }
        });
        transport.addView(shuffleButton);
        transport.addView(control("\u23ee", "Previous song", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                step(false);
            }
        }));
        playButton = control("\u25b6", "Play or pause", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Engine engine = Engine.get(MusicPlayerActivity.this);
                if (engine.isPlaying()) {
                    engine.pauseForUser();
                } else {
                    engine.resume();
                }
                Player.playing = engine.isPlaying();
                update();
            }
        });
        playButton.setTextSize(24f);
        transport.addView(playButton);
        transport.addView(control("\u23ed", "Next song", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                step(true);
            }
        }));
        repeatButton = control("\u21bb", "Repeat", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Player.repeat = (Player.repeat + 1) % 3;
                paintModes();
                Toast.makeText(MusicPlayerActivity.this, Player.repeatLabel(),
                        Toast.LENGTH_SHORT).show();
            }
        });
        transport.addView(repeatButton);
        body.addView(transport);

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER);
        tools.setPadding(0, Ui.dp(this, 14), 0, 0);
        tools.addView(pill("Equalizer", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MusicPlayerActivity.this, EqualizerActivity.class));
            }
        }));
        tools.addView(pill("Speed " + Player.speed + "x", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                speedMenu();
            }
        }));
        tools.addView(pill("Sleep", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sleepMenu();
            }
        }));
        body.addView(tools);

        lyricView = Ui.label(this, R.string.lbl_sym_blank, 13f, Ui.TEXT_DIM, false);
        lyricView.setGravity(Gravity.CENTER);
        lyricView.setPadding(Ui.dp(this, 4), Ui.dp(this, 20), Ui.dp(this, 4), Ui.dp(this, 4));
        lyricView.setLineSpacing(Ui.dp(this, 4), 1f);
        body.addView(lyricView);

        scroll.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        shell.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(shell);
        SystemBars.install(this, root);
        paintModes();
        update();
    }

    private TextView control(String text, String description, View.OnClickListener listener) {
        TextView view = Ui.label(this, text, 18f, Ui.TEXT, false);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(description);
        view.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        view.setOnClickListener(listener);
        return view;
    }

    private TextView pill(String text, View.OnClickListener listener) {
        TextView view = Ui.label(this, text, 11f, Ui.TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
        view.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
        view.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 8);
        view.setLayoutParams(lp);
        return view;
    }

    private void paintModes() {
        shuffleButton.setTextColor(Player.shuffle ? Ui.ACCENT : Ui.TEXT_DIM);
        shuffleButton.setContentDescription(Player.shuffle ? "Shuffle on" : "Shuffle off");
        repeatButton.setTextColor(Player.repeat == Player.REPEAT_OFF ? Ui.TEXT_DIM : Ui.ACCENT);
        repeatButton.setText(Player.repeat == Player.REPEAT_ONE ? "\u21bb1" : "\u21bb");
        playButton.setText(Player.playing ? "\u275a\u275a" : "\u25b6");
    }

    private long duration() {
        long at = Engine.get(this).duration();
        return at > 0 ? at : item.duration;
    }

    private void seekTo(long millis) {
        Engine.get(this).seekTo(millis);
        clock.setText(MediaFile.clock(millis));
    }

    private void step(boolean forward) {
        MediaItem target = forward ? Player.next() : Player.previous();
        if (target == null) {
            if (!forward) {
                seekTo(0);
            }
            return;
        }
        int at = Player.queue.indexOf(target);
        if (at >= 0) {
            Player.queueIndex = at;
        }
        item = target;
        title.setText(item.title);
        subtitle.setText(item.artist.length() > 0 ? item.artist
                : (item.album.length() > 0 ? item.album : Brand.appName(this)));
        art.setImageBitmap(Marks.cover(item.title, 180));
        if (albumView != null) {
            albumView.setText(item.album.length() > 0 ? item.album : item.folderName());
        }
        lyrics = Lyrics.load(item);
        drawLyrics();
        play(item, 0);
        update();
    }

    private void update() {
        if (seekBar == null) {
            return;
        }
        Engine engine = Engine.get(this);
        long at = engine.position();
        long total = duration();
        if (!dragging && total > 0) {
            seekBar.setProgress((int) Math.min(1000, at * 1000 / total));
        }
        clock.setText(MediaFile.clock(at));
        totalView.setText(MediaFile.clock(total));
        playButton.setText(engine.isPlaying() ? "\u275a\u275a" : "\u25b6");
        if (lyrics != null) {
            String line = lyrics.at(at);
            if (line != null && !line.equals(lyricView.getText().toString())) {
                lyricView.setText(line);
                lyricView.setTextColor(Ui.TEXT);
            }
        }
    }

    private void drawLyrics() {
        if (lyricView == null) {
            return;
        }
        if (lyrics == null || lyrics.lines.isEmpty()) {
            lyricView.setText("No words for this one");
            lyricView.setTextColor(Ui.HINT);
        } else {
            lyricView.setText("");
        }
    }

    // ------------------------------------------------------------------ menus

    private void moreMenu() {
        final List<String> options = new ArrayList<String>();
        options.add(MediaItem.favourite(this, item) ? "Remove from favourites"
                : "Add to favourites");
        options.add("Play next");
        options.add("Add to queue");
        options.add("Add to playlist");
        options.add("Song details");
        options.add("Share");
        if (MediaFile.isVideo(item.name)) {
            options.add("Watch the video");
        }
        Menus.sheet(this, item.title, options.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        String choice = options.get(which);
                        if (choice.startsWith("Add to fav") || choice.startsWith("Remove")) {
                            MediaItem.setFavourite(MusicPlayerActivity.this, item,
                                    !MediaItem.favourite(MusicPlayerActivity.this, item));
                            Toast.makeText(MusicPlayerActivity.this,
                                    MediaItem.favourite(MusicPlayerActivity.this, item)
                                            ? "Kept in favourites" : "Removed from favourites",
                                    Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("Play next")) {
                            Player.queue.add(Math.min(Player.queueIndex + 1, Player.queue.size()),
                                    item);
                            Toast.makeText(MusicPlayerActivity.this, "Next in line",
                                    Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("Add to queue")) {
                            Player.queue.add(item);
                            Toast.makeText(MusicPlayerActivity.this, "Added to the queue",
                                    Toast.LENGTH_SHORT).show();
                        } else if (choice.equals("Add to playlist")) {
                            addToPlaylist();
                        } else if (choice.equals("Song details")) {
                            Menus.message(MusicPlayerActivity.this, "Details",
                                    MediaFiles.describe(item));
                        } else if (choice.equals("Share")) {
                            MediaFiles.share(MusicPlayerActivity.this, item);
                        } else if (choice.equals("Watch the video")) {
                            Intent intent = new Intent(MusicPlayerActivity.this,
                                    VideoPlayerActivity.class);
                            intent.putExtra("key", item.key());
                            startActivity(intent);
                        }
                    }
                });
    }

    private void addToPlaylist() {
        final List<MediaItem.Playlist> lists = MediaItem.playlists(this);
        List<String> names = new ArrayList<String>();
        names.add("New playlist");
        for (MediaItem.Playlist list : lists) {
            names.add(list.name);
        }
        Menus.sheet(this, "Add to playlist", names.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        if (which == 0) {
                            MediaItem.addToPlaylist(MusicPlayerActivity.this, item.title, item);
                            Toast.makeText(MusicPlayerActivity.this, "Playlist created",
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            MediaItem.addToPlaylist(MusicPlayerActivity.this,
                                    lists.get(which - 1).name, item);
                            Toast.makeText(MusicPlayerActivity.this, "Added",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    private void speedMenu() {
        final float[] speeds = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        String[] names = new String[speeds.length];
        for (int i = 0; i < speeds.length; i++) {
            names[i] = speeds[i] + "x";
        }
        int current = 2;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - Player.speed) < 0.01f) {
                current = i;
            }
        }
        Menus.sheet(this, "Playback speed", names, current, new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        Player.speed = speeds[which];
                        Extras.setPlaybackSpeed(MusicPlayerActivity.this, speeds[which]);
                        Engine.get(MusicPlayerActivity.this).setSpeed(speeds[which]);
                        Toast.makeText(MusicPlayerActivity.this,
                                "Speed " + speeds[which] + "x", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void sleepMenu() {
        final String[] options = {"Off", "10 minutes", "20 minutes", "30 minutes",
                "45 minutes", "60 minutes", "90 minutes"};
        final long[] minutes = {0, 10, 20, 30, 45, 60, 90};
        Menus.sheet(this, "Sleep timer", options, 0, new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        if (minutes[which] == 0) {
                            SleepTimer.cancel();
                            Toast.makeText(MusicPlayerActivity.this, "Sleep timer off",
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            SleepTimer.start(minutes[which]);
                            SleepTimer.setListener(new SleepTimer.Listener() {
                                @Override
                                public void onSleepTimer() {
                                    Player.playing = false;
                                    update();
                                }
                            });
                            Toast.makeText(MusicPlayerActivity.this, SleepTimer.label(),
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    // -------------------------------------------------------------- lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        handler.removeCallbacks(tick);
        handler.post(tick);
        update();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        if (Player.current != null) {
            MediaItem.saveProgress(this, Player.current, Engine.get(this).position(), duration());
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        Engine.get(this).detach(this);
        super.onDestroy();
    }

    @Override
    public void onAudioFinished() {
        update();
    }

    @Override
    public void onAudioError(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onAudioProgress(long position, long total) {
        if (!dragging && total > 0 && seekBar != null) {
            seekBar.setProgress((int) Math.min(1000, position * 1000 / total));
            clock.setText(MediaFile.clock(position));
        }
    }

    // ------------------------------------------------------------------ lyrics

    /** A .lrc file next to the song, or its unsynchronised words, read the same way. */
    static final class Lyrics {

        static final class Line {
            long at;
            String text;
        }

        final List<Line> lines = new ArrayList<Line>();

        static Lyrics load(MediaItem item) {
            if (item == null || item.path == null) {
                return null;
            }
            File song = new File(item.path);
            File folder = song.getParentFile();
            if (folder == null) {
                return null;
            }
            String base = song.getName();
            int dot = base.lastIndexOf('.');
            if (dot > 0) {
                base = base.substring(0, dot);
            }
            for (String ext : new String[]{".lrc", ".LRC", ".txt"}) {
                File candidate = new File(folder, base + ext);
                if (candidate.exists() && candidate.length() > 0) {
                    return read(candidate);
                }
            }
            return null;
        }

        private static Lyrics read(File file) {
            Lyrics out = new Lyrics();
            try {
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(new FileInputStream(file), "UTF-8"));
                String line;
                while ((line = reader.readLine()) != null) {
                    String text = line.trim();
                    if (text.length() == 0) {
                        continue;
                    }
                    if (text.startsWith("[") && text.indexOf(']') > 1) {
                        String stamp = text.substring(1, text.indexOf(']'));
                        String body = text.substring(text.indexOf(']') + 1).trim();
                        long at = Subtitles.time(stamp.replace(':', ':'));
                        if (at > 0 || stamp.matches("[0-9]{1,2}:[0-9]{2}.*")) {
                            Line one = new Line();
                            one.at = at;
                            one.text = body;
                            if (body.length() > 0) {
                                out.lines.add(one);
                            }
                        }
                    } else {
                        Line one = new Line();
                        one.at = 0;
                        one.text = text;
                        out.lines.add(one);
                    }
                }
                reader.close();
            } catch (Throwable ignored) {
            }
            return out.lines.isEmpty() ? null : out;
        }

        String at(long position) {
            String found = null;
            for (Line line : lines) {
                if (line.at <= position) {
                    found = line.text;
                } else {
                    break;
                }
            }
            return found;
        }
    }
}
