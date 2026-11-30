package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class Icons {

    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(160);
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    private Icons() {
    }

    static void bind(final Context context, final ImageView view, final String url, String seed) {
        bind(context, view, url, seed, false);
    }

    static void bind(final Context context, final ImageView view, final String url, String seed,
                     boolean red) {
        view.setImageBitmap(letter(context, seed, red));
        if (url == null || url.length() == 0) {
            view.setTag("");
            return;
        }
        view.setTag(url);
        Bitmap cached = MEMORY.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = fetch(context, url);
                if (bitmap == null) {
                    return;
                }
                MEMORY.put(url, bitmap);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (url.equals(view.getTag())) {
                            view.setImageBitmap(bitmap);
                        }
                    }
                });
            }
        });
    }

    private static final int[] RED_PALETTE = {
            0xFFF2797F, 0xFFD9676F, 0xFFE7847C, 0xFFC75F68
    };

    static Bitmap letter(Context context, String seed) {
        return letter(context, seed, false);
    }

    static Bitmap letter(Context context, String seed, boolean red) {
        int size = Ui.dp(context, 56);
        if (size <= 0) {
            size = 112;
        }
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(red ? redColor(seed) : Ui.paletteColor(seed));
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);

        String initial = (seed == null || seed.length() == 0)
                ? "?" : seed.substring(0, 1).toUpperCase();
        paint.setColor(0xFF0A0E13);
        paint.setTextSize(size * 0.44f);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float baseline = size / 2f - (metrics.ascent + metrics.descent) / 2f;
        canvas.drawText(initial, size / 2f, baseline, paint);
        return bitmap;
    }

    private static int redColor(String seed) {
        if (seed == null || seed.length() == 0) {
            return RED_PALETTE[0];
        }
        int hash = 0;
        for (int i = 0; i < seed.length(); i++) {
            hash = hash * 31 + seed.charAt(i);
        }
        return RED_PALETTE[Math.abs(hash) % RED_PALETTE.length];
    }

    private static Bitmap fetch(Context context, String url) {
        File cached = cacheFile(context, url);
        if (cached != null && cached.exists() && cached.length() > 0) {
            Bitmap stored = BitmapFactory.decodeFile(cached.getAbsolutePath());
            if (stored != null) {
                return stored;
            }
        }
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setInstanceFollowRedirects(true);
            if (connection.getResponseCode() != 200) {
                return null;
            }
            InputStream input = connection.getInputStream();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            input.close();
            byte[] bytes = buffer.toByteArray();
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bitmap != null && cached != null) {
                FileOutputStream output = new FileOutputStream(cached);
                output.write(bytes);
                output.close();
            }
            return bitmap;
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static File cacheFile(Context context, String url) {
        try {
            File dir = new File(context.getCacheDir(), "icons");
            if (!dir.exists() && !dir.mkdirs()) {
                return null;
            }
            return new File(dir, Integer.toHexString(url.hashCode()) + ".img");
        } catch (Exception e) {
            return null;
        }
    }
}