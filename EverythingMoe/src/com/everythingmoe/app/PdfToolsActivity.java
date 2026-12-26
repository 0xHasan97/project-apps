package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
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
import android.text.InputType;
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
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The PDF toolbox: works on one PDF (organize, watermark, page numbers, crop, text, forms,
 * redaction, passwords, repair, compare, conversions to Word/Excel/PowerPoint/JPG/Markdown
 * and back) and makes new PDFs from scans, pictures, Word, Excel, PowerPoint and HTML.
 * Pages written by the drawing tools are rebuilt, so the original file is never changed;
 * every result is saved in Download/EverythingMoe.
 */
public class PdfToolsActivity extends Activity {

    static final String EXTRA_URI = "uri";
    static final String EXTRA_NAME = "name";
    private static final int PICK_MERGE = 4401;
    private static final int PICK_SOURCE = 4402;
    private static final int PICK_SCAN = 4403;
    private static final int PICK_JPG = 4404;
    private static final int PICK_OFFICE = 4405;
    private static final int PICK_HTML = 4406;
    private static final int PICK_COMPARE = 4407;

    private Uri source;
    private String sourceName = "document.pdf";
    private TextView status;
    private Bitmap pendingSignature;
    private String pendingOfficeKind = "";
    private boolean working;

    private interface Work {
        String run() throws Exception;
    }

