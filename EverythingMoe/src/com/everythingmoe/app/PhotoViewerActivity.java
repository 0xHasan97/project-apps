package com.everythingmoe.app;

import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Full screen picture: pinch to zoom, drag to pan, swipe sideways for the next one. */
public class PhotoViewerActivity extends Activity {

    private long[] ids = new long[0];
    private int index;
    private ZoomPhoto picture;
    private TextView counter;
    private TextView title;
    private TextView heart;
    private String name = "";
    private Uri uri = Uri.EMPTY;
    private int paintedTheme;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Extras.applySecureScreens(this);
        Themes.apply(this);
        paintedTheme = Themes.stamp(this);
        getWindow().setStatusBarColor(0x99000000);
        getWindow().setNavigationBarColor(0x99000000);
        Intent intent = getIntent();
        if (intent != null && intent.getLongArrayExtra("ids") != null) {
            ids = intent.getLongArrayExtra("ids");
        }
        if (intent != null) {
            index = Math.max(0, Math.min(ids.length - 1, intent.getIntExtra("index", 0)));
        }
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
        picture.setScaleType(ImageView.ScaleType.MATRIX);
        root.addView(picture, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 8), Ui.dp(this, 26), Ui.dp(this, 12), Ui.dp(this, 10));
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

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        title = Ui.label(this, R.string.lbl_sym_blank, 13f, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        texts.addView(title);
        counter = Ui.label(this, R.string.lbl_sym_blank, 10f, Ui.TEXT_DIM, false);
        texts.addView(counter);
        top.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView sort = Ui.label(this, R.string.lbl_sort, 11f, Ui.ACCENT, true);
        sort.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
        sort.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sortMenu();
            }
        });
        top.addView(sort);
        root.addView(top, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 30));
        bottom.setBackground(Ui.solid(this, 0x66000000, 0f));

        heart = action("\u2665\uFE0E", "Favourite", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Photos.toggleFavourite(PhotoViewerActivity.this, ids[index]);
                paintHeart();
            }
        });
        bottom.addView(heart);
        bottom.addView(action("\u21aa\uFE0E", "Share", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Photos.Photo photo = current();
                if (photo != null) {
                    Photos.share(PhotoViewerActivity.this, photo);
                }
            }
        }));
        bottom.addView(action("\u2139\uFE0E", "Details", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Photos.Photo photo = current();
                if (photo != null) {
                    Photos.details(PhotoViewerActivity.this, photo);
                }
            }
        }));
        bottom.addView(action("\u270e\uFE0E", "Edit photo", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ids.length == 0) {
                    return;
                }
                startActivity(new Intent(PhotoViewerActivity.this, PhotoEditorActivity.class)
                        .putExtra("id", ids[index]));
            }
        }));
        bottom.addView(action("Aa", "Rename", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Photos.Photo photo = current();
                if (photo != null) {
                    Photos.rename(PhotoViewerActivity.this, photo);
                }
            }
        }));
        bottom.addView(action("\u232b\uFE0E", "Delete", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Photos.Photo photo = current();
                if (photo != null) {
                    Photos.delete(PhotoViewerActivity.this, photo);
                }
            }
        }));
        root.addView(bottom, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM));

        setContentView(root);

        picture.setFlip(new ZoomPhoto.Flip() {
            @Override
            public void next(boolean forward) {
                step(forward ? 1 : -1);
            }

            @Override
            public void doubleTapped() {
            }
        });
        SystemBars.install(this, root);
    }

    private TextView action(String mark, String what, View.OnClickListener click) {
        TextView view = Ui.label(this, mark, 18f, Ui.TEXT, false);
        view.setGravity(Gravity.CENTER);
        view.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        view.setContentDescription(what);
        view.setOnClickListener(click);
        return view;
    }

    private Photos.Photo current() {
        if (ids.length == 0) {
            return null;
        }
        Photos.Photo photo = new Photos.Photo();
        photo.id = ids[index];
        photo.name = name;
        photo.mime = "image/*";
        return photo;
    }

    private void step(int delta) {
        if (ids.length == 0) {
            return;
        }
        index = (index + delta + ids.length) % ids.length;
        picture.reset();
        show();
    }

    private void sortMenu() {
        final Activity activity = this;
        final int current = Photos.sort(activity);
        String[] names = {"Newest first", "Oldest first", "Name", "Largest first"};
        Menus.sheet(activity, "Sort photos", names, current, new Menus.Choice() {
            @Override
            public void picked(int which) {
                Photos.setSort(activity, which);
                finish();
            }
        });
    }

    private void paintHeart() {
        if (heart == null || ids.length == 0) {
            return;
        }
        boolean on = Photos.favourite(this, ids[index]);
        heart.setTextColor(on ? Ui.RED : Ui.TEXT);
    }

    private void show() {
        if (ids.length == 0) {
            finish();
            return;
        }
        uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ids[index]);
        name = "";
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri,
                    new String[]{MediaStore.Images.Media.DISPLAY_NAME},
                    null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0) == null ? "" : cursor.getString(0);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        title.setText(name.length() > 0 ? name : "Photo");
        counter.setText((index + 1) + " / " + ids.length + "  \u00b7  "
                + MediaFile.extension(name).toUpperCase(Locale.US));
        paintHeart();

        final int px = Math.max(1080, getResources().getDisplayMetrics().widthPixels);
        Photos.Photo photo = current();
        Photos.load(this, photo, px, new Photos.Loaded() {
            @Override
            public void got(Bitmap bitmap) {
                if (bitmap != null) {
                    picture.setPhoto(bitmap);
                }
            }
        });
    }
}

