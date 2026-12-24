package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Locale;

/**
 * Shows what a .torrent file holds — name, total size, trackers and every file inside —
 * and starts the in-app BitTorrent download for it. Never shows the raw bencode.
 */
public class TorrentActivity extends Activity {

    private Uri uri = Uri.EMPTY;
    private String name = "";
    private File file;
    private LinearLayout content;
    private byte[] data;
    private Torrent torrent;
    private String problem = "";
    private int paintedTheme;

    static void open(Activity activity, Uri uri, String name, File file) {
        Intent intent = new Intent(activity, TorrentActivity.class);
        intent.putExtra("uri", uri == null ? "" : uri.toString());
        intent.putExtra("name", name == null ? "" : name);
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
            String path = intent.getStringExtra("path");
            if (path != null && path.length() > 0) {
                file = new File(path);
            }
        }
        if (name.length() == 0) {
            name = "Torrent";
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
        titles.addView(Ui.label(this, R.string.lbl_torrent_file, 11f, Ui.TEXT_DIM, false));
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

    private void load() {
        content.removeAllViews();
        content.addView(Ui.label(this, R.string.lbl_reading_the_torrent, 12f, Ui.TEXT_DIM, false));
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                try {
                    data = readAll();
                    torrent = Torrent.read(data);
                } catch (Throwable e) {
                    String message = e.getMessage();
                    problem = message == null || message.length() == 0
                            ? "This torrent file could not be read" : message;
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        show();
                    }
                });
            }
        }, "em-torrent-read").start();
    }

    private byte[] readAll() throws Exception {
        InputStream in;
        if ("content".equals(uri.getScheme())) {
            in = getContentResolver().openInputStream(uri);
        } else {
            File target = file != null ? file : new File(uri.getPath());
            in = new FileInputStream(target);
        }
        if (in == null) {
            throw new java.io.IOException("Could not open the torrent file");
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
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

    private void show() {
        content.removeAllViews();
        if (torrent == null) {
            content.addView(Ui.label(this, problem, 13f, Ui.TEXT, false));
            return;
        }
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        card.addView(Ui.label(this, torrent.name, 15f, Ui.TEXT, true));
        String info = "Size  " + FileOpen.size(torrent.totalLength) + "\n"
                + "Files  " + torrent.files.size() + "\n"
                + "Pieces  " + torrent.pieceCount() + " of "
                + FileOpen.size(torrent.pieceLength) + "\n"
                + "Info hash  " + Bencode.hexText(torrent.infoHash).substring(0, 16) + "\u2026\n"
                + "Trackers  " + torrent.trackers.size()
                + (torrent.comment.length() > 0 ? "\nComment  " + torrent.comment : "");
        TextView infoView = Ui.label(this, info, 12f, Ui.TEXT_DIM, false);
        infoView.setPadding(0, Ui.dp(this, 8), 0, 0);
        infoView.setLineSpacing(Ui.dp(this, 2), 1f);
        card.addView(infoView);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = Ui.dp(this, 14);
        content.addView(card, cardLp);

        final TextView start = Ui.label(this, R.string.lbl_download_this_torrent, 13f, Ui.ON_ACCENT, true);
        start.setGravity(Gravity.CENTER);
        start.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
        start.setPadding(0, Ui.dp(this, 13), 0, Ui.dp(this, 13));
        start.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startDownload();
            }
        });
        content.addView(start, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView openDownloads = Ui.label(this, R.string.lbl_open_download_manager, 12f, Ui.ACCENT, true);
        openDownloads.setGravity(Gravity.CENTER);
        openDownloads.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 10));
        openDownloads.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(TorrentActivity.this, DownloadsActivity.class));
            }
        });
        content.addView(openDownloads, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (torrent.trackers.isEmpty()) {
            content.addView(Ui.label(this, "This torrent has no udp or http tracker, so "
                    + "peers cannot be found from here.", 11f, Ui.TEXT_DIM, false));
        }

        TextView head = Ui.label(this, R.string.lbl_files_2, 10f, Ui.HINT, true);
        head.setLetterSpacing(0.16f);
        head.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 6));
        content.addView(head);
        int shown = Math.min(torrent.files.size(), 500);
        for (int i = 0; i < shown; i++) {
            Torrent.PieceFile entry = torrent.files.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                    Ui.dp(this, 12), Ui.dp(this, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 7);
            TextView path = Ui.label(this, entry.path, 12f, Ui.TEXT, false);
            path.setSingleLine(true);
            path.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            row.addView(path, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView size = Ui.label(this, FileOpen.size(entry.length), 11f, Ui.TEXT_DIM, false);
            size.setPadding(Ui.dp(this, 8), 0, 0, 0);
            row.addView(size);
            content.addView(row, lp);
        }
        if (torrent.files.size() > shown) {
            content.addView(Ui.label(this,
                    getString(R.string.lbl_and_more_files, torrent.files.size() - shown),
                    11f, Ui.TEXT_DIM, false));
        }
    }

    private void startDownload() {
        if (data == null || torrent == null) {
            return;
        }
        Downloads.startTorrent(this, data, name);
        startActivity(new Intent(this, DownloadsActivity.class));
    }
}
