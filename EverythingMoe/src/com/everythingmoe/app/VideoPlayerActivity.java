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
import android.media.MediaPlayer;
import android.media.PlaybackParams;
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
 * The video player: the picture itself with MediaPlayer under it, and everything around it
 * built from the app's own pieces. Gestures on the picture handle brightness, volume and
 * seeking; the bar above and below carries the rest.
 */
public class VideoPlayerActivity extends Activity implements
        MediaPlayer.OnPreparedListener, MediaPlayer.OnCompletionListener,
        MediaPlayer.OnErrorListener, MediaPlayer.OnVideoSizeChangedListener,
        MediaPlayer.OnInfoListener, Engine.Screen {

    private static final int PICK_SUBTITLE = 7301;
    private static final long HIDE_AFTER = 3800;

    private MediaPlayer player;
    private SurfaceSlab surface;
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
    private SurfaceCodec codecPlayer;
    private boolean usingCodec;
    private PlayerPill pill;
    private SystemBars bars;
    /** Set once the codec path has been tried for this file, so a failure cannot loop. */
    private boolean triedCodec;
    private TextView subtitleView;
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

    private Subtitles subtitles;
    private long subtitleOffset;
    /** 0 small, 1 normal, 2 large, 3 very large; kept so the panel shows the current one. */
    private int subtitleSize = 1;
    private int subtitleTrack = -1;
    private int audioTrack = -1;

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
    private static final int TOOL_NIGHT = 1;
    private static final int TOOL_CUSTOM = 2;
    private static final int TOOL_SHUFFLE = 3;
    private static final int TOOL_LOOP = 4;
    private static final int TOOL_MUTE = 5;
    private static final int TOOL_SLEEP = 6;
    private static final int TOOL_AB = 7;
    private static final int TOOL_EFFECT = 8;
    private static final int TOOL_SPEED = 9;
    private static final int TOOL_SHOT = 10;
    private static final int TOOL_BACKGROUND = 11;
    private static final int TOOL_ROTATE = 12;
    private static final int TOOL_SUBTITLES = 13;
    private static final int TOOL_PIP = 14;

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
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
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
    }

    /**
     * Some files in the phone's index survive after their data went missing, and the
     * media service spends a very long time on them. Only files whose box header reads
     * back from storage as the index says are handed to the player.
     */
    private boolean readable() {
        if (item.path == null || item.path.length() == 0) {
            return true;
        }
        java.io.File file = new java.io.File(item.path);
        if (!file.exists() || file.length() <= 0) {
            return false;
        }
        java.io.RandomAccessFile reader = null;
        try {
            reader = new java.io.RandomAccessFile(file, "r");
            if (reader.length() < 16) {
                return false;
            }
            byte[] head = new byte[12];
            reader.readFully(head);
            String box = new String(head, 4, 4, "ISO-8859-1");
            return "ftyp".equals(box) || "moov".equals(box) || "moof".equals(box)
                    || "mdat".equals(box) || "RIFF".equals(box) || "ID3".equals(box);
        } catch (Throwable e) {
            return false;
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Throwable ignored) {
                }
            }
        }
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
        surface = new SurfaceSlab(this);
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

        subtitleView = new TextView(this);
        subtitleView.setTextColor(Color.WHITE);
        subtitleView.setTextSize(15f);
        subtitleView.setGravity(Gravity.CENTER);
        subtitleView.setShadowLayer(4f, 0f, 2f, Color.BLACK);
        subtitleView.setPadding(Ui.dp(this, 18), Ui.dp(this, 6), Ui.dp(this, 18), Ui.dp(this, 6));
        FrameLayout.LayoutParams subtitleLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        subtitleLp.bottomMargin = Ui.dp(this, 96);
        root.addView(subtitleView, subtitleLp);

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
        TextView chipText = Ui.label(this, "Locked", 11f, Color.WHITE, false);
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

        topBar.addView(iconButton(PlayerIcons.NOTE, "Audio effect", 40,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openAudioEffect();
                    }
                }));
        topBar.addView(iconButton(PlayerIcons.SUBTITLE, "Subtitles", 40,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        subtitleMenu();
                    }
                }));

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
        clock = Ui.label(this, "0:00", 11f, Color.WHITE, false);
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
        PlayerIcons.IconView icon = new PlayerIcons.IconView(this, toolIcon(id), Color.WHITE);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(Ui.dp(this, 21),
                Ui.dp(this, 21));
        iconLp.gravity = Gravity.CENTER;
        disc.addView(icon, iconLp);
        cell.addView(disc, new LinearLayout.LayoutParams(side, side));

        TextView label = Ui.label(this, toolName(id), 10f, 0xE6FFFFFF, false);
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

    private static int toolIcon(int id) {
        switch (id) {
            case TOOL_NIGHT:
                return PlayerIcons.MOON;
            case TOOL_CUSTOM:
                return PlayerIcons.PENCIL;
            case TOOL_SHUFFLE:
                return PlayerIcons.SHUFFLE;
            case TOOL_LOOP:
                return PlayerIcons.LOOP;
            case TOOL_MUTE:
                return PlayerIcons.MUTE;
            case TOOL_SLEEP:
                return PlayerIcons.TIMER;
            case TOOL_AB:
                return PlayerIcons.AB;
            case TOOL_EFFECT:
                return PlayerIcons.EQUALIZER;
            case TOOL_SPEED:
                return PlayerIcons.SPEED;
            case TOOL_SHOT:
                return PlayerIcons.CAMERA;
            case TOOL_BACKGROUND:
                return PlayerIcons.BACKGROUND;
            case TOOL_ROTATE:
                return PlayerIcons.ROTATE;
            case TOOL_SUBTITLES:
                return PlayerIcons.SUBTITLE;
            default:
                return PlayerIcons.PIP;
        }
    }

    private static String toolName(int id) {
        switch (id) {
            case TOOL_NIGHT:
                return "Night mode";
            case TOOL_CUSTOM:
                return "Customise";
            case TOOL_SHUFFLE:
                return "Shuffle";
            case TOOL_LOOP:
                return "Loop";
            case TOOL_MUTE:
                return "Mute";
            case TOOL_SLEEP:
                return "Sleep timer";
            case TOOL_AB:
                return "A-B repeat";
            case TOOL_EFFECT:
                return "Audio effect";
            case TOOL_SPEED:
                return "Speed";
            case TOOL_SHOT:
                return "Screenshot";
            case TOOL_BACKGROUND:
                return "Background";
            case TOOL_ROTATE:
                return "Rotate";
            case TOOL_SUBTITLES:
                return "Subtitles";
            default:
                return "Pop-up";
        }
    }

    private void refreshTools() {
        for (int i = 0; i < tools.size(); i++) {
            Tool tool = tools.get(i);
            int icon = toolIcon(tool.id);
            String name = toolName(tool.id);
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
            tool.disc.setBackground(Ui.rounded(this, on ? 0x4D7BD88F : 0x33000000,
                    on ? 0xB37BD88F : 0x33FFFFFF, 22f));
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
            MediaPlayer track = player;
            track.setVolume(value ? 0f : 1f, value ? 0f : 1f);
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
        final String hwPlus = SurfaceCodec.describe(item.path, false);
        final String software = SurfaceCodec.describe(item.path, true);
        String[] names = {"HW decoder   platform player",
                hwPlus == null ? "HW+ decoder   not for this file" : "HW+ decoder   " + hwPlus,
                software == null ? "SW decoder   not for this file" : "SW decoder   " + software};
        Menus.sheet(this, "Select decoder", names, Extras.playerDecoder(this),
                new Menus.Choice() {
                    @Override
                    public void picked(int index) {
                        if (index == 1 && hwPlus == null) {
                            hint("No hardware codec of its own for this file");
                            return;
                        }
                        if (index == 2 && software == null) {
                            hint("No software decoder for this file");
                            return;
                        }
                        Extras.setPlayerDecoder(VideoPlayerActivity.this, index);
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
            names[i] = toolName(ids[i]) + (isToolHidden(ids[i]) ? "   hidden" : "");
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
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < hiddenTools.size(); i++) {
            if (i > 0) {
                list.append(',');
            }
            list.append(hiddenTools.get(i).intValue());
        }
        Extras.setHiddenTools(this, list.toString());
    }

    private void loadHiddenTools() {
        hiddenTools.clear();
        String saved = Extras.hiddenTools(this);
        if (saved == null || saved.isEmpty()) {
            return;
        }
        String[] parts = saved.split(",");
        for (int i = 0; i < parts.length; i++) {
            try {
                hiddenTools.add(Integer.valueOf(Integer.parseInt(parts[i].trim())));
            } catch (NumberFormatException ignored) {
            }
        }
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

    // ----------------------------------------------------- the codec picture

    /** Opens the picture through a MediaCodec decoder; false when that is not possible. */
    private boolean startCodec(boolean software) {
        if (item.path == null || item.path.length() == 0) {
            return false;
        }
        if (!SurfaceCodec.supported(item.path, software)) {
            return false;
        }
        Engine engine = Engine.get(this);
        engine.attach(this);
        engine.pictureOwnsQueue = true;
        engine.playForVideo(item, startAt);
        usingCodec = true;
        codecPlayer = new SurfaceCodec();
        codecPlayer.start(item.path, surface.getHolder().getSurface(), software, startAt,
                engine, new SurfaceCodec.Listener() {
                    @Override
                    public void onSize(int width, int height, int rotation) {
                        videoWidth = width;
                        videoHeight = height;
                        if (width > 0 && height > 0) {
                            item.width = width;
                            item.height = height;
                        }
                        prepared = true;
                        Player.duration = codecPlayer.durationMs() > 0
                                ? codecPlayer.durationMs() : item.duration;
                        if (totalView != null) {
                            totalView.setText(MediaFile.clock(Player.duration));
                        }
                        applyZoom();
                    }

                    @Override
                    public void onFirstFrame() {
                        prepared = true;
                        Player.playing = true;
                        updatePlayGlyph();
                    }

                    @Override
                    public void onEnded() {
                        if (Player.repeat == Player.REPEAT_ONE) {
                            seekTo(0);
                        } else {
                            // The decoder reached the end: hold the last frame rather than
                            // walking the queue, which the sound engine would also do.
                            Player.playing = false;
                            codecPlayer.pause(true);
                            updatePlayGlyph();
                            showControls(true);
                            hint("End of the file");
                        }
                    }

                    @Override
                    public void onFailed(String why) {
                        usingCodec = false;
                        triedCodec = true;
                        Extras.setPlayerDecoder(VideoPlayerActivity.this, 0);
                        decoderBadge.setText("HW");
                        releaseCodec();
                        hint(why + ". Using the HW decoder.");
                        startPlayer();
                    }
                });
        Player.playing = true;
        prepared = true;
        updatePlayGlyph();
        handler.removeCallbacks(tick);
        handler.post(tick);
        Playing.start(this);
        return true;
    }

    private void releaseCodec() {
        Engine.get(this).pictureOwnsQueue = false;
        SurfaceCodec old = codecPlayer;
        codecPlayer = null;
        usingCodec = false;
        if (old != null) {
            old.release();
        }
    }

    private void startPlayer() {
        if (player != null || usingCodec) {
            return;
        }
        if (!surface.getHolder().getSurface().isValid()) {
            return;
        }
        int chosen = Extras.playerDecoder(this);
        if (chosen != 0) {
            if (startCodec(chosen == 2)) {
                return;
            }
            Extras.setPlayerDecoder(this, 0);
            decoderBadge.setText("HW");
            hint(chosen == 2 ? "No software decoder for this file"
                    : "No HW+ decoder for this file");
        }
        // WebM is a container the platform player opens but often cannot draw: it reads
        // the length and walks the clock while the screen stays black. The codec path
        // decodes the frame itself, so a WebM file starts there.
        if (chosen == 0 && !triedCodec && isWebm(item.path)
                && SurfaceCodec.supported(item.path, false)) {
            triedCodec = true;
            if (startCodec(false)) {
                decoderBadge.setText("HW+");
                return;
            }
        }
        try {
            player = new MediaPlayer();
            player.setOnPreparedListener(this);
            player.setOnCompletionListener(this);
            player.setOnErrorListener(this);
            player.setOnVideoSizeChangedListener(this);
            player.setOnInfoListener(this);
            // The data source and the picture have to be in place before the phone is
            // asked to open the file; setting either one after that races the decoder.
            if (item.path != null && item.path.length() > 0) {
                player.setDataSource(item.path);
            } else {
                player.setDataSource(this, item.uri);
            }
            player.setDisplay(surface.getHolder());
            player.prepareAsync();
            player.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build());
        } catch (Throwable e) {
            fallbackToAudio("This video cannot be shown here");
        }
    }

    private boolean isWebm(String path) {
        return path != null && path.toLowerCase(java.util.Locale.US).endsWith(".webm");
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
    public void onPrepared(MediaPlayer mp) {
        prepared = true;
        videoWidth = mp.getVideoWidth();
        videoHeight = mp.getVideoHeight();
        if (item.duration <= 0) {
            item.duration = mp.getDuration();
        }
        Player.duration = mp.getDuration();
        TextView total = (TextView) findTag("total");
        if (total != null) {
            total.setText(MediaFile.clock(Player.duration));
        }
        applyZoom();
        attachEffects();
        if (pendingSeek >= 0) {
            mp.seekTo((int) pendingSeek);
            pendingSeek = -1;
        } else if (startAt > 1000) {
            mp.seekTo((int) startAt);
        }
        try {
            mp.setPlaybackParams(speedParams(Player.speed));
        } catch (Throwable ignored) {
            // Slideshows have no audio track to retime; they simply play at normal speed.
        }
        mp.start();
        Player.playing = true;
        updatePlayGlyph();
        handler.removeCallbacks(tick);
        handler.post(tick);
        scheduleHide();
        Playing.start(this);
    }

    private PlaybackParams speedParams(float speed) {
        PlaybackParams params = new PlaybackParams();
        params.setSpeed(speed);
        params.setPitch(1f);
        return params;
    }

    @Override
    public void onVideoSizeChanged(MediaPlayer mp, int width, int height) {
        videoWidth = width;
        videoHeight = height;
        if (width > 0 && height > 0) {
            item.width = width;
            item.height = height;
        }
        applyZoom();
    }

    @Override
    public boolean onInfo(MediaPlayer mp, int what, int extra) {
        // A file whose picture the phone cannot decode still has sound worth hearing.
        if (what == MediaPlayer.MEDIA_INFO_VIDEO_TRACK_LAGGING) {
            return true;
        }
        if (what == MediaPlayer.MEDIA_INFO_UNSUPPORTED_SUBTITLE) {
            hint("This phone cannot draw that subtitle track");
            return true;
        }
        return false;
    }

    @Override
    public boolean onError(MediaPlayer mp, int what, int extra) {
        long at = currentPosition();
        releasePlayer();
        // The platform player refuses whole containers it has no parser for - WebM with
        // VP9 and Opus among them. The codec path reads the file itself, so it gets one
        // chance to show the picture before the player gives up on it.
        if (!triedCodec && SurfaceCodec.supported(item.path, false)) {
            triedCodec = true;
            startAt = at;
            if (startCodec(false)) {
                decoderBadge.setText("HW+");
                return true;
            }
        }
        fallbackToAudio("This phone cannot play the picture");
        return true;
    }

    /** Keeps the sound of a file whose picture the phone cannot decode. */
    private void fallbackToAudio(String why) {
        releasePlayer();
        Player.audioOnly = true;
        usingCodec = false;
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

    @Override
    public void onCompletion(MediaPlayer mp) {
        Player.playing = false;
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
        Playing.update(this);
    }

    private void switchTo(MediaItem next) {
        saveProgressNow();
        item = next;
        Player.current = next;
        startAt = 0;
        triedCodec = false;
        prepared = false;
        releasePlayer();
        subtitles = null;
        subtitleView.setText("");
        titleView.setText(next.title);
        TextView total = (TextView) findTag("total");
        if (total != null) {
            total.setText(MediaFile.clock(next.duration));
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
        if (usingCodec) {
            if (Player.playing) {
                pause();
            } else {
                resume();
            }
            return;
        }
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
        if (usingCodec && codecPlayer != null) {
            codecPlayer.pause(true);
            Engine.get(this).pauseForUser();
        }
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
        if (usingCodec && codecPlayer != null) {
            codecPlayer.pause(false);
            Engine engine = Engine.get(this);
            engine.resume();
            Player.playing = true;
            updatePlayGlyph();
            scheduleHide();
            Playing.update(this);
            return;
        }
        if (player != null && prepared) {
            player.start();
            Player.playing = true;
            updatePlayGlyph();
            scheduleHide();
            Playing.update(this);
        }
    }

    private long currentPosition() {
        if (usingCodec && codecPlayer != null) {
            return codecPlayer.positionMs();
        }
        if (Player.audioOnly) {
            return Engine.get(this).position();
        }
        try {
            return player != null && prepared ? player.getCurrentPosition() : startAt;
        } catch (Throwable e) {
            return 0;
        }
    }

    private long totalDuration() {
        if (usingCodec && codecPlayer != null && codecPlayer.durationMs() > 0) {
            return codecPlayer.durationMs();
        }
        if (Player.audioOnly) {
            long at = Engine.get(this).duration();
            return at > 0 ? at : Math.max(Player.duration, item.duration);
        }
        try {
            return player != null && prepared ? player.getDuration() : item.duration;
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
        if (usingCodec && codecPlayer != null) {
            codecPlayer.seekTo(millis);
            Engine.get(this).seekTo(millis);
        } else if (Player.audioOnly) {
            Engine.get(this).seekTo(millis);
        } else if (player != null && prepared) {
            player.seekTo((int) millis);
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
        clock.setText(MediaFile.clock(at));
        if (seekBar != null && total > 0) {
            seekBar.setProgress((int) Math.min(1000, at * 1000 / total));
        }
        updateSubtitles(at);
        if (SleepTimer.running()) {
            titleView.setText(item.title + "  \u00b7  " + SleepTimer.label());
        }
    }

    // ------------------------------------------------------------- subtitles

    private void loadSubtitles() {
        File sidecar = null;
        if (Player.subtitleKey != null && Player.subtitleKey.length() > 0) {
            File picked = new File(Player.subtitleKey);
            if (picked.exists()) {
                sidecar = picked;
            }
        }
        if (sidecar == null) {
            sidecar = Subtitles.sidecar(item);
        }
        if (sidecar != null) {
            subtitles = Subtitles.load(sidecar);
        }
    }

    private void updateSubtitles(long at) {
        if (subtitles == null || subtitleTrack >= 0) {
            if (subtitleTrack >= 0) {
                subtitleView.setText("");
            }
            return;
        }
        String text = subtitles.at(at + subtitleOffset);
        if (text == null) {
            if (subtitleView.getText().length() > 0) {
                subtitleView.setText("");
            }
            return;
        }
        if (!text.equals(subtitleView.getText().toString())) {
            subtitleView.setText(text);
        }
    }

    // ---------------------------------------------------------------- tracks

    private List<String> audioTracks() {
        List<String> names = new ArrayList<String>();
        if (player == null || !prepared) {
            return names;
        }
        try {
            MediaPlayer.TrackInfo[] all = player.getTrackInfo();
            for (MediaPlayer.TrackInfo info : all) {
                if (info.getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                    android.media.MediaFormat format = info.getFormat();
                    String language = info.getLanguage();
                    String label = language == null || language.length() == 0
                            || "und".equals(language) ? "Track " + (names.size() + 1)
                            : language.toUpperCase(Locale.US);
                    if (format != null && format.containsKey(
                            android.media.MediaFormat.KEY_CHANNEL_COUNT)) {
                        label += "  \u00b7  " + format.getInteger(
                                android.media.MediaFormat.KEY_CHANNEL_COUNT) + " channels";
                    }
                    names.add(label);
                }
            }
        } catch (Throwable ignored) {
        }
        return names;
    }

    private void trackMenu() {
        final List<Integer> audioIndices = new ArrayList<Integer>();
        final List<String> names = new ArrayList<String>();
        final List<Integer> subtitleIndices = new ArrayList<Integer>();
        try {
            if (player != null && prepared) {
                MediaPlayer.TrackInfo[] all = player.getTrackInfo();
                for (int i = 0; i < all.length; i++) {
                    int type = all[i].getTrackType();
                    if (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                        audioIndices.add(i);
                        String language = all[i].getLanguage();
                        names.add("Sound: " + (language == null || "und".equals(language)
                                ? "track " + audioIndices.size() : language.toUpperCase(Locale.US)));
                    } else if (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE) {
                        subtitleIndices.add(i);
                        String language = all[i].getLanguage();
                        names.add("Subtitle: " + (language == null || "und".equals(language)
                                ? "track " + subtitleIndices.size()
                                : language.toUpperCase(Locale.US)));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (names.isEmpty()) {
            Toast.makeText(this, "This file keeps its tracks to itself", Toast.LENGTH_SHORT).show();
            return;
        }
        Menus.sheet(this, "Tracks", names.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        try {
                            int audioAt = audioIndices.indexOf(which);
                            if (audioAt >= 0) {
                                player.selectTrack(audioIndices.get(audioAt));
                                audioTrack = audioIndices.get(audioAt);
                                hint("Sound switched");
                                return;
                            }
                            int subtitleAt = subtitleIndices.indexOf(which);
                            if (subtitleAt >= 0) {
                                if (subtitleTrack == subtitleIndices.get(subtitleAt)) {
                                    player.selectTrack(-1);
                                    subtitleTrack = -1;
                                } else {
                                    player.selectTrack(subtitleIndices.get(subtitleAt));
                                    subtitleTrack = subtitleIndices.get(subtitleAt);
                                }
                                hint("Subtitle switched");
                            }
                        } catch (Throwable e) {
                            hint("This phone refused that track");
                        }
                    }
                });
    }

    private void subtitleMenu() {
        final List<String> options = new ArrayList<String>();
        options.add("Turn subtitles off");
        options.add("Load a subtitle file");
        options.add("Subtitle timing: " + (subtitleOffset == 0 ? "in step"
                : String.format(Locale.US, "%+.1fs", subtitleOffset / 1000f)));
        options.add("Subtitle size");
        if (subtitles != null) {
            options.add("Loaded: " + subtitles.name);
        }
        Menus.sheet(this, "Subtitles", options.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        if (which == 0) {
                            subtitles = null;
                            subtitleView.setText("");
                            if (player != null && prepared && subtitleTrack >= 0) {
                                try {
                                    player.selectTrack(-1);
                                } catch (Throwable ignored) {
                                }
                                subtitleTrack = -1;
                            }
                        } else if (which == 1) {
                            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .setType("*/*")
                                    .addCategory(Intent.CATEGORY_OPENABLE), PICK_SUBTITLE);
                        } else if (which == 2) {
                            timingMenu();
                        } else if (which == 3) {
                            sizeMenu();
                        }
                    }
                });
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
                float[] sizes = {12f, 15f, 19f, 24f};
                subtitleView.setTextSize(sizes[subtitleSize]);
            }
        });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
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
        File saved = MediaFiles.importSubtitle(this, item, uri);
        if (saved == null) {
            Toast.makeText(this, "Could not copy that subtitle here", Toast.LENGTH_SHORT).show();
            return;
        }
        Player.subtitleKey = saved.getAbsolutePath();
        subtitles = Subtitles.load(saved);
        hint("Subtitle loaded: " + saved.getName());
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

    private void enterPip() {
        if (!pipAllowed()) {
            hint("This phone does not do picture in picture");
            return;
        }
        try {
            PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();
            if (videoWidth > 0 && videoHeight > 0) {
                builder.setAspectRatio(new Rational(videoWidth, videoHeight));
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
        // In picture in picture the system draws the small window itself through the
        // player, so the slab has to let go of its buffer and take it back on the way out.
        if (surface != null) {
            surface.setQuiet(inPip);
            if (inPip) {
                surface.releaseBuffer();
            } else {
                surface.drawSlab();
            }
        }
        showControls(!inPip);
        subtitleView.setVisibility(inPip ? View.GONE : View.VISIBLE);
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
        if (controlsVisible) {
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
                player.setPlaybackParams(speedParams(speed));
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
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Video")
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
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
                })
                .show();
    }

    private void seekStepMenu() {
        final String[] options = {"5 seconds", "10 seconds", "15 seconds", "20 seconds",
                "30 seconds"};
        final int[] steps = {5, 10, 15, 20, 30};
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Double tap seeks")
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Extras.setSeekStep(VideoPlayerActivity.this, steps[which]);
                        hint("Double tap seeks " + steps[which] + " seconds");
                    }
                })
                .show();
    }

    // --------------------------------------------------------------- effects

    /** The equalizer on the video's own sound, so music and films sound the same. */
    private void attachEffects() {
        releaseEffects();
        try {
            audioSession = player.getAudioSessionId();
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

    private void saveProgressNow() {
        if (item != null) {
            MediaItem.saveProgress(this, item, currentPosition(), totalDuration());
        }
    }

    private void releasePlayer() {
        releaseEffects();
        releaseCodec();
        MediaPlayer old = player;
        player = null;
        prepared = false;
        if (old != null) {
            try {
                old.stop();
            } catch (Throwable ignored) {
            }
            try {
                old.release();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (Player.audioOnly) {
            // Sound-only playback is the music engine's business; it keeps playing.
            return;
        }
        if (!isInPictureInPictureModeSafe()) {
            if (usingCodec && codecPlayer != null && Player.playing) {
                pause();
                pausedByLeaving = true;
            }
            if (player != null && prepared && player.isPlaying()) {
                player.pause();
                pausedByLeaving = true;
                Player.playing = false;
            }
            saveProgressNow();
            Playing.update(this);
        }
    }

    private boolean pausedByLeaving;

    @Override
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
        if (!usingCodec && (Extras.backgroundPlayback(this) || backgroundPlay) && pausedByLeaving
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
        if (pausedByLeaving && usingCodec) {
            pausedByLeaving = false;
            if (!Player.playing) {
                resume();
            }
            return;
        }
        if (pausedByLeaving && prepared && player != null) {
            pausedByLeaving = false;
            if (!Player.playing) {
                player.start();
                Player.playing = true;
                updatePlayGlyph();
            }
        }
    }

    private int paintedTheme;

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        saveProgressNow();
        Engine.get(this).detach(this);
        releasePlayer();
        if (surface != null) {
            surface.releaseBuffer();
        }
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
        if (surface != null) {
            surface.releaseBuffer();
        }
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
        updateSubtitles(position);
    }
}
