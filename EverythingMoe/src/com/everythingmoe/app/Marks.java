package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.Calendar;

/**
 * The marks the collections draw with: a bookmark for a favourite, a clock for history.
 * Every stroke is taken from whatever colour the canvas carries, so the same drawing is
 * outlined or filled, on a card or in a bar, in any theme.
 */
final class Marks {

private Marks() {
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
