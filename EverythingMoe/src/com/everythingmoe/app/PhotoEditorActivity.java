package com.everythingmoe.app;

import android.app.Activity;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;

/**
 * A small photo editor: turn the picture by quarter turns, flip it across either axis,
 * pick a colour look, undo any step and save the result as a new picture in
 * Pictures/EverythingMoe. The original photo is never changed.
 */
public class PhotoEditorActivity extends Activity {

    private long id;
    private String name = "";
    private ImageView preview;
    private TextView undoBtn;
    private TextView filterBtn;
    private LinearLayout rootView;
    private Bitmap working;
    private Bitmap original;
    private final ArrayList<Bitmap> undo = new ArrayList<Bitmap>();
    private int filter;
    private boolean saving;
    private int paintedTheme;

    private static final String[] FILTER_NAMES = {"Original", "Black & white", "Warm",
            "Cool", "Vivid", "Faded"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        Intent intent = getIntent();
        if (intent != null) {
            id = intent.getLongExtra("id", -1);
        }
        if (id < 0) {
            finish();
            return;
        }
        buildUi();
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // The preview bitmaps are ours alone; let the heap have them back.
        if (working != null && !working.isRecycled()) {
            working.recycle();
        }
        if (original != null && original != working && !original.isRecycled()) {
            original.recycle();
        }
        undo.clear();
    }

