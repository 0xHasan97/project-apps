package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/** Receives Google's redirect, exchanges the code, then lets the backup screen know. */
public final class DriveAuthActivity extends Activity {

    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        if (savedInstanceState != null) {
            finish();
            return;
        }
        // The consent runs in this app's own browser, one screen behind; the answer
        // takes its place rather than piling on top of it.
        setFinishOnTouchOutside(false);
        Themes.apply(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackground(Ui.background(this));
        root.setPadding(Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 28));

        TextView title = Ui.label(this, R.string.lbl_google_drive, 24f, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        status = Ui.label(this, R.string.lbl_finishing_the_connection, 13f, Ui.TEXT_DIM, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 22));
        root.addView(status);

        ProgressBar bar = new ProgressBar(this);
        bar.setIndeterminate(true);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        SystemBars.install(this, root);

        Uri data = getIntent().getData();
        if (data == null) {
            fail("Google Drive did not return an answer");
            return;
        }
        String error = data.getQueryParameter("error");
        if (error != null) {
            String message = data.getQueryParameter("error_description");
            fail(message == null || message.length() == 0
                    ? "Google Drive was not connected" : message);
            return;
        }
        final String code = data.getQueryParameter("code");
        String state = data.getQueryParameter("state");
        if (code == null || code.length() == 0) {
            fail("Google Drive did not return a code");
            return;
        }
        if (state == null || !state.equals(DriveAuth.pendingState(this))) {
            fail("That answer did not come from this request");
            return;
        }
        status.setText("Setting up the private Drive folder...");
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                try {
                    DriveAuth.exchange(DriveAuthActivity.this, code);
                    DriveSync.setup(DriveAuthActivity.this, new DriveSync.Done() {
                        @Override
                        public void done(final boolean ok, final String message) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (!ok) {
                                        fail(message);
                                        return;
                                    }
                                    Toast.makeText(DriveAuthActivity.this, message,
                                            Toast.LENGTH_LONG).show();
                                    Intent screen = new Intent(DriveAuthActivity.this,
                                            BackupActivity.class);
                                    screen.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                    startActivity(screen);
                                    finish();
                                }
                            });
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            String message = e.getMessage();
                            fail(message == null || message.length() == 0
                                    ? "Google Drive was not connected" : message);
                        }
                    });
                }
            }
        }).start();
    }

    private void fail(String message) {
        if (status != null) {
            status.setText(message);
            status.setTextColor(Ui.RED);
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        finish();
    }
}
