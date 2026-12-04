package com.everythingmoe.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The logo download, in one place: the row in Settings opens it, and a launch whose icon
 * cache is empty opens it by itself, so a first install fills the catalogue without the
 * reader having to find the row. The panel is drawn like a card, so it takes the mode
 * and the effect in use rather than the platform grey.
 */
final class LogoPack {

    /** A launch already offered the download; one dialog per process is enough. */
    private static boolean offered;

    private LogoPack() {
    }

    /** True when no icon has ever been written, which is a first install or a clearing. */
    static boolean cold(Activity activity) {
        return Icons.iconsOnDisk(activity) == 0;
    }

    /** Offered once after the first screen is drawn, and only while the cache is empty. */
    static void firstRun(final Activity activity) {
        if (offered || !cold(activity)) {
            return;
        }
        offered = true;
        activity.getWindow().getDecorView().post(new Runnable() {
            @Override
            public void run() {
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    open(activity, true);
                }
            }
        });
    }

    /**
     * automatic means the first launch started it: the dialog closes itself when the pack
     * is in place, because nobody asked for it and there is nothing left to read.
     */
    static void open(final Activity activity, final boolean automatic) {
        List<Catalog.Site> sites = Catalog.allSites(activity, Extras.nsfwEnabled(activity));
        final int total = sites.size();
        final List<String[]> items = new ArrayList<String[]>(total);
        for (Catalog.Site site : sites) {
            items.add(new String[]{site.url, site.iconUrl});
        }

        final ProgressBar bar = new ProgressBar(activity, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(total);
        bar.setProgress(0);
        final TextView status = Ui.label(activity, "0 of " + total + " logos", 13f, Ui.TEXT, false);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 18), Ui.dp(activity, 20), Ui.dp(activity, 6));
        box.addView(status);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barParams.topMargin = Ui.dp(activity, 14);
        box.addView(bar, barParams);

        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Download site logos")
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

                final int[] ready = new int[]{0};
        final int[] stored = new int[]{-1};
        final String[] note = new String[]{null};
        Icons.fillAll(activity.getApplicationContext(), items, stop, new Icons.Progress() {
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
            // A pack that has just landed is the copy every card must draw, so the
            // bitmaps the grids already hold are dropped and the rows are rebound.
            Icons.forget();
            SiteAdapter.refreshAll();
            if (!dialog.isShowing()) {
                return;
            }
            bar.setProgress(bar.getMax());
            if (automatic) {
                dialog.dismiss();
                return;
            }
            int actual = stored[0] < 0 ? ready[0] : stored[0];
            if (actual >= total) {
                status.setText(total == 1 ? "1 logo ready" : "All " + total + " logos ready");
            } else if (actual > 0) {
                int missing = total - actual;
                status.setText(actual + " of " + total + " logos ready"
                        + "\n" + (missing == 1
                        ? "One host publishes no mark and keeps its letter badge"
                        : missing + " hosts publish no mark and keep their letter badges"));
            } else if (note[0] != null && note[0].length() > 0) {
                status.setText(note[0]);
            } else {
                status.setText("No logos could be fetched");
            }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText("Done");
        }
        });
    }
}
