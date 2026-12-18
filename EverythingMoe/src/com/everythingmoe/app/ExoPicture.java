package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Looper;
import android.view.SurfaceHolder;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.RendererCapabilities;
import androidx.media3.exoplayer.RendererConfiguration;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.exoplayer.text.SubtitleDecoderFactory;
import androidx.media3.exoplayer.text.TextOutput;
import androidx.media3.exoplayer.text.TextRenderer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.trackselection.FixedTrackSelection;
import androidx.media3.exoplayer.trackselection.TrackSelector;
import androidx.media3.exoplayer.trackselection.TrackSelectorResult;
import androidx.media3.exoplayer.upstream.BandwidthMeter;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The picture, drawn by Media3's ExoPlayer.
 *
 * <p>The platform player only opens the containers its own extractor knows about, which is
 * why WebM, Matroska, AVI and FLV arrived with sound and no picture. ExoPlayer carries its
 * own extractors for those containers and its own decoder fallback, so the same file now
 * reaches the screen. Everything around the picture - the bars, the gestures, the queue -
 * is still the app's own.
 */
final class ExoPicture implements Player.Listener, TextOutput {

    /** What the player screen wants to know about the picture. */
    interface Listener {
        /** The file is open: its length is known and the first frame is on its way. */
        void onReady(long durationMs);

        /** The picture's shape, once the file has been read. */
        void onSize(int width, int height);

        /** The file played to its end. */
        void onEnded();

        /** The file cannot be played here, with a reason fit for the screen. */
        void onFailed(String why, boolean unreadable);

        /** A line of subtitle lane 0 or 1 (inside the file), or null for none. */
        void onCues(int lane, String text);

        /** A picture cue from inside the file on that lane, or null. */
        void onCueBitmap(int lane, Bitmap bitmap);

        /** The list of tracks the file carries was read or the one playing changed. */
        void onTracks();
    }

    /** One track of the file, ready to be offered in the tracks menu. */
    static final class Choice {
        final TrackGroup group;
        final int index;
        final int type;
        final String name;
        /** Position of an audio track in the file, for FFmpeg's 0:a:N selector. */
        final int audioOrdinal;

        Choice(TrackGroup group, int index, int type, String name) {
            this(group, index, type, name, -1);
        }

        Choice(TrackGroup group, int index, int type, String name, int audioOrdinal) {
            this.group = group;
            this.index = index;
            this.type = type;
            this.name = name;
            this.audioOrdinal = audioOrdinal;
        }
    }

    private ExoPlayer player;
    private Listener listener;
    private boolean software;
    private float speed = 1f;
    private float volume = 1f;
    private boolean playWhenReady = true;
    private boolean ended;
    private boolean chosenSound;
    private boolean audioDisabled;
    private boolean audioBlocked;
    private int blockedAudioOrdinal = -1;
    private Context context;
    /** Text and picture shown by each of the two text renderers. */
    private final String[] laneText = new String[2];
    private final Bitmap[] laneBitmap = new Bitmap[2];
    /** Selector that gives the second text renderer its own subtitle track. */
    private DualTrackSelector trackSelector;
    /** Toggled so each subtitle change makes the track selection parameters differ. */
    private boolean textToggle;

    /** A sound file heard with the picture when the film's own track cannot be decoded. */
    private ExoPlayer outPlayer;
    private androidx.media3.common.MediaItem soundFile;
    private boolean mutedOutside;

