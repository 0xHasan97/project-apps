package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** The download manager: live progress, saved files and the destination folder. */
public class DownloadsActivity extends Activity {

    private static final int PICK_FOLDER = 4201;

    private LinearLayout content;
    private TextView listTitle;
    private final java.util.List<String> shownIds = new java.util.ArrayList<String>();
    private final java.util.Map<String, TextView> detailViews =
            new java.util.HashMap<String, TextView>();
    private final java.util.Map<String, TextView> actionViews =
            new java.util.HashMap<String, TextView>();
    private final java.util.Map<String, ProgressBar> barViews =
            new java.util.HashMap<String, ProgressBar>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            rebuild();
            handler.postDelayed(this, Downloads.active() ? 600 : 2000);
        }
    };
    private final Runnable listener = new Runnable() {
        @Override
        public void run() {
            rebuild();
        }
    };

    /** The theme this screen was drawn with, so a change can rebuild it. */
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Downloads.init(getApplicationContext());
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));

        TextView back = Ui.label(this, "\u2190", 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, "Downloads", 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "Saved to " + Downloads.folderLabel(this), 11f,
                Ui.TEXT_DIM, false));
        bar.addView(titles);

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
        rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        Downloads.addListener(listener);
        handler.removeCallbacks(refresh);
        handler.post(refresh);
    }

    @Override
    protected void onPause() {
        super.onPause();
        Downloads.removeListener(listener);
        handler.removeCallbacks(refresh);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 16);
        card.setLayoutParams(lp);
        return card;
    }

    private View actionRow(String title, String subtitle, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        row.addView(Ui.label(this, title, 14f, Ui.TEXT, false));
        if (subtitle != null) {
            TextView sub = Ui.label(this, subtitle, 11f, Ui.TEXT_DIM, false);
            sub.setPadding(0, Ui.dp(this, 2), 0, 0);
            row.addView(sub);
        }
        if (listener != null) {
            row.setClickable(true);
            row.setOnClickListener(listener);
        }
        return row;
    }

    private void rebuild() {
        if (content == null) {
            return;
        }
        List<Downloads.Job> jobs = Downloads.all();
        if (sameRows(jobs)) {
            updateRows(jobs);
            return;
        }
        content.removeAllViews();
        shownIds.clear();
        detailViews.clear();
        actionViews.clear();
        barViews.clear();
        for (Downloads.Job job : jobs) {
            shownIds.add(job.id);
        }
        boolean hasActive = false;
        for (Downloads.Job job : jobs) {
            if (!job.finished()) {
                hasActive = true;
            }
        }

        LinearLayout media = card();
        media.addView(actionRow("Media downloader",
                "Save YouTube, website and direct video links",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(DownloadsActivity.this,
                                DownloaderActivity.class));
                    }
                }));
        content.addView(media);

        LinearLayout folder = card();
        folder.addView(Ui.label(this, "Folder", 15f, Ui.TEXT, true));
        folder.addView(actionRow(Downloads.folderLabel(this),
                Downloads.folderUri(this).length() == 0
                        ? "Phone Downloads folder. Tap to pick another folder."
                        : "Tap to pick another folder.",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickFolder();
                    }
                }));
        if (Downloads.folderUri(this).length() > 0) {
            folder.addView(actionRow("Open this folder", "Show it in the Files app",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            openFolder();
                        }
                    }));
        }
        content.addView(folder);

        LinearLayout speed = card();
        speed.addView(Ui.label(this, "Speed", 15f, Ui.TEXT, true));
        speed.addView(actionRow(connectionsLabel(), "How many connections one file may use. "
                        + "More is faster on a good network and heavier on a slow one. Tap to change.",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        pickConnections();
                    }
                }));
        content.addView(speed);

        LinearLayout list = card();
        listTitle = Ui.label(this, hasActive ? "Downloading" : "Downloads", 15f,
                Ui.TEXT, true);
        list.addView(listTitle);
        if (jobs.isEmpty()) {
            TextView empty = Ui.label(this,
                    "Nothing here yet. Tap a download button on a page and the file lands here "
                            + "with its progress.",
                    12f, Ui.TEXT_DIM, false);
            empty.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
            empty.setLineSpacing(Ui.dp(this, 2), 1f);
            list.addView(empty);
        } else {
            for (Downloads.Job job : jobs) {
                list.addView(jobRow(job));
            }
        }
        if (!jobs.isEmpty()) {
            list.addView(actionRow("Clear finished", "Keeps the files in the folder",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Downloads.clearFinished(DownloadsActivity.this);
                            rebuild();
                        }
                    }));
        }
        content.addView(list);
    }

    private boolean sameRows(List<Downloads.Job> jobs) {
        // A first pass has no rows yet, so it always builds: the folder card and the
        // empty hint are part of the screen, not the download list.
        if (content.getChildCount() == 0 || jobs.size() != shownIds.size()) {
            return false;
        }
        for (int i = 0; i < jobs.size(); i++) {
            if (!jobs.get(i).id.equals(shownIds.get(i))) {
                return false;
            }
        }
        return true;
    }

    private void updateRows(List<Downloads.Job> jobs) {
        boolean hasActive = false;
        for (Downloads.Job job : jobs) {
            if (!job.finished()) {
                hasActive = true;
            }
            TextView detailText = detailViews.get(job.id);
            if (detailText != null) {
                detailText.setText(detail(job));
            }
            TextView action = actionViews.get(job.id);
            if (action != null) {
                action.setText(actionLabel(job));
                action.setTextColor(job.finished() && !job.state.equals("done")
                        ? Ui.TEXT_DIM : Ui.ACCENT);
            }
            ProgressBar progress = barViews.get(job.id);
            if (progress == null) {
                continue;
            }
            if (job.finished() || job.paused) {
                progress.setVisibility(View.GONE);
            } else if (job.total > 0) {
                if (progress.isIndeterminate()) {
                    progress.setIndeterminate(false);
                }
                progress.setProgress(job.percent());
            } else if (!progress.isIndeterminate()) {
                progress.setIndeterminate(true);
            }
        }
        if (listTitle != null) {
            listTitle.setText(hasActive ? "Downloading" : "Downloads");
        }
    }

    private View jobRow(final Downloads.Job job) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 10));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.label(this, job.name.length() > 0 ? job.name : job.url, 13f,
                Ui.TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        TextView detailText = Ui.label(this, detail(job), 11f, Ui.TEXT_DIM, false);
        texts.addView(detailText);
        detailViews.put(job.id, detailText);
        top.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView action = Ui.label(this, actionLabel(job), 12f,
                job.finished() && !job.state.equals("done") ? Ui.TEXT_DIM : Ui.ACCENT, true);
        action.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        action.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!job.finished()) {
                    if (job.paused) {
                        Downloads.resume(DownloadsActivity.this, job.id);
                    } else {
                        Downloads.pause(DownloadsActivity.this, job.id);
                    }
                } else if (job.state.equals("done")) {
                    Downloads.open(DownloadsActivity.this, job);
                } else {
                    Downloads.remove(DownloadsActivity.this, job.id);
                    rebuild();
                }
            }
        });
        top.addView(action);
        actionViews.put(job.id, action);
        row.addView(top);

        if (!job.finished() && !job.paused) {
            ProgressBar progress = new ProgressBar(this, null,
                    android.R.attr.progressBarStyleHorizontal);
            progress.setMax(100);
            if (job.total > 0) {
                progress.setProgress(job.percent());
            } else {
                progress.setIndeterminate(true);
            }
            if (Build.VERSION.SDK_INT >= 21) {
                progress.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 4));
            lp.topMargin = Ui.dp(this, 6);
            progress.setLayoutParams(lp);
            row.addView(progress);
            barViews.put(job.id, progress);
        }

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (job.state.equals("done")) {
                    Downloads.open(DownloadsActivity.this, job);
                }
            }
        });
        return row;
    }

    /** The one word on the right of a row: what tapping it does. */
    private String actionLabel(Downloads.Job job) {
        if (job.state.equals("done")) {
            return "Open";
        }
        if (job.finished()) {
            return "Remove";
        }
        return job.paused ? "Resume" : "Pause";
    }

    private String detail(Downloads.Job job) {
        if (job.state.equals("queued")) {
            return "Waiting";
        }
        if (job.paused) {
            String of = job.total > 0 ? " of " + Downloads.size(job.total) : "";
            return "Paused - " + Downloads.size(job.done) + of;
        }
        if (job.state.equals("merging")) {
            return "Joining the picture and the sound";
        }
        if (job.state.equals("running")) {
            String rate = job.speed > 0 ? " - " + Downloads.size(job.speed) + "/s" : "";
            if (job.total > 0) {
                return Downloads.size(job.done) + " of " + Downloads.size(job.total)
                        + " - " + job.percent() + "%" + rate;
            }
            return Downloads.size(job.done) + " downloaded" + rate;
        }
        if (job.state.equals("done")) {
            String size = job.total > 0 ? Downloads.size(job.total) : Downloads.size(job.done);
            return "Saved - " + size + (job.mime.length() > 0 ? " - " + shortMime(job.mime) : "");
        }
        if (job.state.equals("cancelled")) {
            return "Cancelled";
        }
        return job.error.length() > 0 ? job.error : "Failed";
    }

    private String shortMime(String mime) {
        int slash = mime.indexOf('/');
        return slash > 0 ? mime.substring(slash + 1).toUpperCase() : mime;
    }

    private String connectionsLabel() {
        int count = Downloads.connections(this);
        return count + (count == 1 ? " connection" : " connections");
    }

    private void pickConnections() {
        String[] labels = new String[8];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = (i + 1) + (i == 0 ? " connection" : " connections");
        }
        Menus.sheet(this, "Connections per file", labels,
                Math.max(0, Math.min(7, Downloads.connections(this) - 1)),
                new Menus.Choice() {
                    @Override
                    public void picked(int which) {
                        Downloads.setConnections(DownloadsActivity.this, which + 1);
                        rebuild();
                    }
                });
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            startActivityForResult(intent, PICK_FOLDER);
        } catch (Exception e) {
            Toast.makeText(this, "No folder picker on this device", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FOLDER || resultCode != RESULT_OK || data == null) {
            return;
        }
        Uri tree = data.getData();
        if (tree == null) {
            return;
        }
        try {
            getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        Downloads.setFolder(this, tree);
        Toast.makeText(this, "Saving to " + Downloads.folderLabel(this), Toast.LENGTH_SHORT).show();
        buildUi();
    }

    private void openFolder() {
        String tree = Downloads.folderUri(this);
        if (tree == null || tree.length() == 0) {
            return;
        }
        try {
            Uri uri = Uri.parse(tree);
            Uri doc = DocumentsContract.buildDocumentUriUsingTree(uri,
                    DocumentsContract.getTreeDocumentId(uri));
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(doc, "vnd.android.document/directory");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "No Files app can open that folder", Toast.LENGTH_SHORT).show();
        }
    }
}