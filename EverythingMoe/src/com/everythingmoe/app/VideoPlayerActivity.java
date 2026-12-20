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

    private static final int PICK_SUBTITLE = 7301;
    private static final int PICK_SOUND = 7302;
    private static final long HIDE_AFTER = 3800;

    private ExoPicture player;
    private SurfaceView surface;
    private FrameLayout stage;
    private FrameLayout root;
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private LinearLayout chrome;
    private LinearLayout toolsRow;
    private LinearLayout controlsRow;
    private android.widget.HorizontalScrollView toolsScroll;
    private final List<Tool> tools = new ArrayList<Tool>();
    private final List<Integer> hiddenTools = new ArrayList<Integer>();
    private TextView titleView;
    private TextView clock;
    private TextView totalView;
    private TextView decoderBadge;
    private TextView trackBadge;
    private TextView textBadge;
    private PlayerIcons.IconView playIcon;
    private PlayerIcons.IconView fitIcon;
    private PlayerIcons.IconView fullIcon;
    private View nightOverlay;
    private LinearLayout unlockChip;
    private int nightLevel;
    private boolean muted;
    private long markA = -1;
    private long markB = -1;
    private boolean backgroundPlay;
    private PlayerPill pill;
    private SystemBars bars;
    /** Set once the software decoder has been tried for this file, so a failure cannot loop. */
    private boolean triedSoftware;
    /** A sound file chosen by the user or decoded by FFmpeg, heard with this picture. */
    private androidx.media3.common.MediaItem outsideSound;
    /** True while the film's own sound is muted and the sound file is the one being heard. */
    private boolean filmSoundOff;
    /** True while FFmpeg is decoding a sound track the phone cannot play. */
    private boolean soundDecoding;
    /** Bumped whenever a decode is started or abandoned, so a late answer is ignored. */
    private int soundDecodeToken;
    /** The audio track ordinal decoded or being decoded for this film; -1 for none. */
    private int soundDecodeOrdinal = -1;
    /** Temp file holding the sound FFmpeg decoded for this film, and whether it is in use. */
    private java.io.File decodedSoundFile;
    private boolean decodedOutside;
    private TextView subtitleView;
    private TextView subtitleSecond;
    private LinearLayout subtitleBox;
    private TextView hintView;
    private SeekBar seekBar;
    private View scrim;

    private MediaItem item;
    private boolean prepared;
    private boolean surfaceReady;
    private boolean scrubbing;
    private boolean locked;
    private boolean controlsVisible = true;
    private boolean resumedOnce;
    private long startAt;
    private long pendingSeek = -1;
    private int videoWidth;
    private int videoHeight;
    private int zoomMode = ZOOM_FIT;
    private float pinch = 1f;
    private float savedBrightness = -1f;
    private int savedVolume = -1;

    /** Every subtitle file that is on together; their lines are drawn as one block. */
    private final List<Subtitles> subtitles = new ArrayList<Subtitles>();
    private final List<File> loadedSubFiles = new ArrayList<File>();
    private boolean subtitlesOff;
    private ImageView subtitleImage;
    private long subtitleOffset;
    /** 0 small, 1 normal, 2 large, 3 very large; kept so the panel shows the current one. */
    private int subtitleSize = 1;
    /** Colour and font chosen by the reader for subtitle text. */
    private int subtitleColour = 0;
    private int subtitleFont = 0;
    /** Lines and pictures handed over by the two text renderers inside the file. */
    private final String[] embeddedCues = new String[2];
    private final Bitmap[] embeddedBitmaps = new Bitmap[2];

    private static final int[] SUBTITLE_COLOURS = {0xFFFFFFFF, 0xFFFFEB3B, 0xFF00E5FF,
            0xFF69F0AE, 0xFFFFB74D, 0xFFFF80AB, 0xFFFF5252};
    private static final String[] SUBTITLE_COLOUR_NAMES = {"White", "Yellow", "Cyan", "Green",
            "Orange", "Pink", "Red"};
    private static final String[] SUBTITLE_FONT_NAMES = {"Default", "Sans serif", "Serif",
            "Monospace", "Bold", "Bold serif"};

    private Equalizer equalizer;
    private BassBoost bassBoost;
    private Virtualizer virtualizer;
    private PresetReverb reverb;
    private LoudnessEnhancer loudness;
    private int audioSession;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateClock();
            handler.postDelayed(this, 400);
        }
    };
    private final Runnable hide = new Runnable() {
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
    private static final String[] ZOOM_NAMES = {"Fit to screen", "Fill the screen",
            "Stretch to the screen", "Original size"};

    // how the screen follows the picture
    private static final int ORIENT_AUTO = 0;
    private static final int ORIENT_PORTRAIT = 1;
    private static final int ORIENT_LANDSCAPE = 2;
    private static final int ORIENT_SENSOR = 3;
    private static final String[] ORIENT_NAMES = {"Auto, match the video", "Portrait",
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
        loadHiddenTools();
        backgroundPlay = Extras.backgroundPlayback(this);
        Player.current = item;
        Player.kind = Player.VIDEO;
        Player.audioOnly = false;
        Player.playing = true;
        buildUi();
        loadSubtitles();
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
        loadSubtitleStyle();
        subtitleBox = new LinearLayout(this);
        subtitleBox.setOrientation(LinearLayout.VERTICAL);
        subtitleBox.setGravity(Gravity.CENTER_HORIZONTAL);
        subtitleView = makeSubtitleView();
        subtitleSecond = makeSubtitleView();
        subtitleBox.addView(subtitleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        subtitleBox.addView(subtitleSecond, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        applySubtitleStyle();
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

        installGestures();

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
                decoderMenu();
            }
        });
        topBar.addView(decoderBadge, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        topBar.addView(iconButton(PlayerIcons.MORE, "More", 40, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                moreMenu();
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
                    soundMenu();
                } else {
                    subtitleMenu();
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
                        rotateMenu();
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

    private void refreshTools() {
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

    private boolean isToolHidden(int id) {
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
                customiseMenu();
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
                sleepMenu();
                break;
            case TOOL_AB:
                abTap();
                break;
            case TOOL_EFFECT:
                openAudioEffect();
                break;
            case TOOL_SPEED:
                speedMenu();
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
                rotateMenu();
                break;
            case TOOL_SUBTITLES:
                subtitleMenu();
                break;
            case TOOL_PIP:
                enterPip();
                break;
            default:
                break;
        }
    }

    private void hint(String text) {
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

    private void applyOrientation() {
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

    private void rotateMenu() {
        Menus.sheet(this, "Screen rotation", ORIENT_NAMES, Extras.playerOrientation(this),
                new Menus.Choice() {
                    @Override
                    public void picked(int index) {
                        Extras.setPlayerOrientation(VideoPlayerActivity.this, index);
                        applyOrientation();
                        refreshTools();
                        hint(ORIENT_NAMES[index]);
                    }
                });
    }

    private String decoderLabel() {
        int decoder = Extras.playerDecoder(this);
        return decoder == 1 ? "HW+" : decoder == 2 ? "SW" : "HW";
    }

    private void decoderMenu() {
        // Every container the library shows is opened by Media3 itself, so there is one
        // picture path with two ways of decoding it: the phone's own chips, or software.
        String[] names = {"Hardware decoder   the phone's own",
                "Software decoder   works where hardware does not"};
        Menus.sheet(this, "Select decoder", names, Extras.playerDecoder(this) == 2 ? 1 : 0,
                new Menus.Choice() {
                    @Override
                    public void picked(int index) {
                        Extras.setPlayerDecoder(VideoPlayerActivity.this, index == 1 ? 2 : 0);
                        decoderBadge.setText(decoderLabel());
                        reopenWithDecoder();
                    }
                });
    }

    /** Restarts the file so that the chosen decoder takes over. */
    private void reopenWithDecoder() {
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

    private void openAudioEffect() {
        hint("Sound is shaped in the equaliser");
        Intent intent = new Intent(this, EqualizerActivity.class);
        startActivity(intent);
    }

    private void abTap() {
        if (markA < 0) {
            markA = currentPosition();
            markB = -1;
            hint("A set at " + MediaFile.clock(markA) + ". Tap again for B.");
        } else if (markB < 0) {
            long now = currentPosition();
            if (now <= markA + 500) {
                hint("B must come after A");
                refreshTools();
                return;
            }
            markB = now;
            hint("Repeating " + MediaFile.clock(markA) + " to " + MediaFile.clock(markB));
            seekTo(markA);
        } else {
            markA = -1;
            markB = -1;
            hint("A-B repeat off");
        }
        refreshTools();
    }

    private void customiseMenu() {
        final int[] ids = {TOOL_NIGHT, TOOL_CUSTOM, TOOL_SHUFFLE, TOOL_LOOP, TOOL_MUTE, TOOL_SLEEP,
                TOOL_AB, TOOL_EFFECT, TOOL_SPEED, TOOL_SHOT, TOOL_BACKGROUND, TOOL_ROTATE,
                TOOL_SUBTITLES, TOOL_PIP};
        final String[] names = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            names[i] = PlayerTools.name(ids[i]) + (isToolHidden(ids[i]) ? "   hidden" : "");
        }
        Menus.sheet(this, "Customise items", names, -1, new Menus.Choice() {
            @Override
            public void picked(int index) {
                int id = ids[index];
                if (isToolHidden(id)) {
                    hiddenTools.remove(Integer.valueOf(id));
                } else {
                    hiddenTools.add(Integer.valueOf(id));
                }
                saveHiddenTools();
                rebuildTools();
                hint(names[index] + (isToolHidden(id) ? " hidden" : " shown"));
            }
        });
    }

    private void saveHiddenTools() {
        Extras.setHiddenTools(this, PlayerTools.joinHidden(hiddenTools));
    }

    private void loadHiddenTools() {
        hiddenTools.clear();
        hiddenTools.addAll(PlayerTools.parseHidden(Extras.hiddenTools(this)));
    }
    private void rebuildTools() {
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
        renderSubtitles(currentPosition());
    }

    @Override
    public void onCueBitmap(int lane, Bitmap bitmap) {
        if (lane < 0 || lane > 1) {
            return;
        }
        embeddedBitmaps[lane] = bitmap;
        renderSubtitles(currentPosition());
    }

    @Override
    public void onTracks() {
        applySavedTracks();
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
            filmSoundOff = false;
        }
        if (decodedSoundFile != null) {
            decodedSoundFile.delete();
            decodedSoundFile = null;
        }
        decodedOutside = false;
    }

    @Override
    public void onEnded() {
        long wasPlaying = Player.duration;
        Player.playing = false;
        if (wasPlaying == 0) {
            return;
        }
        MediaItem.saveProgress(this, item, Player.duration, Player.duration);
        MediaItem next = Player.next();
        if (Player.repeat == Player.REPEAT_ONE) {
            seekTo(0);
            resume();
            return;
        }
        if (next != null) {
            Player.queueIndex = Player.queue.indexOf(next);
            switchTo(next);
            return;
        }
        Player.position = Player.duration;
        updatePlayGlyph();
        showControls(true);
        hint("End of the file");
        Playing.update(this);
    }

    @Override
    public void onFailed(String why, boolean unreadable) {
        if (player == null) {
            return;
        }
        // A file the phone's own decoder cannot take often plays with software decoding,
        // so the picture gets that one chance before the sound takes over.
        if (!triedSoftware && !player.isSoftware()) {
            triedSoftware = true;
            long at = currentPosition();
            releasePlayer();
            Extras.setPlayerDecoder(this, 2);
            if (decoderBadge != null) {
                decoderBadge.setText(decoderLabel());
            }
            startAt = at;
            startPlayer();
            if (player != null) {
                hint(why + ". Trying software decoding.");
                return;
            }
        }
        if (unreadable) {
            releasePlayer();
            fallbackToAudio(why);
            return;
        }
        releasePlayer();
        fallbackToAudio(why);
    }

    private void switchTo(MediaItem next) {
        saveProgressNow();
        soundDecodeToken++;
        soundDecoding = false;
        soundDecodeOrdinal = -1;
        Sounds.cancelAll();
        releasePlayer();
        clearDecodedSound();
        item = next;
        Player.current = next;
        startAt = 0;
        triedSoftware = false;
        prepared = false;
        subtitles.clear();
        loadedSubFiles.clear();
        subtitlesOff = false;
        clearEmbeddedCues();
        renderSubtitles(0);
        if (subtitleImage != null) {
            subtitleImage.setImageDrawable(null);
            subtitleImage.setVisibility(View.GONE);
        }
        titleView.setText(next.title);
        if (totalView != null) {
            totalView.setText(MediaFile.clock(next.duration));
        }
        Player.kind = Player.VIDEO;
        Player.playing = true;
        loadSubtitles();
        open();
    }

    private View findTag(String tag) {
        return root == null ? null : root.findViewWithTag(tag);
    }

    private void togglePlay() {
        if (Player.audioOnly) {
            Engine engine = Engine.get(this);
            if (engine.isPlaying()) {
                engine.pauseForUser();
            } else {
                engine.resume();
            }
            Player.playing = engine.isPlaying();
            updatePlayGlyph();
            return;
        }
        if (player == null || !prepared) {
            return;
        }
        if (player.isPlaying()) {
            pause();
        } else {
            resume();
        }
    }

    private void pause() {
        if (player != null && prepared && player.isPlaying()) {
            player.pause();
        }
        Player.playing = false;
        updatePlayGlyph();
        showControls(true);
        saveProgressNow();
        Playing.update(this);
    }

    private void resume() {
        if (player != null && prepared) {
            player.play();
            Player.playing = true;
            updatePlayGlyph();
            scheduleHide();
            Playing.update(this);
        }
    }

    private long currentPosition() {
        if (Player.audioOnly) {
            return Engine.get(this).position();
        }
        try {
            return player != null && prepared ? player.position() : startAt;
        } catch (Throwable e) {
            return startAt;
        }
    }

    private long totalDuration() {
        if (Player.audioOnly) {
            long at = Engine.get(this).duration();
            return at > 0 ? at : Math.max(Player.duration, item.duration);
        }
        try {
            long said = player != null && prepared ? player.duration() : 0;
            return said > 0 ? said : Math.max(item.duration, Player.duration);
        } catch (Throwable e) {
            return item.duration;
        }
    }

    private void seekTo(long millis) {
        long total = totalDuration();
        if (total > 0 && millis > total) {
            millis = total;
        }
        if (millis < 0) {
            millis = 0;
        }
        startAt = millis;
        Player.position = millis;
        if (Player.audioOnly) {
            Engine.get(this).seekTo(millis);
        } else if (player != null && prepared) {
            player.seekTo(millis);
        } else {
            pendingSeek = millis;
        }
        updateClock();
    }

    private void seekBy(long delta) {
        seekTo(currentPosition() + delta);
        hint((delta > 0 ? "+" : "") + (delta / 1000) + "s");
    }

    private long positionFor(int progress) {
        long total = totalDuration();
        return total <= 0 ? 0 : total * progress / 1000;
    }

    private void step(boolean forward) {
        MediaItem target = forward ? Player.next() : Player.previous();
        if (target == null || target.key().equals(item.key())) {
            if (!forward && currentPosition() > 3000) {
                seekTo(0);
            }
            return;
        }
        int at = Player.queue.indexOf(target);
        if (at >= 0) {
            Player.queueIndex = at;
        }
        switchTo(target);
    }

    private void updatePlayGlyph() {
        if (playIcon == null) {
            return;
        }
        playIcon.setIcon(Player.playing ? PlayerIcons.PAUSE : PlayerIcons.PLAY);
    }

    private void updateClock() {
        if (scrubbing) {
            return;
        }
        long at = currentPosition();
        long total = totalDuration();
        Player.position = at;
        Player.duration = total;
        Player.playing = player != null && prepared && player.isPlaying();
        clock.setText(MediaFile.clock(at));
        if (seekBar != null && total > 0) {
            seekBar.setProgress((int) Math.min(1000, at * 1000 / total));
        }
        renderSubtitles(at);
        if (SleepTimer.running()) {
            titleView.setText(item.title + "  \u00b7  " + SleepTimer.label());
        }
    }

    // ------------------------------------------------------------- subtitles

    /** The per-file settings of this video: style and which subtitles were on. */
    private void loadSubtitleStyle() {
        if (item == null) {
            return;
        }
        for (String line : Extras.subtitleMemory(this, item.key()).split("\n")) {
            if (!line.startsWith("style:")) {
                continue;
            }
            String[] parts = line.substring(6).split(",");
            if (parts.length == 3) {
                try {
                    subtitleSize = Math.max(0, Math.min(3, Integer.parseInt(parts[0].trim())));
                    subtitleColour = Math.max(0, Math.min(6, Integer.parseInt(parts[1].trim())));
                    subtitleFont = Math.max(0, Math.min(5, Integer.parseInt(parts[2].trim())));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    /** Reads the stored subtitle choice for this file before the tracks are loaded. */
    private void readSubtitleMemory() {
        if (item == null) {
            return;
        }
        subtitlesOff = false;
        boolean hadFiles = false;
        for (String line : Extras.subtitleMemory(this, item.key()).split("\n")) {
            if (line.equals("off")) {
                subtitlesOff = true;
            } else if (line.startsWith("file:")) {
                String path = line.substring(5);
                if (item.key().equals(Player.subtitleOwner) || !hadFiles) {
                    if (!item.key().equals(Player.subtitleOwner)) {
                        Player.subtitleKeys.clear();
                        Player.subtitleOwner = item.key();
                    }
                }
                if (!Player.subtitleKeys.contains(path)) {
                    Player.subtitleKeys.add(path);
                }
                hadFiles = true;
            }
        }
        if (subtitlesOff) {
            Player.subtitleKeys.clear();
            Player.subtitleOwner = item.key();
        }
    }

    /** Writes the subtitle choice for this file so the next open keeps it. */
    private void saveSubtitleMemory() {
        if (item == null) {
            return;
        }
        StringBuilder out = new StringBuilder();
        out.append("style:").append(subtitleSize).append(',').append(subtitleColour)
                .append(',').append(subtitleFont);
        if (subtitlesOff) {
            out.append("\noff");
        }
        if (!subtitles.isEmpty()) {
            for (File active : loadedSubFiles) {
                out.append("\nfile:").append(active.getAbsolutePath());
            }
        } else if (player != null && !subtitlesOff) {
            String names = player.playing(androidx.media3.common.C.TRACK_TYPE_TEXT);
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
        Extras.setSubtitleMemory(this, item.key(), out.toString());
    }

    /** Re-applies the text tracks chosen last time once the file's tracks are known. */
    private void applySavedTracks() {
        if (item == null || player == null || !subtitles.isEmpty() || subtitlesOff) {
            return;
        }
        List<String> wanted = new ArrayList<String>();
        for (String line : Extras.subtitleMemory(this, item.key()).split("\n")) {
            if (line.startsWith("track:")) {
                wanted.add(line.substring(6));
            }
        }
        if (wanted.isEmpty()) {
            return;
        }
        for (ExoPicture.Choice choice : player.textChoices()) {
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
                player.pick(choice, on);
            }
        }
    }

    private void loadSubtitles() {
        subtitles.clear();
        loadedSubFiles.clear();
        readSubtitleMemory();
        if (subtitlesOff || item == null) {
            return;
        }
        // Files the reader picked for this video all show together.
        if (item.key().equals(Player.subtitleOwner)) {
            for (String key : Player.subtitleKeys) {
                addSubtitleFile(new File(key));
            }
        }
        if (subtitles.isEmpty() && !hasSavedSubtitleState()) {
            // No picks yet: every subtitle file next to the video that belongs to it is on.
            for (File one : Subtitles.candidates(item)) {
                addSubtitleFile(one);
            }
            if (subtitles.isEmpty()) {
                addSubtitleFile(Subtitles.sidecar(item));
            }
        }
    }

    /** True when this file has a stored subtitle choice (tracks on, or none chosen). */
    private boolean hasSavedSubtitleState() {
        if (item == null) {
            return false;
        }
        String memory = Extras.subtitleMemory(this, item.key());
        return memory.contains("\nfile:") || memory.contains("\ntrack:")
                || memory.contains("\noff") || memory.startsWith("off");
    }

    private boolean addSubtitleFile(File file) {
        if (file == null || !file.exists() || file.length() == 0
                || loadedSubFiles.contains(file)) {
            return false;
        }
        Subtitles loaded = Subtitles.load(file);
        if (loaded == null || loaded.cues == null || loaded.cues.isEmpty()) {
            return false;
        }
        subtitles.add(loaded);
        loadedSubFiles.add(file);
        return true;
    }

    private TextView makeSubtitleView() {
        TextView view = new TextView(this);
        view.setGravity(Gravity.CENTER);
        view.setShadowLayer(4f, 0f, 2f, Color.BLACK);
        view.setPadding(Ui.dp(this, 18), Ui.dp(this, 6), Ui.dp(this, 18), Ui.dp(this, 6));
        view.setVisibility(View.GONE);
        return view;
    }

    /** Applies the chosen size, colour and font to both subtitle lanes at once. */
    private void applySubtitleStyle() {
        float[] sizes = {12f, 15f, 19f, 24f};
        Typeface[] fonts = {Typeface.DEFAULT, Typeface.SANS_SERIF, Typeface.SERIF,
                Typeface.MONOSPACE, Typeface.DEFAULT_BOLD,
                Typeface.create(Typeface.SERIF, Typeface.BOLD)};
        int colour = SUBTITLE_COLOURS[Math.max(0, Math.min(SUBTITLE_COLOURS.length - 1, subtitleColour))];
        Typeface font = fonts[Math.max(0, Math.min(fonts.length - 1, subtitleFont))];
        for (TextView view : new TextView[]{subtitleView, subtitleSecond}) {
            if (view == null) {
                continue;
            }
            view.setTextColor(colour);
            view.setTextSize(sizes[Math.max(0, Math.min(3, subtitleSize))]);
            view.setTypeface(font);
        }
    }

    private void clearEmbeddedCues() {
        embeddedCues[0] = null;
        embeddedCues[1] = null;
        embeddedBitmaps[0] = null;
        embeddedBitmaps[1] = null;
    }

    private void setLane(TextView view, String text) {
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
     * Draws the active subtitles. Up to two lines are shown at once, each in its own
     * lane, so the second subtitle sits above the first instead of covering it. When
     * external files are on they take the lanes; otherwise the file's own embedded
     * tracks (up to two) fill them.
     */
    private void renderSubtitles(long at) {
        if (subtitleView == null) {
            return;
        }
        String first = null;
        String second = null;
        Bitmap picture = null;
        if (!subtitles.isEmpty()) {
            StringBuilder a = new StringBuilder();
            StringBuilder b = new StringBuilder();
            long when = at + subtitleOffset;
            for (int i = 0; i < subtitles.size(); i++) {
                String line = subtitles.get(i).at(when);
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
            first = embeddedCues[0];
            second = embeddedCues[1];
            picture = embeddedBitmaps[0] != null ? embeddedBitmaps[0] : embeddedBitmaps[1];
        }
        setLane(subtitleView, first);
        setLane(subtitleSecond, second);
        if (subtitleImage != null) {
            if (picture != null) {
                subtitleImage.setImageBitmap(picture);
                if (subtitleImage.getVisibility() != View.VISIBLE) {
                    subtitleImage.setVisibility(View.VISIBLE);
                }
            } else if (subtitleImage.getVisibility() != View.GONE) {
                subtitleImage.setImageDrawable(null);
                subtitleImage.setVisibility(View.GONE);
            }
        }
    }

    // ---------------------------------------------------------------- tracks

    /** Lists what is inside the file: its sound tracks and its subtitle tracks. */
    private void trackMenu() {
        final List<ExoPicture.Choice> choices = new ArrayList<ExoPicture.Choice>();
        if (player != null) {
            choices.addAll(player.audioChoices());
            choices.addAll(player.textChoices());
        }
        if (choices.isEmpty()) {
            hint("No sound or subtitle tracks found inside this file");
            return;
        }
        String[] names = new String[choices.size()];
        for (int i = 0; i < choices.size(); i++) {
            names[i] = choices.get(i).name;
        }
        Menus.sheet(this, "Tracks", names, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                ExoPicture.Choice choice = choices.get(which);
                boolean wasOn = choice.name.endsWith("on");
                if (player == null) {
                    return;
                }
                // Tapping the track already playing puts the file back to its own choice.
                player.pick(choice, !wasOn);
                refreshTrackBadges();
            }
        });
    }

    /**
     * The sound menu: the file's own tracks in order, the one playing marked. Tapping a
     * track the phone cannot decode hands that track to FFmpeg in the full build.
     */
    private void soundMenu() {
        final List<ExoPicture.Choice> choices =
                player == null ? new ArrayList<ExoPicture.Choice>() : player.audioChoices();
        final List<String> names = new ArrayList<String>();
        for (int i = 0; i < choices.size(); i++) {
            names.add(choices.get(i).name);
        }
        if (choices.isEmpty()) {
            names.add("No sound track inside this file");
        }
        final int outsideAt = names.size();
        if (outsideSound != null) {
            names.add(decodedOutside
                    ? "Decoded sound: " + (filmSoundOff ? "on" : "off")
                    : "This film's own sound: " + (filmSoundOff ? "off" : "on"));
        } else {
            names.add("\u2026  Add an audio file of your own");
        }
        Menus.sheet(this, "Sound", names.toArray(new String[0]), -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == outsideAt) {
                    if (outsideSound == null) {
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .setType("audio/*")
                                .addCategory(Intent.CATEGORY_OPENABLE), PICK_SOUND);
                    } else {
                        // The film's own track comes back whenever the user wants it.
                        filmSoundOff = !filmSoundOff;
                        if (player != null) {
                            player.muteFileSound(filmSoundOff);
                        }
                        refreshTrackBadges();
                    }
                    return;
                }
                if (which < 0 || which >= choices.size()) {
                    return;
                }
                ExoPicture.Choice choice = choices.get(which);
                boolean wasOn = choice.name.endsWith("on");
                if (player != null) {
                    player.pick(choice, !wasOn);
                }
                // Choosing a track from the file means the user wants to hear the file,
                // so a sound file riding on it steps aside until it is asked for again.
                if (!wasOn) {
                    filmSoundOff = false;
                    if (player != null) {
                        player.muteFileSound(false);
                    }
                }
                refreshTrackBadges();
            }
        });
    }

    /** Keeps the two small badges in step with what is actually playing. */
    private void refreshTrackBadges() {
        if (trackBadge == null) {
            return;
        }
        String track = player == null ? null
                : player.playing(androidx.media3.common.C.TRACK_TYPE_AUDIO);
        String sound = track == null
                ? "Sound \u00b7 none" : track.replace("Sound: ", "Sound \u00b7 ");
        if (player != null && player.soundIsBlocked() && outsideSound != null && filmSoundOff) {
            // The sound file is what is being heard, so it is what the chip should say.
            sound = decodedOutside
                    ? "Sound \u00b7 " + player.soundFormatName() + " \u00b7 decoded"
                    : "Sound \u00b7 your sound file";
        } else if (player != null && player.soundIsBlocked()) {
            // Saying "none" alone looks like a bug; naming the format says why it is quiet.
            sound = soundDecoding
                    ? "Sound \u00b7 decoding " + player.soundFormatName() + "\u2026"
                    : "Sound \u00b7 " + player.soundFormatName() + " \u00b7 \u2716";
        }
        if (!sound.equals(trackBadge.getText().toString())) {
            trackBadge.setText(sound);
        }
        String text;
        if (!subtitles.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (Subtitles sub : subtitles) {
                if (names.length() > 0) {
                    names.append(" + ");
                }
                names.append(sub.name);
            }
            text = "Text  \u00b7 " + names;
        } else {
            String shown = player == null ? null
                    : player.playing(androidx.media3.common.C.TRACK_TYPE_TEXT);
            text = shown == null ? "Text  \u00b7 off" : shown.replace("Subtitle: ", "Text  \u00b7 ");
        }
        if (!text.equals(textBadge.getText().toString())) {
            textBadge.setText(text);
        }
    }


    private void subtitleMenu() {
        // Every change ends by opening this menu again, so the state is stored here.
        saveSubtitleMemory();
        // The tracks that live inside the file come first, so a film with several
        // languages can be read in any of them without leaving the screen.
        final List<ExoPicture.Choice> inside =
                player == null ? new ArrayList<ExoPicture.Choice>() : player.textChoices();
        final List<String> options = new ArrayList<String>();
        for (int i = 0; i < inside.size(); i++) {
            options.add(inside.get(i).name);
        }
        final boolean noneInside = inside.isEmpty();
        if (noneInside) {
            options.add("No subtitle track inside this file");
        }
        final int offAt = options.size();
        options.add("Turn subtitles off");
        final int loadAt = options.size();
        options.add("Load subtitle file(s) of your own");
        final int onlineAt = options.size();
        options.add("Search subtitles online"
                + (Extras.subtitleApiKey(this).length() == 0 ? " (needs a free API key)" : ""));
        final int timingAt = options.size();
        options.add("Subtitle timing: " + (subtitleOffset == 0 ? "in step"
                : String.format(Locale.US, "%+.1fs", subtitleOffset / 1000f)));
        final int sizeAt = options.size();
        options.add("Subtitle size");
        final int colourAt = options.size();
        options.add("Subtitle colour: " + SUBTITLE_COLOUR_NAMES[
                Math.max(0, Math.min(SUBTITLE_COLOUR_NAMES.length - 1, subtitleColour))]);
        final int fontAt = options.size();
        options.add("Subtitle font: " + SUBTITLE_FONT_NAMES[
                Math.max(0, Math.min(SUBTITLE_FONT_NAMES.length - 1, subtitleFont))]);
        // Subtitle files next to the video and ones picked before. Tapping one turns it
        // on or off and the list opens again, so any number of them can be on at once.
        final List<File> files = subtitleChoices();
        final int filesAt = options.size();
        for (File file : files) {
            options.add((isSubtitleOn(file) ? "\u2713  " : "     ") + file.getName());
        }
        Menus.sheet(this, "Subtitles", options.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        if (which < inside.size()) {
                            ExoPicture.Choice choice = inside.get(which);
                            boolean wasOn = choice.name.endsWith("on");
                            // A subtitle file of the user's own steps aside while the file's
                            // own tracks are chosen. More than one track can be on together.
                            subtitles.clear();
                            loadedSubFiles.clear();
                            Player.subtitleKeys.clear();
                            Player.subtitleOwner = item == null ? "" : item.key();
                            subtitlesOff = false;
                            if (player != null) {
                                player.pick(choice, !wasOn);
                            }
                            refreshTrackBadges();
                            renderSubtitles(currentPosition());
                            subtitleMenu();
                            return;
                        }
                        if (which == offAt) {
                            subtitles.clear();
                            loadedSubFiles.clear();
                            Player.subtitleKeys.clear();
                            Player.subtitleOwner = item == null ? "" : item.key();
                            subtitlesOff = true;
                            clearEmbeddedCues();
                            if (player != null) {
                                player.textOff();
                            }
                            refreshTrackBadges();
                            renderSubtitles(currentPosition());
                            saveSubtitleMemory();
                        } else if (which == loadAt) {
                            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .setType("*/*")
                                    .addCategory(Intent.CATEGORY_OPENABLE), PICK_SUBTITLE);
                        } else if (which == onlineAt) {
                            searchSubtitlesOnline();
                        } else if (which == timingAt) {
                            timingMenu();
                        } else if (which == sizeAt) {
                            sizeMenu();
                        } else if (which == colourAt) {
                            colourMenu();
                        } else if (which == fontAt) {
                            fontMenu();
                        } else if (which >= filesAt) {
                            File file = files.get(which - filesAt);
                            boolean on = isSubtitleOn(file);
                            if (item != null && !item.key().equals(Player.subtitleOwner)) {
                                Player.subtitleKeys.clear();
                                Player.subtitleOwner = item.key();
                            }
                            String path = file.getAbsolutePath();
                            if (on) {
                                Player.subtitleKeys.remove(path);
                            } else if (!Player.subtitleKeys.contains(path)) {
                                Player.subtitleKeys.add(path);
                            }
                            subtitlesOff = false;
                            clearEmbeddedCues();
                            if (player != null) {
                                player.textOff();
                            }
                            loadSubtitles();
                            refreshTrackBadges();
                            renderSubtitles(currentPosition());
                            subtitleMenu();
                        }
                    }
                });
    }

    /** Subtitle files to offer: sidecars next to the video plus the ones picked before. */
    private List<File> subtitleChoices() {
        List<File> files = new ArrayList<File>();
        if (item != null) {
            files.addAll(Subtitles.candidates(item));
            if (item.key().equals(Player.subtitleOwner)) {
                for (String key : Player.subtitleKeys) {
                    File one = new File(key);
                    if (one.exists() && !files.contains(one)) {
                        files.add(one);
                    }
                }
            }
        }
        for (File one : loadedSubFiles) {
            if (one.exists() && !files.contains(one)) {
                files.add(one);
            }
        }
        return files;
    }

    private boolean isSubtitleOn(File file) {
        for (File active : loadedSubFiles) {
            if (active.getAbsolutePath().equals(file.getAbsolutePath())) {
                return true;
            }
        }
        return false;
    }

    private void timingMenu() {
        final String[] options = {"Back 0.5s", "Back 0.1s", "In step", "Forward 0.1s",
                "Forward 0.5s"};
        Menus.sheet(this, "Subtitle timing", options, 2, new Menus.Choice() {
            @Override
            public void picked(int index) {
                long step = 100;
                switch (index) {
                    case 0: subtitleOffset -= 500; break;
                    case 1: subtitleOffset -= step; break;
                    case 2: subtitleOffset = 0; break;
                    case 3: subtitleOffset += step; break;
                    case 4: subtitleOffset += 500; break;
                    default: break;
                }
                hint("Subtitles " + String.format(Locale.US, "%+.1fs",
                        subtitleOffset / 1000f));
            }
        });
    }

    private void sizeMenu() {
        final String[] options = {"Small", "Normal", "Large", "Very large"};
        Menus.sheet(this, "Subtitle size", options, subtitleSize, new Menus.Choice() {
            @Override
            public void picked(int index) {
                subtitleSize = Math.max(0, Math.min(3, index));
                Extras.setSubtitleSize(VideoPlayerActivity.this, subtitleSize * 5f + 10f);
                applySubtitleStyle();
                subtitleMenu();
            }
        });
    }

    private void colourMenu() {
        Menus.sheet(this, "Subtitle colour", SUBTITLE_COLOUR_NAMES, subtitleColour,
                new Menus.Choice() {
                    @Override
                    public void picked(int index) {
                        subtitleColour = Math.max(0, Math.min(SUBTITLE_COLOUR_NAMES.length - 1, index));
                        Extras.setSubtitleColour(VideoPlayerActivity.this, subtitleColour);
                        applySubtitleStyle();
                        subtitleMenu();
                    }
                });
    }

    private void fontMenu() {
        Menus.sheet(this, "Subtitle font", SUBTITLE_FONT_NAMES, subtitleFont,
                new Menus.Choice() {
                    @Override
                    public void picked(int index) {
                        subtitleFont = Math.max(0, Math.min(SUBTITLE_FONT_NAMES.length - 1, index));
                        Extras.setSubtitleFont(VideoPlayerActivity.this, subtitleFont);
                        applySubtitleStyle();
                        subtitleMenu();
                    }
                });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_SOUND) {
            if (result != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            Uri picked = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(picked,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {
            }
            clearDecodedSound();
            outsideSound = androidx.media3.common.MediaItem.fromUri(picked);
            filmSoundOff = true;
            if (player != null) {
                // The film's own sound has to step aside for the chosen one, or two
                // soundtracks would be heard at once.
                player.useSoundFile(outsideSound);
                player.muteFileSound(true);
            }
            hint("Sound file added \u2014 the film's own track is kept quiet until you ask for it");
            refreshTrackBadges();
            return;
        }
        if (request != PICK_SUBTITLE || result != RESULT_OK || data == null
                || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Throwable ignored) {
        }
        final File saved = MediaFiles.importSubtitle(this, item, uri);
        if (saved == null) {
            Toast.makeText(this, "Could not copy that subtitle here", Toast.LENGTH_SHORT).show();
            return;
        }
        Subtitles loaded = Subtitles.load(saved);
        if (loaded == null || loaded.cues == null || loaded.cues.isEmpty()) {
            // Keeping a file that holds no readable text would leave the screen claiming
            // to show subtitles that never appear.
            saved.delete();
            hint("No readable lines in that file (srt, vtt, ass, ssa, sub, smi, sbv, lrc, .gz)");
            return;
        }
        if (item != null && !item.key().equals(Player.subtitleOwner)) {
            Player.subtitleKeys.clear();
            Player.subtitleOwner = item.key();
        }
        if (!Player.subtitleKeys.contains(saved.getAbsolutePath())) {
            Player.subtitleKeys.add(saved.getAbsolutePath());
        }
        subtitlesOff = false;
        clearEmbeddedCues();
        if (player != null) {
            player.textOff();
        }
        loadSubtitles();
        renderSubtitles(currentPosition());
        saveSubtitleMemory();
        hint("Subtitle loaded: " + saved.getName()
                + (subtitles.size() > 1 ? "  (" + subtitles.size() + " files together)" : ""));
        refreshTrackBadges();
    }

    /** Finds subtitles by name through OpenSubtitles, then loads the picked one. */
    private void searchSubtitlesOnline() {
        final String savedKey = Extras.subtitleApiKey(this);
        if (savedKey.length() == 0) {
            Menus.prompt(this, "OpenSubtitles API key",
                    "Free key from opensubtitles.com (Settings > API)", "", "Save",
                    new Menus.Text() {
                        @Override
                        public void done(String value) {
                            String key = value == null ? "" : value.trim();
                            if (key.length() == 0) {
                                return;
                            }
                            Extras.setSubtitleApiKey(VideoPlayerActivity.this, key);
                            searchSubtitlesOnline();
                        }
                    });
            return;
        }
        String guess = "";
        if (item != null) {
            guess = item.title != null && item.title.length() > 0 ? item.title : item.name;
            guess = guess.replace('_', ' ');
            int dot = guess.lastIndexOf('.');
            if (dot > 0) {
                guess = guess.substring(0, dot);
            }
        }
        Menus.prompt(this, "Search subtitles online", "Film or show name", guess, "Search",
                new Menus.Text() {
                    @Override
                    public void done(final String value) {
                        final String key = Extras.subtitleApiKey(VideoPlayerActivity.this);
                        final String query = value == null ? "" : value.trim();
                        if (query.length() == 0) {
                            return;
                        }
                        hint("Searching subtitles...");
                        Bg.start(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    final List<SubtitleSearch.Result> found =
                                            SubtitleSearch.search(key, query);
                                    runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (found.isEmpty()) {
                                                hint("No subtitles found for that name");
                                                return;
                                            }
                                            String[] labels = new String[found.size()];
                                            for (int i = 0; i < labels.length; i++) {
                                                labels[i] = found.get(i).label;
                                            }
                                            Menus.sheet(VideoPlayerActivity.this,
                                                    "Pick a subtitle", labels, -1,
                                                    new Menus.Choice() {
                                                        @Override
                                                        public void picked(int which) {
                                                            if (which < 0 || which >= found.size()) {
                                                                return;
                                                            }
                                                            downloadFoundSubtitle(key, found.get(which));
                                                        }
                                                    });
                                        }
                                    });
                                } catch (final Exception e) {
                                    runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            hint(e.getMessage() == null
                                                    ? "Subtitle search failed"
                                                    : e.getMessage());
                                        }
                                    });
                                }
                            }
                        });
                    }
                });
    }

    private void downloadFoundSubtitle(final String key, final SubtitleSearch.Result result) {
        hint("Downloading subtitle...");
        Bg.start(new Runnable() {
            @Override
            public void run() {
                try {
                    final byte[] data = SubtitleSearch.download(key, result.fileId);
                    File dir = new File(getCacheDir(), "subs");
                    if (!dir.exists()) {
                        dir.mkdirs();
                    }
                    final File target = new File(dir, "online_" + result.fileId + ".srt");
                    java.io.FileOutputStream out = new java.io.FileOutputStream(target);
                    try {
                        out.write(data);
                    } finally {
                        out.close();
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Subtitles loaded = Subtitles.load(target);
                            if (loaded == null || loaded.cues == null || loaded.cues.isEmpty()) {
                                target.delete();
                                hint("That subtitle file had no readable lines");
                                return;
                            }
                            if (item != null && !item.key().equals(Player.subtitleOwner)) {
                                Player.subtitleKeys.clear();
                                Player.subtitleOwner = item.key();
                            }
                            if (!Player.subtitleKeys.contains(target.getAbsolutePath())) {
                                Player.subtitleKeys.add(target.getAbsolutePath());
                            }
                            subtitlesOff = false;
                            clearEmbeddedCues();
                            if (player != null) {
                                player.textOff();
                            }
                            loadSubtitles();
                            renderSubtitles(currentPosition());
                            saveSubtitleMemory();
                            refreshTrackBadges();
                            hint("Subtitle loaded: " + result.label);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            hint(e.getMessage() == null ? "Subtitle download failed"
                                    : e.getMessage());
                        }
                    });
                }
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
                    titleView.setText(item.title);
                    hint("Sleep timer off");
                } else {
                    SleepTimer.start(minutes[which]);
                    SleepTimer.setListener(new SleepTimer.Listener() {
                        @Override
                        public void onSleepTimer() {
                            pause();
                        }
                    });
                    hint(SleepTimer.label());
                }
            }
        });
    }

    /** Saves a frame of the picture as a PNG in the phone's pictures folder. */
    private void screenshot() {
        if (Build.VERSION.SDK_INT < 24) {
            hint("Screenshots need Android 7 or newer");
            return;
        }
        if (Player.audioOnly) {
            hint("There is no picture to save");
            return;
        }
        try {
            Bitmap frame = Bitmap.createBitmap(Math.max(1, surface.getWidth()),
                    Math.max(1, surface.getHeight()), Bitmap.Config.ARGB_8888);
            android.view.PixelCopy.request(surface, frame, new android.view.PixelCopy.OnPixelCopyFinishedListener() {
                @Override
                public void onPixelCopyFinished(int result) {
                    if (result == android.view.PixelCopy.SUCCESS) {
                        saveFrame(frame);
                    } else {
                        hint("The frame could not be copied");
                    }
                }
            }, handler);
        } catch (Throwable e) {
            hint("Screenshots are not allowed here");
        }
    }

    private void saveFrame(Bitmap frame) {
        try {
            String name = "EverythingMoe_" + System.currentTimeMillis() + ".png";
            android.content.ContentValues values = new android.content.ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_PICTURES + "/EverythingMoe");
            Uri target = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (target == null) {
                hint("Could not save the picture");
                return;
            }
            OutputStream out = getContentResolver().openOutputStream(target);
            frame.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.close();
            hint("Saved to Pictures/EverythingMoe");
        } catch (Throwable e) {
            hint("Could not save the picture");
        }
    }

    private void showSettings() {
        final String[] options = {"Double tap seeks " + Extras.seekStep(this) + " seconds",
                "Playback speed", "Zoom and shape", "Equalizer", "Sleep timer",
                "Playback settings"};
        Menus.sheet(this, "Video", options, -1, new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        if (which == 0) {
                            seekStepMenu();
                        } else if (which == 1) {
                            speedMenu();
                        } else if (which == 2) {
                            zoomMenu();
                        } else if (which == 3) {
                            startActivity(new Intent(VideoPlayerActivity.this,
                                    EqualizerActivity.class));
                        } else if (which == 4) {
                            sleepMenu();
                        } else {
                            startActivity(new Intent(VideoPlayerActivity.this,
                                    PlayerSettingsActivity.class));
                        }
                    }
                });
    }

    private void seekStepMenu() {
        final String[] options = {"5 seconds", "10 seconds", "15 seconds", "20 seconds",
                "30 seconds"};
        final int[] steps = {5, 10, 15, 20, 30};
        int current = 1;
        for (int i = 0; i < steps.length; i++) {
            if (steps[i] == Extras.seekStep(this)) {
                current = i;
            }
        }
        Menus.sheet(this, "Double tap seeks", options, current, new Menus.Choice() {
            @Override
            public void picked(int which) {
                Extras.setSeekStep(VideoPlayerActivity.this, steps[which]);
                hint("Double tap seeks " + steps[which] + " seconds");
            }
        });
    }

    // ----------------------------------------------------------------- zoom

    private void zoomMenu() {
        Menus.sheet(this, "Zoom and shape", ZOOM_NAMES, zoomMode, new Menus.Choice() {
            @Override
            public void picked(int index) {
                zoomMode = index;
                pinch = 1f;
                applyZoom();
                hint(ZOOM_NAMES[index]);
            }
        });
    }

    private void applyZoom(int mode) {
        zoomMode = mode;
        pinch = 1f;
        applyZoom();
    }

    private void applyZoom() {
        if (stage == null || surface == null || videoWidth <= 0 || videoHeight <= 0) {
            return;
        }
        int stageWidth = stage.getWidth();
        int stageHeight = stage.getHeight();
        if (stageWidth == 0 || stageHeight == 0) {
            return;
        }
        float byWidth = stageWidth / (float) videoWidth;
        float byHeight = stageHeight / (float) videoHeight;
        float scale;
        switch (zoomMode) {
            case ZOOM_FILL:
                scale = Math.max(byWidth, byHeight);
                break;
            case ZOOM_STRETCH:
                FrameLayout.LayoutParams stretch = (FrameLayout.LayoutParams) surface.getLayoutParams();
                stretch.width = stageWidth;
                stretch.height = stageHeight;
                surface.setLayoutParams(stretch);
                surface.setScaleX(1f);
                surface.setScaleY(1f);
                return;
            case ZOOM_ORIGINAL:
                scale = 1f;
                break;
            default:
                scale = Math.min(byWidth, byHeight);
                break;
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surface.getLayoutParams();
        lp.width = Math.round(videoWidth * scale);
        lp.height = Math.round(videoHeight * scale);
        surface.setLayoutParams(lp);
        surface.setScaleX(pinch);
        surface.setScaleY(pinch);
    }

    // ------------------------------------------------------------------ pip

    private boolean pipAllowed() {
        if (Build.VERSION.SDK_INT < 26) {
            return false;
        }
        try {
            return getPackageManager().hasSystemFeature(
                    PackageManager.FEATURE_PICTURE_IN_PICTURE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // The setting promises that leaving the app shrinks the playing film into a
        // floating window. Only a film that is actually playing goes there; a paused
        // one stays paused on this screen.
        if (!Extras.pipEnabled(this) || !pipAllowed() || isFinishing()
                || isInPictureInPictureModeSafe() || Player.audioOnly) {
            return;
        }
        if (prepared && player != null && player.isPlaying()) {
            enterPip();
        }
    }

    private void enterPip() {
        if (!pipAllowed()) {
            hint("This phone does not do picture in picture");
            return;
        }
        try {
            PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();
            if (videoWidth > 0 && videoHeight > 0) {
                double ratio = (double) videoWidth / (double) videoHeight;
                // Android accepts only ratios between 1:2.39 and 2.39:1.
                if (ratio > 2.39d) {
                    builder.setAspectRatio(new Rational(239, 100));
                } else if (ratio < 1d / 2.39d) {
                    builder.setAspectRatio(new Rational(100, 239));
                } else {
                    builder.setAspectRatio(new Rational(videoWidth, videoHeight));
                }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                builder.setSeamlessResizeEnabled(true);
            }
            enterPictureInPictureMode(builder.build());
        } catch (Throwable e) {
            hint("Picture in picture was refused");
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPip, android.content.res.Configuration config) {
        super.onPictureInPictureModeChanged(inPip, config);
        // In picture in picture the system draws the small window itself; the player keeps
        // its surface, so nothing has to be handed over or taken back.
        showControls(!inPip);
        if (subtitleBox != null) {
            subtitleBox.setVisibility(inPip ? View.GONE : View.VISIBLE);
        }
    }

    // -------------------------------------------------------------- gestures

    private void installGestures() {
        final GestureDetector detector = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
                        if (locked) {
                            hint("Controls locked. Tap the lock to unlock.");
                            return true;
                        }
                        showControls(!controlsVisible);
                        return true;
                    }

                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        if (locked) {
                            return true;
                        }
                        int seconds = Extras.seekStep(VideoPlayerActivity.this);
                        boolean forward = e.getX() > root.getWidth() / 2f;
                        seekBy((forward ? seconds : -seconds) * 1000L);
                        return true;
                    }
                });

        final ScaleGestureDetector pinchDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector scale) {
                        if (locked) {
                            return false;
                        }
                        pinch = Math.max(0.4f, Math.min(3f, pinch * scale.getScaleFactor()));
                        if (surface != null) {
                            surface.setScaleX(pinch);
                            surface.setScaleY(pinch);
                        }
                        return true;
                    }
                });

        scrim.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private float lastX;
            private float lastY;
            private boolean vertical;
            private boolean seeks;
            /** Set by a second finger; nothing else is allowed to move until it lifts. */
            private boolean pinched;
            private int startVolume;
            private float startBrightness;
            private long startPosition;
            private long seekTarget;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (event.getPointerCount() > 1) {
                    // A pinch changes the size of the picture and nothing else: the
                    // finger that stays behind must not turn into a seek or a slide.
                    pinched = true;
                    vertical = false;
                    seeks = false;
                    if (pill != null) {
                        pill.dismiss();
                    }
                }
                pinchDetector.onTouchEvent(event);
                detector.onTouchEvent(event);
                if (locked) {
                    return true;
                }
                if (pinched) {
                    if (event.getActionMasked() == MotionEvent.ACTION_UP
                            || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        pinched = false;
                        scheduleHide();
                    }
                    return true;
                }
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        lastX = downX;
                        lastY = downY;
                        vertical = false;
                        seeks = false;
                        startVolume = audio().getStreamVolume(AudioManager.STREAM_MUSIC);
                        startBrightness = brightness();
                        startPosition = currentPosition();
                        seekTarget = startPosition;
                        handler.removeCallbacks(hide);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getX() - downX;
                        float dy = event.getY() - downY;
                        if (!vertical && !seeks && Math.hypot(dx, dy) < Ui.dp(
                                VideoPlayerActivity.this, 14)) {
                            return true;
                        }
                        if (!seeks && !vertical) {
                            if (Math.abs(dx) > Math.abs(dy)) {
                                seeks = true;
                            } else {
                                vertical = true;
                                // The left half is brightness, the right half is sound.
                                boolean sound = downX > root.getWidth() / 2f;
                                showPill(sound, sound ? volumePercent()
                                        : Math.round(startBrightness * 100));
                            }
                        }
                        if (vertical) {
                            float span = Math.max(1f, root.getHeight() * 0.6f);
                            // Measured from where the finger went down, so the reading
                            // follows the whole slide and not just the last few pixels.
                            float amount = (downY - event.getY()) / span;
                            if (downX > root.getWidth() / 2f) {
                                int max = audio().getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                                int target = Math.round(startVolume + amount * max);
                                audio().setStreamVolume(AudioManager.STREAM_MUSIC,
                                        Math.max(0, Math.min(max, target)), 0);
                                showPill(true, volumePercent());
                            } else {
                                setBrightness(Math.max(0.02f,
                                        Math.min(1f, startBrightness + amount)));
                                showPill(false, Math.round(brightness() * 100));
                            }
                        } else if (seeks) {
                            float span = Math.max(1f, root.getWidth());
                            long total = totalDuration();
                            if (total <= 0) {
                                total = 1;
                            }
                            seekTarget = Math.max(0, Math.min(total,
                                    startPosition + (long) ((event.getX() - downX) / span * total)));
                            hint(MediaFile.clock(seekTarget) + "  /  " + MediaFile.clock(total));
                        }
                        lastY = event.getY();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (seeks) {
                            seekTo(seekTarget);
                        }
                        seeks = false;
                        vertical = false;
                        scheduleHide();
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    /**
     * Puts the pill up on the side away from the finger: the sound pill on the left,
     * the brightness pill on the right, so the hand never covers the reading.
     */
    private void showPill(boolean sound, int percent) {
        if (pill == null) {
            return;
        }
        int gravity = (sound ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) pill.getLayoutParams();
        if (lp.gravity != gravity) {
            lp.gravity = gravity;
            lp.leftMargin = Ui.dp(this, 14);
            lp.rightMargin = Ui.dp(this, 14);
            pill.setLayoutParams(lp);
        }
        pill.show(sound ? PlayerPill.SOUND : PlayerPill.BRIGHTNESS, percent, sound);
    }

    /** The system bars creep back after a swipe or a rebuild; put them away again. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && bars != null) {
            bars.setImmersive(false);
            bars.setImmersive(true);
        }
    }

    private AudioManager audio() {
        return (AudioManager) getSystemService(Context.AUDIO_SERVICE);
    }

    private int volumePercent() {
        AudioManager manager = audio();
        int max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max == 0 ? 0 : manager.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max;
    }

    private float brightness() {
        float value = getWindow().getAttributes().screenBrightness;
        if (value < 0) {
            try {
                value = android.provider.Settings.System.getInt(getContentResolver(),
                        android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
            } catch (Throwable ignored) {
                value = 0.5f;
            }
        }
        // Reading back after a manual change returns the last value set.
        return currentBrightness >= 0 ? currentBrightness : value;
    }

    private float currentBrightness = -1f;

    private void setBrightness(float value) {
        currentBrightness = value;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = Math.max(0.01f, Math.min(1f, value));
        getWindow().setAttributes(lp);
    }

    // -------------------------------------------------------------- controls

    private void showControls(boolean show) {
        controlsVisible = show;
        topBar.setVisibility(show ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(show ? View.VISIBLE : View.GONE);
        toolsScroll.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            scheduleHide();
        } else {
            handler.removeCallbacks(hide);
        }
    }

    private void scheduleHide() {
        handler.removeCallbacks(hide);
        // The bars stay while the file is paused: nothing is playing that the picture
        // would want the whole screen for.
        boolean still = player == null || !player.isPlaying();
        if (controlsVisible && !still) {
            handler.postDelayed(hide, HIDE_AFTER);
        }
    }

    private void rotate() {
        int orientation = getRequestedOrientation();
        if (orientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                || orientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            hint("Portrait");
        } else if (isLandscape()) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            hint("Portrait");
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            hint("Landscape");
        }
    }

    private boolean isLandscape() {
        return getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    private void speedMenu() {
        final float[] speeds = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f};
        String[] names = new String[speeds.length];
        for (int i = 0; i < speeds.length; i++) {
            names[i] = speeds[i] + "x";
        }
        int selected = 3;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - Player.speed) < 0.01f) {
                selected = i;
            }
        }
        Menus.sheet(this, "Playback speed", names, selected, new Menus.Choice() {
            @Override
            public void picked(int index) {
                setSpeed(speeds[index]);
                hint("Speed " + speeds[index] + "x");
            }
        });
    }

    private void setSpeed(float speed) {
        Player.speed = speed;
        Extras.setPlaybackSpeed(this, speed);
        if (Player.audioOnly) {
            Engine.get(this).setSpeed(speed);
            return;
        }
        try {
            if (player != null && prepared) {
                player.setSpeed(speed);
            }
        } catch (Throwable e) {
            hint("This phone cannot change the speed of this file");
        }
    }

    private void moreMenu() {
        final List<String> options = new ArrayList<String>();
        options.add(MediaItem.favourite(this, item) ? "Remove from favourites"
                : "Add to favourites");
        options.add("Equalizer");
        options.add("Sleep timer");
        options.add("Take a screenshot");
        options.add("Play the sound only");
        options.add("Share");
        options.add("Details");
        Menus.sheet(this, item.title, options.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        switch (which) {
                            case 0:
                                MediaItem.setFavourite(VideoPlayerActivity.this, item,
                                        !MediaItem.favourite(VideoPlayerActivity.this, item));
                                hint(MediaItem.favourite(VideoPlayerActivity.this, item)
                                        ? "Kept in favourites" : "Removed from favourites");
                                break;
                            case 1:
                                startActivity(new Intent(VideoPlayerActivity.this,
                                        EqualizerActivity.class));
                                break;
                            case 2:
                                sleepMenu();
                                break;
                            case 3:
                                screenshot();
                                break;
                            case 4:
                                fallbackToAudio("Sound only");
                                break;
                            case 5:
                                MediaFiles.share(VideoPlayerActivity.this, item);
                                break;
                            default:
                                Menus.message(VideoPlayerActivity.this, "Details",
                                        MediaFiles.describe(item));
                                break;
                        }
                    }
                });
    }
    /** True while the film waits behind another screen, so coming back resumes it. */
    private boolean pausedByLeaving;

    public void onConfigurationChanged(android.content.res.Configuration configuration) {
        super.onConfigurationChanged(configuration);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                applyZoom();
            }
        }, 120);
    }

    private boolean isInPictureInPictureModeSafe() {
        if (Build.VERSION.SDK_INT < 24) {
            return false;
        }
        try {
            return isInPictureInPictureMode();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (Player.audioOnly) {
            return;
        }
        // Background sound: hand the file to the engine and let the screen go, but only
        // when the phone can keep the sound running and background play is on.
        if ((Extras.backgroundPlayback(this) || backgroundPlay) && pausedByLeaving
                && !isFinishing() && !isChangingConfigurations()
                && !isInPictureInPictureModeSafe()) {
            long at = currentPosition();
            releasePlayer();
            Player.audioOnly = true;
            Engine engine = Engine.get(this);
            engine.attach(this);
            Player.kind = Player.VIDEO;
            engine.playForVideo(item, at);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        // Settings changed in the equalizer while the film waited behind it.
        if (equalizer != null) {
            AudioFx.apply(equalizer, bassBoost, virtualizer, reverb, loudness);
        }
        if (Player.audioOnly) {
            return;
        }
        if (pausedByLeaving && prepared && player != null) {
            pausedByLeaving = false;
            if (!Player.playing) {
                resume();
            }
        }
    }

    // --------------------------------------------------------------- effects

    /** The equalizer on the film's own sound, so music and films sound the same. */
    private void attachEffects() {
        releaseEffects();
        try {
            audioSession = player.audioSession();
            if (audioSession == 0) {
                return;
            }
            AudioFx settings = AudioFx.load(this);
            equalizer = new Equalizer(0, audioSession);
            bassBoost = new BassBoost(0, audioSession);
            virtualizer = new Virtualizer(0, audioSession);
            reverb = new PresetReverb(0, audioSession);
            if (Build.VERSION.SDK_INT >= 19) {
                loudness = new LoudnessEnhancer(audioSession);
            }
            AudioFx.apply(equalizer, bassBoost, virtualizer, reverb, loudness);
        } catch (Throwable ignored) {
            // Without effects the film plays plainly, which is still a film.
        }
    }

    private void releaseEffects() {
        releaseOne(equalizer);
        releaseOne(bassBoost);
        releaseOne(virtualizer);
        releaseOne(reverb);
        if (loudness != null) {
            try {
                loudness.release();
            } catch (Throwable ignored) {
            }
            loudness = null;
        }
        equalizer = null;
        bassBoost = null;
        virtualizer = null;
        reverb = null;
    }

    private void releaseOne(android.media.audiofx.AudioEffect effect) {
        if (effect != null) {
            try {
                effect.setEnabled(false);
                effect.release();
            } catch (Throwable ignored) {
            }
        }
    }

    // -------------------------------------------------------------- lifecycle

    /** Keeps the sound of a file whose picture could not be shown at all. */
    private void fallbackToAudio(String why) {
        releasePlayer();
        Player.audioOnly = true;
        if (surface != null) {
            surface.setVisibility(View.GONE);
        }
        hint(why + ". Playing the sound instead.");
        Engine engine = Engine.get(this);
        engine.attach(this);
        engine.playForVideo(item, startAt);
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    private void saveProgressNow() {
        if (item != null) {
            MediaItem.saveProgress(this, item, currentPosition(), totalDuration());
        }
    }

    private void releasePlayer() {
        releaseEffects();
        ExoPicture old = player;
        player = null;
        prepared = false;
        clearEmbeddedCues();
        if (old != null) {
            old.release();
        }
    }

    private int paintedTheme;

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        saveProgressNow();
        saveSubtitleMemory();
        Engine.get(this).detach(this);
        soundDecodeToken++;
        soundDecoding = false;
        soundDecodeOrdinal = -1;
        Sounds.cancelAll();
        releasePlayer();
        clearDecodedSound();
        if (Player.current != null && Player.current.key().equals(item.key())) {
            Player.playing = false;
        }
        if (Player.audioOnly) {
            Player.audioOnly = false;
        }
        Playing.update(this);
        super.onDestroy();
    }

    @Override
    public void finish() {
        super.finish();
    }

    @Override
    public void onBackPressed() {
        if (locked) {
            locked = false;
            showControls(true);
            return;
        }
        if (isInPictureInPictureModeSafe()) {
            finish();
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------- engine callbacks

    @Override
    public void onAudioFinished() {
        Player.playing = false;
        updatePlayGlyph();
        showControls(true);
    }

    @Override
    public void onAudioError(String message) {
        hint(message);
    }

    @Override
    public void onAudioProgress(long position, long duration) {
        if (!Player.audioOnly) {
            return;
        }
        long total = totalDuration();
        if (total > 0) {
            seekBar.setProgress((int) Math.min(1000, position * 1000 / total));
        }
        clock.setText(MediaFile.clock(position));
        renderSubtitles(position);
    }
}
