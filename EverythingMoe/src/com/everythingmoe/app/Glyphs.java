package com.everythingmoe.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * One mark per category, drawn on a 24 unit grid and scaled to whatever size the card
 * asks for, so a 20 dp corner and a 40 dp preview are the same drawing. Every mark is a
 * few strokes of the card's own colour, with its own hue, and never a letter: the corner
 * says what the category holds at a glance.
 */
final class Glyphs {

    private static final float GRID = 24f;
    private static final float STROKE = 1.7f;

    /** Hues, one per category, so neighbouring cards never share a colour. */
    private static float hue(String id) {
        if (id == null) {
            return 150f;
        }
        switch (id) {
            case "anime": return 8f;
            case "donghua": return 32f;
            case "hentai": return 340f;
            case "hentairead": return 312f;
            case "ptubes": return 16f;
            case "asians": return 42f;
            case "ofaccts": return 208f;
            case "livecams": return 334f;
            case "onlyfans": return 201f;
            case "tiktokporn": return 184f;
            case "manga": return 150f;
            case "manhwa": return 219f;
            case "novel": return 264f;
            case "drama": return 356f;
            case "game": return 96f;
            case "apps": return 199f;
            case "ai": return 278f;
            case "search": return 165f;
            case "download": return 174f;
            case "music": return 299f;
            case "schedule": return 37f;
            case "database": return 177f;
            case "western": return 214f;
            case "movies": return 274f;
            case "livetv": return 21f;
            case "social": return 338f;
            case "cloud": return 188f;
            case "tools": return 209f;
            case "utils": return 222f;
            case "quiz": return 47f;
            case "trend": return 154f;
            case "wiki": return 29f;
            case "artboard": return 340f;
            case "vtuber": return 257f;
            case "gacha": return 25f;
            case "cosplay": return 319f;
            case "amv": return 232f;
            case "forums": return 139f;
            case "favourite": return 38f;
            case "history": return 205f;
            default: return 150f;
        }
    }

    /** The colour of a category's mark, lighter in the dark mode and deeper in the light. */
    static int tint(String id) {
        // AI and Search sit above the sections, under Favourite and History. Their
        // marks keep their own hue but are mixed palest, so they read above the
        // catalogue. Social and Cloud stay saturated: Social pink, Cloud cyan.
        boolean soft = "ai".equals(id) || "search".equals(id);
        float[] hsv = {hue(id),
                soft ? (Ui.light ? 0.34f : 0.30f) : (Ui.light ? 0.62f : 0.44f),
                soft ? (Ui.light ? 0.78f : 1f) : (Ui.light ? 0.62f : 0.98f)};
        return Color.HSVToColor(hsv);
    }

    /** Draws the category's mark inside the given square. */
    static void draw(Canvas canvas, String id, float left, float top, float size,
            Paint paint) {
        if (size <= 0f) {
            return;
        }
        Paint ink = new Paint(paint);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        canvas.save();
        canvas.translate(left, top);
        canvas.scale(size / GRID, size / GRID);
        switch (id == null ? "" : id) {
            case "anime": anime(canvas, ink); break;
            case "donghua": donghua(canvas, ink); break;
            case "hentai": hentai(canvas, ink); break;
            case "hentairead": hentairead(canvas, ink); break;
            case "ptubes": ptubes(canvas, ink); break;
            case "asians": asians(canvas, ink); break;
            case "ofaccts": ofaccts(canvas, ink); break;
            case "livecams": livecams(canvas, ink); break;
            case "onlyfans": onlyfans(canvas, ink); break;
            case "tiktokporn": tiktokporn(canvas, ink); break;
            case "manga": manga(canvas, ink); break;
            case "manhwa": manhwa(canvas, ink); break;
            case "novel": novel(canvas, ink); break;
            case "drama": drama(canvas, ink); break;
            case "game": game(canvas, ink); break;
            case "apps": apps(canvas, ink); break;
            case "ai": ai(canvas, ink); break;
            case "search": search(canvas, ink); break;
            case "social": social(canvas, ink); break;
            case "cloud": cloud(canvas, ink); break;
            case "download": download(canvas, ink); break;
            case "music": music(canvas, ink); break;
            case "schedule": schedule(canvas, ink); break;
            case "database": database(canvas, ink); break;
            case "western": western(canvas, ink); break;
            case "movies": movies(canvas, ink); break;
            case "livetv": livetv(canvas, ink); break;
            case "tools": tools(canvas, ink); break;
            case "utils": utils(canvas, ink); break;
            case "quiz": quiz(canvas, ink); break;
            case "trend": trend(canvas, ink); break;
            case "wiki": wiki(canvas, ink); break;
            case "artboard": artboard(canvas, ink); break;
            case "vtuber": vtuber(canvas, ink); break;
            case "gacha": gacha(canvas, ink); break;
            case "cosplay": cosplay(canvas, ink); break;
            case "amv": amv(canvas, ink); break;
            case "forums": forums(canvas, ink); break;
            default: grid(canvas, ink); break;
        }
        canvas.restore();
    }

