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

final class VideoMenus {

    private final VideoPlayerActivity host;

    VideoMenus(VideoPlayerActivity host) {
        this.host = host;
    }

    void rotateMenu() {
        PlayerPopups.sheet(host, "Screen rotation", VideoPlayerActivity.ORIENT_NAMES, Extras.playerOrientation(host),
                new Menus.Choice() {
                    @Override
                    public void picked(int index) {
                        Extras.setPlayerOrientation(host, index);
                        host.applyOrientation();
                        host.refreshTools();
                        host.hint(VideoPlayerActivity.ORIENT_NAMES[index]);
                    }
                });
    }

    void decoderMenu() {
        // Every container the library shows is opened by Media3 itself, so there is one
        // picture path with two ways of decoding it: the phone's own chips, or software.
        String[] names = {"Hardware decoder   the phone's own",
                "Software decoder   works where hardware does not"};
        PlayerPopups.sheet(host, "Select decoder", names, Extras.playerDecoder(host) == 2 ? 1 : 0,
                new Menus.Choice() {
                    @Override
                    public void picked(int index) {
                        Extras.setPlayerDecoder(host, index == 1 ? 2 : 0);
                        host.decoderBadge.setText(host.decoderLabel());
                        host.reopenWithDecoder();
                    }
                });
    }

    void openAudioEffect() {
        host.hint("Sound is shaped in the equaliser");
        Intent intent = new Intent(host, EqualizerActivity.class);
        host.startActivity(intent);
    }

    void abTap() {
        if (host.markA < 0) {
            host.markA = host.currentPosition();
            host.markB = -1;
            host.hint("A set at " + MediaFile.clock(host.markA) + ". Tap again for B.");
        } else if (host.markB < 0) {
            long now = host.currentPosition();
            if (now <= host.markA + 500) {
                host.hint("B must come after A");
                host.refreshTools();
                return;
            }
            host.markB = now;
            host.hint("Repeating " + MediaFile.clock(host.markA) + " to " + MediaFile.clock(host.markB));
            host.seekTo(host.markA);
        } else {
            host.markA = -1;
            host.markB = -1;
            host.hint("A-B repeat off");
        }
        host.refreshTools();
    }

