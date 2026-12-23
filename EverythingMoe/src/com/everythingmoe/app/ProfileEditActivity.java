package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Writing the name and picking the picture. Save is the only thing that keeps either. */
public class ProfileEditActivity extends Activity {

    private static final int REQUEST_PICK = 3201;

    private LinearLayout content;
    private EditText nameField;
    private ImageView preview;
    private TextView removeButton;

    private int paintedTheme;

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
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));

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
        titles.addView(Ui.label(this, R.string.lbl_edit_profile, 20f, Ui.TEXT, true));
        titles.addView(Ui.label(this, R.string.lbl_only_this_app_sees, 11f, Ui.TEXT_DIM, false));
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView save = Ui.label(this, R.string.lbl_save, 15f, Ui.ACCENT, true);
        save.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        bar.addView(save);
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
        }
    }

    private void rebuild() {
        content.removeAllViews();
        addPhotoCard();
        addNameCard();
        addSaveButton();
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

    private void section(String title) {
        TextView label = Ui.label(this, title.toUpperCase(), 11f, Ui.TEXT_DIM, true);
        label.setLetterSpacing(0.14f);
        label.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 8));
        content.addView(label);
    }

    private void addPhotoCard() {
        section("Profile photo");
        LinearLayout card = card();
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setGravity(Gravity.CENTER_HORIZONTAL);
        block.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18));

        int size = Ui.dp(this, 96);
        preview = new ImageView(this);
        preview.setImageBitmap(Profiles.avatar(this, size));
        preview.setScaleType(ImageView.ScaleType.FIT_XY);
        block.addView(preview, new LinearLayout.LayoutParams(size, size));

        TextView change = Ui.label(this, Profiles.hasPhoto(this) ? "Change photo"
                : "Choose from gallery", 14f, Ui.ACCENT, true);
        change.setGravity(Gravity.CENTER);
        change.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        change.setBackground(Ui.rounded(this, Ui.withAlpha(Ui.ACCENT, 0.14f),
                Ui.withAlpha(Ui.ACCENT, 0.45f), 14f));
        LinearLayout.LayoutParams changeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        changeLp.topMargin = Ui.dp(this, 16);
        change.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPhoto();
            }
        });
        block.addView(change, changeLp);

        removeButton = Ui.label(this, R.string.lbl_remove_photo, 13f, Ui.TEXT_DIM, false);
        removeButton.setGravity(Gravity.CENTER);
        removeButton.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 6));
        removeButton.setVisibility(Profiles.hasPhoto(this) ? View.VISIBLE : View.GONE);
        removeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Profiles.removePhoto(ProfileEditActivity.this);
                refreshPreview();
            }
        });
        block.addView(removeButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.addView(block);
    }

    private void addNameCard() {
        section("Profile name");
        LinearLayout card = card();
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 16));

        nameField = new EditText(this);
        nameField.setText(Profiles.customName(this) ? Profiles.name(this) : "");
        nameField.setHint(Profiles.DEFAULT_NAME);
        nameField.setSingleLine(true);
        nameField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        nameField.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        nameField.setTextSize(15f);
        nameField.setTextColor(Ui.TEXT);
        nameField.setHintTextColor(Ui.HINT);
        nameField.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        nameField.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        nameField.setBackground(Ui.rounded(this, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        block.addView(nameField);

        TextView hint = Ui.label(this, "Leave it empty to go back to " + Profiles.DEFAULT_NAME
                + ". A connected Google account fills this in only while you have not written "
                + "a name yourself.", 11f, Ui.HINT, false);
        hint.setPadding(0, Ui.dp(this, 10), 0, 0);
        hint.setLineSpacing(Ui.dp(this, 2), 1f);
        block.addView(hint);

        card.addView(block);
    }

    private void addSaveButton() {
        TextView save = Ui.label(this, R.string.lbl_save_changes, 15f, Ui.ON_ACCENT, true);
        save.setGravity(Gravity.CENTER);
        save.setPadding(0, Ui.dp(this, 15), 0, Ui.dp(this, 15));
        save.setBackground(Ui.solid(this, Ui.ACCENT, 14f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 20);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        content.addView(save, lp);
    }

    /** Redraws the picture, keeping whatever has been typed but not saved yet. */
    private void refreshPreview() {
        String typed = nameField == null ? null : nameField.getText().toString();
        rebuild();
        if (typed != null && nameField != null) {
            nameField.setText(typed);
            nameField.setSelection(nameField.getText().length());
        }
    }

    /**
     * The file browser first: it is on every phone, and it keeps working where the
     * photo picker some builds ship draws nothing at all. The picker is the fallback.
     */
    private void pickPhoto() {
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        open.setType("image/*");
        open.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(open, REQUEST_PICK);
            return;
        } catch (Exception ignored) {
            // Fall through to the content picker below.
        }
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.setType("image/*");
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(pick, REQUEST_PICK);
        } catch (Exception e) {
            Toast.makeText(this, "No app on this phone can pick a photo",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PICK || resultCode != RESULT_OK || data == null) {
            return;
        }
        Uri uri = data.getData();
        if (uri == null) {
            return;
        }
        Profiles.copyPhoto(this, uri);
        if (!Profiles.hasPhoto(this)) {
            Toast.makeText(this, "That picture could not be read",
                    Toast.LENGTH_SHORT).show();
        }
        refreshPreview();
    }

    private void save() {
        String typed = nameField == null ? "" : nameField.getText().toString().trim();
        Profiles.setName(this, typed);
        setResult(RESULT_OK);
        Toast.makeText(this, typed.length() == 0
                ? "Back to " + Profiles.DEFAULT_NAME
                : "Profile saved", Toast.LENGTH_SHORT).show();
        finish();
    }
}
