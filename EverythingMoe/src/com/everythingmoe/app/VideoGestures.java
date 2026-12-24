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

final class VideoGestures {

    private final VideoPlayerActivity host;

    VideoGestures(VideoPlayerActivity host) {
        this.host = host;
    }

    void installGestures() {
        final GestureDetector detector = new GestureDetector(host,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
                        if (host.locked) {
                            host.hint("Controls locked. Tap the lock to unlock.");
                            return true;
                        }
                        host.showControls(!host.controlsVisible);
                        return true;
                    }

                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        if (host.locked) {
                            return true;
                        }
                        int seconds = Extras.seekStep(host);
                        boolean forward = e.getX() > host.root.getWidth() / 2f;
                        host.seekBy((forward ? seconds : -seconds) * 1000L);
                        return true;
                    }
                });

        final ScaleGestureDetector pinchDetector = new ScaleGestureDetector(host,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector scale) {
                        if (host.locked) {
                            return false;
                        }
                        host.pinch = Math.max(0.4f, Math.min(3f, host.pinch * scale.getScaleFactor()));
                        if (host.surface != null) {
                            host.surface.setScaleX(host.pinch);
                            host.surface.setScaleY(host.pinch);
                        }
                        return true;
                    }
                });

        host.scrim.setOnTouchListener(new View.OnTouchListener() {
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
                    if (host.pill != null) {
                        host.pill.dismiss();
                    }
                }
                pinchDetector.onTouchEvent(event);
                detector.onTouchEvent(event);
                if (host.locked) {
                    return true;
                }
                if (pinched) {
                    if (event.getActionMasked() == MotionEvent.ACTION_UP
                            || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        pinched = false;
                        host.scheduleHide();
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
                        startPosition = host.currentPosition();
                        seekTarget = startPosition;
                        host.handler.removeCallbacks(host.hide);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getX() - downX;
                        float dy = event.getY() - downY;
                        if (!vertical && !seeks && Math.hypot(dx, dy) < Ui.dp(
                                host, 14)) {
                            return true;
                        }
                        if (!seeks && !vertical) {
                            if (Math.abs(dx) > Math.abs(dy)) {
                                seeks = true;
                            } else {
                                vertical = true;
                                // The left half is brightness, the right half is sound.
                                boolean sound = downX > host.root.getWidth() / 2f;
                                showPill(sound, sound ? volumePercent()
                                        : Math.round(startBrightness * 100));
                            }
                        }
                        if (vertical) {
                            float span = Math.max(1f, host.root.getHeight() * 0.6f);
                            // Measured from where the finger went down, so the reading
                            // follows the whole slide and not just the last few pixels.
                            float amount = (downY - event.getY()) / span;
                            if (downX > host.root.getWidth() / 2f) {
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
                            float span = Math.max(1f, host.root.getWidth());
                            long total = host.totalDuration();
                            if (total <= 0) {
                                total = 1;
                            }
                            seekTarget = Math.max(0, Math.min(total,
                                    startPosition + (long) ((event.getX() - downX) / span * total)));
                            host.hint(MediaFile.clock(seekTarget) + "  /  " + MediaFile.clock(total));
                        }
                        lastY = event.getY();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (seeks) {
                            host.seekTo(seekTarget);
                        }
                        seeks = false;
                        vertical = false;
                        host.scheduleHide();
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    /**
     * Puts the host.pill up on the side away from the finger: the sound host.pill on the left,
     * the brightness host.pill on the right, so the hand never covers the reading.
     */
    void showPill(boolean sound, int percent) {
        if (host.pill == null) {
            return;
        }
        int gravity = (sound ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) host.pill.getLayoutParams();
        if (lp.gravity != gravity) {
            lp.gravity = gravity;
            lp.leftMargin = Ui.dp(host, 14);
            lp.rightMargin = Ui.dp(host, 14);
            host.pill.setLayoutParams(lp);
        }
        host.pill.show(sound ? PlayerPill.SOUND : PlayerPill.BRIGHTNESS, percent, sound);
    }

    AudioManager audio() {
        return (AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
    }

    int volumePercent() {
        AudioManager manager = audio();
        int max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max == 0 ? 0 : manager.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max;
    }

    float brightness() {
        float value = host.getWindow().getAttributes().screenBrightness;
        if (value < 0) {
            try {
                value = android.provider.Settings.System.getInt(host.getContentResolver(),
                        android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
            } catch (Throwable ignored) {
                value = 0.5f;
            }
        }
        // Reading back after a manual change returns the last value set.
        return host.currentBrightness >= 0 ? host.currentBrightness : value;
    }

    void setBrightness(float value) {
        host.currentBrightness = value;
        WindowManager.LayoutParams lp = host.getWindow().getAttributes();
        lp.screenBrightness = Math.max(0.01f, Math.min(1f, value));
        host.getWindow().setAttributes(lp);
    }

}