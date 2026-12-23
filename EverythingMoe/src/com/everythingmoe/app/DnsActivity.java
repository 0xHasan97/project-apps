package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.net.VpnService;
import android.provider.Settings;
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

/** Private DNS over HTTPS through a local, DNS-only VPN, scoped to this app. */
public class DnsActivity extends Activity {

    private static final int REQUEST_VPN = 4107;
    private static final int REQUEST_WARP_VPN = 4108;

    private LinearLayout content;
    private int paintedTheme;
    private String paintedSummary;
    private boolean awaitingConsent;
    private boolean awaitingWarpConsent;
    private boolean pendingDnsStart;
    private int polls;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) {
                return;
            }
            if (pendingDnsStart && !WarpVpn.isActive()) {
                pendingDnsStart = false;
                proceedDnsStart();
                return;
            }
            if (!screenKey().equals(paintedSummary)) {
                rebuild();
            }
            boolean waitDns = Extras.dnsEnabled(DnsActivity.this)
                    && DnsVpnService.strictPrivateDns(DnsActivity.this) == null
                    && !DnsVpnService.isRunning()
                    && (pendingDnsStart || WarpVpn.isActive() || polls < 30);
            boolean waitWarp = WarpVpn.supported()
                    && Extras.warpEnabled(DnsActivity.this)
                    && !WarpVpn.isRunning()
                    && WarpVpn.error() == null
                    && WarpVpn.isActive();
            if ((waitDns || waitWarp) && polls < 125) {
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
        titles.addView(Ui.label(this, R.string.lbl_private_dns_vpn, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_app_only_dns_and, 11f,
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

        String strict = DnsVpnService.strictPrivateDns(this);
        if (strict != null) {
            if (DnsVpnService.isActive()) {
                DnsVpnService.stop(this);
            }
            if (Extras.dnsEnabled(this)) {
                Extras.setDnsEnabled(this, false);
            }
        }
        if (WarpVpn.supported() && Extras.warpEnabled(this) && Extras.dnsEnabled(this)) {
            Extras.setDnsEnabled(this, false);
        }
        rebuild();

        if (strict == null && Extras.dnsEnabled(this) && !DnsVpnService.isActive()
                && !WarpVpn.isActive() && !(WarpVpn.supported() && Extras.warpEnabled(this))) {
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
        String strict = DnsVpnService.strictPrivateDns(this);
        if (strict != null) {
            if (DnsVpnService.isActive()) {
                DnsVpnService.stop(this);
            }
            if (Extras.dnsEnabled(this)) {
                Extras.setDnsEnabled(this, false);
            }
        }
        if (!awaitingWarpConsent) {
            WarpVpn.resume(this);
        }
        if (!awaitingConsent && !awaitingWarpConsent) {
            if (!screenKey().equals(paintedSummary)) {
                rebuild();
            }
        }
        boolean waiting = (Extras.dnsEnabled(this) && !DnsVpnService.isRunning())
                || (WarpVpn.supported() && Extras.warpEnabled(this)
                && WarpVpn.isActive() && !WarpVpn.isRunning() && WarpVpn.error() == null)
                || pendingDnsStart;
        if (!awaitingConsent && !awaitingWarpConsent && waiting) {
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
        paintedSummary = screenKey();
        String strict = DnsVpnService.strictPrivateDns(this);

        if (strict != null) {
            section("Action needed");
            LinearLayout warning = new LinearLayout(this);
            warning.setOrientation(LinearLayout.VERTICAL);
            warning.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
            warning.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
            warning.addView(Ui.label(this, R.string.lbl_phone_private_dns_is, 14f, Ui.ACCENT, true));
            TextView note = Ui.label(this,
                    "Android is using " + strict + " for every network, even for VPNs. "
                            + "EverythingMoe's DNS-over-HTTPS mode cannot use its own DNS until "
                            + "the phone's Private DNS is turned off. Full VPN (Cloudflare WARP) "
                            + "below still works with it on. Open your phone's network settings "
                            + "and set Private DNS to Off (or Automatic), then come back here. "
                            + "This does not change other apps' DNS.",
                    11.5f, Ui.TEXT_DIM, false);
            note.setLineSpacing(Ui.dp(this, 2), 1f);
            note.setPadding(0, Ui.dp(this, 6), 0, 0);
            warning.addView(note);
            TextView open = Ui.label(this, R.string.lbl_open_phone_network_settings, 13f, 0xFFFFFFFF, true);
            open.setGravity(Gravity.CENTER);
            open.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
            open.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
            open.setClickable(true);
            open.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openPhoneNetworkSettings();
                }
            });
            LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            openLp.topMargin = Ui.dp(this, 12);
            warning.addView(open, openLp);
            content.addView(warning);
        }

        section("Full VPN \u00b7 all sites");
        LinearLayout warpCard = card();
        boolean warpChecked = WarpVpn.supported() && Extras.warpEnabled(this);
        warpCard.addView(switchRow("Cloudflare WARP", statusWarpText(), warpChecked,
                WarpVpn.supported(), new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        if (isChecked) {
                            startWarp();
                        } else {
                            turnOffWarp();
                        }
                    }
                }));
        TextView warpNote = Ui.label(this,
                "Routes all internet traffic from EverythingMoe (every website and download) "
                        + "through Cloudflare WARP. Other apps are not included and stay on the "
                        + "phone's normal connection. Works even when the phone's Private DNS "
                        + "is set to a hostname. Android asks for VPN permission the first time; "
                        + "the key icon appears in the status bar while it is on.",
                11f, Ui.HINT, false);
        warpNote.setLineSpacing(Ui.dp(this, 2), 1f);
        warpNote.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 10));
        warpCard.addView(warpNote);

        section("Private DNS \u00b7 lookups only");
        LinearLayout main = card();
        boolean enabled = Extras.dnsEnabled(this) && strict == null;
        main.addView(switchRow("Use private DNS",
                statusText(), enabled, true, new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        if (isChecked) {
                            if (DnsVpnService.strictPrivateDns(DnsActivity.this) != null) {
                                Toast.makeText(DnsActivity.this,
                                        "Turn off phone Private DNS first",
                                        Toast.LENGTH_LONG).show();
                                rebuild();
                                return;
                            }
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
        about.addView(Ui.label(this, R.string.lbl_how_private_dns_works, 14f, Ui.TEXT, true));
        TextView body = Ui.label(this,
                "Private DNS sends EverythingMoe's website lookups to Cloudflare or Google "
                        + "over an encrypted HTTPS connection instead of using the phone's "
                        + "normal DNS. Only this app uses the tunnel; other apps keep the "
                        + "phone's DNS. Only DNS lookups go through the local VPN; browsing "
                        + "and downloads still use your normal connection. Android asks for "
                        + "VPN permission the first time, and the key icon appears in the "
                        + "status bar while it is on. Full VPN (WARP) and Private DNS replace "
                        + "each other: turning one on turns the other off.",
                11.5f, Ui.TEXT_DIM, false);
        body.setLineSpacing(Ui.dp(this, 2), 1f);
        body.setPadding(0, Ui.dp(this, 6), 0, 0);
        about.addView(body);
        TextView hint = Ui.label(this, "Other apps keep the phone's normal DNS while this "
                + "is on. If a site still does not load, try the other provider or turn on "
                + "Full VPN (WARP), which routes all of this app's traffic and can reach sites "
                + "blocked on the local network. Turning on another VPN may replace this one. "
                + "If your phone's own Private DNS is set to a hostname, set it to Off first "
                + "for DNS mode; WARP works either way.",
                11f, Ui.HINT, false);
        hint.setLineSpacing(Ui.dp(this, 2), 1f);
        hint.setPadding(0, Ui.dp(this, 8), 0, 0);
        about.addView(hint);
        content.addView(about);
    }

    private String statusText() {
        String strict = DnsVpnService.strictPrivateDns(this);
        if (strict != null) {
            return "Blocked \u00b7 phone Private DNS is " + strict;
        }
        if (awaitingConsent) {
            return "Waiting for Android's VPN permission\u2026";
        }
        if (!Extras.dnsEnabled(this)) {
            return "Off \u00b7 this app uses the phone's DNS";
        }
        int prov = Extras.dnsProvider(this);
        if (DnsVpnService.isRunning()) {
            return "On \u00b7 " + DnsVpnService.providerName(prov)
                    + " over HTTPS \u00b7 this app only";
        }
        if (DnsVpnService.isStarting()) {
            return "Starting \u00b7 " + DnsVpnService.providerName(prov)
                    + " over HTTPS \u00b7 this app only";
        }
        return "On \u00b7 waiting to start";
    }

    private String statusWarpText() {
        String err = WarpVpn.error();
        if (awaitingWarpConsent) {
            return "Waiting for Android's VPN permission\u2026";
        }
        if (!Extras.warpEnabled(this)) {
            if (err != null && !err.isEmpty()) {
                return "Off \u00b7 " + err;
            }
            return "Off \u00b7 every site in this app uses the normal connection";
        }
        if (WarpVpn.isRunning()) {
            return "On \u00b7 Cloudflare WARP \u00b7 all sites, this app only";
        }
        if (WarpVpn.isActive()) {
            return "Starting \u00b7 connecting to Cloudflare WARP\u2026";
        }
        if (err != null && !err.isEmpty()) {
            return "Off \u00b7 " + err;
        }
        return "On \u00b7 waiting to start";
    }

    private String screenKey() {
        String strict = DnsVpnService.strictPrivateDns(this);
        return (strict == null ? "" : strict)
                + "|" + DnsVpnService.summary(this)
                + "|" + WarpVpn.summary(this)
                + "|" + WarpVpn.isActive()
                + "|" + Extras.dnsEnabled(this)
                + "|" + Extras.warpEnabled(this)
                + "|" + pendingDnsStart
                + "|" + awaitingConsent
                + "|" + awaitingWarpConsent;
    }

    private void openPhoneNetworkSettings() {
        String[] direct = {
                "android.settings.PRIVATE_DNS_SETTINGS",
                "wireless.settings.PRIVATE_DNS_SETTINGS"
        };
        for (String action : direct) {
            try {
                startActivity(new Intent(action));
                return;
            } catch (Exception ignored) {
            }
        }
        try {
            startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(this, "Open your phone's network settings and turn Private DNS off",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void startDns() {
        if (awaitingConsent || awaitingWarpConsent || pendingDnsStart) {
            return;
        }
        String strict = DnsVpnService.strictPrivateDns(this);
        if (strict != null) {
            Extras.setDnsEnabled(this, false);
            Toast.makeText(this, "Turn off phone Private DNS first",
                    Toast.LENGTH_LONG).show();
            rebuild();
            return;
        }
        Extras.setDnsEnabled(this, true);
        WarpVpn.clearError();
        if (Extras.warpEnabled(this) || WarpVpn.isActive()) {
            turnOffWarp();
        }
        if (WarpVpn.isActive()) {
            pendingDnsStart = true;
            polls = 0;
            schedulePoll();
            rebuild();
            return;
        }
        proceedDnsStart();
    }

    private void proceedDnsStart() {
        String strict = DnsVpnService.strictPrivateDns(this);
        if (strict != null) {
            Extras.setDnsEnabled(this, false);
            pendingDnsStart = false;
            Toast.makeText(this, "Turn off phone Private DNS first",
                    Toast.LENGTH_LONG).show();
            rebuild();
            return;
        }
        if (WarpVpn.isActive()) {
            pendingDnsStart = true;
            schedulePoll();
            rebuild();
            return;
        }
        Extras.setDnsEnabled(this, true);
        Intent consent = VpnService.prepare(this);
        if (consent != null) {
            pendingDnsStart = false;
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
        pendingDnsStart = false;
        DnsVpnService.start(this, Extras.dnsProvider(this));
        polls = 0;
        schedulePoll();
        rebuild();
    }

    private void turnOff() {
        Extras.setDnsEnabled(this, false);
        pendingDnsStart = false;
        awaitingConsent = false;
        handler.removeCallbacks(pollTask);
        DnsVpnService.stop(this);
        rebuild();
    }

    private void startWarp() {
        if (awaitingWarpConsent || !WarpVpn.supported()) {
            return;
        }
        Extras.setWarpEnabled(this, true);
        WarpVpn.clearError();
        if (Extras.dnsEnabled(this) || DnsVpnService.isActive()) {
            Extras.setDnsEnabled(this, false);
            pendingDnsStart = false;
            DnsVpnService.stop(this);
        }
        Intent consent = VpnService.prepare(this);
        if (consent != null) {
            awaitingWarpConsent = true;
            try {
                startActivityForResult(consent, REQUEST_WARP_VPN);
            } catch (Exception e) {
                awaitingWarpConsent = false;
                Extras.setWarpEnabled(this, false);
                Toast.makeText(this, "Android's VPN permission screen is unavailable",
                        Toast.LENGTH_LONG).show();
            }
            rebuild();
            return;
        }
        WarpVpn.start(this);
        polls = 0;
        schedulePoll();
        rebuild();
    }

    private void turnOffWarp() {
        awaitingWarpConsent = false;
        WarpVpn.stop(this);
        polls = 0;
        schedulePoll();
        rebuild();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_VPN) {
            awaitingConsent = false;
            if (resultCode == RESULT_OK && Extras.dnsEnabled(this)) {
                DnsVpnService.start(this, Extras.dnsProvider(this));
                polls = 0;
                schedulePoll();
            } else if (resultCode != RESULT_OK) {
                Extras.setDnsEnabled(this, false);
                Toast.makeText(this, "VPN permission is needed for private DNS",
                        Toast.LENGTH_LONG).show();
            }
            rebuild();
            return;
        }
        if (requestCode == REQUEST_WARP_VPN) {
            awaitingWarpConsent = false;
            if (resultCode == RESULT_OK && Extras.warpEnabled(this)) {
                WarpVpn.start(this);
                polls = 0;
                schedulePoll();
            } else if (resultCode != RESULT_OK) {
                Extras.setWarpEnabled(this, false);
                Toast.makeText(this, "VPN permission is needed for Full VPN (WARP)",
                        Toast.LENGTH_LONG).show();
            }
            rebuild();
        }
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

    private View switchRow(String title, String subtitle, boolean checked, boolean available,
                           CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 11), Ui.dp(this, 10), Ui.dp(this, 11));
        if (!available) {
            row.setAlpha(0.55f);
        }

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
        toggle.setEnabled(available);
        toggle.setOnCheckedChangeListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 8);
        row.addView(toggle, lp);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (available && toggle.isEnabled()) {
                    toggle.setChecked(!toggle.isChecked());
                }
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
