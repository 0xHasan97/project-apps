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
import java.util.LinkedHashSet;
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
        boolean card;

        Uri uri() {
            return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
        }
    }

    /** Picking mode for the wall: long-press a picture to start, tap to tick more. */
    static final class Selection {
        boolean active;
        final LinkedHashSet<Long> ids = new LinkedHashSet<Long>();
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
                            MediaStore.Images.Media.HEIGHT,
                            MediaStore.Images.Media.DATA},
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
                String data = cursor.getColumnIndex(MediaStore.Images.Media.DATA) >= 0
                        ? cursor.getString(cursor.getColumnIndex(MediaStore.Images.Media.DATA)) : null;
                photo.card = data != null && !data.startsWith("/storage/emulated/")
                        && !data.startsWith("/storage/self/");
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
        return draw(activity, content, query, null, null);
    }

    /** Draws the wall; with a selection, taps tick pictures instead of opening them. */
    static int draw(final Activity activity, LinearLayout content, String query,
                    final Selection selection, final Runnable onChange) {
        final List<Photo> photos = scan(activity, query);
        if (photos.isEmpty()) {
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.rounded(activity, Ui.SURFACE, Ui.STROKE, 16f));
            card.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16),
                    Ui.dp(activity, 16), Ui.dp(activity, 16));
            card.addView(Ui.label(activity, R.string.lbl_no_photos_in_reach, 14f, Ui.TEXT, true));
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
                    content.addView(rowOf(activity, photos, i, columns, cell, selection, onChange));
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
            int columns, final int cell, final Selection selection, final Runnable onChange) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 0, 0, Ui.dp(activity, 6));
        final boolean picking = selection != null && selection.active;
        for (int j = start; j < Math.min(photos.size(), start + columns); j++) {
                final int index = j;
                final Photo photo = photos.get(j);
                final boolean ticked = picking && selection.ids.contains(photo.id);
                FrameLayout frame = new FrameLayout(activity);
                frame.setBackground(Ui.rounded(activity,
                        ticked ? Ui.SURFACE_ALT : Ui.SURFACE_ALT,
                        ticked ? Ui.ACCENT : Ui.STROKE, 10f));
                frame.setClickable(true);

                final ImageView view = new ImageView(activity);
                view.setScaleType(ImageView.ScaleType.CENTER_CROP);
                frame.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

                if (picking) {
                    TextView check = Ui.label(activity, ticked ? "\u2713" : "", 12f,
                            ticked ? Ui.ON_ACCENT : Ui.TEXT_DIM, true);
                    check.setGravity(Gravity.CENTER);
                    check.setBackground(Ui.rounded(activity,
                            ticked ? Ui.ACCENT : Ui.SURFACE_ALT,
                            ticked ? Ui.ACCENT : Ui.STROKE, 7f));
                    FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                            Ui.dp(activity, 24), Ui.dp(activity, 24));
                    cp.gravity = Gravity.TOP | Gravity.START;
                    cp.leftMargin = Ui.dp(activity, 5);
                    cp.topMargin = Ui.dp(activity, 5);
                    frame.addView(check, cp);
                } else if (favourite(activity, photo.id)) {
                    TextView heart = Ui.label(activity, R.string.lbl_sym_2665_fe0e, 12f, Ui.RED, false);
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
                        if (selection != null && selection.active) {
                            if (!selection.ids.remove(photo.id)) {
                                selection.ids.add(photo.id);
                            }
                            if (onChange != null) {
                                onChange.run();
                            }
                        } else {
                            open(activity, photos, index);
                        }
                    }
                });
                frame.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        if (selection != null) {
                            if (!selection.active) {
                                selection.active = true;
                                selection.ids.clear();
                            }
                            if (!selection.ids.remove(photo.id)) {
                                selection.ids.add(photo.id);
                            }
                            if (onChange != null) {
                                onChange.run();
                            }
                            return true;
                        }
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

    /** Fills in the fields the viewer does not carry, straight from MediaStore. */
    private static void refresh(Activity activity, Photo photo) {
        Cursor cursor = null;
        try {
            cursor = activity.getContentResolver().query(photo.uri(), new String[]{
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Images.Media.SIZE,
                    MediaStore.Images.Media.DATE_MODIFIED,
                    MediaStore.Images.Media.MIME_TYPE,
                    MediaStore.Images.Media.WIDTH,
                    MediaStore.Images.Media.HEIGHT}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                if (cursor.getString(0) != null) {
                    photo.name = cursor.getString(0);
                }
                if (cursor.getString(1) != null) {
                    photo.bucket = cursor.getString(1);
                }
                photo.size = cursor.getLong(2);
                photo.date = cursor.getLong(3) * 1000L;
                if (cursor.getString(4) != null) {
                    photo.mime = cursor.getString(4);
                }
                photo.width = cursor.getInt(5);
                photo.height = cursor.getInt(6);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    /** All the facts about a picture: file, size, camera settings and where it was taken. */
    static void details(Activity activity, Photo photo) {
        if (photo.size == 0 || photo.width == 0 || photo.bucket.length() == 0) {
            refresh(activity, photo);
        }
        StringBuilder body = new StringBuilder();
        line(body, "Name", photo.name);
        line(body, "Folder", photo.bucket.length() > 0 ? photo.bucket : "Phone");
        if (photo.size > 0) {
            line(body, "Size", MediaFile.size(photo.size) + "  (" + photo.size + " bytes)");
        }
        if (photo.mime.length() > 0) {
            line(body, "Type", photo.mime);
        }
        if (photo.width > 0 && photo.height > 0) {
            long pixels = (long) photo.width * photo.height;
            line(body, "Pixels", photo.width + " \u00d7 " + photo.height + "  ("
                    + String.format(Locale.US, "%.1f", pixels / 1000000.0) + " MP)");
        }
        if (photo.date > 0) {
            line(body, "Modified", android.text.format.DateFormat.format(
                    "d MMM yyyy, HH:mm", photo.date).toString());
        }
        try {
            java.io.InputStream in = activity.getContentResolver().openInputStream(photo.uri());
            if (in != null) {
                try {
                    androidx.exifinterface.media.ExifInterface exif =
                            new androidx.exifinterface.media.ExifInterface(in);
                    addExif(body, exif, activity, photo);
                } finally {
                    in.close();
                }
            }
        } catch (Throwable ignored) {
        }
        if (body.length() == 0) {
            body.append("No details could be read for this picture.");
        }
        Menus.message(activity, photo.name.length() > 0 ? photo.name : "Picture", body.toString());
    }

    private static void line(StringBuilder body, String label, String value) {
        if (value == null || value.trim().length() == 0) {
            return;
        }
        if (body.length() > 0) {
            body.append('\n');
        }
        body.append(label).append("  \u00b7  ").append(value.trim());
    }

    private static void addExif(StringBuilder body,
            androidx.exifinterface.media.ExifInterface exif, Activity activity, Photo photo) {
        String taken = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_DATETIME_ORIGINAL);
        if (taken == null) {
            taken = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_DATETIME);
        }
        if (taken != null && taken.trim().length() > 0) {
            line(body, "Taken", formatExifDate(taken));
        }
        String make = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_MAKE);
        String model = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_MODEL);
        String camera = ((make == null ? "" : make.trim()) + " "
                + (model == null ? "" : model.trim())).trim();
        if (camera.length() > 0) {
            line(body, "Camera", camera);
        }
        line(body, "Lens", exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_LENS_MODEL));
        String fNumber = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_F_NUMBER);
        if (fNumber == null) {
            fNumber = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_APERTURE_VALUE);
        }
        double f = number(fNumber);
        if (f > 0) {
            line(body, "Aperture", "f/" + trimNumber(f, 2));
        }
        double shutter = number(exif.getAttribute(
                androidx.exifinterface.media.ExifInterface.TAG_EXPOSURE_TIME));
        if (shutter > 0) {
            line(body, "Shutter", shutter < 1
                    ? "1/" + Math.round(1.0 / shutter) + " s"
                    : trimNumber(shutter, 1) + " s");
        }
        String iso = exif.getAttribute(
                androidx.exifinterface.media.ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY);
        if (iso == null) {
            iso = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_ISO_SPEED_RATINGS);
        }
        if (iso != null && iso.trim().length() > 0) {
            line(body, "ISO", iso.trim());
        }
        double focal = number(exif.getAttribute(
                androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH));
        if (focal > 0) {
            String text = trimNumber(focal, 1) + " mm";
            String eq = exif.getAttribute(
                    androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM);
            if (eq != null && eq.trim().length() > 0 && !"0".equals(eq.trim())) {
                text += "  (35 mm equal: " + eq.trim() + " mm)";
            }
            line(body, "Focal length", text);
        }
        double fl35 = number(exif.getAttribute(
                androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM));
        String flash = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_FLASH);
        if (flash != null && flash.trim().length() > 0) {
            try {
                int mode = Integer.parseInt(flash.trim());
                line(body, "Flash", (mode & 1) == 1 ? "Fired" : "Did not fire");
            } catch (NumberFormatException ignored) {
            }
        }
        String wb = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_WHITE_BALANCE);
        if (wb != null) {
            if ("0".equals(wb.trim())) {
                line(body, "White balance", "Auto");
            } else if ("1".equals(wb.trim())) {
                line(body, "White balance", "Manual");
            }
        }
        String orientation = exif.getAttribute(
                androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION);
        if (orientation != null && orientation.trim().length() > 0) {
            String[] names = {"Normal", "Flip horizontal", "Rotate 180\u00b0", "Flip vertical",
                    "Transpose", "Rotate 90\u00b0 clockwise", "Transpose", "Rotate 270\u00b0 clockwise"};
            try {
                int value = Integer.parseInt(orientation.trim());
                if (value >= 1 && value <= 8) {
                    line(body, "Orientation", names[value - 1]);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        line(body, "Software", exif.getAttribute(
                androidx.exifinterface.media.ExifInterface.TAG_SOFTWARE));
        double[] latLong = null;
        try {
            latLong = exif.getLatLong();
        } catch (Throwable ignored) {
        }
        if (latLong != null && (latLong[0] != 0 || latLong[1] != 0)) {
            line(body, "Place", String.format(Locale.US, "%.6f, %.6f", latLong[0], latLong[1]));
        }
        String altitude = exif.getAttribute(androidx.exifinterface.media.ExifInterface.TAG_GPS_ALTITUDE);
        double alt = number(altitude);
        if (alt > 0) {
            line(body, "Altitude", String.format(Locale.US, "%.1f m", alt));
        }
    }

    private static String formatExifDate(String raw) {
        // EXIF writes "yyyy:MM:dd HH:mm:ss"; show it the way the phone shows dates.
        try {
            java.text.SimpleDateFormat in = new java.text.SimpleDateFormat(
                    "yyyy:MM:dd HH:mm:ss", Locale.US);
            java.util.Date date = in.parse(raw.trim());
            if (date != null) {
                return android.text.format.DateFormat.format("d MMM yyyy, HH:mm", date).toString();
            }
        } catch (Throwable ignored) {
        }
        return raw;
    }

    private static double number(String raw) {
        if (raw == null) {
            return 0;
        }
        String text = raw.trim();
        int slash = text.indexOf('/');
        try {
            if (slash > 0) {
                double top = Double.parseDouble(text.substring(0, slash).trim());
                double bottom = Double.parseDouble(text.substring(slash + 1).trim());
                return bottom == 0 ? 0 : top / bottom;
            }
            int space = text.indexOf(' ');
            if (space > 0) {
                text = text.substring(0, space);
            }
            return Double.parseDouble(text);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static String trimNumber(double value, int decimals) {
        String text = String.format(Locale.US, "%." + decimals + "f", value);
        if (text.indexOf('.') >= 0) {
            while (text.endsWith("0")) {
                text = text.substring(0, text.length() - 1);
            }
            if (text.endsWith(".")) {
                text = text.substring(0, text.length() - 1);
            }
        }
        return text;
    }

    // ------------------------------------------------------------ many at once

    /** Adds or removes the favourite heart on every chosen picture. */
    static void setFavourite(Activity activity, List<Long> ids, boolean on) {
        Set<String> marks = new HashSet<String>(prefs(activity)
                .getStringSet(KEY_FAVOURITES, new HashSet<String>()));
        for (Long id : ids) {
            if (on) {
                marks.add(String.valueOf(id));
            } else {
                marks.remove(String.valueOf(id));
            }
        }
        prefs(activity).edit().putStringSet(KEY_FAVOURITES, marks).apply();
    }

    static void shareMany(Activity activity, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        try {
            ArrayList<Uri> uris = new ArrayList<Uri>();
            for (Long id : ids) {
                uris.add(ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id));
            }
            boolean many = uris.size() > 1;
            Intent send = new Intent(many ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
            send.setType("image/*");
            if (many) {
                send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            } else {
                send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            }
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(send,
                    many ? "Share photos" : "Share photo"));
        } catch (Throwable e) {
            Menus.message(activity, "Sharing failed", "No app on this phone can share these pictures.");
        }
    }

    /** Asks Android once for all chosen pictures (newer versions) or deletes them one by one. */
    static void deleteMany(final Activity activity, final List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                List<Uri> uris = new ArrayList<Uri>();
                for (Long id : ids) {
                    uris.add(ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id));
                }
                android.app.PendingIntent ask = MediaStore.createDeleteRequest(
                        activity.getContentResolver(), uris);
                activity.startIntentSenderForResult(ask.getIntentSender(), 7403, null, 0, 0, 0);
                return;
            } catch (Throwable ignored) {
            }
        }
        int done = 0;
        for (Long id : ids) {
            try {
                Uri uri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                if (activity.getContentResolver().delete(uri, null, null) > 0) {
                    done++;
                }
            } catch (Throwable ignored) {
            }
        }
        activity.recreate();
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
