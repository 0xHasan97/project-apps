package com.everythingmoe.app;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Opens anything that is not sound, video or a picture inside the app: text and Office
 * documents in an editor that can save, PDFs page by page with highlight marks, archives
 * as a browsable and extractable list, and anything else with its details and a hex look
 * at the first bytes. Edits stay in memory until Save (or auto-save) writes them; Undo and
 * Redo step through changes; the app remembers where the reader stopped and any marks.
 */
public class FileViewerActivity extends Activity {

    private static final int READ_LIMIT = 1500000;
    private static final int SHOW_LIMIT = 300000;
    private static final int MAX_HISTORY = 80;
    private static final int HIGHLIGHT = 0x66FFD54F;
    private static final int HIGHLIGHT_EDGE = 0xCCFFC107;
    private static final long PUSH_DELAY = 650L;
    private static final long SAVE_DELAY = 1800L;
    private static final long POSITION_DELAY = 500L;

    private Uri uri = Uri.EMPTY;
    private String name = "";
    private String mime = "";
    private File file;
    private ScrollView scroll;
    private LinearLayout content;
    private int paintedTheme;
    private EditText editor;
    private Result current;
    private boolean extracting;
    private String archiveExt = "";
    private String archivePassword = "";
    private String officeExt = "";
    private String docKey = "";
    private TextView tableToggle;
    private LinearLayout tableBox;
    private boolean tableUpdating;

    private final Handler handler = new Handler(Looper.getMainLooper());

    // Toolbar
    private View toolbarWrap;
    private TextView undoBtn;
    private TextView redoBtn;
    private TextView markBtn;
    private TextView saveBtn;
    private TextView autoBtn;
    private TextView stateLabel;

    // Text and Office documents
    private boolean textDoc;
    private String savedText = "";
    private final TreeSet<Integer> marked = new TreeSet<Integer>();
    private TreeSet<Integer> savedMarks = new TreeSet<Integer>();
    private final ArrayList<BackgroundColorSpan> markSpans = new ArrayList<BackgroundColorSpan>();
    private final ArrayList<Snap> history = new ArrayList<Snap>();
    private int histAt = -1;
    private boolean applyingSnap;
    private int editLine;
    private int removedBreaks;
    private boolean autoSave = true;
    private String savedNote = "Saved";
    private Runnable pendingPush;
    private Runnable pendingSave;
    private Runnable pendingPosition;

    // PDF documents
    private boolean pdfDoc;
    private boolean markMode;
    private final ArrayList<PdfPageView> pageViews = new ArrayList<PdfPageView>();
    private final ArrayList<ArrayList<float[]>> pageRects = new ArrayList<ArrayList<float[]>>();
    private ArrayList<ArrayList<float[]>> savedRects = new ArrayList<ArrayList<float[]>>();

    private boolean positionRestored;

    /** One point in the edit history: the text and its marked lines, or the PDF regions. */
    private static final class Snap {
        String text;
        TreeSet<Integer> lines;
        ArrayList<ArrayList<float[]>> rects;
    }

