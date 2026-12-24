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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

/** App level switches, grouped into the sections they belong to. */
public class SettingsActivity extends Activity {

    private LinearLayout content;
    private boolean notifBlockedShown;
    /** The profile this screen drew, so a change on its own screen repaints the row. */
    private int paintedProfile;

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        if (content != null && (notificationsBlocked() != notifBlockedShown
                || paintedProfile != Profiles.version(this))) {
            rebuild();
        }
        GooglePhoto.refresh(this, new Runnable() {
            @Override
            public void run() {
                if (!isFinishing()) {
                    rebuild();
                }
            }
        });
    }

    /** The theme this screen was drawn with, so a change can rebuild it. */
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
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
        titles.addView(Ui.label(this, R.string.lbl_settings, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_every_switch_in_the, 11f,
                Ui.TEXT_DIM, false));
        bar.addView(titles);
        return bar;
    }

    private void rebuild() {
        content.removeAllViews();
        paintedProfile = Profiles.version(this);
        addProfileSection();
        addAppearanceSection();
        addBrowserSection();
        addToolsSection();
        addPlaybackSection();
        addSecuritySection();
        addBackupSection();
        addDownloadsSection();
        addStorageSection();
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
        TextView arrow = Ui.label(this, R.string.lbl_sym_203a, 20f, Ui.TEXT_DIM, false);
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


    @Override
    protected void onStop() {
        super.onStop();
        Sync.autosave(this);
        DriveSync.autosave(this);
    }

    private void addProfileSection() {
        section("Profile");
        LinearLayout card = card();
        row(card, profileRow());
        row(card, googlePasswordsRow());
    }

    /**
     * The passwords are Google's, so the row says where they are rather than implying
     * this app holds a copy. Without an account it already says what the screen will.
     */
    private View googlePasswordsRow() {
        boolean connected = Profiles.googleConnected(this);
        return linkRow("Google Password Manager",
                connected
                        ? "Saved in " + Profiles.googleEmail(this) + " \u00b7 shown by Google"
                        : "No passwords here \u00b7 connect a Google account",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this,
                                GooglePasswordsActivity.class));
                    }
                });
    }

    /**
     * The profile as the row that opens it: the same circle the screen inside shows,
     * the name, and the two things that can be done from here.
     */
    private View profileRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));

        int size = Ui.dp(this, 46);
        ImageView photo = new ImageView(this);
        photo.setImageBitmap(Profiles.avatar(this, size));
        photo.setScaleType(ImageView.ScaleType.FIT_XY);
        row.addView(photo, new LinearLayout.LayoutParams(size, size));

        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(Ui.dp(this, 14), 0, 0, 0);
        block.addView(Ui.label(this, Profiles.name(this), 16f, Ui.TEXT, true));

        boolean connected = Profiles.googleConnected(this);
        TextView kind = Ui.label(this, connected
                ? "Google account \u00b7 " + Profiles.googleEmail(this)
                : "Personal profile", 11.5f, Ui.TEXT_DIM, false);
        kind.setPadding(0, Ui.dp(this, 3), 0, 0);
        block.addView(kind);

        TextView hint = Ui.label(this, connected
                ? "Edit profile \u00b7 Google connected"
                : "Edit profile \u00b7 Connect Google", 11f, Ui.HINT, false);
        hint.setPadding(0, Ui.dp(this, 3), 0, 0);
        block.addView(hint);

        row.addView(block, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Ui.label(this, R.string.lbl_sym_203a, 20f, Ui.TEXT_DIM, false));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, ProfileActivity.class));
            }
        });
        row.setClickable(true);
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
        boolean you = android.os.Build.VERSION.SDK_INT >= 31;
        row(card, switchRow("Material You accent",
                you ? "Uses the phone wallpaper accent colour"
                        : "Needs Android 12 or newer; keeps the blue accent",
                you && Extras.materialYou(this), you,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setMaterialYou(SettingsActivity.this, isChecked);
                        recreate();
                    }
                }));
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
        boolean glassAvailable = Glass.available();
        row(card, switchRow("Glass blur on popups",
                glassAvailable
                        ? "Blurs the screen behind popup cards and gives the player bars a frosted plate"
                        : "Needs Android 12 or newer; popups keep the flat colour",
                glassAvailable && Extras.glassOn(this), glassAvailable,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setGlassOn(SettingsActivity.this, isChecked);
                    }
                }));
    }

    /**
     * Tools: the settings row is only the door. Blocking, the lists, extensions and
     * userscripts all live inside the tool manager now.
     */
    private void addToolsSection() {
        section("Tools");
        LinearLayout card = card();
        row(card, linkRow("Tool manager", "Private DNS & VPN, ads & trackers, extensions, "
                        + "userscripts, tools and the offline toolbox, each in its own window",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this,
                                ToolManagerActivity.class));
                    }
                }));
        row(card, linkRow("Diagnostics & command palette",
                "App health, catalog audit, storage breakdown and a quick jump to any screen",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this,
                                DiagnosticsActivity.class));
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

    private void addBackupSection() {
        section("Backup");
        LinearLayout card = card();
        row(card, linkRow("Backup & sync",
                Sync.linked(this)
                        ? "Automatic to " + Sync.name(this)
                        : "Encrypted file, on this phone or Google Drive",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, BackupActivity.class));
                    }
                }));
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
        row(card, linkRow("Send files over Wi-Fi",
                "Open a small page on this Wi-Fi to move files to a computer or another phone",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this,
                                WifiShareActivity.class));
                    }
                }));
        row(card, switchRow("Download on Wi-Fi only",
                "Downloads wait while mobile data is on and start again when Wi-Fi returns",
                Extras.wifiOnly(this), true,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setWifiOnly(SettingsActivity.this, isChecked);
                    }
                }));
        int downLimit = Extras.torrentDownLimit(this);
        row(card, linkRow("Torrent download limit",
                downLimit > 0 ? downLimit + " KB/s" : "No limit",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Menus.prompt(SettingsActivity.this, "Torrent download limit",
                                "KB/s (0 for no limit)",
                                String.valueOf(Extras.torrentDownLimit(SettingsActivity.this)),
                                "Save", new Menus.Text() {
                                    @Override
                                    public void done(String value) {
                                        int parsed = parseWhole(value);
                                        if (parsed < 0) {
                                            Toast.makeText(SettingsActivity.this,
                                                    "Enter a number, 0 or more",
                                                    Toast.LENGTH_SHORT).show();
                                            return;
                                        }
                                        Extras.setTorrentDownLimit(SettingsActivity.this, parsed);
                                        rebuild();
                                    }
                                });
                    }
                }));
        int upLimit = Extras.torrentUpLimit(this);
        row(card, linkRow("Torrent upload limit",
                upLimit > 0 ? upLimit + " KB/s" : "No limit",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Menus.prompt(SettingsActivity.this, "Torrent upload limit",
                                "KB/s (0 for no limit)",
                                String.valueOf(Extras.torrentUpLimit(SettingsActivity.this)),
                                "Save", new Menus.Text() {
                                    @Override
                                    public void done(String value) {
                                        int parsed = parseWhole(value);
                                        if (parsed < 0) {
                                            Toast.makeText(SettingsActivity.this,
                                                    "Enter a number, 0 or more",
                                                    Toast.LENGTH_SHORT).show();
                                            return;
                                        }
                                        Extras.setTorrentUpLimit(SettingsActivity.this, parsed);
                                        rebuild();
                                    }
                                });
                    }
                }));
        int seed = Extras.torrentSeedMinutes(this);
        row(card, linkRow("Seed after download",
                seed > 0 ? "Keep seeding for " + seed + " minutes"
                        : "Off - the torrent stops when it finishes",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Menus.prompt(SettingsActivity.this, "Seed after download",
                                "Minutes (0 turns seeding off)",
                                String.valueOf(Extras.torrentSeedMinutes(SettingsActivity.this)),
                                "Save", new Menus.Text() {
                                    @Override
                                    public void done(String value) {
                                        int parsed = parseWhole(value);
                                        if (parsed < 0) {
                                            Toast.makeText(SettingsActivity.this,
                                                    "Enter a number, 0 or more",
                                                    Toast.LENGTH_SHORT).show();
                                            return;
                                        }
                                        Extras.setTorrentSeedMinutes(SettingsActivity.this, parsed);
                                        rebuild();
                                    }
                                });
                    }
                }));
    }

    /** Reads a whole number typed by the user; -1 means it is not a number. */
    private static int parseWhole(String value) {
        try {
            int parsed = Integer.parseInt(value == null ? "" : value.trim());
            return parsed < 0 ? -1 : parsed;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void addStorageSection() {
        section("Storage");
        LinearLayout card = card();
        row(card, linkRow("Storage and cache",
                "Space used by logos, account photos, the Offline Toolbox and temporary files",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, StorageActivity.class));
                    }
                }));
    }

    private void addUpdatesSection() {
        section("Updates");
        LinearLayout card = card();
        final String newer = AppUpdater.availableVersion(this);
        row(card, linkRow(Brand.appName(this) + " " + AppUpdater.currentVersion(this),
                AppUpdater.buildName(this) + (newer.length() > 0
                        ? " \u00b7 New version " + newer + " is available - tap to update"
                        : " \u00b7 Up to date"),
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
                AppUpdater.buildName(this) + " \u00b7 " + Brand.appName(this) + " "
                        + AppUpdater.currentVersion(this) + " \u00b7 "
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

    /**
     * The app's own lock, in one place: what is switched on, the method in use, and
     * the two ways to set it. Every line says what is true now, never what could be.
     */
        /**
     * The app's own lock, in one place: what is switched on, the method in use, and
     * the two ways to set it. Every line says what is true now, never what could be.
     */
    private void addSecuritySection() {
        section("App security");
        LinearLayout card = card();
        boolean locked = Security.enabled(this);
        row(card, lockRow("App lock",
                locked ? Security.methodName(this) + ", asked again after "
                        + Security.delayName(this).toLowerCase(Locale.US)
                        : "Off - the app opens straight to the directory",
                locked));
        // The two ways in are only ever made while the lock is being turned on, so a
        // line with no method behind it is not a lock at all: the pill stays "Off".
        boolean pinInUse = locked && (Security.method(this) == Security.PIN
                || Security.method(this) == Security.FINGERPRINT_PIN);
        boolean patternInUse = locked && (Security.method(this) == Security.PATTERN
                || Security.method(this) == Security.FINGERPRINT_PATTERN);
        row(card, securityRow("Pattern lock",
                Security.hasPattern(this)
                        ? (patternInUse ? "Drawn when the app opens"
                                : "Saved, not the lock in use")
                        : "Off - a pattern is made when the lock is turned on",
                patternInUse));
        row(card, securityRow("PIN protection",
                Security.hasPin(this)
                        ? (pinInUse ? "Asked, " + Security.pinLength(this) + " digits"
                                : "Saved, not the lock in use")
                        : "Off - a PIN is made when the lock is turned on",
                pinInUse));
        row(card, securityRow("Fingerprint",
                Biometrics.supported(this)
                        ? (Biometrics.inUse(this)
                                ? "The phone's own sheet, with "
                                        + (Security.hasPattern(this) ? "the pattern"
                                                : "the PIN") + " as the way back"
                                : "Available, not in use")
                        : Biometrics.reason(this),
                Security.usesFingerprint(this)));
        row(card, linkRow("Lock settings",
                "Turning it on, the wait before the lock, the recovery code",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(SettingsActivity.this, AppLockActivity.class));
                    }
                }));
    }
    /**
     * The one switch of the section. It does not flip here - the lock screen picks the
     * method and confirms it - so the row opens the lock screen and the switch shows
     * what is true now.
     */
    private View lockRow(String title, String subtitle, boolean on) {
        LinearLayout line = rowWithText(title, subtitle);
        Switch toggle = new Switch(this);
        toggle.setShowText(false);
        Ui.styleSwitch(toggle);
        toggle.setChecked(on);
        toggle.setClickable(false);
        toggle.setFocusable(false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = Ui.dp(this, 10);
        line.addView(toggle, params);
        line.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, AppLockActivity.class));
            }
        });
        return line;
    }

    /** A row whose state sits on the right as a pill, and that opens the lock screen. */
    private View securityRow(String title, String subtitle, boolean on) {
        LinearLayout line = rowWithText(title, subtitle);
        TextView pill = Ui.label(this, on ? "On" : "Off", 10.5f,
                on ? Ui.ON_ACCENT : Ui.TEXT_DIM, true);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        pill.setBackground(Ui.rounded(this, on ? Ui.ACCENT : Ui.SURFACE_ALT,
                on ? Ui.ACCENT : Ui.STROKE, 9f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = Ui.dp(this, 10);
        params.rightMargin = Ui.dp(this, 4);
        line.addView(pill, params);
        line.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, AppLockActivity.class));
            }
        });
        return line;
    }

    private void addPrivacySection() {
        section("Privacy");
        LinearLayout card = card();
        row(card, switchRow("Block screenshots",
                "Browser, players and the toolbox hide their content from screenshots and recent apps",
                Extras.secureScreens(this), true,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setSecureScreens(SettingsActivity.this, isChecked);
                    }
                }));
        row(card, switchRow("All files access",
                "Opt-in: lets the Files screens browse every folder. Off means Android's system folder picker is used instead",
                Extras.allFilesEnabled(this), true,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setAllFilesEnabled(SettingsActivity.this, isChecked);
                        if (isChecked) {
                            AllFiles.ask(SettingsActivity.this);
                        }
                    }
                }));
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

        row(card, textRow(Brand.appName(this) + " " + version,
                Catalog.totalSites(this, Extras.nsfwEnabled(this)) + " sites in "
                        + Catalog.sections(this, Extras.nsfwEnabled(this)).size()
                        + " categories"));

        row(card, linkRow("Source code and releases",
                "github.com/0xHasan97/project-apps",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openUrl("https://github.com/0xHasan97/project-apps");
                    }
                }));
        row(card, linkRow("Share last crash report",
                "Sends the details of the last unexpected crash to an app of your choice",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        CrashLog.share(SettingsActivity.this);
                    }
                }));
    }

    private void openUrl(String url) {
        Intent intent = new Intent(this, BrowserActivity.class);
        intent.putExtra(BrowserActivity.EXTRA_URL, url);
        startActivity(intent);
    }

    private void confirmClearData() {
        Pop.of(this)
                .heading("Clear cookies and site data")
                .body("Every site signs out and forgets its settings. The directory, your "
                        + "NSFW choice and your extensions are not touched.")
                .action("Clear", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        clearSiteData();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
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
        Pop.of(this)
                .heading("Reset app settings")
                .body("Userscripts are kept as files; every switch and custom rule goes "
                        + "back to its default.")
                .action("Reset", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        WarpVpn.stop(SettingsActivity.this);
                        DnsVpnService.stop(SettingsActivity.this);
                        Extras.prefs(SettingsActivity.this).edit().clear().apply();
                        Blocker.warmUp(getApplicationContext());
                        rebuild();
                        Toast.makeText(SettingsActivity.this, "Settings reset",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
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