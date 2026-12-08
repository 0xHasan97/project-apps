package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.Calendar;

/**
 * The pictures the player draws itself: a cover for a file with no artwork, and the
 * small round marks that stand in for an album picture in a list. Both take their
 * colours from the name, so the same song always has the same cover.
 */
final class Marks {

    private Marks() {
    }

    private static int[] hues(String seed) {
        int base = seed == null ? 0 : Math.abs(seed.hashCode());
        float h1 = (base % 360);
        float h2 = (h1 + 46f) % 360f;
        return new int[]{
                Color.HSVToColor(new float[]{h1, Ui.light ? 0.34f : 0.52f,
                        Ui.light ? 0.86f : 0.62f}),
                Color.HSVToColor(new float[]{h2, Ui.light ? 0.28f : 0.62f,
                        Ui.light ? 0.72f : 0.34f})
        };
    }

    /** A square cover with a soft gradient and a note in the middle. */
    static Bitmap cover(String seed, int size) {
        if (size <= 0) {
            size = 256;
        }
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        int[] colours = hues(seed);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, size, size, colours[0], colours[1],
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, size, size, paint);

        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setColor(Color.argb(38, 255, 255, 255));
        canvas.drawCircle(size * 0.22f, size * 0.2f, size * 0.42f, glow);
        canvas.drawCircle(size * 0.86f, size * 0.88f, size * 0.3f, glow);

        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setColor(Color.argb(230, 255, 255, 255));
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(size * 0.045f);
        float left = size * 0.36f;
        float right = size * 0.74f;
        float bottom = size * 0.7f;
        Path note = new Path();
        note.moveTo(left, bottom);
        note.lineTo(left, size * 0.34f);
        note.lineTo(right, size * 0.26f);
        note.lineTo(right, bottom - size * 0.06f);
        canvas.drawPath(note, ink);
        Paint solid = new Paint(Paint.ANTI_ALIAS_FLAG);
        solid.setColor(Color.argb(230, 255, 255, 255));
        RectF bar = new RectF();
        bar.set(left - size * 0.09f, bottom - size * 0.08f, left + size * 0.09f,
                bottom + size * 0.06f);
        canvas.drawRoundRect(bar, size * 0.06f, size * 0.06f, solid);
        bar.set(right - size * 0.09f, bottom - size * 0.16f, right + size * 0.09f,
                bottom - size * 0.02f);
        canvas.drawRoundRect(bar, size * 0.06f, size * 0.06f, solid);
        return bitmap;
    }

    /** A video tile: a dark plate with a play triangle. */
    static Bitmap reel(String seed, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, width), Math.max(1, height),
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        int[] colours = hues(seed);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, width, height,
                Ui.blend(Ui.SURFACE_ALT, colours[1], 0.45f),
                Ui.blend(Ui.BG, colours[0], 0.35f), Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, paint);
        Paint triangle = new Paint(Paint.ANTI_ALIAS_FLAG);
        triangle.setColor(Color.argb(210, 255, 255, 255));
        float cx = width / 2f;
        float cy = height / 2f;
        float r = Math.min(width, height) * 0.16f;
        Path play = new Path();
        play.moveTo(cx - r * 0.55f, cy - r);
        play.lineTo(cx + r * 0.85f, cy);
        play.lineTo(cx - r * 0.55f, cy + r);
        play.close();
        canvas.drawPath(play, triangle);
        return bitmap;
    }


    /** A bookmark closed from the top edge, the notch cut out of the bottom. */
    private static Path bookmark(float left, float top, float right, float bottom) {
        float w = right - left;
        float h = bottom - top;
        float notch = h * 0.26f;
        Path path = new Path();
        path.moveTo(left + w * 0.12f, top);
        path.lineTo(right - w * 0.12f, top);
        path.lineTo(right - w * 0.12f, bottom);
        path.lineTo(right - w * 0.12f - w * 0.06f, bottom - h * 0.03f);
        path.lineTo((left + right) / 2f, bottom - notch);
        path.lineTo(left + w * 0.12f + w * 0.06f, bottom - h * 0.03f);
        path.lineTo(left + w * 0.12f, bottom);
        path.close();
        return path;
    }

    static void bookmark(Canvas canvas, float left, float top, float right, float bottom,
    Paint paint, boolean filled) {
        Path path = bookmark(left, top, right, bottom);
        if (filled) {
            Paint fill = new Paint(paint);
            fill.setStyle(Paint.Style.FILL);
            canvas.drawPath(path, fill);
        } else {
            Paint stroke = hairline(paint);
            canvas.drawPath(path, stroke);
        }
    }

    /** A clock face with a hand at ten past ten, outlined or filled. */
    static void clock(Canvas canvas, float left, float top, float right, float bottom,
    Paint paint, boolean filled) {
        float cx = (left + right) / 2f;
        float cy = (top + bottom) / 2f;
        float radius = Math.min(right - left, bottom - top) / 2f - Math.max(1f, paint.getStrokeWidth() / 2f);
        if (filled) {
            Paint fill = new Paint(paint);
            fill.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, radius, fill);
            Paint hand = new Paint(paint);
            hand.setStyle(Paint.Style.STROKE);
            hand.setStrokeCap(Paint.Cap.ROUND);
            hand.setStrokeWidth(Math.max(1.5f, radius * 0.17f));
            canvas.drawLine(cx, cy, cx, cy - radius * 0.52f, hand);
            canvas.drawLine(cx, cy, cx + radius * 0.40f, cy + radius * 0.24f, hand);
        } else {
            Paint ring = hairline(paint);
            canvas.drawCircle(cx, cy, radius, ring);
            canvas.drawLine(cx, cy, cx, cy - radius * 0.56f, ring);
            canvas.drawLine(cx, cy, cx + radius * 0.46f, cy + radius * 0.28f, ring);
        }
    }
    /** A heart, outlined or filled. */
    static void heart(Canvas canvas, float left, float top, float right, float bottom,
    Paint paint, boolean filled) {
        float w = right - left;
        float h = bottom - top;
        float cx = (left + right) / 2f;
        Path path = new Path();
        path.moveTo(cx, top + h * 0.72f);
        path.cubicTo(left - w * 0.06f, top + h * 0.44f, left + w * 0.10f, top - h * 0.10f,
        cx, top + h * 0.26f);
        path.cubicTo(right - w * 0.10f, top - h * 0.10f, right + w * 0.06f, top + h * 0.44f,
        cx, top + h * 0.72f);
        path.close();
        if (filled) {
            Paint fill = new Paint(paint);
            fill.setStyle(Paint.Style.FILL);
            canvas.drawPath(path, fill);
        } else {
            canvas.drawPath(path, hairline(paint));
        }
    }

    private static Paint hairline(Paint from) {
        Paint stroke = new Paint(from);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(Math.max(1.5f, from.getStrokeWidth()));
        return stroke;
    }

    /**
    * "Just now", "12 min ago", "5 h ago", "Yesterday", "3 days ago", and the date past
    * a week, because a card has room for one short line and the exact minute stops
    * mattering once it is old.
    */
    static String when(Context context, long time) {
        if (time <= 0L) {
            return "";
        }
        long now = System.currentTimeMillis();
        long gap = Math.max(0L, now - time);
        long minutes = gap / 60000L;
        if (minutes < 1) {
            return "Just now";
        }
        if (minutes < 60) {
            return minutes + " min ago";
        }
        long hours = minutes / 60L;
        if (hours < 24) {
            return hours + (hours == 1 ? " hour ago" : " hours ago");
        }
        Calendar today = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(time);
        boolean sameDay = today.get(Calendar.YEAR) == then.get(Calendar.YEAR)
        && today.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR);
        if (sameDay) {
            return hours + " hours ago";
        }
        long days = hours / 24L;
        if (days < 2) {
            return "Yesterday";
        }
        if (days < 7) {
            return days + " days ago";
        }
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("d MMM",
        java.util.Locale.US);
        return format.format(new java.util.Date(time));
    }
    }