    private Uri uri() {
        return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.background(this));
        rootView = root;

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
        TextView back = Ui.label(this, R.string.lbl_sym_2190, 22f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.label(this, R.string.lbl_edit_photo, 17f, Ui.TEXT, true));
        TextView sub = Ui.label(this, R.string.lbl_the_original_is_kept, 11f, Ui.TEXT_DIM, false);
        titles.addView(sub);
        bar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView save = Ui.label(this, R.string.lbl_save, 13f, Ui.ON_ACCENT, true);
        save.setGravity(Gravity.CENTER);
        save.setBackground(Ui.rounded(this, Ui.ACCENT, Ui.ACCENT, 12f));
        save.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8));
        save.setContentDescription("Save as a new picture");
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveCopy();
            }
        });
        bar.addView(save);
        root.addView(bar);

        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(0xFF05070A);
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stage.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(stage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setClipToPadding(false);
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 10));
        tools.addView(tool("\u21B6", "Rotate left", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rotate(270f);
            }
        }));
        tools.addView(tool("\u21B7", "Rotate right", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rotate(90f);
            }
        }));
        tools.addView(tool("\u21C4", "Flip horizontally", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                flip(false);
            }
        }));
        tools.addView(tool("\u21C5", "Flip vertically", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                flip(true);
            }
        }));
        filterBtn = tool("Filter", "Colour filter", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                filterMenu();
            }
        });
        tools.addView(filterBtn);
        undoBtn = tool("Undo", "Undo last change", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                undo();
            }
        });
        tools.addView(undoBtn);
        tools.addView(tool("Reset", "Back to the first look", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetAll();
            }
        }));
        strip.addView(tools, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(strip);

        setContentView(root);
        SystemBars.install(this, root);
        updateTools();
    }

    private TextView tool(String glyph, String desc, View.OnClickListener click) {
        boolean words = glyph.length() > 2;
        TextView view = Ui.label(this, glyph, words ? 12.5f : 20f, Ui.TEXT, words);
        view.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        view.setContentDescription(desc);
        view.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 10f));
        view.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 7);
        view.setLayoutParams(lp);
        return view;
    }

    private void load() {
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                String found = "";
                Cursor cursor = null;
                try {
                    cursor = getContentResolver().query(uri(),
                            new String[]{MediaStore.Images.Media.DISPLAY_NAME}, null, null, null);
                    if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) {
                        found = cursor.getString(0);
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (cursor != null) {
                        cursor.close();
                    }
                }
                final Bitmap bitmap = Photos.decode(PhotoEditorActivity.this, uri(),
                        Math.max(1600, getResources().getDisplayMetrics().widthPixels));
                final String loadedName = found;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            if (bitmap != null) {
                                bitmap.recycle();
                            }
                            return;
                        }
                        name = loadedName;
                        if (bitmap == null) {
                            Toast.makeText(PhotoEditorActivity.this,
                                    "This picture could not be opened for editing",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        original = bitmap;
                        working = bitmap;
                        preview.setImageBitmap(working);
                        updateTools();
                    }
                });
            }
        }, "em-photo-edit-load").start();
    }

    private void pushUndo() {
        if (working == null) {
            return;
        }
        undo.add(working);
        while (undo.size() > 6) {
            Bitmap old = undo.remove(0);
            if (old != original && old != working && !old.isRecycled()) {
                old.recycle();
            }
        }
    }

    private void rotate(float degrees) {
        if (working == null) {
            return;
        }
        pushUndo();
        Matrix matrix = new Matrix();
        matrix.postRotate(degrees);
        replaceWorking(Bitmap.createBitmap(working, 0, 0, working.getWidth(),
                working.getHeight(), matrix, true));
    }

    private void flip(boolean vertical) {
        if (working == null) {
            return;
        }
        pushUndo();
        Matrix matrix = new Matrix();
        if (vertical) {
            matrix.postScale(1f, -1f);
        } else {
            matrix.postScale(-1f, 1f);
        }
        replaceWorking(Bitmap.createBitmap(working, 0, 0, working.getWidth(),
                working.getHeight(), matrix, true));
    }

    private void replaceWorking(Bitmap next) {
        if (next == null) {
            undo.remove(undo.size() - 1);
            return;
        }
        Bitmap previous = working;
        working = next;
        // The old bitmap stays in the undo list on purpose; only recycle what is unused.
        if (previous != null && previous != original && previous != working
                && !undo.contains(previous) && !previous.isRecycled()) {
            previous.recycle();
        }
        preview.setImageBitmap(working);
        updateTools();
    }

    private void undo() {
        if (undo.isEmpty()) {
            return;
        }
        Bitmap next = undo.remove(undo.size() - 1);
        Bitmap previous = working;
        working = next;
        if (previous != null && previous != original && previous != working
                && !undo.contains(previous) && !previous.isRecycled()) {
            previous.recycle();
        }
        preview.setImageBitmap(working);
        updateTools();
    }

    private void resetAll() {
        if (original == null) {
            return;
        }
        for (Bitmap old : undo) {
            if (old != original && old != working && !old.isRecycled()) {
                old.recycle();
            }
        }
        undo.clear();
        if (working != original && working != null && !working.isRecycled()) {
            working.recycle();
        }
        working = original;
        filter = 0;
        applyFilter();
        preview.setImageBitmap(working);
        updateTools();
    }

    private void filterMenu() {
        Menus.sheet(this, "Colour filter", FILTER_NAMES, filter, new Menus.Choice() {
            @Override
            public void picked(int which) {
                filter = Math.max(0, Math.min(FILTER_NAMES.length - 1, which));
                applyFilter();
                updateTools();
            }
        });
    }

    private void applyFilter() {
        preview.setColorFilter(filter == 0 ? null : new ColorMatrixColorFilter(matrixFor(filter)));
    }

    private static ColorMatrix matrixFor(int which) {
        ColorMatrix m = new ColorMatrix();
        switch (which) {
            case 1:
                m.setSaturation(0f);
                break;
            case 2: {
                // Warm: a little more red, a little less blue.
                ColorMatrix warm = new ColorMatrix(new float[]{
                        1.10f, 0, 0, 0, 8,
                        0, 1.03f, 0, 0, 2,
                        0, 0, 0.90f, 0, -4,
                        0, 0, 0, 1, 0});
                m.postConcat(warm);
                break;
            }
            case 3: {
                // Cool: more blue, less red.
                ColorMatrix cool = new ColorMatrix(new float[]{
                        0.90f, 0, 0, 0, -4,
                        0, 1.00f, 0, 0, 0,
                        0, 0, 1.10f, 0, 6,
                        0, 0, 0, 1, 0});
                m.postConcat(cool);
                break;
            }
            case 4:
                m.setSaturation(1.45f);
                break;
            case 5: {
                // Faded: lower contrast and a slight lift.
                ColorMatrix fade = new ColorMatrix(new float[]{
                        0.82f, 0, 0, 0, 22,
                        0, 0.82f, 0, 0, 22,
                        0, 0, 0.82f, 0, 22,
                        0, 0, 0, 1, 0});
                m.postConcat(fade);
                break;
            }
            default:
                break;
        }
        return m;
    }

    private void updateTools() {
        if (undoBtn != null) {
            boolean canUndo = !undo.isEmpty();
            undoBtn.setEnabled(canUndo);
            undoBtn.setAlpha(canUndo ? 1f : 0.35f);
        }
        if (filterBtn != null) {
            filterBtn.setText(filter == 0 ? "Filter" : FILTER_NAMES[filter]);
        }
        if (working == null) {
            return;
        }
    }

    private void saveCopy() {
        if (working == null || saving) {
            if (working == null) {
                Toast.makeText(this, "The picture is not ready yet", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        saving = true;
        final Bitmap base = working;
        final int look = filter;
        final String source = name;
        Toast.makeText(this, "Saving\u2026", Toast.LENGTH_SHORT).show();
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                String error = null;
                String savedName = "";
                try {
                    Bitmap out = base;
                    boolean baked = false;
                    if (look != 0) {
                        out = Bitmap.createBitmap(base.getWidth(), base.getHeight(),
                                Bitmap.Config.ARGB_8888);
                        Canvas canvas = new Canvas(out);
                        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                        paint.setColorFilter(new ColorMatrixColorFilter(matrixFor(look)));
                        canvas.drawBitmap(base, 0f, 0f, paint);
                        baked = true;
                    }
                    String stem = source == null ? "" : source.trim();
                    int dot = stem.lastIndexOf('.');
                    if (dot > 0) {
                        stem = stem.substring(0, dot);
                    }
                    if (stem.length() == 0) {
                        stem = "photo";
                    }
                    savedName = "edited_" + stem + "_"
                            + android.text.format.DateFormat.format("yyyyMMdd_HHmmss",
                            System.currentTimeMillis()) + ".jpg";
                    if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues values = new ContentValues();
                        values.put(MediaStore.Images.Media.DISPLAY_NAME, savedName);
                        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                        values.put(MediaStore.Images.Media.RELATIVE_PATH,
                                Environment.DIRECTORY_PICTURES + "/EverythingMoe");
                        values.put(MediaStore.Images.Media.IS_PENDING, 1);
                        Uri target = getContentResolver().insert(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                        if (target == null) {
                            throw new java.io.IOException("no place to save");
                        }
                        OutputStream stream = getContentResolver().openOutputStream(target);
                        if (stream == null) {
                            throw new java.io.IOException("no stream to save");
                        }
                        out.compress(Bitmap.CompressFormat.JPEG, 92, stream);
                        stream.close();
                        ContentValues done = new ContentValues();
                        done.put(MediaStore.Images.Media.IS_PENDING, 0);
                        getContentResolver().update(target, done, null, null);
                    } else {
                        File folder = new File(Environment.getExternalStoragePublicDirectory(
                                Environment.DIRECTORY_PICTURES), "EverythingMoe");
                        if (!folder.exists() && !folder.mkdirs()) {
                            throw new java.io.IOException("no folder to save");
                        }
                        File target = new File(folder, savedName);
                        FileOutputStream stream = new FileOutputStream(target);
                        out.compress(Bitmap.CompressFormat.JPEG, 92, stream);
                        stream.close();
                        android.media.MediaScannerConnection.scanFile(
                                PhotoEditorActivity.this,
                                new String[]{target.getAbsolutePath()}, null, null);
                    }
                    if (baked && out != base && !out.isRecycled()) {
                        out.recycle();
                    }
                } catch (Throwable e) {
                    error = e.getMessage() == null ? "could not save" : e.getMessage();
                }
                final String failure = error;
                final String fileName = savedName;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        saving = false;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (failure == null) {
                            Toast.makeText(PhotoEditorActivity.this,
                                    "Saved in Pictures/EverythingMoe as " + fileName,
                                    Toast.LENGTH_LONG).show();
                            finish();
                        } else {
                            Toast.makeText(PhotoEditorActivity.this,
                                    "Could not save the edited picture: " + failure,
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }, "em-photo-edit-save").start();
    }
}
