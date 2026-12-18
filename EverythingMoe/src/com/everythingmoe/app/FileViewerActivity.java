package com.everythingmoe.app;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Opens anything that is not sound, video or a picture inside the app: text in an editor
 * that can save, PDFs page by page, archives as a browsable and extractable list, and
 * anything else with its details and a hex look at the first bytes.
 */
public class FileViewerActivity extends Activity {

    private static final int READ_LIMIT = 1500000;
    private static final int SHOW_LIMIT = 300000;

    private Uri uri = Uri.EMPTY;
    private String name = "";
    private String mime = "";
    private File file;
    private LinearLayout content;
    private int paintedTheme;
    private EditText editor;
    private Result current;
    private boolean extracting;
    private String archiveExt = "";
    private String officeExt = "";
    private String officeOriginal = "";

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

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 4));
        TextView back = Ui.label(this, "\u2190", 22f, Ui.TEXT, false);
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

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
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
            if (length == 0) {
                return empty(result);
            }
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
                    result.note = "This archive could not be opened";
                    result.text = Archives.friendlyError(e);
                    return result;
                }
            }
            byte[] data = readHead();
            if (data.length == 0) {
                return empty(result);
            }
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

    private Result empty(Result result) {
        result.note = "Empty file  \u00b7  0 B";
        result.text = "This file is 0 bytes long. It is here in the folder, and there is "
                + "nothing inside it yet.";
        return result;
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
        return result;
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
            List<Archives.Item> found = Archives.list(local, ext);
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
            OutputStream out = getContentResolver().openOutputStream(uri, "w");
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

    // ------------------------------------------------------------------ save

    /** Writes the editor's text back to the file it came from, in place. */
    private void saveEdited(final EditText field) {
        final String text = field.getText() == null ? "" : field.getText().toString();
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
                            File edited = Office.save(local, office, text);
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
                        String message;
                        if (saved) {
                            message = "Saved " + FileOpen.size(text.length());
                        } else if (error != null && error.length() > 0) {
                            message = error;
                        } else {
                            message = "Could not save: this file is read-only here";
                        }
                        Toast.makeText(FileViewerActivity.this, message,
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "em-file-save").start();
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
                File local = null;
                try {
                    local = localFile(ext);
                    final String folder = base;
                    final int[] count = {0};
                    Archives.extractAll(local, ext, new Archives.Sink() {
                        @Override
                        public OutputStream open(String name) throws Exception {
                            count[0]++;
                            return openExtracted(folder, safeEntry(name));
                        }
                    });
                    files = count[0];
                } catch (Throwable e) {
                    failure = Archives.friendlyError(e);
                } finally {
                    deleteIfTemp(local);
                }
                final int count = files;
                final String error = failure;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        extracting = false;
                        if (isFinishing() || isDestroyed()) {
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
                try {
                    String relative = safeEntry(item.entry);
                    File root = new File(getCacheDir(), "zipopen/" + System.nanoTime());
                    extracted = new File(root, relative);
                    File parent = extracted.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    local = localFile(ext);
                    boolean found = Archives.extractOne(local, ext, item.entry, extracted);
                    if (!found || extracted.length() == 0) {
                        extracted.delete();
                        throw new java.io.IOException("empty");
                    }
                } catch (Throwable e) {
                    extracted = null;
                } finally {
                    deleteIfTemp(local);
                }
                final File target = extracted;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (target == null) {
                            Toast.makeText(FileViewerActivity.this,
                                    "This entry could not be opened", Toast.LENGTH_SHORT).show();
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
            for (int i = 0; i < result.pages.size(); i++) {
                ImageView page = new ImageView(this);
                page.setAdjustViewBounds(true);
                page.setImageBitmap(result.pages.get(i));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = Ui.dp(this, 12);
                content.addView(page, lp);
            }
            return;
        }
        if (result.archive != null) {
            showArchive(result);
            return;
        }
        if (result.text != null && result.editable) {
            showEditor(result);
            return;
        }
        if (result.text != null) {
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
        }
    }

    private void showEditor(Result result) {
        officeExt = result.officeExt == null ? "" : result.officeExt;
        final EditText field = new EditText(this);
        field.setText(result.officeExt != null ? result.officeOriginal : result.text);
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
        content.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView save = Ui.label(this, "Save changes", 13f, Ui.ON_ACCENT, true);
        save.setGravity(Gravity.CENTER);
        save.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
        save.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveEdited(field);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        content.addView(save, lp);
    }

    private void showArchive(final Result result) {
        TextView extract = Ui.label(this, "Extract all to Download/" + archiveBase(), 13f,
                Ui.ON_ACCENT, true);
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
        TextView hint = Ui.label(this, "Tap a file inside to open it here without extracting "
                + "the whole archive.", 11f, Ui.TEXT_DIM, false);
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
            content.addView(Ui.label(this, "\u2026 and " + (result.archive.size() - shown)
                    + " more entries", 11f, Ui.TEXT_DIM, false));
        }
    }
}