    static void open(Activity activity, Uri uri, String name, String mime, File file) {
        Intent intent = new Intent(activity, FileViewerActivity.class);
        intent.putExtra("uri", uri == null ? "" : uri.toString());
        intent.putExtra("name", name == null ? "" : name);
        intent.putExtra("mime", mime == null ? "" : mime);
        if (file != null) {
            intent.putExtra("path", file.getAbsolutePath());
        }
        activity.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        Intent intent = getIntent();
        if (intent != null) {
            String raw = intent.getStringExtra("uri");
            uri = raw == null || raw.length() == 0 ? Uri.EMPTY : Uri.parse(raw);
            name = intent.getStringExtra("name") == null ? "" : intent.getStringExtra("name");
            mime = intent.getStringExtra("mime") == null ? "" : intent.getStringExtra("mime");
            String path = intent.getStringExtra("path");
            if (path != null && path.length() > 0) {
                file = new File(path);
            }
        }
        if (name.length() == 0) {
            name = "File";
        }
        docKey = DocState.key(uri, name, file);
        autoSave = DocState.autoSave(this);
        buildUi();
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        savePositionNow();
        if (textDoc || pdfDoc) {
            flushPush();
            if (autoSave && isDirty()) {
                persist(false);
            }
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 4));
        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView heading = Ui.label(this, name, 18f, Ui.TEXT, true);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titles.addView(heading);
        String ext = MediaFile.extension(name).toUpperCase(Locale.US);
        titles.addView(Ui.label(this, ext.length() == 0 ? "File" : ext + " file", 11f,
                Ui.TEXT_DIM, false));
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        // The edit toolbar is hidden until a document that supports it is shown.
        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setClipToPadding(false);
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 6));
        undoBtn = toolGlyph("\u21B6", "Undo change", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                undo();
            }
        });
        redoBtn = toolGlyph("\u21B7", "Redo change", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                redo();
            }
        });
        markBtn = toolGlyph("\u270E", "Mark highlight", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleMark();
            }
        });
        saveBtn = Ui.label(this, R.string.lbl_save, 13f, Ui.ON_ACCENT, true);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
        saveBtn.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        saveBtn.setContentDescription("Save changes");
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                persist(true);
            }
        });
        autoBtn = toolGlyph("Auto-save", "Auto-save switch", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                autoSave = !autoSave;
                DocState.setAutoSave(FileViewerActivity.this, autoSave);
                refreshState();
                updateTools();
                if (autoSave && isDirty()) {
                    persist(false);
                }
            }
        });
        TextView more = toolGlyph("\u22EE", "Document options", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editMenu();
            }
        });
        tools.addView(undoBtn, toolParams());
        tools.addView(redoBtn, toolParams());
        tools.addView(markBtn, toolParams());
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.leftMargin = Ui.dp(this, 4);
        saveLp.rightMargin = Ui.dp(this, 4);
        tools.addView(saveBtn, saveLp);
        tools.addView(autoBtn, toolParams());
        tools.addView(more, toolParams());
        stateLabel = Ui.label(this, R.string.lbl_sym_blank, 11f, Ui.TEXT_DIM, false);
        stateLabel.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        stateLabel.setSingleLine(true);
        tools.addView(stateLabel);
        strip.addView(tools, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        toolbarWrap = strip;
        toolbarWrap.setVisibility(View.GONE);
        root.addView(toolbarWrap);

        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                if (!positionRestored) {
                    return;
                }
                if (pendingPosition != null) {
                    handler.removeCallbacks(pendingPosition);
                }
                pendingPosition = new Runnable() {
                    @Override
                    public void run() {
                        pendingPosition = null;
                        savePositionNow();
                    }
                };
                handler.postDelayed(pendingPosition, POSITION_DELAY);
            }
        });

        setContentView(root);
        SystemBars.install(this, root);
    }

    private TextView toolGlyph(String glyph, String desc, View.OnClickListener click) {
        boolean words = glyph.length() > 2;
        TextView view = Ui.label(this, glyph, words ? 12f : 20f, Ui.TEXT, words);
        view.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        view.setContentDescription(desc);
        view.setClickable(true);
        view.setOnClickListener(click);
        return view;
    }

    private LinearLayout.LayoutParams toolParams() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    // ------------------------------------------------------------------ load

    private static final class ArchiveItem {
        String entry = "";
        long size = -1;
        boolean dir;
    }

    private static final class Result {
        String note = "";
        String info = "";
        String text;
        boolean editable;
        List<Bitmap> pages;
        List<ArchiveItem> archive;
        String officeExt;
        String officeOriginal;
        TreeSet<Integer> fileMarks;
        ArrayList<ArrayList<float[]>> pdfMarks;
        boolean needsPassword;
    }

    private void load() {
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                final Result result = build();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        current = result;
                        show(result);
                    }
                });
            }
        }, "em-file-view").start();
    }

    private Result build() {
        Result result = new Result();
        String ext = MediaFile.extension(name);
        try {
            if (ext.equals("pdf") || "application/pdf".equalsIgnoreCase(mime)) {
                try {
                    return buildPdf();
                } catch (Throwable e) {
                    result.note = "This PDF could not be opened";
                    result.text = "Android could not read the pages. The file may be "
                            + "password protected or damaged.";
                    return result;
                }
            }
            long length = file != null ? file.length() : -1;
            if (Office.handles(ext)) {
                try {
                    return buildOffice(ext);
                } catch (Throwable e) {
                    result.note = "This " + (ext.equals("docx") ? "Word"
                            : ext.equals("xlsx") ? "Excel" : "PowerPoint")
                            + " file could not be opened";
                    result.text = e.getMessage() == null ? "The document is damaged or "
                            + "uses a newer format than this app can read." : e.getMessage();
                    return result;
                }
            }
            if (Archives.isArchive(ext)) {
                try {
                    return buildArchive(ext);
                } catch (Throwable e) {
                    if (Archives.needsPassword(e)) {
                        result.note = "Password protected archive";
                        result.text = Archives.friendlyError(e);
                        result.needsPassword = true;
                        return result;
                    }
                    result.note = "This archive could not be opened";
                    result.text = Archives.friendlyError(e);
                    return result;
                }
            }
            byte[] data = readHead();
            if (looksText(data)) {
                boolean complete = length < 0 ? data.length < READ_LIMIT : length <= data.length;
                String text = new String(data, 0, data.length, "UTF-8");
                result.editable = complete;
                if (text.length() > SHOW_LIMIT) {
                    text = text.substring(0, SHOW_LIMIT) + "\n\n\u2026 the rest is not shown";
                    result.editable = false;
                }
                result.note = (complete ? "Text file  \u00b7  editable" : "Text file")
                        + "  \u00b7  " + FileOpen.size(data.length)
                        + (length > data.length ? " of " + FileOpen.size(length) : "");
                result.text = text;
                return result;
            }
            StringBuilder info = new StringBuilder();
            info.append("Name  ").append(name).append("\n");
            info.append("Size  ").append(FileOpen.size(length >= 0 ? length : data.length))
                    .append("\n");
            info.append("Type  ").append(typeLabel(ext)).append("\n");
            if (file != null) {
                info.append("Where  ").append(file.getAbsolutePath()).append("\n");
                info.append("Changed  ").append(android.text.format.DateFormat.format(
                        "d MMM yyyy, HH:mm", file.lastModified()));
            }
            result.note = "Binary file";
            result.info = info.toString().trim();
            result.text = hexPreview(data, 512);
            return result;
        } catch (Throwable e) {
            result.note = "This file could not be opened";
            result.text = "Android could not read it. It may be damaged or held open "
                    + "by another app.";
            return result;
        }
    }

    private String typeLabel(String ext) {
        if (mime.length() > 0) {
            return mime;
        }
        return ext.length() == 0 ? "unknown" : ext.toUpperCase(Locale.US);
    }

    private Result buildPdf() throws Exception {
        Result result = new Result();
        ParcelFileDescriptor descriptor = openDescriptor();
        PdfRenderer renderer = new PdfRenderer(descriptor);
        List<Bitmap> pages = new ArrayList<Bitmap>();
        int total = renderer.getPageCount();
        int show = Math.min(total, 50);
        int width = Math.max(720,
                getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32));
        try {
            for (int i = 0; i < show; i++) {
                PdfRenderer.Page page = renderer.openPage(i);
                int height = Math.max(1,
                        (int) ((long) width * page.getHeight() / Math.max(1, page.getWidth())));
                Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.WHITE);
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                page.close();
                pages.add(bitmap);
            }
        } finally {
            try {
                renderer.close();
            } catch (Throwable ignored) {
            }
        }
        result.note = total + (total == 1 ? " page" : " pages")
                + (total > show ? "  \u00b7  first " + show + " shown" : "");
        result.pages = pages;
        try {
            result.pdfMarks = PdfMark.read(readAll(openStream()));
        } catch (Throwable ignored) {
            result.pdfMarks = null;
        }
        return result;
    }

    /** Reads a whole stream or file (used for headless checks and PDF mark rewriting). */
    private static byte[] readAll(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static byte[] readAll(File source) throws Exception {
        return readAll(new FileInputStream(source));
    }

    private Result buildOffice(String ext) throws Exception {
        File local = localFile(ext);
        try {
            Office.Doc doc = Office.read(local, ext);
            Result result = new Result();
            result.text = doc.text;
            result.note = doc.note;
            result.editable = doc.editable;
            result.officeExt = ext;
            result.officeOriginal = doc.text;
            result.fileMarks = doc.marks;
            return result;
        } finally {
            deleteIfTemp(local);
        }
    }

    /** Lists the entries of a zip, rar or 7z archive so they can be opened or extracted. */
    private Result buildArchive(String ext) throws Exception {
        Result result = new Result();
        File local = localFile(ext);
        try {
            List<Archives.Item> found = Archives.list(local, ext,
                    archivePassword.length() > 0 ? archivePassword : null);
            List<ArchiveItem> items = new ArrayList<ArchiveItem>();
            for (Archives.Item source : found) {
                ArchiveItem item = new ArchiveItem();
                item.entry = source.name;
                item.size = source.size;
                item.dir = source.dir;
                items.add(item);
            }
            result.note = (ext.equals("apk") ? "APK archive" : ext.toUpperCase(Locale.US)
                    + " archive") + "  \u00b7  "
                    + items.size() + (items.size() == 1 ? " entry" : " entries");
            result.archive = items;
            archiveExt = ext;
            if (items.isEmpty()) {
                result.note = "This archive is empty";
            }
            return result;
        } finally {
            deleteIfTemp(local);
        }
    }

    /** A real file path for the archive or document; content URIs are copied to the cache. */
    private File localFile(String ext) throws Exception {
        if (file != null && file.exists() && file.canRead()) {
            return file;
        }
        File dir = new File(getCacheDir(), "zipopen");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new java.io.IOException("No cache folder");
        }
        File temp = new File(dir, "work-" + System.nanoTime() + "." + ext);
        InputStream in = openStream();
        FileOutputStream out = new FileOutputStream(temp);
        try {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
            out.close();
        }
        return temp;
    }

    private void deleteIfTemp(File local) {
        if (local != null && local != file
                && local.getAbsolutePath().startsWith(new File(getCacheDir(), "zipopen")
                .getAbsolutePath())) {
            local.delete();
        }
    }

    /** Replaces the original file with the edited one. */
    private void replaceOriginal(File edited) throws Exception {
        if ("content".equals(uri.getScheme())) {
            OutputStream out = getContentResolver().openOutputStream(uri, "wt");
            if (out == null) {
                out = getContentResolver().openOutputStream(uri);
            }
            if (out == null) {
                throw new java.io.IOException("read-only");
            }
            copyStream(edited, out);
        } else {
            File target = file != null ? file : new File(uri.getPath());
            FileOutputStream out = new FileOutputStream(target);
            copyStream(edited, out);
        }
    }

    private byte[] readHead() throws Exception {
        InputStream in = openStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        try {
            int read;
            while (out.size() < READ_LIMIT
                    && (read = in.read(buffer, 0, Math.min(buffer.length,
                    READ_LIMIT - out.size()))) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
        return out.toByteArray();
    }

    private InputStream openStream() throws Exception {
        if ("content".equals(uri.getScheme())) {
            InputStream in = getContentResolver().openInputStream(uri);
            if (in != null) {
                return in;
            }
        }
        File target = file != null ? file : new File(uri.getPath());
        return new FileInputStream(target);
    }

    private ParcelFileDescriptor openDescriptor() throws Exception {
        if ("content".equals(uri.getScheme())) {
            ParcelFileDescriptor descriptor = getContentResolver()
                    .openFileDescriptor(uri, "r");
            if (descriptor != null) {
                return descriptor;
            }
        }
        File target = file != null ? file : new File(uri.getPath());
        return ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private static boolean looksText(byte[] data) {
        int scan = Math.min(data.length, 4096);
        int bad = 0;
        for (int i = 0; i < scan; i++) {
            int b = data[i] & 0xff;
            if (b == 0) {
                return false;
            }
            if (b < 9 || (b > 13 && b < 32)) {
                bad++;
            }
        }
        return scan == 0 || bad * 10 < scan;
    }

    private static String hexPreview(byte[] data, int count) {
        StringBuilder out = new StringBuilder();
        int limit = Math.min(data.length, count);
        for (int at = 0; at < limit; at += 16) {
            out.append(String.format(Locale.US, "%06X  ", at));
            StringBuilder ascii = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                if (at + i < limit) {
                    int b = data[at + i] & 0xff;
                    out.append(String.format(Locale.US, "%02X ", b));
                    ascii.append(b >= 32 && b < 127 ? (char) b : '.');
                } else {
                    out.append("   ");
                }
            }
            out.append(' ').append(ascii).append('\n');
        }
        if (data.length > limit) {
            out.append("\n\u2026 ").append(data.length - limit).append(" more bytes in this view");
        }
        return out.toString();
    }

    // ------------------------------------------------------------ history

    private Snap snapNow() {
        Snap snap = new Snap();
        if (pdfDoc) {
            snap.rects = copyRects(pageRects);
        } else {
            snap.text = editor == null ? savedText : editor.getText().toString();
            snap.lines = new TreeSet<Integer>(marked);
        }
        return snap;
    }

    private static boolean sameSnap(Snap a, Snap b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.rects != null || b.rects != null) {
            return sameRects(a.rects, b.rects);
        }
        return a.text != null && a.text.equals(b.text)
                && (a.lines == null ? b.lines == null : a.lines.equals(b.lines));
    }

    private void pushHistory(Snap snap) {
        while (history.size() > histAt + 1) {
            history.remove(history.size() - 1);
        }
        history.add(snap);
        if (history.size() > MAX_HISTORY) {
            history.remove(0);
        }
        histAt = history.size() - 1;
        updateTools();
    }

    private void commitSnap() {
        if (histAt >= 0 && sameSnap(history.get(histAt), snapNow())) {
            updateTools();
            return;
        }
        pushHistory(snapNow());
    }

    private void flushPush() {
        if (pendingPush != null) {
            handler.removeCallbacks(pendingPush);
            pendingPush = null;
            commitSnap();
        }
    }

    private void queuePush() {
        if (pendingPush != null) {
            handler.removeCallbacks(pendingPush);
        }
        pendingPush = new Runnable() {
            @Override
            public void run() {
                pendingPush = null;
                commitSnap();
            }
        };
        handler.postDelayed(pendingPush, PUSH_DELAY);
    }

    private void undo() {
        flushPush();
        if (histAt <= 0) {
            return;
        }
        histAt--;
        applySnap(history.get(histAt));
    }

    private void redo() {
        flushPush();
        if (histAt < 0 || histAt >= history.size() - 1) {
            return;
        }
        histAt++;
        applySnap(history.get(histAt));
    }

    private void applySnap(Snap snap) {
        applyingSnap = true;
        if (pdfDoc) {
            copyRectsInto(snap.rects, pageRects);
            for (PdfPageView page : pageViews) {
                page.invalidate();
            }
        } else if (editor != null) {
            int keep = editor.getSelectionStart();
            if (keep < 0) {
                keep = 0;
            }
            keep = Math.min(keep, snap.text.length());
            editor.setText(snap.text);
            editor.setSelection(keep);
            marked.clear();
            if (snap.lines != null) {
                marked.addAll(snap.lines);
            }
            paintMarks(editor.getText());
        }
        applyingSnap = false;
        if (tableBox != null && tableBox.getVisibility() == View.VISIBLE) {
            buildTableView();
        }
        markDirty();
    }

    // ------------------------------------------------------------ persistence

    private boolean isDirty() {
        if (pdfDoc) {
            return !sameRects(pageRects, savedRects);
        }
        if (!textDoc) {
            return false;
        }
        String text = editor == null ? savedText : editor.getText().toString();
        return !text.equals(savedText) || !marked.equals(savedMarks);
    }

    private void markDirty() {
        refreshState();
        updateTools();
        if (pendingSave != null) {
            handler.removeCallbacks(pendingSave);
            pendingSave = null;
        }
        if (autoSave && (textDoc || pdfDoc) && isDirty()) {
            pendingSave = new Runnable() {
                @Override
                public void run() {
                    pendingSave = null;
                    if (isDirty()) {
                        persist(false);
                    }
                }
            };
            handler.postDelayed(pendingSave, SAVE_DELAY);
        }
    }

    private static String clock() {
        return android.text.format.DateFormat.format("HH:mm", System.currentTimeMillis())
                .toString();
    }

    private void refreshState() {
        if (stateLabel == null) {
            return;
        }
        if (isDirty()) {
            stateLabel.setText("Unsaved changes");
        } else {
            stateLabel.setText(savedNote);
        }
    }

    private void updateTools() {
        if (undoBtn == null) {
            return;
        }
        setToolEnabled(undoBtn, histAt > 0);
        setToolEnabled(redoBtn, histAt >= 0 && histAt < history.size() - 1);
        boolean active = pdfDoc && markMode;
        markBtn.setBackground(active ? Ui.solid(this, Ui.ACCENT, 10f) : null);
        markBtn.setTextColor(active ? Ui.ON_ACCENT : Ui.TEXT);
        autoBtn.setText(autoSave ? "Auto-save on" : "Auto-save off");
        autoBtn.setTextColor(autoSave ? Ui.ACCENT : Ui.TEXT_DIM);
    }

    private void setToolEnabled(TextView view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.35f);
    }

    private void showTools() {
        if (toolbarWrap != null) {
            toolbarWrap.setVisibility(View.VISIBLE);
        }
    }

    /** Writes the document and its marks now. Marks always live in the app's state. */
    private void persist(final boolean manual) {
        if (pendingSave != null) {
            handler.removeCallbacks(pendingSave);
            pendingSave = null;
        }
        if (!textDoc && !pdfDoc) {
            return;
        }
        if (pdfDoc) {
            // Save rewrites the PDF with real /Highlight annotations. Only when the file
            // structure cannot be rewritten safely do the marks stay in app state.
            final ArrayList<ArrayList<float[]>> rectsNow = copyRects(pageRects);
            savedRects = copyRects(pageRects);
            savedNote = "Saved " + clock();
            refreshState();
            updateTools();
            if (stateLabel != null) {
                stateLabel.setText("Saving\u2026");
            }
            Bg.thread(new Runnable() {
                @Override
                public void run() {
                    boolean inFile = false;
                    try {
                        File local = localFile("pdf");
                        try {
                            byte[] written = PdfMark.write(readAll(local), rectsNow);
                            if (written != null) {
                                File temp = new File(getCacheDir(),
                                        "marked-" + System.nanoTime() + ".pdf");
                                try {
                                    FileOutputStream out = new FileOutputStream(temp);
                                    out.write(written);
                                    out.close();
                                    replaceOriginal(temp);
                                    inFile = true;
                                } finally {
                                    temp.delete();
                                }
                            }
                        } finally {
                            deleteIfTemp(local);
                        }
                    } catch (Throwable ignored) {
                        inFile = false;
                    }
                    final boolean wroteFile = inFile;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            if (wroteFile) {
                                DocState.setPdfMarks(FileViewerActivity.this, docKey,
                                        new ArrayList<ArrayList<float[]>>());
                                savedNote = "Saved " + clock();
                                refreshState();
                                if (manual) {
                                    Toast.makeText(FileViewerActivity.this,
                                            "Highlights saved inside the PDF",
                                            Toast.LENGTH_SHORT).show();
                                }
                            } else {
                                DocState.setPdfMarks(FileViewerActivity.this, docKey, rectsNow);
                                savedNote = "Saved in app only " + clock();
                                refreshState();
                                Toast.makeText(FileViewerActivity.this,
                                        "This PDF cannot be written directly (password or "
                                                + "unusual layout); highlights are kept in the app",
                                        Toast.LENGTH_LONG).show();
                            }
                        }
                    });
                }
            }, "em-pdf-save").start();
            return;
        }
        final String text = editor == null ? savedText : editor.getText().toString();
        final TreeSet<Integer> marksNow = new TreeSet<Integer>(marked);
        final boolean textChanged = !text.equals(savedText);
        final String officeCheck = officeExt;
        boolean marksChanged = !marksNow.equals(savedMarks);
        if (officeCheck.length() > 0) {
            // Office marks go straight into the file as native highlights.
        } else {
            DocState.setTextMarks(this, docKey, marksNow);
        }
        if (!textChanged && !(officeCheck.length() > 0 && marksChanged)) {
            savedMarks = marksNow;
            savedNote = "Saved " + clock();
            refreshState();
            updateTools();
            if (manual) {
                Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (stateLabel != null) {
            stateLabel.setText("Saving\u2026");
        }
        final String office = officeExt;
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String failure = null;
                try {
                    if (office.length() > 0) {
                        File local = localFile(office);
                        try {
                            File edited = Office.save(local, office, text, marksNow);
                            try {
                                replaceOriginal(edited);
                                ok = true;
                            } finally {
                                edited.delete();
                            }
                        } finally {
                            deleteIfTemp(local);
                        }
                    } else {
                        byte[] bytes = text.getBytes("UTF-8");
                        OutputStream out;
                        if ("content".equals(uri.getScheme())) {
                            out = getContentResolver().openOutputStream(uri, "wt");
                            if (out == null) {
                                out = getContentResolver().openOutputStream(uri);
                            }
                        } else {
                            File target = file != null ? file : new File(uri.getPath());
                            out = new FileOutputStream(target);
                        }
                        if (out != null) {
                            out.write(bytes);
                            out.close();
                            ok = true;
                        }
                    }
                } catch (Throwable e) {
                    failure = e.getMessage();
                }
                final boolean saved = ok;
                final String error = failure;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (saved) {
                            savedText = text;
                            savedMarks = marksNow;
                            savedNote = "Saved " + clock();
                            refreshState();
                            updateTools();
                            if (manual) {
                                Toast.makeText(FileViewerActivity.this,
                                        "Saved " + FileOpen.size(text.length()),
                                        Toast.LENGTH_LONG).show();
                            }
                        } else {
                            if (stateLabel != null) {
                                stateLabel.setText("Not saved");
                            }
                            String message = error != null && error.length() > 0 ? error
                                    : "Could not save: this file is read-only here";
                            Toast.makeText(FileViewerActivity.this, message,
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }, "em-file-save").start();
    }

    // ------------------------------------------------------------ marks

    private void toggleMark() {
        if (pdfDoc) {
            markMode = !markMode;
            updateTools();
            Toast.makeText(this, markMode
                    ? "Mark mode: drag on a page to highlight"
                    : "Mark mode off", Toast.LENGTH_SHORT).show();
            return;
        }
        if (editor == null) {
            return;
        }
        flushPush();
        int a = editor.getSelectionStart();
        int b = editor.getSelectionEnd();
        if (a < 0) {
            a = 0;
        }
        if (b < 0) {
            b = 0;
        }
        if (a > b) {
            int swap = a;
            a = b;
            b = swap;
        }
        CharSequence text = editor.getText();
        int first = lineAt(text, a);
        int last = lineAt(text, b);
        boolean all = true;
        for (int line = first; line <= last; line++) {
            if (!marked.contains(line)) {
                all = false;
                break;
            }
        }
        for (int line = first; line <= last; line++) {
            if (all) {
                marked.remove(line);
            } else {
                marked.add(line);
            }
        }
        paintMarks(editor.getText());
        commitSnap();
        markDirty();
        Toast.makeText(this, all ? "Mark removed" : "Line marked", Toast.LENGTH_SHORT).show();
    }

    private void clearMarks() {
        if (pdfDoc) {
            for (ArrayList<float[]> page : pageRects) {
                page.clear();
            }
            for (PdfPageView page : pageViews) {
                page.invalidate();
            }
            commitSnap();
            markDirty();
            return;
        }
        if (editor == null) {
            return;
        }
        flushPush();
        marked.clear();
        paintMarks(editor.getText());
        commitSnap();
        markDirty();
    }

    private void addPdfMark(int page, float[] rect) {
        while (pageRects.size() <= page) {
            pageRects.add(new ArrayList<float[]>());
        }
        pageRects.get(page).add(rect);
        if (page >= 0 && page < pageViews.size()) {
            pageViews.get(page).invalidate();
        }
        commitSnap();
        markDirty();
    }

    private void editMenu() {
        List<String> entries = new ArrayList<String>();
        entries.add("Save now");
        entries.add(autoSave ? "Auto-save: on (tap to turn off)"
                : "Auto-save: off (tap to turn on)");
        entries.add("Discard unsaved changes");
        entries.add("Clear all marks on this file");
        boolean isPdf = pdfDoc || (name != null && name.toLowerCase(Locale.US).endsWith(".pdf"));
        if (isPdf) {
            entries.add("PDF tools (rotate, compress, split, merge, note, sign)");
        }
        String[] items = entries.toArray(new String[0]);
        Menus.sheet(this, "Document", items, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    persist(true);
                } else if (which == 1) {
                    autoSave = !autoSave;
                    DocState.setAutoSave(FileViewerActivity.this, autoSave);
                    refreshState();
                    updateTools();
                    if (autoSave && isDirty()) {
                        persist(false);
                    }
                } else if (which == 2) {
                    discardChanges();
                } else if (which == 3) {
                    clearMarks();
                } else if (which == 4) {
                    if (isDirty()) {
                        persist(true);
                    }
                    Intent tools = new Intent(FileViewerActivity.this, PdfToolsActivity.class);
                    tools.putExtra(PdfToolsActivity.EXTRA_URI, uri.toString());
                    tools.putExtra(PdfToolsActivity.EXTRA_NAME, name);
                    startActivity(tools);
                }
            }
        });
    }

    private void discardChanges() {
        if (!isDirty()) {
            Toast.makeText(this, "Nothing to discard", Toast.LENGTH_SHORT).show();
            return;
        }
        Menus.confirm(this, "Discard changes",
                "The text goes back to what was saved last. Marks and highlight regions "
                        + "go back to their last saved state.",
                "Discard", new Runnable() {
                    @Override
                    public void run() {
                        if (pendingPush != null) {
                            handler.removeCallbacks(pendingPush);
                            pendingPush = null;
                        }
                        if (pendingSave != null) {
                            handler.removeCallbacks(pendingSave);
                            pendingSave = null;
                        }
                        Snap base = new Snap();
                        if (pdfDoc) {
                            base.rects = copyRects(savedRects);
                        } else {
                            base.text = savedText;
                            base.lines = new TreeSet<Integer>(savedMarks);
                        }
                        history.clear();
                        histAt = -1;
                        pushHistory(base);
                        applySnap(base);
                    }
                });
    }

    // ------------------------------------------------------------ text marks

    private static int breaks(CharSequence text, int from, int to) {
        int count = 0;
        int start = Math.max(0, from);
        int end = Math.min(to, text.length());
        for (int i = start; i < end; i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }

    private static int lineAt(CharSequence text, int offset) {
        int line = 0;
        int end = Math.min(offset, text.length());
        for (int i = 0; i < end; i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    /** Paints a highlight over every marked line, keeping the text editable. */
    private void paintMarks(Editable text) {
        for (BackgroundColorSpan span : markSpans) {
            text.removeSpan(span);
        }
        markSpans.clear();
        if (marked.isEmpty()) {
            return;
        }
        int length = text.length();
        int start = 0;
        int line = 0;
        while (start <= length) {
            int end = start;
            while (end < length && text.charAt(end) != '\n') {
                end++;
            }
            if (marked.contains(line)) {
                BackgroundColorSpan span = new BackgroundColorSpan(HIGHLIGHT);
                text.setSpan(span, start, Math.min(length, end + 1),
                        Spanned.SPAN_INCLUSIVE_INCLUSIVE);
                markSpans.add(span);
            }
            if (end >= length) {
                break;
            }
            start = end + 1;
            line++;
        }
    }

    // ------------------------------------------------------------ position

    private void savePositionNow() {
        if (scroll == null || content == null) {
            return;
        }
        int max = content.getHeight() - scroll.getHeight();
        if (max <= 0) {
            return;
        }
        DocState.setPosition(this, docKey, (float) scroll.getScrollY() / max);
    }

    /** Scrolls back to where the reader stopped last time, once the layout is known. */
    private void restorePosition() {
        final float fraction = DocState.position(this, docKey);
        if (fraction <= 0.001f) {
            positionRestored = true;
            return;
        }
        scroll.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        int max = content.getHeight() - scroll.getHeight();
                        if (max <= 0) {
                            return;
                        }
                        scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        positionRestored = true;
                        scroll.scrollTo(0, Math.round(max * fraction));
                        Toast.makeText(FileViewerActivity.this,
                                "Continued where you left off", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    // ------------------------------------------------------------ rect helpers

    private static ArrayList<ArrayList<float[]>> copyRects(ArrayList<ArrayList<float[]>> source) {
        ArrayList<ArrayList<float[]>> out = new ArrayList<ArrayList<float[]>>();
        if (source != null) {
            for (ArrayList<float[]> page : source) {
                ArrayList<float[]> copy = new ArrayList<float[]>();
                if (page != null) {
                    for (float[] rect : page) {
                        if (rect != null && rect.length >= 4) {
                            copy.add(new float[]{rect[0], rect[1], rect[2], rect[3]});
                        }
                    }
                }
                out.add(copy);
            }
        }
        return out;
    }

    private static void copyRectsInto(ArrayList<ArrayList<float[]>> source,
                                      ArrayList<ArrayList<float[]>> target) {
        target.clear();
        if (source != null) {
            target.addAll(copyRects(source));
        }
    }

    private static boolean sameRects(ArrayList<ArrayList<float[]>> a,
                                     ArrayList<ArrayList<float[]>> b) {
        int sizeA = a == null ? 0 : a.size();
        int sizeB = b == null ? 0 : b.size();
        int count = Math.max(sizeA, sizeB);
        for (int page = 0; page < count; page++) {
            List<float[]> left = page < sizeA && a.get(page) != null
                    ? a.get(page) : new ArrayList<float[]>();
            List<float[]> right = page < sizeB && b.get(page) != null
                    ? b.get(page) : new ArrayList<float[]>();
            if (left.size() != right.size()) {
                return false;
            }
            for (int i = 0; i < left.size(); i++) {
                float[] l = left.get(i);
                float[] r = right.get(i);
                for (int k = 0; k < 4; k++) {
                    if (Math.abs(l[k] - r[k]) > 0.0005f) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    // --------------------------------------------------------------- archive

    private String archiveBase() {
        String base = name;
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        base = base.replace('/', '_').replace('\\', '_').replace(':', '_')
                .replace('*', '_').replace('?', '_').replace('"', '_').replace('<', '_')
                .replace('>', '_').replace('|', '_').trim();
        return base.length() == 0 ? "extracted" : base;
    }

    private void extractAll() {
        if (extracting || current == null || current.archive == null) {
            return;
        }
        extracting = true;
        final String base = archiveBase();
        final String ext = archiveExt.length() > 0 ? archiveExt : MediaFile.extension(name);
        Toast.makeText(this, "Extracting to Download/" + base, Toast.LENGTH_SHORT).show();
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                int files = 0;
                String failure = null;
                boolean locked = false;
                File local = null;
                try {
                    local = localFile(ext);
                    final String folder = base;
                    final int[] count = {0};
                    Archives.extractAll(local, ext,
                            archivePassword.length() > 0 ? archivePassword : null,
                            new Archives.Sink() {
                        @Override
                        public OutputStream open(String name) throws Exception {
                            count[0]++;
                            return openExtracted(folder, safeEntry(name));
                        }
                    });
                    files = count[0];
                } catch (Throwable e) {
                    if (Archives.needsPassword(e)) {
                        locked = true;
                    } else {
                        failure = Archives.friendlyError(e);
                    }
                } finally {
                    deleteIfTemp(local);
                }
                final int count = files;
                final String error = failure;
                final boolean needsPassword = locked;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        extracting = false;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (needsPassword) {
                            askArchivePassword(archivePassword.length() > 0);
                            return;
                        }
                        Toast.makeText(FileViewerActivity.this,
                                error != null ? error
                                        : "Extracted " + count + (count == 1 ? " file" : " files")
                                        + " to Download/" + base,
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "em-zip-extract").start();
    }

    private static String safeEntry(String name) {
        StringBuilder out = new StringBuilder();
        for (String part : (name == null ? "" : name).replace('\\', '/').split("/")) {
            if (part.length() == 0 || part.equals(".") || part.equals("..")) {
                continue;
            }
            if (out.length() > 0) {
                out.append('/');
            }
            out.append(part.replace('\0', '_'));
        }
        return out.length() == 0 ? "file" : out.toString();
    }

    /** Opens the stream for one extracted entry at Download/<archive>/<entry path>. */
    private OutputStream openExtracted(String base, String relative) throws Exception {
        int slash = relative.lastIndexOf('/');
        String folder = slash > 0 ? relative.substring(0, slash) : "";
        final String fileName = slash >= 0 ? relative.substring(slash + 1) : relative;
        String mimeType = typeFor(fileName);
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/" + base
                            + (folder.length() > 0 ? "/" + folder : ""));
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            final Uri target = getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (target == null) {
                throw new java.io.IOException("Could not create " + fileName + " in Downloads");
            }
            final OutputStream raw = getContentResolver().openOutputStream(target);
            if (raw == null) {
                throw new java.io.IOException("Could not write " + fileName + " to Downloads");
            }
            return new java.io.FilterOutputStream(raw) {
                @Override
                public void close() throws java.io.IOException {
                    try {
                        super.close();
                    } finally {
                        ContentValues done = new ContentValues();
                        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                        getContentResolver().update(target, done, null, null);
                    }
                }
            };
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), base + (folder.length() > 0 ? "/" + folder : ""));
        if (!dir.exists() && !dir.mkdirs()) {
            throw new java.io.IOException("Could not create the folder in Downloads");
        }
        final File target = new File(dir, fileName);
        return new FileOutputStream(target) {
            @Override
            public void close() throws java.io.IOException {
                try {
                    super.close();
                } finally {
                    android.media.MediaScannerConnection.scanFile(FileViewerActivity.this,
                            new String[]{target.getAbsolutePath()}, null, null);
                }
            }
        };
    }

    private static String typeFor(String fileName) {
        String mimeType = MediaFile.mime(fileName);
        if (mimeType != null && !mimeType.equals("application/octet-stream")) {
            return mimeType;
        }
        String ext = MediaFile.extension(fileName);
        String mapped = android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(ext);
        return mapped == null ? "application/octet-stream" : mapped;
    }

    private static void copyStream(File source, OutputStream out) throws Exception {
        FileInputStream in = new FileInputStream(source);
        try {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
            try {
                out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    /** Pulls one archive entry into the cache and opens it in the matching in-app viewer. */
    private void openEntry(final ArchiveItem item) {
        if (item.dir || item.entry.endsWith("/")) {
            return;
        }
        Toast.makeText(this, "Opening " + item.entry, Toast.LENGTH_SHORT).show();
        final String ext = archiveExt.length() > 0 ? archiveExt : MediaFile.extension(name);
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                File extracted = null;
                File local = null;
                boolean locked = false;
                try {
                    String relative = safeEntry(item.entry);
                    File root = new File(getCacheDir(), "zipopen/" + System.nanoTime());
                    extracted = new File(root, relative);
                    File parent = extracted.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    local = localFile(ext);
                    boolean found = Archives.extractOne(local, ext, item.entry, extracted,
                            archivePassword.length() > 0 ? archivePassword : null);
                    if (!found || extracted.length() == 0) {
                        extracted.delete();
                        throw new java.io.IOException("empty");
                    }
                } catch (Throwable e) {
                    extracted = null;
                    locked = Archives.needsPassword(e);
                } finally {
                    deleteIfTemp(local);
                }
                final File target = extracted;
                final boolean needsPassword = locked;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (target == null) {
                            if (needsPassword) {
                                askArchivePassword(archivePassword.length() > 0);
                            } else {
                                Toast.makeText(FileViewerActivity.this,
                                        "This entry could not be opened", Toast.LENGTH_SHORT).show();
                            }
                            return;
                        }
                        String entryName = item.entry;
                        int slash = entryName.lastIndexOf('/');
                        if (slash >= 0) {
                            entryName = entryName.substring(slash + 1);
                        }
                        FileOpen.open(FileViewerActivity.this, Uri.fromFile(target),
                                typeFor(entryName), entryName, target);
                    }
                });
            }
        }, "em-zip-open").start();
    }

    // ------------------------------------------------------------------ draw

    private void show(Result result) {
        content.removeAllViews();
        editor = null;
        tableToggle = null;
        tableBox = null;
        tableUpdating = false;
        textDoc = false;
        pdfDoc = false;
        markMode = false;
        pageViews.clear();
        pageRects.clear();
        history.clear();
        histAt = -1;
        if (result.note != null && result.note.length() > 0) {
            TextView note = Ui.label(this, result.note, 11f, Ui.HINT, false);
            note.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
            content.addView(note);
        }
        if (result.info != null && result.info.length() > 0) {
            TextView info = Ui.label(this, result.info, 12f, Ui.TEXT_DIM, false);
            info.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
            info.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 10);
            content.addView(info, lp);
        }
        if (result.pages != null) {
            showPdf(result);
        } else if (result.archive != null) {
            showArchive(result);
        } else if (result.text != null && result.editable) {
            showEditor(result);
        } else if (result.text != null) {
            TextView body = new TextView(this);
            body.setText(result.text);
            body.setTextSize(12f);
            body.setTypeface(Typeface.MONOSPACE);
            body.setTextColor(Ui.TEXT);
            body.setTextIsSelectable(true);
            body.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
            body.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            body.setLineSpacing(Ui.dp(this, 3), 1f);
            content.addView(body, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (result.needsPassword) {
                TextView unlock = Ui.label(this, R.string.lbl_enter_archive_password, 13f,
                        Ui.ON_ACCENT, true);
                unlock.setGravity(Gravity.CENTER);
                unlock.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
                unlock.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
                unlock.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askArchivePassword(false);
                    }
                });
                LinearLayout.LayoutParams unlockLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                unlockLp.topMargin = Ui.dp(this, 10);
                content.addView(unlock, unlockLp);
            }
        }
        restorePosition();
    }

    /** Asks for the archive password, then opens or extracts again with it. */
    private void askArchivePassword(final boolean wrong) {
        final EditText field = new EditText(this);
        field.setHint("Password");
        field.setHintTextColor(Ui.HINT);
        field.setTextColor(Ui.TEXT);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setTextSize(13f);
        if (archivePassword.length() > 0) {
            field.setText(archivePassword);
        }
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        wrap.addView(field);
        Pop.of(this)
                .heading("Archive password")
                .body(wrong
                        ? "That password did not open the archive. Try again."
                        : "This archive is locked. Enter its password to open it here.")
                .extra(wrap)
                .action("Open", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        archivePassword = field.getText().toString();
                        if (archivePassword.length() == 0) {
                            return;
                        }
                        load();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private void showPdf(Result result) {
        pdfDoc = true;
        // Marks written inside the PDF come first; older app-only marks are added on top.
        ArrayList<ArrayList<float[]>> stored = DocState.pdfMarks(this, docKey);
        ArrayList<ArrayList<float[]>> nativeMarks = result.pdfMarks;
        if (nativeMarks == null) {
            nativeMarks = new ArrayList<ArrayList<float[]>>();
        }
        while (stored.size() < Math.max(result.pages.size(), nativeMarks.size())) {
            stored.add(new ArrayList<float[]>());
        }
        while (nativeMarks.size() < stored.size()) {
            nativeMarks.add(new ArrayList<float[]>());
        }
        for (int page = 0; page < stored.size(); page++) {
            stored.get(page).addAll(0, nativeMarks.get(page));
        }
        copyRectsInto(stored, pageRects);
        savedRects = copyRects(pageRects);
        for (int i = 0; i < result.pages.size(); i++) {
            PdfPageView page = new PdfPageView(this, i);
            page.setAdjustViewBounds(true);
            page.setImageBitmap(result.pages.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 12);
            content.addView(page, lp);
            pageViews.add(page);
        }
        savedNote = "Saved " + clock();
        showTools();
        pushHistory(snapNow());
        refreshState();
        updateTools();
        Toast.makeText(this, "PDF: tap Mark, then drag on a page. Save writes the "
                + "highlights into the PDF file.", Toast.LENGTH_LONG).show();
    }

    private void showEditor(Result result) {
        textDoc = true;
        officeExt = result.officeExt == null ? "" : result.officeExt;
        savedText = result.officeExt != null ? result.officeOriginal : result.text;
        marked.clear();
        marked.addAll(DocState.textMarks(this, docKey));
        // Marks stored inside a Word/PowerPoint/Excel file are read back from the file.
        if (officeExt.length() > 0 && result.fileMarks != null) {
            marked.addAll(result.fileMarks);
        }
        savedMarks = new TreeSet<Integer>(marked);

        final EditText field = new EditText(this);
        field.setText(savedText);
        field.setTextSize(12f);
        field.setTypeface(Typeface.MONOSPACE);
        field.setTextColor(Ui.TEXT);
        field.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        field.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        field.setLineSpacing(Ui.dp(this, 3), 1f);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHorizontallyScrolling(false);
        field.setMinLines(8);
        editor = field;
        paintMarks(field.getText());

        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                if (applyingSnap) {
                    return;
                }
                editLine = lineAt(s, start);
                removedBreaks = breaks(s, start, start + count);
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (applyingSnap) {
                    return;
                }
                int added = breaks(s, start, start + count);
                int delta = added - removedBreaks;
                removedBreaks = 0;
                if (delta != 0 && !marked.isEmpty()) {
                    TreeSet<Integer> next = new TreeSet<Integer>();
                    for (Integer line : marked) {
                        int moved = line > editLine ? line + delta : line;
                        if (moved >= 0) {
                            next.add(moved);
                        }
                    }
                    marked.clear();
                    marked.addAll(next);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (applyingSnap) {
                    return;
                }
                paintMarks(s);
                queuePush();
                markDirty();
            }
        });

        if (CsvTable.isTable(name)) {
            addTableToggle();
        }
        content.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hint = Ui.label(this, R.string.lbl_fv_select_hint, 11f, Ui.TEXT_DIM, false);
        hint.setPadding(0, Ui.dp(this, 10), 0, 0);
        content.addView(hint);

        savedNote = "Saved " + clock();
        showTools();
        pushHistory(snapNow());
        refreshState();
        updateTools();
    }

    /** Adds the Show as table button above a CSV or TSV editor. */
    private void addTableToggle() {
        tableToggle = Ui.label(this, R.string.lbl_show_as_table, 12f, Ui.ON_ACCENT, true);
        tableToggle.setGravity(Gravity.CENTER);
        tableToggle.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
        tableToggle.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        tableToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleTable();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 8);
        content.addView(tableToggle, lp);
    }

    /** Switches between the table grid and the plain text editor. */
    private void toggleTable() {
        boolean showTable = tableBox == null || tableBox.getVisibility() != View.VISIBLE;
        if (showTable) {
            buildTableView();
            if (tableBox == null) {
                return;
            }
        }
        if (editor != null) {
            editor.setVisibility(showTable ? View.GONE : View.VISIBLE);
        }
        if (tableBox != null) {
            tableBox.setVisibility(showTable ? View.VISIBLE : View.GONE);
        }
        if (tableToggle != null) {
            tableToggle.setText(showTable ? R.string.lbl_show_as_text : R.string.lbl_show_as_table);
        }
    }

    /** Builds the table grid from the editor text; cell edits write back into the editor. */
    private void buildTableView() {
        if (editor == null) {
            return;
        }
        final char delimiter = CsvTable.delimiter(name);
        final List<List<String>> rows = CsvTable.parse(editor.getText().toString(), delimiter);
        if (tableBox != null && tableBox.getParent() instanceof ViewGroup) {
            ((ViewGroup) tableBox.getParent()).removeView(tableBox);
        }
        tableBox = new LinearLayout(this);
        tableBox.setOrientation(LinearLayout.VERTICAL);
        tableBox.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 14f));
        tableBox.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        int shownRows = Math.min(rows.size(), CsvTable.MAX_ROWS_SHOWN);
        int shownCols = 0;
        for (int r = 0; r < shownRows; r++) {
            List<String> row = rows.get(r);
            shownCols = Math.max(shownCols, Math.min(row == null ? 0 : row.size(),
                    CsvTable.MAX_COLS_SHOWN));
        }
        if (shownRows > 0 && shownCols > 0) {
            HorizontalScrollView across = new HorizontalScrollView(this);
            across.setHorizontalScrollBarEnabled(true);
            LinearLayout grid = new LinearLayout(this);
            grid.setOrientation(LinearLayout.VERTICAL);
            for (int r = 0; r < shownRows; r++) {
                final int rowAt = r;
                while (rows.get(rowAt).size() < shownCols) {
                    rows.get(rowAt).add("");
                }
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                for (int c = 0; c < shownCols; c++) {
                    final int colAt = c;
                    EditText cell = new EditText(this);
                    cell.setText(rows.get(rowAt).get(colAt));
                    cell.setTextSize(12f);
                    cell.setTypeface(Typeface.MONOSPACE);
                    cell.setTextColor(Ui.TEXT);
                    cell.setSingleLine(true);
                    cell.setBackground(Ui.rounded(this, Ui.BG, Ui.STROKE, 6f));
                    cell.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
                    cell.setInputType(InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    cell.addTextChangedListener(new TextWatcher() {
                        @Override
                        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                        }

                        @Override
                        public void onTextChanged(CharSequence s, int start, int before, int count) {
                        }

                        @Override
                        public void afterTextChanged(Editable s) {
                            if (tableUpdating) {
                                return;
                            }
                            rows.get(rowAt).set(colAt, s.toString());
                            tableUpdating = true;
                            editor.setText(CsvTable.join(rows, delimiter));
                            tableUpdating = false;
                        }
                    });
                    line.addView(cell, new LinearLayout.LayoutParams(Ui.dp(this, 120),
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                grid.addView(line, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            across.addView(grid, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            tableBox.addView(across, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            tableBox.addView(Ui.label(this, R.string.lbl_table_empty, 12f, Ui.TEXT_DIM, false));
        }
        if (rows.size() > shownRows || shownCols >= CsvTable.MAX_COLS_SHOWN) {
            TextView cut = Ui.label(this, getString(R.string.lbl_table_cut,
                    CsvTable.MAX_ROWS_SHOWN, CsvTable.MAX_COLS_SHOWN), 11f, Ui.TEXT_DIM, false);
            cut.setPadding(0, Ui.dp(this, 8), 0, 0);
            tableBox.addView(cut);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 10);
        int at = content.indexOfChild(editor) + 1;
        content.addView(tableBox, Math.max(0, at), lp);
    }

    private void showArchive(final Result result) {
        TextView extract = Ui.label(this,
                getString(R.string.lbl_extract_all_to, "Download/" + archiveBase()),
                13f, Ui.ON_ACCENT, true);
        extract.setGravity(Gravity.CENTER);
        extract.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
        extract.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        extract.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                extractAll();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 6);
        content.addView(extract, lp);
        TextView hint = Ui.label(this, R.string.lbl_fv_zip_hint, 11f, Ui.TEXT_DIM, false);
        hint.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        content.addView(hint);

        int shown = Math.min(result.archive.size(), 500);
        for (int i = 0; i < shown; i++) {
            final ArchiveItem item = result.archive.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                    Ui.dp(this, 12), Ui.dp(this, 10));
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = Ui.dp(this, 7);
            TextView entry = Ui.label(this, (item.dir ? "[folder]  " : "") + item.entry,
                    12f, item.dir ? Ui.TEXT_DIM : Ui.TEXT, false);
            entry.setSingleLine(true);
            entry.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            row.addView(entry, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (item.size >= 0 && !item.dir) {
                TextView size = Ui.label(this, FileOpen.size(item.size), 11f,
                        Ui.TEXT_DIM, false);
                size.setPadding(Ui.dp(this, 8), 0, 0, 0);
                row.addView(size);
            }
            if (!item.dir) {
                row.setClickable(true);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openEntry(item);
                    }
                });
            }
            content.addView(row, rowLp);
        }
        if (result.archive.size() > shown) {
            content.addView(Ui.label(this,
                    getString(R.string.lbl_and_more_entries, result.archive.size() - shown),
                    11f, Ui.TEXT_DIM, false));
        }
    }

    // ------------------------------------------------------------------ pdf page

    /**
     * One rendered PDF page. In mark mode a drag draws a highlighted rectangle, saved as
     * a fraction of the page, so the mark stays on the same words at any screen size.
     */
    private final class PdfPageView extends ImageView {

        final int index;
        float[] drag;

        PdfPageView(Context context, int page) {
            super(context);
            index = page;
            setScaleType(ScaleType.FIT_CENTER);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            RectF box = imageBox();
            if (box == null) {
                return;
            }
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(HIGHLIGHT);
            float radius = Ui.dp(FileViewerActivity.this, 2);
            if (index < pageRects.size()) {
                for (float[] rect : pageRects.get(index)) {
                    canvas.drawRoundRect(new RectF(
                            box.left + rect[0] * box.width(),
                            box.top + rect[1] * box.height(),
                            box.left + (rect[0] + rect[2]) * box.width(),
                            box.top + (rect[1] + rect[3]) * box.height()),
                            radius, radius, fill);
                }
            }
            if (drag != null) {
                Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
                edge.setStyle(Paint.Style.STROKE);
                edge.setStrokeWidth(Ui.dp(FileViewerActivity.this, 2));
                edge.setColor(HIGHLIGHT_EDGE);
                canvas.drawRect(clampedDrag(box), edge);
            }
        }

        private RectF imageBox() {
            Drawable drawable = getDrawable();
            if (drawable == null || getWidth() == 0 || getHeight() == 0) {
                return null;
            }
            int dw = drawable.getIntrinsicWidth();
            int dh = drawable.getIntrinsicHeight();
            if (dw <= 0 || dh <= 0) {
                return null;
            }
            float scale = Math.min((float) getWidth() / dw, (float) getHeight() / dh);
            float w = dw * scale;
            float h = dh * scale;
            float left = (getWidth() - w) / 2f;
            float top = (getHeight() - h) / 2f;
            return new RectF(left, top, left + w, top + h);
        }

        private RectF clampedDrag(RectF box) {
            float left = Math.max(box.left, Math.min(box.right, Math.min(drag[0], drag[2])));
            float right = Math.max(box.left, Math.min(box.right, Math.max(drag[0], drag[2])));
            float top = Math.max(box.top, Math.min(box.bottom, Math.min(drag[1], drag[3])));
            float bottom = Math.max(box.top, Math.min(box.bottom, Math.max(drag[1], drag[3])));
            return new RectF(left, top, right, bottom);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!markMode) {
                return super.onTouchEvent(event);
            }
            RectF box = imageBox();
            if (box == null) {
                return true;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // Keep the scroll view from stealing a mark drag when the finger moves
                    // a little up or down while drawing the highlight.
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    drag = new float[]{event.getX(), event.getY(), event.getX(), event.getY()};
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (drag != null) {
                        drag[2] = event.getX();
                        drag[3] = event.getY();
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    if (drag != null) {
                        RectF box2 = imageBox();
                        float[] rect = box2 == null ? null : normalized(box2);
                        drag = null;
                        if (rect != null) {
                            addPdfMark(index, rect);
                        } else {
                            Toast.makeText(FileViewerActivity.this,
                                    "Drag across the words to highlight them",
                                    Toast.LENGTH_SHORT).show();
                        }
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    drag = null;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        private float[] normalized(RectF box) {
            RectF area = clampedDrag(box);
            float nw = area.width() / box.width();
            float nh = area.height() / box.height();
            if (nw < 0.01f || nh < 0.01f) {
                return null;
            }
            return new float[]{
                    (area.left - box.left) / box.width(),
                    (area.top - box.top) / box.height(),
                    nw, nh};
        }
    }
}