    private interface FormDone {
        void done(String[] values);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        PdfKit.init(this);
        String rawUri = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_URI);
        if (rawUri != null && rawUri.length() > 0) {
            try {
                source = Uri.parse(rawUri);
            } catch (Throwable e) {
                source = null;
            }
        }
        String extraName = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_NAME);
        if (extraName != null && extraName.length() > 0) {
            sourceName = extraName;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));
        root.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));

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
        String headingText = getString(R.string.lbl_pdf_tools);
        head.addView(Ui.label(this, headingText, 20f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String changeText = source == null ? "Open PDF" : "Change PDF";
        TextView change = Ui.label(this, changeText, 12f, Ui.ACCENT, true);
        change.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        change.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickSource();
            }
        });
        head.addView(change);
        root.addView(head);

        String subText = source == null ? "No PDF chosen" : sourceName;
        TextView sub = Ui.label(this, subText, 12f, Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        root.addView(sub);

        status = Ui.label(this, R.string.lbl_pick_a_tool_a, 12f, Ui.HINT, false);
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 16));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                0, 1f));
        setContentView(root);
        buildTools(list);
    }

    private void buildTools(LinearLayout list) {
        if (source == null) {
            addTool(list, "Choose a PDF",
                    "Pick a PDF on this phone to unlock the tools for existing PDFs",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            pickSource();
                        }
                    });
        } else {
            section(list, "Organize and edit pages");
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
                            askText("Extract pages", "Pages, for example 1-3,5", "",
                                    new Menus.Text() {
                                        @Override
                                        public void done(String value) {
                                            int[] pages = parsePages(value);
                                            if (pages == null) {
                                                toast("Use numbers like 1-3,5");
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
                            pickPdf(PICK_MERGE);
                        }
                    });
            addTool(list, "Remove pages",
                    "Type pages to remove, for example 2,4-5", new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            askText("Remove pages", "Pages to remove, for example 2,4-5", "",
                                    new Menus.Text() {
                                        @Override
                                        public void done(String value) {
                                            int[] pages = parsePages(value);
                                            if (pages == null) {
                                                toast("Use numbers like 1-3,5");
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
                                                toast("Use numbers like 1-3,5");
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
                                            begin("numbered", source, styles[which], null,
                                                    null, 0);
                                        }
                                    });
                        }
                    });
            addTool(list, "Add watermark",
                    "Writes text diagonally across every page", new View.OnClickListener() {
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
            addTool(list, "Crop pages",
                    "Trim margins from every page, in percent of the page",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            askCrop();
                        }
                    });
            addTool(list, "Add a text box",
                    "Writes your text at a chosen place on one page",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            askTextBox();
                        }
                    });

            section(list, "Optimize, convert and intelligence");
            addTool(list, "Repair PDF",
                    "Rebuilds a damaged PDF into a clean, fresh file",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            repairPdf();
                        }
                    });
            addTool(list, "PDF to JPG",
                    "Saves every page as a JPG picture", new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            pdfToJpg();
                        }
                    });
            addTool(list, "PDF to Word (.docx)",
                    "Takes the text out and builds an editable Word file",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            convertFromPdf("docx");
                        }
                    });
            addTool(list, "PDF to PowerPoint (.pptx)",
                    "One slide for each PDF page, with its text",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            convertFromPdf("pptx");
                        }
                    });
            addTool(list, "PDF to Excel (.xlsx)",
                    "Each text line becomes a row in a sheet",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            convertFromPdf("xlsx");
                        }
                    });
            addTool(list, "PDF to Markdown (.md)",
                    "Saves the text with headings and page breaks",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            convertFromPdf("md");
                        }
                    });
            addTool(list, "PDF to text (.txt)",
                    "Saves the plain text of every page", new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            convertFromPdf("txt");
                        }
                    });
            addTool(list, "Archive PDF (flattened)",
                    "Rebuilds every page as a clean picture PDF; no fonts, forms or scripts stay",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            archivePdf();
                        }
                    });
            addTool(list, "Fill PDF form",
                    "Reads the fillable fields and saves your answers in a copy",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            fillFormFlow();
                        }
                    });
            addTool(list, "Redact text",
                    "Finds the words you type and blacks them out for good",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            redactText();
                        }
                    });
            addTool(list, "Redact an area",
                    "Blacks out a box on one page, in percent of the page",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            redactArea();
                        }
                    });
            addTool(list, "Compare with another PDF",
                    "Pick a second PDF and get a page-by-page text report",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            pickPdf(PICK_COMPARE);
                        }
                    });
            addTool(list, "Summarize (offline)",
                    "Picks the most important sentences into a short text file",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            summarizePdf();
                        }
                    });
            addTool(list, "Translate text (online)",
                    "Takes the text out and opens Google Translate in the browser",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            translatePdf();
                        }
                    });

            section(list, "Security");
            addTool(list, "Protect with password",
                    "Saves a copy that asks for your password when it opens",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            protectPdf();
                        }
                    });
            addTool(list, "Unlock (remove password)",
                    "Type the current password and save a copy that opens without one",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            unlockPdf();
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
        }

        section(list, "Make a PDF from files");
        addTool(list, "Scan to PDF",
                "Pick photos of pages; they are cleaned up like scans and saved as one PDF",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickImages(PICK_SCAN);
                    }
                });
        addTool(list, "JPG to PDF",
                "Pick one or more pictures and save them as PDF pages",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickImages(PICK_JPG);
                    }
                });
        addTool(list, "Word to PDF",
                "Pick a .docx file and save it as a PDF", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickOffice("docx");
                    }
                });
        addTool(list, "PowerPoint to PDF",
                "Pick a .pptx file; each slide becomes a PDF page",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickOffice("pptx");
                    }
                });
        addTool(list, "Excel to PDF",
                "Pick a .xlsx file; sheets become tables in a PDF",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickOffice("xlsx");
                    }
                });
        addTool(list, "HTML to PDF",
                "Pick a saved .html page; its text is saved as a PDF",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickHtml();
                    }
                });
    }

    private void section(LinearLayout list, String title) {
        TextView label = Ui.label(this, title.toUpperCase(Locale.US), 11f, Ui.TEXT_DIM, true);
        label.setLetterSpacing(0.14f);
        label.setPadding(Ui.dp(this, 2), Ui.dp(this, 14), Ui.dp(this, 2), Ui.dp(this, 8));
        list.addView(label);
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

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private static String savedMessage(String name) {
        return "Saved " + name + " in Download/EverythingMoe";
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

    private void askForm(String title, String[] hints, String[] values, int[] types,
                         String action, final FormDone done) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 4));
        final EditText[] inputs = new EditText[hints.length];
        for (int i = 0; i < hints.length; i++) {
            EditText input = new EditText(this);
            input.setHint(hints[i]);
            if (values != null && i < values.length && values[i] != null) {
                input.setText(values[i]);
            }
            input.setTextColor(Ui.TEXT);
            input.setHintTextColor(Ui.HINT);
            if (types != null && i < types.length) {
                input.setInputType(types[i]);
            }
            box.addView(input);
            inputs[i] = input;
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton(action, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String[] out = new String[inputs.length];
                        for (int i = 0; i < inputs.length; i++) {
                            out[i] = inputs[i].getText().toString();
                        }
                        done.done(out);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static float parseFloat(String raw, float fallback) {
        try {
            return Float.parseFloat(raw == null ? "" : raw.trim().replace(',', '.'));
        } catch (Throwable e) {
            return fallback;
        }
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw == null ? "" : raw.trim());
        } catch (Throwable e) {
            return fallback;
        }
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

    // ------------------------------------------------------------------ pickers

    private void pickSource() {
        pickPdf(PICK_SOURCE);
    }

    private void pickPdf(int request) {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("application/pdf");
            startActivityForResult(pick, request);
        } catch (Throwable e) {
            toast("No file picker found");
        }
    }

    private void pickImages(int request) {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(pick, request);
        } catch (Throwable e) {
            toast("No file picker found");
        }
    }

    private void pickOffice(String ext) {
        String mime = ext.equals("docx")
                ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                : ext.equals("pptx")
                ? "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        pendingOfficeKind = ext;
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("*/*");
            pick.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{mime, "application/zip", "application/octet-stream"});
            startActivityForResult(pick, PICK_OFFICE);
        } catch (Throwable e) {
            toast("No file picker found");
        }
    }

    private void pickHtml() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("*/*");
            pick.putExtra(Intent.EXTRA_MIME_TYPES,
                    new String[]{"text/html", "application/xhtml+xml", "text/plain"});
            startActivityForResult(pick, PICK_HTML);
        } catch (Throwable e) {
            toast("No file picker found");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        if (requestCode == PICK_SOURCE && data.getData() != null) {
            Uri uri = data.getData();
            Intent again = new Intent(this, PdfToolsActivity.class);
            again.putExtra(EXTRA_URI, uri.toString());
            again.putExtra(EXTRA_NAME, PdfFiles.displayName(this, uri, "document.pdf"));
            startActivity(again);
            finish();
            return;
        }
        if (requestCode == PICK_MERGE && data.getData() != null) {
            begin("merged", source, data.getData().toString(), null, null, 0);
            return;
        }
        if (requestCode == PICK_COMPARE && data.getData() != null) {
            comparePdfs(data.getData());
            return;
        }
        if (requestCode == PICK_SCAN || requestCode == PICK_JPG) {
            final List<Uri> uris = collectUris(data);
            if (uris.isEmpty()) {
                toast("No pictures were picked");
                return;
            }
            final boolean scan = requestCode == PICK_SCAN;
            work(scan ? "Making a scan PDF..." : "Making a PDF from the pictures...",
                    new Work() {
                        @Override
                        public String run() throws Exception {
                            byte[] dataPdf = PdfConvert.imagesToPdf(PdfToolsActivity.this,
                                    uris, scan);
                            String fileName = (scan ? "Scan_" : "Images_") + PdfFiles.stamp()
                                    + ".pdf";
                            PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                                    fileName, "application/pdf", dataPdf);
                            return savedMessage(saved.name)
                                    + (scan ? " (" + uris.size() + " page pictures)" : "");
                        }
                    });
            return;
        }
        if (requestCode == PICK_OFFICE && data.getData() != null) {
            convertOffice(data.getData(), pendingOfficeKind);
            return;
        }
        if (requestCode == PICK_HTML && data.getData() != null) {
            pickHtmlDone(data.getData());
        }
    }

    private static List<Uri> collectUris(Intent data) {
        List<Uri> out = new ArrayList<Uri>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) {
                    out.add(uri);
                }
            }
        }
        if (out.isEmpty() && data.getData() != null) {
            out.add(data.getData());
        }
        return out;
    }

    // ------------------------------------------------------------------ background work

    private void work(final String busyText, final Work task) {
        if (working) {
            return;
        }
        working = true;
        status.setText(busyText);
        Bg.start(new Runnable() {
            @Override
            public void run() {
                try {
                    final String message = task.run();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            working = false;
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            status.setText(message);
                            Toast.makeText(PdfToolsActivity.this, message,
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (final Throwable e) {
                    final String why = PdfKit.friendly(e, "Could not make the PDF");
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            working = false;
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            status.setText(why);
                            Toast.makeText(PdfToolsActivity.this, why,
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private String base() {
        return PdfFiles.baseName(sourceName);
    }

    private void convertFromPdf(final String ext) {
        final String busy = ext.equals("docx") ? "Making the Word file..."
                : ext.equals("pptx") ? "Making the PowerPoint file..."
                : ext.equals("xlsx") ? "Making the Excel file..."
                : ext.equals("md") ? "Making the Markdown file..." : "Reading the text...";
        work(busy, new Work() {
            @Override
            public String run() throws Exception {
                File local = PdfFiles.local(PdfToolsActivity.this, source);
                try {
                    List<String> pages = PdfKit.pageTexts(local, null);
                    if (!PdfKit.hasText(pages)) {
                        throw new java.io.IOException("This PDF has no text layer "
                                + "(scanned pages). Use PDF to JPG or Scan to PDF instead.");
                    }
                    String name = base();
                    String stamp = PdfFiles.stamp();
                    if (ext.equals("txt") || ext.equals("md")) {
                        String content = ext.equals("md")
                                ? PdfKit.toMarkdown(pages, name) : PdfKit.join(pages);
                        String mime = ext.equals("md") ? "text/markdown" : "text/plain";
                        PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                                name + "_" + stamp + "." + ext, mime,
                                content.getBytes("UTF-8"));
                        return savedMessage(saved.name);
                    }
                    byte[] data;
                    String mime;
                    if (ext.equals("docx")) {
                        List<String> lines = new ArrayList<String>();
                        for (String page : pages) {
                            for (String line : page.split("\n", -1)) {
                                lines.add(line);
                            }
                        }
                        data = OfficeFromText.docx(name, lines);
                        mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
                    } else if (ext.equals("pptx")) {
                        data = OfficeFromText.pptx(name, pages);
                        mime = "application/vnd.openxmlformats-officedocument.presentationml.presentation";
                    } else {
                        data = OfficeFromText.xlsx(name, OfficeFromText.rowsFromText(pages));
                        mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                    }
                    PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                            name + "_" + stamp + "." + ext, mime, data);
                    return savedMessage(saved.name);
                } finally {
                    PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                }
            }
        });
    }

    private void archivePdf() {
        work("Rebuilding a clean archive copy...", new Work() {
            @Override
            public String run() throws Exception {
                byte[] flat = PdfConvert.rasterize(PdfToolsActivity.this, source, null, 2.0f);
                flat = PdfKit.withMetadata(flat, base(), "EverythingMoe archive copy");
                PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                        base() + "_archive_" + PdfFiles.stamp() + ".pdf",
                        "application/pdf", flat);
                return savedMessage(saved.name);
            }
        });
    }

    private void repairPdf() {
        work("Repairing the PDF...", new Work() {
            @Override
            public String run() throws Exception {
                File local = PdfFiles.local(PdfToolsActivity.this, source);
                Throwable firstError = null;
                byte[] repaired = null;
                try {
                    try {
                        repaired = PdfKit.repair(local);
                    } catch (Throwable e) {
                        firstError = e;
                    }
                } finally {
                    PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                }
                if (repaired == null) {
                    try {
                        repaired = build("repaired", source, null, null, null, 0);
                    } catch (Throwable e) {
                        if (firstError != null) {
                            throw new java.io.IOException(PdfKit.friendly(firstError,
                                    "This PDF could not be repaired"));
                        }
                        throw e;
                    }
                }
                PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                        base() + "_repaired_" + PdfFiles.stamp() + ".pdf",
                        "application/pdf", repaired);
                return savedMessage(saved.name);
            }
        });
    }

    private void pdfToJpg() {
        work("Making JPG pictures...", new Work() {
            @Override
            public String run() throws Exception {
                List<byte[]> pages = PdfConvert.pdfToJpgs(PdfToolsActivity.this, source);
                String name = base();
                String stamp = PdfFiles.stamp();
                for (int i = 0; i < pages.size(); i++) {
                    PdfFiles.save(PdfToolsActivity.this,
                            name + "_" + stamp + "_p" + (i + 1) + ".jpg", "image/jpeg",
                            pages.get(i));
                }
                return "Saved " + pages.size() + (pages.size() == 1 ? " JPG picture"
                        : " JPG pictures") + " in Download/EverythingMoe ("
                        + name + "_" + stamp + "_p...)";
            }
        });
    }

    private void askCrop() {
        String[] hints = {"Left margin %", "Top margin %", "Right margin %",
                "Bottom margin %"};
        String[] values = {"0", "0", "0", "0"};
        int[] types = new int[hints.length];
        for (int i = 0; i < types.length; i++) {
            types[i] = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        }
        askForm("Crop pages", hints, values, types, "Crop", new FormDone() {
            @Override
            public void done(String[] out) {
                final float left = parseFloat(out[0], 0f);
                final float top = parseFloat(out[1], 0f);
                final float right = parseFloat(out[2], 0f);
                final float bottom = parseFloat(out[3], 0f);
                if (left == 0f && top == 0f && right == 0f && bottom == 0f) {
                    toast("Type at least one margin to crop");
                    return;
                }
                work("Cropping the pages...", new Work() {
                    @Override
                    public String run() throws Exception {
                        File local = PdfFiles.local(PdfToolsActivity.this, source);
                        try {
                            byte[] data = PdfKit.crop(local, null, left, top, right, bottom);
                            PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                                    base() + "_cropped_" + PdfFiles.stamp() + ".pdf",
                                    "application/pdf", data);
                            return savedMessage(saved.name);
                        } finally {
                            PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                        }
                    }
                });
            }
        });
    }

    private void askTextBox() {
        String[] hints = {"Page number (1 = first)", "X % from left", "Y % from top",
                "Text size (pt)", "Text to add"};
        String[] values = {"1", "10", "10", "14", ""};
        int[] types = {
                InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE};
        askForm("Add a text box", hints, values, types, "Add", new FormDone() {
            @Override
            public void done(String[] out) {
                final int page = parseInt(out[0], 1);
                final float x = parseFloat(out[1], 10f);
                final float y = parseFloat(out[2], 10f);
                final float size = parseFloat(out[3], 14f);
                final String text = out[4] == null ? "" : out[4];
                if (text.trim().length() == 0) {
                    toast("Type the text to add");
                    return;
                }
                work("Adding the text...", new Work() {
                    @Override
                    public String run() throws Exception {
                        File local = PdfFiles.local(PdfToolsActivity.this, source);
                        try {
                            byte[] data = PdfKit.addText(local, null, page, x, y, size,
                                    text);
                            PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                                    base() + "_text_" + PdfFiles.stamp() + ".pdf",
                                    "application/pdf", data);
                            return savedMessage(saved.name);
                        } finally {
                            PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                        }
                    }
                });
            }
        });
    }

    private void fillFormFlow() {
        if (working) {
            return;
        }
        working = true;
        status.setText("Reading the form fields...");
        Bg.start(new Runnable() {
            @Override
            public void run() {
                List<PdfKit.Field> fields = null;
                String error = null;
                File local = null;
                try {
                    local = PdfFiles.local(PdfToolsActivity.this, source);
                    fields = PdfKit.fields(local, null);
                } catch (Throwable e) {
                    error = PdfKit.friendly(e, "Could not read the form");
                } finally {
                    PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                }
                final List<PdfKit.Field> found = fields;
                final String why = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        working = false;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (why != null) {
                            status.setText(why);
                            toast(why);
                            return;
                        }
                        if (found == null || found.isEmpty()) {
                            String none = "This PDF has no fillable form fields";
                            status.setText(none);
                            toast(none);
                            return;
                        }
                        showFormDialog(found);
                    }
                });
            }
        });
    }

    private void showFormDialog(final List<PdfKit.Field> fields) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 4));
        List<EditText> inputs = new ArrayList<EditText>();
        List<String> names = new ArrayList<String>();
        int shown = Math.min(fields.size(), 40);
        for (int i = 0; i < shown; i++) {
            PdfKit.Field field = fields.get(i);
            String label = field.name + (field.kind.equals("check") ? "  (yes or no)" : "");
            TextView name = Ui.label(this, label, 12f, Ui.TEXT_DIM, true);
            name.setPadding(0, Ui.dp(this, 8), 0, 0);
            box.addView(name);
            EditText input = new EditText(this);
            input.setText(field.value);
            input.setHint(field.kind.equals("check") ? "yes or no" : "Value");
            input.setTextColor(Ui.TEXT);
            input.setHintTextColor(Ui.HINT);
            box.addView(input);
            inputs.add(input);
            names.add(field.name);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("Fill PDF form")
                .setView(scroll)
                .setPositiveButton("Save copy", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final Map<String, String> values = new LinkedHashMap<String, String>();
                        for (int i = 0; i < names.size(); i++) {
                            values.put(names.get(i), inputs.get(i).getText().toString());
                        }
                        work("Saving the filled form...", new Work() {
                            @Override
                            public String run() throws Exception {
                                File local = PdfFiles.local(PdfToolsActivity.this, source);
                                try {
                                    byte[] data = PdfKit.fillForm(local, null, values);
                                    PdfFiles.Saved saved = PdfFiles.save(
                                            PdfToolsActivity.this, base() + "_filled_"
                                                    + PdfFiles.stamp() + ".pdf",
                                            "application/pdf", data);
                                    return savedMessage(saved.name);
                                } finally {
                                    PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                                }
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void redactText() {
        askText("Redact text", "Words to black out (every match)", "", new Menus.Text() {
            @Override
            public void done(String value) {
                final String needle = value == null ? "" : value.trim();
                if (needle.length() == 0) {
                    return;
                }
                work("Finding and blacking out the text...", new Work() {
                    @Override
                    public String run() throws Exception {
                        File local = PdfFiles.local(PdfToolsActivity.this, source);
                        List<List<float[]>> rects;
                        try {
                            rects = PdfKit.findTextRects(local, null, needle);
                        } finally {
                            PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                        }
                        int matches = 0;
                        for (List<float[]> page : rects) {
                            if (page != null) {
                                matches += page.size();
                            }
                        }
                        if (matches == 0) {
                            throw new java.io.IOException("Text not found in this PDF "
                                    + "(pages turned sideways are skipped)");
                        }
                        byte[] data = PdfConvert.rasterize(PdfToolsActivity.this, source,
                                rects, 2.0f);
                        PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                                base() + "_redacted_" + PdfFiles.stamp() + ".pdf",
                                "application/pdf", data);
                        return savedMessage(saved.name) + " (" + matches
                                + (matches == 1 ? " match blacked out and removed)"
                                : " matches blacked out and removed)");
                    }
                });
            }
        });
    }

    private void redactArea() {
        String[] hints = {"Page number (1 = first)", "Left %", "Top %", "Width %", "Height %"};
        String[] values = {"1", "10", "10", "30", "10"};
        int[] types = new int[hints.length];
        for (int i = 0; i < types.length; i++) {
            types[i] = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        }
        askForm("Redact an area", hints, values, types, "Black out", new FormDone() {
            @Override
            public void done(String[] out) {
                final int page = parseInt(out[0], 1);
                final float x = parseFloat(out[1], 10f);
                final float y = parseFloat(out[2], 10f);
                final float w = parseFloat(out[3], 30f);
                final float h = parseFloat(out[4], 10f);
                if (page < 1 || x < 0f || y < 0f || w <= 0f || h <= 0f
                        || x + w > 100f || y + h > 100f) {
                    toast("Use a page from 1 and a box inside 0 to 100 percent");
                    return;
                }
                work("Blacking out the area...", new Work() {
                    @Override
                    public String run() throws Exception {
                        int count = pageCount(source);
                        if (page > count) {
                            throw new java.io.IOException("Page " + page
                                    + " is not in this PDF");
                        }
                        List<List<float[]>> rects = new ArrayList<List<float[]>>();
                        for (int i = 0; i < count; i++) {
                            rects.add(new ArrayList<float[]>());
                        }
                        rects.get(page - 1).add(new float[]{x / 100f, y / 100f, w / 100f,
                                h / 100f});
                        byte[] data = PdfConvert.rasterize(PdfToolsActivity.this, source,
                                rects, 2.0f);
                        PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                                base() + "_redacted_" + PdfFiles.stamp() + ".pdf",
                                "application/pdf", data);
                        return savedMessage(saved.name);
                    }
                });
            }
        });
    }

    private int pageCount(Uri uri) throws Exception {
        ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "r");
        if (pfd == null) {
            throw new java.io.IOException("Could not open the PDF");
        }
        PdfRenderer renderer = new PdfRenderer(pfd);
        try {
            return renderer.getPageCount();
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
    }

    private void comparePdfs(final Uri second) {
        work("Comparing the two PDFs...", new Work() {
            @Override
            public String run() throws Exception {
                File firstLocal = PdfFiles.local(PdfToolsActivity.this, source);
                File secondLocal = null;
                try {
                    secondLocal = PdfFiles.local(PdfToolsActivity.this, second);
                    String secondName = PdfFiles.displayName(PdfToolsActivity.this, second,
                            "second.pdf");
                    String report = PdfKit.compare(firstLocal, secondLocal, null, null,
                            sourceName, secondName);
                    PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                            base() + "_compare_" + PdfFiles.stamp() + ".txt", "text/plain",
                            report.getBytes("UTF-8"));
                    return savedMessage(saved.name);
                } finally {
                    PdfFiles.deleteTemp(PdfToolsActivity.this, firstLocal);
                    PdfFiles.deleteTemp(PdfToolsActivity.this, secondLocal);
                }
            }
        });
    }

    private void protectPdf() {
        String[] hints = {"Open password (asked when the PDF opens)",
                "Owner password (optional)"};
        String[] values = {"", ""};
        int[] types = {
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD};
        askForm("Protect with password", hints, values, types, "Protect", new FormDone() {
            @Override
            public void done(String[] out) {
                final String user = out[0] == null ? "" : out[0].trim();
                final String owner = out[1] == null ? "" : out[1].trim();
                if (user.length() == 0) {
                    toast("Type an open password");
                    return;
                }
                work("Protecting the PDF...", new Work() {
                    @Override
                    public String run() throws Exception {
                        File local = PdfFiles.local(PdfToolsActivity.this, source);
                        try {
                            byte[] data = PdfKit.protect(local, user, owner);
                            PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                                    base() + "_protected_" + PdfFiles.stamp() + ".pdf",
                                    "application/pdf", data);
                            return savedMessage(saved.name);
                        } finally {
                            PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                        }
                    }
                });
            }
        });
    }

    private void unlockPdf() {
        String[] hints = {"Current password of this PDF"};
        String[] values = {""};
        int[] types = {InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD};
        askForm("Unlock PDF", hints, values, types, "Unlock", new FormDone() {
            @Override
            public void done(String[] out) {
                final String password = out[0] == null ? "" : out[0];
                if (password.length() == 0) {
                    toast("Type the current password");
                    return;
                }
                work("Removing the password...", new Work() {
                    @Override
                    public String run() throws Exception {
                        File local = PdfFiles.local(PdfToolsActivity.this, source);
                        try {
                            byte[] data = PdfKit.unlock(local, password);
                            PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                                    base() + "_unlocked_" + PdfFiles.stamp() + ".pdf",
                                    "application/pdf", data);
                            return savedMessage(saved.name);
                        } finally {
                            PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                        }
                    }
                });
            }
        });
    }

    private void summarizePdf() {
        work("Making a short summary...", new Work() {
            @Override
            public String run() throws Exception {
                File local = PdfFiles.local(PdfToolsActivity.this, source);
                try {
                    List<String> pages = PdfKit.pageTexts(local, null);
                    if (!PdfKit.hasText(pages)) {
                        throw new java.io.IOException("This PDF has no text layer "
                                + "(scanned pages)");
                    }
                    String summary = PdfKit.summary(pages, 7);
                    if (summary.length() == 0) {
                        summary = "(No sentences were found to summarize)";
                    }
                    String text = "Summary of " + sourceName + "\n\n" + summary + "\n";
                    PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                            base() + "_summary_" + PdfFiles.stamp() + ".txt", "text/plain",
                            text.getBytes("UTF-8"));
                    return savedMessage(saved.name);
                } finally {
                    PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                }
            }
        });
    }

    private void translatePdf() {
        Menus.confirm(this, "Translate text (online)",
                "This takes the text out of the PDF and opens Google Translate in the "
                        + "browser. The text is sent to Google. Continue?", "Continue",
                new Runnable() {
                    @Override
                    public void run() {
                        askText("Translate", "Target language code, for example en, bn or es",
                                "en", new Menus.Text() {
                                    @Override
                                    public void done(String value) {
                                        final String code = value == null ? "en"
                                                : value.trim().toLowerCase(Locale.US);
                                        if (code.length() == 0) {
                                            return;
                                        }
                                        work("Opening Google Translate...", new Work() {
                                            @Override
                                            public String run() throws Exception {
                                                File local = PdfFiles.local(
                                                        PdfToolsActivity.this, source);
                                                String text;
                                                try {
                                                    List<String> pages = PdfKit.pageTexts(
                                                            local, null);
                                                    if (!PdfKit.hasText(pages)) {
                                                        throw new java.io.IOException(
                                                                "This PDF has no text layer "
                                                                        + "(scanned pages)");
                                                    }
                                                    text = PdfKit.join(pages);
                                                } finally {
                                                    PdfFiles.deleteTemp(
                                                            PdfToolsActivity.this, local);
                                                }
                                                if (text.length() > 4500) {
                                                    text = text.substring(0, 4500);
                                                }
                                                final String url = "https://translate.google.com/"
                                                        + "?sl=auto&tl="
                                                        + URLEncoder.encode(code, "UTF-8")
                                                        + "&op=translate&text="
                                                        + URLEncoder.encode(text, "UTF-8");
                                                runOnUiThread(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        if (isFinishing() || isDestroyed()) {
                                                            return;
                                                        }
                                                        try {
                                                            Intent browser = new Intent(
                                                                    PdfToolsActivity.this,
                                                                    BrowserActivity.class);
                                                            browser.putExtra(
                                                                    BrowserActivity.EXTRA_URL,
                                                                    url);
                                                            startActivity(browser);
                                                        } catch (Throwable e) {
                                                            toast("Could not open the browser");
                                                        }
                                                    }
                                                });
                                                return "Opening Google Translate in the browser";
                                            }
                                        });
                                    }
                                });
                    }
                });
    }

    // ------------------------------------------------------------------ create PDF tools

    private void convertOffice(final Uri uri, final String ext) {
        final String kind = ext == null || ext.length() == 0 ? "docx" : ext;
        work("Making a PDF from the " + kind + " file...", new Work() {
            @Override
            public String run() throws Exception {
                File local = PdfFiles.local(PdfToolsActivity.this, uri);
                try {
                    byte[] data = PdfConvert.officeToPdf(local, kind);
                    String original = PdfFiles.displayName(PdfToolsActivity.this, uri,
                            "document." + kind);
                    String fileName = PdfFiles.baseName(original) + "_"
                            + PdfFiles.stamp() + ".pdf";
                    PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this, fileName,
                            "application/pdf", data);
                    return savedMessage(saved.name);
                } finally {
                    PdfFiles.deleteTemp(PdfToolsActivity.this, local);
                }
            }
        });
    }

    private void pickHtmlDone(final Uri uri) {
        if (working) {
            return;
        }
        working = true;
        status.setText("Reading the HTML file...");
        Bg.start(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] data = PdfFiles.readAll(PdfToolsActivity.this, uri,
                            8 * 1024 * 1024);
                    byte[] pdf = PdfConvert.htmlToPdf(new String(data, "UTF-8"));
                    final PdfFiles.Saved saved = PdfFiles.save(PdfToolsActivity.this,
                            "HTML_" + PdfFiles.stamp() + ".pdf", "application/pdf", pdf);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            working = false;
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            String message = savedMessage(saved.name);
                            status.setText(message);
                            toast(message);
                        }
                    });
                } catch (final Throwable e) {
                    final String why = PdfKit.friendly(e,
                            "Could not make a PDF from this HTML file");
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            working = false;
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            status.setText(why);
                            toast(why);
                        }
                    });
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }

    // ------------------------------------------------------------------ signature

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
                                    Toast.makeText(PdfToolsActivity.this,
                                            "Draw a signature first",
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

    // ------------------------------------------------------------------ raster operations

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
                    } catch (Throwable e) {
                        two = null;
                    }
                }
                if (pfdTwo != null) {
                    try {
                        pfdTwo.close();
                    } catch (Throwable e) {
                        pfdTwo = null;
                    }
                }
                try {
                    one.close();
                } catch (Throwable e) {
                    one = null;
                }
                try {
                    pfd.close();
                } catch (Throwable e) {
                    pfd = null;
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
        if (values == null) {
            return false;
        }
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
            if (!dir.exists() && !dir.mkdirs()) {
                throw new java.io.IOException("Could not save the PDF");
            }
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
        } catch (Throwable e) {
            // The file is saved; only the media index update did not run.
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