    // ---- the marks -------------------------------------------------------

    /** A four-point spark with a small satellite: the AI corner of the catalogue. */
    private static void ai(Canvas c, Paint p) {
        Path spark = new Path();
        spark.moveTo(11f, 3.2f);
        spark.lineTo(13.1f, 8.9f);
        spark.lineTo(18.8f, 11f);
        spark.lineTo(13.1f, 13.1f);
        spark.lineTo(11f, 18.8f);
        spark.lineTo(8.9f, 13.1f);
        spark.lineTo(3.2f, 11f);
        spark.lineTo(8.9f, 8.9f);
        spark.close();
        c.drawPath(spark, fill(p));
        dot(c, p, 19.2f, 4.6f, 1.3f);
        dot(c, p, 18.4f, 19.4f, 0.9f);
    }

    /** A magnifying glass over two lines of results. */
    private static void search(Canvas c, Paint p) {
        circle(c, p, 10.5f, 10.5f, 5.6f, false);
        line(c, p, 14.6f, 14.6f, 20.5f, 20.5f);
        line(c, p, 7.8f, 9.4f, 13.2f, 9.4f);
        line(c, p, 7.8f, 12f, 11.4f, 12f);
    }


    /** Three connected people: a network, not a single site. */
    private static void social(Canvas c, Paint p) {
        circle(c, p, 12f, 12f, 3f, false);
        circle(c, p, 5.2f, 6.2f, 2f, false);
        circle(c, p, 18.8f, 6.2f, 2f, false);
        circle(c, p, 12f, 19.4f, 2f, false);
        line(c, p, 9.9f, 9.9f, 6.5f, 7.2f);
        line(c, p, 14.1f, 9.9f, 17.5f, 7.2f);
        line(c, p, 12f, 15f, 12f, 17.4f);
    }

    /** A cloud with an arrow: storage that leaves the phone, not a folder. */
    private static void cloud(Canvas c, Paint p) {
        Path body = new Path();
        body.moveTo(7.2f, 17.4f);
        body.cubicTo(4.6f, 17.4f, 3.2f, 15.8f, 3.2f, 13.8f);
        body.cubicTo(3.2f, 11.6f, 4.8f, 10.2f, 6.8f, 10.1f);
        body.cubicTo(7.4f, 7.4f, 9.5f, 5.8f, 12f, 5.8f);
        body.cubicTo(14.5f, 5.8f, 16.6f, 7.4f, 17.2f, 10.1f);
        body.cubicTo(19.4f, 10.2f, 20.8f, 11.7f, 20.8f, 13.8f);
        body.cubicTo(20.8f, 15.8f, 19.4f, 17.4f, 16.8f, 17.4f);
        body.close();
        c.drawPath(body, p);
        line(c, p, 12f, 18.6f, 12f, 11.6f);
        path(c, p, 9.4f, 14.2f, 12f, 11.6f, 14.6f, 14.2f);
    }

