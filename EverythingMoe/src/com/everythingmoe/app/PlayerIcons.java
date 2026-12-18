package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * The player's own icons, drawn with the canvas so that no image files are needed and
 * every one of them stays sharp at any size. Each icon is laid out on a 24 by 24 grid.
 */
final class PlayerIcons {

    static final int PLAY = 1;
    static final int PAUSE = 2;
    static final int PREVIOUS = 3;
    static final int NEXT = 4;
    static final int BACK = 5;
    static final int MORE = 6;
    static final int LOCK = 7;
    static final int UNLOCK = 8;
    static final int MOON = 9;
    static final int PENCIL = 10;
    static final int SHUFFLE = 11;
    static final int LOOP = 12;
    static final int LOOP_ONE = 13;
    static final int MUTE = 14;
    static final int VOLUME = 15;
    static final int TIMER = 16;
    static final int AB = 17;
    static final int EQUALIZER = 18;
    static final int SPEED = 19;
    static final int CAMERA = 20;
    static final int BACKGROUND = 21;
    static final int ROTATE = 22;
    static final int FIT = 23;
    static final int FULLSCREEN = 24;
    static final int SUBTITLE = 25;
    static final int NOTE = 26;
    static final int CHIP = 27;
    static final int PIP = 28;
    static final int CHECK = 29;
    static final int PHOTO = 30;
    static final int FOLDER = 31;

    private static final RectF BOWL = new RectF();
    private static final Path SHAPE = new Path();

    private PlayerIcons() {
    }

    /** A view that paints a single icon. */
    static final class IconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int icon;
        private int colour = Color.WHITE;

