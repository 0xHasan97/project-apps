package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Choreographer;
import android.view.View;

/**
 * The live vintage equalizer. In the hero panel it is a row of rainbow LED segments
 * behind a dark bezel; as the page backdrop the same bars run across the screen
 * in a quiet, translucent wash. Both read the decoded PCM spectrum from the audio
 * engine, so they follow the song rather than a timer, and settle when it pauses.
 */
final class EqualizerView extends View {

    private static final int NB = AudioSpectrum.BANDS;

    private final boolean backdrop;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clipPath = new Path();
    private final float[] target = new float[NB];
    private final float[] level = new float[NB];
    private final float[] peak = new float[NB];
    private final int[] bandColors = new int[NB];

    private int barAreaTop;
    private int barAreaBottom;
    private int barAreaLeft;
    private int barAreaRight;
    private int segments = 1;
    private float barWidth;
    private float barGap;
    private float segHeight;
    private float segGap;

    private final int bgTop;
    private final int bgBottom;
    private final int panelTop;
    private final int panelBottom;
    private final int cream;
    private final int labelColor;
    private final int rimColor;
    private final int gridColor;

    private Shader bgShader;
    private Shader panelShader;
    private Shader barGlow;

    private boolean attached;
    private long lastFrameNanos;
    private boolean drewIdle;

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!attached) {
                return;
            }
            long delta = lastFrameNanos == 0 ? 16_000_000L : frameTimeNanos - lastFrameNanos;
            if (delta < 14_000_000L) {
                Choreographer.getInstance().postFrameCallback(this);
                return;
            }
            lastFrameNanos = frameTimeNanos;
            boolean active = step(Math.min(0.05f, delta / 1_000_000_000f));
            if (active || !drewIdle) {
                invalidate();
                drewIdle = !active;
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    EqualizerView(Context context, boolean backdrop) {
        super(context);
        this.backdrop = backdrop;
        density = getResources().getDisplayMetrics().density;
        boolean light = Ui.light;
        if (light) {
            bgTop = 0xFFF8F1E4;
            bgBottom = 0xFFEAD9BF;
            panelTop = 0xFFFBF4E7;
            panelBottom = 0xFFE7D7BE;
            cream = 0xFF3D352B;
            labelColor = 0xAA3D352B;
            rimColor = 0x553D352B;
            gridColor = 0x1F3D352B;
        } else {
            bgTop = 0xFF090B10;
            bgBottom = 0xFF12161F;
            panelTop = 0xFF151923;
            panelBottom = 0xFF080A0E;
            cream = 0xFFF5F2E8;
            labelColor = 0xAAECF0F7;
            rimColor = 0x556C7890;
            gridColor = 0x18DCE4F2;
        }
        buildBandColors(light);
        textPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        textPaint.setLetterSpacing(0.16f);
        setImportantForAccessibility(backdrop
                ? IMPORTANT_FOR_ACCESSIBILITY_NO
                : IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (!backdrop) {
            setContentDescription("Live audio equalizer");
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        lastFrameNanos = 0;
        drewIdle = false;
        Choreographer.getInstance().postFrameCallback(frame);
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        Choreographer.getInstance().removeFrameCallback(frame);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) {
            return;
        }
        bgShader = new LinearGradient(0, 0, 0, h, bgTop, bgBottom, Shader.TileMode.CLAMP);
        panelShader = new LinearGradient(0, 0, 0, h, panelTop, panelBottom,
                Shader.TileMode.CLAMP);
        int[] glow = new int[NB];
        for (int i = 0; i < NB; i++) {
            glow[i] = Ui.withAlpha(bandColors[i], 0.16f);
        }
        barGlow = new LinearGradient(0, 0, w, 0, glow, null, Shader.TileMode.CLAMP);

        float corner = dp(backdrop ? 0f : 22f);
        clipPath.reset();
        if (backdrop) {
            clipPath.addRect(0, 0, w, h, Path.Direction.CW);
        } else {
            rect.set(0, 0, w, h);
            clipPath.addRoundRect(rect, corner, corner, Path.Direction.CW);
        }

        if (backdrop) {
            barAreaLeft = 0;
            barAreaRight = w;
            barAreaTop = (int) (h * 0.45f);
            barAreaBottom = h;
            barGap = dp(4f);
            barWidth = (barAreaRight - barAreaLeft - barGap * (NB - 1)) / (float) NB;
            segments = 0;
        } else {
            barAreaLeft = (int) dp(14f);
            barAreaRight = w - (int) dp(14f);
            barAreaTop = (int) dp(34f);
            barAreaBottom = h - (int) dp(18f);
            barGap = dp(5f);
            barWidth = (barAreaRight - barAreaLeft - barGap * (NB - 1)) / (float) NB;
            float area = Math.max(1f, barAreaBottom - barAreaTop);
            segments = Math.max(4, (int) Math.round(area / dp(7.4f)));
            segGap = Math.min(dp(2.2f), area * 0.08f);
            segHeight = Math.max(dp(1.4f), (area - segGap * (segments - 1)) / segments);
        }
    }

    private void buildBandColors(boolean light) {
        for (int i = 0; i < NB; i++) {
            float hue = 300f * i / (float) (NB - 1);
            float sat = light ? 0.78f : 0.88f;
            float val = light ? 0.78f : 1.0f;
            bandColors[i] = Color.HSVToColor(new float[]{hue, sat, val});
        }
    }

    /** The LED segments are brighter toward the top of each rainbow bar. */
    private int segmentColor(int band, int segment) {
        int base = bandColors[band];
        float p = segments <= 1 ? 1f : segment / (float) (segments - 1);
        float scale = 0.55f + 0.45f * p;
        return Color.rgb(
                Math.min(255, Math.round(Color.red(base) * scale)),
                Math.min(255, Math.round(Color.green(base) * scale)),
                Math.min(255, Math.round(Color.blue(base) * scale)));
    }

    /** Advances the smoothing and returns true while there is still something to paint. */
    private boolean step(float dt) {
        Engine engine = Engine.get(getContext());
        engine.bands(target);
        boolean playing = engine.isPlaying();
        float attack = 1f - (float) Math.exp(-dt / 0.045f);
        float decay = 1f - (float) Math.exp(-dt / 0.16f);
        float peakFall = dt * 0.30f;
        boolean active = false;
        for (int i = 0; i < NB; i++) {
            float t = playing ? target[i] : 0f;
            float v = level[i];
            v += (t - v) * (t > v ? attack : decay);
            if (v < 0.001f) {
                v = 0f;
            }
            level[i] = v;
            float p = peak[i] - peakFall;
            if (v > p) {
                p = v;
            }
            if (p < 0.001f) {
                p = 0f;
            }
            peak[i] = p;
            if (v > 0f || p > 0f) {
                active = true;
            }
        }
        return active || playing;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        if (backdrop) {
            drawBackdrop(canvas);
        } else {
            drawPanel(canvas);
        }
    }

    private void drawBackdrop(Canvas canvas) {
        paint.setShader(bgShader);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        paint.setShader(null);

        // Quiet horizontal guide lines, like an old studio meter scale.
        paint.setColor(gridColor);
        paint.setStrokeWidth(dp(1f));
        for (int i = 1; i <= 6; i++) {
            float y = barAreaTop + (barAreaBottom - barAreaTop) * i / 7f;
            canvas.drawLine(dp(18f), y, getWidth() - dp(18f), y, paint);
        }

        float maxHeight = (barAreaBottom - barAreaTop) * 0.72f;
        for (int i = 0; i < NB; i++) {
            float x = barAreaLeft + i * (barWidth + barGap);
            float h = Math.max(dp(2f), maxHeight * level[i]);
            float alpha = 0.16f + 0.16f * level[i];
            paint.setColor(Ui.withAlpha(bandColors[i], alpha));
            rect.set(x, barAreaBottom - h, x + barWidth, barAreaBottom);
            canvas.drawRoundRect(rect, dp(4f), dp(4f), paint);
        }
        paint.setColor(rimColor);
        paint.setAlpha((int) (Color.alpha(rimColor) * 0.6f));
        paint.setStrokeWidth(dp(1f));
        canvas.drawLine(dp(14f), barAreaBottom - dp(1f),
                getWidth() - dp(14f), barAreaBottom - dp(1f), paint);
    }

    private void drawPanel(Canvas canvas) {
        canvas.save();
        canvas.clipPath(clipPath);
        paint.setShader(panelShader);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        paint.setShader(null);

        // Subtle rainbow glow behind the light show.
        paint.setShader(barGlow);
        canvas.drawRect(barAreaLeft, barAreaTop, barAreaRight, barAreaBottom, paint);
        paint.setShader(null);

        // Meter grid.
        paint.setColor(gridColor);
        paint.setStrokeWidth(dp(1f));
        for (int i = 1; i <= 3; i++) {
            float y = barAreaTop + (barAreaBottom - barAreaTop) * i / 4f;
            canvas.drawLine(barAreaLeft, y, barAreaRight, y, paint);
        }
        float midX = getWidth() / 2f;
        canvas.drawLine(midX, barAreaTop, midX, barAreaBottom, paint);

        // Vintage legend and live indicator.
        textPaint.setTextSize(dp(9.5f));
        textPaint.setColor(labelColor);
        textPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("SPECTRUM", barAreaLeft, dp(21f), textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("STEREO", barAreaRight, dp(21f), textPaint);
        boolean playing = Engine.get(getContext()).isPlaying();
        paint.setColor(playing ? bandColors[NB - 1] : Ui.withAlpha(cream, 0.28f));
        canvas.drawCircle(barAreaRight - dp(58f), dp(17.5f), dp(3f), paint);

        if (segments <= 0) {
            canvas.restore();
            return;
        }

        // Unlit ladder first, then the lit segments rising from the bottom.
        for (int i = 0; i < NB; i++) {
            float x = barAreaLeft + i * (barWidth + barGap);
            float lv = level[i];
            int lit = Math.round(lv * segments);
            if (lit < 0) {
                lit = 0;
            } else if (lit > segments) {
                lit = segments;
            }
            int pk = Math.round(peak[i] * segments);
            pk = Math.max(0, Math.min(segments - 1, pk));
            for (int s = 0; s < segments; s++) {
                float y = barAreaBottom - (s + 1) * segHeight - s * segGap;
                rect.set(x, y, x + barWidth, y + segHeight);
                float radius = Math.min(dp(1.6f), barWidth * 0.35f);
                if (s < lit) {
                    int c = segmentColor(i, s);
                    // Faint halo on the tallest lit segment gives the LED a soft glow.
                    if (s == lit - 1) {
                        paint.setColor(Ui.withAlpha(c, 0.18f));
                        rect.set(x - dp(1.5f), y - dp(1f),
                                x + barWidth + dp(1.5f), y + segHeight + dp(1.5f));
                        canvas.drawRoundRect(rect, radius + dp(1f), radius + dp(1f), paint);
                        rect.set(x, y, x + barWidth, y + segHeight);
                    }
                    paint.setColor(c);
                } else {
                    paint.setColor(Ui.withAlpha(cream, 0.065f));
                }
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
            if (peak[i] > 0.03f) {
                float py = barAreaBottom - (pk + 1) * segHeight - pk * segGap;
                paint.setColor(Ui.withAlpha(cream, 0.85f));
                rect.set(x, py - dp(1.2f), x + barWidth, py);
                canvas.drawRoundRect(rect, dp(1f), dp(1f), paint);
            }
        }

        // Bezel lines.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.2f));
        paint.setColor(rimColor);
        rect.set(dp(1f), dp(1f), getWidth() - dp(1f), getHeight() - dp(1f));
        canvas.drawRoundRect(rect, dp(21f), dp(21f), paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    private float dp(float value) {
        return value * density;
    }
}
