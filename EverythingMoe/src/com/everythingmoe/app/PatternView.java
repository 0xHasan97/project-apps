package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * The 3 by 3 pattern grid: nine dots, a line that follows the finger through them, and
 * the order of the dots it walked through. It draws itself from the theme, so the line
 * is the accent in use and the dots are the same hairlines the rest of the app uses.
 */
final class PatternView extends View {

    interface Listener {
        void onPattern(List<Integer> cells);
    }

    private static final int SIZE = 3;

    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Integer> chosen = new ArrayList<>();
    private Listener listener;
    private boolean dragging;
    private float touchX;
    private float touchY;

    PatternView(Context context) {
        super(context);
        init();
    }

    PatternView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        dot.setStyle(Paint.Style.FILL);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Ui.dp(getContext(), 1.4f));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(getContext(), 3f));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        setBackgroundColor(0x00000000);
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void clear() {
        chosen.clear();
        invalidate();
    }

    /** The cells as the lock stores them, e.g. "0-4-8". */
    String code() {
        StringBuilder code = new StringBuilder();
        for (int cell : chosen) {
            if (code.length() > 0) {
                code.append('-');
            }
            code.append(cell);
        }
        return code.toString();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        float step = Math.min(width, height) / SIZE;
        float radius = step * 0.10f;
        float inset = (step - radius * 2) / 2f;
        ring.setColor(Ui.STROKE);
        dot.setColor(Ui.HINT);
        line.setColor(Ui.ACCENT);

        List<float[]> points = new ArrayList<>();
        for (int cell = 0; cell < SIZE * SIZE; cell++) {
            float cx = (cell % SIZE) * step + step / 2f;
            float cy = (cell / SIZE) * step + step / 2f;
            points.add(new float[]{cx, cy});
        }

        Path path = new Path();
        for (int i = 0; i < chosen.size(); i++) {
            float[] point = points.get(chosen.get(i));
            if (i == 0) {
                path.moveTo(point[0], point[1]);
            } else {
                path.lineTo(point[0], point[1]);
            }
        }
        if (dragging && touchX > 0 && touchY > 0 && !chosen.isEmpty()) {
            path.lineTo(touchX, touchY);
        }
        if (!chosen.isEmpty()) {
            canvas.drawPath(path, line);
        }

        for (int cell = 0; cell < SIZE * SIZE; cell++) {
            float[] point = points.get(cell);
            boolean on = chosen.contains(cell);
            dot.setColor(on ? Ui.ACCENT : Ui.SURFACE_ALT);
            canvas.drawCircle(point[0], point[1], radius + inset * 0.28f, dot);
            ring.setColor(on ? Ui.ACCENT : Ui.STROKE);
            canvas.drawCircle(point[0], point[1], radius + inset * 0.28f, ring);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }
        touchX = event.getX();
        touchY = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                chosen.clear();
                dragging = true;
                hit(touchX, touchY);
                break;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    hit(touchX, touchY);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (listener != null && chosen.size() > 0) {
                    listener.onPattern(new ArrayList<>(chosen));
                }
                break;
            default:
                break;
        }
        invalidate();
        return true;
    }

    private void hit(float x, float y) {
        float step = Math.min(getWidth(), getHeight()) / SIZE;
        int column = (int) (x / step);
        int row = (int) (y / step);
        if (column < 0 || column >= SIZE || row < 0 || row >= SIZE) {
            return;
        }
        float cx = column * step + step / 2f;
        float cy = row * step + step / 2f;
        float reach = step * 0.34f;
        if (Math.hypot(x - cx, y - cy) > reach) {
            return;
        }
        int cell = row * SIZE + column;
        if (!chosen.contains(cell)) {
            chosen.add(cell);
        }
    }
}