    /** An anime face on a screen: the smile, the eyes and the stand. */
    private static void anime(Canvas c, Paint p) {
        round(c, p, 3f, 4.5f, 21f, 18f, 3f, false);
        dot(c, p, 9f, 10f, 1.1f);
        dot(c, p, 15f, 10f, 1.1f);
        path(c, p, 9.4f, 13.8f, 12f, 15.4f, 14.6f, 13.8f);
        line(c, p, 12f, 18f, 12f, 20.2f);
        line(c, p, 8.6f, 21.2f, 15.4f, 21.2f);
    }

    /** A lantern: the body, the ribs, the hanger and the tassel. */
    private static void donghua(Canvas c, Paint p) {
        Path body = new Path();
        body.moveTo(7.6f, 6.2f);
        body.lineTo(16.4f, 6.2f);
        body.cubicTo(19f, 8.6f, 19f, 15.4f, 16.4f, 17.8f);
        body.lineTo(7.6f, 17.8f);
        body.cubicTo(5f, 15.4f, 5f, 8.6f, 7.6f, 6.2f);
        body.close();
        c.drawPath(body, p);
        for (float x = 9.4f; x <= 14.7f; x += 2.65f) {
            line(c, p, x, 7.2f, x, 16.8f);
        }
        line(c, p, 8f, 6.2f, 16f, 6.2f);
        line(c, p, 8f, 17.8f, 16f, 17.8f);
        line(c, p, 12f, 3f, 12f, 6.2f);
        line(c, p, 12f, 17.8f, 12f, 21.5f);
    }

    /** A flame, the abstract mark for the adult side of the catalogue. */
    private static void hentai(Canvas c, Paint p) {
        Path flame = new Path();
        flame.moveTo(12f, 3f);
        flame.cubicTo(12.4f, 6.6f, 7.4f, 8.8f, 7.4f, 13.6f);
        flame.cubicTo(7.4f, 17.6f, 9.4f, 21f, 12f, 21f);
        flame.cubicTo(14.6f, 21f, 16.6f, 17.6f, 16.6f, 13.6f);
        flame.cubicTo(16.6f, 10.2f, 14f, 8.4f, 13.4f, 5.6f);
        flame.cubicTo(13.2f, 8.6f, 11.4f, 9.8f, 11.4f, 12.2f);
        flame.cubicTo(11.4f, 14.2f, 10.2f, 15.4f, 10.2f, 16.6f);
        flame.cubicTo(10.2f, 18.4f, 11f, 19.4f, 12f, 19.4f);
        c.drawPath(flame, p);
    }

    /** An open book with a heart on the page: the reading side of the adult catalogue. */
    private static void hentairead(Canvas c, Paint p) {
        openBook(c, p);
        heart(c, p, 16.4f, 11.6f, 2.2f);
    }

    /** A play button in a frame. */
    private static void ptubes(Canvas c, Paint p) {
        round(c, p, 3f, 5f, 21f, 19f, 3.5f, false);
        Path play = new Path();
        play.moveTo(9.8f, 8.6f);
        play.lineTo(16.2f, 12f);
        play.lineTo(9.8f, 15.4f);
        play.close();
        Paint fill = fill(p);
        c.drawPath(play, fill);
    }

    /** A torii gate. */
    private static void asians(Canvas c, Paint p) {
        line(c, p, 3.2f, 5.6f, 20.8f, 5.6f);
        line(c, p, 5.2f, 9.2f, 18.8f, 9.2f);
        line(c, p, 6.8f, 9.2f, 6.8f, 20.6f);
        line(c, p, 17.2f, 9.2f, 17.2f, 20.6f);
        line(c, p, 12f, 9.2f, 12f, 20.6f);
        line(c, p, 4.4f, 5.6f, 5.6f, 3.2f);
        line(c, p, 19.6f, 5.6f, 18.4f, 3.2f);
    }

