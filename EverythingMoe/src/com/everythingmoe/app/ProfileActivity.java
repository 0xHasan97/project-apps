package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The profile the app keeps for this device: the picture and the name at the top,
 * the account behind them, and the two ways to change either - by hand, or by
 * taking them from a Google account.
 */
public class ProfileActivity extends Activity {

    private static final int REQUEST_EDIT = 3101;
    private static final int REQUEST_GOOGLE = 3102;

    private LinearLayout content;

    /** The theme and the profile this screen was drawn with, so a change can rebuild it. */
    private int paintedTheme;
    private int paintedVersion;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        paintedVersion = Profiles.version(this);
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
        titles.addView(Ui.label(this, R.string.lbl_profiles, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_the_name_and_picture, 11f,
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
        if (content != null && paintedVersion != Profiles.version(this)) {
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

    private void rebuild() {
        paintedVersion = Profiles.version(this);
        content.removeAllViews();
        addProfileCard();
        addDetailsCard();
        addNote();
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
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

    private View textRow(String title, String subtitle) {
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

    /** The disc, the name, where the name comes from, and the two buttons under it. */
    private void addProfileCard() {
        LinearLayout card = card();
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 20));

        int size = Ui.dp(this, 96);
        FrameLayout disc = new FrameLayout(this);
        FrameLayout.LayoutParams discLp = new FrameLayout.LayoutParams(size, size);
        disc.setLayoutParams(discLp);

        ImageView photo = new ImageView(this);
        photo.setImageBitmap(Profiles.avatar(this, size));
        photo.setScaleType(ImageView.ScaleType.FIT_XY);
        disc.addView(photo, new FrameLayout.LayoutParams(size, size));

        int badge = Ui.dp(this, 30);
        ImageView pencil = new ImageView(this);
        pencil.setImageResource(R.drawable.ic_edit);
        pencil.setColorFilter(Ui.ON_ACCENT);
        pencil.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pencil.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        pencil.setBackground(Ui.circle(Ui.ACCENT, 20f));
        FrameLayout.LayoutParams pencilLp = new FrameLayout.LayoutParams(badge, badge,
                Gravity.BOTTOM | Gravity.RIGHT);
        disc.addView(pencil, pencilLp);

        hero.addView(disc);

        TextView name = Ui.label(this, Profiles.name(this), 21f, Ui.TEXT, true);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, Ui.dp(this, 14), 0, 0);
        hero.addView(name);

        TextView status = Ui.label(this, Profiles.status(this), 12f, Ui.TEXT_DIM, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, Ui.dp(this, 4), 0, 0);
        hero.addView(status);

        hero.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openEditor();
            }
        });

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        buttons.setPadding(0, Ui.dp(this, 18), 0, 0);
        buttons.addView(primaryButton("Edit profile", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openEditor();
            }
        }));

        if (Profiles.googleConnected(this)) {
            TextView disconnect = outlineButton("Disconnect Google Account", Ui.RED,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            confirmDisconnect();
                        }
                    });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 9);
            buttons.addView(disconnect, lp);

            TextView signOut = Ui.label(this, R.string.lbl_sign_out_of_google, 13f, Ui.TEXT_DIM, false);
            signOut.setGravity(Gravity.CENTER);
            signOut.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
            signOut.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmSignOut();
                }
            });
            buttons.addView(signOut);
        } else {
            View google = googleButton();
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 9);
            buttons.addView(google, lp);
        }
        hero.addView(buttons);
        row(card, hero);
    }

    /** The lock rows: what is on, and what each one is set to. */
    private void addDetailsCard() {
        LinearLayout card = card();
        row(card, textRow("Profile name", Profiles.name(this)));
        String photo = Profiles.hasPhoto(this)
                ? (Profiles.customPhoto(this) ? "Picture from your gallery"
                : Profiles.googleConnected(this) ? "Picture from Google" : "Saved picture")
                : "Default anonymous avatar";
        row(card, textRow("Profile photo", photo));
        row(card, textRow("Account", Profiles.googleConnected(this)
                ? Profiles.googleEmail(this)
                : "Anonymous - not signed in"));
    }

    private void addNote() {
        TextView note = Ui.label(this, "The app works the same anonymously. Connecting an "
                + "account only fills in the name and the picture, and it never replaces a "
                + "name or a photo you set yourself.", 11f, Ui.HINT, false);
        note.setPadding(Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6), 0);
        note.setLineSpacing(Ui.dp(this, 2), 1f);
        content.addView(note);
    }

    // ---------------------------------------------------------------- buttons

    private LinearLayout buttonShell(String label, float sp) {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setGravity(Gravity.CENTER);
        shell.setPadding(Ui.dp(this, 12), Ui.dp(this, 13), Ui.dp(this, 12), Ui.dp(this, 13));
        shell.addView(Ui.label(this, label, sp, Ui.TEXT, true));
        shell.setClickable(true);
        return shell;
    }

    private View primaryButton(String label, View.OnClickListener listener) {
        TextView button = Ui.label(this, label, 14f, Ui.ACCENT, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(0, Ui.dp(this, 13), 0, Ui.dp(this, 13));
        button.setBackground(Ui.rounded(this, Ui.withAlpha(Ui.ACCENT, 0.14f),
                Ui.withAlpha(Ui.ACCENT, 0.45f), 14f));
        button.setOnClickListener(listener);
        return button;
    }

    private TextView outlineButton(String label, int color, View.OnClickListener listener) {
        TextView button = Ui.label(this, label, 14f, color, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(0, Ui.dp(this, 13), 0, Ui.dp(this, 13));
        button.setBackground(Ui.rounded(this, Ui.withAlpha(color, 0.10f),
                Ui.withAlpha(color, 0.40f), 14f));
        button.setOnClickListener(listener);
        return button;
    }

    /** The button Google asks for: white, with the mark on the left and the words on it. */
    private View googleButton() {
        int light = Ui.light ? 0xFFFFFFFF : 0xFFF7F8FA;
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setGravity(Gravity.CENTER);
        shell.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        shell.setBackground(Ui.rounded(this, light, 0xFFDADCE0, 14f));

        int mark = Ui.dp(this, 20);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_google_g);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        shell.addView(logo, new LinearLayout.LayoutParams(mark, mark));

        TextView label = Ui.label(this, R.string.lbl_connect_google_account_2, 14f, 0xFF1F1F1F, true);
        label.setPadding(Ui.dp(this, 10), 0, 0, 0);
        shell.addView(label);

        shell.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openGoogle();
            }
        });
        return shell;
    }

    // ------------------------------------------------------------------ edits

    private void openEditor() {
        startActivityForResult(new Intent(this, ProfileEditActivity.class), REQUEST_EDIT);
    }

    private void openGoogle() {
        startActivityForResult(new Intent(this, GoogleConnectActivity.class), REQUEST_GOOGLE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_EDIT || requestCode == REQUEST_GOOGLE) {
            rebuild();
            if (requestCode == REQUEST_GOOGLE && resultCode == RESULT_OK) {
                toast("Google account connected");
            }
        }
    }

    private void toast(String message) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void confirmDisconnect() {
        Pop.of(this)
                .heading("Disconnect Google Account")
                .body("Your name and picture can stay as they are, or the profile can go "
                        + "back to the default Anonymous one. Signing out of Google on the "
                        + "web stays untouched.")
                .action("Keep my profile", Ui.ACCENT, new Runnable() {
                    @Override
                    public void run() {
                        Profiles.disconnectGoogle(ProfileActivity.this, false);
                        rebuild();
                    }
                })
                .action("Reset to Anonymous", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        Profiles.disconnectGoogle(ProfileActivity.this, true);
                        rebuild();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    /**
     * Signing out is the stronger of the two: the link goes, and the Google session the
     * browser holds is expired, so the next connect starts from the account screen.
     */
    private void confirmSignOut() {
        Pop.of(this)
                .heading("Sign out of Google")
                .body("The Google session inside this app is cleared, so connecting again "
                        + "asks which account to use. Your name and picture stay as they "
                        + "are, and the Google account on the phone itself is untouched.")
                .action("Sign out", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        GoogleSession.signOut(ProfileActivity.this);
                        Profiles.disconnectGoogle(ProfileActivity.this, false);
                        rebuild();
                        toast("Signed out of Google");
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }
}
