package com.everythingmoe.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Full screen pictures straight from any folder, with pinch, pan and swipe. */
public class ImageViewerActivity extends Activity {

    private final List<String> sources = new ArrayList<String>();
    private final List<String> names = new ArrayList<String>();
    private int index;
    private ZoomPhoto picture;
    private TextView title;
    private TextView counter;
    private int paintedTheme;

    static void open(Activity activity, File file) {
        List<File> siblings = new ArrayList<File>();
        File parent = file.getParentFile();
        if (parent != null) {
            File[] all = null;
            try {
                all = parent.listFiles();
            } catch (Throwable ignored) {
            }
            if (all != null) {
                for (File one : all) {
                    if (one.isFile() && FileOpen.isImage(one.getName())) {
                        siblings.add(one);
                    }
                }
            }
        }
        Collections.sort(siblings, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        if (!siblings.contains(file)) {
            siblings.add(0, file);
        }
        int at = 0;
        for (int i = 0; i < siblings.size(); i++) {
            if (siblings.get(i).getAbsolutePath().equals(file.getAbsolutePath())) {
                at = i;
                break;
            }
        }
        String[] src = new String[siblings.size()];
        String[] nm = new String[siblings.size()];
        for (int i = 0; i < siblings.size(); i++) {
            src[i] = Uri.fromFile(siblings.get(i)).toString();
            nm[i] = siblings.get(i).getName();
        }
        open(activity, src, nm, at);
    }

    static void open(Activity activity, String source, String name) {
        open(activity, new String[]{source}, new String[]{name}, 0);
    }

    static void open(Activity activity, String[] sources, String[] names, int index) {
        Intent intent = new Intent(activity, ImageViewerActivity.class);
        intent.putExtra("sources", sources);
        intent.putExtra("names", names);
        intent.putExtra("index", index);
        activity.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(0x99000000);
        getWindow().setNavigationBarColor(0x99000000);
        Intent intent = getIntent();
        String[] src = intent == null ? null : intent.getStringArrayExtra("sources");
        String[] nm = intent == null ? null : intent.getStringArrayExtra("names");
        if (src != null) {
            for (int i = 0; i < src.length; i++) {
                sources.add(src[i] == null ? "" : src[i]);
                names.add(nm != null && i < nm.length && nm[i] != null ? nm[i] : "");
            }
        }
        index = intent == null ? 0 : Math.max(0, intent.getIntExtra("index", 0));
        build();
        show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paintedTheme != Themes.stamp(this)) {
            recreate();
        }
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF05070A);

        picture = new ZoomPhoto(this);
        picture.setScaleType(android.widget.ImageView.ScaleType.MATRIX);
        picture.setFlip(new ZoomPhoto.Flip() {
            @Override
            public void next(boolean forward) {
                if (sources.size() > 1) {
                    step(forward ? 1 : -1);
                }
            }

            @Override
            public void doubleTapped() {
            }
        });
        root.addView(picture, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 8), Ui.dp(this, 26), Ui.dp(this, 14), Ui.dp(this, 10));
        top.setBackground(Ui.solid(this, 0x66000000, 0f));

        TextView back = Ui.label(this, R.string.lbl_sym_2190, 21f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back);

        title = Ui.label(this, R.string.lbl_sym_blank, 13f, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        counter = Ui.label(this, R.string.lbl_sym_blank, 10.5f, Ui.TEXT_DIM, false);
        counter.setPadding(Ui.dp(this, 10), 0, 0, 0);
        top.addView(counter);
        root.addView(top, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP));

        setContentView(root);
        SystemBars.install(this, root);
    }

    private void step(int delta) {
        if (sources.isEmpty()) {
            return;
        }
        index = (index + delta + sources.size()) % sources.size();
        picture.reset();
        show();
    }

    private void show() {
        if (sources.isEmpty()) {
            finish();
            return;
        }
        final String source = sources.get(index);
        String label = names.get(index);
        if (label.length() == 0) {
            int cut = source.lastIndexOf('/');
            label = cut >= 0 ? source.substring(cut + 1) : source;
        }
        title.setText(label);
        counter.setText((index + 1) + " / " + sources.size() + "  \u00b7  "
                + MediaFile.extension(label).toUpperCase(Locale.US));
        picture.reset();
        final int px = Math.max(1080, getResources().getDisplayMetrics().widthPixels);
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bitmap = null;
                try {
                    bitmap = Photos.decode(ImageViewerActivity.this, Uri.parse(source), px);
                } catch (Throwable ignored) {
                }
                final Bitmap decoded = bitmap;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (decoded != null) {
                            picture.setPhoto(decoded);
                        } else {
                            Toast.makeText(ImageViewerActivity.this,
                                    "This picture could not be opened", Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }).start();
    }
}
