package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebViewDatabase;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** App level switches, grouped into the sections they belong to. */
public class SettingsActivity extends Activity {

    private LinearLayout content;
    private boolean notifBlockedShown;
    private int statsTries;

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        if (content != null && notificationsBlocked() != notifBlockedShown) {
            rebuild();
        }
    }

    /** The theme this screen was drawn with, so a change can rebuild it. */
    private int paintedTheme;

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

        root.addView(titleBar());

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 0), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        SystemBars.install(this, root);
        Blocker.warmUp(getApplicationContext());
        rebuild();
    }

    private View titleBar() {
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
        titles.addView(Ui.label(this, "Settings", 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "Every switch, in the section it belongs to", 11f,
                Ui.TEXT_DIM, false));
        bar.addView(titles);
        return bar;
    }

    private void rebuild() {
        content.removeAllViews();
        addAppearanceSection();
        addCatalogSection();
        addBrowserSection();
        addBlockingSection();
        addPlaybackSection();
        addDownloadsSection();
        addUpdatesSection();
        addPrivacySection();
        addAboutSection();
    }

    private void section(String title) {
        TextView label = Ui.label(this, title.toUpperCase(), 11f, Ui.TEXT_DIM, true);
        label.setLetterSpacing(0.14f);
        label.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 8));
        content.addView(label);
    }

    /** One box per section: rows inside it, a hairline between them. */
    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(lp);
        content.addView(card);
        return card;
    }

    private void row(LinearLayout card, View row) {
        if (card.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(Ui.STROKE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.leftMargin = Ui.dp(this, 16);
            lp.rightMargin = Ui.dp(this, 16);
            card.addView(line, lp);
        }
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Title and subtitle on the left, the switch on the right, the whole row toggles it. */
    private View switchRow(String title, String subtitle, boolean checked, boolean enabled,
                           CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 11), Ui.dp(this, 10), Ui.dp(this, 11));

        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(Ui.label(this, title, 14f, Ui.TEXT, false));
        if (subtitle != null) {
            TextView sub = Ui.label(this, subtitle, 11f, Ui.TEXT_DIM, false);
            sub.setPadding(0, Ui.dp(this, 3), 0, 0);
            block.addView(sub);
        }
        row.addView(block, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Switch toggle = new Switch(this);
        toggle.setShowText(false);
        Ui.styleSwitch(toggle);
        toggle.setChecked(checked);
        toggle.setEnabled(enabled);
        toggle.setOnCheckedChangeListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 8);
        row.addView(toggle, lp);

        if (!enabled) {
            block.setAlpha(0.45f);
            toggle.setAlpha(0.35f);
            return row;
        }
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle.setChecked(!toggle.isChecked());
            }
        });
        row.setClickable(true);
        return row;
    }

    private View linkRow(String title, String subtitle, View.OnClickListener listener) {
        LinearLayout row = rowWithText(title, subtitle);
        TextView arrow = Ui.label(this, "\u203A", 20f, Ui.TEXT_DIM, false);
        row.addView(arrow);
        row.setOnClickListener(listener);
        row.setClickable(true);
        return row;
    }

    private View textRow(String title, String subtitle) {
        return rowWithText(title, subtitle);
    }

    private LinearLayout rowWithText(String title, String subtitle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));

        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(Ui.label(this, title, 14f, Ui.TEXT, false));
        if (subtitle != null) {
            TextView sub = Ui.label(this, subtitle, 11f, Ui.TEXT_DIM, false);
            sub.setPadding(0, Ui.dp(this, 3), 0, 0);
            block.addView(sub);
        }
        row.addView(block, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void addAppearanceSection() {
        section("Appearance");
        LinearLayout card = card();
        row(card, linkRow("Theme manager",
                Themes.name(Themes.current(this)) + " is in use",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, ThemesActivity.class));
                    }
                }));
    }


    private void addCatalogSection() {
        section("Catalog");
        LinearLayout card = card();
        row(card, switchRow("Show NSFW sections",
                Catalog.totalSites(this, true) + " sites in "
                        + Catalog.sections(this, true).size() + " categories instead of "
                        + Catalog.totalSites(this, false) + " in "
                        + Catalog.sections(this, false).size(),
                Extras.nsfwEnabled(this), true,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setNsfwEnabled(SettingsActivity.this, isChecked);
                        rebuild();
                    }
                }));
        row(card, linkRow("Download site logos",
                "Every site's own icon, so the grids open sharp and at once",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        downloadLogos();
                    }
                }));
    }

    /**
     * The whole catalogue is walked once, so every grid after it draws its icons from disk
     * instead of asking each site as the row scrolls into view.
     */
    private void downloadLogos() {
        java.util.List<Catalog.Site> sites = Catalog.allSites(this, Extras.nsfwEnabled(this));
        final int total = sites.size();
        final java.util.List<String[]> items = new java.util.ArrayList<String[]>(total);
        for (Catalog.Site site : sites) {
            items.add(new String[]{site.url, site.iconUrl});
        }

        final android.widget.ProgressBar bar =
                new android.widget.ProgressBar(this, null,
                        android.R.attr.progressBarStyleHorizontal);
        bar.setMax(total);
        bar.setProgress(0);
        final TextView status = Ui.label(this, "0 of " + total + " logos", 13f, Ui.TEXT, false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 6));
        box.addView(status);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barParams.topMargin = Ui.dp(this, 14);
        box.addView(bar, barParams);

        final AlertDialog dialog = new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Download site logos")
                .setView(box)
                .setNegativeButton("Close", null)
                .create();
        final java.util.concurrent.atomic.AtomicBoolean stop =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                stop.set(true);
            }
        });
        dialog.show();
        final int[] ready = new int[]{0};
        final String[] note = new String[]{null};
        Icons.fillAll(getApplicationContext(), items, stop, new Icons.Progress() {
            @Override
            public void onProgress(int done, int count) {
                ready[0] = done;
                if (count > 0) {
                    bar.setMax(count);
                }
                bar.setProgress(done);
                if (dialog.isShowing()) {
                    status.setText(done + " of " + (count > 0 ? count : total) + " logos");
                }
            }

            @Override
            public void onStage(String label) {
                if (dialog.isShowing()) {
                    note[0] = label;
                    status.setText(label);
                }
            }

            @Override
            public void onDone() {
                if (!dialog.isShowing()) {
                    return;
                }
                bar.setProgress(bar.getMax());
                // A pack that was already complete answers with its own line, so the press
                // says so rather than looking like a download that has just finished.
                if (note[0] != null && note[0].startsWith("All ")) {
                    status.setText(note[0]);
                } else {
                    status.setText(ready[0] + " logos ready");
                }
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText("Done");
            }
        });
    }

    private void addBrowserSection() {
        section("Browser");
        LinearLayout card = card();
        row(card, switchRow("Full screen status bar",
                "No band over the page, which runs to the very top",
                Extras.fullScreenBar(this), true,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setFullScreenBar(SettingsActivity.this, isChecked);
                    }
                }));
    }

    private void addBlockingSection() {
        section("Blocking");
        LinearLayout card = card();
        String stats;
        if (!Blocker.ready()) {
            stats = "Loading filter lists";
        } else if (Extras.aggressive(this)) {
            stats = Blocker.adHosts() + " ad hosts, " + Blocker.trackerHosts() + " tracker hosts";
        } else {
            stats = Blocker.adHosts() + " ad hosts";
        }
        row(card, switchRow("Block ads and trackers", stats, Extras.adBlockEnabled(this), true,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setAdBlockEnabled(SettingsActivity.this, isChecked);
                        Extras.bumpVersion(SettingsActivity.this);
                        Blocker.warmUp(getApplicationContext());
                    }
                }));
        if (Blocker.ready()) {
            statsTries = 0;
        } else if (statsTries < 8) {
            // The lists load in the background; the counts replace the placeholder when ready.
            statsTries++;
            content.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing()) {
                        rebuild();
                    }
                }
            }, 700);
        }
        row(card, linkRow("Extensions", "Filter rules, custom lists and userscripts",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this,
                                ExtensionsActivity.class));
                    }
                }));
    }

    private void addPlaybackSection() {
        section("Playback");
        LinearLayout card = card();
        boolean pipAvailable = android.os.Build.VERSION.SDK_INT >= 26;
        row(card, switchRow("Picture-in-picture",
                pipAvailable
                        ? "Leaving the app shrinks the playing video into a floating window"
                        : "Needs Android 8 or newer",
                Extras.pipEnabled(this), pipAvailable,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setPipEnabled(SettingsActivity.this, isChecked);
                    }
                }));

        row(card, switchRow("Allow notifications",
                "Keeps the page playing off screen, with play and pause in the shade",
                Extras.backgroundPlayback(this), true,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        if (!isChecked) {
                            // Only Android can revoke a permission, so off hands over to it.
                            Extras.setBackgroundPlayback(SettingsActivity.this, false);
                            openNotificationSettings();
                        } else if (Extras.notificationsAllowed(SettingsActivity.this)) {
                            Extras.setBackgroundPlayback(SettingsActivity.this, true);
                        } else {
                            requestPermissions(
                                    new String[]{"android.permission.POST_NOTIFICATIONS"},
                                    2001);
                        }
                        rebuild();
                    }
                }));
        notifBlockedShown = notificationsBlocked();

        if (pipAvailable) {
            row(card, linkRow("Picture-in-picture settings",
                    "The system screen, if floating video is blocked for this app",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            try {
                                startActivity(new Intent(
                                        "android.settings.PICTURE_IN_PICTURE_SETTINGS",
                                        Uri.parse("package:" + getPackageName())));
                            } catch (Exception ignored) {
                            }
                        }
                    }));
        }
    }

    private boolean notificationsBlocked() {
        return android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void openNotificationSettings() {
        try {
            Intent intent = new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
            intent.putExtra("android.provider.extra.APP_PACKAGE", getPackageName());
            startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != 2001) {
            return;
        }
        if (notificationsBlocked()) {
            Toast.makeText(this, "Notifications stay off; the system switch opens next",
                    Toast.LENGTH_LONG).show();
            openNotificationSettings();
        } else {
            Extras.setBackgroundPlayback(this, true);
            Toast.makeText(this, "Notifications are allowed", Toast.LENGTH_SHORT).show();
        }
        rebuild();
    }

    private void addDownloadsSection() {
        section("Downloads");
        LinearLayout card = card();
        int active = Downloads.activeCount();
        String subtitle = active > 0
                ? active + (active == 1 ? " file downloading" : " files downloading")
                : "Saved to " + Downloads.folderLabel(this);
        row(card, linkRow("Download manager", subtitle,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this,
                                DownloadsActivity.class));
                    }
                }));
    }

    private void addUpdatesSection() {
        section("Updates");
        LinearLayout card = card();
        row(card, switchRow("Install updates automatically",
                "Downloads the new APK and opens the Android installer",
                AppUpdater.autoUpdate(this), true,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        AppUpdater.setAutoUpdate(SettingsActivity.this, isChecked);
                        if (isChecked) {
                            AppUpdater.check(SettingsActivity.this, false, null);
                        }
                    }
                }));

        row(card, linkRow("Check for updates",
                "EverythingMoe " + AppUpdater.currentVersion(this) + " \u00b7 "
                        + AppUpdater.lastCheckedLabel(this),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AppUpdater.check(SettingsActivity.this, false,
                                new AppUpdater.Listener() {
                                    @Override
                                    public void onResult(String message) {
                                        rebuild();
                                    }
                                });
                    }
                }));

        row(card, linkRow("Installs from this app",
                AppUpdater.canInstall(this)
                        ? "Allowed by Android"
                        : "Blocked; tap to allow the update installer",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AppUpdater.openInstallPermission(SettingsActivity.this);
                    }
                }));
    }

    private void addPrivacySection() {
        section("Privacy");
        LinearLayout card = card();
        row(card, linkRow("Clear cookies and site data",
                "Signs you out everywhere; the directory and its settings stay",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmClearData();
                    }
                }));
        row(card, linkRow("Reset app settings",
                "Every switch and custom rule goes back to its default",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmReset();
                    }
                }));
    }

    private void addAboutSection() {
        section("About");
        LinearLayout card = card();

        String version = "1.15";
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (info.versionName != null) {
                version = info.versionName;
            }
        } catch (Exception e) {
            // Keep the fallback label when the package manager cannot answer.
        }

        row(card, textRow("EverythingMoe " + version,
                Catalog.totalSites(this, Extras.nsfwEnabled(this)) + " sites in "
                        + Catalog.sections(this, Extras.nsfwEnabled(this)).size()
                        + " categories"));

        row(card, linkRow("everythingmoe.com",
                "The directory this app reads its catalog from",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openUrl("https://everythingmoe.com/");
                    }
                }));

        row(card, linkRow("Source code and releases",
                "github.com/0xHasan97/project-apps",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openUrl("https://github.com/0xHasan97/project-apps");
                    }
                }));
    }

    private void openUrl(String url) {
        Intent intent = new Intent(this, BrowserActivity.class);
        intent.putExtra(BrowserActivity.EXTRA_URL, url);
        startActivity(intent);
    }

    private void confirmClearData() {
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Clear cookies and site data")
                .setMessage("Every site signs out and forgets its settings. The directory, "
                        + "your NSFW choice and your extensions are not touched.")
                .setPositiveButton("Clear", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        clearSiteData();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @SuppressWarnings("deprecation")
    private void clearSiteData() {
        CookieManager cookies = CookieManager.getInstance();
        cookies.removeAllCookies(null);
        cookies.flush();
        WebStorage.getInstance().deleteAllData();
        WebViewDatabase database = WebViewDatabase.getInstance(this);
        database.clearFormData();
        database.clearHttpAuthUsernamePassword();
        deleteTree(getCacheDir());
        Toast.makeText(this, "Cookies and site data cleared", Toast.LENGTH_SHORT).show();
    }

    private void confirmReset() {
        new AlertDialog.Builder(Ui.dialog(this))
                .setTitle("Reset app settings")
                .setMessage("Userscripts are kept as files; every switch and custom rule "
                        + "goes back to its default.")
                .setPositiveButton("Reset", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Extras.prefs(SettingsActivity.this).edit().clear().apply();
                        Blocker.warmUp(getApplicationContext());
                        rebuild();
                        Toast.makeText(SettingsActivity.this, "Settings reset",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private int deleteTree(File file) {
        if (file == null || !file.exists()) {
            return 0;
        }
        if (file.isFile()) {
            return file.delete() ? 1 : 0;
        }
        File[] children = file.listFiles();
        int removed = 0;
        if (children != null) {
            for (File child : children) {
                removed += deleteTree(child);
            }
        }
        file.delete();
        return removed;
    }
}