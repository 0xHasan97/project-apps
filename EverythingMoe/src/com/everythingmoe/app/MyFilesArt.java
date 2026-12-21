package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The small drawn marks the My Files screens use: folder, file kinds, the tabs and the
 * action icons. They are drawn with paths so they stay sharp at any size and never
 * depend on an emoji font.
 */
final class MyFilesArt {

    static final int BACK = 1;
    static final int CHEVRON = 2;
    static final int PLUS = 3;
    static final int SEARCH = 4;
    static final int VIEW = 5;
    static final int SORT = 6;
    static final int DOTS = 7;
    static final int FOLDER = 8;
    static final int IMAGE = 9;
    static final int VIDEO = 10;
    static final int AUDIO = 11;
    static final int DOC = 12;
    static final int APK = 13;
    static final int ARCHIVE = 14;
    static final int APPS = 15;
    static final int CLOCK = 16;
    static final int BROOM = 17;
    static final int SHARE = 18;
    static final int TAG = 19;
    static final int MOVE = 20;
    static final int TRASH = 21;
    static final int CHECK = 22;
    static final int DOWNLOAD = 23;
    static final int BLUETOOTH = 24;
    static final int CHAT = 25;
    static final int FILE = 26;
    static final int CHEVRON_UP = 27;
    static final int CHEVRON_DOWN = 28;
    static final int ROWS = 29;
    static final int MASONRY = 30;
    static final int ARROW_DOWN = 31;
    static final int ARROW_UP = 32;
    static final int UPDOWN = 33;
    static final int PHONE = 34;
    static final int SD = 35;
    static final int TRI_UP = 36;
    static final int TRI_DOWN = 37;

    static final int BLUE = 0xFF2E7DFF;
    static final int FOLDER_BLUE = 0xFF57B4F0;
    static final int PAGE = 0xFF5A6470;

    private MyFilesArt() {
    }

    // ---------------------------------------------------------------- icons

    private static final class Icon extends Drawable {
        final int kind;
        final int color;
        final int px;

        Icon(int kind, int color, int px) {
            this.kind = kind;
            this.color = color;
            this.px = px;
        }

        @Override
        public int getIntrinsicWidth() {
            return px;
        }