    void customiseMenu() {
        final int[] ids = {VideoPlayerActivity.TOOL_NIGHT, VideoPlayerActivity.TOOL_CUSTOM, VideoPlayerActivity.TOOL_SHUFFLE, VideoPlayerActivity.TOOL_LOOP, VideoPlayerActivity.TOOL_MUTE, VideoPlayerActivity.TOOL_SLEEP,
                VideoPlayerActivity.TOOL_AB, VideoPlayerActivity.TOOL_EFFECT, VideoPlayerActivity.TOOL_SPEED, VideoPlayerActivity.TOOL_SHOT, VideoPlayerActivity.TOOL_BACKGROUND, VideoPlayerActivity.TOOL_ROTATE,
                VideoPlayerActivity.TOOL_SUBTITLES, VideoPlayerActivity.TOOL_PIP};
        final String[] names = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            names[i] = PlayerTools.name(ids[i]) + (host.isToolHidden(ids[i]) ? "   hidden" : "");
        }
        PlayerPopups.sheet(host, "Customise items", names, -1, new Menus.Choice() {
            @Override
            public void picked(int index) {
                int id = ids[index];
                if (host.isToolHidden(id)) {
                    host.hiddenTools.remove(Integer.valueOf(id));
                } else {
                    host.hiddenTools.add(Integer.valueOf(id));
                }
                saveHiddenTools();
                host.rebuildTools();
                host.hint(names[index] + (host.isToolHidden(id) ? " hidden" : " shown"));
            }
        });
    }

    void saveHiddenTools() {
        Extras.setHiddenTools(host, PlayerTools.joinHidden(host.hiddenTools));
    }

    void loadHiddenTools() {
        host.hiddenTools.clear();
        host.hiddenTools.addAll(PlayerTools.parseHidden(Extras.hiddenTools(host)));
    }

    /** Lists what is inside the file: its sound tracks and its subtitle tracks. */
    void trackMenu() {
        final List<ExoPicture.Choice> choices = new ArrayList<ExoPicture.Choice>();
        if (host.player != null) {
            choices.addAll(host.player.audioChoices());
            choices.addAll(host.player.textChoices());
        }
        if (choices.isEmpty()) {
            host.hint("No sound or subtitle tracks found inside host file");
            return;
        }
        String[] names = new String[choices.size()];
        for (int i = 0; i < choices.size(); i++) {
            names[i] = choices.get(i).name;
        }
        PlayerPopups.sheet(host, "Tracks", names, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                ExoPicture.Choice choice = choices.get(which);
                boolean wasOn = choice.name.endsWith("on");
                if (host.player == null) {
                    return;
                }
                // Tapping the track already playing puts the file back to its own choice.
                host.player.pick(choice, !wasOn);
                host.refreshTrackBadges();
            }
        });
    }

    /**
     * The sound menu: the file's own tracks in order, the one playing marked. Tapping a
     * track the phone cannot decode hands that track to FFmpeg in the full build.
     */
    void soundMenu() {
        final List<ExoPicture.Choice> choices =
                host.player == null ? new ArrayList<ExoPicture.Choice>() : host.player.audioChoices();
        final List<String> names = new ArrayList<String>();
        for (int i = 0; i < choices.size(); i++) {
            names.add(choices.get(i).name);
        }
        if (choices.isEmpty()) {
            names.add("No sound track inside host file");
        }
        final int outsideAt = names.size();
        if (host.outsideSound != null) {
            names.add(host.decodedOutside
                    ? "Decoded sound: " + (host.filmSoundOff ? "on" : "off")
                    : "This film's own sound: " + (host.filmSoundOff ? "off" : "on"));
        } else {
            names.add("\u2026  Add an audio file of your own");
        }
        PlayerPopups.sheet(host, "Sound", names.toArray(new String[0]), -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == outsideAt) {
                    if (host.outsideSound == null) {
                        host.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .setType("audio/*")
                                .addCategory(Intent.CATEGORY_OPENABLE), VideoPlayerActivity.PICK_SOUND);
                    } else {
                        // The film's own track comes back whenever the user wants it.
                        host.filmSoundOff = !host.filmSoundOff;
                        if (host.player != null) {
                            host.player.muteFileSound(host.filmSoundOff);
                        }
                        host.refreshTrackBadges();
                    }
                    return;
                }
                if (which < 0 || which >= choices.size()) {
                    return;
                }
                ExoPicture.Choice choice = choices.get(which);
                boolean wasOn = choice.name.endsWith("on");
                if (host.player != null) {
                    host.player.pick(choice, !wasOn);
                }
                // Choosing a track from the file means the user wants to hear the file,
                // so a sound file riding on it steps aside until it is asked for again.
                if (!wasOn) {
                    host.filmSoundOff = false;
                    if (host.player != null) {
                        host.player.muteFileSound(false);
                    }
                }
                host.refreshTrackBadges();
            }
        });
    }

    void subtitleMenu() {
        // Every change ends by opening host menu again, so the state is stored here.
        host.saveSubtitleMemory();
        // The tracks that live inside the file come first, so a film with several
        // languages can be read in any of them without leaving the screen.
        final List<ExoPicture.Choice> inside =
                host.player == null ? new ArrayList<ExoPicture.Choice>() : host.player.textChoices();
        final List<String> options = new ArrayList<String>();
        for (int i = 0; i < inside.size(); i++) {
            options.add(inside.get(i).name);
        }
        final boolean noneInside = inside.isEmpty();
        if (noneInside) {
            options.add("No subtitle track inside host file");
        }
        final int offAt = options.size();
        options.add("Turn subtitles off");
        final int loadAt = options.size();
        options.add("Load subtitle file(s) of your own");
        final int onlineAt = options.size();
        options.add("Search subtitles online"
                + (Extras.subtitleApiKey(host).length() == 0 ? " (needs a free API key)" : ""));
        final int timingAt = options.size();
        options.add("Subtitle timing: " + (host.subtitleOffset == 0 ? "in step"
                : String.format(Locale.US, "%+.1fs", host.subtitleOffset / 1000f)));
        final int positionAt = options.size();
        options.add("Subtitle position: " + (host.subtitleLift == 0 ? "normal"
                : host.subtitleLift + (host.subtitleLift == 1 ? " step up" : " steps up")));
        final int sizeAt = options.size();
        options.add("Subtitle size");
        final int colourAt = options.size();
        options.add("Subtitle colour: " + VideoPlayerActivity.SUBTITLE_COLOUR_NAMES[
                Math.max(0, Math.min(VideoPlayerActivity.SUBTITLE_COLOUR_NAMES.length - 1, host.subtitleColour))]);
        final int fontAt = options.size();
        options.add("Subtitle font: " + VideoPlayerActivity.SUBTITLE_FONT_NAMES[
                Math.max(0, Math.min(VideoPlayerActivity.SUBTITLE_FONT_NAMES.length - 1, host.subtitleFont))]);
        // Subtitle files next to the video and ones picked before. Tapping one turns it
        // on or off and the list opens again, so any number of them can be on at once.
        final List<File> files = subtitleChoices();
        final int filesAt = options.size();
        for (File file : files) {
            options.add((isSubtitleOn(file) ? "\u2713  " : "     ") + file.getName());
        }
        PlayerPopups.sheet(host, "Subtitles", options.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        if (which < inside.size()) {
                            ExoPicture.Choice choice = inside.get(which);
                            boolean wasOn = choice.name.endsWith("on");
                            // A subtitle file of the user's own steps aside while the file's
                            // own tracks are chosen. More than one track can be on together.
                            host.subtitles.clear();
                            host.loadedSubFiles.clear();
                            Player.subtitleKeys.clear();
                            Player.subtitleOwner = host.item == null ? "" : host.item.key();
                            host.subtitlesOff = false;
                            if (host.player != null) {
                                host.player.pick(choice, !wasOn);
                            }
                            host.refreshTrackBadges();
                            host.renderSubtitles(host.currentPosition());
                            subtitleMenu();
                            return;
                        }
                        if (which == offAt) {
                            host.subtitles.clear();
                            host.loadedSubFiles.clear();
                            Player.subtitleKeys.clear();
                            Player.subtitleOwner = host.item == null ? "" : host.item.key();
                            host.subtitlesOff = true;
                            host.clearEmbeddedCues();
                            if (host.player != null) {
                                host.player.textOff();
                            }
                            host.refreshTrackBadges();
                            host.renderSubtitles(host.currentPosition());
                            host.saveSubtitleMemory();
                        } else if (which == loadAt) {
                            host.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .setType("*/*")
                                    .addCategory(Intent.CATEGORY_OPENABLE), VideoPlayerActivity.PICK_SUBTITLE);
                        } else if (which == onlineAt) {
                            host.searchSubtitlesOnline();
                        } else if (which == timingAt) {
                            timingMenu();
                        } else if (which == positionAt) {
                            positionMenu();
                        } else if (which == sizeAt) {
                            sizeMenu();
                        } else if (which == colourAt) {
                            colourMenu();
                        } else if (which == fontAt) {
                            fontMenu();
                        } else if (which >= filesAt) {
                            File file = files.get(which - filesAt);
                            boolean on = isSubtitleOn(file);
                            if (host.item != null && !host.item.key().equals(Player.subtitleOwner)) {
                                Player.subtitleKeys.clear();
                                Player.subtitleOwner = host.item.key();
                            }
                            String path = file.getAbsolutePath();
                            if (on) {
                                Player.subtitleKeys.remove(path);
                            } else if (!Player.subtitleKeys.contains(path)) {
                                Player.subtitleKeys.add(path);
                            }
                            host.subtitlesOff = false;
                            host.clearEmbeddedCues();
                            if (host.player != null) {
                                host.player.textOff();
                            }
                            host.loadSubtitles();
                            host.refreshTrackBadges();
                            host.renderSubtitles(host.currentPosition());
                            subtitleMenu();
                        }
                    }
                });
    }

    /** Subtitle files to offer: sidecars next to the video plus the ones picked before. */
    List<File> subtitleChoices() {
        List<File> files = new ArrayList<File>();
        if (host.item != null) {
            files.addAll(Subtitles.candidates(host.item));
            if (host.item.key().equals(Player.subtitleOwner)) {
                for (String key : Player.subtitleKeys) {
                    File one = new File(key);
                    if (one.exists() && !files.contains(one)) {
                        files.add(one);
                    }
                }
            }
        }
        for (File one : host.loadedSubFiles) {
            if (one.exists() && !files.contains(one)) {
                files.add(one);
            }
        }
        return files;
    }

    boolean isSubtitleOn(File file) {
        for (File active : host.loadedSubFiles) {
            if (active.getAbsolutePath().equals(file.getAbsolutePath())) {
                return true;
            }
        }
        return false;
    }

    void timingMenu() {
        final String[] options = {"Back 0.5s", "Back 0.1s", "In step", "Forward 0.1s",
                "Forward 0.5s"};
        PlayerPopups.sheet(host, "Subtitle timing", options, 2, new Menus.Choice() {
            @Override
            public void picked(int index) {
                long step = 100;
                switch (index) {
                    case 0: host.subtitleOffset -= 500; break;
                    case 1: host.subtitleOffset -= step; break;
                    case 2: host.subtitleOffset = 0; break;
                    case 3: host.subtitleOffset += step; break;
                    case 4: host.subtitleOffset += 500; break;
                    default: break;
                }
                host.saveSubtitleMemory();
                host.hint("Subtitles " + String.format(Locale.US, "%+.1fs",
                        host.subtitleOffset / 1000f));
            }
        });
    }

    void positionMenu() {
        final String[] options = {"Move up", "Move down", "Back to normal"};
        PlayerPopups.sheet(host, "Subtitle position", options, -1, new Menus.Choice() {
            @Override
            public void picked(int index) {
                if (index == 0) {
                    host.subtitleLift = Math.min(8, host.subtitleLift + 1);
                } else if (index == 1) {
                    host.subtitleLift = Math.max(0, host.subtitleLift - 1);
                } else if (index == 2) {
                    host.subtitleLift = 0;
                }
                host.saveSubtitleMemory();
                host.applySubtitleStyle();
                host.renderSubtitles(host.currentPosition());
                host.hint(host.subtitleLift == 0 ? "Subtitles back to normal"
                        : "Subtitles moved up " + host.subtitleLift + " step"
                        + (host.subtitleLift == 1 ? "" : "s"));
            }
        });
    }

    void sizeMenu() {
        final String[] options = {"Small", "Normal", "Large", "Very large"};
        PlayerPopups.sheet(host, "Subtitle size", options, host.subtitleSize, new Menus.Choice() {
            @Override
            public void picked(int index) {
                host.subtitleSize = Math.max(0, Math.min(3, index));
                Extras.setSubtitleSize(host, host.subtitleSize * 5f + 10f);
                host.applySubtitleStyle();
                subtitleMenu();
            }
        });
    }

    void colourMenu() {
        PlayerPopups.sheet(host, "Subtitle colour", VideoPlayerActivity.SUBTITLE_COLOUR_NAMES, host.subtitleColour,
                new Menus.Choice() {
                    @Override
                    public void picked(int index) {
                        host.subtitleColour = Math.max(0, Math.min(VideoPlayerActivity.SUBTITLE_COLOUR_NAMES.length - 1, index));
                        Extras.setSubtitleColour(host, host.subtitleColour);
                        host.applySubtitleStyle();
                        subtitleMenu();
                    }
                });
    }

    void fontMenu() {
        PlayerPopups.sheet(host, "Subtitle font", VideoPlayerActivity.SUBTITLE_FONT_NAMES, host.subtitleFont,
                new Menus.Choice() {
                    @Override
                    public void picked(int index) {
                        host.subtitleFont = Math.max(0, Math.min(VideoPlayerActivity.SUBTITLE_FONT_NAMES.length - 1, index));
                        Extras.setSubtitleFont(host, host.subtitleFont);
                        host.applySubtitleStyle();
                        subtitleMenu();
                    }
                });
    }

    void sleepMenu() {
        final String[] options = {"Off", "10 minutes", "20 minutes", "30 minutes",
                "45 minutes", "60 minutes", "90 minutes"};
        final long[] minutes = {0, 10, 20, 30, 45, 60, 90};
        PlayerPopups.sheet(host, "Sleep timer", options, 0, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (minutes[which] == 0) {
                    SleepTimer.cancel();
                    host.titleView.setText(host.item.title);
                    host.hint("Sleep timer off");
                } else {
                    SleepTimer.start(minutes[which]);
                    SleepTimer.setListener(new SleepTimer.Listener() {
                        @Override
                        public void onSleepTimer() {
                            host.pause();
                        }
                    });
                    host.hint(SleepTimer.label());
                }
            }
        });
    }

    void showSettings() {
        final String[] options = {"Double tap seeks " + Extras.seekStep(host) + " seconds",
                "Playback speed", "Zoom and shape", "Equalizer", "Sleep timer",
                "Playback settings"};
        PlayerPopups.sheet(host, "Video", options, -1, new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        if (which == 0) {
                            seekStepMenu();
                        } else if (which == 1) {
                            speedMenu();
                        } else if (which == 2) {
                            zoomMenu();
                        } else if (which == 3) {
                            host.startActivity(new Intent(host,
                                    EqualizerActivity.class));
                        } else if (which == 4) {
                            sleepMenu();
                        } else {
                            host.startActivity(new Intent(host,
                                    PlayerSettingsActivity.class));
                        }
                    }
                });
    }

    void seekStepMenu() {
        final String[] options = {"5 seconds", "10 seconds", "15 seconds", "20 seconds",
                "30 seconds"};
        final int[] steps = {5, 10, 15, 20, 30};
        int current = 1;
        for (int i = 0; i < steps.length; i++) {
            if (steps[i] == Extras.seekStep(host)) {
                current = i;
            }
        }
        PlayerPopups.sheet(host, "Double tap seeks", options, current, new Menus.Choice() {
            @Override
            public void picked(int which) {
                Extras.setSeekStep(host, steps[which]);
                host.hint("Double tap seeks " + steps[which] + " seconds");
            }
        });
    }

    void zoomMenu() {
        PlayerPopups.sheet(host, "Zoom and shape", VideoPlayerActivity.ZOOM_NAMES, host.zoomMode, new Menus.Choice() {
            @Override
            public void picked(int index) {
                host.zoomMode = index;
                host.pinch = 1f;
                host.applyZoom();
                host.hint(VideoPlayerActivity.ZOOM_NAMES[index]);
            }
        });
    }

    void speedMenu() {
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
        PlayerPopups.sheet(host, "Playback speed", names, selected, new Menus.Choice() {
            @Override
            public void picked(int index) {
                host.setSpeed(speeds[index]);
                host.hint("Speed " + speeds[index] + "x");
            }
        });
    }

    void moreMenu() {
        final List<String> options = new ArrayList<String>();
        options.add(MediaItem.favourite(host, host.item) ? "Remove from favourites"
                : "Add to favourites");
        options.add("Equalizer");
        options.add("Sleep timer");
        options.add("Take a screenshot");
        options.add("Play the sound only");
        options.add("Share");
        options.add("Details");
        PlayerPopups.sheet(host, host.item.title, options.toArray(new String[0]), -1,
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        switch (which) {
                            case 0:
                                MediaItem.setFavourite(host, host.item,
                                        !MediaItem.favourite(host, host.item));
                                host.hint(MediaItem.favourite(host, host.item)
                                        ? "Kept in favourites" : "Removed from favourites");
                                break;
                            case 1:
                                host.startActivity(new Intent(host,
                                        EqualizerActivity.class));
                                break;
                            case 2:
                                sleepMenu();
                                break;
                            case 3:
                                host.screenshot();
                                break;
                            case 4:
                                host.fallbackToAudio("Sound only");
                                break;
                            case 5:
                                MediaFiles.share(host, host.item);
                                break;
                            default:
                                PlayerPopups.message(host, "Details",
                                        MediaFiles.describe(host.item));
                                break;
                        }
                    }
                });
    }

}