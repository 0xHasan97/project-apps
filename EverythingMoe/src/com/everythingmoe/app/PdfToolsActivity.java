package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Small PDF toolbox for one file: rotate, compress, extract pages, merge with another PDF,
 * add a text note, or add a finger-drawn signature. Pages are drawn onto a new PDF, so the
 * output opens in any reader; the original file is never changed.
 */
public class PdfToolsActivity extends Activity {

    static final String EXTRA_URI = "uri";
    static final String EXTRA_NAME = "name";
    private static final int PICK_MERGE = 4401;

    private Uri source;
    private String sourceName = "document.pdf";
    private TextView status;
    private Bitmap pendingSignature;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        try {
            source = Uri.parse(getIntent().getStringExtra(EXTRA_URI));
        } catch (Throwable ignored) {
            source = null;
        }
        String extraName = getIntent().getStringExtra(EXTRA_NAME);
        if (extraName != null && extraName.length() > 0) {
            sourceName = extraName;
        }
        if (source == null) {
            Toast.makeText(this, "No PDF given", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, true);
        back.setPadding(0, Ui.dp(this, 2), Ui.dp(this, 14), Ui.dp(this, 2));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);
        head.addView(Ui.label(this, R.string.lbl_pdf_tools, 20f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(head);
        TextView sub = Ui.label(this, sourceName, 12f, Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        root.addView(sub);

        status = Ui.label(this, R.string.lbl_pick_a_tool_a,
                12f, Ui.HINT, false);
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 16));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                0, 1f));
        setContentView(root);

        addTool(list, "Rotate all pages 90\u00b0",
                "Turns every page a quarter turn clockwise", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        begin("rotated", source, null, null, null, 90);
                    }
                });
        addTool(list, "Compress",
                "Makes a smaller copy with lighter pictures", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        begin("compressed", source, null, null, null, 0);
                    }
                });
        addTool(list, "Extract pages (split)",
                "Type a range such as 1-3,5 to keep only those pages",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askText("Extract pages", "Pages, for example 1-3,5", "", new Menus.Text() {
                            @Override
                            public void done(String value) {
                                int[] pages = parsePages(value);
                                if (pages == null) {
                                    Toast.makeText(PdfToolsActivity.this,
                                            "Use numbers like 1-3,5", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                begin("pages", source, null, pages, null, 0);
                            }
                        });
                    }
                });
        addTool(list, "Merge with another PDF",
                "Pick a second PDF; its pages go after this file's pages",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            pick.addCategory(Intent.CATEGORY_OPENABLE);
                            pick.setType("application/pdf");
                            startActivityForResult(pick, PICK_MERGE);
                        } catch (Throwable e) {
                            Toast.makeText(PdfToolsActivity.this,
                                    "No file picker found", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
        addTool(list, "Add a text note",
                "Writes a short line at the bottom of every page",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askText("Text note", "Text to add", "", new Menus.Text() {
                            @Override
                            public void done(String value) {
                                String text = value == null ? "" : value.trim();
                                if (text.length() == 0) {
                                    return;
                                }
                                begin("note", source, text, null, null, 0);
                            }
                        });
                    }
                });
        addTool(list, "Add a signature",
                "Draw with your finger; it goes on the last page at the bottom right",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openSignature();
                    }
                });
        addTool(list, "Remove pages",
                "Type pages to remove, for example 2,4-5",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askText("Remove pages", "Pages to remove, for example 2,4-5", "",
                                new Menus.Text() {
                            @Override
                            public void done(String value) {
                                int[] pages = parsePages(value);
                                if (pages == null) {
                                    Toast.makeText(PdfToolsActivity.this,
                                            "Use numbers like 1-3,5", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                begin("removed", source, null, pages, null, 0);
                            }
                        });
                    }
                });
        addTool(list, "Organize pages",
                "Type the new page order, for example 3,1,2,4-6",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askText("Organize pages", "New order, for example 3,1,2,4-6", "",
                                new Menus.Text() {
                            @Override
                            public void done(String value) {
                                int[] pages = parsePages(value);
                                if (pages == null) {
                                    Toast.makeText(PdfToolsActivity.this,
                                            "Use numbers like 1-3,5", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                begin("organized", source, null, pages, null, 0);
                            }
                        });
                    }
                });
        addTool(list, "Add page numbers",
                "Writes a page number at the bottom center of every page",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        final String[] styles = {"1, 2, 3", "1 / N", "Page 1 of N"};
                        Menus.sheet(PdfToolsActivity.this, "Page numbers", styles, -1,
                                new Menus.Choice() {
                            @Override
                            public void picked(int which) {
                                if (which < 0 || which >= styles.length) {
                                    return;
                                }
                                begin("numbered", source, styles[which], null, null, 0);
                            }
                        });
                    }
                });
        addTool(list, "Add watermark",
                "Writes text diagonally across every page",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askText("Watermark", "Text to show on every page", "",
                                new Menus.Text() {
                            @Override
                            public void done(String value) {
                                String text = value == null ? "" : value.trim();
                                if (text.length() == 0) {
                                    return;
                                }
                                begin("watermarked", source, text, null, null, 0);
                            }
                        });
                    }
                });
    }

    private void addTool(LinearLayout list, String title, String detail,
                         View.OnClickListener click) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 13f));
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        card.setClickable(true);
        card.setOnClickListener(click);
        card.addView(Ui.label(this, title, 14f, Ui.TEXT, true));
        card.addView(Ui.label(this, detail, 12f, Ui.TEXT_DIM, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 9);
        list.addView(card, lp);
    }

    private void askText(String title, String hint, String value, final Menus.Text done) {
        final EditText input = new EditText(this);
        input.setHint(hint);
        input.setText(value);
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.HINT);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        done.done(input.getText().toString());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static int[] parsePages(String raw) {
        if (raw == null || raw.trim().length() == 0) {
            return null;
        }
        List<Integer> out = new ArrayList<Integer>();
        String[] pieces = raw.trim().split(",");
        for (String piece : pieces) {
            String p = piece.trim();
            if (p.length() == 0) {
                continue;
            }
            int dash = p.indexOf('-');
            try {
                if (dash > 0) {
                    int a = Integer.parseInt(p.substring(0, dash).trim());
                    int b = Integer.parseInt(p.substring(dash + 1).trim());
                    if (a < 1 || b < a || b > 5000) {
                        return null;
                    }
                    for (int i = a; i <= b; i++) {
                        if (!out.contains(i)) {
                            out.add(i);
                        }
                    }
                } else {
                    int a = Integer.parseInt(p);
                    if (a < 1 || a > 5000) {
                        return null;
                    }
                    if (!out.contains(a)) {
                        out.add(a);
                    }
                }
            } catch (Throwable e) {
                return null;
            }
        }
        if (out.isEmpty()) {
            return null;
        }
        int[] result = new int[out.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = out.get(i);
        }
        return result;
    }

    private void openSignature() {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        final SignatureView pad = new SignatureView(this);
        box.addView(pad, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(this, 220)));
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Draw your signature")
                .setView(box)
                .setPositiveButton("Add to last page", null)
                .setNeutralButton("Clear", null)
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                        .setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                Bitmap drawn = pad.toBitmap();
                                if (drawn == null) {
                                    Toast.makeText(PdfToolsActivity.this, "Draw a signature first",
                                            Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                pendingSignature = drawn;
                                dialog.dismiss();
                                begin("signed", source, null, null, pendingSignature, 0);
                            }
                        });
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                        .setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                pad.clear();
                            }
                        });
            }
        });
        dialog.show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_MERGE && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            begin("merged", source, data.getData().toString(), null, null, 0);
        }
    }

    /** op is rotate | compress | pages | merge | note | sign | removed | organized | numbered | watermarked. */
    private void begin(final String op, final Uri first, final String arg, final int[] pages,
                       final Bitmap signature, final int rotation) {
        status.setText("Working...");
        Bg.start(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] out = build(op, first, arg, pages, signature, rotation);
                    final String saved = save(out, op);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            status.setText("Saved " + saved + " in Download/EverythingMoe");
                            Toast.makeText(PdfToolsActivity.this, "Saved " + saved,
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (final Throwable e) {
                    final String why = e.getMessage() == null ? "Could not build the PDF"
                            : e.getMessage();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            status.setText(why);
                            Toast.makeText(PdfToolsActivity.this, why, Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private byte[] build(String op, Uri first, String arg, int[] pages, Bitmap signature,
                         int rotation) throws Exception {
        boolean compress = op.equals("compress");
        boolean rotate = op.equals("rotate");
        boolean extract = op.equals("pages");
        boolean remove = op.equals("removed");
        boolean organize = op.equals("organized");
        boolean merge = op.equals("merge");
        boolean note = op.equals("note");
        boolean sign = op.equals("sign");
        boolean numbered = op.equals("numbered");
        boolean watermarked = op.equals("watermarked");
        float scale = compress ? 1.0f : 2.0f;
        int turn = rotate ? 90 : 0;

        PdfDocument doc = new PdfDocument();
        try {
            ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(first, "r");
            if (pfd == null) {
                throw new java.io.IOException("Could not open the PDF");
            }
            PdfRenderer one = new PdfRenderer(pfd);
            PdfRenderer two = null;
            ParcelFileDescriptor pfdTwo = null;
            try {
                int pageNumber = 1;
                int countOne = one.getPageCount();
                int outTotal = countOne;
                if (remove) {
                    int kept = 0;
                    for (int i = 1; i <= countOne; i++) {
                        if (!contains(pages, i)) {
                            kept++;
                        }
                    }
                    if (kept < 1) {
                        throw new java.io.IOException("Keep at least one page");
                    }
                    outTotal = kept;
                }
                if (organize) {
                    if (pages == null || pages.length == 0) {
                        throw new java.io.IOException("Type the new page order");
                    }
                    for (int wanted : pages) {
                        if (wanted < 1 || wanted > countOne) {
                            throw new java.io.IOException("Page " + wanted + " is not in this PDF");
                        }
                    }
                    outTotal = pages.length;
                }
                RenderOpts opts = new RenderOpts();
                opts.compress = compress;
                opts.note = note ? arg : null;
                opts.signature = sign ? signature : null;
                opts.pageLabel = numbered ? arg : null;
                opts.watermark = watermarked ? arg : null;
                opts.total = outTotal;
                if (organize) {
                    for (int wanted : pages) {
                        copyPage(doc, one, wanted - 1, pageNumber++, turn, scale, opts);
                    }
                } else {
                    for (int i = 0; i < countOne; i++) {
                        if (extract && pages != null && !contains(pages, i + 1)) {
                            continue;
                        }
                        if (remove && contains(pages, i + 1)) {
                            continue;
                        }
                        copyPage(doc, one, i, pageNumber++, turn, scale, opts);
                    }
                }
                if (merge) {
                    Uri second = Uri.parse(arg);
                    pfdTwo = getContentResolver().openFileDescriptor(second, "r");
                    if (pfdTwo != null) {
                        two = new PdfRenderer(pfdTwo);
                        RenderOpts plain = new RenderOpts();
                        plain.compress = compress;
                        for (int i = 0; i < two.getPageCount(); i++) {
                            copyPage(doc, two, i, pageNumber++, 0, scale, plain);
                        }
                    }
                }
            } finally {
                if (two != null) {
                    try {
                        two.close();
                    } catch (Throwable ignored) {
                    }
                }
                if (pfdTwo != null) {
                    try {
                        pfdTwo.close();
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    one.close();
                } catch (Throwable ignored) {
                }
                try {
                    pfd.close();
                } catch (Throwable ignored) {
                }
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            doc.writeTo(bytes);
            return bytes.toByteArray();
        } finally {
            doc.close();
        }
    }

    private static boolean contains(int[] values, int wanted) {
        for (int value : values) {
            if (value == wanted) {
                return true;
            }
        }
        return false;
    }

    private static final class RenderOpts {
        boolean compress;
        String note;
        Bitmap signature;
        String pageLabel;
        String watermark;
        int total;
    }

    private static String formatPageLabel(String style, int number, int total) {
        if ("1 / N".equals(style)) {
            return number + " / " + total;
        }
        if ("Page 1 of N".equals(style)) {
            return "Page " + number + " of " + total;
        }
        return String.valueOf(number);
    }

    private void copyPage(PdfDocument doc, PdfRenderer renderer, int index, int number,
                          int rotation, float scale, RenderOpts opts) throws Exception {
        PdfRenderer.Page page = renderer.openPage(index);
        try {
            int srcW = page.getWidth();
            int srcH = page.getHeight();
            int scaleW = Math.max(1, Math.round(srcW * scale));
            int scaleH = Math.max(1, Math.round(srcH * scale));
            Bitmap bitmap = Bitmap.createBitmap(scaleW, scaleH,
                    opts.compress ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.WHITE);
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);

            int outW = srcW;
            int outH = srcH;
            Bitmap drawn = bitmap;
            if (rotation != 0) {
                Matrix matrix = new Matrix();
                matrix.postRotate(rotation, bitmap.getWidth() / 2f, bitmap.getHeight() / 2f);
                drawn = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(),
                        bitmap.getHeight(), matrix, true);
                outW = srcH;
                outH = srcW;
            }
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(outW, outH, number)
                    .create();
            PdfDocument.Page out = doc.startPage(info);
            Canvas canvas = out.getCanvas();
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            canvas.drawBitmap(drawn, null, new RectF(0, 0, outW, outH), paint);
            if (opts.watermark != null && opts.watermark.length() > 0) {
                Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
                mark.setColor(0x66000000);
                mark.setTextAlign(Paint.Align.CENTER);
                mark.setTextSize(Math.max(48f, Math.min(outW, outH) / 7f));
                float fit = outW * 0.82f / Math.max(1f, mark.measureText(opts.watermark));
                if (fit < 1f) {
                    mark.setTextSize(mark.getTextSize() * fit);
                }
                canvas.save();
                canvas.rotate(-35f, outW / 2f, outH / 2f);
                canvas.drawText(opts.watermark, outW / 2f, outH / 2f, mark);
                canvas.restore();
            }
            if (opts.note != null && opts.note.length() > 0) {
                Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
                text.setColor(Color.BLACK);
                text.setTextSize(Math.max(9f, outH / 42f));
                float x = outW * 0.05f;
                float y = outH - outH * 0.045f;
                canvas.drawText(opts.note, x, y, text);
            }
            if (opts.pageLabel != null && opts.pageLabel.length() > 0) {
                Paint numberPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                numberPaint.setColor(0xFF333333);
                numberPaint.setTextAlign(Paint.Align.CENTER);
                numberPaint.setTextSize(Math.max(10f, outH / 48f));
                String label = formatPageLabel(opts.pageLabel, number, opts.total);
                canvas.drawText(label, outW / 2f, outH - outH * 0.022f, numberPaint);
            }
            if (opts.signature != null && opts.signature.getWidth() > 0) {
                float maxW = outW * 0.33f;
                float factor = maxW / opts.signature.getWidth();
                float sigW = opts.signature.getWidth() * factor;
                float sigH = opts.signature.getHeight() * factor;
                float left = outW - sigW - outW * 0.05f;
                float top = outH - sigH - outH * 0.05f;
                canvas.drawBitmap(opts.signature, null, new RectF(left, top, left + sigW, top + sigH),
                        null);
            }
            doc.finishPage(out);
            if (drawn != bitmap) {
                drawn.recycle();
            }
            bitmap.recycle();
        } finally {
            page.close();
        }
    }

    private String save(byte[] data, String op) throws Exception {
        String base = sourceName;
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String fileName = base + "_" + op + "_" + stamp + ".pdf";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/EverythingMoe");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri target = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    values);
            if (target == null) {
                throw new java.io.IOException("Could not save the PDF");
            }
            OutputStream out = getContentResolver().openOutputStream(target);
            if (out == null) {
                getContentResolver().delete(target, null, null);
                throw new java.io.IOException("Could not save the PDF");
            }
            try {
                out.write(data);
            } finally {
                out.close();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            getContentResolver().update(target, done, null, null);
            return fileName;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "EverythingMoe");
        if (!dir.exists() && !dir.mkdirs()) {
            dir = new File(getExternalFilesDir(null), "EverythingMoe");
            dir.mkdirs();
        }
        File target = new File(dir, fileName);
        FileOutputStream out = new FileOutputStream(target);
        try {
            out.write(data);
        } finally {
            out.close();
        }
        try {
            android.media.MediaScannerConnection.scanFile(this,
                    new String[]{target.getAbsolutePath()}, null, null);
        } catch (Throwable ignored) {
        }
        return fileName;
    }

    /** A white pad where the finger draws the signature. */
    static final class SignatureView extends View {
        private final List<Path> strokes = new ArrayList<Path>();
        private Path current;
        private final Paint ink;

        SignatureView(Activity activity) {
            super(activity);
            setBackground(Ui.rounded(activity, Color.WHITE, Ui.STROKE, 8f));
            ink = new Paint(Paint.ANTI_ALIAS_FLAG);
            ink.setColor(Color.BLACK);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(Math.max(3f, activity.getResources().getDisplayMetrics().density * 3f));
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setStrokeJoin(Paint.Join.ROUND);
        }

        void clear() {
            strokes.clear();
            current = null;
            invalidate();
        }

        Bitmap toBitmap() {
            if (strokes.isEmpty()) {
                return null;
            }
            Bitmap bitmap = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.WHITE);
            for (Path path : strokes) {
                canvas.drawPath(path, ink);
            }
            return bitmap;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            for (Path path : strokes) {
                canvas.drawPath(path, ink);
            }
            if (current != null) {
                canvas.drawPath(current, ink);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX();
            float y = event.getY();
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                current = new Path();
                current.moveTo(x, y);
                strokes.add(current);
                invalidate();
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE && current != null) {
                current.lineTo(x, y);
                invalidate();
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                current = null;
                invalidate();
                return true;
            }
            return super.onTouchEvent(event);
        }
    }
}
