package com.everythingmoe.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

/**
 * One window for the block lists and nothing else: whether ads are stopped, whether
 * trackers are stopped, and the lists behind them.
 */
public class AdsToolsActivity extends Activity {

    private int paintedTheme;
    private LinearLayout content;
    private PackInstaller.Manifest listManifest;
    private boolean listWasRunning;
    private final PackInstaller.Listener packListener = new PackInstaller.Listener() {
        @Override
        public void onPackState() {
            checkListDone();
            rebuild();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        buildUi();
        BlockLists.PACK.addListener(packListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        rebuild();
        BlockLists.checkForUpdate(this, new PackInstaller.ManifestCallback() {
            @Override
            public void onManifest(PackInstaller.Manifest manifest) {
                if (isFinishing()) {
                    return;
                }
                listManifest = manifest;
                rebuild();
            }
        });
    }

    @Override
    protected void onDestroy() {
        BlockLists.PACK.removeListener(packListener);
        super.onDestroy();
    }

    /** Read the lists again once an update lands, then repaint the host counts. */
    private void checkListDone() {
        PackInstaller.Pack pack = BlockLists.PACK;
        if (listWasRunning && !pack.running
                && (pack.error == null || pack.error.length() == 0)) {
            BlockLists.reload(AdsToolsActivity.this);
            if (content != null) {
                content.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!isFinishing()) {
                            rebuild();
                        }
                    }
                }, 900L);
            }
        }
        listWasRunning = pack.running;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.SURFACE);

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
        titles.addView(Ui.label(this, R.string.lbl_ads_trackers, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_what_the_block_lists, 11f, Ui.TEXT_DIM, false));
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
        Blocker.warmUp(getApplicationContext());
        rebuild();
    }

    private void rebuild() {
        if (content == null) {
            return;
        }
        content.removeAllViews();

        LinearLayout blocking = card("Blocking");
        // One list stops ads; the tracker list rides on the same switch, so there is one
        // honest switch rather than a second one that would do nothing on its own.
        blocking.addView(switchRow("Block ads and trackers",
                "Known ad hosts, ad paths and tracker hosts are refused before the page "
                        + "loads, together with the cosmetic filters that hide empty ad frames.",
                Extras.adBlockEnabled(this), new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setAdBlockEnabled(AdsToolsActivity.this, isChecked);
                        Extras.bumpVersion(AdsToolsActivity.this);
                    }
                }));
        blocking.addView(switchRow("Aggressive mode",
                "Also stops pages from loading inside other pages' frames, where many "
                        + "popups live.",
                Extras.aggressive(this), new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setAggressive(AdsToolsActivity.this, isChecked);
                        Extras.bumpVersion(AdsToolsActivity.this);
                    }
                }));
        content.addView(blocking);

        LinearLayout lists = card("The lists");
        lists.addView(listPackRow());
        adsRow(lists, "Blocked hosts", Blocker.adHosts() + " ad hosts and " + Blocker.trackerHosts()
                + " tracker hosts from the public lists, plus any of your own.");
        adsRow(lists, "Blocked paths", "Address patterns inside a link that give away an ad, "
                + "such as advertisement and sponsor paths.");
        adsRow(lists, "Hidden by CSS", "The cosmetic filters that take the empty ad frames "
                + "away after the page loads.");
        content.addView(lists);

        LinearLayout under = card("Under the hood");
        TextView state = Ui.label(this, Blocker.ready()
                        ? "Lists ready: " + (Blocker.adHosts() + Blocker.trackerHosts()) + " hosts"
                        : "Preparing the lists\u2026",
                12f, Blocker.ready() ? Ui.TEXT_DIM : Ui.HINT, false);
        under.addView(state);
        TextView note = Ui.label(this, "Tracking, ad and cosmetic lists are read from the "
                + "app's own files through Blocker. Nothing leaves the phone.", 11f, Ui.HINT, false);
        note.setPadding(0, Ui.dp(this, 6), 0, 0);
        under.addView(note);
        content.addView(under);
    }

    /** The list pack row: installed version, update badge, download progress and action. */
    private View listPackRow() {
        final PackInstaller.Pack pack = BlockLists.PACK;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.label(this, R.string.lbl_list_pack, 14f, Ui.TEXT, false);
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        boolean update = BlockLists.updateAvailable(this, listManifest);
        if (update && !pack.running) {
            TextView badge = Ui.label(this, R.string.lbl_update_available, 11f, Ui.ACCENT, true);
            head.addView(badge);
        }
        row.addView(head);

        String installed = "Version " + BlockLists.installedVersion(this)
                + (BlockLists.installed(this) ? " installed" : " bundled in the app");
        boolean running = pack.running;
        boolean failed = !running && pack.error != null && pack.error.length() > 0;
        String detail;
        if (running && pack.stage == 1) {
            long total = pack.total > 0 ? pack.total : 1;
            long done = Math.min(pack.done, total);
            detail = "Downloading lists\u2026 " + (done * 100 / total) + "%  \u00b7  "
                    + mb(done) + " of " + mb(total) + " MB";
        } else if (running) {
            detail = "Unpacking lists\u2026";
        } else if (failed) {
            detail = pack.error;
        } else if (listManifest == null) {
            detail = installed + ". Tap to check for newer lists from GitHub.";
        } else if (update) {
            detail = installed + ". New lists, version " + listManifest.version
                    + " (" + mb(listManifest.bytes) + " MB) are ready.";
        } else {
            detail = installed + ". The lists are up to date.";
        }
        TextView more = Ui.label(this, detail, 11f, failed ? Ui.RED : Ui.TEXT_DIM, false);
        more.setPadding(0, Ui.dp(this, 2), 0, 0);
        row.addView(more);

        final TextView action = Ui.label(this, R.string.lbl_sym_blank, 12f, Ui.ACCENT, true);
        action.setPadding(0, Ui.dp(this, 8), 0, 0);
        if (running) {
            action.setText("Cancel");
            action.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pack.cancel();
                }
            });
        } else if (listManifest != null && update) {
            action.setText("Update lists (" + mb(listManifest.bytes) + " MB)");
            action.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    listWasRunning = true;
                    pack.start(AdsToolsActivity.this);
                    rebuild();
                }
            });
        } else if (listManifest == null || failed) {
            action.setText("Check for updates");
            action.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    listManifest = null;
                    pack.error = "";
                    BlockLists.checkForUpdate(AdsToolsActivity.this,
                            new PackInstaller.ManifestCallback() {
                                @Override
                                public void onManifest(PackInstaller.Manifest manifest) {
                                    if (isFinishing()) {
                                        return;
                                    }
                                    listManifest = manifest;
                                    rebuild();
                                }
                            });
                }
            });
        } else {
            action.setVisibility(View.GONE);
        }
        row.addView(action);
        return row;
    }

    private static String mb(long bytes) {
        return String.format(Locale.US, "%.1f", bytes / (1024.0 * 1024.0));
    }

    /** The lists themselves open the same screens the block settings offer. */
    private void adsRow(LinearLayout card, String title, String detail) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        row.addView(Ui.label(this, title, 14f, Ui.TEXT, false));
        TextView more = Ui.label(this, detail, 11f, Ui.TEXT_DIM, false);
        more.setPadding(0, Ui.dp(this, 2), 0, 0);
        row.addView(more);
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new android.content.Intent(AdsToolsActivity.this,
                        ExtensionsActivity.class));
            }
        });
        card.addView(row);
    }

    private View switchRow(String title, String detail,
            boolean on, CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.label(this, title, 14f, Ui.TEXT, false));
        TextView more = Ui.label(this, detail, 11f, Ui.TEXT_DIM, false);
        more.setPadding(0, Ui.dp(this, 2), 0, 0);
        texts.addView(more);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch toggle = new Switch(this);
        Ui.styleSwitch(toggle);
        toggle.setChecked(on);
        toggle.setOnCheckedChangeListener(listener);
        row.addView(toggle);
        return row;
    }

    private LinearLayout card(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 16f));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 14);
        card.setLayoutParams(lp);
        TextView head = Ui.label(this, title, 10f, Ui.HINT, true);
        head.setLetterSpacing(0.16f);
        head.setPadding(0, 0, 0, Ui.dp(this, 4));
        card.addView(head);
        return card;
    }
}
