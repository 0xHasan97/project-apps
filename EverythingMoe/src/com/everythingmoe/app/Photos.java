package com.everythingmoe.app;

import android.app.Activity;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The photo wall: the phone’s pictures as a grid, with thumbnails decoded off the
 * drawing thread and favourite marks the rest of the library can read.
 */
final class Photos {

    private static final String PREFS = "offlinePhotos";
    private static final String KEY_FAVOURITES = "favourites";
    private static final String KEY_SORT = "sort";

    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<Long, Bitmap> CACHE = new LruCache<Long, Bitmap>(16 * 1024 * 1024) {
        @Override
        protected int sizeOf(Long key, Bitmap value) {
            return value.getByteCount();
        }
    };

    static final class Photo {
        long id;
        String name = "";
        String bucket = "";
        String mime = "";
        long size;
        long date;
        int width;
        int height;

        Uri uri() {
            return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
        }
    }

    interface Loaded {
        void got(Bitmap bitmap);
    }

    private Photos() {
    }

    static SharedPreferences prefs(Activity activity) {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    static int sort(Activity activity) {
        return prefs(activity).getInt(KEY_SORT, 0);
    }

    static void setSort(Activity activity, int mode) {
        prefs(activity).edit().putInt(KEY_SORT, mode).apply();
    }

    static String sortName(int mode) {
        String[] names = {"Newest first", "Oldest first", "Name", "Largest first"};
        return names[Math.max(0, Math.min(names.length - 1, mode))];
    }

    static boolean favourite(Activity activity, long id) {
        return prefs(activity).getStringSet(KEY_FAVOURITES, new HashSet<String>())
                .contains(String.valueOf(id));
    }

    static void toggleFavourite(Activity activity, long id) {
        Set<String> marks = new HashSet<String>(prefs(activity)
                .getStringSet(KEY_FAVOURITES, new HashSet<String>()));
        String key = String.valueOf(id);
        if (!marks.remove(key)) {
            marks.add(key);
        }
        prefs(activity).edit().putStringSet(KEY_FAVOURITES, marks).apply();
    }

    // ------------------------------------------------------------- scanning

    static List<Photo> scan(Activity activity, String query) {
        List<Photo> found = new ArrayList<Photo>();
        if (Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(
                "android.permission.READ_MEDIA_IMAGES")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return found;
        }
        String where = null;
        String[] args = null;
        if (query != null && query.length() > 0) {
            where = MediaStore.Images.Media.DISPLAY_NAME + " LIKE ?";
            args = new String[]{"%" + query + "%"};
        }
        Cursor cursor = null;
        try {
            cursor = activity.getContentResolver().query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Images.Media._ID,
                            MediaStore.Images.Media.DISPLAY_NAME,
                            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                            MediaStore.Images.Media.SIZE,
                            MediaStore.Images.Media.DATE_MODIFIED,
                            MediaStore.Images.Media.MIME_TYPE,
                            MediaStore.Images.Media.WIDTH,
                            MediaStore.Images.Media.HEIGHT},
                    where, args, MediaStore.Images.Media.DATE_MODIFIED + " DESC");
            while (cursor != null && cursor.moveToNext()) {
                Photo photo = new Photo();
                photo.id = cursor.getLong(0);
                photo.name = cursor.getString(1) == null ? "Photo" : cursor.getString(1);
                photo.bucket = cursor.getString(2) == null ? "" : cursor.getString(2);
                photo.size = cursor.getLong(3);
                photo.date = cursor.getLong(4) * 1000L;
                photo.mime = cursor.getString(5) == null ? "image/*" : cursor.getString(5);
                photo.width = cursor.getInt(6);
                photo.height = cursor.getInt(7);
                found.add(photo);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        final int mode = sort(activity);
        Collections.sort(found, new Comparator<Photo>() {
            @Override
            public int compare(Photo a, Photo b) {
                if (mode == 1) {
                    return Long.valueOf(a.date).compareTo(b.date);
                }
                if (mode == 2) {
                    return a.name.compareToIgnoreCase(b.name);
                }
                if (mode == 3) {
                    return Long.valueOf(b.size).compareTo(a.size);
                }
                return Long.valueOf(b.date).compareTo(a.date);
            }
        });
        return found;
    }

    // -------------------------------------------------------------- drawing

    static int draw(final Activity activity, LinearLayout content, String query) {
        final List<Photo> photos = scan(activity, query);
        if (photos.isEmpty()) {
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 16f));
            card.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16),
                    Ui.dp(activity, 16), Ui.dp(activity, 16));
            card.addView(Ui.label(activity, "No photos in reach", 14f, Ui.TEXT, true));
            TextView body = Ui.label(activity,
                    query != null && query.length() > 0
                            ? "Nothing on this phone matches that name."
                            : "Android shows this app only the pictures it is allowed to read.",
                    11f, Ui.TEXT_DIM, false);
            body.setPadding(0, Ui.dp(activity, 6), 0, 0);
            card.addView(body);
            content.addView(card);
            return 0;
        }

        final int columns = 3;
        int width = activity.getResources().getDisplayMetrics().widthPixels
                - Ui.dp(activity, 32) - Ui.dp(activity, 6) * (columns - 1);
        final int cell = Math.max(Ui.dp(activity, 60), width / columns);

        // Only the rows near the eye are built and decoded; a phone with thousands of
        // pictures would otherwise ask the heap for every thumbnail at once.
        final int[] next = {0};
        final android.widget.ScrollView scroll = scrollerOf(content);
        final Runnable more = new Runnable() {
            @Override
            public void run() {
                int end = Math.min(photos.size(), next[0] + 30);
                for (int i = next[0]; i < end; i += columns) {
                    content.addView(rowOf(activity, photos, i, columns, cell));
                }
                next[0] = end;
            }
        };
        more.run();
        if (scroll != null) {
            scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
                @Override
                public void onScrollChange(View v, int x, int y, int ox, int oy) {
                    if (next[0] >= photos.size()) {
                        return;
                    }
                    View child = scroll.getChildAt(0);
                    if (child == null) {
                        return;
                    }
                    if (child.getHeight() - (y + scroll.getHeight())
                            < Ui.dp(activity, 900)) {
                        more.run();
                    }
                }
            });
        }
        return photos.size();
    }

    private static android.widget.ScrollView scrollerOf(View view) {
        android.view.ViewParent parent = view.getParent();
        while (parent != null) {
            if (parent instanceof android.widget.ScrollView) {
                return (android.widget.ScrollView) parent;
            }
            parent = parent.getParent();
        }
        return null;
    }

    private static View rowOf(final Activity activity, final List<Photo> photos, int start,
            int columns, final int cell) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 0, 0, Ui.dp(activity, 6));
        for (int j = start; j < Math.min(photos.size(), start + columns); j++) {
                final int index = j;
                final Photo photo = photos.get(j);
                FrameLayout frame = new FrameLayout(activity);
                frame.setBackground(Ui.rounded(activity, Ui.SURFACE_ALT, Ui.STROKE, 10f));
                frame.setClickable(true);

                final ImageView view = new ImageView(activity);
                view.setScaleType(ImageView.ScaleType.CENTER_CROP);
                frame.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

                if (favourite(activity, photo.id)) {
                    TextView heart = Ui.label(activity, "\u2665\uFE0E", 12f, Ui.RED, false);
                    heart.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 4),
                            Ui.dp(activity, 6), Ui.dp(activity, 4));
                    frame.addView(heart, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.TOP | Gravity.END));
                }

                load(activity, photo, cell, new Loaded() {
                    @Override
                    public void got(Bitmap bitmap) {
                        if (bitmap != null) {
                            view.setImageBitmap(bitmap);
                        }
                    }
                });

                frame.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        open(activity, photos, index);
                    }
                });
                frame.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        menu(activity, photo);
                        return true;
                    }
                });

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cell, cell);
                if (j > start) {
                    lp.leftMargin = Ui.dp(activity, 6);
                }
                row.addView(frame, lp);
        }
        return row;
    }

    static void open(Activity activity, List<Photo> photos, int index) {
        long[] ids = new long[photos.size()];
        for (int i = 0; i < photos.size(); i++) {
            ids[i] = photos.get(i).id;
        }
        activity.startActivity(new Intent(activity, PhotoViewerActivity.class)
                .putExtra("ids", ids).putExtra("index", Math.max(0, index)));
    }

    // ------------------------------------------------------------ thumbnails

    static void load(final Activity activity, final Photo photo, final int px,
            final Loaded done) {
        Bitmap cached = CACHE.get(photo.id);
        if (cached != null && !cached.isRecycled()) {
            done.got(cached);
            return;
        }
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = decode(activity, photo.uri(), px);
                if (bitmap == null) {
                    return;
                }
                CACHE.put(photo.id, bitmap);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        done.got(bitmap);
                    }
                });
            }
        });
    }

    static Bitmap decode(Activity activity, Uri uri, int px) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            java.io.InputStream first = activity.getContentResolver().openInputStream(uri);
            if (first == null) {
                return null;
            }
            BitmapFactory.decodeStream(first, null, bounds);
            first.close();
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            java.io.InputStream second = activity.getContentResolver().openInputStream(uri);
            if (second == null) {
                return null;
            }
            Bitmap bitmap = BitmapFactory.decodeStream(second, null, options);
            second.close();
            return bitmap;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---------------------------------------------------------------- pieces

    static void menu(final Activity activity, final Photo photo) {
        final boolean marked = favourite(activity, photo.id);
        Menus.sheet(activity, photo.name, new String[]{
                marked ? "Unmark favourite" : "Mark favourite",
                "Details",
                "Share",
                "Rename",
                "Delete"}, -1, new Menus.Choice() {
            @Override
            public void picked(int which) {
                if (which == 0) {
                    toggleFavourite(activity, photo.id);
                    activity.recreate();
                } else if (which == 1) {
                    details(activity, photo);
                } else if (which == 2) {
                    share(activity, photo);
                } else if (which == 3) {
                    rename(activity, photo);
                } else if (which == 4) {
                    delete(activity, photo);
                }
            }
        });
    }

    static void details(Activity activity, Photo photo) {
        StringBuilder body = new StringBuilder();
        body.append(photo.bucket.length() > 0 ? photo.bucket : "Phone").append("\n");
        body.append(MediaFile.size(photo.size));
        if (photo.width > 0 && photo.height > 0) {
            body.append("  \u00b7  ").append(photo.width).append(" \u00d7 ").append(photo.height);
        }
        body.append("\n").append(MediaFile.extension(photo.name).toUpperCase(Locale.US));
        if (photo.date > 0) {
            body.append("  \u00b7  ").append(android.text.format.DateFormat.format(
                    "d MMM yyyy, HH:mm", photo.date));
        }
        Menus.message(activity, photo.name, body.toString());
    }

    static void share(Activity activity, Photo photo) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(photo.mime);
        send.putExtra(Intent.EXTRA_STREAM, photo.uri());
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        activity.startActivity(Intent.createChooser(send, "Share photo"));
    }

    static void rename(final Activity activity, final Photo photo) {
        String base = photo.name;
        int dot = base.lastIndexOf((char) 46);
        final String extension = dot > 0 ? base.substring(dot) : "";
        String stem = dot > 0 ? base.substring(0, dot) : base;
        Menus.prompt(activity, "Rename photo", "New name", stem, "Rename",
                new Menus.Text() {
                    @Override
                    public void done(String value) {
                        String clean = value == null ? "" : value.trim();
                        if (clean.length() == 0) {
                            return;
                        }
                        try {
                            ContentValues values = new ContentValues();
                            values.put(MediaStore.Images.Media.DISPLAY_NAME, clean + extension);
                            activity.getContentResolver().update(photo.uri(), values, null, null);
                            activity.recreate();
                        } catch (Throwable e) {
                            Menus.message(activity, "Android refused the rename",
                                    "A photo another app owns can only be renamed by that app. "
                                            + "Copy it first, or rename it in the gallery that made it.");
                        }
                    }
                });
    }

    static void delete(final Activity activity, final Photo photo) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                List<Uri> uris = new ArrayList<Uri>();
                uris.add(photo.uri());
                android.app.PendingIntent ask = MediaStore.createDeleteRequest(
                        activity.getContentResolver(), uris);
                activity.startIntentSenderForResult(ask.getIntentSender(), 7402, null, 0, 0, 0);
                return;
            } catch (Throwable ignored) {
            }
        }
        try {
            activity.getContentResolver().delete(photo.uri(), null, null);
            activity.recreate();
        } catch (Throwable e) {
            Menus.message(activity, "Android refused the delete",
                    "Only the app that owns a photo can remove it on this version of Android.");
        }
    }
}
