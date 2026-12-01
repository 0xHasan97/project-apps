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
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Icons {

    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(120);
    private static final ExecutorService POOL = Executors.newFixedThreadPool(6);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    /** An icon is drawn into a 56dp box, so it is only crisp from about this size up. */
    private static final int SHARP = 144;
    /** At this size the search for a better copy stops. */
    private static final int ENOUGH = 96;
    /** Below this the result would still be soft, so the page is asked for a better one. */
    private static final int FLOOR = 48;
    private static final int MAX_BYTES = 512 * 1024;
    private static final int MAX_PAGE = 192 * 1024;
    private static final int TIMEOUT = 4000;

    /** The size a site advertises for its own icon, before the plain favicon. */
    private static final String[] TOUCH = {
            "/apple-touch-icon.png",
            "/apple-touch-icon-precomposed.png",
            "/android-chrome-192x192.png"
    };

    /** The icon links a page declares, read when the fixed paths come up empty. */
    private static final Pattern LINK = Pattern.compile("(?i)<link\\b[^>]*>");
    private static final Pattern REL = Pattern.compile("(?i)rel\\s*=\\s*[\"\']([^\"\']*)[\"\']");
    private static final Pattern HREF = Pattern.compile("(?i)href\\s*=\\s*[\"\']([^\"\']*)[\"\']");
    private static final Pattern SIZES = Pattern.compile("(?i)sizes\\s*=\\s*[\"\']([^\"\']*)[\"\']");
    private static final Pattern PIXELS = Pattern.compile("(\\d+)\\s*x\\s*\\d+");

    private Icons() {
    }

    static void bind(final Context context, final ImageView view, final String iconUrl,
                     final String siteUrl, final String seed) {
        view.setImageBitmap(letter(context, seed));
        if ((iconUrl == null || iconUrl.length() == 0)
                && (siteUrl == null || siteUrl.length() == 0)) {
            view.setTag("");
            return;
        }
        final String key = (siteUrl == null ? "" : siteUrl) + "|" + (iconUrl == null ? "" : iconUrl);
        view.setTag(key);
        Bitmap cached = MEMORY.get(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = fetch(context, key, iconUrl, siteUrl);
                if (bitmap == null) {
                    return;
                }
                MEMORY.put(key, bitmap);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (key.equals(view.getTag())) {
                            view.setImageBitmap(bitmap);
                        }
                    }
                });
            }
        });
    }

    static Bitmap letter(Context context, String seed) {
        int size = Ui.dp(context, 56);
        if (size <= 0) {
            size = 112;
        }
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Ui.paletteColor(seed));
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

    /**
     * The catalogue only ships 16 pixel icons, which smear when the grid draws them at
     * 56dp, so a site is asked for its own icon first, then its page is asked which one it
     * declares, and the catalogue copy is only the last resort.
     */
    private static Bitmap fetch(Context context, String key, String iconUrl, String siteUrl) {
        File cached = cacheFile(context, key);
        if (cached != null && cached.exists() && cached.length() > 0) {
            Bitmap stored = decode(read(cached));
            if (stored != null && side(stored) >= FLOOR) {
                return stored;
            }
        }

        Bitmap best = null;
        String origin = origin(siteUrl);
        if (origin != null) {
            for (int i = 0; i < TOUCH.length; i++) {
                best = better(best, decode(download(origin + TOUCH[i], MAX_BYTES)));
                if (best != null && side(best) >= ENOUGH) {
                    break;
                }
            }
            // A page usually names its own best icon, which beats guessing at a path.
            if (best == null || side(best) < ENOUGH) {
                String[] declared = declaredIcons(origin);
                for (int i = 0; i < declared.length; i++) {
                    best = better(best, decode(download(declared[i], MAX_BYTES)));
                    if (best != null && side(best) >= ENOUGH) {
                        break;
                    }
                }
            }
            if (best == null || side(best) < ENOUGH) {
                best = better(best, decode(download(origin + "/favicon.ico", MAX_BYTES)));
            }
        }
        if (best == null || side(best) < FLOOR) {
            best = better(best, decode(download(iconUrl, MAX_BYTES)));
        }
        if (best == null) {
            return null;
        }
        if (cached != null) {
            save(cached, best);
        }
        return best;
    }

    /** Reads the icon links of the home page, largest declared size first. */
    private static String[] declaredIcons(String origin) {
        byte[] page = download(origin + "/", MAX_PAGE);
        if (page == null || page.length == 0) {
            return new String[0];
        }
        String markup;
        try {
            markup = new String(page, "UTF-8");
        } catch (Exception e) {
            return new String[0];
        }
        List<String> urls = new ArrayList<String>();
        List<Integer> scores = new ArrayList<Integer>();
        Matcher link = LINK.matcher(markup);
        while (link.find()) {
            String tag = link.group();
            Matcher rel = REL.matcher(tag);
            if (!rel.find()) {
                continue;
            }
            String relation = rel.group(1).toLowerCase(Locale.US);
            if (relation.indexOf("icon") < 0) {
                continue;
            }
            Matcher href = HREF.matcher(tag);
            if (!href.find()) {
                continue;
            }
            String address = href.group(1).trim();
            if (address.length() == 0 || address.startsWith("data:")) {
                continue;
            }
            String absolute = resolve(origin, address);
            if (absolute == null) {
                continue;
            }
            int score = relation.indexOf("apple-touch") >= 0 ? 1 : 0;
            Matcher sizes = SIZES.matcher(tag);
            if (sizes.find()) {
                Matcher pixels = PIXELS.matcher(sizes.group(1));
                if (pixels.find()) {
                    try {
                        score += Integer.parseInt(pixels.group(1));
                    } catch (Exception e) {
                        // A sizes hint we cannot read just leaves the score alone.
                    }
                }
            }
            urls.add(absolute);
            scores.add(Integer.valueOf(score));
        }
        int take = Math.min(4, urls.size());
        String[] ordered = new String[take];
        boolean[] used = new boolean[urls.size()];
        for (int slot = 0; slot < take; slot++) {
            int pick = -1;
            for (int i = 0; i < urls.size(); i++) {
                if (used[i]) {
                    continue;
                }
                if (pick < 0 || scores.get(i).intValue() > scores.get(pick).intValue()) {
                    pick = i;
                }
            }
            used[pick] = true;
            ordered[slot] = urls.get(pick);
        }
        return ordered;
    }

    private static String resolve(String origin, String address) {
        try {
            if (address.startsWith("http://") || address.startsWith("https://")) {
                return address;
            }
            if (address.startsWith("//")) {
                return origin.substring(0, origin.indexOf("://") + 1) + address;
            }
            if (address.startsWith("/")) {
                return origin + address;
            }
            return new URL(new URL(origin + "/"), address).toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap better(Bitmap best, Bitmap candidate) {
        if (candidate == null) {
            return best;
        }
        if (best == null || side(candidate) > side(best)) {
            return candidate;
        }
        return best;
    }

    private static int side(Bitmap bitmap) {
        return Math.min(bitmap.getWidth(), bitmap.getHeight());
    }

    private static String origin(String url) {
        if (url == null || url.length() == 0) {
            return null;
        }
        try {
            URL parsed = new URL(url);
            String protocol = parsed.getProtocol();
            if (!"http".equals(protocol) && !"https".equals(protocol)) {
                return null;
            }
            int port = parsed.getPort();
            return protocol + "://" + parsed.getHost() + (port > 0 ? ":" + port : "");
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] download(String url, int limit) {
        if (url == null || url.length() == 0) {
            return null;
        }
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(TIMEOUT);
            connection.setReadTimeout(TIMEOUT);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setInstanceFollowRedirects(true);
            if (connection.getResponseCode() != 200) {
                return null;
            }
            InputStream input = connection.getInputStream();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            int total = 0;
            while ((read = input.read(chunk)) > 0) {
                total += read;
                // A page is read for its head only, an image that long is not an icon.
                if (total > limit) {
                    break;
                }
                buffer.write(chunk, 0, read);
            }
            input.close();
            return buffer.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /** Decodes at the smallest sample that still leaves the icon sharp, then caps it. */
    private static Bitmap decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        int largest = Math.max(bounds.outWidth, bounds.outHeight);
        if (largest <= 0) {
            return null;
        }
        int sample = 1;
        while (largest / (sample * 2) >= SHARP) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (bitmap == null) {
            return null;
        }
        if (Math.max(bitmap.getWidth(), bitmap.getHeight()) > SHARP) {
            float scale = SHARP / (float) Math.max(bitmap.getWidth(), bitmap.getHeight());
            bitmap = Bitmap.createScaledBitmap(bitmap,
                    Math.max(1, Math.round(bitmap.getWidth() * scale)),
                    Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
        }
        return bitmap;
    }

    private static byte[] read(File file) {
        try {
            FileInputStream input = new FileInputStream(file);
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            input.close();
            return buffer.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static void save(File file, Bitmap bitmap) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes);
            FileOutputStream output = new FileOutputStream(file);
            output.write(bytes.toByteArray());
            output.close();
        } catch (Exception e) {
            // A cache that cannot be written just means the icon is fetched again.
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
