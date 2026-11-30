package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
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

/** App level switches: catalog, blocking, privacy and the version. */
public class SettingsActivity extends Activity {

    private LinearLayout content;
    private View allowRow;
    private boolean notifBlockedShown;

    @Override
    protected void onResume() {
        super.onResume();
        final View row = allowRow;
        if (row != null) {
            row.setVisibility(backgroundAllowed() ? View.GONE : View.VISIBLE);
            row.postDelayed(new Runnable() {
                @Override
                public void run() {
                    row.setVisibility(backgroundAllowed() ? View.GONE : View.VISIBLE);
                }
            }, 700);
        }
        if (content != null && notificationsBlocked() != notifBlockedShown) {
            rebuild();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        root.addView(titleBar());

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
        titles.addView(Ui.label(this, "Content, blocking and privacy", 11f, Ui.TEXT_DIM, false));
        bar.addView(titles);
        return bar;
    }

    private void rebuild() {
        content.removeAllViews();
        addContentCard();
        addBlockingCard();
        addBrowserCard();
        addPlaybackCard();
        addDownloadsCard();
        addUpdatesCard();
        addPrivacyCard();
        addAboutCard();
    }

    private LinearLayout card(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 10));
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

    private View note(String text) {
        TextView view = Ui.label(this, text, 11f, Ui.TEXT_DIM, false);
        view.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        return view;
    }

