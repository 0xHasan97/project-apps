package com.everythingmoe.app;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The card the app asks its questions on. A system dialog paints itself from the window
 * theme, one fixed grey whatever mode and effect the app is in; this one is drawn from
 * the same palette as the screen behind it, so a question looks like the app asking it.
 */
final class Pop {

    private final Activity host;
    private final LinearLayout card;
    private final LinearLayout actions;
    private Dialog dialog;

    private Pop(Activity host) {
        this.host = host;
        card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 20f));
        card.setPadding(Ui.dp(host, 22), Ui.dp(host, 20), Ui.dp(host, 22), Ui.dp(host, 6));
        actions = new LinearLayout(host);
        actions.setOrientation(LinearLayout.VERTICAL);
    }

    static Pop of(Activity host) {
        return new Pop(host);
    }

    Pop heading(String value) {
        TextView title = Ui.label(host, value, 17f, Ui.TEXT, true);
        title.setTypeface(android.graphics.Typeface.SERIF);
        title.setPadding(0, 0, 0, Ui.dp(host, 8));
        card.addView(title);
        View line = new View(host);
        line.setBackgroundColor(Ui.light ? Ui.STROKE : 0xFF333333);
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lineParams.bottomMargin = Ui.dp(host, 10);
        card.addView(line, lineParams);
        return this;
    }

    Pop body(String value) {
        TextView text = Ui.label(host, value, 13f, Ui.TEXT_DIM, false);
        text.setLineSpacing(Ui.dp(host, 3), 1f);
        text.setPadding(0, 0, 0, Ui.dp(host, 14));
        card.addView(text);
        return this;
    }

    /** A field or any other view, between the words and the buttons. */
    Pop extra(View view) {
        card.addView(view, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return this;
    }

    Pop action(String label, int colour, final Runnable run) {
        if (actions.getParent() == null) {
            card.addView(actions, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (actions.getChildCount() > 0) {
            View line = new View(host);
            line.setBackgroundColor(Ui.STROKE);
            actions.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        TextView button = Ui.label(host, label, 14f, colour, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(Ui.dp(host, 6), Ui.dp(host, 15), Ui.dp(host, 6), Ui.dp(host, 15));
        android.graphics.drawable.GradientDrawable mask = new android.graphics.drawable.GradientDrawable();
        mask.setCornerRadius(Ui.dp(host, 10f));
        mask.setColor(0xFFFFFFFF);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Ui.withAlpha(Ui.TEXT, 0.10f)),
                null, mask));
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
                if (run != null) {
                    run.run();
                }
            }
        });
        actions.addView(button, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return this;
    }

    void dismiss() {
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
    }

    void show() {
        dialog = new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        ScrollView scroll = new ScrollView(host);
        scroll.setClipToPadding(false);
        scroll.addView(card, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(scroll);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.55f;
            window.setAttributes(params);
        }
        card.setAlpha(0f);
        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        dialog.show();
        if (window != null) {
            int screen = host.getResources().getDisplayMetrics().widthPixels;
            int width = Math.min(Ui.dp(host, 420), (int) (screen * 0.88f));
            window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        }
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
    }
}
