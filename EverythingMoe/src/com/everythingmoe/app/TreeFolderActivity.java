package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * A folder the reader picked in the system picker, listed and played in place. Android
 * hides those folders from a plain path, so every row is a document address and the
 * player opens it through the same grant.
 */
public class TreeFolderActivity extends Activity {

    private String tree = "";
    private String current = "";
    private LinearLayout content;
    private TextView pathLabel;
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        tree = getIntent() == null ? "" : getIntent().getStringExtra("tree");
        if (tree == null) {
            tree = "";
        }
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        draw();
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
        titles.addView(Ui.label(this, R.string.lbl_chosen_folder, 20f, Ui.TEXT, true));
        pathLabel = Ui.label(this, R.string.lbl_sym_blank, 11f, Ui.TEXT_DIM, false);
        pathLabel.setSingleLine(true);
        pathLabel.setEllipsize(android.text.TextUtils.TruncateAt.START);
        titles.addView(pathLabel);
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

    private void draw() {
        if (content == null || tree.length() == 0) {
            return;
        }
        content.removeAllViews();
        String parent = current.length() == 0
                ? DocumentsContract.getTreeDocumentId(Uri.parse(tree)) : current;
        Uri folder = DocumentsContract.buildChildDocumentsUriUsingTree(Uri.parse(tree), parent);
        pathLabel.setText(parent);
        final List<String[]> rows = new ArrayList<String[]>();
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(folder, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE}, null, null, null);
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    String id = cursor.getString(0);
                    String name = cursor.getString(1);
                    String mime = cursor.getString(2);
                    long size = cursor.isNull(3) ? 0 : cursor.getLong(3);
                    boolean dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                    if (!dir && !MediaFile.isMedia(name)) {
                        continue;
                    }
                    rows.add(new String[]{id, name, String.valueOf(size), dir ? "1" : "0"});
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        Collections.sort(rows, new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                boolean da = "1".equals(a[3]);
                boolean db = "1".equals(b[3]);
                if (da != db) {
                    return da ? -1 : 1;
                }
                return a[1].compareToIgnoreCase(b[1]);
            }
        });
        if (current.length() > 0) {
            TextView up = Ui.label(this, R.string.lbl_up_one_folder, 12f, Ui.ACCENT, true);
            up.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 10));
            up.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    int cut = current.lastIndexOf(':');
                    String id = current;
                    int slash = id.lastIndexOf('/');
                    if (slash > 0) {
                        id = id.substring(0, slash);
                    } else if (cut >= 0) {
                        id = id.substring(0, cut + 1);
                    }
                    current = id.equals(DocumentsContract.getTreeDocumentId(
                            Uri.parse(tree))) ? "" : id;
                    draw();
                }
            });
            content.addView(up);
        }
        if (rows.isEmpty()) {
            content.addView(Ui.label(this, R.string.lbl_nothing_playable_in_this, 13f,
                    Ui.TEXT_DIM, false));
            return;
        }
        for (final String[] row : rows) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
            card.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 8);
            card.setLayoutParams(lp);
            String rowTitle = "1".equals(row[3])
                    ? getString(R.string.lbl_sym_tri) + row[1] : row[1];
            card.addView(Ui.label(this, rowTitle, 13f, Ui.TEXT, false));
            String detail = "1".equals(row[3]) ? "Folder"
                    : MediaFile.size(Long.parseLong(row[2])) + "  \u00b7  "
                    + MediaFile.extension(row[1]).toUpperCase(java.util.Locale.US);
            TextView sub = Ui.label(this, detail, 11f, Ui.TEXT_DIM, false);
            sub.setPadding(0, Ui.dp(this, 2), 0, 0);
            card.addView(sub);
            card.setClickable(true);
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if ("1".equals(row[3])) {
                        current = row[0];
                        draw();
                        return;
                    }
                    open(row[0], row[1]);
                }
            });
            content.addView(card);
        }
    }

    private void open(String documentId, String name) {
        Uri uri = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), documentId);
        MediaItem item = new MediaItem();
        item.uri = uri;
        item.name = name;
        item.title = MediaFile.title(name);
        item.video = MediaFile.isVideo(name);
        item.mime = MediaFile.mime(name);
        List<MediaItem> queue = new ArrayList<MediaItem>();
        queue.add(item);
        Player.setQueue(queue, 0);
        Intent intent = new Intent(this, item.video ? VideoPlayerActivity.class
                : MusicPlayerActivity.class);
        intent.putExtra("uri", uri.toString());
        if (!item.video) {
            intent.putExtra("restart", true);
        }
        startActivity(intent);
    }
}