/** An image view that knows pinch, pan and a sideways flick. */
class ZoomPhoto extends ImageView {

    interface Flip {
        void next(boolean forward);

        void doubleTapped();
    }

    private final Matrix viewMatrix = new Matrix();
    private final ScaleGestureDetector pinch;
    private float scale = 1f;
    private float lastX;
    private float lastY;
    private float downX;
    private float downY;
    private long downTime;
    private Flip flip;

    ZoomPhoto(android.content.Context context) {
        super(context);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float next = Math.max(1f, Math.min(6f, scale * detector.getScaleFactor()));
                float factor = next / scale;
                scale = next;
                viewMatrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                clamp();
                setImageMatrix(viewMatrix);
                return true;
            }
        });
    }

    void setFlip(Flip value) {
        flip = value;
    }

    void reset() {
        scale = 1f;
        viewMatrix.reset();
        setImageMatrix(viewMatrix);
    }

    void setPhoto(Bitmap bitmap) {
        setImageBitmap(bitmap);
        reset();
        if (bitmap != null && getWidth() > 0) {
            fit(bitmap);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (getDrawable() instanceof android.graphics.drawable.BitmapDrawable) {
            fit(((android.graphics.drawable.BitmapDrawable) getDrawable()).getBitmap());
        }
    }

    /** Shows the whole picture at first, the way a gallery opens one. */
    private void fit(Bitmap bitmap) {
        if (bitmap == null || getWidth() == 0) {
            return;
        }
        float sx = (float) getWidth() / bitmap.getWidth();
        float sy = (float) getHeight() / bitmap.getHeight();
        float base = Math.min(sx, sy);
        viewMatrix.reset();
        viewMatrix.postScale(base, base);
        viewMatrix.postTranslate((getWidth() - bitmap.getWidth() * base) / 2f,
                (getHeight() - bitmap.getHeight() * base) / 2f);
        scale = 1f;
        setImageMatrix(viewMatrix);
    }

    private void clamp() {
        if (getDrawable() == null) {
            return;
        }
        android.graphics.RectF box = new android.graphics.RectF(0, 0,
                getDrawable().getIntrinsicWidth(), getDrawable().getIntrinsicHeight());
        viewMatrix.mapRect(box);
        float dx = 0;
        float dy = 0;
        if (box.width() <= getWidth()) {
            dx = (getWidth() - box.width()) / 2f - box.left;
        } else if (box.left > 0) {
            dx = -box.left;
        } else if (box.right < getWidth()) {
            dx = getWidth() - box.right;
        }
        if (box.height() <= getHeight()) {
            dy = (getHeight() - box.height()) / 2f - box.top;
        } else if (box.top > 0) {
            dy = -box.top;
        } else if (box.bottom < getHeight()) {
            dy = getHeight() - box.bottom;
        }
        viewMatrix.postTranslate(dx, dy);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                downX = lastX;
                downY = lastY;
                downTime = System.currentTimeMillis();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                break;
            case MotionEvent.ACTION_MOVE:
                if (pinch.isInProgress() || event.getPointerCount() > 1) {
                    break;
                }
                float dx = event.getX() - lastX;
                float dy = event.getY() - lastY;
                lastX = event.getX();
                lastY = event.getY();
                if (scale > 1.02f) {
                    viewMatrix.postTranslate(dx, dy);
                    clamp();
                    setImageMatrix(viewMatrix);
                }
                break;
            case MotionEvent.ACTION_UP:
                float moved = event.getX() - downX;
                float drift = Math.abs(event.getY() - downY);
                long held = System.currentTimeMillis() - downTime;
                if (scale <= 1.02f && Math.abs(moved) > getWidth() * 0.16f
                        && drift < getHeight() * 0.2f) {
                    if (flip != null) {
                        flip.next(moved < 0);
                    }
                } else if (scale <= 1.02f && held < 260 && Math.abs(moved) < 18f) {
                    // A second tap zooms in where the finger landed.
                    if (scale < 1.5f) {
                        viewMatrix.postScale(2.4f, 2.4f, event.getX(), event.getY());
                        scale = 2.4f;
                        clamp();
                        setImageMatrix(viewMatrix);
                    } else {
                        reset();
                        if (getDrawable() instanceof android.graphics.drawable.BitmapDrawable) {
                            fit(((android.graphics.drawable.BitmapDrawable) getDrawable()).getBitmap());
                        }
                    }
                    if (flip != null) {
                        flip.doubleTapped();
                    }
                }
                break;
            default:
                break;
        }
        return true;
    }
}