    /** A person: the accounts behind the site. */
    private static void ofaccts(Canvas c, Paint p) {
        circle(c, p, 12f, 8.2f, 3.8f, false);
        Path shoulders = new Path();
        shoulders.moveTo(4.4f, 20.8f);
        shoulders.cubicTo(4.4f, 15.6f, 8f, 13.6f, 12f, 13.6f);
        shoulders.cubicTo(16f, 13.6f, 19.6f, 15.6f, 19.6f, 20.8f);
        c.drawPath(shoulders, p);
    }

    /** A webcam on its stand. */
    private static void livecams(Canvas c, Paint p) {
        circle(c, p, 12f, 10.4f, 4.8f, false);
        circle(c, p, 12f, 10.4f, 1.8f, true);
        Path stand = new Path();
        stand.moveTo(5.2f, 18.4f);
        stand.cubicTo(5.2f, 16f, 8.2f, 15.2f, 12f, 15.2f);
        stand.cubicTo(15.8f, 15.2f, 18.8f, 16f, 18.8f, 18.4f);
        c.drawPath(stand, p);
        line(c, p, 7.4f, 21.4f, 16.6f, 21.4f);
    }

    /** A star. */
    private static void onlyfans(Canvas c, Paint p) {
        star(c, p, 12f, 12f, 9f);
    }

    /** A music note. */
    private static void tiktokporn(Canvas c, Paint p) {
        circle(c, p, 7.6f, 17.4f, 2.4f, true);
        line(c, p, 10f, 17.4f, 10f, 5.6f);
        Path flag = new Path();
        flag.moveTo(10f, 5.6f);
        flag.cubicTo(12.6f, 6.2f, 15f, 7.6f, 15f, 10.4f);
        c.drawPath(flag, p);
    }

    /** An open book. */
    private static void manga(Canvas c, Paint p) {
        openBook(c, p);
    }

    /** Three stacked books, the Korean shelf. */
    private static void manhwa(Canvas c, Paint p) {
        round(c, p, 5.4f, 4f, 19f, 8.4f, 1.4f, false);
        round(c, p, 4f, 10f, 20f, 14.4f, 1.4f, false);
        round(c, p, 5.4f, 16f, 19f, 20.4f, 1.4f, false);
        line(c, p, 7.6f, 4f, 7.6f, 8.4f);
        line(c, p, 6.2f, 10f, 6.2f, 14.4f);
        line(c, p, 7.6f, 16f, 7.6f, 20.4f);
    }

    /** A closed book with its bookmark. */
    private static void novel(Canvas c, Paint p) {
        round(c, p, 5.6f, 3.6f, 18.6f, 20.4f, 2.2f, false);
        line(c, p, 8.8f, 3.6f, 8.8f, 20.4f);
        Path mark = new Path();
        mark.moveTo(13.4f, 3.6f);
        mark.lineTo(16.6f, 3.6f);
        mark.lineTo(16.6f, 9.4f);
        mark.lineTo(15f, 7.8f);
        mark.lineTo(13.4f, 9.4f);
        mark.close();
        c.drawPath(mark, fill(p));
    }

    /** A stage with its proscenium and the swag over it. */
    private static void drama(Canvas c, Paint p) {
        round(c, p, 3.4f, 5.2f, 20.6f, 19.8f, 2.2f, false);
        Path swag = new Path();
        swag.moveTo(3.6f, 8f);
        swag.cubicTo(6.6f, 12.2f, 9.4f, 12.2f, 12f, 8f);
        swag.cubicTo(14.6f, 12.2f, 17.4f, 12.2f, 20.4f, 8f);
        c.drawPath(swag, p);
        Path left = new Path();
        left.moveTo(4.4f, 6.6f);
        left.cubicTo(7.2f, 10f, 7.2f, 15.4f, 4.4f, 19.4f);
        c.drawPath(left, p);
        Path right = new Path();
        right.moveTo(19.6f, 6.6f);
        right.cubicTo(16.8f, 10f, 16.8f, 15.4f, 19.6f, 19.4f);
        c.drawPath(right, p);
    }
    /** A controller. */
    private static void game(Canvas c, Paint p) {
        round(c, p, 2.6f, 7f, 21.4f, 17.4f, 5f, false);
        line(c, p, 8f, 10.2f, 8f, 14.2f);
        line(c, p, 6f, 12.2f, 10f, 12.2f);
        dot(c, p, 15.6f, 11f, 1.1f);
        dot(c, p, 18f, 13.4f, 1.1f);
    }

