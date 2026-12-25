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

/**
 * The video player: the picture itself with Media3 under it, and everything around it
 * built from the app's own pieces. Gestures on the picture handle brightness, volume and
 * seeking; the bar above and below carries the rest.
 */
public class VideoPlayerActivity extends Activity implements ExoPicture.Listener,
        Engine.Screen {

    static final int PICK_SUBTITLE = 7301;
    static final int PICK_SOUND = 7302;
    private static final long HIDE_AFTER = 3800;

    private VideoGestures gestures;
    private VideoMenus menus;
    private VideoSubtitles subs;
    ExoPicture player;
    SurfaceView surface;
    private FrameLayout stage;
    FrameLayout root;
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private LinearLayout chrome;
    private LinearLayout toolsRow;
    private LinearLayout controlsRow;
    private android.widget.HorizontalScrollView toolsScroll;
    private final List<Tool> tools = new ArrayList<Tool>();
    final List<Integer> hiddenTools = new ArrayList<Integer>();
    TextView titleView;
    private TextView clock;
    private TextView totalView;
    TextView decoderBadge;
    private TextView trackBadge;
    private TextView textBadge;
    private PlayerIcons.IconView playIcon;
    private PlayerIcons.IconView fitIcon;
    private PlayerIcons.IconView fullIcon;
    private View nightOverlay;
    private LinearLayout unlockChip;
    private int nightLevel;
    private boolean muted;
    long markA = -1;
    long markB = -1;
    private boolean backgroundPlay;
    PlayerPill pill;
    private SystemBars bars;
    /** Set once the software decoder has been tried for this file, so a failure cannot loop. */
    private boolean triedSoftware;
    /** A sound file chosen by the user or decoded by FFmpeg, heard with this picture. */
    androidx.media3.common.MediaItem outsideSound;
    /** True while the film's own sound is muted and the sound file is the one being heard. */
    boolean filmSoundOff;
    /** True while FFmpeg is decoding a sound track the phone cannot play. */
    private boolean soundDecoding;
    /** Bumped whenever a decode is started or abandoned, so a late answer is ignored. */
    private int soundDecodeToken;
    /** The audio track ordinal decoded or being decoded for this film; -1 for none. */
    private int soundDecodeOrdinal = -1;
    /** Temp file holding the sound FFmpeg decoded for this film, and whether it is in use. */
    private java.io.File decodedSoundFile;
    boolean decodedOutside;
    TextView subtitleView;
    TextView subtitleSecond;
    private LinearLayout subtitleBox;
    private TextView hintView;
    private SeekBar seekBar;
    View scrim;

    MediaItem item;
    private boolean prepared;
    private boolean surfaceReady;
    private boolean scrubbing;
    boolean locked;
    boolean controlsVisible = true;
    private boolean resumedOnce;
    private long startAt;
    private long pendingSeek = -1;
    private int videoWidth;
    private int videoHeight;
    int zoomMode = ZOOM_FIT;
    float pinch = 1f;
    private float savedBrightness = -1f;
    private int savedVolume = -1;

    /** Every subtitle file that is on together; their lines are drawn as one block. */
    final List<Subtitles> subtitles = new ArrayList<Subtitles>();
    final List<File> loadedSubFiles = new ArrayList<File>();
    boolean subtitlesOff;
    ImageView subtitleImage;
    long subtitleOffset;
    /** Steps the subtitles sit above their normal place; 0 is the normal spot. */
    int subtitleLift;
    /** 0 small, 1 normal, 2 large, 3 very large; kept so the panel shows the current one. */
    int subtitleSize = 1;
    /** Colour and font chosen by the reader for subtitle text. */
    int subtitleColour = 0;
    int subtitleFont = 0;
    /** Lines and pictures handed over by the two text renderers inside the file. */
    final String[] embeddedCues = new String[2];
    final Bitmap[] embeddedBitmaps = new Bitmap[2];

    static final int[] SUBTITLE_COLOURS = {0xFFFFFFFF, 0xFFFFEB3B, 0xFF00E5FF,
            0xFF69F0AE, 0xFFFFB74D, 0xFFFF80AB, 0xFFFF5252};
    static final String[] SUBTITLE_COLOUR_NAMES = {"White", "Yellow", "Cyan", "Green",
            "Orange", "Pink", "Red"};
    static final String[] SUBTITLE_FONT_NAMES = {"Default", "Sans serif", "Serif",
            "Monospace", "Bold", "Bold serif"};

    private Equalizer equalizer;
    private BassBoost bassBoost;
    private Virtualizer virtualizer;
    private PresetReverb reverb;
    private LoudnessEnhancer loudness;
    private int audioSession;

    final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateClock();
            handler.postDelayed(this, 400);
        }
    };
    final Runnable hide = new Runnable() {
        @Override
        public void run() {
            if (Player.playing && !scrubbing) {
                showControls(false);
            }
        }
    };

    // zoom modes
    private static final int ZOOM_FIT = 0;
    private static final int ZOOM_FILL = 1;
    private static final int ZOOM_STRETCH = 2;
    private static final int ZOOM_ORIGINAL = 3;
    static final String[] ZOOM_NAMES = {"Fit to screen", "Fill the screen",
            "Stretch to the screen", "Original size"};

    // how the screen follows the picture
    private static final int ORIENT_AUTO = 0;
    private static final int ORIENT_PORTRAIT = 1;
    private static final int ORIENT_LANDSCAPE = 2;
    private static final int ORIENT_SENSOR = 3;
    static final String[] ORIENT_NAMES = {"Auto, match the video", "Portrait",
            "Landscape", "Follow the phone"};

    // the buttons in the tool row
    static final int TOOL_NIGHT = 1;
    static final int TOOL_CUSTOM = 2;
    static final int TOOL_SHUFFLE = 3;
    static final int TOOL_LOOP = 4;
    static final int TOOL_MUTE = 5;
    static final int TOOL_SLEEP = 6;
    static final int TOOL_AB = 7;
    static final int TOOL_EFFECT = 8;
    static final int TOOL_SPEED = 9;
    static final int TOOL_SHOT = 10;
    static final int TOOL_BACKGROUND = 11;
    static final int TOOL_ROTATE = 12;
    static final int TOOL_SUBTITLES = 13;
    static final int TOOL_PIP = 14;

    /** One button of the tool row: its circle, its icon and its name. */

    // Wrappers for the subtitle engine in VideoSubtitles (used by VideoMenus).
    void saveSubtitleMemory() { subs.saveSubtitleMemory(); }
    void renderSubtitles(long at) { subs.renderSubtitles(at); }
    void clearEmbeddedCues() { subs.clearEmbeddedCues(); }
    void loadSubtitles() { subs.loadSubtitles(); }
    void applySubtitleStyle() { subs.applySubtitleStyle(); }

    private final class Tool {
        final int id;
        final View disc;
        final PlayerIcons.IconView icon;
        final TextView label;

        Tool(int id, View disc, PlayerIcons.IconView icon, TextView label) {
            this.id = id;
            this.disc = disc;
            this.icon = icon;
            this.label = label;
        }
    }

    // ------------------------------------------------------------------ setup

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        subs = new VideoSubtitles(this);
        gestures = new VideoGestures(this);
        menus = new VideoMenus(this);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // A sound decoder downloaded earlier is put back in place before the film starts,
        // so its Dolby tracks play without asking again.
        Sounds.restore(this);
        item = resolve();
        if (item == null) {
            Toast.makeText(this, "That file is no longer here", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        startAt = item.position;
        menus.loadHiddenTools();
        backgroundPlay = Extras.backgroundPlayback(this);
        Player.current = item;
        Player.kind = Player.VIDEO;
        Player.audioOnly = false;
        Player.playing = true;
        buildUi();
        subs.loadSubtitles();
        open();
        promptContinue();
    }

    /** Offers to pick up where the film stopped, or to start again from the top. */
    private void promptContinue() {
        if (startAt < 3000 || item == null) {
            return;
        }
        final long at = startAt;
        final String clock = MediaFile.clock(at);
        Pop.of(this)
                .heading("Continue watching?")
                .body(item.title + " stopped at " + clock
                        + ". Continue from there, or start over from the beginning.")
                .action("Continue from " + clock, Ui.ACCENT, null)
                .action("Start over", Ui.TEXT_DIM, new Runnable() {
                    @Override
                    public void run() {
                        seekTo(0);
                    }
                })
                .show();
    }

    /**
     * A file that has gone is caught before the player is handed it, so a library row left
     * behind by the phone's index cannot open onto a black screen with a spinner.
     */
    private boolean readable() {
        if (item.path == null || item.path.length() == 0) {
            return true;
        }
        java.io.File file = new java.io.File(item.path);
        return file.exists() && file.length() > 1024;
    }

    private MediaItem resolve() {
        Intent intent = getIntent();
        String key = intent == null ? null : intent.getStringExtra("key");
        String uri = intent == null ? null : intent.getStringExtra("uri");
        if (uri != null && uri.length() > 0) {
            return MediaItem.fromUri(this, Uri.parse(uri));
        }
        MediaItem found = MediaItem.find(this, key);
        if (found != null) {
            return found;
        }
        if (Player.current != null && (key == null || Player.current.key().equals(key))) {
            return Player.current;
        }
        return null;
    }

    /**
     * The picture is only given a surface once the window has drawn, because a
     * surface view added while the window is still being built hands the player an
     * empty buffer, which some phones report as a broken file.
     */
    private void installSurface() {
        if (surface != null && surface.getHolder() != null
                && surface.getParent() != null) {
            if (!surfaceInstalled) {
                surfaceInstalled = true;
            }
            return;
        }
        surface = new SurfaceView(this);
        surface.setZOrderMediaOverlay(true);
        surfaceInstalled = false;
        FrameLayout.LayoutParams surfaceLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        surfaceLp.gravity = Gravity.CENTER;
        surface.setLayoutParams(surfaceLp);
        surface.setVisibility(Player.audioOnly ? View.GONE : View.VISIBLE);
        stage.addView(surface, 0);
        applyZoom();
    }

    private boolean surfaceInstalled;

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        stage = new FrameLayout(this);
        stage.setClipChildren(true);
        root.addView(stage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // The dimming layer night mode uses; it never takes a touch.
        nightOverlay = new View(this);
        nightOverlay.setBackgroundColor(Color.BLACK);
        nightOverlay.setAlpha(0f);
        root.addView(nightOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrim = new View(this);
        scrim.setBackgroundColor(Color.TRANSPARENT);
        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // The brightness and sound pill, hidden until a sideways drag starts.
        pill = new PlayerPill(this);
        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                Ui.dp(this, 46), Ui.dp(this, 158));
        pillLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        pillLp.leftMargin = Ui.dp(this, 14);
        pillLp.rightMargin = Ui.dp(this, 14);

        subtitleSize = Math.max(0, Math.min(3, Math.round((Extras.subtitleSize(this) - 10f) / 5f)));
        subtitleColour = Extras.subtitleColour(this);
        subtitleFont = Extras.subtitleFont(this);
        subs.loadSubtitleStyle();
        subtitleBox = new LinearLayout(this);
        subtitleBox.setOrientation(LinearLayout.VERTICAL);
        subtitleBox.setGravity(Gravity.CENTER_HORIZONTAL);
        subtitleView = subs.makeSubtitleView();
        subtitleSecond = subs.makeSubtitleView();
        subtitleBox.addView(subtitleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        subtitleBox.addView(subtitleSecond, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        subs.applySubtitleStyle();
        FrameLayout.LayoutParams subtitleLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        subtitleLp.bottomMargin = Ui.dp(this, 96);
        root.addView(subtitleBox, subtitleLp);

        // Picture subtitles (PGS, VobSub, DVB) are bitmaps, drawn in their own layer.
        subtitleImage = new ImageView(this);
        subtitleImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        subtitleImage.setAdjustViewBounds(true);
        subtitleImage.setVisibility(View.GONE);
        subtitleImage.setContentDescription("Picture subtitles");
        FrameLayout.LayoutParams pictureLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pictureLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        pictureLp.bottomMargin = Ui.dp(this, 84);
        root.addView(subtitleImage, pictureLp);

        hintView = new TextView(this);
        hintView.setTextColor(Color.WHITE);
        hintView.setTextSize(14f);
        hintView.setShadowLayer(4f, 0f, 2f, Color.BLACK);
        hintView.setBackground(Ui.rounded(this, 0x99000000, 0, 10f));
        hintView.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        hintView.setVisibility(View.GONE);
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.gravity = Gravity.CENTER;
        root.addView(hintView, hintLp);

        // The chip that is left on screen while the controls are locked.
        unlockChip = new LinearLayout(this);
        unlockChip.setOrientation(LinearLayout.HORIZONTAL);
        unlockChip.setGravity(Gravity.CENTER_VERTICAL);
        unlockChip.setBackground(Ui.rounded(this, 0xCC000000, Ui.withAlpha(Ui.ACCENT, 0.5f), 18f));
        unlockChip.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        PlayerIcons.IconView chipIcon = new PlayerIcons.IconView(this, PlayerIcons.LOCK, Ui.ACCENT);
        unlockChip.addView(chipIcon, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        TextView chipText = Ui.label(this, R.string.lbl_locked, 11f, Color.WHITE, false);
        LinearLayout.LayoutParams chipTextLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipTextLp.leftMargin = Ui.dp(this, 6);
        unlockChip.addView(chipText, chipTextLp);
        unlockChip.setVisibility(View.GONE);
        unlockChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                unlock();
            }
        });
        FrameLayout.LayoutParams chipLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        chipLp.leftMargin = Ui.dp(this, 12);
        root.addView(unlockChip, chipLp);

        chrome = new LinearLayout(this);
        chrome.setOrientation(LinearLayout.VERTICAL);
        buildTopBar();
        buildTools();
        chrome.addView(toolsScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View gap = new View(this);
        chrome.addView(gap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        buildBottomBar();
        root.addView(chrome, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // Added last so the pill is never dimmed by the chrome or its gradient.
        root.addView(pill, pillLp);

        gestures.installGestures();

        setContentView(root);
        installSurface();
        bars = SystemBars.install(this, root);
        // Fullscreen playback: the clock, the battery and the signal go away, and only
        // a swipe from the edge brings them back for a moment.
        bars.setImmersive(true);
        applyOrientation();
        showControls(true);
    }

    private void buildTopBar() {
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        android.graphics.drawable.GradientDrawable shade =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0xD9000000, 0x66000000, 0x00000000});
        topBar.setBackground(shade);

        topBar.addView(iconButton(PlayerIcons.BACK, "Back", 40, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }));

        titleView = Ui.label(this, item.title, 13f, Color.WHITE, false);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = Ui.dp(this, 8);
        topBar.addView(titleView, titleLp);

        // The note and the subtitle sheet both open the track lists. The small badge
        // beside each says which track is playing, so neither needs a guess.
        topBar.addView(trackButton(PlayerIcons.NOTE, "Sound tracks", true));
        topBar.addView(trackButton(PlayerIcons.SUBTITLE, "Subtitle tracks", false));

        decoderBadge = Ui.label(this, decoderLabel(), 11f, Color.WHITE, false);
        decoderBadge.setGravity(Gravity.CENTER);
        decoderBadge.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        decoderBadge.setBackground(Ui.rounded(this, 0x4D000000, 0x4DFFFFFF, 8f));
        decoderBadge.setContentDescription("Choose the decoder");
        decoderBadge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                menus.decoderMenu();
            }
        });
        topBar.addView(decoderBadge, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        topBar.addView(iconButton(PlayerIcons.MORE, "More", 40, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                menus.moreMenu();
            }
        }));

        chrome.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * One glyph with the name of the track playing written under it. Tapping it opens the
     * list of tracks the file carries, where one can be chosen.
     */
    private View trackButton(int icon, String what, final boolean sound) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);

        PlayerIcons.IconView glyph = new PlayerIcons.IconView(this, icon, Color.WHITE);
        View.OnClickListener click = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (sound) {
                    menus.soundMenu();
                } else {
                    menus.subtitleMenu();
                }
            }
        };
        glyph.setOnClickListener(click);
        cell.addView(glyph, new LinearLayout.LayoutParams(Ui.dp(this, 15), Ui.dp(this, 15)));

        TextView badge = Ui.label(this, sound ? "Sound \u00b7 \u2026" : "Text  \u00b7 \u2026",
                8f, 0xE6FFFFFF, false);
        badge.setSingleLine(true);
        badge.setEllipsize(android.text.TextUtils.TruncateAt.END);
        badge.setGravity(Gravity.CENTER);
        badge.setMaxWidth(Ui.dp(this, 170));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeLp.topMargin = Ui.dp(this, 1);
        cell.addView(badge, badgeLp);
        cell.setOnClickListener(click);
        cell.setContentDescription(what);
        if (sound) {
            trackBadge = badge;
        } else {
            textBadge = badge;
        }
        LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cellLp.rightMargin = Ui.dp(this, 2);
        cell.setLayoutParams(cellLp);
        return cell;
    }

    private void buildBottomBar() {
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(Ui.dp(this, 14), Ui.dp(this, 2), Ui.dp(this, 14), Ui.dp(this, 6));
        android.graphics.drawable.GradientDrawable shade =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                        new int[]{0xE6000000, 0x73000000, 0x00000000});
        bottomBar.setBackground(shade);

        LinearLayout times = new LinearLayout(this);
        times.setOrientation(LinearLayout.HORIZONTAL);
        times.setGravity(Gravity.CENTER_VERTICAL);
        clock = Ui.label(this, R.string.lbl_0_00, 11f, Color.WHITE, false);
        times.addView(clock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        totalView = Ui.label(this, MediaFile.clock(item.duration), 11f, 0xCCFFFFFF, false);
        totalView.setTag("total");

        seekBar = new SeekBar(this);
        seekBar.setMax(1000);
        seekBar.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 2));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && player != null) {
                    clock.setText(MediaFile.clock(positionFor(progress)));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                scrubbing = true;
                handler.removeCallbacks(hide);
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                scrubbing = false;
                seekTo(positionFor(bar.getProgress()));
                scheduleHide();
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        seekLp.leftMargin = Ui.dp(this, 10);
        seekLp.rightMargin = Ui.dp(this, 10);
        times.addView(seekBar, seekLp);
        times.addView(totalView);
        bottomBar.addView(times, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        controlsRow = new LinearLayout(this);
        controlsRow.setOrientation(LinearLayout.HORIZONTAL);
        controlsRow.setGravity(Gravity.CENTER_VERTICAL);
        controlsRow.addView(controlButton(PlayerIcons.LOCK, "Lock the controls", 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        lock();
                    }
                }));
        controlsRow.addView(space());
        controlsRow.addView(controlButton(PlayerIcons.PREVIOUS, "Previous file", 48,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        step(false);
                    }
                }));
        FrameLayout playFrame = new FrameLayout(this);
        playIcon = new PlayerIcons.IconView(this, PlayerIcons.PLAY, Color.WHITE);
        FrameLayout.LayoutParams playLp = new FrameLayout.LayoutParams(
                Ui.dp(this, 30), Ui.dp(this, 30));
        playLp.gravity = Gravity.CENTER;
        playFrame.addView(playIcon, playLp);
        playFrame.setBackground(touch(true));
        playFrame.setContentDescription("Play or pause");
        playFrame.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlay();
            }
        });
        LinearLayout.LayoutParams playWrapLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 62), Ui.dp(this, 62));
        controlsRow.addView(playFrame, playWrapLp);
        controlsRow.addView(controlButton(PlayerIcons.NEXT, "Next file", 48,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        step(true);
                    }
                }));
        controlsRow.addView(space());
        fitIcon = new PlayerIcons.IconView(this, PlayerIcons.FIT, Color.WHITE);
        controlsRow.addView(controlIcon(fitIcon, "Fit and zoom", 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        applyZoom((zoomMode + 1) % ZOOM_NAMES.length);
                        hint(ZOOM_NAMES[zoomMode]);
                    }
                }));
        fullIcon = new PlayerIcons.IconView(this, PlayerIcons.FULLSCREEN, Color.WHITE);
        controlsRow.addView(controlIcon(fullIcon, "Screen shape", 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        menus.rotateMenu();
                    }
                }));
        bottomBar.addView(controlsRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        chrome.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** A round, tappable icon with no name under it, for the bars. */
    private View iconButton(int icon, String description, int box,
                            View.OnClickListener listener) {
        return controlIcon(new PlayerIcons.IconView(this, icon, Color.WHITE), description, box,
                listener);
    }

    private View controlButton(int icon, String description, int box,
                               View.OnClickListener listener) {
        return controlIcon(new PlayerIcons.IconView(this, icon, Color.WHITE), description, box,
                listener);
    }

    private View controlIcon(PlayerIcons.IconView glyph, String description, int box,
                             View.OnClickListener listener) {
        int side = Ui.dp(this, box);
        int inner = Ui.dp(this, box >= 44 ? 24 : 22);
        FrameLayout frame = new FrameLayout(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(inner, inner);
        lp.gravity = Gravity.CENTER;
        frame.addView(glyph, lp);
        frame.setBackground(touch(box >= 44));
        frame.setContentDescription(description);
        frame.setOnClickListener(listener);
        frame.setLayoutParams(new LinearLayout.LayoutParams(side, side));
        return frame;
    }

    private View space() {
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        return gap;
    }

    /** The soft ripple the controls answer a touch with. */
    private android.graphics.drawable.Drawable touch(boolean round) {
        android.content.res.ColorStateList ripple =
                android.content.res.ColorStateList.valueOf(0x40FFFFFF);
        android.graphics.drawable.shapes.Shape shape = round
                ? new android.graphics.drawable.shapes.OvalShape()
                : new android.graphics.drawable.shapes.RoundRectShape(
                        new float[]{26, 26, 26, 26, 26, 26, 26, 26}, null, null);
        return new android.graphics.drawable.RippleDrawable(ripple, null,
                new android.graphics.drawable.ShapeDrawable(shape));
    }

    // ------------------------------------------------------------- tool row

    private void buildTools() {
        toolsScroll = new android.widget.HorizontalScrollView(this);
        toolsScroll.setHorizontalScrollBarEnabled(false);
        toolsScroll.setClipToPadding(false);
        toolsRow = new LinearLayout(this);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setPadding(Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 8), Ui.dp(this, 2));
        int[] all = {TOOL_NIGHT, TOOL_CUSTOM, TOOL_SHUFFLE, TOOL_LOOP, TOOL_MUTE, TOOL_SLEEP,
                TOOL_AB, TOOL_EFFECT, TOOL_SPEED, TOOL_SHOT, TOOL_BACKGROUND, TOOL_ROTATE,
                TOOL_SUBTITLES, TOOL_PIP};
        for (int i = 0; i < all.length; i++) {
            int id = all[i];
            if (id == TOOL_PIP && !pipAllowed()) {
                continue;
            }
            View cell = toolView(id);
            cell.setVisibility(isToolHidden(id) ? View.GONE : View.VISIBLE);
            toolsRow.addView(cell);
        }
        toolsScroll.addView(toolsRow);
        refreshTools();
    }

    private View toolView(final int id) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        cell.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 74),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout disc = new FrameLayout(this);
        int side = Ui.dp(this, 44);
        disc.setBackground(Ui.rounded(this, 0x33000000, 0x33FFFFFF, 22f));
        PlayerIcons.IconView icon = new PlayerIcons.IconView(this, PlayerTools.icon(id), Color.WHITE);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(Ui.dp(this, 21),
                Ui.dp(this, 21));
        iconLp.gravity = Gravity.CENTER;
        disc.addView(icon, iconLp);
        cell.addView(disc, new LinearLayout.LayoutParams(side, side));

        TextView label = Ui.label(this, PlayerTools.name(id), 10f, 0xE6FFFFFF, false);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(2);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = Ui.dp(this, 5);
        cell.addView(label, labelLp);

        View.OnClickListener click = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTool(id);
            }
        };
        disc.setOnClickListener(click);
        cell.setOnClickListener(click);
        tools.add(new Tool(id, disc, icon, label));
        return cell;
    }

    void refreshTools() {
        for (int i = 0; i < tools.size(); i++) {
            Tool tool = tools.get(i);
            int icon = PlayerTools.icon(tool.id);
            String name = PlayerTools.name(tool.id);
            boolean on = false;
            if (tool.id == TOOL_MUTE) {
                icon = muted ? PlayerIcons.MUTE : PlayerIcons.VOLUME;
                name = muted ? "Muted" : "Mute";
                on = muted;
            } else if (tool.id == TOOL_LOOP) {
                if (Player.repeat == Player.REPEAT_ONE) {
                    icon = PlayerIcons.LOOP_ONE;
                    name = "Loop one";
                    on = true;
                } else if (Player.repeat == Player.REPEAT_ALL) {
                    name = "Loop all";
                    on = true;
                }
            } else if (tool.id == TOOL_SHUFFLE) {
                on = Player.shuffle;
            } else if (tool.id == TOOL_NIGHT) {
                on = nightLevel > 0;
                name = nightLevel == 1 ? "Night 40%" : nightLevel == 2 ? "Night 70%" : "Night mode";
            } else if (tool.id == TOOL_AB) {
                on = markA >= 0;
                name = markB >= 0 ? "A-B on" : markA >= 0 ? "A on" : "A-B repeat";
            } else if (tool.id == TOOL_BACKGROUND) {
                on = backgroundPlay;
            } else if (tool.id == TOOL_ROTATE) {
                on = Extras.playerOrientation(this) != ORIENT_AUTO;
            }
            tool.icon.setIcon(icon);
            if (!name.equals(tool.label.getText().toString())) {
                tool.label.setText(name);
            }
            tool.disc.setBackground(Ui.rounded(this, on ? Ui.withAlpha(Ui.ACCENT, 0.3f) : 0x33000000,
                    on ? Ui.withAlpha(Ui.ACCENT, 0.7f) : 0x33FFFFFF, 22f));
            tool.icon.setColour(on ? Ui.ACCENT : Color.WHITE);
        }
    }

    boolean isToolHidden(int id) {
        return hiddenTools.contains(Integer.valueOf(id));
    }

    private void onTool(int id) {
        switch (id) {
            case TOOL_NIGHT:
                nightLevel = (nightLevel + 1) % 3;
                nightOverlay.setAlpha(nightLevel == 1 ? 0.42f : nightLevel == 2 ? 0.68f : 0f);
                hint(nightLevel == 0 ? "Night mode off" : nightLevel == 1 ? "Night mode 40%"
                        : "Night mode 70%");
                refreshTools();
                break;
            case TOOL_CUSTOM:
                menus.customiseMenu();
                break;
            case TOOL_SHUFFLE:
                Player.shuffle = !Player.shuffle;
                if (Player.shuffle) {
                    Player.shuffleQueue();
                }
                hint(Player.shuffle ? "Shuffle on" : "Shuffle off");
                refreshTools();
                break;
            case TOOL_LOOP:
                Player.repeat = (Player.repeat + 1) % 3;
                hint(Player.repeat == Player.REPEAT_OFF ? "Loop off"
                        : Player.repeat == Player.REPEAT_ALL ? "Loop all" : "Loop this file");
                refreshTools();
                break;
            case TOOL_MUTE:
                setMuted(!muted);
                break;
            case TOOL_SLEEP:
                menus.sleepMenu();
                break;
            case TOOL_AB:
                menus.abTap();
                break;
            case TOOL_EFFECT:
                menus.openAudioEffect();
                break;
            case TOOL_SPEED:
                menus.speedMenu();
                break;
            case TOOL_SHOT:
                screenshot();
                break;
            case TOOL_BACKGROUND:
                backgroundPlay = !backgroundPlay;
                Extras.setBackgroundPlayback(VideoPlayerActivity.this, backgroundPlay);
                hint(backgroundPlay ? "Keeps playing in the background" : "Stops with the app");
                refreshTools();
                break;
            case TOOL_ROTATE:
                menus.rotateMenu();
                break;
            case TOOL_SUBTITLES:
                menus.subtitleMenu();
                break;
            case TOOL_PIP:
                enterPip();
                break;
            default:
                break;
        }
    }

    void hint(String text) {
        hintView.setText(text);
        hintView.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideHint);
        handler.postDelayed(hideHint, 1400);
    }

    private final Runnable hideHint = new Runnable() {
        @Override
        public void run() {
            hintView.setVisibility(View.GONE);
        }
    };

    // ------------------------------------------------------------ the menus

    private void setMuted(boolean value) {
        muted = value;
        if (player != null) {
            player.setVolume(value ? 0f : 1f);
        }
        hint(value ? "Muted" : "Sound on");
        refreshTools();
    }

    private void lock() {
        locked = true;
        showControls(false);
        unlockChip.setVisibility(View.VISIBLE);
    }

    private void unlock() {
        locked = false;
        unlockChip.setVisibility(View.GONE);
        showControls(true);
    }

    void applyOrientation() {
        int mode = Extras.playerOrientation(this);
        int wanted;
        if (mode == ORIENT_PORTRAIT) {
            wanted = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        } else if (mode == ORIENT_LANDSCAPE) {
            wanted = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
        } else if (mode == ORIENT_SENSOR) {
            wanted = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR;
        } else {
            wanted = item.width > 0 && item.height > item.width
                    ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    : ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
        }
        if (getRequestedOrientation() != wanted) {
            setRequestedOrientation(wanted);
        }
    }


    String decoderLabel() {
        int decoder = Extras.playerDecoder(this);
        return decoder == 1 ? "HW+" : decoder == 2 ? "SW" : "HW";
    }


    /** Restarts the file so that the chosen decoder takes over. */
    void reopenWithDecoder() {
        long at = currentPosition();
        boolean wasPlaying = Player.playing;
        releasePlayer();
        startAt = at;
        prepared = false;
        startPlayer();
        if (!wasPlaying) {
            pause();
        }
    }





    void rebuildTools() {
        if (toolsRow == null) {
            return;
        }
        int at = toolsScroll.getScrollX();
        tools.clear();
        toolsRow.removeAllViews();
        int[] all = {TOOL_NIGHT, TOOL_CUSTOM, TOOL_SHUFFLE, TOOL_LOOP, TOOL_MUTE, TOOL_SLEEP,
                TOOL_AB, TOOL_EFFECT, TOOL_SPEED, TOOL_SHOT, TOOL_BACKGROUND, TOOL_ROTATE,
                TOOL_SUBTITLES, TOOL_PIP};
        for (int i = 0; i < all.length; i++) {
            int id = all[i];
            if (id == TOOL_PIP && !pipAllowed()) {
                continue;
            }
            View cell = toolView(id);
            cell.setVisibility(isToolHidden(id) ? View.GONE : View.VISIBLE);
            toolsRow.addView(cell);
        }
        refreshTools();
        toolsScroll.scrollTo(at, 0);
    }

    // -------------------------------------------------------------- playback

    private void open() {
        if (Player.audioOnly) {
            openAudioOnly();
            return;
        }
        if (!readable()) {
            fallbackToAudio("This file is no longer on the phone");
            return;
        }
        // The picture area is only ready a few frames after the screen appears, so the
        // file is opened from there rather than straight away.
        surface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                startPlayer();
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
                startPlayer();
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
            }
        });
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (player == null && surface.getHolder().getSurface().isValid()) {
                    startPlayer();
                }
            }
        }, 600);
    }

    private void startPlayer() {
        if (player != null) {
            return;
        }
        if (!surface.getHolder().getSurface().isValid()) {
            return;
        }
        startAt = Math.max(0, pendingSeek >= 0 ? pendingSeek : startAt);
        pendingSeek = -1;
        ExoPicture opened = new ExoPicture();
        try {
            opened.start(this, item, surface.getHolder(), startAt,
                    Extras.playerDecoder(this) == 2, Player.speed, muted ? 0f : 1f, this);
            player = opened;
            // A sound file chosen or decoded before a rotation is put back with the picture.
            if (outsideSound != null && (decodedSoundFile == null || decodedSoundFile.isFile())) {
                player.useSoundFile(outsideSound);
                if (filmSoundOff) {
                    player.muteFileSound(true);
                }
            } else if (decodedSoundFile != null) {
                // The decoded temp file was cleared; fall back to the film's own track.
                clearDecodedSound();
                outsideSound = null;
                filmSoundOff = false;
            }
        } catch (Throwable e) {
            player = null;
            fallbackToAudio("This video cannot be shown here");
        }
    }

    private void openAudioOnly() {
        if (surface != null) {
            surface.setVisibility(View.GONE);
        }
        Engine engine = Engine.get(this);
        engine.attach(this);
        engine.playForVideo(item, startAt);
        titleView.setText(item.title + "  \u00b7  sound only");
        Player.playing = true;
        handler.post(tick);
    }

    @Override
    public void onReady(long durationMs) {
        if (prepared || player == null) {
            return;
        }
        prepared = true;
        Player.duration = durationMs > 0 ? durationMs
                : item.duration > 0 ? item.duration : player.duration();
        if (item.duration <= 0 && Player.duration > 0) {
            item.duration = Player.duration;
        }
        if (totalView != null) {
            totalView.setText(MediaFile.clock(Player.duration));
        }
        applyZoom();
        attachEffects();
        Player.playing = true;
        updatePlayGlyph();
        refreshTrackBadges();
        handler.removeCallbacks(tick);
        handler.post(tick);
        scheduleHide();
        Playing.start(this);
    }

    @Override
    public void onSize(int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        videoWidth = width;
        videoHeight = height;
        item.width = width;
        item.height = height;
        applyZoom();
    }

    @Override
    public void onCues(int lane, String text) {
        if (lane < 0 || lane > 1) {
            return;
        }
        embeddedCues[lane] = text;
        subs.renderSubtitles(currentPosition());
    }

    @Override
    public void onCueBitmap(int lane, Bitmap bitmap) {
        if (lane < 0 || lane > 1) {
            return;
        }
        embeddedBitmaps[lane] = bitmap;
        subs.renderSubtitles(currentPosition());
    }

    @Override
    public void onTracks() {
        subs.applySavedTracks();
        refreshTrackBadges();
        // A film whose sound this phone cannot decode: the full build decodes the
        // chosen track with FFmpeg; lite keeps the picture and names the silent format.
        if (player == null || !player.soundIsBlocked()) {
            return;
        }
        if (!Sounds.BUNDLED) {
            refreshTrackBadges();
            return;
        }
        final int wanted = player.audioOrdinal();
        if (wanted == soundDecodeOrdinal) {
            refreshTrackBadges();
            return;
        }
        final String what = player.soundFormatName();
        String source = item == null ? null : item.path;
        if ((source == null || source.length() == 0) && item != null && item.uri != null) {
            source = item.uri.toString();
        }
        if (source == null || source.length() == 0) {
            hint(what + " sound cannot be decoded from this source");
            refreshTrackBadges();
            return;
        }
        startSoundDecode(source, what, wanted);
    }

    /**
     * Has FFmpeg turn one chosen sound track into a fast PCM WAV file Media3 can play,
     * then hands it to the picture as the sound file so it follows every pause and seek.
     */
    private void startSoundDecode(final String source, final String format, final int audioTrack) {
        soundDecoding = true;
        final int token = ++soundDecodeToken;
        soundDecodeOrdinal = audioTrack;
        final MediaItem film = item;
        Sounds.cancelAll();
        if (player != null) {
            player.clearSoundFile();
            player.muteFileSound(false);
        }
        clearDecodedSound();
        final java.io.File target = new java.io.File(getCacheDir(),
                "sound-" + System.currentTimeMillis() + "-" + audioTrack + ".wav");
        hint("Decoding " + format + " sound\u2026");
        refreshTrackBadges();
        Sounds.decode(this, source, target, audioTrack, new SoundsDecoded() {
            @Override
            public void onDecoded(String soundPath, String note) {
                if (token != soundDecodeToken || player == null || item != film) {
                    if (soundPath != null) {
                        new java.io.File(soundPath).delete();
                    }
                    return;
                }
                soundDecoding = false;
                if (soundPath == null) {
                    soundDecodeOrdinal = -1;
                    hint(format + " sound could not be decoded"
                            + (note == null || note.length() == 0 ? "" : ": " + note));
                    refreshTrackBadges();
                    return;
                }
                clearDecodedSound();
                decodedSoundFile = new java.io.File(soundPath);
                decodedOutside = true;
                filmSoundOff = true;
                outsideSound = androidx.media3.common.MediaItem.fromUri(
                        Uri.fromFile(decodedSoundFile));
                player.useSoundFile(outsideSound);
                player.muteFileSound(true);
                refreshTrackBadges();
                hint(format + " sound decoded \u00b7 playing now");
            }
        });
    }

    /** Drops the decoded temp file and forgets it, leaving a user-chosen file alone. */
    private void clearDecodedSound() {
        if (decodedOutside) {
            outsideSound = null;
            decodedOutside = false;
        }
        if (decodedSoundFile != null) {
            decodedSoundFile.delete();
            decodedSoundFile = null;
        }
    }

    float currentBrightness = -1f;
    int paintedTheme;

    void applyZoom() {
        applyZoom(0);
    }

    void applyZoom(int mode) {
    }

    void attachEffects() {
    }

    long currentPosition() {
        return player == null ? 0 : player.position();
    }

    void enterPip() {
    }

    void fallbackToAudio(String message) {
        hint(message);
    }

    void pause() {
        if (player != null) {
            player.pause();
        }
    }

    boolean pipAllowed() {
        return false;
    }

    void releasePlayer() {
        if (player != null) {
            player.release();
        }
    }

    void scheduleHide() {
    }

    void screenshot() {
    }

    void searchSubtitlesOnline() {
    }

    void seekBy(long millis) {
        if (player != null) {
            player.seekTo(Math.max(0, player.position() + millis));
        }
    }

    void seekTo(long millis) {
        if (player != null) {
            player.seekTo(millis);
        }
    }

    void setSpeed(float value) {
        if (player != null) {
            player.setSpeed(value);
        }
    }

    void showControls(boolean visible) {
        controlsVisible = visible;
        if (controlsRow != null) {
            controlsRow.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    long totalDuration() {
        return player == null ? 0 : player.duration();
    }

    void updatePlayGlyph() {
    }
    void refreshTrackBadges() {
    }

    long positionFor(int index) {
        return (long) (totalDuration() * (index / 1000.0));
    }

    void step(boolean forward) {
    }

    void togglePlay() {
        if (player != null) {
            if (player.isPlaying()) {
                player.pause();
            } else {
                player.play();
            }
        }
    }

    void updateClock() {
    }

    @Override
    public void onFailed(String error, boolean fatal) {
        hint(error);
    }

    @Override
    public void onEnded() {
    }

    @Override
    public void onAudioProgress(long a, long b) {
    }

    @Override
    public void onAudioError(String error) {
    }

    @Override
    public void onAudioFinished() {
    }
}
