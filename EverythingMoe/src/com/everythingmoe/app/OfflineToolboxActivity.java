package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.StatFs;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * The Tool manager's Offline Toolbox door: download the pack once and keep it on the
 * phone, then open it inside the app with no connection.
 */
public class OfflineToolboxActivity extends Activity {

    private int paintedTheme;
    private TextView statusTitle;
    private TextView statusDetail;
    private TextView errorView;
    private ProgressBar progress;
    private LinearLayout actions;
    private boolean deleting;
    private int chromiumMajor;

    private final OfflineToolbox.Listener listener = new OfflineToolbox.Listener() {
        @Override
        public void onToolboxState() {
            render();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        chromiumMajor = OfflineToolbox.webViewMajor(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        buildUi();
        OfflineToolbox.addListener(listener);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        render();
    }

    @Override
    protected void onDestroy() {
        OfflineToolbox.removeListener(listener);
        super.onDestroy();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, false);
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
        titles.addView(Ui.label(this, R.string.lbl_offline_toolbox, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_549_browser_tools_kept, 11f, Ui.TEXT_DIM,
                false));
        bar.addView(titles);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));

        statusTitle = Ui.label(this, R.string.lbl_sym_blank, 16f, Ui.TEXT, true);
        card.addView(statusTitle);
        statusDetail = Ui.label(this, R.string.lbl_sym_blank, 12f, Ui.TEXT_DIM, false);
        statusDetail.setLineSpacing(0f, 1.15f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = Ui.dp(this, 6);
        card.addView(statusDetail, detailParams);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 8));
        progressParams.topMargin = Ui.dp(this, 12);
        card.addView(progress, progressParams);

        errorView = Ui.label(this, R.string.lbl_sym_blank, 12f, Ui.RED, false);
        errorView.setVisibility(View.GONE);
        LinearLayout.LayoutParams errorParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        errorParams.topMargin = Ui.dp(this, 10);
        card.addView(errorView, errorParams);

        actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionParams.topMargin = Ui.dp(this, 14);
        card.addView(actions, actionParams);
        content.addView(card);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        info.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoParams.topMargin = Ui.dp(this, 12);
        info.addView(Ui.label(this, R.string.lbl_how_it_works, 13f, Ui.TEXT, true));
        addBullet(info, "One download: 62.3 MB from GitHub. It unpacks to about 122 MB inside "
                + "the app's private storage.");
        addBullet(info, "After that all 549 tools run in a local window on this phone. Only "
                + "the HTTP Client's Send button still asks the internet.");
        addBullet(info, "Inputs open Android's file chooser. Tool outputs are saved to "
                + "Downloads/EverythingMoe.");
        addBullet(info, "About 200 MB free is needed while it downloads and unpacks.");
        content.addView(info, infoParams);

        setContentView(root);
        SystemBars.install(this, root);
    }

    private void addBullet(LinearLayout box, String text) {
        TextView line = Ui.label(this, "\u2022  " + text, 12f, Ui.TEXT_DIM, false);
        line.setLineSpacing(0f, 1.15f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        box.addView(line, lp);
    }

    private void render() {
        if (statusTitle == null) {
            return;
        }
        actions.removeAllViews();
        if (deleting) {
            statusTitle.setText("Deleting tools\u2026");
            statusDetail.setText("Removing the toolbox from this phone.");
            progress.setVisibility(View.GONE);
            errorView.setVisibility(View.GONE);
            return;
        }
        errorView.setVisibility(View.GONE);
        errorView.setText("");
        if (chromiumMajor < 90) {
            progress.setVisibility(View.GONE);
            statusTitle.setText("Update Android System WebView");
            statusDetail.setText("The offline toolbox needs Chromium 90 or newer. This phone "
                    + "has Chromium " + (chromiumMajor > 0 ? String.valueOf(chromiumMajor)
                            : "older") + ". Update Android System WebView from the Play Store, "
                    + "then open this screen again.");
            return;
        }
        boolean running = OfflineToolbox.running;
        int stage = OfflineToolbox.stage;
        if (running && stage == 1) {
            long total = OfflineToolbox.total > 0 ? OfflineToolbox.total
                    : OfflineToolbox.ZIP_BYTES;
            long done = Math.min(OfflineToolbox.done, total);
            int pct = total > 0 ? (int) (done * 100 / total) : 0;
            statusTitle.setText("Downloading tools\u2026");
            statusDetail.setText(pct + "%  \u00b7  " + mb(done) + " of " + mb(total) + " MB");
            progress.setProgress(pct * 10);
            progress.setVisibility(View.VISIBLE);
            addButton("Cancel download", Ui.SURFACE_ALT, Ui.ACCENT, Ui.STROKE,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            OfflineToolbox.cancelDownload();
                            statusDetail.setText("Cancelling\u2026");
                        }
                    }, 0f);
            return;
        }
        if (running && stage == 2) {
            long total = OfflineToolbox.unpackTotal;
            long done = Math.min(OfflineToolbox.unpackDone, total);
            int pct = total > 0 ? (int) (done * 100 / total) : 0;
            statusTitle.setText("Unpacking tools\u2026");
            statusDetail.setText(pct + "%  \u00b7  putting the toolbox files in the app");
            progress.setProgress(pct * 10);
            progress.setVisibility(View.VISIBLE);
            addButton("Cancel", Ui.SURFACE_ALT, Ui.ACCENT, Ui.STROKE,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            OfflineToolbox.cancelDownload();
                            statusDetail.setText("Cancelling\u2026");
                        }
                    }, 0f);
            return;
        }
        progress.setVisibility(View.GONE);
        if (OfflineToolbox.error != null && OfflineToolbox.error.length() > 0) {
            errorView.setText(OfflineToolbox.error);
            errorView.setVisibility(View.VISIBLE);
        }
        if (OfflineToolbox.installed(this)) {
            statusTitle.setText("Ready to use offline");
            statusDetail.setText("549 tools are on this phone \u00b7 about "
                    + OfflineToolbox.INSTALLED_MB + " MB. Open them any time \u2014 no "
                    + "internet needed.");
            addButton("Open toolbox", Ui.ACCENT, Ui.ON_ACCENT, Ui.ACCENT,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (chromiumMajor < 90) {
                                render();
                                return;
                            }
                            if (OfflineToolbox.installed(OfflineToolboxActivity.this)) {
                                startActivity(new Intent(OfflineToolboxActivity.this,
                                        OfflineToolboxWebActivity.class));
                            } else {
                                Toast.makeText(OfflineToolboxActivity.this,
                                        "The toolbox is not on the phone any more",
                                        Toast.LENGTH_SHORT).show();
                                render();
                            }
                        }
                    }, 8f);
            addButton("Download again / update", Ui.SURFACE_ALT, Ui.ACCENT, Ui.STROKE,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            confirmRedownload();
                        }
                    }, 8f);
            addButton("Delete from phone", Ui.SURFACE_ALT, Ui.RED, Ui.STROKE,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            confirmDelete();
                        }
                    }, 0f);
            return;
        }
        statusTitle.setText("Not downloaded yet");
        statusDetail.setText("Download the toolbox once from GitHub. It stays in the app and "
                + "every tool works offline after that.");
        addButton("Download tools (" + mb(OfflineToolbox.ZIP_BYTES) + " MB)", Ui.ACCENT,
                Ui.ON_ACCENT, Ui.ACCENT, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startDownload();
                    }
                }, 0f);
    }

    private void addButton(String text, int fill, int textColor, int stroke,
            View.OnClickListener click, float bottomDp) {
        TextView button = Ui.label(this, text, 13f, textColor, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(Ui.dp(this, 14), Ui.dp(this, 13), Ui.dp(this, 14), Ui.dp(this, 13));
        button.setBackground(Ui.rounded(this, fill, stroke, 12f));
        button.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, bottomDp);
        actions.addView(button, lp);
    }

    private long freeBytes() {
        try {
            StatFs stat = new StatFs(getFilesDir().getAbsolutePath());
            return stat.getAvailableBytes();
        } catch (Throwable e) {
            return Long.MAX_VALUE;
        }
    }

    private void startDownload() {
        if (OfflineToolbox.running) {
            return;
        }
        chromiumMajor = OfflineToolbox.webViewMajor(this);
        if (chromiumMajor < 90) {
            render();
            return;
        }
        if (freeBytes() < 200L * 1024L * 1024L) {
            Menus.message(this, "Not enough free space",
                    "The toolbox needs about 200 MB free while it downloads and unpacks "
                            + "(62.3 MB download + about 122 MB unpacked). Free some space "
                            + "and try again.");
            return;
        }
        OfflineToolbox.startDownload(this);
        render();
    }

    private void confirmRedownload() {
        Menus.confirm(this, "Download the toolbox again?",
                "It downloads the latest package (62.3 MB) and replaces the copy on this "
                        + "phone after it unpacks.",
                "Download", new Runnable() {
                    @Override
                    public void run() {
                        startDownload();
                    }
                });
    }

    private void confirmDelete() {
        Menus.confirm(this, "Delete the offline toolbox?",
                "The 549 tools leave this phone until you download them again. Your "
                        + "downloads and other files stay.",
                "Delete", new Runnable() {
                    @Override
                    public void run() {
                        deleting = true;
                        render();
                        OfflineToolbox.deleteInstalledAsync(OfflineToolboxActivity.this,
                                new OfflineToolbox.DeleteListener() {
                                    @Override
                                    public void onDeleted(boolean ok) {
                                        deleting = false;
                                        Toast.makeText(OfflineToolboxActivity.this,
                                                ok ? "Offline toolbox deleted"
                                                        : "Some toolbox files could not be removed",
                                                Toast.LENGTH_SHORT).show();
                                        render();
                                    }
                                });
                    }
                });
    }

    private static String mb(long bytes) {
        return String.format(Locale.US, "%.1f", bytes / (1024.0 * 1024.0));
    }
}