    /**
     * Opens a file. The holder is handed over before the file is read, so the decoder
     * always has a buffer to draw into.
     */
    void start(Context context, MediaItem file, SurfaceHolder holder, long at,
               boolean software, float speed, float volume, Listener listener) {
        release();
        this.context = context;
        this.listener = listener;
        this.software = software;
        this.speed = speed;
        this.volume = volume;
        this.playWhenReady = true;
        ended = false;
        chosenSound = false;
        audioDisabled = false;
        audioBlocked = false;
        blockedAudioOrdinal = -1;

        laneText[0] = null;
        laneText[1] = null;
        laneBitmap[0] = null;
        laneBitmap[1] = null;
        DefaultRenderersFactory renderers = new TextRendererFactory(context, this);
        renderers.setEnableDecoderFallback(true);
        if (software) {
            renderers.setMediaCodecSelector(MediaCodecSelector.PREFER_SOFTWARE);
        }
        trackSelector = new DualTrackSelector(context);
        player = new ExoPlayer.Builder(context, renderers)
                .setTrackSelector(trackSelector)
                .build();
        player.addListener(this);
        player.setVideoSurfaceHolder(holder);
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        player.setMediaItem(source(file));
        // Hold the file's sound back until its tracks are known. If the phone has no
        // decoder for them, ExoPlayer must never try to open one and fail the picture.
        setAudioDisabled(true);
        if (at > 0) {
            player.seekTo(at);
        }
        player.setPlaybackSpeed(speed);
        player.setVolume(volume);
        player.prepare();
        player.setPlayWhenReady(playWhenReady);
    }

    private static androidx.media3.common.MediaItem source(MediaItem file) {
        Uri uri = file.path != null && file.path.length() > 0
                ? Uri.fromFile(new File(file.path)) : file.uri;
        return androidx.media3.common.MediaItem.fromUri(uri);
    }

    /** Hands the picture a surface again after the screen was rebuilt. */
    void attach(SurfaceHolder holder) {
        if (player != null) {
            player.setVideoSurfaceHolder(holder);
        }
    }

    void play() {
        playWhenReady = true;
        if (player != null) {
            if (ended) {
                ended = false;
                player.seekTo(0);
            }
            player.play();
            playOutside();
        }
    }

    void pause() {
        playWhenReady = false;
        if (player != null) {
            player.pause();
        }
        pauseOutside();
    }

    /**
     * A second file heard with this picture. The picture is the clock: the sound file is
     * put where the picture is whenever they drift, and it never runs on its own.
     */
    void useSoundFile(androidx.media3.common.MediaItem file) {
        soundFile = file;
        mutedOutside = false;
        buildOutside();
        if (outPlayer != null && player != null) {
            outPlayer.setPlaybackSpeed(speed);
        }
        if (playWhenReady) {
            playOutside();
        }
    }

    androidx.media3.common.MediaItem soundFile() {
        return soundFile;
    }

    void clearSoundFile() {
        releaseOutside();
        soundFile = null;
        mutedOutside = false;
    }

    /** True while the file's own sound is kept quiet because a sound file plays instead. */
    void muteFileSound(final boolean quiet) {
        mutedOutside = !quiet;
        if (player == null) {
            return;
        }
        if (quiet) {
            player.setVolume(0f);
            if (soundFile != null) {
                buildOutside();
                if (playWhenReady) {
                    playOutside();
                }
            }
        } else {
            releaseOutside();
            player.setVolume(volume);
        }
    }

