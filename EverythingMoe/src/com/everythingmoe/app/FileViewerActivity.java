package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Opens anything that is not sound, video or a picture inside the app: text in a reading
 * panel, PDFs page by page, archives and APKs as a list, and anything else with its
 * details and a hex look at the first bytes. It never hands the file to another app.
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

    private static final class Result {
        String note = "";
        String info = "";
        String text;
        List<Bitmap> pages;
    }

    private void load() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Result result = build();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        show(result);
                    }
                });
            }
        }).start();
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
            if (ext.equals("zip") || ext.equals("jar") || ext.equals("apk")) {
                try {
                    return buildZip(ext);
                } catch (Throwable ignored) {
                }
            }
            byte[] data = readHead();
            if (data.length == 0) {
                return empty(result);
            }
            if (looksText(data)) {
                String text = new String(data, 0, data.length, "UTF-8");
                if (text.length() > SHOW_LIMIT) {
                    text = text.substring(0, SHOW_LIMIT) + "\n\n\u2026 the rest is not shown";
                }
                result.note = "Text file  \u00b7  " + FileOpen.size(data.length)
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

    private Result buildZip(String ext) throws Exception {
        Result result = new Result();
        StringBuilder body = new StringBuilder();
        ZipInputStream zip = new ZipInputStream(openStream());
        int count = 0;
        try {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null && count < 3000) {
                body.append(entry.isDirectory() ? "[folder]  " : "           ")
                        .append(entry.getName());
                long len = entry.getSize();
                if (len >= 0) {
                    body.append("  \u00b7  ").append(FileOpen.size(len));
                }
                body.append('\n');
                count++;
            }
        } finally {
            try {
                zip.close();
            } catch (Throwable ignored) {
            }
        }
        result.note = (ext.equals("apk") ? "APK archive" : "Archive") + "  \u00b7  "
                + count + (count == 1 ? " entry" : " entries");
        result.text = body.length() == 0 ? "This archive is empty." : body.toString();
        return result;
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

    // ------------------------------------------------------------------ draw

    private void show(Result result) {
        content.removeAllViews();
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
}
