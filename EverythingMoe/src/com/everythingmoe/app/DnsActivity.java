package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.net.VpnService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Private DNS over HTTPS through a local, DNS-only VPN. */
public class DnsActivity extends Activity {

    private static final int REQUEST_VPN = 4107;

    private LinearLayout content;
    private int paintedTheme;
    private String paintedSummary;
    private boolean awaitingConsent;
    private int polls;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) {
                return;
            }
            String now = DnsVpnService.summary(DnsActivity.this);
            if (!now.equals(paintedSummary)) {
                rebuild();
            }
            if (Extras.dnsEnabled(DnsActivity.this)
                    && !DnsVpnService.isRunning() && polls < 30) {
                polls++;
                handler.postDelayed(this, 400);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));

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
        titles.addView(Ui.label(this, "Private DNS", 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, "DNS over HTTPS through a local VPN", 11f,
                Ui.TEXT_DIM, false));
        bar.addView(titles);
        root.addView(bar);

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
        rebuild();

        if (Extras.dnsEnabled(this) && !DnsVpnService.isActive()) {
            startDns();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        if (!awaitingConsent) {
            String now = DnsVpnService.summary(this);
            if (!now.equals(paintedSummary)) {
                rebuild();
            }
        }
        if (!awaitingConsent && Extras.dnsEnabled(this) && !DnsVpnService.isRunning()) {
            polls = 0;
            schedulePoll();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(pollTask);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(pollTask);
        super.onDestroy();
    }

    private void rebuild() {
        if (content == null) {
            return;
        }
        content.removeAllViews();
        paintedSummary = DnsVpnService.summary(this);

        section("Private DNS");
        LinearLayout main = card();
        main.addView(switchRow("Use private DNS",
                statusText(), Extras.dnsEnabled(this), new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        if (isChecked) {
                            startDns();
                        } else {
                            turnOff();
                        }
                    }
                }));

        section("Provider");
        LinearLayout providers = card();
        providers.addView(providerRow(DnsVpnService.PROVIDER_CLOUDFLARE,
                "Cloudflare", DnsVpnService.providerDetail(DnsVpnService.PROVIDER_CLOUDFLARE)));
        providers.addView(divider());
        providers.addView(providerRow(DnsVpnService.PROVIDER_GOOGLE,
                "Google", DnsVpnService.providerDetail(DnsVpnService.PROVIDER_GOOGLE)));

        section("About");
        LinearLayout about = new LinearLayout(this);
        about.setOrientation(LinearLayout.VERTICAL);
        about.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        about.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        about.addView(Ui.label(this, "How private DNS works", 14f, Ui.TEXT, true));
        TextView body = Ui.label(this,
                "Private DNS sends website lookups to Cloudflare or Google over an "
                        + "encrypted HTTPS connection instead of using the phone's normal DNS. "
                        + "Only DNS lookups go through the local VPN; browsing and downloads "
                        + "still use your normal connection. Android asks for VPN permission the "
                        + "first time, and the key icon appears in the status bar while it is on.",
                11.5f, Ui.TEXT_DIM, false);
        body.setLineSpacing(Ui.dp(this, 2), 1f);
        body.setPadding(0, Ui.dp(this, 6), 0, 0);
        about.addView(body);
        TextView hint = Ui.label(this, "If a site still does not load, try the other provider. "
                + "Turning on another VPN replaces this one.", 11f, Ui.HINT, false);
        hint.setLineSpacing(Ui.dp(this, 2), 1f);
        hint.setPadding(0, Ui.dp(this, 8), 0, 0);
        about.addView(hint);
        content.addView(about);
    }

    private String statusText() {
        if (awaitingConsent) {
            return "Waiting for Android's VPN permission\u2026";
        }
        if (!Extras.dnsEnabled(this)) {
            return "Off \u00b7 websites use this phone's DNS";
        }
        int prov = Extras.dnsProvider(this);
        if (DnsVpnService.isRunning()) {
            return "On \u00b7 " + DnsVpnService.providerName(prov)
                    + " over HTTPS \u00b7 key icon in the status bar";
        }
        if (DnsVpnService.isStarting()) {
            return "Starting \u00b7 " + DnsVpnService.providerName(prov) + " over HTTPS";
        }
        return "On \u00b7 waiting to start";
    }

    private void startDns() {
        if (awaitingConsent) {
            return;
        }
        Extras.setDnsEnabled(this, true);
        Intent consent = VpnService.prepare(this);
        if (consent != null) {
            awaitingConsent = true;
            try {
                startActivityForResult(consent, REQUEST_VPN);
            } catch (Exception e) {
                awaitingConsent = false;
                Extras.setDnsEnabled(this, false);
                Toast.makeText(this, "Android's VPN permission screen is unavailable",
                        Toast.LENGTH_LONG).show();
            }
            rebuild();
            return;
        }
        DnsVpnService.start(this, Extras.dnsProvider(this));
        polls = 0;
        schedulePoll();
        rebuild();
    }

    private void turnOff() {
        Extras.setDnsEnabled(this, false);
        awaitingConsent = false;
        handler.removeCallbacks(pollTask);
        DnsVpnService.stop(this);
        rebuild();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_VPN) {
            return;
        }
        awaitingConsent = false;
        if (resultCode == RESULT_OK) {
            DnsVpnService.start(this, Extras.dnsProvider(this));
            polls = 0;
            schedulePoll();
        } else {
            Extras.setDnsEnabled(this, false);
            Toast.makeText(this, "VPN permission is needed for private DNS",
                    Toast.LENGTH_LONG).show();
        }
        rebuild();
    }

    private void schedulePoll() {
        handler.removeCallbacks(pollTask);
        handler.postDelayed(pollTask, 400);
    }

    private void section(String title) {
        TextView label = Ui.label(this, title.toUpperCase(), 11f, Ui.TEXT_DIM, true);
        label.setLetterSpacing(0.14f);
        label.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 8));
        content.addView(label);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        card.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        content.addView(card);
        return card;
    }

    private View switchRow(String title, String subtitle, boolean checked,
                           CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 11), Ui.dp(this, 10), Ui.dp(this, 11));

        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(Ui.label(this, title, 14f, Ui.TEXT, false));
        TextView sub = Ui.label(this, subtitle, 11f, Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        block.addView(sub);
        row.addView(block, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Switch toggle = new Switch(this);
        toggle.setShowText(false);
        Ui.styleSwitch(toggle);
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 8);
        row.addView(toggle, lp);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle.setChecked(!toggle.isChecked());
            }
        });
        row.setClickable(true);
        return row;
    }

    private View providerRow(final int chosen, String title, String detail) {
        boolean selected = Extras.dnsProvider(this) == chosen;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));

        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(Ui.label(this, title, 14f, selected ? Ui.ACCENT : Ui.TEXT, selected));
        TextView sub = Ui.label(this, detail, 11f, Ui.TEXT_DIM, false);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        block.addView(sub);
        row.addView(block, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.addView(Ui.label(this, selected ? "\u2713" : "", 18f, Ui.ACCENT, true));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Extras.dnsProvider(DnsActivity.this) == chosen) {
                    return;
                }
                Extras.setDnsProvider(DnsActivity.this, chosen);
                if (Extras.dnsEnabled(DnsActivity.this)) {
                    startDns();
                } else {
                    rebuild();
                }
            }
        });
        row.setClickable(true);
        return row;
    }

    private View divider() {
        View line = new View(this);
        line.setBackgroundColor(Ui.STROKE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = Ui.dp(this, 16);
        lp.rightMargin = Ui.dp(this, 16);
        line.setLayoutParams(lp);
        return line;
    }
}