    /** Four rounded squares. */
    private static void apps(Canvas c, Paint p) {
        round(c, p, 4f, 4f, 10.8f, 10.8f, 2f, false);
        round(c, p, 13.2f, 4f, 20f, 10.8f, 2f, false);
        round(c, p, 4f, 13.2f, 10.8f, 20f, 2f, false);
        round(c, p, 13.2f, 13.2f, 20f, 20f, 2f, false);
    }

    /** An arrow into a tray. */
    private static void download(Canvas c, Paint p) {
        line(c, p, 12f, 3.4f, 12f, 14.4f);
        path(c, p, 7.6f, 10f, 12f, 14.4f, 16.4f, 10f);
        Path tray = new Path();
        tray.moveTo(4.4f, 15f);
        tray.lineTo(4.4f, 18.6f);
        tray.cubicTo(4.4f, 20f, 5.4f, 21f, 6.8f, 21f);
        tray.lineTo(17.2f, 21f);
        tray.cubicTo(18.6f, 21f, 19.6f, 20f, 19.6f, 18.6f);
        tray.lineTo(19.6f, 15f);
        c.drawPath(tray, p);
    }

    /** Headphones. */
    private static void music(Canvas c, Paint p) {
        Path band = new Path();
        band.moveTo(4.6f, 14.4f);
        band.lineTo(4.6f, 12.2f);
        band.cubicTo(4.6f, 8f, 8f, 4.4f, 12f, 4.4f);
        band.cubicTo(16f, 4.4f, 19.4f, 8f, 19.4f, 12.2f);
        band.lineTo(19.4f, 14.4f);
        c.drawPath(band, p);
        round(c, p, 3f, 13.4f, 6.8f, 19.6f, 1.7f, false);
        round(c, p, 17.2f, 13.4f, 21f, 19.6f, 1.7f, false);
    }

    /** A calendar. */
    private static void schedule(Canvas c, Paint p) {
        round(c, p, 3.4f, 5.4f, 20.6f, 20.4f, 2.4f, false);
        line(c, p, 3.4f, 10f, 20.6f, 10f);
        line(c, p, 8f, 3f, 8f, 7.2f);
        line(c, p, 16f, 3f, 16f, 7.2f);
        dot(c, p, 8f, 13.6f, 1f);
        dot(c, p, 12f, 13.6f, 1f);
        dot(c, p, 16f, 13.6f, 1f);
        dot(c, p, 8f, 17.2f, 1f);
        dot(c, p, 12f, 17.2f, 1f);
    }

    /** A radar: the rings and the sweep. */
    private static void database(Canvas c, Paint p) {
        circle(c, p, 12f, 12.4f, 3f, false);
        circle(c, p, 12f, 12.4f, 6.2f, false);
        circle(c, p, 12f, 12.4f, 9.4f, false);
        line(c, p, 12f, 12.4f, 18.4f, 6f);
        dot(c, p, 12f, 12.4f, 1f);
    }