        @Override
        public int getIntrinsicHeight() {
            return px;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height()) / 24f;
            if (s <= 0f) {
                return;
            }
            canvas.save();
            canvas.translate(b.left + (b.width() - 24f * s) / 2f,
                    b.top + (b.height() - 24f * s) / 2f);
            canvas.scale(s, s);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);
            stroke(p, 2f);
            Path path = new Path();
            switch (kind) {
                case BACK:
                    path.moveTo(15f, 4.5f);
                    path.lineTo(7.5f, 12f);
                    path.lineTo(15f, 19.5f);
                    p.setStrokeWidth(2.2f);
                    canvas.drawPath(path, p);
                    break;
                case CHEVRON:
                    path.moveTo(9f, 5f);
                    path.lineTo(16f, 12f);
                    path.lineTo(9f, 19f);
                    canvas.drawPath(path, p);
                    break;
                case ROWS:
                    p.setStrokeWidth(1.8f);
                    RectF row1 = new RectF(4f, 5f, 20f, 10.8f);
                    canvas.drawRoundRect(row1, 2.2f, 2.2f, p);
                    RectF row2 = new RectF(4f, 13.2f, 20f, 19f);
                    canvas.drawRoundRect(row2, 2.2f, 2.2f, p);
                    break;
                case MASONRY:
                    p.setStrokeWidth(1.8f);
                    RectF w1 = new RectF(4f, 4f, 11.4f, 20f);
                    canvas.drawRoundRect(w1, 1.6f, 1.6f, p);
                    RectF w2 = new RectF(12.6f, 4f, 20f, 12.6f);
                    canvas.drawRoundRect(w2, 1.6f, 1.6f, p);
                    RectF w3 = new RectF(12.6f, 14f, 20f, 20f);
                    canvas.drawRoundRect(w3, 1.6f, 1.6f, p);
                    break;
                case ARROW_DOWN:
                    p.setStrokeWidth(1.9f);
                    canvas.drawLine(12f, 4.5f, 12f, 19f, p);
                    path.moveTo(7.8f, 14.8f);
                    path.lineTo(12f, 19.2f);
                    path.lineTo(16.2f, 14.8f);
                    canvas.drawPath(path, p);
                    break;
                case ARROW_UP:
                    p.setStrokeWidth(1.9f);
                    canvas.drawLine(12f, 19.5f, 12f, 5f, p);
                    path.moveTo(7.8f, 9.2f);
                    path.lineTo(12f, 4.8f);
                    path.lineTo(16.2f, 9.2f);
                    canvas.drawPath(path, p);
                    break;
                case UPDOWN:
                    p.setStrokeWidth(2f);
                    path.moveTo(8f, 10f);
                    path.lineTo(12f, 5.6f);
                    path.lineTo(16f, 10f);
                    path.moveTo(8f, 14f);
                    path.lineTo(12f, 18.4f);
                    path.lineTo(16f, 14f);
                    canvas.drawPath(path, p);
                    break;
                case PHONE:
                    p.setStyle(Paint.Style.FILL);
                    RectF phone = new RectF(7f, 2.6f, 17f, 21.4f);
                    canvas.drawRoundRect(phone, 2.6f, 2.6f, p);
                    break;
                case SD:
                    p.setStyle(Paint.Style.FILL);
                    RectF card = new RectF(6f, 3.4f, 18f, 20.6f);
                    canvas.drawRoundRect(card, 2f, 2f, p);
                    break;
                case TRI_UP:
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(12f, 8.4f);
                    path.lineTo(7.4f, 15.4f);
                    path.lineTo(16.6f, 15.4f);
                    path.close();
                    canvas.drawPath(path, p);
                    break;
                case TRI_DOWN:
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(12f, 15.6f);
                    path.lineTo(7.4f, 8.6f);
                    path.lineTo(16.6f, 8.6f);
                    path.close();
                    canvas.drawPath(path, p);
                    break;
                case CHEVRON_UP:
                    path.moveTo(5f, 15f);
                    path.lineTo(12f, 8f);
                    path.lineTo(19f, 15f);
                    canvas.drawPath(path, p);
                    break;
                case CHEVRON_DOWN:
                    path.moveTo(5f, 9f);
                    path.lineTo(12f, 16f);
                    path.lineTo(19f, 9f);
                    canvas.drawPath(path, p);
                    break;
                case PLUS:
                    p.setStrokeWidth(2.2f);
                    canvas.drawLine(12f, 5f, 12f, 19f, p);
                    canvas.drawLine(5f, 12f, 19f, 12f, p);
                    break;
                case SEARCH:
                    canvas.drawCircle(10.5f, 10.5f, 6f, p);
                    canvas.drawLine(15.2f, 15.2f, 20f, 20f, p);
                    break;
                case VIEW:
                    RectF box = new RectF();
                    p.setStrokeWidth(1.8f);
                    box.set(4f, 4f, 10.2f, 10.2f);
                    canvas.drawRoundRect(box, 1.4f, 1.4f, p);
                    box.set(13.8f, 4f, 20f, 10.2f);
                    canvas.drawRoundRect(box, 1.4f, 1.4f, p);
                    box.set(4f, 13.8f, 10.2f, 20f);
                    canvas.drawRoundRect(box, 1.4f, 1.4f, p);
                    box.set(13.8f, 13.8f, 20f, 20f);
                    canvas.drawRoundRect(box, 1.4f, 1.4f, p);
                    break;
                case SORT:
                    canvas.drawLine(4f, 6.5f, 14f, 6.5f, p);
                    canvas.drawLine(4f, 12f, 12f, 12f, p);
                    canvas.drawLine(4f, 17.5f, 9.5f, 17.5f, p);
                    canvas.drawLine(18f, 6f, 18f, 18f, p);
                    path.moveTo(15f, 15f);
                    path.lineTo(18f, 18f);
                    path.lineTo(21f, 15f);
                    canvas.drawPath(path, p);
                    break;
                case DOTS:
                    p.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(12f, 5.5f, 1.7f, p);
                    canvas.drawCircle(12f, 12f, 1.7f, p);
                    canvas.drawCircle(12f, 18.5f, 1.7f, p);
                    break;
                case FOLDER:
                    p.setStyle(Paint.Style.FILL);
                    path.reset();
                    path.moveTo(2.2f, 7.6f);
                    path.quadTo(2.2f, 5.4f, 4.4f, 5.4f);
                    path.lineTo(9.2f, 5.4f);
                    path.lineTo(11.2f, 7.6f);
                    path.lineTo(19.6f, 7.6f);
                    path.quadTo(21.8f, 7.6f, 21.8f, 9.8f);
                    path.lineTo(21.8f, 17.4f);
                    path.quadTo(21.8f, 19.6f, 19.6f, 19.6f);
                    path.lineTo(4.4f, 19.6f);
                    path.quadTo(2.2f, 19.6f, 2.2f, 17.4f);
                    path.close();
                    canvas.drawPath(path, p);
                    break;
                case IMAGE:
                    p.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(8.4f, 9f, 1.7f, p);
                    path.reset();
                    path.moveTo(4.5f, 17.6f);
                    path.lineTo(9.6f, 11.4f);
                    path.lineTo(12.8f, 14.9f);
                    path.lineTo(15.8f, 11.6f);
                    path.lineTo(19.5f, 17.6f);
                    path.close();
                    canvas.drawPath(path, p);
                    break;
                case VIDEO:
                    p.setStyle(Paint.Style.FILL);
                    RectF cam = new RectF(3.5f, 7f, 15f, 17f);
                    canvas.drawRoundRect(cam, 2f, 2f, p);
                    path.reset();
                    path.moveTo(15.5f, 10.5f);
                    path.lineTo(20.5f, 7.5f);
                    path.lineTo(20.5f, 16.5f);
                    path.lineTo(15.5f, 13.5f);
                    path.close();
                    canvas.drawPath(path, p);
                    break;
                case AUDIO:
                    p.setStyle(Paint.Style.FILL);
                    canvas.drawOval(new RectF(6f, 14.4f, 11.4f, 18.6f), p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2f);
                    path.reset();
                    path.moveTo(11f, 16.2f);
                    path.lineTo(11f, 6.2f);
                    path.quadTo(16.4f, 7.2f, 16.4f, 11.4f);
                    canvas.drawPath(path, p);
                    break;
                case DOC:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.8f);
                    RectF page = new RectF(6f, 3.6f, 18f, 20.4f);
                    canvas.drawRoundRect(page, 1.8f, 1.8f, p);
                    canvas.drawLine(9f, 9f, 15f, 9f, p);
                    canvas.drawLine(9f, 12.5f, 15f, 12.5f, p);
                    canvas.drawLine(9f, 16f, 13f, 16f, p);
                    break;
                case APK:
                    p.setStyle(Paint.Style.FILL);
                    path.reset();
                    path.moveTo(6.5f, 16.5f);
                    path.lineTo(6.5f, 11.5f);
                    path.quadTo(6.5f, 7f, 12f, 7f);
                    path.quadTo(17.5f, 7f, 17.5f, 11.5f);
                    path.lineTo(17.5f, 16.5f);
                    path.close();
                    canvas.drawPath(path, p);
                    p.setStrokeWidth(1.6f);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    canvas.drawLine(9.5f, 5f, 8.2f, 7.2f, p);
                    canvas.drawLine(14.5f, 5f, 15.8f, 7.2f, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.8f);
                    RectF body = new RectF(7f, 16f, 17f, 20f);
                    canvas.drawRoundRect(body, 1.4f, 1.4f, p);
                    break;
                case ARCHIVE:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.8f);
                    RectF zip = new RectF(5.5f, 3.8f, 18.5f, 20.2f);
                    canvas.drawRoundRect(zip, 1.8f, 1.8f, p);
                    p.setStyle(Paint.Style.FILL);
                    RectF tooth = new RectF();
                    tooth.set(11.2f, 6.4f, 12.8f, 8f);
                    canvas.drawRect(tooth, p);
                    tooth.set(11.2f, 9.6f, 12.8f, 11.2f);
                    canvas.drawRect(tooth, p);
                    tooth.set(11.2f, 12.8f, 12.8f, 14.4f);
                    canvas.drawRect(tooth, p);
                    p.setStyle(Paint.Style.STROKE);
                    RectF pull = new RectF(10f, 15.6f, 14f, 18.2f);
                    canvas.drawRoundRect(pull, 0.9f, 0.9f, p);
                    break;
                case APPS:
                    p.setStyle(Paint.Style.FILL);
                    RectF sq = new RectF();
                    sq.set(4f, 4f, 10.4f, 10.4f);
                    canvas.drawRoundRect(sq, 1.6f, 1.6f, p);
                    sq.set(13.6f, 4f, 20f, 10.4f);
                    canvas.drawRoundRect(sq, 1.6f, 1.6f, p);
                    sq.set(4f, 13.6f, 10.4f, 20f);
                    canvas.drawRoundRect(sq, 1.6f, 1.6f, p);
                    sq.set(13.6f, 13.6f, 20f, 20f);
                    canvas.drawRoundRect(sq, 1.6f, 1.6f, p);
                    break;
                case CLOCK:
                    canvas.drawCircle(12f, 12f, 8.2f, p);
                    p.setStrokeWidth(1.9f);
                    path.moveTo(12f, 7.2f);
                    path.lineTo(12f, 12.2f);
                    path.lineTo(15.4f, 14.2f);
                    canvas.drawPath(path, p);
                    break;
                case BROOM:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2f);
                    canvas.drawLine(15.5f, 4f, 11.6f, 11.6f, p);
                    p.setStyle(Paint.Style.FILL);
                    path.reset();
                    path.moveTo(6.6f, 11.4f);
                    path.lineTo(16.6f, 15.4f);
                    path.lineTo(14.2f, 20.6f);
                    path.lineTo(3.8f, 16.8f);
                    path.close();
                    canvas.drawPath(path, p);
                    break;
                case SHARE:
                    canvas.drawCircle(6f, 12f, 2.2f, p);
                    canvas.drawCircle(17.4f, 5.8f, 2.2f, p);
                    canvas.drawCircle(17.4f, 18.2f, 2.2f, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.7f);
                    canvas.drawLine(7.8f, 10.9f, 15.6f, 6.8f, p);
                    canvas.drawLine(7.8f, 13.1f, 15.6f, 17.2f, p);
                    break;
                case TAG:
                    path.reset();
                    path.moveTo(7f, 4.5f);
                    path.lineTo(17f, 4.5f);
                    path.lineTo(17f, 20f);
                    path.lineTo(12f, 16.2f);
                    path.lineTo(7f, 20f);
                    path.close();
                    canvas.drawPath(path, p);
                    break;
                case MOVE:
                    p.setStrokeWidth(1.8f);
                    path.reset();
                    path.moveTo(3.4f, 8f);
                    path.lineTo(3.4f, 17.4f);
                    path.quadTo(3.4f, 19f, 5f, 19f);
                    path.lineTo(16f, 19f);
                    path.quadTo(17.6f, 19f, 17.6f, 17.4f);
                    path.lineTo(17.6f, 10f);
                    path.quadTo(17.6f, 8.4f, 16f, 8.4f);
                    path.lineTo(10f, 8.4f);
                    canvas.drawPath(path, p);
                    canvas.drawLine(11.5f, 12.8f, 20.5f, 12.8f, p);
                    path.reset();
                    path.moveTo(17.6f, 9.6f);
                    path.lineTo(20.8f, 12.8f);
                    path.lineTo(17.6f, 16f);
                    canvas.drawPath(path, p);
                    break;
                case TRASH:
                    p.setStrokeWidth(1.8f);
                    canvas.drawLine(4.6f, 7f, 19.4f, 7f, p);
                    canvas.drawLine(9.4f, 4.4f, 14.6f, 4.4f, p);
                    path.reset();
                    path.moveTo(6.4f, 7f);
                    path.lineTo(7.4f, 19.6f);
                    path.lineTo(16.6f, 19.6f);
                    path.lineTo(17.6f, 7f);
                    canvas.drawPath(path, p);
                    canvas.drawLine(10.2f, 10.2f, 10.6f, 16.8f, p);
                    canvas.drawLine(13.8f, 10.2f, 13.4f, 16.8f, p);
                    break;
                case CHECK:
                    path.reset();
                    path.moveTo(5f, 12.5f);
                    path.lineTo(10f, 17.4f);
                    path.lineTo(19f, 7f);
                    p.setStrokeWidth(2.4f);
                    canvas.drawPath(path, p);
                    break;
                case DOWNLOAD:
                    p.setStrokeWidth(2.1f);
                    canvas.drawLine(12f, 4f, 12f, 14.8f, p);
                    path.reset();
                    path.moveTo(7.8f, 10.8f);
                    path.lineTo(12f, 15f);
                    path.lineTo(16.2f, 10.8f);
                    canvas.drawPath(path, p);
                    canvas.drawLine(5f, 19f, 19f, 19f, p);
                    break;
                case BLUETOOTH:
                    p.setStrokeWidth(1.9f);
                    path.reset();
                    path.moveTo(7.6f, 7.2f);
                    path.lineTo(16.4f, 16.6f);
                    path.lineTo(12f, 20.2f);
                    path.lineTo(12f, 3.8f);
                    path.lineTo(16.4f, 7.4f);
                    path.lineTo(7.6f, 16.8f);
                    canvas.drawPath(path, p);
                    break;
                case CHAT:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.8f);
                    path.reset();
                    path.addCircle(12f, 11.4f, 7.6f, Path.Direction.CW);
                    canvas.drawPath(path, p);
                    p.setStyle(Paint.Style.FILL);
                    path.reset();
                    path.moveTo(8f, 17.8f);
                    path.lineTo(7f, 21f);
                    path.lineTo(11f, 18.6f);
                    path.close();
                    canvas.drawPath(path, p);
                    path.reset();
                    path.moveTo(12.6f, 7.6f);
                    path.lineTo(9.6f, 11.8f);
                    path.lineTo(12.2f, 11.8f);
                    path.lineTo(11.4f, 15.2f);
                    path.lineTo(14.4f, 11f);
                    path.lineTo(11.8f, 11f);
                    path.close();
                    canvas.drawPath(path, p);
                    break;
                case FILE:
                default:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.8f);
                    path.reset();
                    path.moveTo(6.5f, 3.6f);
                    path.lineTo(14.4f, 3.6f);
                    path.lineTo(18.2f, 7.4f);
                    path.lineTo(18.2f, 20.4f);
                    path.lineTo(6.5f, 20.4f);
                    path.close();
                    canvas.drawPath(path, p);
                    break;
            }
            canvas.restore();
        }

        private static void stroke(Paint p, float width) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(width);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public void setAlpha(int alpha) {
            // Icon colours already carry the alpha the design asks for.
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** A plain mark in one colour. */
    static ImageView mark(Context context, int kind, int color, float sizeDp) {
        ImageView view = new ImageView(context);
        view.setImageDrawable(new Icon(kind, color, Ui.dp(context, sizeDp)));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return view;
    }

    /** A light blue folder with an optional darker mark inside for special folders. */
    static View folder(Context context, float sizeDp, int innerKind) {
        FrameLayout box = new FrameLayout(context);
        ImageView body = mark(context, FOLDER, FOLDER_BLUE, sizeDp);
        box.addView(body, new FrameLayout.LayoutParams(Ui.dp(context, sizeDp),
                Ui.dp(context, sizeDp), Gravity.CENTER));
        if (innerKind != 0) {
            float inner = sizeDp * 0.36f;
            ImageView glyph = mark(context, innerKind, 0xFF2668C8, inner);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(context, inner),
                    Ui.dp(context, inner), Gravity.CENTER);
            lp.topMargin = Ui.dp(context, sizeDp * 0.07f);
            box.addView(glyph, lp);
        }
        return box;
    }

    /** A white page with a few grey lines, the preview documents and PDFs show. */
    static View page(Context context, float sizeDp) {
        FrameLayout sheet = new FrameLayout(context);
        sheet.setBackground(Ui.rounded(context, 0xFFF3F3F3, 0, Math.max(2f, sizeDp * 0.1f)));
        int pad = Math.round(Ui.dp(context, sizeDp * 0.17f));
        sheet.setPadding(pad, pad, pad, pad);
        int content = Ui.dp(context, sizeDp) - pad * 2;
        int lineH = Math.max(1, Math.round(Ui.dp(context, Math.max(1f, sizeDp * 0.05f))));
        int gap = Math.max(1, Math.round(Ui.dp(context, Math.max(1.4f, sizeDp * 0.075f))));
        int[] widths = {66, 92, 84, 92, 58};
        LinearLayout lines = new LinearLayout(context);
        lines.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < widths.length; i++) {
            View line = new View(context);
            line.setBackgroundColor(i == 0 ? 0xFF5B8DEF : 0xFFC2C8D0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    Math.max(1, content * widths[i] / 100), i == 0 ? lineH * 2 : lineH);
            lp.bottomMargin = gap;
            lines.addView(line, lp);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        sheet.addView(lines, lp);
        return sheet;
    }

    /** A coloured rounded square with the white mark inside, the home tile style. */
    static View tile(Context context, int kind, int color, float sizeDp) {
        FrameLayout box = new FrameLayout(context);
        box.setBackground(Ui.solid(context, color, sizeDp * 0.28f));
        float inner = sizeDp * 0.62f;
        ImageView glyph = mark(context, kind, Color.WHITE, inner);
        box.addView(glyph, new FrameLayout.LayoutParams(Ui.dp(context, inner),
                Ui.dp(context, inner), Gravity.CENTER));
        return box;
    }

    /** A file icon: a coloured square with the kind mark or the extension on it. */
    static View badge(Context context, String name, String mime, float sizeDp) {
        String ext = MediaFile.extension(name == null ? "" : name).toLowerCase(Locale.US);
        String type = mime == null ? "" : mime.toLowerCase(Locale.US);
        int bg = PAGE;
        int kind = FILE;
        String label = ext.toUpperCase(Locale.US);
        if (label.length() > 4) {
            label = label.substring(0, 4);
        }
        if (ext.equals("pdf") || type.equals("application/pdf")) {
            bg = 0xFFE5534B;
            kind = 0;
            label = "PDF";
        } else if (ext.equals("zip") || ext.equals("rar") || ext.equals("7z")
                || ext.equals("tar") || ext.equals("gz") || ext.equals("bz2")
                || type.contains("zip") || type.contains("rar") || type.contains("7z")) {
            bg = 0xFFA9744F;
            kind = ARCHIVE;
        } else if (ext.equals("apk")) {
            bg = 0xFF4CAF5F;
            kind = APK;
            label = "";
        } else if (ext.equals("doc") || ext.equals("docx") || ext.equals("rtf")
                || type.contains("word")) {
            bg = 0xFF2E7DFF;
            kind = DOC;
            label = "";
        } else if (ext.equals("xls") || ext.equals("xlsx") || ext.equals("csv")
                || type.contains("sheet") || type.contains("excel")) {
            bg = 0xFF2EA05A;
            kind = DOC;
            label = "";
        } else if (ext.equals("ppt") || ext.equals("pptx") || type.contains("presentation")
                || type.contains("powerpoint")) {
            bg = 0xFFF0843A;
            kind = DOC;
            label = "";
        } else if (type.startsWith("text/") || ext.equals("txt") || ext.equals("md")
                || ext.equals("log") || ext.equals("json") || ext.equals("xml")) {
            bg = 0xFF4F6B82;
            kind = DOC;
            label = "";
        } else if (ext.equals("torrent") || type.contains("bittorrent")) {
            bg = 0xFF2E7DFF;
            kind = FILE;
            label = "TOR";
        } else if (ext.equals("epub") || ext.equals("mobi") || ext.equals("fb2")) {
            bg = 0xFF7A58C9;
            kind = DOC;
            label = "";
        } else if (ext.equals("ttf") || ext.equals("otf")) {
            bg = 0xFF7A58C9;
            kind = FILE;
            label = "TTF";
        }

        FrameLayout tile = new FrameLayout(context);
        tile.setBackground(Ui.solid(context, bg, sizeDp * 0.24f));
        if (kind == 0) {
            TextView text = new TextView(context);
            text.setText(label.length() == 0 ? "FILE" : label);
            text.setTextColor(Color.WHITE);
            text.setTextSize(Math.max(8f, sizeDp * 0.27f));
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setGravity(Gravity.CENTER);
            text.setSingleLine(true);
            tile.addView(text, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        } else {
            boolean withLabel = label.length() > 0;
            float inner = sizeDp * (withLabel ? 0.48f : 0.6f);
            ImageView glyph = mark(context, kind, Color.WHITE, inner);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(context, inner),
                    Ui.dp(context, inner), Gravity.CENTER);
            if (withLabel) {
                lp.topMargin = -Ui.dp(context, sizeDp * 0.16f);
            }
            tile.addView(glyph, lp);
            if (withLabel) {
                TextView text = new TextView(context);
                text.setText(label);
                text.setTextColor(Color.WHITE);
                text.setTextSize(Math.max(7f, sizeDp * 0.2f));
                text.setTypeface(Typeface.DEFAULT_BOLD);
                text.setGravity(Gravity.CENTER);
                text.setSingleLine(true);
                FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                tp.bottomMargin = Ui.dp(context, sizeDp * 0.08f);
                tile.addView(text, tp);
            }
        }
        return tile;
    }
}
