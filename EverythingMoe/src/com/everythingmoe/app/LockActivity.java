package com.everythingmoe.app;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The screen the app shows before it shows anything else. It draws the PIN keypad or the
 * pattern grid from the palette in use, asks for the fingerprint when the chosen method
 * has one, and falls back to the PIN or the pattern whenever that is needed. It also
 * carries the two flows that create a PIN or a pattern, so the lock and the settings
 * screen draw the same way.
 */
public class LockActivity extends Activity {

    static final String EXTRA_MODE = "mode";
    static final String EXTRA_LENGTH = "length";
    static final int MODE_VERIFY = 0;
    static final int MODE_SET_PIN = 1;
    static final int MODE_SET_PATTERN = 2;

    private static final int MAX_ATTEMPTS = 5;

    private int mode = MODE_VERIFY;
    private int length = 4;
    private boolean patternMode;
    private boolean confirming;
    private String first;
    private String entered = "";
    private int attempts;

    private LinearLayout dots;
    private TextView message;
    private TextView hint;
    private PatternView grid;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_VERIFY);
        length = getIntent().getIntExtra(EXTRA_LENGTH, Security.pinLength(this));
        if (length < 4 || length > 12) {
            length = 4;
        }
        patternMode = mode == MODE_SET_PATTERN
                || (mode == MODE_VERIFY && Security.fallbackToPattern(this)
                        && !Security.usesFingerprint(this))
                || (mode == MODE_VERIFY && Security.method(this) == Security.PATTERN);
        // A method that asks for the fingerprint first opens on it, and the PIN or the
        // pattern waits behind the sheet.
        if (mode == MODE_VERIFY && Security.usesFingerprint(this)) {
            patternMode = Security.method(this) == Security.FINGERPRINT_PATTERN;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackground(Ui.background(this));
        root.setPadding(Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 24), Ui.dp(this, 24));
        TextView brand = Ui.centered(this, Brand.appName(this), 15f, Ui.HINT);
        brand.setPadding(0, Ui.dp(this, 18), 0, 0);
        root.addView(brand);

        TextView title = Ui.centered(this, headingText(), 24f, Ui.TEXT);
        title.setPadding(0, Ui.dp(this, 14), 0, 0);
        root.addView(title);

        hint = Ui.centered(this, hintText(), 13f, Ui.TEXT_DIM);
        hint.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 26));
        root.addView(hint);

        message = Ui.centered(this, "", 13f, Ui.RED);
        message.setPadding(0, 0, 0, Ui.dp(this, 12));
        message.setVisibility(View.GONE);
        root.addView(message);

        View spacer = new View(this);
        root.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        if (patternMode) {
            buildPattern(root);
        } else {
            buildPin(root);
        }

        if (mode == MODE_VERIFY) {
            TextView forgot = Ui.centered(this, "Forgot it?", 13f, Ui.ACCENT);
            forgot.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 6));
            forgot.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    askRecovery();
                }
            });
            root.addView(forgot);
        }

        setContentView(root);
        SystemBars.install(this, root);

        if (mode == MODE_VERIFY && Security.usesFingerprint(this)) {
            root.postDelayed(new Runnable() {
                @Override
                public void run() {
                    askFingerprint();
                }
            }, 260);
        }
    }

    private String headingText() {
        if (mode == MODE_SET_PIN) {
            return confirming ? "Enter the same PIN again" : "Create a PIN code";
        }
        if (mode == MODE_SET_PATTERN) {
            return confirming ? "Draw the same pattern again" : "Draw a pattern";
        }
        return patternMode ? "Draw your pattern" : "Enter your PIN";
    }

    private String hintText() {
        if (mode == MODE_SET_PIN) {
            return confirming ? "Both entries have to match" : length + " digits";
        }
        if (mode == MODE_SET_PATTERN) {
            return confirming ? "Both entries have to match" : "Join at least four dots";
        }
        return Security.usesFingerprint(this)
                ? "Use the fingerprint, or the " + (patternMode ? "pattern" : "PIN") + " below"
                : "Unlock EverythingMoe to continue";
    }

    private void buildPin(LinearLayout root) {
        dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(0, 0, 0, Ui.dp(this, 26));
        root.addView(dots);
        redrawDots();

        LinearLayout keypad = new LinearLayout(this);
        keypad.setOrientation(LinearLayout.VERTICAL);
        keypad.setGravity(Gravity.CENTER_HORIZONTAL);
        String[][] keys = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"", "0", "\u232B"}};
        for (String[] row : keys) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER);
            for (String key : row) {
                line.addView(key(key));
            }
            root.addView(line);
        }

        if (mode == MODE_VERIFY && Security.usesFingerprint(this)) {
            TextView print = Ui.centered(this, "Use fingerprint", 13f, Ui.ACCENT);
            print.setPadding(0, Ui.dp(this, 18), 0, 0);
            print.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    askFingerprint();
                }
            });
            root.addView(print);
        }
    }

    private View key(final String label) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        if (label.length() == 0) {
            box.addView(Ui.centered(this, "", 24f, Ui.TEXT));
        } else {
            TextView key = Ui.centered(this, label, 24f, Ui.TEXT);
            key.setBackground(Ui.circle(Ui.SURFACE_ALT, 34f));
            key.setClickable(true);
            key.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if ("\u232B".equals(label)) {
                        backspace();
                    } else {
                        digit(label);
                    }
                }
            });
            box.addView(key, new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 68)));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                Ui.dp(this, 88), Ui.dp(this, 84));
        box.setLayoutParams(params);
        return box;
    }

    private void redrawDots() {
        dots.removeAllViews();
        for (int i = 0; i < length; i++) {
            TextView dot = Ui.centered(this, "\u25CF", 12f,
                    i < entered.length() ? Ui.ACCENT : Ui.STROKE);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.leftMargin = Ui.dp(this, 6);
            params.rightMargin = Ui.dp(this, 6);
            dots.addView(dot, params);
        }
    }

    private void digit(String value) {
        message.setVisibility(View.GONE);
        if (entered.length() >= length) {
            return;
        }
        entered += value;
        redrawDots();
        if (entered.length() == length) {
            submit(entered);
        }
    }

    private void backspace() {
        message.setVisibility(View.GONE);
        if (entered.length() > 0) {
            entered = entered.substring(0, entered.length() - 1);
            redrawDots();
        }
    }

    private void submit(String code) {
        if (mode == MODE_VERIFY) {
            if (Security.verifyPin(this, code)) {
                unlock("");
            } else {
                attemptFailed("Wrong PIN. Try again.");
            }
            return;
        }
        if (!confirming) {
            first = code;
            confirming = true;
            entered = "";
            redrawDots();
            hint.setText(hintText());
            return;
        }
        if (first != null && first.equals(code)) {
            Security.setPin(this, code);
            setResult(RESULT_OK);
            finish();
            return;
        }
        confirming = false;
        first = null;
        entered = "";
        redrawDots();
        hint.setText(hintText());
        complain("Those did not match. Start again.");
    }

    /** Off the lock screen, with an optional line to show once the app is back. */
    private void unlock(String note) {
        Security.setLocked(false);
        setResult(RESULT_OK);
        if (note != null && note.length() > 0) {
            android.widget.Toast.makeText(this, note, android.widget.Toast.LENGTH_LONG).show();
        }
        finish();
        overridePendingTransition(0, 0);
    }

    private void buildPattern(LinearLayout root) {
        grid = new PatternView(this);
        int size = Math.min(Ui.dp(this, 296),
                getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 64));
        root.addView(grid, new LinearLayout.LayoutParams(size, size));
        grid.setListener(new PatternView.Listener() {
            @Override
            public void onPattern(List<Integer> cells) {
                pattern(cells);
            }
        });

        if (mode == MODE_VERIFY && Security.usesFingerprint(this)) {
            TextView print = Ui.centered(this, "Use fingerprint", 13f, Ui.ACCENT);
            print.setPadding(0, Ui.dp(this, 18), 0, 0);
            print.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    askFingerprint();
                }
            });
            root.addView(print);
        }
    }

    private void pattern(List<Integer> cells) {
        message.setVisibility(View.GONE);
        if (cells.size() < 4) {
            complain("Join at least four dots.");
            grid.clear();
            return;
        }
        StringBuilder code = new StringBuilder();
        for (int cell : cells) {
            if (code.length() > 0) {
                code.append('-');
            }
            code.append(cell);
        }
        String value = code.toString();
        if (mode == MODE_VERIFY) {
            if (Security.verifyPattern(this, value)) {
                unlock("");
            } else {
                attemptFailed("Wrong pattern. Try again.");
            }
            return;
        }
        if (!confirming) {
            first = value;
            confirming = true;
            grid.clear();
            hint.setText(hintText());
            return;
        }
        if (first != null && first.equals(value)) {
            Security.setPattern(this, value);
            setResult(RESULT_OK);
            finish();
            return;
        }
        confirming = false;
        first = null;
        grid.clear();
        hint.setText(hintText());
        complain("Those did not match. Draw it again.");
    }

    private void complain(String text) {
        message.setText(text);
        message.setVisibility(View.VISIBLE);
    }

    private void askFingerprint() {
        Biometrics.prompt(this, "Unlock EverythingMoe", "Fingerprint",
                new Runnable() {
                    @Override
                    public void run() {
                        unlock("");
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        attempts++;
                        if (attempts >= MAX_ATTEMPTS) {
                            complain("Use the " + (patternMode ? "pattern" : "PIN")
                                    + ", or reset the lock from the spare code.");
                        }
                    }
                });
    }

    /**
     * The way back in when the PIN or the pattern is gone: the code the setup offered
     * once, kept only as a hash, turns the lock off and lets the screen open.
     */
    private void askRecovery() {
        if (!Security.hasRecovery(this)) {
            Pop.of(this)
                    .heading("No spare code")
                    .body("No recovery code was saved for this lock. Clear the app data "
                            + "from the system settings to start again: the directory and "
                            + "the browsing settings come back, the saved passwords do not.")
                    .action("Close", Ui.ACCENT, null)
                    .show();
            return;
        }
        final EditText field = new EditText(this);
        field.setHint("XXXX-XXXX-XXXX");
        field.setHintTextColor(Ui.HINT);
        field.setTextColor(Ui.TEXT);
        field.setSingleLine(true);
        field.setTextSize(16f);
        field.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        field.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(0, 0, 0, Ui.dp(this, 6));
        wrap.addView(field);
        Pop.of(this)
                .heading("Recovery code")
                .body("The twelve characters that were shown when the lock was set up. "
                        + "Using it turns the lock off so the app can be opened again.")
                .extra(wrap)
                .action("Unlock", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        String code = field.getText().toString();
                        if (Security.verifyRecovery(LockActivity.this, code)) {
                            Security.clearLock(LockActivity.this);
                            setResult(RESULT_OK);
                            finish();
                            android.widget.Toast.makeText(LockActivity.this,
                                    "Lock removed - set it again in Settings",
                                    android.widget.Toast.LENGTH_LONG).show();
                        } else {
                            attemptFailed("That code does not match.");
                        }
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private void attemptFailed(String text) {
        attempts++;
        complain(text);
        entered = "";
        if (dots != null) {
            redrawDots();
        }
        if (grid != null) {
            grid.clear();
        }
        if (attempts >= MAX_ATTEMPTS) {
            complain("Five tries. Use the recovery code to start again.");
        }
    }

    @Override
    public void onBackPressed() {
        if (mode == MODE_VERIFY) {
            moveTaskToBack(true);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        LockGate.onLockGone();
        super.onDestroy();
    }
}