    /** A globe. */
    private static void western(Canvas c, Paint p) {
        circle(c, p, 12f, 12f, 8.6f, false);
        line(c, p, 3.4f, 12f, 20.6f, 12f);
        line(c, p, 12f, 3.4f, 12f, 20.6f);
        Path meridian = new Path();
        meridian.moveTo(6f, 5.6f);
        meridian.cubicTo(9.6f, 8.6f, 9.6f, 15.4f, 6f, 18.4f);
        c.drawPath(meridian, p);
        Path meridian2 = new Path();
        meridian2.moveTo(18f, 5.6f);
        meridian2.cubicTo(14.4f, 8.6f, 14.4f, 15.4f, 18f, 18.4f);
        c.drawPath(meridian2, p);
    }

    /** A clapperboard. */
    private static void movies(Canvas c, Paint p) {
        round(c, p, 3.4f, 9.4f, 20.6f, 20.4f, 2.2f, false);
        Path board = new Path();
        board.moveTo(3.6f, 9.2f);
        board.lineTo(5.2f, 4.6f);
        board.lineTo(20.4f, 6.8f);
        board.lineTo(18.8f, 11.4f);
        board.close();
        c.drawPath(board, p);
        line(c, p, 8.4f, 4.9f, 7f, 9.8f);
        line(c, p, 12.2f, 5.5f, 10.8f, 10.4f);
        line(c, p, 16f, 6.1f, 14.6f, 11f);
    }

    /** A television with its antenna and a play sign. */
    private static void livetv(Canvas c, Paint p) {
        round(c, p, 3.4f, 6.6f, 20.6f, 19f, 2.4f, false);
        line(c, p, 8f, 3f, 11f, 6.6f);
        line(c, p, 16f, 3f, 13f, 6.6f);
        Path play = new Path();
        play.moveTo(10.6f, 10.6f);
        play.lineTo(15f, 12.8f);
        play.lineTo(10.6f, 15f);
        play.close();
        c.drawPath(play, fill(p));
    }

    /** A wrench. */
    private static void tools(Canvas c, Paint p) {
        c.drawArc(new RectF(4.4f, 3.4f, 12.4f, 11.4f), 40f, 260f, false, p);
        line(c, p, 9.2f, 8.6f, 19.4f, 18.8f);
        line(c, p, 17.2f, 20.8f, 20.8f, 17.2f);
    }

    /** Three sliders. */
    private static void utils(Canvas c, Paint p) {
        line(c, p, 3.6f, 7f, 20.4f, 7f);
        line(c, p, 3.6f, 12f, 20.4f, 12f);
        line(c, p, 3.6f, 17f, 20.4f, 17f);
        circle(c, p, 8.6f, 7f, 2.4f, false);
        circle(c, p, 15.4f, 12f, 2.4f, false);
        circle(c, p, 10.4f, 17f, 2.4f, false);
    }

    /** A question mark in a ring. */
    private static void quiz(Canvas c, Paint p) {
        circle(c, p, 12f, 12f, 8.6f, false);
        Path hook = new Path();
        hook.moveTo(9.4f, 9.4f);
        hook.cubicTo(9.6f, 7.4f, 11f, 6.4f, 12.6f, 6.4f);
        hook.cubicTo(14.4f, 6.4f, 15.4f, 7.6f, 15.4f, 9.2f);
        hook.cubicTo(15.4f, 11.4f, 12.4f, 11.4f, 12.4f, 14f);
        c.drawPath(hook, p);
        dot(c, p, 12.4f, 17f, 1.1f);
    }

    /** A chart rising. */
    private static void trend(Canvas c, Paint p) {
        path(c, p, 3.8f, 18.4f, 8.8f, 12.6f, 12.6f, 15.4f, 20f, 7.4f);
        path(c, p, 15.2f, 7.4f, 20.4f, 7.4f, 20.4f, 12.4f);
    }

    /** A compass. */
    private static void wiki(Canvas c, Paint p) {
        circle(c, p, 12f, 12f, 8.6f, false);
        Path needle = new Path();
        needle.moveTo(15.6f, 8.4f);
        needle.lineTo(13f, 13f);
        needle.lineTo(8.4f, 15.6f);
        needle.lineTo(11f, 11f);
        needle.close();
        c.drawPath(needle, fill(p));
    }

