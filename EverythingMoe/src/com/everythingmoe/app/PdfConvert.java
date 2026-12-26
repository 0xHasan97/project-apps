package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns pictures and Office documents into PDF pages, and PDF pages into pictures or a
 * clean flattened copy. Uses the platform's PdfDocument and PdfRenderer, so the output
 * opens in any reader and nothing is sent off the phone.
 */
final class PdfConvert {

    private static final float PAGE_W = 595f;
    private static final float PAGE_H = 842f;
    private static final float MARGIN = 46f;

    private PdfConvert() {
    }

    // ---------------------------------------------------------------- images to PDF

    static byte[] imagesToPdf(Context context, List<Uri> images, boolean scan)
            throws Exception {
        if (images == null || images.isEmpty()) {
            throw new IOException("No images were picked");
        }
        PdfDocument doc = new PdfDocument();
        try {
            int number = 1;
            for (Uri uri : images) {
                Bitmap bitmap = decode(context, uri, 2400);
                if (bitmap == null) {
                    continue;
                }
                try {
                    if (scan) {
                        Bitmap cleaned = enhance(context, bitmap);
                        bitmap.recycle();
                        bitmap = cleaned;
                    }
                    float pageW;
                    float pageH;
                    RectF where;
                    if (scan) {
                        pageW = PAGE_W;
                        pageH = PAGE_H;
                        float left = 18f;
                        float top = 18f;
                        float maxW = pageW - left * 2;
                        float maxH = pageH - top * 2;
                        float factor = Math.min(maxW / bitmap.getWidth(),
                                maxH / bitmap.getHeight());
                        float drawW = bitmap.getWidth() * factor;
                        float drawH = bitmap.getHeight() * factor;
                        where = new RectF((pageW - drawW) / 2f, (pageH - drawH) / 2f,
                                (pageW + drawW) / 2f, (pageH + drawH) / 2f);
                    } else {
                        pageW = PAGE_W;
                        pageH = PAGE_W * bitmap.getHeight() / Math.max(1, bitmap.getWidth());
                        if (pageH > 1600f) {
                            pageH = 1600f;
                            pageW = pageH * bitmap.getWidth()
                                    / Math.max(1, bitmap.getHeight());
                        }
                        where = new RectF(0f, 0f, pageW, pageH);
                    }
                    PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(
                            Math.round(pageW), Math.round(pageH), number++).create();
                    PdfDocument.Page page = doc.startPage(info);
                    Canvas canvas = page.getCanvas();
                    canvas.drawColor(Color.WHITE);
                    Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                    canvas.drawBitmap(bitmap, null, where, paint);
                    doc.finishPage(page);
                } finally {
                    bitmap.recycle();
                }
            }
            if (number == 1) {
                throw new IOException("The pictures could not be read");
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.writeTo(out);
            return out.toByteArray();
        } finally {
            doc.close();
        }
    }

    private static Bitmap enhance(Context context, Bitmap source) {
        Bitmap out = Bitmap.createBitmap(source.getWidth(), source.getHeight(),
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        ColorMatrix gray = new ColorMatrix();
        gray.setSaturation(0f);
        float contrast = 1.45f;
        float shift = 128f * (1f - contrast);
        ColorMatrix tweak = new ColorMatrix(new float[]{
                contrast, 0f, 0f, 0f, shift,
                0f, contrast, 0f, 0f, shift,
                0f, 0f, contrast, 0f, shift,
                0f, 0f, 0f, 1f, 0f});
        gray.postConcat(tweak);
        paint.setColorFilter(new ColorMatrixColorFilter(gray));
        canvas.drawBitmap(source, 0f, 0f, paint);
        return out;
    }

    private static Bitmap decode(Context context, Uri uri, int maxSide) throws Exception {
        InputStream boundsIn = context.getContentResolver().openInputStream(uri);
        if (boundsIn == null) {
            return null;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try {
            BitmapFactory.decodeStream(boundsIn, null, bounds);
        } finally {
            boundsIn.close();
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int sample = 1;
        int largest = Math.max(bounds.outWidth, bounds.outHeight);
        while (largest / sample > maxSide) {
            sample *= 2;
        }
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) {
            return null;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap bitmap;
        try {
            bitmap = BitmapFactory.decodeStream(in, null, options);
        } finally {
            in.close();
        }
        if (bitmap == null) {
            return null;
        }
        int orientation = 0;
        try {
            InputStream exifIn = context.getContentResolver().openInputStream(uri);
            if (exifIn != null) {
                try {
                    androidx.exifinterface.media.ExifInterface exif =
                            new androidx.exifinterface.media.ExifInterface(
                                    new java.io.BufferedInputStream(exifIn));
                    orientation = exif.getAttributeInt(
                            androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, 1);
                } finally {
                    exifIn.close();
                }
            }
        } catch (Throwable e) {
            orientation = 0;
        }
        Matrix matrix = new Matrix();
        if (orientation == 6) {
            matrix.postRotate(90f);
        } else if (orientation == 3) {
            matrix.postRotate(180f);
        } else if (orientation == 8) {
            matrix.postRotate(270f);
        } else if (orientation == 2) {
            matrix.postScale(-1f, 1f);
        } else if (orientation == 4) {
            matrix.postScale(1f, -1f);
        } else if (orientation == 5) {
            matrix.postRotate(90f);
            matrix.postScale(-1f, 1f);
        } else if (orientation == 7) {
            matrix.postRotate(270f);
            matrix.postScale(-1f, 1f);
        }
        if (!matrix.isIdentity()) {
            try {
                Bitmap turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(),
                        bitmap.getHeight(), matrix, true);
                if (turned != bitmap) {
                    bitmap.recycle();
                    bitmap = turned;
                }
            } catch (Throwable e) {
                // Keep the bitmap as decoded when a rotation cannot be made.
            }
        }
        return bitmap;
    }

    // ---------------------------------------------------------------- HTML to PDF

    /** Saves the readable text and line breaks of a saved HTML page on PDF pages. */
    static byte[] htmlToPdf(String html) throws Exception {
        String raw = html == null ? "" : html;
        String title = "";
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(?is)<title[^>]*>(.*?)</title>").matcher(raw);
            if (m.find()) {
                title = android.text.Html.fromHtml(m.group(1),
                        android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();
            }
        } catch (Throwable e) {
            title = "";
        }
        String clean = raw.replaceAll("(?is)<(script|style|head)[^>]*>.*?</\\1>", " ");
        String text;
        try {
            text = android.text.Html.fromHtml(clean,
                    android.text.Html.FROM_HTML_MODE_LEGACY).toString();
        } catch (Throwable e) {
            text = clean.replaceAll("<[^>]+>", " ");
        }
        PdfDocument pdf = new PdfDocument();
        try {
            Writer w = new Writer(pdf);
            if (title.length() > 0) {
                w.paragraph(title, 18f, Typeface.BOLD, false);
                w.gap(6f);
            }
            for (String line : linesOf(text)) {
                if (line.trim().length() == 0) {
                    w.gap(8f);
                } else {
                    w.paragraph(line, 11f, 0);
                }
            }
            w.close();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            pdf.writeTo(bytes);
            return bytes.toByteArray();
        } finally {
            pdf.close();
        }
    }

    // ---------------------------------------------------------------- Office to PDF

    static byte[] officeToPdf(File file, String ext) throws Exception {
        Office.Doc doc = Office.read(file, ext);
        PdfDocument out = new PdfDocument();
        try {
            if (ext.equals("pptx")) {
                writeSlides(out, doc);
            } else if (ext.equals("xlsx")) {
                writeSheets(out, doc);
            } else {
                writeDocument(out, doc);
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            out.writeTo(bytes);
            return bytes.toByteArray();
        } finally {
            out.close();
        }
    }

    private static void writeDocument(PdfDocument pdf, Office.Doc doc) {
        Writer w = new Writer(pdf);
        List<Office.Block> blocks = doc.blocks;
        if (blocks == null || blocks.isEmpty()) {
            w.paragraph("", 11f, 0);
            for (String line : linesOf(doc.text)) {
                w.paragraph(line, 11f, 0);
            }
        } else {
            for (Office.Block block : blocks) {
                boolean heading = (block.style & Office.STYLE_HEADING) != 0;
                float size = heading ? 18f : 11f;
                int face = 0;
                if ((block.style & Office.STYLE_BOLD) != 0 || heading) {
                    face |= Typeface.BOLD;
                }
                if ((block.style & Office.STYLE_ITALIC) != 0) {
                    face |= Typeface.ITALIC;
                }
                boolean underline = (block.style & Office.STYLE_UNDERLINE) != 0;
                w.paragraph(block.text, size, face, underline);
            }
        }
        w.close();
    }

    private static void writeSlides(PdfDocument pdf, Office.Doc doc) {
        Writer w = new Writer(pdf);
        Map<Integer, List<Office.Block>> slides =
                new LinkedHashMap<Integer, List<Office.Block>>();
        if (doc.blocks != null) {
            for (Office.Block block : doc.blocks) {
                List<Office.Block> list = slides.get(block.slide);
                if (list == null) {
                    list = new ArrayList<Office.Block>();
                    slides.put(block.slide, list);
                }
                list.add(block);
            }
        }
        if (slides.isEmpty()) {
            w.paragraph("Presentation", 24f, Typeface.BOLD, false);
            for (String line : linesOf(doc.text)) {
                w.paragraph(line, 14f, 0);
            }
        } else {
            for (Map.Entry<Integer, List<Office.Block>> entry : slides.entrySet()) {
                w.newPage();
                w.y = MARGIN;
                List<Office.Block> list = entry.getValue();
                boolean first = true;
                for (Office.Block block : list) {
                    boolean title = block.title || first;
                    first = false;
                    int face = title ? Typeface.BOLD : 0;
                    if ((block.style & Office.STYLE_BOLD) != 0) {
                        face |= Typeface.BOLD;
                    }
                    if ((block.style & Office.STYLE_ITALIC) != 0) {
                        face |= Typeface.ITALIC;
                    }
                    w.paragraph(block.text, title ? 24f : 14f, face,
                            (block.style & Office.STYLE_UNDERLINE) != 0);
                    if (title) {
                        w.gap(10f);
                    }
                }
            }
        }
        w.close();
    }

    private static void writeSheets(PdfDocument pdf, Office.Doc doc) {
        Writer w = new Writer(pdf);
        List<Office.SheetData> sheets = doc.sheets;
        if (sheets == null || sheets.isEmpty()) {
            List<List<String>> rows = OfficeFromText.singleColumnRows(linesOf(doc.text));
            drawTable(w, "Sheet1", rows);
        } else {
            for (Office.SheetData sheet : sheets) {
                drawTable(w, sheet.name, sheet.rows);
            }
        }
        w.close();
    }

    private static void drawTable(Writer w, String name, List<List<String>> rows) {
        w.newPage();
        w.y = MARGIN;
        Paint title = w.paint(15f, Typeface.BOLD);
        w.canvas.drawText(name == null ? "Sheet" : name, MARGIN, w.y + 14f, title);
        w.y += 26f;
        if (rows == null || rows.isEmpty()) {
            w.paragraph("", 11f, 0);
            return;
        }
        int columns = 1;
        for (List<String> row : rows) {
            columns = Math.max(columns, row.size());
        }
        columns = Math.min(columns, 12);
        float tableWidth = PAGE_W - MARGIN * 2;
        float colWidth = tableWidth / columns;
        Paint cell = w.paint(9f, 0);
        Paint boldCell = w.paint(9f, Typeface.BOLD);
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0xFFB0B0B0);
        line.setStrokeWidth(0.5f);
        float rowHeight = 15f;
        int rowNumber = 0;
        for (List<String> row : rows) {
            if (w.y + rowHeight > PAGE_H - MARGIN) {
                w.newPage();
                w.y = MARGIN;
            }
            boolean header = rowNumber == 0;
            Paint use = header ? boldCell : cell;
            float x = MARGIN;
            for (int c = 0; c < columns; c++) {
                String value = c < row.size() && row.get(c) != null ? row.get(c) : "";
                String fit = fitText(value, use, colWidth - 4f);
                w.canvas.drawText(fit, x + 2f, w.y + 11f, use);
                x += colWidth;
            }
            w.canvas.drawRect(MARGIN, w.y, PAGE_W - MARGIN, w.y + rowHeight, line);
            w.canvas.drawLine(MARGIN, w.y, PAGE_W - MARGIN, w.y, line);
            w.y += rowHeight;
            rowNumber++;
        }
        w.canvas.drawLine(MARGIN, w.y, PAGE_W - MARGIN, w.y, line);
    }

    private static String fitText(String value, Paint paint, float maxWidth) {
        String text = value == null ? "" : value.replace('\n', ' ').replace('\t', ' ');
        if (paint.measureText(text) <= maxWidth) {
            return text;
        }
        int count = paint.breakText(text, true, maxWidth - 6f, null);
        if (count <= 0) {
            return "";
        }
        return text.substring(0, count) + "\u2026";
    }

    private static List<String> linesOf(String text) {
        List<String> out = new ArrayList<String>();
        if (text == null) {
            return out;
        }
        for (String line : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
            out.add(line);
        }
        return out;
    }

    /** Draws flowing text on A4 pages, breaking lines to the page width. */
    private static final class Writer {
        final PdfDocument pdf;
        PdfDocument.Page page;
        Canvas canvas;
        int pageNumber;
        float y;

        Writer(PdfDocument pdf) {
            this.pdf = pdf;
            newPage();
        }

        Paint paint(float size, int face) {
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.BLACK);
            paint.setTextSize(size);
            paint.setTypeface(Typeface.create(Typeface.SERIF, face));
            return paint;
        }

        void newPage() {
            if (page != null) {
                pdf.finishPage(page);
            }
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(
                    Math.round(PAGE_W), Math.round(PAGE_H), ++pageNumber).create();
            page = pdf.startPage(info);
            canvas = page.getCanvas();
            canvas.drawColor(Color.WHITE);
            y = MARGIN;
        }

        void gap(float amount) {
            y += amount;
            if (y > PAGE_H - MARGIN) {
                newPage();
            }
        }

        void paragraph(String raw, float size, int face) {
            paragraph(raw, size, face, false);
        }

        void paragraph(String raw, float size, int face, boolean underline) {
            Paint paint = paint(size, face);
            float leading = size * 1.35f;
            String text = raw == null ? "" : raw;
            if (text.trim().length() == 0) {
                gap(leading * 0.6f);
                return;
            }
            String[] paras = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
            for (String para : paras) {
                if (para.trim().length() == 0) {
                    gap(leading * 0.6f);
                    continue;
                }
                int start = 0;
                while (start < para.length()) {
                    if (y + leading > PAGE_H - MARGIN) {
                        newPage();
                    }
                    int count = paint.breakText(para, start, para.length(), true,
                            PAGE_W - MARGIN * 2, null);
                    if (count <= 0) {
                        count = 1;
                    }
                    int end = start + count;
                    if (end < para.length()) {
                        int space = para.lastIndexOf(' ', end - 1);
                        if (space > start) {
                            end = space + 1;
                        }
                    }
                    String line = para.substring(start, end).trim();
                    y += leading;
                    canvas.drawText(line, MARGIN, y, paint);
                    if (underline) {
                        float width = Math.min(paint.measureText(line),
                                PAGE_W - MARGIN * 2);
                        canvas.drawRect(MARGIN, y + 2f, MARGIN + width, y + 3f, paint);
                    }
                    start = end;
                    while (start < para.length() && para.charAt(start) == ' ') {
                        start++;
                    }
                }
            }
            y += leading * 0.25f;
        }

        void close() {
            if (page != null) {
                pdf.finishPage(page);
                page = null;
            }
        }
    }

    // ---------------------------------------------------------------- PDF to pictures

    static List<byte[]> pdfToJpgs(Context context, Uri source) throws Exception {
        List<byte[]> out = new ArrayList<byte[]>();
        ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(source, "r");
        if (pfd == null) {
            throw new IOException("Could not open the PDF");
        }
        PdfRenderer renderer = new PdfRenderer(pfd);
        try {
            int count = renderer.getPageCount();
            if (count == 0) {
                throw new IOException("This PDF has no pages");
            }
            for (int i = 0; i < count; i++) {
                PdfRenderer.Page page = renderer.openPage(i);
                try {
                    int width = Math.max(1, page.getWidth() * 2);
                    int height = Math.max(1, page.getHeight() * 2);
                    Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.WHITE);
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    ByteArrayOutputStream jpg = new ByteArrayOutputStream();
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, jpg);
                    bitmap.recycle();
                    out.add(jpg.toByteArray());
                } finally {
                    page.close();
                }
            }
        } finally {
            try {
                renderer.close();
            } catch (Throwable e) {
                pfd = null;
            }
            try {
                pfd.close();
            } catch (Throwable e) {
                pfd = null;
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- flatten / redact

    /**
     * Rebuilds every page as a picture in a clean PDF. Used for the archive copy and for
     * redaction, where covered text must not stay in the file.
     */
    static byte[] rasterize(Context context, Uri source, List<List<float[]>> blackRects,
                            float scale) throws Exception {
        ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(source, "r");
        if (pfd == null) {
            throw new IOException("Could not open the PDF");
        }
        PdfRenderer renderer = new PdfRenderer(pfd);
        PdfDocument doc = new PdfDocument();
        try {
            int count = renderer.getPageCount();
            if (count == 0) {
                throw new IOException("This PDF has no pages");
            }
            for (int i = 0; i < count; i++) {
                PdfRenderer.Page page = renderer.openPage(i);
                try {
                    int srcW = page.getWidth();
                    int srcH = page.getHeight();
                    int outW = srcW;
                    int outH = srcH;
                    int scaleW = Math.max(1, Math.round(srcW * scale));
                    int scaleH = Math.max(1, Math.round(srcH * scale));
                    Bitmap bitmap = Bitmap.createBitmap(scaleW, scaleH,
                            Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.WHITE);
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    Canvas canvas = new Canvas(bitmap);
                    Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
                    black.setColor(Color.BLACK);
                    black.setStyle(Paint.Style.FILL);
                    if (blackRects != null && i < blackRects.size()
                            && blackRects.get(i) != null) {
                        for (float[] r : blackRects.get(i)) {
                            float left = Math.max(0f, r[0]) * scaleW;
                            float top = Math.max(0f, r[1]) * scaleH;
                            float right = Math.min(1f, r[0] + r[2]) * scaleW;
                            float bottom = Math.min(1f, r[1] + r[3]) * scaleH;
                            canvas.drawRect(left, top, right, bottom, black);
                        }
                    }
                    PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(outW, outH,
                            i + 1).create();
                    PdfDocument.Page out = doc.startPage(info);
                    Paint draw = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                    out.getCanvas().drawBitmap(bitmap, null, new RectF(0f, 0f, outW, outH),
                            draw);
                    doc.finishPage(out);
                    bitmap.recycle();
                } finally {
                    page.close();
                }
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            doc.writeTo(bytes);
            return bytes.toByteArray();
        } finally {
            doc.close();
            try {
                renderer.close();
            } catch (Throwable e) {
                pfd = null;
            }
            try {
                pfd.close();
            } catch (Throwable e) {
                pfd = null;
            }
        }
    }
}
