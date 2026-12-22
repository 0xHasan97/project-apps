package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;

/**
 * How much room the app holds on the phone: the logo cache, the account photos, the
 * offline toolbox, the temporary files and the downloads, each with a clear action.
 */
public class StorageActivity extends Activity {

    private static final int[] ROWS = {0, 1, 2, 3, 4};

    private LinearLayout content;
    private int paintedTheme;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView[] details = new TextView[ROWS.length];
    private TextView totalLabel;
    private volatile boolean measuring;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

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
        titles.addView(Ui.label(this, R.string.lbl_storage_and_cache, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_space_used_by_the,
                11f, Ui.TEXT_DIM, false));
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
        measure();
    }

    private void rebuild() {
        content.removeAllViews();
        for (int i = 0; i < details.length; i++) {
            details[i] = null;
        }

        LinearLayout top = card("Storage");
        totalLabel = Ui.label(this, R.string.lbl_calculating, 12.5f, Ui.TEXT_DIM, false);
        top.addView(totalLabel);
        content.addView(top);

        LinearLayout card = card("What the app keeps");
        addRow(card, 0, "Site logos", "Site logo cache on this phone", true,
                new Runnable() {
                    @Override
                    public void run() {
                        clearAsync(new Runnable() {
                            @Override
                            public void run() {
                                Icons.clearLogoPack(getApplicationContext());
                            }
                        });
                    }
                });
        addRow(card, 1, "Account photos", "Pictures of the account cards", true,
                new Runnable() {
                    @Override
                    public void run() {
                        clearAsync(new Runnable() {
                            @Override
                            public void run() {
                                Icons.clearAccountsPack(getApplicationContext());
                            }
                        });
                    }
                });
        addRow(card, 2, "Offline Toolbox", "The downloaded tools pack", true,
                new Runnable() {
                    @Override
                    public void run() {
                        clearAsync(new Runnable() {
                            @Override
                            public void run() {
                                OfflineToolbox.deleteInstalled(getApplicationContext());
                            }
                        });
                    }
                });
        addRow(card, 3, "Temporary files", "Web cache, partial downloads and leftovers",
                true, new Runnable() {
                    @Override
                    public void run() {
                        clearAsync(new Runnable() {
                            @Override
                            public void run() {
                                clearTemporary();
                            }
                        });
                    }
                });
        addRow(card, 4, "Downloads", "Files saved to Download/EverythingMoe", false,
                new Runnable() {
                    @Override
                    public void run() {
                        startActivity(new Intent(StorageActivity.this,
                                DownloadsActivity.class));
                    }
                });
        content.addView(card);
        measure();
    }

    private LinearLayout card(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 16);
        card.setLayoutParams(lp);
        if (title != null) {
            card.addView(Ui.label(this, title, 15f, Ui.TEXT, true));
            View gap = new View(this);
            gap.setLayoutParams(new LinearLayout.LayoutParams(1, Ui.dp(this, 8)));
            card.addView(gap);
        }
        return card;
    }

    private void addRow(LinearLayout card, final int which, String title, String subtitle,
                        final boolean clear, final Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.label(this, title, 14f, Ui.TEXT, false));
        TextView detail = Ui.label(this, subtitle, 11f, Ui.TEXT_DIM, false);
        detail.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(detail);
        details[which] = detail;
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView action = Ui.label(this, clear ? "Clear" : "Open", 12f,
                clear ? Ui.ACCENT : Ui.TEXT_DIM, true);
        action.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        action.setClickable(true);
        action.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!clear) {
                    click.run();
                    return;
                }
                confirmClear(which, click);
            }
        });
        row.addView(action);
        card.addView(row);
    }

    private void confirmClear(int which, final Runnable clear) {
        Pop.of(this)
                .heading("Clear " + titleFor(which) + "?")
                .body("This removes the files kept for this part. The app downloads them "
                        + "again when you need them.")
                .action("Clear", Ui.RED, clear)
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private static String titleFor(int which) {
        switch (which) {
            case 0: return "site logos";
            case 1: return "account photos";
            case 2: return "the Offline Toolbox";
            case 3: return "temporary files";
            default: return "downloads";
        }
    }

    private void clearAsync(final Runnable work) {
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                try {
                    work.run();
                } catch (Throwable ignored) {
                }
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing()) {
                            measure();
                        }
                    }
                });
            }
        }).start();
    }

    /** Removes everything in the cache folder except the logo and photo caches. */
    private void clearTemporary() {
        File cache = getCacheDir();
        File[] files = cache == null ? null : cache.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            String name = file.getName();
            if (name.equals("icons") || name.equals("photos")) {
                continue;
            }
            deleteTree(file);
        }
    }

    private void measure() {
        if (measuring) {
            return;
        }
        measuring = true;
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                final long[] sizes = new long[ROWS.length];
                File cache = getCacheDir();
                File logos = new File(cache, "icons");
                File photos = new File(cache, "photos");
                sizes[0] = sizeOf(logos);
                sizes[1] = sizeOf(photos);
                sizes[2] = sizeOf(OfflineToolbox.dir(getApplicationContext()))
                        + sizeOf(new File(getFilesDir(), "toolbox.new"))
                        + sizeOf(new File(cache, "toolbox-web.zip"));
                sizes[3] = Math.max(0, sizeOf(cache) - sizes[0] - sizes[1]);
                File downloads = MediaItem.downloadsFolder(getApplicationContext());
                sizes[4] = downloads == null ? 0 : sizeOf(downloads);
                measuring = false;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        long total = 0;
                        for (int i = 0; i < sizes.length; i++) {
                            total += sizes[i];
                            if (details[i] != null) {
                                String line = subtitleFor(i) + "  \u00b7  " + FileOpen.size(sizes[i]);
                                if (i == 2 && OfflineToolbox.installed(getApplicationContext())) {
                                    line = "Version " + OfflineToolbox.installedVersion(
                                            getApplicationContext()) + "  \u00b7  "
                                            + FileOpen.size(sizes[i]);
                                }
                                details[i].setText(line);
                            }
                        }
                        if (totalLabel != null) {
                            totalLabel.setText("About " + FileOpen.size(total)
                                    + " on this phone in all");
                        }
                    }
                });
            }
        }).start();
    }

    private static String subtitleFor(int which) {
        switch (which) {
            case 0: return "Site logo cache on this phone";
            case 1: return "Pictures of the account cards";
            case 2: return "The downloaded tools pack";
            case 3: return "Web cache, partial downloads and leftovers";
            default: return "Files saved to Download/EverythingMoe";
        }
    }

    private static long sizeOf(File file) {
        if (file == null || !file.exists()) {
            return 0L;
        }
        if (file.isFile()) {
            return file.length();
        }
        File[] children = file.listFiles();
        long total = 0L;
        if (children != null) {
            for (File child : children) {
                total += sizeOf(child);
            }
        }
        return total;
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteTree(child);
                }
            }
        }
        file.delete();
    }
}