    /** A picture: frame, hills and a sun. */
    private static void artboard(Canvas c, Paint p) {
        round(c, p, 3.4f, 4.8f, 20.6f, 19.2f, 2.4f, false);
        path(c, p, 5.6f, 16.8f, 10f, 11f, 13.4f, 15.2f, 15.8f, 13f, 18.6f, 16.8f);
        dot(c, p, 16.2f, 8.8f, 1.6f);
    }

    /** A headset with its visor. */
    private static void vtuber(Canvas c, Paint p) {
        Path band = new Path();
        band.moveTo(3.4f, 11.4f);
        band.cubicTo(3.4f, 6.4f, 7f, 3.2f, 12f, 3.2f);
        band.cubicTo(17f, 3.2f, 20.6f, 6.4f, 20.6f, 11.4f);
        c.drawPath(band, p);
        round(c, p, 4.4f, 9f, 19.6f, 17f, 3.6f, false);
        dot(c, p, 9f, 13f, 1.5f);
        dot(c, p, 15f, 13f, 1.5f);
    }

    /** A capsule. */
    private static void gacha(Canvas c, Paint p) {
        circle(c, p, 12f, 12f, 8.4f, false);
        line(c, p, 3.9f, 12f, 20.1f, 12f);
        dot(c, p, 9f, 15.4f, 1f);
        dot(c, p, 12.4f, 16.8f, 1f);
        dot(c, p, 14.8f, 14.6f, 1f);
    }

    /** A mask. */
    private static void cosplay(Canvas c, Paint p) {
        Path mask = new Path();
        mask.moveTo(12f, 3.4f);
        mask.cubicTo(17.2f, 3.4f, 20.6f, 6f, 20.6f, 11.4f);
        mask.cubicTo(20.6f, 16.6f, 16.8f, 20.6f, 12f, 20.6f);
        mask.cubicTo(7.2f, 20.6f, 3.4f, 16.6f, 3.4f, 11.4f);
        mask.cubicTo(3.4f, 6f, 6.8f, 3.4f, 12f, 3.4f);
        mask.close();
        c.drawPath(mask, p);
        // The two eyes, small and set wide, so the mask reads as a face at 24 dp.
        dot(c, p, 8.6f, 10.2f, 1.3f);
        dot(c, p, 15.4f, 10.2f, 1.3f);
        // The mouth, a small even arc.
        c.drawArc(new RectF(9.6f, 12.6f, 14.4f, 16.6f), 20f, 140f, false, p);
    }

    /** A film frame with a note inside. */
    private static void amv(Canvas c, Paint p) {
        round(c, p, 3f, 5.6f, 21f, 18.4f, 2.4f, false);
        line(c, p, 6.4f, 5.6f, 6.4f, 18.4f);
        line(c, p, 17.6f, 5.6f, 17.6f, 18.4f);
        dot(c, p, 4.7f, 8.2f, 0.9f);
        dot(c, p, 4.7f, 12f, 0.9f);
        dot(c, p, 4.7f, 15.8f, 0.9f);
        dot(c, p, 19.3f, 8.2f, 0.9f);
        dot(c, p, 19.3f, 12f, 0.9f);
        dot(c, p, 19.3f, 15.8f, 0.9f);
        dot(c, p, 10f, 14.6f, 1.7f);
        line(c, p, 11.7f, 14.6f, 11.7f, 8.6f);
        Path flag = new Path();
        flag.moveTo(11.7f, 8.6f);
        flag.cubicTo(13.6f, 9f, 15f, 10f, 15f, 11.6f);
        c.drawPath(flag, p);
    }

