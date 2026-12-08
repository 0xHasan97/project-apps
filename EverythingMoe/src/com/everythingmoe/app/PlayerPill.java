package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * The slim pill MX Player slides onto the screen while a sideways drag is changing the
 * brightness or the sound: the number at the top, a track filled from the bottom, and
 * the sun or the speaker at the foot of the pill.
 *
 * The pill is drawn on the side opposite the finger: a drag on the right half changes
 * the sound and the pill sits on the left, a drag on the left half changes the
 * brightness and the pill sits on the right. The hand never covers the number it is
 * moving.
 */
final class PlayerPill extends View {

    static final int BRIGHTNESS = 0;
    static final int SOUND = 1;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path shape = new Path();
    private final Path icon = new Path();

    private int kind = BRIGHTNESS;
    private int percent = 50;
    private boolean leftSide = true;

    PlayerPill(Context context) {
        super(context);
        setClickable(false);
        setFocusable(false);
        setAlpha(0f);
    }

    /** Shows the pill for the given reading, sliding it in if it was away. */
    void show(int kind, int percent, boolean leftSide) {
        this.kind = kind;
        this.percent = Math.max(0, Math.min(100, percent));
        this.leftSide = leftSide;
        animate().cancel();
        if (getAlpha() < 0.99f) {
            animate().alpha(1f).setDuration(110)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
        invalidate();
        removeCallbacks(vanish);
        postDelayed(vanish, 850);
    }

    /** Fades the pill out at once, for a new slide or a closed player. */
    void dismiss() {
        removeCallbacks(vanish);
        animate().cancel();
        animate().alpha(0f).setDuration(140).start();
    }

    private final Runnable vanish = new Runnable() {
        @Override
        public void run() {
            animate().alpha(0f).setDuration(240).start();
        }
    };

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float pad = dp(10);

        box.set(0, 0, w, h);
        shape.reset();
        shape.addRoundRect(box, w / 2f, w / 2f, Path.Direction.CW);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xE61A232E);
        canvas.drawPath(shape, fill);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(0.8f));
        line.setColor(0x33FFFFFF);
        canvas.drawPath(shape, line);

        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(dp(12.5f));
        text.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        canvas.drawText(percent + "%", w / 2f, pad + dp(13), text);

        float trackTop = pad + dp(25);
        float trackBottom = h - pad - dp(31);
        float cx = w / 2f;
        float half = dp(1.6f);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x38FFFFFF);
        canvas.drawRoundRect(new RectF(cx - half, trackTop, cx + half, trackBottom),
                half, half, fill);
        float filled = trackBottom - (trackBottom - trackTop) * (percent / 100f);
        fill.setColor(0xFF5B9DFF);
        canvas.drawRoundRect(new RectF(cx - half, filled, cx + half, trackBottom),
                half, half, fill);

        float iconY = h - pad - dp(11);
        if (kind == SOUND) {
            speaker(canvas, cx, iconY, dp(6.4f));
        } else {
            sun(canvas, cx, iconY, dp(6.4f));
        }
    }

    private void speaker(Canvas canvas, float cx, float cy, float r) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xEEF3F7FB);
        icon.reset();
        icon.moveTo(cx - r * 0.95f, cy - r * 0.34f);
        icon.lineTo(cx - r * 0.45f, cy - r * 0.34f);
        icon.lineTo(cx + r * 0.15f, cy - r * 1.02f);
        icon.lineTo(cx + r * 0.15f, cy + r * 1.02f);
        icon.lineTo(cx - r * 0.45f, cy + r * 0.34f);
        icon.lineTo(cx - r * 0.95f, cy + r * 0.34f);
        icon.close();
        canvas.drawPath(icon, fill);

        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(1.3f));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setColor(0xEEF3F7FB);
        RectF near = new RectF(cx - r * 0.9f, cy - r * 1.15f, cx + r * 1.4f, cy + r * 1.15f);
        canvas.drawArc(near, -52, 104, false, line);
        RectF far = new RectF(cx - r * 1.5f, cy - r * 1.85f, cx + r * 2.1f, cy + r * 1.85f);
        canvas.drawArc(far, -52, 104, false, line);
    }

    private void sun(Canvas canvas, float cx, float cy, float r) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xEEF3F7FB);
        canvas.drawCircle(cx, cy, r * 0.55f, fill);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(1.3f));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setColor(0xEEF3F7FB);
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * i / 4d;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            canvas.drawLine(cx + cos * r * 0.85f, cy + sin * r * 0.85f,
                    cx + cos * r * 1.3f, cy + sin * r * 1.3f, line);
        }
    }
}