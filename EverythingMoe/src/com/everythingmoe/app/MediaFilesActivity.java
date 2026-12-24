package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * A file browser for the folders the app can reach: the card, the Downloads folder and
 * any folder the reader picked for saving. Opening a file plays it in the app, never in
 * another player.
 */
public class MediaFilesActivity extends Activity {

    private static final int PICK_TREE = 7201;

    private File folder;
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
        folder = android.os.Environment.getExternalStorageDirectory();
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
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (folder != null && folder.getParentFile() != null) {
                    folder = folder.getParentFile();
                    draw();
                } else {
                    finish();
                }
            }
        });
        bar.addView(back);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, R.string.lbl_files, 20f, Ui.TEXT, true));
        pathLabel = Ui.label(this, R.string.lbl_sym_blank, 11f, Ui.TEXT_DIM, false);
        pathLabel.setSingleLine(true);
        pathLabel.setEllipsize(android.text.TextUtils.TruncateAt.START);
        titles.addView(pathLabel);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pick = Ui.label(this, R.string.lbl_folder, 11f, Ui.ACCENT, true);
        pick.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        pick.setContentDescription("Choose another folder");
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_TREE);
            }
        });
        bar.addView(pick);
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
        if (content == null) {
            return;
        }
        content.removeAllViews();
        if (folder == null) {
            folder = android.os.Environment.getExternalStorageDirectory();
        }
        pathLabel.setText(folder.getAbsolutePath());
        if (!Extras.allFilesEnabled(this)) {
            accessCard("All files access is off",
                    "Turn it on in Settings \u2192 Privacy to browse every folder on this phone "
                            + "and the card. You can also pick any folder with Android's system "
                            + "folder picker without giving a broad permission.",
                    false);
            return;
        }
        if (!AllFiles.granted(this)) {
            accessCard("Show every folder and file",
                    "Android hides most folders from an app until it has All files access. "
                            + "Allow it once and this browser shows every folder and every file, "
                            + "even empty ones.",
                    true);
            return;
        }
        File[] all = folder.listFiles();
        List<File> listed = new ArrayList<File>();
        if (all != null) {
            for (File file : all) {
                if (file.isDirectory() || file.isFile()) {
                    listed.add(file);
                }
            }
        }
        java.util.Collections.sort(listed, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        if (listed.isEmpty()) {
            content.addView(Ui.label(this, R.string.lbl_this_folder_is_empty, 13f,
                    Ui.TEXT_DIM, false));
        }
        for (final File file : listed) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
            row.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 8);
            if (file.isDirectory()) {
                ImageView icon = new ImageView(this);
                icon.setImageResource(R.drawable.ic_folder);
                icon.setColorFilter(Ui.ACCENT);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                        Ui.dp(this, 22), Ui.dp(this, 22));
                ip.rightMargin = Ui.dp(this, 12);
                row.addView(icon, ip);
            }
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(Ui.label(this, file.getName(), 13f, Ui.TEXT, false));
            String detail = file.isDirectory() ? "Folder"
                    : FileOpen.size(file.length()) + "  \u00b7  "
                    + MediaFile.extension(file.getName()).toUpperCase(java.util.Locale.US);
            TextView sub = Ui.label(this, detail, 11f, Ui.TEXT_DIM, false);
            sub.setPadding(0, Ui.dp(this, 2), 0, 0);
            texts.addView(sub);
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (file.isDirectory()) {
                        folder = file;
                        draw();
                        return;
                    }
                    FileOpen.open(MediaFilesActivity.this, file);
                }
            });
            content.addView(row, lp);
        }
        // Shortcuts to the folders people use most, plus the card when one is mounted.
        if (folder.equals(AllFiles.phoneRoot())) {
            addShortcut("Downloads",
                    android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS));
            addShortcut("Movies",
                    android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_MOVIES));
            addShortcut("Music",
                    android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_MUSIC));
            addShortcut("EverythingMoe", new File(
                    android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS), "EverythingMoe"));
            addShortcut("Card", AllFiles.cardRoot(this));
        }
    }

    private void accessCard(String title, String body, boolean ask) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16),
                Ui.dp(this, 16));
        card.addView(Ui.label(this, title, 15f, Ui.TEXT, true));
        TextView note = Ui.label(this, body, 11f, Ui.TEXT_DIM, false);
        note.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        card.addView(note);
        if (ask) {
            TextView allow = Ui.label(this, R.string.lbl_allow_all_files_access, 12f, Ui.ON_ACCENT, true);
            allow.setGravity(Gravity.CENTER);
            allow.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 10f));
            allow.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            allow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AllFiles.ask(MediaFilesActivity.this);
                }
            });
            card.addView(allow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            TextView settings = Ui.label(this, R.string.lbl_open_privacy_settings, 12f, Ui.ON_ACCENT, true);
            settings.setGravity(Gravity.CENTER);
            settings.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 10f));
            settings.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            settings.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(MediaFilesActivity.this, SettingsActivity.class));
                }
            });
            card.addView(settings, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        TextView pick = Ui.label(this, R.string.lbl_pick_a_folder_with, 12f, Ui.ACCENT, true);
        pick.setGravity(Gravity.CENTER);
        pick.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_TREE);
            }
        });
        card.addView(pick, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addShortcut(String name, final File target) {
        if (target == null || !target.isDirectory()) {
            return;
        }
        TextView link = Ui.label(this, getString(R.string.lbl_arrow_link, name), 12f, Ui.ACCENT, true);
        link.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        link.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                folder = target;
                draw();
            }
        });
        content.addView(link);
    }

    private void open(File file) {
        MediaItem item = MediaItem.fromUri(this, Uri.fromFile(file));
        if (item == null) {
            return;
        }
        List<MediaItem> queue = new ArrayList<MediaItem>();
        File[] siblings = file.getParentFile().listFiles();
        List<File> ordered = new ArrayList<File>();
        if (siblings != null) {
            ordered.addAll(Arrays.asList(siblings));
        }
        java.util.Collections.sort(ordered, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File one : ordered) {
            if (one.isFile() && MediaFile.isMedia(one.getName())) {
                MediaItem made = MediaItem.fromUri(this, Uri.fromFile(one));
                if (made != null) {
                    queue.add(made);
                }
            }
        }
        int index = Math.max(0, queue.indexOf(item));
        Player.setQueue(queue, index);
        Intent intent = new Intent(this, item.video ? VideoPlayerActivity.class
                : MusicPlayerActivity.class);
        intent.putExtra("key", item.key());
        if (!item.video) {
            intent.putExtra("restart", true);
        }
        startActivity(intent);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        draw();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_TREE || result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri tree = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Throwable ignored) {
        }
        startActivity(new Intent(this, TreeFolderActivity.class).putExtra("tree",
                tree.toString()));
    }
}
