package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Backup and sync: one file the user holds, sealed with a passphrase, either kept where
 * they choose or rewritten on Drive after every change. Restoring replaces the three
 * preference files and the profile picture; it never touches the app lock.
 */
public final class BackupActivity extends Activity {

    private static final int CREATE_LOCAL = 11;
    private static final int OPEN_LOCAL = 12;
    private static final int CREATE_DRIVE = 13;

    private static final String TYPE = "application/octet-stream";
    private static final String SUGGESTED = "EverythingMoe-backup.emb";

    private LinearLayout content;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String passphrase;

    private interface Use {
        void with(String passphrase);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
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
        content.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 30));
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
        titles.addView(Ui.label(this, "Backup & sync", 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "One encrypted file for everything you kept", 11f,
                Ui.TEXT_DIM, false));
        bar.addView(titles);
        return bar;
    }

    private void rebuild() {
        content.removeAllViews();
        section("Local file");
        LinearLayout local = card();
        row(local, "Back up now",
                "Sealed with a passphrase, written wherever you pick", Ui.ACCENT,
                new Runnable() {
                    @Override
                    public void run() {
                        ask(true, new Use() {
                            @Override
                            public void with(String pass) {
                                passphrase = pass;
                                pick(CREATE_LOCAL, true);
                            }
                        });
                    }
                });
        divider(local);
        row(local, "Restore from a file",
                "Puts the settings, favourites, history and picture back", Ui.TEXT,
                new Runnable() {
                    @Override
                    public void run() {
                        pick(OPEN_LOCAL, false);
                    }
                });

        section("Google Drive");
        driveCard();
        if (DriveAuth.connected(this)) {
            // A linked file in the cloud is only a second copy of what Drive already
            // keeps, so it is offered after the Drive card and only once Drive holds it.
            section("Cloud file");
            syncCard();
        }

        syncCard();

        section("What the file keeps");
        TextView note = Ui.label(this,
                "Settings, favourites, history and the profile picture. The app lock, PIN and"
                        + " pattern are never written, and neither is the Google session: after a"
                        + " restore, connect the account again for the picture and the password"
                        + " screen. Google Drive keeps its own copy in the private app folder, so"
                        + " back up and restore work from the Drive card alone, with no passphrase."
                        + " A cloud file is a second copy you can see: it is sealed with AES-256-GCM"
                        + " under the passphrase you choose, kept in the folder you pick, in Drive or"
                        + " anywhere, and rewritten after each change. Its passphrase stays in this"
                        + " phone, so scheduled copies and restores do not ask again; only a reinstall"
                        + " starts over with it.",
                12.5f, Ui.TEXT_DIM, false);
        note.setLineSpacing(0, 1.35f);
        note.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), 0);
        content.addView(note);
    }

    @Override
    protected void onResume() {
        super.onResume();
        rebuild();
    }

    private void driveCard() {
        LinearLayout card = card();
        if (!DriveSync.connected(this)) {
            row(card, "Connect Google Drive",
                    "One Google consent, a private app folder, no passphrase", Ui.ACCENT,
                    new Runnable() {
                        @Override
                        public void run() {
                            connectDrive();
                        }
                    });
            divider(card);
            row(card, "Reconnect this account",
                    "Writes to the account already connected, in this app's own browser",
                    Ui.TEXT, new Runnable() {
                        @Override
                        public void run() {
                            renewDrive();
                        }
                    });
            return;
        }
        String state = DriveSync.savedWhen(this);
        if (DriveSync.conflict(this)) {
            state = "A backup is already in this Drive";
        }
        row(card, "Drive backup", state, Ui.TEXT_DIM, null);
        divider(card);
        row(card, "Back up now",
                DriveSync.conflict(this)
                        ? "Replaces the older Drive copy with this phone"
                        : "Seals and writes now; no password is asked",
                Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        DriveSync.backupNow(BackupActivity.this, new DriveSync.Done() {
                            @Override
                            public void done(final boolean ok, final String message) {
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        toast(message);
                                        rebuild();
                                    }
                                });
                            }
                        });
                    }
                });
        divider(card);
        row(card, "Restore from Drive",
                "Reads the backup on this account, without a passphrase", Ui.TEXT,
                new Runnable() {
                    @Override
                    public void run() {
                        confirmDriveRestore();
                    }
                });
        divider(card);
        row(card, "Back up every",
                DriveSync.intervalLabel(BackupActivity.this) + " \u00b7 and after each change",
                Ui.TEXT, new Runnable() {
                    @Override
                    public void run() {
                        driveEvery();
                    }
                });
        divider(card);
        row(card, "Disconnect Google Drive",
                "Leaves the file in Drive, stops the automatic copies", Ui.RED,
                new Runnable() {
                    @Override
                    public void run() {
                        DriveSync.disconnect(BackupActivity.this);
                        toast("Google Drive disconnected");
                        rebuild();
                    }
                });
        String error = DriveSync.lastError(this);
        if (error.length() > 0) {
            TextView note = Ui.label(this, "Last try: " + error, 11.5f, Ui.RED_DIM, false);
            note.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6), 0);
            content.addView(note);
        }
    }

    /**
     * Google's consent opens in the app's own browser, the one YouTube and the rest of
     * the catalogue already use, so the account that answers is the account the app
     * holds and nothing is typed in a second browser. The redirect comes back to
     * DriveAuthActivity, which exchanges the code and returns here.
     */
    private void connectDrive() {
        try {
            String url = DriveAuth.begin(this);
            Intent browser = new Intent(this, BrowserActivity.class);
            browser.putExtra(BrowserActivity.EXTRA_URL, url);
            browser.putExtra(BrowserActivity.EXTRA_NAME, "Google Drive");
            browser.putExtra(BrowserActivity.EXTRA_QUIET, true);
            startActivity(browser);
        } catch (Exception e) {
            toast("Google did not answer: " + e.getMessage());
        }
    }

    /** The same consent inside the app, on the account that is already connected. */
    private void renewDrive() {
        try {
            String url = DriveAuth.begin(this) + "&login_hint="
                    + Uri.encode(Profiles.googleEmail(this));
            Intent browser = new Intent(this, BrowserActivity.class);
            browser.putExtra(BrowserActivity.EXTRA_URL, url);
            browser.putExtra(BrowserActivity.EXTRA_NAME, "Google Drive");
            browser.putExtra(BrowserActivity.EXTRA_QUIET, true);
            startActivity(browser);
        } catch (Exception e) {
            toast("Google did not answer: " + e.getMessage());
        }
    }

    private void confirmDriveRestore() {
        Pop.of(this)
                .heading("Restore from Google Drive?")
                .body("This puts the Drive copy back on this phone: settings, favourites,"
                        + " history and the profile picture. The app lock is not touched.")
                .action("Restore", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        DriveSync.restoreNow(BackupActivity.this, new DriveSync.Done() {
                            @Override
                            public void done(final boolean ok, final String message) {
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        toast(message);
                                        if (!ok) {
                                            rebuild();
                                            return;
                                        }
                                        handler.postDelayed(new Runnable() {
                                            @Override
                                            public void run() {
                                                Intent home = new Intent(BackupActivity.this,
                                                        HomeActivity.class);
                                                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                                        | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                                                startActivity(home);
                                            }
                                        }, 700);
                                    }
                                });
                            }
                        });
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private void driveEvery() {
        Pop pop = Pop.of(this)
                .heading("Back up to Drive every")
                .body("The system writes to your private Drive folder on this interval,"
                        + " and the app also saves when it goes away.");
        int[] minutes = {15, 30, 60, 180, 360, 0};
        String[] labels = {"Every 15 min", "Every 30 min", "Every 1 hour", "Every 3 hours",
                "Every 6 hours", "Off"};
        for (int i = 0; i < minutes.length; i++) {
            final int value = minutes[i];
            String label = labels[i];
            if (value == DriveSync.interval(this)) {
                label = label + " \u00b7 now";
            }
            pop.action(label, value == 0 ? Ui.TEXT_DIM : Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    DriveSync.setInterval(BackupActivity.this, value);
                    rebuild();
                }
            });
        }
        pop.show();
    }

    private void ask(final boolean confirm, final Use use) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, 0, 0, Ui.dp(this, 6));

        final EditText one = field("Passphrase");
        wrap.addView(one);
        final EditText two;
        if (confirm) {
            two = field("Repeat the passphrase");
            LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            below.topMargin = Ui.dp(this, 8);
            wrap.addView(two, below);
        } else {
            two = null;
        }

        Pop.of(this)
                .heading(confirm ? "Choose a passphrase" : "Open this backup")
                .body(confirm
                        ? "At least six characters. It is the only way into this file later."
                        : "The passphrase that sealed this file.")
                .extra(wrap)
                .action("Continue", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        String pass = one.getText().toString();
                        if (pass.length() < 6) {
                            toast("Use at least six characters");
                            handler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    ask(confirm, use);
                                }
                            }, 300);
                            return;
                        }
                        if (two != null && !pass.equals(two.getText().toString())) {
                            toast("The two passphrases do not match");
                            handler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    ask(confirm, use);
                                }
                            }, 300);
                            return;
                        }
                        use.with(pass);
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private EditText field(String hint) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setTextColor(Ui.TEXT);
        field.setHintTextColor(Ui.HINT);
        field.setTextSize(15f);
        field.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        field.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        return field;
    }

    private void pick(int request, boolean create) {
        Intent intent = new Intent(create ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(create ? TYPE : "*/*");
        if (create) {
            intent.putExtra(Intent.EXTRA_TITLE, SUGGESTED);
        }
        try {
            startActivityForResult(intent, request);
        } catch (Exception e) {
            toast("No file picker on this phone");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) {
            passphrase = null;
            return;
        }
        final Uri file = data.getData();
        final String pass = passphrase;
        passphrase = null;
        if (request == CREATE_LOCAL) {
            Sync.saveTo(this, file, pass, new Sync.Done() {
                @Override
                public void done(boolean ok, String message) {
                    toast(message);
                }
            });
        } else if (request == CREATE_DRIVE) {
            Sync.link(this, file, Sync.displayName(this, file), pass, new Sync.Done() {
                @Override
                public void done(boolean ok, String message) {
                    toast(message);
                    rebuild();
                }
            });
        } else if (request == OPEN_LOCAL) {
            ask(false, new Use() {
                @Override
                public void with(String pass) {
                    restore(file, pass, false);
                }
            });
        }
    }

    private void restore(final Uri file, final String pass, final boolean link) {
        restore(file, pass, link, false);
    }

    private void restore(final Uri file, final String pass, final boolean link,
            final boolean askOnFailure) {
        Sync.restore(this, file, pass, new Sync.Done() {
            @Override
            public void done(boolean ok, String message) {
                if (!ok) {
                    toast(message);
                    if (askOnFailure && message != null && message.contains("passphrase")) {
                        ask(false, new Use() {
                            @Override
                            public void with(String again) {
                                restore(file, again, link);
                            }
                        });
                    }
                    return;
                }
                if (link) {
                    Sync.link(BackupActivity.this, file, Sync.displayName(BackupActivity.this, file),
                            pass, null);
                }
                toast("Restored. Reopening EverythingMoe");
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        Intent home = new Intent(BackupActivity.this, HomeActivity.class);
                        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(home);
                    }
                }, 700);
            }
        });
    }

    private void every() {
        Pop pop = Pop.of(this)
                .heading("Back up every")
                .body("The system writes the sealed file on this interval as well as"
                        + " whenever the app goes away.");
        int[] minutes = {15, 30, 60, 180, 360, 0};
        String[] labels = {"Every 15 min", "Every 30 min", "Every 1 hour", "Every 3 hours",
                "Every 6 hours", "Off"};
        for (int i = 0; i < minutes.length; i++) {
            final int value = minutes[i];
            String label = labels[i];
            if (value == Sync.interval(this)) {
                label = label + " \u00b7 now";
            }
            pop.action(label, value == 0 ? Ui.TEXT_DIM : Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    Sync.setInterval(BackupActivity.this, value);
                    rebuild();
                }
            });
        }
        pop.show();
    }

    private void section(String title) {
        TextView label = Ui.label(this, title.toUpperCase(), 11f, Ui.HINT, true);
        label.setLetterSpacing(0.14f);
        label.setPadding(Ui.dp(this, 6), Ui.dp(this, 18), 0, Ui.dp(this, 7));
        content.addView(label);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        content.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private void row(LinearLayout card, String title, String subtitle, int colour,
            final Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(Ui.dp(this, 18), Ui.dp(this, 13), Ui.dp(this, 18), Ui.dp(this, 13));
        TextView name = Ui.label(this, title, 15f, colour, true);
        row.addView(name);
        TextView under = Ui.label(this, subtitle, 12f, Ui.TEXT_DIM, false);
        under.setPadding(0, Ui.dp(this, 3), 0, 0);
        row.addView(under);
        if (click != null) {
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    click.run();
                }
            });
        }
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void divider(LinearLayout card) {
        View line = new View(this);
        line.setBackgroundColor(Ui.STROKE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        params.leftMargin = Ui.dp(this, 18);
        params.rightMargin = Ui.dp(this, 18);
        card.addView(line, params);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /** The file the app keeps in a cloud folder, written again after each change. */
    private void syncCard() {
        LinearLayout drive = card();
        if (Sync.linked(this)) {
                row(drive, "Synced file", Sync.name(this) + " \u00b7 "
                        + Sync.where(this) + " \u00b7 " + Sync.savedWhen(this), Ui.TEXT_DIM, null);
                divider(drive);
                row(drive, "Back up now", "Writes the sealed file again", Ui.ACCENT,
                        new Runnable() {
                            @Override
                            public void run() {
                                String pass = PassphraseVault.load(BackupActivity.this);
                                if (pass == null) {
                                    toast("Link the Drive file again to renew the passphrase");
                                    return;
                                }
                                Sync.saveTo(BackupActivity.this, Sync.uri(BackupActivity.this), pass,
                                        new Sync.Done() {
                                            @Override
                                            public void done(boolean ok, String message) {
                                                toast(message);
                                                rebuild();
                                            }
                                        });
                            }
                        });
                divider(drive);
                row(drive, "Back up every",
                        Sync.intervalLabel(BackupActivity.this) + " \u00b7 and after each change",
                        Ui.TEXT, new Runnable() {
                            @Override
                            public void run() {
                                every();
                            }
                        });
                divider(drive);
                row(drive, "Restore from the synced file",
                        "Reads that file now, with the passphrase this phone kept",
                        Ui.TEXT, new Runnable() {
                            @Override
                            public void run() {
                                final Uri file = Sync.uri(BackupActivity.this);
                                if (file == null) {
                                    toast("No file is linked");
                                    return;
                                }
                                String saved = PassphraseVault.load(BackupActivity.this);
                                if (saved != null) {
                                    restore(file, saved, true, true);
                                    return;
                                }
                                ask(false, new Use() {
                                    @Override
                                    public void with(String pass) {
                                        restore(file, pass, true);
                                    }
                                });
                            }
                        });
                divider(drive);
                row(drive, "Stop syncing", "Keeps the file where it is, stops writing to it",
                        Ui.RED, new Runnable() {
                            @Override
                            public void run() {
                                Sync.unlink(BackupActivity.this);
                                toast("Drive sync stopped");
                                rebuild();
                            }
                        });
            } else {
                row(drive, "Choose a cloud file",
                        "Pick a file in Drive or anywhere; it is rewritten after changes", Ui.ACCENT,
                        new Runnable() {
                            @Override
                            public void run() {
                                ask(true, new Use() {
                                    @Override
                                    public void with(String pass) {
                                        passphrase = pass;
                                        pick(CREATE_DRIVE, true);
                                    }
                                });
                            }
                        });
            }
    }

}