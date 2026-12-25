package com.everythingmoe.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.CompoundButton;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.net.URL;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The download manager: only the download list, with live progress and saved files. */
public class DownloadsActivity extends Activity {

    private LinearLayout content;
    private TextView listTitle;
    private TextView downLimitValue;
    private TextView upLimitValue;
    private TextView seedValue;
    private EditText input;
    private TextView status;
    private View findButton;
    private boolean busy;
    private boolean gone;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.List<String> shownIds = new java.util.ArrayList<String>();
    private final java.util.Map<String, TextView> detailViews =
            new java.util.HashMap<String, TextView>();
    private final java.util.Map<String, TextView> actionViews =
            new java.util.HashMap<String, TextView>();
    private final java.util.Map<String, TextView> deleteViews =
            new java.util.HashMap<String, TextView>();
    private final java.util.Map<String, TextView> removeViews =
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
        Extras.applySecureScreens(this);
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
        titles.addView(Ui.label(this, R.string.lbl_downloads, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, getString(R.string.lbl_saved_to, Downloads.folderLabel(this)),
                11f, Ui.TEXT_DIM, false));
        bar.addView(titles);

        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(page, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addMediaDownloader(page);
        addDownloadOptions(page);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        page.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
        rebuild();
    }

    private void addMediaDownloader(LinearLayout page) {
        LinearLayout media = card();
        media.addView(Ui.label(this, R.string.lbl_media_downloader, 15f, Ui.TEXT, true));
        input = new EditText(this);
        input.setHint("Paste a YouTube, website or video link");
        input.setHintTextColor(Ui.HINT);
        input.setTextColor(Ui.TEXT);
        input.setTextSize(14f);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        input.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                    search();
                    return true;
                }
                return false;
            }
        });
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inputLp.setMargins(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        media.addView(input, inputLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        TextView paste = button("Paste", false);
        paste.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pasteClipboard();
            }
        });
        findButton = button("Find downloads", true);
        findButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                search();
            }
        });
        LinearLayout.LayoutParams pasteLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pasteLp.rightMargin = Ui.dp(this, 10);
        actions.addView(paste, pasteLp);
        actions.addView(findButton, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        media.addView(actions);

        status = Ui.label(this, R.string.lbl_sym_blank, 12f, Ui.TEXT_DIM, false);
        status.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
        status.setVisibility(View.GONE);
        media.addView(status);
        page.addView(media);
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

    @Override
    protected void onDestroy() {
        gone = true;
        super.onDestroy();
    }

    /** Small label for this screen, keeping the zero-literal Ui.label rule. */
    private TextView small(String value, float sp, int color, boolean bold) {
        return Ui.label(this, value, sp, color, bold);
    }

    /** The download settings that belong to the manager: Wi-Fi only, torrent limits, seed. */
    private void addDownloadOptions(LinearLayout page) {
        LinearLayout options = card();
        options.addView(small("Download options", 15f, Ui.TEXT, true));

        LinearLayout wifiRow = new LinearLayout(this);
        wifiRow.setOrientation(LinearLayout.HORIZONTAL);
        wifiRow.setGravity(Gravity.CENTER_VERTICAL);
        wifiRow.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        LinearLayout wifiText = new LinearLayout(this);
        wifiText.setOrientation(LinearLayout.VERTICAL);
        wifiText.addView(small("Download on Wi-Fi only", 14f, Ui.TEXT, false));
        TextView wifiSub = small("Downloads wait while mobile data is on and start again when Wi-Fi returns", 11f, Ui.TEXT_DIM, false);
        wifiSub.setPadding(0, Ui.dp(this, 2), 0, 0);
        wifiText.addView(wifiSub);
        wifiRow.addView(wifiText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch wifi = new Switch(this);
        Ui.styleSwitch(wifi);
        wifi.setChecked(Extras.wifiOnly(this));
        wifi.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean on) {
                Extras.setWifiOnly(DownloadsActivity.this, on);
            }
        });
        wifiRow.addView(wifi);
        options.addView(wifiRow);

        downLimitValue = Ui.label(this, limitLabel(Extras.torrentDownLimit(this)), 12f,
                Ui.TEXT_DIM, false);
        options.addView(optionRow("Torrent download limit", downLimitValue,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askLimit("Torrent download limit", "KB/s (0 for no limit)",
                                Extras.torrentDownLimit(DownloadsActivity.this), true);
                    }
                }));

        upLimitValue = Ui.label(this, limitLabel(Extras.torrentUpLimit(this)), 12f,
                Ui.TEXT_DIM, false);
        options.addView(optionRow("Torrent upload limit", upLimitValue,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askLimit("Torrent upload limit", "KB/s (0 for no limit)",
                                Extras.torrentUpLimit(DownloadsActivity.this), false);
                    }
                }));

        seedValue = Ui.label(this, seedLabel(Extras.torrentSeedMinutes(this)), 12f,
                Ui.TEXT_DIM, false);
        options.addView(optionRow("Seed after download", seedValue,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Menus.prompt(DownloadsActivity.this, "Seed after download",
                                "Minutes (0 turns seeding off)",
                                String.valueOf(Extras.torrentSeedMinutes(DownloadsActivity.this)),
                                "Save", new Menus.Text() {
                                    @Override
                                    public void done(String value) {
                                        int parsed = parseWhole(value);
                                        if (parsed < 0) {
                                            Toast.makeText(DownloadsActivity.this,
                                                    "Enter a number, 0 or more",
                                                    Toast.LENGTH_SHORT).show();
                                            return;
                                        }
                                        Extras.setTorrentSeedMinutes(DownloadsActivity.this, parsed);
                                        seedValue.setText(seedLabel(Extras.torrentSeedMinutes(DownloadsActivity.this)));
                                    }
                                });
                    }
                }));
        page.addView(options);
    }

    private static String limitLabel(int kb) {
        return kb > 0 ? kb + " KB/s" : "No limit";
    }

    private static String seedLabel(int minutes) {
        return minutes > 0 ? "Keep seeding for " + minutes + " minutes"
                : "Off - the torrent stops when it finishes";
    }

    private void askLimit(final String title, String hint, int current, final boolean download) {
        final TextView value = download ? downLimitValue : upLimitValue;
        Menus.prompt(this, title, hint, String.valueOf(current), "Save", new Menus.Text() {
            @Override
            public void done(String text) {
                int parsed = parseWhole(text);
                if (parsed < 0) {
                    Toast.makeText(DownloadsActivity.this, "Enter a number, 0 or more",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (download) {
                    Extras.setTorrentDownLimit(DownloadsActivity.this, parsed);
                    if (value != null) {
                        value.setText(limitLabel(Extras.torrentDownLimit(DownloadsActivity.this)));
                    }
                } else {
                    Extras.setTorrentUpLimit(DownloadsActivity.this, parsed);
                    if (value != null) {
                        value.setText(limitLabel(Extras.torrentUpLimit(DownloadsActivity.this)));
                    }
                }
            }
        });
    }

    private static int parseWhole(String value) {
        try {
            int parsed = Integer.parseInt(value == null ? "" : value.trim());
            return parsed < 0 ? -1 : parsed;
        } catch (Exception bad) {
            return -1;
        }
    }

    /** One option line: title on the left, its current value and a chevron on the right. */
    private View optionRow(String title, TextView value, View.OnClickListener tap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        row.addView(Ui.label(this, title, 14f, Ui.TEXT, false), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(value);
        TextView arrow = Ui.label(this, R.string.lbl_sym_203a, 16f, Ui.TEXT_DIM, false);
        arrow.setPadding(Ui.dp(this, 6), 0, 0, 0);
        row.addView(arrow);
        row.setClickable(true);
        row.setOnClickListener(tap);
        return row;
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
        deleteViews.clear();
        removeViews.clear();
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

        LinearLayout speed = card();
        speed.addView(Ui.label(this, R.string.lbl_speed, 15f, Ui.TEXT, true));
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
            TextView empty = Ui.label(this, R.string.lbl_downloads_empty, 12f, Ui.TEXT_DIM, false);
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
                action.setTextColor(job.state.equals("converting")
                        ? Ui.TEXT_DIM : Ui.ACCENT);
            }
            TextView delete = deleteViews.get(job.id);
            if (delete != null) {
                delete.setVisibility(job.state.equals("done") ? View.VISIBLE : View.GONE);
            }
            TextView remove = removeViews.get(job.id);
            if (remove != null) {
                remove.setVisibility(job.state.equals("done") ? View.GONE : View.VISIBLE);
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

        final TextView delete = Ui.label(this, R.string.lbl_delete, 12f, Ui.RED, true);
        delete.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        delete.setVisibility(job.state.equals("done") ? View.VISIBLE : View.GONE);
        delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String label = job.savedName != null && job.savedName.length() > 0
                        ? job.savedName : job.name;
                Menus.confirm(DownloadsActivity.this, "Delete file?",
                        "This permanently deletes " + label + " from your phone and removes "
                                + "it from Downloads. It cannot be undone.",
                        "Delete", new Runnable() {
                            @Override
                            public void run() {
                                boolean gone = Downloads.deleteSaved(
                                        DownloadsActivity.this, job);
                                Toast.makeText(DownloadsActivity.this,
                                        gone ? "Deleted from the phone"
                                                : "Could not delete this file",
                                        Toast.LENGTH_SHORT).show();
                                rebuild();
                            }
                        });
            }
        });
        top.addView(delete);
        deleteViews.put(job.id, delete);

        TextView action = Ui.label(this, actionLabel(job), 12f,
                job.state.equals("converting") ? Ui.TEXT_DIM : Ui.ACCENT, true);
        action.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        action.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!job.finished()) {
                    if (job.state.equals("converting")) {
                        return;
                    }
                    if (job.paused) {
                        Downloads.resume(DownloadsActivity.this, job.id);
                    } else {
                        Downloads.pause(DownloadsActivity.this, job.id);
                    }
                } else if (job.state.equals("done")) {
                    Downloads.open(DownloadsActivity.this, job);
                } else {
                    Downloads.retry(DownloadsActivity.this, job.id);
                    rebuild();
                }
            }
        });
        final TextView remove = Ui.label(this, R.string.lbl_remove, 12f, Ui.TEXT_DIM, true);
        remove.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        remove.setVisibility(job.state.equals("done") ? View.GONE : View.VISIBLE);
        remove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final boolean active = !job.finished();
                Menus.confirm(DownloadsActivity.this, "Remove download?",
                        (active
                                ? "The download stops and its partial file is deleted. "
                                : "The partial file is deleted. ")
                                + "You can start it again from the link.",
                        "Remove", new Runnable() {
                            @Override
                            public void run() {
                                Downloads.remove(DownloadsActivity.this, job.id);
                                rebuild();
                            }
                        });
            }
        });
        top.addView(remove);
        removeViews.put(job.id, remove);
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
                } else if (job.finished()) {
                    // Retry on tap: a failed row starts again from the same link.
                    Downloads.retry(DownloadsActivity.this, job.id);
                    rebuild();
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
        if (job.state.equals("converting")) {
            return "Wait";
        }
        if (job.finished()) {
            return "Retry";
        }
        return job.paused ? "Resume" : "Pause";
    }

    /** Streams are counted in parts while they run, ordinary files in bytes. */
    private boolean countsParts(Downloads.Job job) {
        return job.kind.equals("hls") || job.kind.equals("dash");
    }

    private String detail(Downloads.Job job) {
        if (job.state.equals("queued")) {
            return "Waiting";
        }
        if (job.paused) {
            if (countsParts(job) && job.total > 0) {
                return "Paused - " + job.done + " of " + job.total + " parts";
            }
            String of = job.total > 0 ? " of " + Downloads.size(job.total) : "";
            return "Paused - " + Downloads.size(job.done) + of;
        }
        if (job.state.equals("merging")) {
            return "Joining the picture and the sound";
        }
        if (job.state.equals("converting")) {
            return job.convert.equals("mp3")
                    ? "Converting to MP3 320 kbps" : "Converting to MP4";
        }
        if (job.state.equals("running")) {
            String rate = job.speed > 0 ? " - " + Downloads.size(job.speed) + "/s" : "";
            if (countsParts(job)) {
                if (job.total > 0) {
                    return job.done + " of " + job.total + " parts - " + job.percent() + "%"
                            + rate;
                }
                return job.done + " parts" + rate;
            }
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
        if (mime.equals("audio/mp4")) {
            return "M4A";
        }
        if (mime.equals("audio/mpeg")) {
            return "MP3";
        }
        int slash = mime.indexOf('/');
        return slash > 0 ? mime.substring(slash + 1).toUpperCase() : mime;
    }

    private String connectionsLabel() {
        int count = Downloads.connections(this);
        return count + (count == 1 ? " connection" : " connections");
    }

    private void search() {
        if (busy) {
            return;
        }
        String link = input.getText() == null ? "" : input.getText().toString().trim();
        if (link.length() == 0) {
            String pasted = clipboardLink();
            if (pasted.length() == 0) {
                showStatus("Paste a link first, or copy one and tap Paste.", true);
                return;
            }
            link = pasted;
            input.setText(link);
            input.setSelection(link.length());
        }
        final String wanted = Downloader.normalize(link);
        if (wanted.length() == 0) {
            showStatus("That does not look like a link.", true);
            return;
        }
        if (wanted.toLowerCase(java.util.Locale.US).startsWith("magnet:")) {
            hideKeyboard();
            if (Downloads.startMagnet(this, wanted)) {
                input.setText("");
                showStatus("Torrent added - finding peers for the torrent details\u2026", false);
            } else {
                showStatus("This magnet link could not be started", true);
            }
            return;
        }
        hideKeyboard();
        setBusy(true);
        showStatus("Looking for media\u2026", false);
        final String query = wanted;
        Thread worker = Bg.thread(new Runnable() {
            @Override
            public void run() {
                Downloader.Result result = null;
                YouTube.Info youtube = null;
                String failure = null;
                try {
                    result = Downloader.find(query);
                    if (result.picks.isEmpty() && result.youtubeId.length() > 0) {
                        youtube = YouTube.load(result.youtubeId);
                    } else if (result.picks.isEmpty()) {
                        throw new java.io.IOException("Nothing downloadable was found at this link");
                    }
                } catch (Exception e) {
                    String message = e.getMessage();
                    failure = message == null || message.length() == 0
                            ? "Could not read this link" : message;
                }
                final Downloader.Result found = result;
                final YouTube.Info info = youtube;
                final String error = failure;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (gone || isFinishing()) {
                            return;
                        }
                        setBusy(false);
                        if (error != null) {
                            showStatus(error, true);
                            return;
                        }
                        if (info != null) {
                            showStatus("Choose a quality or sound track", false);
                            YouTube.present(DownloadsActivity.this, info);
                            return;
                        }
                        if (found != null && found.picks.size() > 0) {
                            showStatus("Choose what to download", false);
                            showPicks(found);
                            return;
                        }
                        showStatus("Nothing downloadable was found", true);
                    }
                });
            }
        });
        worker.setDaemon(true);
        worker.start();
    }

    private void showPicks(final Downloader.Result result) {
        if (result == null || result.picks.isEmpty()) {
            return;
        }
        final String name = result.title == null || result.title.length() == 0
                ? "Download" : result.title;
        String[] labels = new String[result.picks.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = result.picks.get(i).label;
        }
        String detail = "Choose what to download";
        try {
            String host = new URL(result.pageUrl).getHost();
            if (host != null && host.length() > 0) {
                detail = (host.startsWith("www.") ? host.substring(4) : host)
                        + " \u00b7 choose what to download";
            }
        } catch (Exception ignored) {
        }
        Menus.sheetPicture(this, name, detail, result.imageUrl, labels, -1,
                new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (isFinishing() || which < 0 || which >= result.picks.size()) {
                    return;
                }
                Sniff.Pick pick = result.picks.get(which);
                if (pick.url == null || pick.url.length() == 0) {
                    Toast.makeText(DownloadsActivity.this, pick.label,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (pick.dash) {
                    Downloads.startDash(DownloadsActivity.this, name, pick.url, pick.height,
                            result.pageUrl, result.agent);
                } else if (pick.stream) {
                    Downloads.startHls(DownloadsActivity.this, name, pick.url, pick.audioUrl,
                            result.pageUrl, result.agent);
                } else {
                    Downloads.start(DownloadsActivity.this, pick.url,
                            Sniff.nameWith(name, pick.url), pick.mime, result.pageUrl);
                }
            }
        });
    }

    private void pasteClipboard() {
        String text = clipboardText();
        if (text.length() == 0) {
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        input.setText(text);
        input.setSelection(text.length());
    }

    private String clipboardText() {
        try {
            ClipboardManager manager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (manager == null || !manager.hasPrimaryClip()) {
                return "";
            }
            ClipData clip = manager.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) {
                return "";
            }
            CharSequence text = clip.getItemAt(0).coerceToText(this);
            return text == null ? "" : text.toString().trim();
        } catch (Exception e) {
            return "";
        }
    }

    private String clipboardLink() {
        String text = clipboardText();
        if (text.length() == 0) {
            return "";
        }
        Matcher match = Pattern.compile("(?i)https?://[^\\s]+").matcher(text);
        return match.find() ? match.group() : "";
    }

    private void setBusy(boolean value) {
        busy = value;
        if (findButton != null) {
            findButton.setAlpha(value ? 0.45f : 1f);
            findButton.setEnabled(!value);
        }
    }

    private void showStatus(String text, boolean error) {
        if (status == null) {
            return;
        }
        status.setText(text);
        status.setTextColor(error ? Ui.RED : Ui.TEXT_DIM);
        status.setVisibility(text == null || text.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(
                    Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
        }
    }

    private TextView button(String label, boolean primary) {
        TextView view = Ui.label(this, label, 14f,
                primary ? 0xFFFFFFFF : Ui.TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        view.setBackground(primary
                ? Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f)
                : Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        view.setClickable(true);
        return view;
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

}