    /** Two speech bubbles. */
    private static void forums(Canvas c, Paint p) {
        Path first = new Path();
        first.addRoundRect(new RectF(3.6f, 4.4f, 15f, 12.4f), 3f, 3f, Path.Direction.CW);
        first.moveTo(6.8f, 12.2f);
        first.lineTo(6.8f, 15.4f);
        first.lineTo(10.6f, 12.2f);
        c.drawPath(first, p);
        Path second = new Path();
        second.addRoundRect(new RectF(9.4f, 10.8f, 20.4f, 18.6f), 3f, 3f, Path.Direction.CW);
        second.moveTo(16.4f, 18.4f);
        second.lineTo(16.4f, 21.4f);
        second.lineTo(13f, 18.4f);
        c.drawPath(second, p);
    }

    /** The fallback, so a new category is never drawn as nothing. */
    private static void grid(Canvas c, Paint p) {
        round(c, p, 3.6f, 3.6f, 20.4f, 20.4f, 3f, false);
        line(c, p, 8.4f, 8.4f, 15.6f, 15.6f);
        line(c, p, 15.6f, 8.4f, 8.4f, 15.6f);
    }

    // ---- the drawing helpers ---------------------------------------------

    private static void openBook(Canvas c, Paint p) {
        Path book = new Path();
        book.moveTo(3f, 6.6f);
        book.cubicTo(6f, 5.2f, 9.6f, 5.3f, 12f, 6.8f);
        book.cubicTo(14.4f, 5.3f, 18f, 5.2f, 21f, 6.6f);
        book.lineTo(21f, 18f);
        book.cubicTo(18f, 16.6f, 14.4f, 16.7f, 12f, 18.2f);
        book.cubicTo(9.6f, 16.7f, 6f, 16.6f, 3f, 18f);
        book.close();
        c.drawPath(book, p);
        line(c, p, 12f, 7f, 12f, 18.2f);
    }

    private static void heart(Canvas c, Paint p, float cx, float cy, float size) {
        Path path = new Path();
        path.moveTo(cx, cy + size * 0.75f);
        path.cubicTo(cx - size * 1.15f, cy + size * 0.05f, cx - size * 0.9f,
                cy - size * 1.05f, cx, cy - size * 0.3f);
        path.cubicTo(cx + size * 0.9f, cy - size * 1.05f, cx + size * 1.15f,
                cy + size * 0.05f, cx, cy + size * 0.75f);
        path.close();
        c.drawPath(path, p);
    }

    private static void star(Canvas c, Paint p, float cx, float cy, float radius) {
        Path path = new Path();
        for (int i = 0; i < 10; i++) {
            double angle = Math.toRadians(-90 + i * 36);
            float r = (i % 2 == 0) ? radius : radius * 0.44f;
            float x = cx + (float) Math.cos(angle) * r;
            float y = cy + (float) Math.sin(angle) * r;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
        c.drawPath(path, p);
    }

    private static void round(Canvas c, Paint p, float left, float top, float right,
            float bottom, float radius, boolean filled) {
        RectF box = new RectF(left, top, right, bottom);
        c.drawRoundRect(box, radius, radius, filled ? fill(p) : p);
    }

    private static void circle(Canvas c, Paint p, float cx, float cy, float radius,
            boolean filled) {
        c.drawCircle(cx, cy, radius, filled ? fill(p) : p);
    }

    private static void dot(Canvas c, Paint p, float cx, float cy, float radius) {
        c.drawCircle(cx, cy, radius, fill(p));
    }

    private static void line(Canvas c, Paint p, float x1, float y1, float x2, float y2) {
        c.drawLine(x1, y1, x2, y2, p);
    }

    private static void path(Canvas c, Paint p, float... points) {
        Path path = new Path();
        for (int i = 0; i + 1 < points.length; i += 2) {
            if (i == 0) {
                path.moveTo(points[0], points[1]);
            } else {
                path.lineTo(points[i], points[i + 1]);
            }
        }
        c.drawPath(path, p);
    }

    private static Paint fill(Paint from) {
        Paint fill = new Paint(from);
        fill.setStyle(Paint.Style.FILL);
        return fill;
    }
}