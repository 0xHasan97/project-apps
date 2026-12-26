package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Catalog options and small utilities, opened from the tool manager's Tools entry. */
public class ToolsActivity extends Activity {

    private LinearLayout content;
    private int paintedTheme;
    private boolean resumedOnce;

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
            return;
        }
        if (resumedOnce) {
            rebuild();
        } else {
            resumedOnce = true;
        }
    }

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
        titles.addView(Ui.label(this, R.string.lbl_tools, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_catalog_options_and_utilities, 11f,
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
    }

    private void rebuild() {
        if (content == null) {
            return;
        }
        content.removeAllViews();
        addCatalogSection();
        addDocumentSection();
        addUtilitiesNote();
    }

    private void addDocumentSection() {
        section("Documents");
        LinearLayout card = card();
        LinearLayout row = rowWithText("PDF toolbox",
                "Convert, merge, crop, protect, fill forms, redact and more");
        String openText = "Open";
        TextView open = Ui.label(this, openText, 13f, Ui.ACCENT, true);
        open.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        row.addView(open);
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(ToolsActivity.this, PdfToolsActivity.class));
            }
        });
        row(card, row);
    }

    private void addCatalogSection() {
        section("Catalog");
        LinearLayout card = card();
        row(card, switchRow("Show NSFW sections",
                Catalog.totalSites(this, true) + " sites in "
                        + Catalog.sections(this, true).size() + " categories instead of "
                        + Catalog.totalSites(this, false) + " in "
                        + Catalog.sections(this, false).size(),
                Extras.nsfwEnabled(this), true,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        Extras.setNsfwEnabled(ToolsActivity.this, isChecked);
                        rebuild();
                    }
                }));
        final boolean logoHave = Icons.logoPackInstalled(this);
        row(card, packRow("Download site logos",
                "Every site's own icon, so the grids open sharp and at once",
                logoHave,
                "Download site logos",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        downloadLogos();
                    }
                },
                "Delete site logos",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmDeleteLogos();
                    }
                }));
        final int accountCards = Catalog.accountSites(this).size();
        final int accountHave = Icons.accountsOnDisk(this);
        row(card, packRow("Download account photos",
                accountHave > 0
                        ? String.format(java.util.Locale.US, "%,d", accountHave)
                        + (accountHave == 1 ? " account picture is installed"
                        : " account pictures are installed")
                        : "Optional profile pictures and screenshots for the "
                        + String.format(java.util.Locale.US, "%,d", accountCards)
                        + " account cards",
                accountHave > 0,
                "Download account photos",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        downloadAccounts();
                    }
                },
                "Delete account photos",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmDeleteAccounts();
                    }
                }));
    }

    private void addUtilitiesNote() {
        section("Small utilities");
        LinearLayout note = new LinearLayout(this);
        note.setOrientation(LinearLayout.VERTICAL);
        note.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 16f));
        note.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        note.addView(Ui.label(this, R.string.lbl_more_tools_are_on, 14f, Ui.TEXT, false));
        TextView more = Ui.label(this, R.string.lbl_each_new_utility_will,
                11f, Ui.TEXT_DIM, false);
        more.setPadding(0, Ui.dp(this, 4), 0, 0);
        note.addView(more);
        content.addView(note);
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

    private View switchRow(String title, String subtitle, boolean checked, boolean enabled,
                           CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 11), Ui.dp(this, 10), Ui.dp(this, 11));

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

        final Switch toggle = new Switch(this);
        toggle.setShowText(false);
        Ui.styleSwitch(toggle);
        toggle.setChecked(checked);
        toggle.setEnabled(enabled);
        toggle.setOnCheckedChangeListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 8);
        row.addView(toggle, lp);

        if (!enabled) {
            block.setAlpha(0.45f);
            toggle.setAlpha(0.35f);
            return row;
        }
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle.setChecked(!toggle.isChecked());
            }
        });
        row.setClickable(true);
        return row;
    }

    private LinearLayout rowWithText(String title, String subtitle) {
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

    /** Title and subtitle on the left; only the right-hand icon buttons act. */
    private View packRow(String title, String subtitle, boolean installed,
            String downloadLabel, View.OnClickListener download,
            String deleteLabel, View.OnClickListener delete) {
        LinearLayout row = rowWithText(title, subtitle);
        row.addView(actionIcon(R.drawable.ic_download, Ui.ACCENT,
                downloadLabel, download), actionIconSlot(8));
        if (installed) {
            row.addView(actionIcon(R.drawable.ic_delete, Ui.RED,
                    deleteLabel, delete), actionIconSlot(8));
        }
        return row;
    }

    private ImageView actionIcon(int drawable, int tint, String description,
            View.OnClickListener listener) {
        ImageView view = new ImageView(this);
        view.setImageResource(drawable);
        view.setColorFilter(tint);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 10f));
        int pad = Ui.dp(this, 8);
        view.setPadding(pad, pad, pad, pad);
        view.setContentDescription(description);
        view.setClickable(true);
        view.setOnClickListener(listener);
        return view;
    }

    private LinearLayout.LayoutParams actionIconSlot(int leftMargin) {
        int size = Ui.dp(this, 38);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.leftMargin = Ui.dp(this, leftMargin);
        return lp;
    }

    private void downloadLogos() {
        if (Icons.logoPackInstalled(this)) {
            Toast.makeText(this, "Site logos are already downloaded",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        LogoPack.open(this, false, new Runnable() {
            @Override
            public void run() {
                if (!isFinishing()) {
                    rebuild();
                }
            }
        });
    }

    private void downloadAccounts() {
        if (Icons.accountsOnDisk(this) > 0) {
            Toast.makeText(this, "Account photos are already downloaded",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        AccountsPack.open(this, new Runnable() {
            @Override
            public void run() {
                if (!isFinishing()) {
                    rebuild();
                }
            }
        });
    }

    private void confirmDeleteLogos() {
        Pop.of(this)
                .heading("Delete site logos?")
                .body("Do you really want to delete the downloaded site logos? "
                        + "Their cache on this phone will be cleared, and you can "
                        + "download them again any time.")
                .action("Delete", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        Icons.clearLogoPack(ToolsActivity.this);
                        SiteAdapter.refreshAll();
                        rebuild();
                        Toast.makeText(ToolsActivity.this, "Site logos deleted",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }

    private void confirmDeleteAccounts() {
        Pop.of(this)
                .heading("Delete account photos?")
                .body("Do you really want to delete the downloaded account photos? "
                        + "Their cache on this phone will be cleared, and you can "
                        + "download them again any time.")
                .action("Delete", Ui.RED, new Runnable() {
                    @Override
                    public void run() {
                        Icons.clearAccountsPack(ToolsActivity.this);
                        SiteAdapter.refreshAll();
                        rebuild();
                        Toast.makeText(ToolsActivity.this, "Account photos deleted",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .action("Cancel", Ui.TEXT_DIM, null)
                .show();
    }
}
