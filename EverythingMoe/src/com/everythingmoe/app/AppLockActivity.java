package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/**
 * The lock and the methods behind it: the PIN its length included, the pattern, the
 * fingerprint, how long the app may sit in the background, and the recovery code that
 * is the only way back in when both are forgotten. Every question is a card in the
 * mode and effect in use, and every screen the flow opens is drawn the same way.
 */
public class AppLockActivity extends Activity {

    private static final int REQUEST_SET = 3201;
    private static final int REQUEST_VERIFY = 3202;

    private LinearLayout content;
    private int paintedVersion;
    private int pendingMethod;
    private int pendingLength = 4;
    private Runnable afterVerify;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedVersion = Security.version(this);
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
        titles.addView(Ui.label(this, R.string.lbl_app_security, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_the_lock_before_the, 11f,
                Ui.TEXT_DIM, false));
        bar.addView(titles);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content, new ScrollView.LayoutParams(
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
        if (Themes.stamp(this) != Ui.themeId || Security.version(this) != paintedVersion) {
            recreate();
        }
    }

    private void rebuild() {
        paintedVersion = Security.version(this);
        content.removeAllViews();

        boolean enabled = Security.enabled(this);

        content.addView(section("THE LOCK"));
        LinearLayout lock = card();
        lock.addView(switchRow("App lock", enabled
                ? Security.methodName(this) + ", asked again on launch"
                : "Off - the directory opens straight away", enabled,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (Security.enabled(AppLockActivity.this)) {
                            askAuth(new Runnable() {
                                @Override
                                public void run() {
                                    Security.setEnabled(AppLockActivity.this, false);
                                    toast("App lock off");
                                }
                            });
                        } else {
                            chooseMethod();
                        }
                    }
                }));
        lock.addView(row("Lock method", Security.methodName(this), true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        chooseMethod();
                    }
                }));
        lock.addView(row("Lock after", Security.delayName(this), true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        chooseDelay();
                    }
                }));
        lock.addView(row("Lock now", "Puts the lock back the next time the app opens", false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (!Security.enabled(AppLockActivity.this)) {
                            toast("App lock is off");
                            return;
                        }
                        Security.setLocked(true);
                        startActivity(new Intent(AppLockActivity.this, LockActivity.class));
                        finish();
                    }
                }));
        dividers(lock);
        content.addView(lock);

        content.addView(section("METHODS"));
        LinearLayout methods = card();
        boolean pinInUse = Security.method(this) == Security.PIN
                || Security.method(this) == Security.FINGERPRINT_PIN;
        boolean patternInUse = Security.method(this) == Security.PATTERN
                || Security.method(this) == Security.FINGERPRINT_PATTERN;
        methods.addView(row("PIN code",
                Security.hasPin(this) ? "Set, " + Security.pinLength(this) + " digits"
                        + (pinInUse ? " - in use" : " - not the lock in use")
                        : "Not set",
                false, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        choosePinLength(Security.PIN);
                    }
                }));
        methods.addView(row("Pattern lock",
                Security.hasPattern(this) ? "Set" + (patternInUse ? " - in use"
                        : " - not the lock in use") : "Not set",
                false, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        setPattern(Security.PATTERN);
                    }
                }));
        boolean bio = Biometrics.supported(this);
        if (bio) {
            methods.addView(switchRow("Fingerprint",
                    "The phone's own fingerprint sheet, with the "
                            + (Security.hasPin(this) ? "PIN" : "pattern")
                            + " as the way back",
                    Security.usesFingerprint(this), new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (Security.usesFingerprint(AppLockActivity.this)) {
                                turnFingerprintOff();
                            } else {
                                chooseFingerprintMethod();
                            }
                        }
                    }));
        } else {
            methods.addView(row("Fingerprint", Biometrics.reason(this), false, null));
        }
        dividers(methods);
        content.addView(methods);

        content.addView(section("THE WAYS BACK"));
        LinearLayout back = card();
        back.addView(row("Recovery code",
                Security.hasRecovery(this) ? "Saved - a new one can be made"
                        : "Not made yet",
                true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        makeRecovery();
                    }
                }));
        back.addView(switchRow("Protect saved passwords",
                "Asks for the lock before the passwords open",
                Security.vaultLocked(this), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Security.setVaultLocked(AppLockActivity.this,
                                !Security.vaultLocked(AppLockActivity.this));
                    }
                }));
        back.addView(row("Clear copied passwords",
                Security.clipboardSeconds(this) + " seconds", true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        chooseClipboard();
                    }
                }));
        dividers(back);
        content.addView(back);

        TextView note = Ui.label(this,
                "The lock is a convenience: it keeps someone who picks up the phone out "
                        + "of the app. The PIN, the pattern and the recovery code are kept "
                        + "as salted hashes, never as text, and the fingerprint never "
                        + "leaves the phone.",
                11.5f, Ui.HINT, false);
        note.setLineSpacing(Ui.dp(this, 3), 1f);
        note.setPadding(Ui.dp(this, 6), Ui.dp(this, 18), Ui.dp(this, 6), 0);
        content.addView(note);
    }

    // ---- the pieces of the screen

    private TextView section(String title) {
        TextView label = Ui.label(this, title, 10.5f, Ui.TEXT_DIM, true);
        label.setLetterSpacing(0.16f);
        label.setPadding(Ui.dp(this, 6), Ui.dp(this, 20), Ui.dp(this, 6), Ui.dp(this, 9));
        return label;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        return card;
    }

    private View row(String title, String subtitle, boolean chevron,
            final View.OnClickListener click) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 16), Ui.dp(this, 13));
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(Ui.label(this, title, 15.5f, Ui.TEXT, false));
        if (subtitle != null && subtitle.length() > 0) {
            TextView sub = Ui.label(this, subtitle, 11.5f, Ui.TEXT_DIM, false);
            sub.setPadding(0, Ui.dp(this, 2), 0, 0);
            column.addView(sub);
        }
        line.addView(column, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (chevron) {
            line.addView(Ui.label(this, R.string.lbl_sym_203a, 18f, Ui.HINT, false));
        }
        if (click != null) {
            line.setClickable(true);
            line.setOnClickListener(click);
        }
        return line;
    }

    private View switchRow(String title, String subtitle, boolean on,
            final View.OnClickListener click) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(Ui.dp(this, 16), Ui.dp(this, 13), Ui.dp(this, 16), Ui.dp(this, 13));
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(Ui.label(this, title, 15.5f, Ui.TEXT, false));
        TextView sub = Ui.label(this, subtitle, 11.5f, Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 2), Ui.dp(this, 12), 0);
        column.addView(sub);
        line.addView(column, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch toggle = new Switch(this);
        Ui.styleSwitch(toggle);
        toggle.setChecked(on);
        toggle.setClickable(false);
        toggle.setFocusable(false);
        line.addView(toggle);
        line.setClickable(true);
        line.setOnClickListener(click);
        return line;
    }

    /** Hairlines between the rows of a card, drawn after the card is filled. */
    private void dividers(LinearLayout card) {
        for (int i = card.getChildCount() - 1; i > 0; i--) {
            View line = new View(this);
            line.setBackgroundColor(Ui.STROKE);
            card.addView(line, i, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
    }

    private void toast(String text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show();
    }

    // ---- the methods

    private void chooseMethod() {
        Pop pop = Pop.of(this).heading("Lock method")
                .body("What the app asks for when it opens. The fingerprint needs the "
                        + "phone's own sheet, and the recovery code works whatever is "
                        + "chosen.");
        pop.action("PIN code", Ui.ACCENT, new Runnable() {
            @Override
            public void run() {
                choosePinLength(Security.PIN);
            }
        });
        pop.action("Pattern", Ui.ACCENT, new Runnable() {
            @Override
            public void run() {
                setPattern(Security.PATTERN);
            }
        });
        boolean bio = Biometrics.supported(this);
        if (bio) {
            pop.action("Fingerprint, no fallback", Ui.ACCENT, new Runnable() {
                @Override
                public void run() {
                    chooseFingerprintMethod();
                }
            });
        }
        pop.action("Cancel", Ui.TEXT_DIM, null).show();
    }

    private void chooseFingerprintMethod() {
        boolean canPin = Security.hasPin(this);
        boolean canPattern = Security.hasPattern(this);
        Pop pop = Pop.of(this).heading("Fingerprint")
                .body("The phone's fingerprint sheet opens first. The fallback is only "
                        + "offered when it is set.");
        if (canPin) {
            pop.action("Fingerprint + PIN", Ui.ACCENT, new Runnable() {
                @Override
                public void run() {
                    applyMethod(Security.FINGERPRINT_PIN);
                }
            });
        }
        if (canPattern) {
            pop.action("Fingerprint + pattern", Ui.ACCENT, new Runnable() {
                @Override
                public void run() {
                    applyMethod(Security.FINGERPRINT_PATTERN);
                }
            });
        }
        pop.action("Fingerprint only", Ui.ACCENT, new Runnable() {
            @Override
            public void run() {
                applyMethod(Security.FINGERPRINT);
            }
        });
        pop.action("Cancel", Ui.TEXT_DIM, null).show();
    }

    private void choosePinLength(final int method) {
        Pop pop = Pop.of(this).heading("PIN length")
                .body("Four digits are the quickest to type, six are harder to guess. "
                        + "The same length is asked for every time.");
        pop.action("4 digits", Ui.ACCENT, new Runnable() {
            @Override
            public void run() {
                setPin(method, 4);
            }
        });
        pop.action("6 digits", Ui.ACCENT, new Runnable() {
            @Override
            public void run() {
                setPin(method, 6);
            }
        });
        pop.action("Custom length", Ui.ACCENT, new Runnable() {
            @Override
            public void run() {
                askCustomLength(method);
            }
        });
        pop.action("Cancel", Ui.TEXT_DIM, null).show();
    }

    private void askCustomLength(final int method) {
        final EditText field = new EditText(this);
        field.setHint("4 to 12");
        field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        field.setTextColor(Ui.TEXT);
        field.setHintTextColor(Ui.HINT);
        field.setTextSize(16f);
        field.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        field.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(0, 0, 0, Ui.dp(this, 6));
        wrap.addView(field);
        Pop.of(this).heading("Custom PIN length")
                .body("Between 4 and 12 digits.")
                .extra(wrap)
                .action("Use this length", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        int value = 4;
                        try {
                            value = Integer.parseInt(field.getText().toString().trim());
                        } catch (NumberFormatException e) {
                            value = 4;
                        }
                        if (value < 4 || value > 12) {
                            toast("Use a number from 4 to 12");
                            return;
                        }
                        setPin(method, value);
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private void setPin(int method, int length) {
        pendingMethod = method;
        pendingLength = length;
        Intent intent = new Intent(this, LockActivity.class);
        intent.putExtra(LockActivity.EXTRA_MODE, LockActivity.MODE_SET_PIN);
        intent.putExtra(LockActivity.EXTRA_LENGTH, length);
        startActivityForResult(intent, REQUEST_SET);
    }

    private void setPattern(int method) {
        pendingMethod = method;
        Intent intent = new Intent(this, LockActivity.class);
        intent.putExtra(LockActivity.EXTRA_MODE, LockActivity.MODE_SET_PATTERN);
        startActivityForResult(intent, REQUEST_SET);
    }

    private void applyMethod(int method) {
        if (method == Security.FINGERPRINT && !Biometrics.supported(this)) {
            toast("This phone has no fingerprint sheet");
            return;
        }
        if ((method == Security.FINGERPRINT_PIN || method == Security.PIN)
                && !Security.hasPin(this)) {
            choosePinLength(method);
            return;
        }
        if ((method == Security.FINGERPRINT_PATTERN || method == Security.PATTERN)
                && !Security.hasPattern(this)) {
            setPattern(method);
            return;
        }
        Security.setMethod(this, method);
        if (!Security.enabled(this)) {
            Security.setEnabled(this, true);
        }
        if (!Security.hasRecovery(this)) {
            makeRecovery();
        }
        toast("Lock set: " + Security.methodName(this));
        rebuild();
    }

    private void turnFingerprintOff() {
        final boolean pin = Security.hasPin(this);
        final boolean pattern = Security.hasPattern(this);
        Pop.of(this).heading("Fingerprint")
                .body("Turned off, the lock asks for the PIN or the pattern again. "
                        + "The fingerprint can be switched back on at any time.")
                .action("Turn fingerprint off", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        if (pin) {
                            Security.setMethod(AppLockActivity.this, Security.PIN);
                        } else if (pattern) {
                            Security.setMethod(AppLockActivity.this, Security.PATTERN);
                        } else {
                            Security.setEnabled(AppLockActivity.this, false);
                        }
                        Security.setFingerprint(AppLockActivity.this, false);
                        rebuild();
                    }
                })
                .action("Keep it on", Ui.TEXT_DIM, null)
                .show();
    }

    private void chooseDelay() {
        final int[][] choices = {{0, 0}, {15, 1}, {30, 2}, {60, 3}, {300, 4}};
        String[] names = {"Immediately", "15 seconds", "30 seconds", "1 minute", "5 minutes"};
        Pop pop = Pop.of(this).heading("Lock after")
                .body("How long the app may stay in the background before it asks again. "
                        + "Immediately means the lock is back the moment it leaves the "
                        + "screen.");
        for (int i = 0; i < choices.length; i++) {
            final int seconds = choices[i][0];
            pop.action(names[i] + (Security.delaySeconds(this) == seconds ? "  \u2713" : ""),
                    Ui.ACCENT, new Runnable() {
                        @Override
                        public void run() {
                            Security.setDelaySeconds(AppLockActivity.this, seconds);
                        }
                    });
        }
        pop.action("Cancel", Ui.TEXT_DIM, null).show();
    }

    private void chooseClipboard() {
        final int[] choices = {15, 30, 60, 120};
        Pop pop = Pop.of(this).heading("Clear copied passwords")
                .body("A copied password is taken off the clipboard after this long. "
                        + "Nothing else on the clipboard is touched.");
        for (final int seconds : choices) {
            pop.action(seconds + " seconds"
                            + (Security.clipboardSeconds(this) == seconds ? "  \u2713" : ""),
                    Ui.ACCENT, new Runnable() {
                        @Override
                        public void run() {
                            Security.setClipboardSeconds(AppLockActivity.this, seconds);
                        }
                    });
        }
        pop.action("Cancel", Ui.TEXT_DIM, null).show();
    }

    private void makeRecovery() {
        final String code = Security.newRecoveryCode();
        Security.setRecovery(this, code);
        Pop.of(this).heading("Recovery code")
                .body("Save this somewhere outside the app. It is the only way back in if "
                        + "the PIN or the pattern is forgotten, and it is kept only as a "
                        + "hash - it cannot be read from the app later.\n\n" + code)
                .action("I saved it", Ui.ACCENT, null)
                .show();
        rebuild();
    }

    private void askAuth(final Runnable afterwards) {
        afterVerify = afterwards;
        startActivityForResult(new Intent(this, LockActivity.class), REQUEST_VERIFY);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SET && resultCode == RESULT_OK) {
            boolean fingerprint = pendingMethod == Security.FINGERPRINT
                    || pendingMethod == Security.FINGERPRINT_PIN
                    || pendingMethod == Security.FINGERPRINT_PATTERN;
            int method = pendingMethod;
            if (fingerprint && !Biometrics.supported(this)) {
                method = Security.PIN;
            }
            Security.setMethod(this, method);
            Security.setEnabled(this, true);
            if (!Security.hasRecovery(this)) {
                makeRecovery();
            }
            toast("Lock set: " + Security.methodName(this));
            rebuild();
        } else if (requestCode == REQUEST_VERIFY && resultCode == RESULT_OK) {
            Runnable run = afterVerify;
            afterVerify = null;
            if (run != null) {
                run.run();
            }
            rebuild();
        }
    }
}