        IconView(Context context, int icon, int colour) {
            super(context);
            this.icon = icon;
            this.colour = colour;
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setIcon(int icon) {
            if (this.icon != icon) {
                this.icon = icon;
                invalidate();
            }
        }

        void setColour(int colour) {
            if (this.colour != colour) {
                this.colour = colour;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int side = Math.min(getWidth(), getHeight());
            if (side <= 0) {
                return;
            }
            paint.setColor(colour);
            canvas.save();
            canvas.translate((getWidth() - side) / 2f, (getHeight() - side) / 2f);
            canvas.scale(side / 24f, side / 24f);
            PlayerIcons.draw(canvas, icon, paint);
            canvas.restore();
        }
    }

    static void draw(Canvas canvas, int icon, Paint paint) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.7f);
        paint.setShader(null);
        switch (icon) {
            case PLAY:
                fill(canvas, paint, 8f, 4.8f, 19.2f, 12f, 8f, 19.2f);
                break;
            case PAUSE:
                round(canvas, paint, 7.4f, 5f, 10.6f, 19f, 0.6f, true);
                round(canvas, paint, 13.4f, 5f, 16.6f, 19f, 0.6f, true);
                break;
            case PREVIOUS:
                fill(canvas, paint, 4.6f, 5f, 6.6f, 19f);
                fill(canvas, paint, 19.4f, 4.6f, 8f, 12f, 19.4f, 19.4f);
                break;
            case NEXT:
                fill(canvas, paint, 17.4f, 5f, 19.4f, 19f);
                fill(canvas, paint, 4.6f, 4.6f, 16f, 12f, 4.6f, 19.4f);
                break;
            case BACK:
                line(canvas, paint, 4f, 12f, 20f, 12f);
                stroke(canvas, paint, 10.5f, 5.8f, 4f, 12f, 10.5f, 18.2f);
                break;
            case MORE:
                dot(canvas, paint, 12f, 5.2f);
                dot(canvas, paint, 12f, 12f);
                dot(canvas, paint, 12f, 18.8f);
                break;
            case LOCK:
                round(canvas, paint, 4.6f, 10.4f, 19.4f, 20.4f, 2.6f, false);
                SHAPE.reset();
                SHAPE.moveTo(8f, 10.4f);
                SHAPE.lineTo(8f, 8f);
                BOWL.set(8f, 4.2f, 16f, 12.2f);
                SHAPE.addArc(BOWL, 180f, 180f);
                SHAPE.lineTo(16f, 10.4f);
                canvas.drawPath(SHAPE, paint);
                break;
            case UNLOCK:
                round(canvas, paint, 4.6f, 10.4f, 19.4f, 20.4f, 2.6f, false);
                SHAPE.reset();
                SHAPE.moveTo(8f, 10.4f);
                SHAPE.lineTo(8f, 8f);
                BOWL.set(8f, 4.2f, 16f, 12.2f);
                SHAPE.addArc(BOWL, 180f, 90f);
                canvas.drawPath(SHAPE, paint);
                break;
            case MOON:
                SHAPE.reset();
                SHAPE.addCircle(11.4f, 12.4f, 8.6f, Path.Direction.CW);
                SHAPE.addCircle(17.6f, 8.2f, 8.6f, Path.Direction.CW);
                SHAPE.setFillType(Path.FillType.EVEN_ODD);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(SHAPE, paint);
                break;
            case PENCIL:
                stroke(canvas, paint, 3.6f, 20.4f, 5.6f, 14.4f, 14.8f, 5.2f, 18.8f, 9.2f,
                        9.6f, 18.4f, 3.6f, 20.4f);
                line(canvas, paint, 12.6f, 7.4f, 16.6f, 11.4f);
                break;
            case SHUFFLE:
                stroke(canvas, paint, 3f, 6.5f, 7.4f, 6.5f, 12.6f, 12f, 17.4f, 17.5f, 21f, 17.5f);
                stroke(canvas, paint, 3f, 17.5f, 7.4f, 17.5f, 12.6f, 12f, 17.4f, 6.5f, 21f, 6.5f);
                stroke(canvas, paint, 18.4f, 3.9f, 21f, 6.5f, 18.4f, 9.1f);
                stroke(canvas, paint, 18.4f, 14.9f, 21f, 17.5f, 18.4f, 20.1f);
                break;
            case LOOP:
            case LOOP_ONE:
                BOWL.set(3.4f, 5.4f, 20.6f, 18.6f);
                canvas.drawArc(BOWL, -55f, 300f, false, paint);
                stroke(canvas, paint, 17.2f, 2.4f, 20.6f, 5.4f, 17.2f, 8.4f);
                if (icon == LOOP_ONE) {
                    Paint text = new Paint(paint);
                    text.setStyle(Paint.Style.FILL);
                    text.setTextSize(8.4f);
                    text.setTextAlign(Paint.Align.CENTER);
                    text.setFakeBoldText(true);
                    canvas.drawText("1", 12f, 15.2f, text);
                }
                break;
            case MUTE:
            case VOLUME:
                fill(canvas, paint, 3f, 9.2f, 7f, 9.2f, 11.4f, 4.6f, 11.4f, 19.4f,
                        7f, 14.8f, 3f, 14.8f);
                if (icon == MUTE) {
                    line(canvas, paint, 14.6f, 9.4f, 20.6f, 15.4f);
                    line(canvas, paint, 20.6f, 9.4f, 14.6f, 15.4f);
                } else {
                    BOWL.set(9.4f, 8.2f, 17.4f, 16.2f);
                    canvas.drawArc(BOWL, -46f, 92f, false, paint);
                    BOWL.set(9.4f, 5.2f, 21.4f, 19.2f);
                    canvas.drawArc(BOWL, -46f, 92f, false, paint);
                }
                break;
            case TIMER:
                circle(canvas, paint, 12f, 13.4f, 7.4f);
                line(canvas, paint, 12f, 13.4f, 12f, 9.4f);
                line(canvas, paint, 12f, 13.4f, 15f, 15.4f);
                line(canvas, paint, 8.6f, 5.4f, 15.4f, 5.4f);
                line(canvas, paint, 12f, 5.4f, 12f, 3.4f);
                break;
            case AB:
                Paint letters = new Paint(paint);
                letters.setStyle(Paint.Style.FILL);
                letters.setTextSize(8.2f);
                letters.setTextAlign(Paint.Align.CENTER);
                letters.setFakeBoldText(true);
                canvas.drawText("A", 6.6f, 15.2f, letters);
                canvas.drawText("B", 17.4f, 15.2f, letters);
                letters.setStyle(Paint.Style.STROKE);
                letters.setStrokeWidth(1.4f);
                canvas.drawLine(9.4f, 9.2f, 14.6f, 9.2f, letters);
                canvas.drawLine(14.6f, 9.2f, 12.2f, 7f, letters);
                break;
            case EQUALIZER:
                line(canvas, paint, 6f, 4.6f, 6f, 19.4f);
                line(canvas, paint, 12f, 4.6f, 12f, 19.4f);
                line(canvas, paint, 18f, 4.6f, 18f, 19.4f);
                dot(canvas, paint, 6f, 9.4f);
                dot(canvas, paint, 12f, 15.2f);
                dot(canvas, paint, 18f, 7.4f);
                break;
            case SPEED:
                BOWL.set(3.6f, 6.6f, 20.4f, 23.4f);
                canvas.drawArc(BOWL, 194f, 152f, false, paint);
                line(canvas, paint, 12f, 15.4f, 16.2f, 9.6f);
                dot(canvas, paint, 12f, 15.4f);
                break;
            case CAMERA:
                round(canvas, paint, 3f, 7.4f, 21f, 19.6f, 2.6f, false);
                circle(canvas, paint, 12f, 13.4f, 3.6f);
                stroke(canvas, paint, 8.6f, 7.4f, 9.6f, 5.2f, 14.4f, 5.2f, 15.4f, 7.4f);
                break;
            case BACKGROUND:
                round(canvas, paint, 3.4f, 3.4f, 14.4f, 14.4f, 2.2f, false);
                round(canvas, paint, 9.6f, 9.6f, 20.6f, 20.6f, 2.2f, false);
                break;
            case ROTATE:
                BOWL.set(4.4f, 4.4f, 19.6f, 19.6f);
                canvas.drawArc(BOWL, -60f, 280f, false, paint);
                stroke(canvas, paint, 16.4f, 2.2f, 19.6f, 5.2f, 16.2f, 8.2f);
                round(canvas, paint, 8.6f, 9.4f, 15.4f, 15.4f, 1.6f, false);
                break;
            case FIT:
                round(canvas, paint, 2.6f, 4.6f, 21.4f, 19.4f, 1.8f, false);
                round(canvas, paint, 6.6f, 7.4f, 17.4f, 16.6f, 1.2f, false);
                break;
            case FULLSCREEN:
                stroke(canvas, paint, 3.4f, 8.4f, 3.4f, 3.4f, 8.4f, 3.4f);
                stroke(canvas, paint, 15.6f, 3.4f, 20.6f, 3.4f, 20.6f, 8.4f);
                stroke(canvas, paint, 20.6f, 15.6f, 20.6f, 20.6f, 15.6f, 20.6f);
                stroke(canvas, paint, 8.4f, 20.6f, 3.4f, 20.6f, 3.4f, 15.6f);
                break;
            case SUBTITLE:
                round(canvas, paint, 2.6f, 5.4f, 21.4f, 18.6f, 2.6f, false);
                line(canvas, paint, 6.2f, 9.6f, 17.8f, 9.6f);
                line(canvas, paint, 6.2f, 13f, 12.4f, 13f);
                line(canvas, paint, 14.6f, 13f, 17.8f, 13f);
                line(canvas, paint, 6.2f, 15.8f, 15.4f, 15.8f);
                break;
            case NOTE:
                fillCircle(canvas, paint, 8.2f, 17.6f, 2.9f);
                line(canvas, paint, 11.1f, 17.6f, 11.1f, 6.2f);
                line(canvas, paint, 11.1f, 6.2f, 18.4f, 4.4f);
                line(canvas, paint, 18.4f, 4.4f, 18.4f, 12.4f);
                break;
            case CHIP:
                round(canvas, paint, 6.4f, 6.4f, 17.6f, 17.6f, 2f, false);
                round(canvas, paint, 10f, 10f, 14f, 14f, 1f, true);
                line(canvas, paint, 9.2f, 6.4f, 9.2f, 3.4f);
                line(canvas, paint, 14.8f, 6.4f, 14.8f, 3.4f);
                line(canvas, paint, 9.2f, 17.6f, 9.2f, 20.6f);
                line(canvas, paint, 14.8f, 17.6f, 14.8f, 20.6f);
                line(canvas, paint, 6.4f, 9.2f, 3.4f, 9.2f);
                line(canvas, paint, 6.4f, 14.8f, 3.4f, 14.8f);
                line(canvas, paint, 17.6f, 9.2f, 20.6f, 9.2f);
                line(canvas, paint, 17.6f, 14.8f, 20.6f, 14.8f);
                break;
            case PIP:
                round(canvas, paint, 2.4f, 5.4f, 21.6f, 18.6f, 2.2f, false);
                round(canvas, paint, 11.4f, 10.8f, 19.2f, 16.6f, 1.4f, true);
                break;
            case CHECK:
                stroke(canvas, paint, 4.6f, 12.4f, 9.8f, 17.6f, 19.4f, 6.6f);
                break;
            case PHOTO:
                // A picture frame with a sun and two hills.
                round(canvas, paint, 2.8f, 4.6f, 21.2f, 19.4f, 2.4f, false);
                circle(canvas, paint, 8.2f, 9.2f, 1.7f);
                stroke(canvas, paint, 4.6f, 17.4f, 9.8f, 12.2f, 13.2f, 15.4f, 15.6f, 13f,
                        19.4f, 17.2f);
                break;
            case FOLDER:
                // A folder with its tab and open front.
                stroke(canvas, paint, 3f, 19.2f, 3f, 5.8f, 9.2f, 5.8f, 11.4f, 8.4f, 21f, 8.4f,
                        21f, 19.2f, 3f, 19.2f);
                line(canvas, paint, 3f, 11.4f, 21f, 11.4f);
                break;
            default:
                break;
        }
    }

    private static void line(Canvas canvas, Paint paint, float x1, float y1, float x2, float y2) {
        Paint.Style was = paint.getStyle();
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(x1, y1, x2, y2, paint);
        paint.setStyle(was);
    }

    private static void stroke(Canvas canvas, Paint paint, float... points) {
        SHAPE.reset();
        SHAPE.moveTo(points[0], points[1]);
        for (int i = 2; i + 1 < points.length; i += 2) {
            SHAPE.lineTo(points[i], points[i + 1]);
        }
        Paint.Style was = paint.getStyle();
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(SHAPE, paint);
        paint.setStyle(was);
    }

    private static void fill(Canvas canvas, Paint paint, float... points) {
        SHAPE.reset();
        SHAPE.moveTo(points[0], points[1]);
        for (int i = 2; i + 1 < points.length; i += 2) {
            SHAPE.lineTo(points[i], points[i + 1]);
        }
        SHAPE.close();
        Paint.Style was = paint.getStyle();
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(SHAPE, paint);
        paint.setStyle(was);
    }

    private static void circle(Canvas canvas, Paint paint, float cx, float cy, float r) {
        Paint.Style was = paint.getStyle();
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setStyle(was);
    }

    private static void fillCircle(Canvas canvas, Paint paint, float cx, float cy, float r) {
        Paint.Style was = paint.getStyle();
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy, r, paint);
        paint.setStyle(was);
    }

    private static void dot(Canvas canvas, Paint paint, float cx, float cy) {
        fillCircle(canvas, paint, cx, cy, 1.5f);
    }

    private static void round(Canvas canvas, Paint paint, float left, float top, float right,
                              float bottom, float radius, boolean filled) {
        BOWL.set(left, top, right, bottom);
        Paint.Style was = paint.getStyle();
        paint.setStyle(filled ? Paint.Style.FILL : Paint.Style.STROKE);
        canvas.drawRoundRect(BOWL, radius, radius, paint);
        paint.setStyle(was);
    }
}