package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The optional account pack. The logo pack ships the marks a directory draws; this
 * separate file ships the profile pictures and screenshots every account row draws,
 * so a reader can choose whether to spend the extra download. It fills the same photo
 * cache every card already reads, so once it lands the account cards open with their
 * pictures and no network at all.
 */
final class AccountsPack {

    private AccountsPack() {
    }

    /** True once this release's account pack is fully unpacked. */
    static boolean installed(Activity activity) {
        return Icons.accountsOnDisk(activity) > 0;
    }

    static void open(final Activity activity) {
        open(activity, null);
    }

    static void open(final Activity activity, final Runnable onFinished) {
        final int total = Catalog.accountSites(activity).size();
        final int present = Icons.accountsOnDisk(activity);

        final ProgressBar bar = new ProgressBar(activity, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(present > 0 ? present : 1);
        bar.setProgress(present > 0 ? present : 0);
        final TextView status = Ui.label(activity,
                present > 0 ? present + " account photos are ready"
                        : total + " account cards, a picture wherever the source has one",
                13f, Ui.TEXT, false);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 18), Ui.dp(activity, 20), Ui.dp(activity, 6));
        box.addView(status);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barParams.topMargin = Ui.dp(activity, 14);
        box.addView(bar, barParams);

        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Download account photos")
                .setView(box)
                .setNegativeButton("Close", null)
                .create();
        final AtomicBoolean stop = new AtomicBoolean(false);
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                stop.set(true);
            }
        });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            // The same surface a card uses, so the dialog belongs to the mode and effect
            // in use instead of the platform's flat grey.
            window.setBackgroundDrawable(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 22f));
            window.setDimAmount(Ui.light ? 0.30f : 0.62f);
        }

        final int[] ready = new int[]{present};
        final int[] stored = new int[]{-1};
        final String[] note = new String[]{null};
        Icons.fillAccounts(activity.getApplicationContext(), total, stop, new Icons.Progress() {
            @Override
            public void onProgress(int done, int count) {
                ready[0] = done;
                if (count > 0) {
                    bar.setMax(count);
                }
                bar.setProgress(done);
                if (dialog.isShowing()) {
                    status.setText(done + " of " + (count > 0 ? count : total) + " account photos");
                }
            }

            @Override
            public void onStage(String label) {
                note[0] = label;
                if (dialog.isShowing()) {
                    status.setText(label);
                }
            }

            @Override
            public void onReady(int count, int count2) {
                stored[0] = count;
            }

            @Override
            public void onDone() {
                // The pack has just replaced the photo copies on disk, so drop the
                // bitmaps the grids already hold and rebind every row in front of us.
                Icons.forget();
                SiteAdapter.refreshAll();
                if (onFinished != null) {
                    onFinished.run();
                }
                if (!dialog.isShowing()) {
                    return;
                }
                int actual = stored[0] < 0 ? ready[0] : stored[0];
                final String summary;
                if (actual > 0) {
                    int left = total - actual;
                    summary = actual + (actual == 1 ? " account photo is ready"
                            : " account photos are ready")
                            + (left > 0 ? "\n" + left
                            + (left == 1 ? " card keeps its initial badge"
                            : " cards keep their initial badge") : "");
                } else if (note[0] != null && note[0].length() > 0) {
                    summary = note[0];
                } else {
                    summary = "No account photos could be fetched";
                }
                status.setText(summary);
                bar.setProgress(bar.getMax());
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText("Done");
                if (actual > 0) {
                    status.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (dialog.isShowing()) {
                                dialog.dismiss();
                            }
                        }
                    }, 1800L);
                }
            }
        });
    }
}