    private View actionRow(String title, String subtitle, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        row.addView(Ui.label(this, title, 14f, Ui.TEXT, false));
        TextView sub = Ui.label(this, subtitle, 11f, Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 2), 0, 0);
        row.addView(sub);
        if (listener != null) {
            row.setOnClickListener(listener);
            row.setClickable(true);
        }
        return row;
    }

    private void addContentCard() {
        LinearLayout card = card("Catalog");

        Switch toggle = new Switch(this);
        toggle.setText("Show NSFW sections");
        toggle.setTextColor(Ui.TEXT);
        toggle.setTextSize(14f);
        toggle.setChecked(Extras.nsfwEnabled(this));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Extras.setNsfwEnabled(SettingsActivity.this, isChecked);
                rebuild();
            }
        });
        card.addView(toggle);

        card.addView(note("Off: 1009 sites in 26 categories. On: 1150 sites in 28 categories, "
                + "adding Hentai Streaming (47), Hentai Reading (55) and 39 adult entries inside "
                + "Manhwa, Games, Imageboards, Download, AMV and Forums. The Home counter and "
                + "search follow this switch, like the NSFW button on everythingmoe.com."));

        content.addView(card);
    }

    private void addBlockingCard() {
        LinearLayout card = card("Blocking");

        Switch toggle = new Switch(this);
        toggle.setText("Block ads and trackers");
        toggle.setTextColor(Ui.TEXT);
        toggle.setTextSize(14f);
        toggle.setChecked(Extras.adBlockEnabled(this));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Extras.setAdBlockEnabled(SettingsActivity.this, isChecked);
                Extras.bumpVersion(SettingsActivity.this);
                Blocker.warmUp(getApplicationContext());
            }
        });
        card.addView(toggle);

        String stats;
        if (Blocker.ready()) {
            stats = Blocker.adHosts() + " ad hosts, " + Blocker.trackerHosts() + " tracker hosts. ";
        } else {
            stats = "Loading filter lists. ";
        }
        card.addView(note(stats + "Custom rules, per-site exceptions and userscripts live in "
                + "Extensions."));

        card.addView(actionRow("Extensions", "Filter rules, custom lists and userscripts",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this,
                                ExtensionsActivity.class));
                    }
                }));

        content.addView(card);
    }

    private void addBrowserCard() {
        LinearLayout card = card("Browser");

        Switch toggle = new Switch(this);
        toggle.setText("Full screen status bar");
        toggle.setTextColor(Ui.TEXT);
        toggle.setTextSize(14f);
        toggle.setChecked(Extras.fullScreenBar(this));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Extras.setFullScreenBar(SettingsActivity.this, isChecked);
            }
        });
        card.addView(toggle);
        card.addView(note("Off (default): a frosted glass band sits over the top of the page, "
                + "the page is blurred behind it and the icons stay readable. On: no band at "
                + "all, the page runs to the very top. The page menu toggles the same switch."));

        content.addView(card);
    }

    private void addPlaybackCard() {
        LinearLayout card = card("Playback");

        Switch pip = new Switch(this);
        pip.setText("Picture-in-picture");
        pip.setTextColor(Ui.TEXT);
        pip.setTextSize(14f);
        pip.setChecked(Extras.pipEnabled(this));
        if (android.os.Build.VERSION.SDK_INT < 26) {
            pip.setEnabled(false);
        } else {
            pip.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                    Extras.setPipEnabled(SettingsActivity.this, isChecked);
                }
            });
        }
        card.addView(pip);
        card.addView(note("Leave the app while a video is playing and the video fills a "
                + "floating window that keeps playing, even while you resize or rotate it. "
                + "Needs Android 8 or newer."));

        Switch background = new Switch(this);
        background.setText("Play in background");
        background.setTextColor(Ui.TEXT);
        background.setTextSize(14f);
        background.setChecked(Extras.backgroundPlayback(this));
        background.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Extras.setBackgroundPlayback(SettingsActivity.this, isChecked);
                if (isChecked) {
                    requestNotificationPermission();
                    requestBackgroundPermission();
                }
                rebuild();
            }
        });
        card.addView(background);

        allowRow = null;
        if (Extras.backgroundPlayback(this) && !backgroundAllowed()) {
            allowRow = actionRow("Allow background running",
                    "Android may stop the page once the app is off screen. Tap to turn off "
                            + "battery optimisation for EverythingMoe",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            requestBackgroundPermission();
                        }
                    });
            card.addView(allowRow);
        }

        card.addView(note("On: turns off Android's battery optimisation for the app and shows a "
                + "notification that keeps the page alive while the app is off screen. Phones "
                + "with their own manager (Realme, Xiaomi, Samsung) also need \"allow background "
                + "activity\" or \"auto-start\" there; this switch cannot change those. Video "
                + "still needs Picture-in-picture to stay visible, and both switches work "
                + "independently."));

        notifBlockedShown = notificationsBlocked();
        if (notifBlockedShown) {
            card.addView(actionRow("Allow notifications",
                    "The notification on the lock screen and in the shade stays hidden until "
                            + "notifications are allowed for EverythingMoe. Tap to ask again, "
                            + "or to open the system switch when Android no longer asks",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            askNotificationPermission();
                        }
                    }));
        }

        if (android.os.Build.VERSION.SDK_INT >= 26) {
            card.addView(actionRow("Picture-in-picture settings",
                    "Opens the system screen if floating video is blocked for this app",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            try {
                                startActivity(new Intent(
                                        "android.settings.PICTURE_IN_PICTURE_SETTINGS",
                                        android.net.Uri.parse("package:" + getPackageName())));
                            } catch (Exception ignored) {
                            }
                        }
                    }));
        }

        content.addView(card);
    }

    private boolean backgroundAllowed() {
        if (android.os.Build.VERSION.SDK_INT < 23) {
            return true;
        }
        android.os.PowerManager power =
                (android.os.PowerManager) getSystemService(POWER_SERVICE);
        return power != null && power.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void requestBackgroundPermission() {
        if (backgroundAllowed()) {
            Toast.makeText(this, "Background running is already allowed in Android settings",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent intent = new Intent(
                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception first) {
            try {
                startActivity(new Intent(
                        android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    private void requestNotificationPermission() {
        if (notificationsBlocked()) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2001);
        }
    }

    private boolean notificationsBlocked() {
        return android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Android only shows its own dialog while the app has not been turned down twice, and
     * after that the switch lives in the system notification screen.
     */
    private void askNotificationPermission() {
        if (!notificationsBlocked()) {
            Toast.makeText(this, "Notifications are already allowed", Toast.LENGTH_SHORT).show();
            return;
        }
        // The dialog comes up while Android still allows it; once it is used up this call
        // answers straight away and the result opens the system switch instead.
        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2001);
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
            Toast.makeText(this, "Notifications are allowed", Toast.LENGTH_SHORT).show();
        }
        rebuild();
    }

    private void addDownloadsCard() {
        LinearLayout card = card("Downloads");

        int active = Downloads.activeCount();
        String subtitle = active > 0
                ? active + (active == 1 ? " file downloading" : " files downloading")
                : "Saved to " + Downloads.folderLabel(this);
        card.addView(actionRow("Download manager", subtitle,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, DownloadsActivity.class));
                    }
                }));

        card.addView(note("Download buttons on pages are saved by the app, with progress, "
                + "cancel and open. Pick any folder on the phone in the download manager; "
                + "without one, files land in the phone Downloads folder."));

        content.addView(card);
    }

    private void addUpdatesCard() {
        LinearLayout card = card("App updates");

        Switch auto = new Switch(this);
        auto.setText("Install updates automatically");
        auto.setTextColor(Ui.TEXT);
        auto.setTextSize(14f);
        auto.setChecked(AppUpdater.autoUpdate(this));
        auto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                AppUpdater.setAutoUpdate(SettingsActivity.this, isChecked);
                if (isChecked) {
                    AppUpdater.check(SettingsActivity.this, false, null);
                }
            }
        });
        card.addView(auto);
        card.addView(note("Checks the GitHub releases page, downloads the new APK and opens "
                + "the Android installer. Android asks once for permission to install apps "
                + "from EverythingMoe."));

        card.addView(actionRow("Check for updates",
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

        card.addView(actionRow("Installs from this app",
                AppUpdater.canInstall(this)
                        ? "Allowed by Android"
                        : "Blocked; tap to allow the update installer",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AppUpdater.openInstallPermission(SettingsActivity.this);
                    }
                }));

        content.addView(card);
    }

    private void addPrivacyCard() {
        LinearLayout card = card("Privacy");

        card.addView(actionRow("Clear cookies and site data",
                "Signs you out everywhere; the directory and its settings stay",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmClearData();
                    }
                }));

        card.addView(actionRow("Reset app settings",
                "Blocking, custom rules, switches and the NSFW choice return to defaults",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmReset();
                    }
                }));

        content.addView(card);
    }

    private void addAboutCard() {
        LinearLayout card = card("About");

        String version = "1.15";
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (info.versionName != null) {
                version = info.versionName;
            }
        } catch (Exception e) {
            // Keep the fallback label when the package manager cannot answer.
        }

        card.addView(actionRow("EverythingMoe " + version,
                Catalog.totalSites(this, Extras.nsfwEnabled(this)) + " sites in "
                        + Catalog.sections(this, Extras.nsfwEnabled(this)).size()
                        + " categories",
                null));

        card.addView(actionRow("everythingmoe.com",
                "The directory this app reads its catalog from",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openUrl("https://everythingmoe.com/");
                    }
                }));

        card.addView(actionRow("Source code and releases",
                "github.com/0xHasan97/project-apps",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openUrl("https://github.com/0xHasan97/project-apps");
                    }
                }));

        content.addView(card);
    }

    private void openUrl(String url) {
        Intent intent = new Intent(this, BrowserActivity.class);
        intent.putExtra(BrowserActivity.EXTRA_URL, url);
        startActivity(intent);
    }

    private void confirmClearData() {
        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