    private void buildOutside() {
        if (outPlayer != null || soundFile == null || context == null) {
            return;
        }
        outPlayer = new ExoPlayer.Builder(context).build();
        // The picture is the clock and the one that owns audio focus. A second file that
        // asked for focus itself would take it from the picture player, which pauses on
        // focus loss: the sound file would play on while the picture stood still.
        outPlayer.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), false);
        outPlayer.setMediaItem(soundFile);
        outPlayer.prepare();
    }

    private void playOutside() {
        if (player == null || soundFile == null || mutedOutside) {
            return;
        }
        buildOutside();
        if (outPlayer == null) {
            return;
        }
        long drift = Math.abs(outPlayer.getCurrentPosition() - player.getCurrentPosition());
        if (drift > 400 || outPlayer.getPlaybackState() == Player.STATE_ENDED) {
            outPlayer.seekTo(player.getCurrentPosition());
        }
        outPlayer.setPlaybackSpeed(speed);
        outPlayer.play();
    }

    private void pauseOutside() {
        if (outPlayer != null) {
            outPlayer.pause();
        }
    }

    private void releaseOutside() {
        if (outPlayer != null) {
            outPlayer.release();
            outPlayer = null;
        }
    }

    boolean isPlaying() {
        return player != null && player.isPlaying();
    }

    long position() {
        return player == null ? 0 : Math.max(0, player.getCurrentPosition());
    }

    long duration() {
        if (player == null) {
            return 0;
        }
        long length = player.getDuration();
        return length == C.TIME_UNSET ? 0 : length;
    }

    void seekTo(long millis) {
        if (player != null) {
            ended = false;
            player.seekTo(Math.max(0, millis));
            // The sound file follows a jump in the picture, as a track would.
            if (outPlayer != null) {
                outPlayer.seekTo(Math.max(0, millis));
            }
        }
    }

    void setSpeed(float value) {
        speed = value;
        if (player != null) {
            try {
                player.setPlaybackSpeed(value);
            } catch (Throwable ignored) {
                // A sound track that cannot be retimed simply keeps its own pace.
            }
        }
        if (outPlayer != null) {
            outPlayer.setPlaybackSpeed(value);
        }
    }

    void setVolume(float value) {
        volume = value;
        if (player != null) {
            player.setVolume(value);
        }
    }

    int audioSession() {
        if (player == null) {
            return 0;
        }
        try {
            return player.getAudioSessionId();
        } catch (Throwable e) {
            return 0;
        }
    }

    boolean isSoftware() {
        return software;
    }

    void release() {
        releaseOutside();
        ExoPlayer old = player;
        player = null;
        trackSelector = null;
        listener = null;
        if (old != null) {
            try {
                old.removeListener(this);
            } catch (Throwable ignored) {
            }
            try {
                old.release();
            } catch (Throwable ignored) {
            }
        }
    }

    // ------------------------------------------------------------- the tracks

    /** The sound tracks of the file, named the way the menu shows them. */
    List<Choice> audioChoices() {
        return choices(C.TRACK_TYPE_AUDIO);
    }

    /** The subtitle tracks that live inside the file. */
    List<Choice> textChoices() {
        return choices(C.TRACK_TYPE_TEXT);
    }

    private List<Choice> choices(int type) {
        List<Choice> found = new ArrayList<Choice>();
        if (player == null) {
            return found;
        }
        Tracks tracks;
        try {
            tracks = player.getCurrentTracks();
        } catch (Throwable e) {
            return found;
        }

        int audioOrdinal = 0;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != type) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                Format format = group.getTrackFormat(i);
                String name;
                boolean playable = group.isTrackSupported(i);
                int ordinal = -1;
                if (type == C.TRACK_TYPE_AUDIO) {
                    ordinal = audioOrdinal++;
                    String language = languageOf(format);
                    name = "Sound: " + language;
                    if (format.channelCount > 0) {
                        name += "  \u00b7  " + format.channelCount + " channels";
                    }
                    name += "  \u00b7  " + soundKind(format.sampleMimeType);
                    if (!playable) {
                        name += Sounds.BUNDLED ? "   \u00b7  FFmpeg" : "   not playable here";
                    }
                } else {
                    name = "Subtitle: " + trackName(format);
                }
                boolean on = type == C.TRACK_TYPE_AUDIO && audioBlocked
                        ? ordinal == blockedAudioOrdinal
                        : group.isTrackSelected(i);
                if (on) {
                    name += "   on";
                }
                found.add(new Choice(group.getMediaTrackGroup(), i, type, name, ordinal));
            }
        }
        return found;
    }

    /** Keeps ExoPlayer's own audio switched off while the app handles the sound. */
    private void setAudioDisabled(boolean disable) {
        if (player == null || audioDisabled == disable) {
            return;
        }
        try {
            TrackSelectionParameters.Builder builder =
                    player.getTrackSelectionParameters().buildUpon();
            builder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, disable);
            player.setTrackSelectionParameters(builder.build());
            audioDisabled = disable;
        } catch (Throwable ignored) {
        }
    }

    /**
     * A file whose sound is marked "enabled but not chosen" plays nothing until one track
     * is named, so the first sound track is picked once, quietly, the first time the list
     * of tracks arrives. A chosen track afterwards is left alone. The subtitles are not
     * touched: showing lines nobody asked for is not this screen's choice to make.
     */
    private void chooseSomething() {
        if (player == null) {
            return;
        }
        Tracks tracks;
        try {
            tracks = player.getCurrentTracks();
        } catch (Throwable e) {
            return;
        }
        if (tracks == null) {
            return;
        }
        boolean anyAudio = false;
        boolean anySupported = false;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                anyAudio = true;
                if (group.isTrackSupported(i)) {
                    anySupported = true;
                }
            }
        }
        if (anyAudio && !anySupported) {
            audioBlocked = true;
            if (blockedAudioOrdinal < 0) {
                blockedAudioOrdinal = 0;
            }
            setAudioDisabled(true);
            chosenSound = true;
            return;
        }
        if (anySupported) {
            audioBlocked = false;
            setAudioDisabled(false);
        }
        if (chosenSound) {
            return;
        }
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSelected(i) && group.isTrackSupported(i)) {
                    chosenSound = true;
                    return;
                }
            }
        }
        int ordinal = 0;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSupported(i)) {
                    chosenSound = true;
                    blockedAudioOrdinal = -1;
                    pick(new Choice(group.getMediaTrackGroup(), i,
                            C.TRACK_TYPE_AUDIO, "", ordinal), true);
                    return;
                }
                ordinal++;
            }
        }
    }

    /** The everyday name of a sound format, so the list says what the file carries. */
    static String soundKind(String mime) {
        if (mime == null) {
            return "sound";
        }
        String m = mime.toLowerCase(java.util.Locale.US);
        if (m.contains("eac3")) {
            return "Dolby E-AC-3";
        }
        if (m.contains("ac3")) {
            return "Dolby AC-3";
        }
        if (m.contains("dts")) {
            return "DTS";
        }
        if (m.contains("truehd")) {
            return "Dolby TrueHD";
        }
        if (m.contains("opus")) {
            return "Opus";
        }
        if (m.contains("vorbis")) {
            return "Vorbis";
        }
        if (m.contains("flac")) {
            return "FLAC";
        }
        if (m.contains("aac") || m.contains("mp4a")) {
            return "AAC";
        }
        if (m.contains("mpeg")) {
            return "MP3";
        }
        if (m.contains("raw")) {
            return "PCM";
        }
        int slash = m.indexOf('/');
        return slash >= 0 && slash + 1 < m.length() ? m.substring(slash + 1).toUpperCase(java.util.Locale.US) : m;
    }

    /** True when the file has sound tracks but none of them can be decoded on this phone. */
    boolean soundIsBlocked() {
        Tracks tracks;
        try {
            tracks = player == null ? null : player.getCurrentTracks();
        } catch (Throwable e) {
            return false;
        }
        if (tracks == null) {
            return false;
        }
        boolean any = false;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                any = true;
                if (group.isTrackSupported(i)) {
                    return false;
                }
            }
        }
        return any;
    }

    /** The audio track FFmpeg should decode: the chosen one, or the first track. */
    int audioOrdinal() {
        return blockedAudioOrdinal >= 0 ? blockedAudioOrdinal : 0;
    }

    /** The name of the first sound format in the file, for when none of them can be played. */
    String soundFormatName() {
        Tracks tracks;
        try {
            tracks = player == null ? null : player.getCurrentTracks();
        } catch (Throwable e) {
            return "sound";
        }
        if (tracks != null) {
            for (Tracks.Group group : tracks.getGroups()) {
                if (group.getType() == C.TRACK_TYPE_AUDIO && group.length > 0) {
                    return soundKind(group.getTrackFormat(0).sampleMimeType);
                }
            }
        }
        return "sound";
    }

    private static String languageOf(Format format) {
        String language = format.language;
        if (language == null || language.length() == 0 || "und".equals(language)) {
            return format.label != null && format.label.length() > 0 ? format.label : "track";
        }
        return language.toUpperCase(java.util.Locale.US);
    }

    /** Subtitle track name: the language plus the track title, so two tracks in one
     *  language (full dialogue and signs, for example) can be told apart. */
    private static String trackName(Format format) {
        String language = languageOf(format);
        String label = format.label == null ? "" : format.label.trim();
        if (label.length() == 0 || label.equalsIgnoreCase(language)) {
            return language;
        }
        if (label.length() == 2 && label.equalsIgnoreCase(format.language)) {
            return language;
        }
        return language + " \u00b7 " + label;
    }

    /** Picks a track, or puts the file back to its own choice when the same one is tapped. */
    void pick(Choice choice, boolean on) {
        if (player == null) {
            return;
        }
        if (choice.type == C.TRACK_TYPE_AUDIO && soundIsBlocked()) {
            // No phone decoder for this sound: choosing it hands the track to FFmpeg.
            if (on) {
                int ordinal = choice.audioOrdinal >= 0 ? choice.audioOrdinal : 0;
                if (blockedAudioOrdinal != ordinal) {
                    blockedAudioOrdinal = ordinal;
                    if (listener != null) {
                        listener.onTracks();
                    }
                }
            }
            return;
        }
        if (choice.type == C.TRACK_TYPE_TEXT) {
            if (trackSelector == null) {
                return;
            }
            if (on) {
                trackSelector.addText(choice.group, choice.index);
            } else {
                trackSelector.removeText(choice.group, choice.index);
            }
            applyTextSelection();
            return;
        }
        try {
            TrackSelectionParameters.Builder builder =
                    player.getTrackSelectionParameters().buildUpon();
            if (on) {
                builder.setTrackTypeDisabled(choice.type, false);
                builder.setOverrideForType(new TrackSelectionOverride(choice.group, choice.index));
            } else {
                builder.clearOverride(choice.group);
            }
            player.setTrackSelectionParameters(builder.build());
        } catch (Throwable ignored) {
        }
    }

    /** Turns the file's own subtitle tracks off, for the subtitles menu. */
    void textOff() {
        if (player == null) {
            return;
        }
        if (trackSelector != null) {
            trackSelector.clearText();
        }
        applyTextSelection();
        if (listener != null) {
            for (int lane = 0; lane < 2; lane++) {
                laneText[lane] = null;
                laneBitmap[lane] = null;
                listener.onCueBitmap(lane, null);
                listener.onCues(lane, null);
            }
        }
    }

    /**
     * Hands the file's primary subtitle track to ExoPlayer's usual selector and turns
     * the text type back on or off. The second track is given to the second text
     * renderer by DualTrackSelector, which DefaultTrackSelector cannot do itself.
     */
    private void applyTextSelection() {
        if (player == null || trackSelector == null) {
            return;
        }
        try {
            TrackSelectionParameters.Builder builder =
                    player.getTrackSelectionParameters().buildUpon();
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT);
            if (trackSelector.hasPrimary()) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false);
                builder.addOverride(new TrackSelectionOverride(
                        trackSelector.primaryGroup, trackSelector.primaryIndex));
            } else {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);
            }
            // Choosing a second track does not change the override, so the parameters
            // get an unused preference that flips each time. ExoPlayer then sees new
            // parameters and runs the selector again, which picks up the second track.
            textToggle = !textToggle;
            builder.setPreferredTextLanguage(textToggle ? "zz" : "zy");
            player.setTrackSelectionParameters(builder.build());
        } catch (Throwable ignored) {
        }
    }

    /** The names of the tracks playing now, or null when the file has none of that kind. */
    String playing(int type) {
        StringBuilder names = new StringBuilder();
        for (Choice choice : choices(type)) {
            if (choice.name.endsWith("on")) {
                String one = choice.name.substring(0, choice.name.length() - 3).trim();
                if (names.length() > 0) {
                    names.append(" + ");
                }
                names.append(one);
            }
        }
        return names.length() == 0 ? null : names.toString();
    }

    // ------------------------------------------------------------ callbacks

    /**
     * The second file follows the picture: playing while it plays, quiet while it pauses,
     * whether the pause came from the user, the end of the file or the system taking the
     * picture's audio focus away for a call.
     */
    @Override
    public void onIsPlayingChanged(boolean playing) {
        if (playing) {
            playOutside();
        } else {
            pauseOutside();
        }
    }

    @Override
    public void onPlaybackStateChanged(int state) {
        if (state == Player.STATE_READY && player != null) {
            long length = duration();
            VideoSize size = player.getVideoSize();
            if (listener != null) {
                if (size.width > 0 && size.height > 0) {
                    listener.onSize(rotatedWidth(size), rotatedHeight(size));
                }
                listener.onReady(length);
            }
        } else if (state == Player.STATE_ENDED) {
            ended = true;
            if (listener != null) {
                listener.onEnded();
            }
        }
    }

    @Override
    public void onVideoSizeChanged(VideoSize size) {
        if (listener != null && size.width > 0 && size.height > 0) {
            listener.onSize(rotatedWidth(size), rotatedHeight(size));
        }
    }

    /**
     * The tracks of a file are known only once it has been read, so the badges that say
     * which sound and which subtitles are playing are filled in from here.
     */
    @Override
    public void onTracksChanged(Tracks tracks) {
        chooseSomething();
        if (listener != null) {
            listener.onTracks();
        }
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        boolean unreadable = error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
                || error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION
                || error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                || error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE;
        if (listener != null) {
            listener.onFailed(reasonFor(error), unreadable);
        }
    }

    private static String reasonFor(PlaybackException error) {
        switch (error.errorCode) {
            case PlaybackException.ERROR_CODE_DECODER_INIT_FAILED:
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED:
            case PlaybackException.ERROR_CODE_DECODING_FAILED:
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES:
                return "This phone has no decoder for that picture";
            case PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND:
                return "The file is no longer on the phone";
            case PlaybackException.ERROR_CODE_IO_NO_PERMISSION:
                return "The phone will not let this file be read";
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED:
                return "This file is damaged";
            default:
                return "This file cannot be played here";
        }
    }

    @Override
    public void onCues(CueGroup cues) {
        showCues(0, cues.cues);
    }

    /** Media3 offers the lines in two shapes; this is the older one. */
    @Override
    public void onCues(List<Cue> cues) {
        showCues(0, cues);
    }

    private void showCues(int lane, List<Cue> cues) {
        if (lane < 0 || lane > 1) {
            return;
        }
        StringBuilder text = new StringBuilder();
        Bitmap picture = null;
        if (cues != null) {
            for (Cue cue : cues) {
                if (cue.bitmap != null && picture == null) {
                    picture = cue.bitmap;
                }
                if (cue.text == null) {
                    continue;
                }
                if (text.length() > 0) {
                    text.append('\n');
                }
                text.append(cue.text);
            }
        }
        laneText[lane] = text.length() == 0 ? null : text.toString();
        laneBitmap[lane] = picture;
        if (listener != null) {
            listener.onCueBitmap(lane, picture);
            listener.onCues(lane, laneText[lane]);
        }
    }

    /** The second text renderer writes here, so the first one keeps its own lane. */
    private static final class LaneOutput implements TextOutput {
        private final ExoPicture owner;
        private final int lane;

        LaneOutput(ExoPicture owner, int lane) {
            this.owner = owner;
            this.lane = lane;
        }

        @Override
        public void onCues(CueGroup cues) {
            owner.showCues(lane, cues.cues);
        }

        @Override
        public void onCues(List<Cue> cues) {
            owner.showCues(lane, cues);
        }
    }

    private static int rotatedWidth(VideoSize size) {
        return size.unappliedRotationDegrees == 90 || size.unappliedRotationDegrees == 270
                ? size.height : size.width;
    }

    private static int rotatedHeight(VideoSize size) {
        return size.unappliedRotationDegrees == 90 || size.unappliedRotationDegrees == 270
                ? size.width : size.height;
    }

    /**
     * Keeps the app's primary subtitle track on the first text renderer and hands a
     * second track to the last renderer itself. DefaultTrackSelector chooses only one
     * text track, so without this only one subtitle track inside the file could play.
     */
    private static final class DualTrackSelector extends TrackSelector {
        private final DefaultTrackSelector primary;
        private TrackGroup primaryGroup;
        private int primaryIndex = C.INDEX_UNSET;
        private TrackGroup secondaryGroup;
        private int secondaryIndex = C.INDEX_UNSET;
        private TrackSelectionOverride activeSecondary;

        private static final class SelectionInfo {
            final TrackSelectorResult primary;
            final TrackSelectionOverride secondary;

            SelectionInfo(TrackSelectorResult primary, TrackSelectionOverride secondary) {
                this.primary = primary;
                this.secondary = secondary;
            }
        }

        DualTrackSelector(Context context) {
            primary = new DefaultTrackSelector(context);
        }

        boolean hasPrimary() {
            return primaryGroup != null;
        }

        synchronized void addText(TrackGroup group, int index) {
            if (primaryGroup == null) {
                primaryGroup = group;
                primaryIndex = index;
            } else if (primaryGroup == group && primaryIndex == index) {
                return;
            } else if (secondaryGroup == null) {
                secondaryGroup = group;
                secondaryIndex = index;
            } else if (secondaryGroup == group && secondaryIndex == index) {
                return;
            } else {
                secondaryGroup = group;
                secondaryIndex = index;
            }
        }

        synchronized void removeText(TrackGroup group, int index) {
            if (secondaryGroup == group && secondaryIndex == index) {
                secondaryGroup = null;
                secondaryIndex = C.INDEX_UNSET;
            } else if (primaryGroup == group && primaryIndex == index) {
                primaryGroup = secondaryGroup;
                primaryIndex = secondaryIndex;
                secondaryGroup = null;
                secondaryIndex = C.INDEX_UNSET;
            }
        }

        synchronized void clearText() {
            primaryGroup = null;
            primaryIndex = C.INDEX_UNSET;
            secondaryGroup = null;
            secondaryIndex = C.INDEX_UNSET;
        }

        /** Asks for a fresh selection pass, even when the parameters read the same. */
        void refresh() {
            invalidate(primary.getParameters());
        }

        @Override
        public void init(InvalidationListener listener, BandwidthMeter bandwidthMeter) {
            super.init(listener, bandwidthMeter);
            primary.init(listener, bandwidthMeter);
        }

        @Override
        public void release() {
            activeSecondary = null;
            primary.release();
            super.release();
        }

        @Override
        public TrackSelectionParameters getParameters() {
            return primary.getParameters();
        }

        @Override
        public void setParameters(TrackSelectionParameters parameters) {
            primary.setParameters(parameters);
        }

        @Override
        public void onParametersActivated(TrackSelectionParameters parameters) {
            primary.onParametersActivated(parameters);
        }

        @Override
        public boolean isSetParametersSupported() {
            return true;
        }

        @Override
        public void setAudioAttributes(AudioAttributes audioAttributes) {
            primary.setAudioAttributes(audioAttributes);
        }

        @Override
        public RendererCapabilities.Listener getRendererCapabilitiesListener() {
            return primary.getRendererCapabilitiesListener();
        }

        @Override
        public void onSelectionActivated(Object info) {
            SelectionInfo selection = info instanceof SelectionInfo ? (SelectionInfo) info : null;
            activeSecondary = selection == null ? null : selection.secondary;
            primary.onSelectionActivated(selection == null ? null : selection.primary.info);
        }

        @Override
        public TrackSelectorResult selectTracks(RendererCapabilities[] rendererCapabilities,
                                                TrackGroupArray trackGroups,
                                                MediaSource.MediaPeriodId periodId,
                                                Timeline timeline) throws ExoPlaybackException {
            // The second text renderer is not always the very last renderer: an image
            // renderer can follow it. Take the last renderer that handles text.
            int count = rendererCapabilities.length;
            int second = -1;
            for (int i = count - 1; i >= 0; i--) {
                if (rendererCapabilities[i].getTrackType() == C.TRACK_TYPE_TEXT) {
                    second = i;
                    break;
                }
            }
            if (second < 0) {
                return primary.selectTracks(rendererCapabilities, trackGroups, periodId, timeline);
            }
            RendererCapabilities[] first = new RendererCapabilities[count - 1];
            for (int i = 0, j = 0; i < count; i++) {
                if (i != second) {
                    first[j++] = rendererCapabilities[i];
                }
            }
            TrackSelectorResult result = primary.selectTracks(first, trackGroups, periodId, timeline);
            RendererConfiguration[] configurations = new RendererConfiguration[count];
            ExoTrackSelection[] selections = new ExoTrackSelection[count];
            for (int i = 0, j = 0; i < count; i++) {
                if (i == second) {
                    continue;
                }
                configurations[i] = result.rendererConfigurations[j];
                selections[i] = result.selections[j];
                j++;
            }

            TrackGroup group;
            int track;
            synchronized (this) {
                group = secondaryGroup;
                track = secondaryIndex;
            }
            TrackSelectionOverride requested = null;
            if (group != null && track != C.INDEX_UNSET
                    && trackGroups.indexOf(group) != C.INDEX_UNSET
                    && !(group == primaryGroup && track == primaryIndex)) {
                boolean alreadyPrimary = false;
                for (ExoTrackSelection selection : result.selections) {
                    if (selection != null && selection.getTrackGroup() == group
                            && selection.indexOf(track) != C.INDEX_UNSET) {
                        alreadyPrimary = true;
                    }
                }
                boolean supported = false;
                try {
                    Format format = group.getFormat(track);
                    supported = RendererCapabilities.getFormatSupport(
                            rendererCapabilities[second].supportsFormat(format)) == C.FORMAT_HANDLED;
                } catch (Throwable ignored) {
                }
                // A media period cannot give the same sample queue to two renderers.
                if (!alreadyPrimary && supported) {
                    configurations[second] = RendererConfiguration.DEFAULT;
                    selections[second] = new FixedTrackSelection(group, track);
                    requested = new TrackSelectionOverride(group, track);
                }
            }
            ExoTrackSelection picked = selections[second];
            Tracks tracks = result.tracks;
            if (picked != null) {
                List<Tracks.Group> groups = new ArrayList<Tracks.Group>();
                for (Tracks.Group one : result.tracks.getGroups()) {
                    if (one.getMediaTrackGroup() != picked.getTrackGroup()) {
                        groups.add(one);
                        continue;
                    }
                    int[] supports = new int[one.length];
                    boolean[] selected = new boolean[one.length];
                    for (int i = 0; i < one.length; i++) {
                        supports[i] = one.getTrackSupport(i);
                        selected[i] = one.isTrackSelected(i)
                                || picked.indexOf(i) != C.INDEX_UNSET;
                    }
                    groups.add(new Tracks.Group(one.getMediaTrackGroup(),
                            one.isAdaptiveSupported(), supports, selected));
                }
                tracks = new Tracks(groups);
            }
            return new TrackSelectorResult(configurations, selections, tracks,
                    new SelectionInfo(result, requested));
        }
    }

    /** Sends the file's own subtitles to the screen instead of to a view Media3 owns. */
    private static final class TextRendererFactory extends DefaultRenderersFactory {
        private final ExoPicture owner;

        TextRendererFactory(Context context, ExoPicture owner) {
            super(context);
            this.owner = owner;
        }

        @Override
        protected void buildTextRenderers(Context context, TextOutput ignored, Looper looper,
                                          int extensionRendererMode, ArrayList<Renderer> out) {
            // Two text renderers, so two subtitle tracks inside the file can be shown
            // at the same time; the first fills lane 0, the second lane 1.
            out.add(new TextRenderer(owner, looper, SubtitleDecoderFactory.DEFAULT));
            out.add(new TextRenderer(new LaneOutput(owner, 1), looper,
                    SubtitleDecoderFactory.DEFAULT));
        }
    }
}
