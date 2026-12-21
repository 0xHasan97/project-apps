package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The catalogue ships 16 pixel icons, which smear when the grid draws them at 56dp, so a
 * site is asked for its own icon instead: the icons its page declares, the sizes its web
 * app manifest lists, the usual touch icon paths, and its favicon, in that order. Nothing
 * under 48 pixels is ever shown, because an upscaled copy looks worse than the letter a
 * site falls back to, and the copy that is won is kept on disk so a grid redraws sharp
 * and at once.
 */
final class Icons {

    /**
     * Every memory cache is capped by the bytes the bitmaps really hold, not by how many
     * entries it keeps: one 512 px portrait is dozens of times one icon, so a count cap
     * let a short row of pictures sit on tens of megabytes of heap.
     */
    private static final int ICON_CACHE_KB = 16 * 1024;
    private static final int PHOTO_CACHE_KB = 12 * 1024;
    private static final int CUT_CACHE_KB = 4 * 1024;

    private static final LruCache<String, Bitmap> MEMORY =
            new LruCache<String, Bitmap>(ICON_CACHE_KB) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value == null ? 0 : Math.max(1, value.getByteCount() / 1024);
                }
            };
    /** Portraits are twelve times the pixels of an icon, so they get their own byte budget. */
    private static final LruCache<String, Bitmap> PORTRAITS =
            new LruCache<String, Bitmap>(PHOTO_CACHE_KB) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value == null ? 0 : Math.max(1, value.getByteCount() / 1024);
                }
            };
    /** The mark with its own square taken away, so it hangs on the blur instead of a box. */
    private static final LruCache<String, Bitmap> CUTS =
            new LruCache<String, Bitmap>(CUT_CACHE_KB) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value == null ? 0 : Math.max(1, value.getByteCount() / 1024);
                }
            };
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String USER_AGENT = WebSetup.MOBILE_UA;

    /** An icon is drawn into a 56dp box, so it is only crisp from about this size up. */
    private static final int SHARP = 144;
    /** At this size the search for a better copy stops. */
    private static final int ENOUGH = 96;
    /**
     * Above this a copy is worth drawing. A site that publishes nothing bigger gets the
     * small icon the directory ships for it, blurred but recognisable, rather than a
     * letter: a soft logo still tells a reader which site a row is.
     */
    private static final int FLOOR = 16;
    private static final int MAX_BYTES = 512 * 1024;
    /** A card shows one portrait as wide as the column, so it is kept larger than an icon. */
    private static final int PHOTO = 512;
    private static final int PHOTO_FLOOR = 320;
    private static final int MAX_PHOTO_BYTES = 2 * 1024 * 1024;
    private static final int MAX_PAGE = 256 * 1024;
    private static final int TIMEOUT = 5000;
    private static final long MISS_DAYS = 30L * 24L * 60L * 60L * 1000L;

    /** Asked only for a site that publishes nothing bigger than a favicon. */
    private static final String FAVICON_SERVICE =
            "https://www.google.com/s2/favicons?sz=128&domain=";

    /**
     * Every icon this build ships for, in one file at the end of the latest release. One
     * request at line speed beats a thousand handshakes to a thousand different hosts.
     */
    private static final String PACK_URL =
            "https://github.com/0xHasan97/project-apps/releases/latest/download/logos.zip";
    private static final int PACK_MAX = 64 * 1024 * 1024;
    private static final int PACK_TIMEOUT = 120000;
    /**
     * Bumped whenever the pack itself changes, so an install that already holds the
     * current one is told so instead of fetching the same file again.
     */
    private static final int PACK_REV = 23;
    /** Written after a pack unpacks, the revision and how many icons it held. */
    private static final String PACK_MARK = ".pack";

    /**
     * The optional account pack: the profile pictures and screenshots every account card
     * draws, whether it sits in an account section or is a photo row inside an ordinary
     * one. Kept apart from the site marks so the logo pack can stay a logo pack.
     */
    private static final String ACCOUNTS_URL =
            "https://github.com/0xHasan97/project-apps/releases/latest/download/accounts.zip";
    private static final int ACCOUNTS_MAX = 256 * 1024 * 1024;
    private static final int ACCOUNTS_TIMEOUT = 240000;
    private static final int ACCOUNTS_REV = 4;
    private static final String ACCOUNTS_MARK = ".accounts";

    /**
     * The account pictures the old logo pack used to carry. One upgrade removes them
     * from the shared cache unless the current account pack is already installed, so
     * those cards start online like every other account card instead of quietly drawing
     * a picture the logo pack no longer answers for.
     */
    private static final String MOVED_MARK = ".moved";
    private static final int MOVED_REV = 1;
    private static final String[] MOVED = {
            "6f49972c.img", "15000d2.img", "f09582b9.img",
            "6d8e7bdb.img", "a8f72ea.img", "c3ba6e59.img", "cd35e64f.img",
            "66e15530.img", "5fd5da96.img", "6f3c7092.img", "fb9c107a.img",
            "418385d3.img", "49987227.img", "f6519685.img", "c7517b5a.img",
            "b91485c9.img"
    };

    /** Fixed paths, tried when a page names nothing usable. */
    private static final String[] TOUCH = {
            "/apple-touch-icon.png",
            "/apple-touch-icon-precomposed.png",
            "/android-chrome-512x512.png",
            "/android-chrome-192x192.png"
    };

    private static final Pattern LINK = Pattern.compile("(?i)<link\\b[^>]*>");
    private static final Pattern REL = Pattern.compile("(?i)rel\\s*=\\s*[\"\']([^\"\']*)[\"\']");
    private static final Pattern HREF = Pattern.compile("(?i)href\\s*=\\s*[\"\']([^\"\']*)[\"\']");
    private static final Pattern SIZES = Pattern.compile("(?i)sizes\\s*=\\s*[\"\']([^\"\']*)[\"\']");
    private static final Pattern PIXELS = Pattern.compile("(\\d+)\\s*x\\s*\\d+");

    /** The copy the pack already put on disk, decoded here so the first frame is the logo. */
    static Bitmap stored(Context context, String siteUrl, String iconUrl, int cap) {
    File file = cacheFile(context, keyFor(siteUrl, iconUrl));
    if (file == null || !file.exists() || file.length() == 0) {
    return null;
    }
    Bitmap bitmap = decodeAt(read(file), cap);
    return bitmap != null && side(bitmap) >= 8 ? bitmap : null;
    }

    private Icons() {
    }

    static void bind(final Context context, final ImageView view, final String iconUrl,
    final String siteUrl, final String seed) {
    if ((iconUrl == null || iconUrl.length() == 0)
    && (siteUrl == null || siteUrl.length() == 0)) {
    view.setImageBitmap(letter(context, seed));
    view.setTag("");
    return;
    }
    final String key = keyFor(siteUrl, iconUrl);
    view.setTag(key);
    Bitmap cached = MEMORY.get(key);
    if (cached == null) {
    // The pack is already on disk: reading it here draws the row with its own
    // logo on the first frame, never with a letter that is swapped a moment later.
    cached = stored(context, siteUrl, iconUrl, PHOTO);
    if (cached != null) {
    MEMORY.put(key, cached);
    }
    }
    if (cached != null) {
    view.setImageBitmap(cached);
    return;
    }
    view.setImageBitmap(letter(context, seed));
    Bg.image(new Runnable() {
    @Override
    public void run() {
    final Bitmap bitmap = fetch(context, key, siteUrl, iconUrl, false);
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

    /**
     * One picture for a card, the whole box behind it. The pack answers first, keyed the
     * same way as a row, so a card never waits on the network for a picture the pack holds;
     * only a site with no packed copy is fetched.
     */
    static void bindPhoto(final Context context, final ImageView view, final String siteUrl,
                          final String iconUrl, final String seed, final boolean packed) {
        view.setImageBitmap(letter(context, seed));
        if ((iconUrl == null || iconUrl.length() == 0)
                && (siteUrl == null || siteUrl.length() == 0)) {
            view.setTag("");
            return;
        }
        final String key = "photo|" + keyFor(siteUrl, iconUrl);
        view.setTag(key);
        Bitmap cached = PORTRAITS.get(key);
        if (cached == null && packed) {
            // Only a picture row reads the pack; an account card keeps the creator's own
            // photograph, which the pack never holds.
            cached = stored(context, siteUrl, iconUrl, PHOTO);
            if (cached != null) {
                PORTRAITS.put(key, cached);
            }
        }
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        if (iconUrl == null || iconUrl.length() == 0) {
            // Nothing packed and nothing to fetch: the box keeps the site's initials.
            return;
        }
        Bg.image(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = photo(context, key, iconUrl);
                if (bitmap == null) {
                    return;
                }
                PORTRAITS.put(key, bitmap);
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

    /**
     * A logo card: the site's own mark in the middle of the card's surface, with whatever
     * square it was drawn on taken away. It runs the same discovery as an ordinary icon,
     * but the winning picture is decoded at PHOTO and kept in the photo cache, so a page's
     * 180 px touch icon reaches a 152 dp card whole instead of being cut to the grid's 144 px.
     */
    static void bindCard(final Context context, final ImageView front,
    final String siteUrl, final String iconUrl, final String seed) {
    if ((iconUrl == null || iconUrl.length() == 0)
    && (siteUrl == null || siteUrl.length() == 0)) {
    front.setImageBitmap(letter(context, seed, Ui.dp(context, 84)));
    front.setTag("");
    return;
    }
    final String key = "wide|" + keyFor(siteUrl, iconUrl);
    front.setTag(key);
    Bitmap cached = PORTRAITS.get(key);
    if (cached == null) {
    // Same rule as a row: the pack answers before the first frame is drawn.
    cached = stored(context, siteUrl, iconUrl, PHOTO);
    if (cached != null) {
    PORTRAITS.put(key, cached);
    }
    }
    if (cached != null) {
        // A logo out of the pack is drawn exactly as the site drew it, background and all,
        // with the card's own corner cut into the plate.
        show(front, tile(context, cached));
    return;
    }
    front.setImageBitmap(letter(context, seed, Ui.dp(context, 84)));
    Bg.image(new Runnable() {
    @Override
    public void run() {
    final Bitmap bitmap = wide(context, key, siteUrl, iconUrl);
    if (bitmap == null) {
    return;
    }
        // A mark taken from the live page keeps its own plate too; only the card's own
        // corner is cut into it.
        PORTRAITS.put(key, bitmap);
    MAIN.post(new Runnable() {
    @Override
    public void run() {
    if (key.equals(front.getTag())) {
                show(front, tile(context, bitmap));
    }
    }
    });
    }
    });
    }

    /**
     * A small mark takes the card's own corner: a 16 px favicon drawn as a hard square would
     * sit in a rounded box with four edges that do not match it. The arc is the card's,
     * scaled to the mark, so the tile reads as part of the box rather than a stamp on it.
     * A wide wordmark keeps its edges, because a corner would cut the letters.
     */
    /**
     * Every mark drawn on a card is first brought to the size the card draws it at, then cut
     * with the card's own arc. Sizing first is what makes the corner the same on every card:
     * a 16 px favicon and a 1,200 px cover used to take an arc measured in their own pixels,
     * so one looked round and the other nearly square once the view scaled it. Now both are
     * the same box with the same corner, and the plate the site drew behind its mark is kept.
     */
    private static Bitmap tile(Context context, Bitmap source) {
        if (source == null) {
            return null;
        }
        int box = Ui.dp(context, 88);
        int side = Math.min(source.getWidth(), source.getHeight());
        Bitmap work = source;
        if (side != box) {
            float scale = box / (float) Math.max(side, 1);
            work = Bitmap.createScaledBitmap(work,
                    Math.max(1, Math.round(work.getWidth() * scale)),
                    Math.max(1, Math.round(work.getHeight() * scale)), true);
        }
        int width = work.getWidth();
        int height = work.getHeight();
        float radius = Math.min(width, height) * 0.26f;
        Bitmap rounded = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(rounded);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFFFFFFFF);
        Path path = new Path();
        path.addRoundRect(new RectF(0, 0, width, height), radius, radius, Path.Direction.CW);
        canvas.drawPath(path, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(work, 0, 0, paint);
        return rounded;
    }

    private static Bitmap pad(Bitmap source, int margin) {
        int width = source.getWidth();
        int height = source.getHeight();
        Bitmap framed = Bitmap.createBitmap(width + margin * 2, height + margin * 2,
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(framed);
        canvas.drawBitmap(source, margin, margin, null);
        return framed;
    }

    private static void show(ImageView front, Bitmap cut) {
        front.setImageBitmap(cut);
    }

    private static Bitmap cut(String key, Bitmap sharp) {
        // The cut belongs to the dark card, where the mark floats on a near-black surface.
        // A light card is white, and a white mark on it would disappear, so a light card
        // keeps the logo exactly as the site drew it.
        if (Ui.light) {
            return sharp;
        }
        Bitmap cached = CUTS.get(key);
        if (cached == null) {
            cached = cutOut(sharp);
        cached = pad(cached, Math.max(4, Math.round(Math.min(cached.getWidth(), cached.getHeight()) * 0.12f)));
            CUTS.put(key, cached);
        }
        return cached;
    }

    /**
     * A mark with its own background taken away. The colour a logo repeats along a ring just
     * inside its own edge is its background — a white square, a cyan tile, a black plate —
     * and dropping that colour leaves the mark itself hanging over the card's blur. A mark
     * that is drawn on transparency, or only fills a corner of its canvas, is left alone.
     */
    private static Bitmap cutOut(Bitmap source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);

        int left = width;
        int right = -1;
        int top = height;
        int bottom = -1;
        int content = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (((pixels[y * width + x] >>> 24) & 0xFF) < 200) {
                    continue;
                }
                content++;
                if (x < left) {
                    left = x;
                }
                if (x > right) {
                    right = x;
                }
                if (y < top) {
                    top = y;
                }
                if (y > bottom) {
                    bottom = y;
                }
            }
        }
        if (right - left < 8 || bottom - top < 8) {
            return source;
        }
        // A mark that only fills a small part of its canvas sits on transparency, not on a
        // background, so there is nothing to take away.
        if ((long) content * 4 < (long) width * height) {
            return source;
        }

        // A square tile is sampled close to its edge; a round or scalloped mark has to be
        // sampled further in, where its own edge still runs all the way round.
        int inset = Math.max(3, Math.min(right - left, bottom - top) / 12);
        int[] buckets = new int[4096];
        int opaque = 0;
        int positions = 0;
        int ringLeft = left + inset;
        int ringRight = right - inset;
        int ringTop = top + inset;
        int ringBottom = bottom - inset;
        for (int x = ringLeft; x <= ringRight; x++) {
            opaque = tally(pixels[ringTop * width + x], buckets, opaque);
            opaque = tally(pixels[ringBottom * width + x], buckets, opaque);
            positions += 2;
        }
        for (int y = ringTop; y <= ringBottom; y++) {
            opaque = tally(pixels[y * width + ringLeft], buckets, opaque);
            opaque = tally(pixels[y * width + ringRight], buckets, opaque);
            positions += 2;
        }
        int best = 0;
        int count = 0;
        for (int i = 0; i < buckets.length; i++) {
            if (buckets[i] > count) {
                count = buckets[i];
                best = i;
            }
        }
        if (opaque == 0 || opaque * 5 < positions * 2 || count * 20 < opaque * 11) {
            return source;
        }
        int colour = 0xFF000000
                | (((best >> 8) & 0xF) * 17) << 16
                | (((best >> 4) & 0xF) * 17) << 8
                | ((best & 0xF) * 17);
        int red = (colour >> 16) & 0xFF;
        int green = (colour >> 8) & 0xFF;
        int blue = colour & 0xFF;

        // The colour has to be the one the mark repeats, not a colour it wears once.
        int hits = 0;
        int total = 0;
        for (int i = 0; i < pixels.length; i += 3) {
            int pixel = pixels[i];
            if (((pixel >>> 24) & 0xFF) < 200) {
                continue;
            }
            total++;
            if (Math.abs(((pixel >> 16) & 0xFF) - red) <= 40
                    && Math.abs(((pixel >> 8) & 0xFF) - green) <= 40
                    && Math.abs((pixel & 0xFF) - blue) <= 40) {
                hits++;
            }
        }
        if (total == 0 || hits * 100 < total * 32) {
            return source;
        }

        // Only the background that runs to the edge is taken away, so a shape of the same
        // colour inside the mark — the black face in an orange disc, a white flower on a
        // cyan tile — stays part of the mark.
        boolean[] seen = new boolean[pixels.length];
        int[] queue = new int[pixels.length];
        int head = 0;
        int tail = 0;
        for (int x = left; x <= right; x++) {
            tail = seed(pixels, seen, queue, tail, top * width + x, red, green, blue);
            tail = seed(pixels, seen, queue, tail, bottom * width + x, red, green, blue);
        }
        for (int y = top; y <= bottom; y++) {
            tail = seed(pixels, seen, queue, tail, y * width + left, red, green, blue);
            tail = seed(pixels, seen, queue, tail, y * width + right, red, green, blue);
        }
        while (head < tail) {
            int index = queue[head++];
            pixels[index] = 0;
            int x = index % width;
            int y = index / width;
            if (x > 0) {
                tail = seed(pixels, seen, queue, tail, index - 1, red, green, blue);
            }
            if (x < width - 1) {
                tail = seed(pixels, seen, queue, tail, index + 1, red, green, blue);
            }
            if (y > 0) {
                tail = seed(pixels, seen, queue, tail, index - width, red, green, blue);
            }
            if (y < height - 1) {
                tail = seed(pixels, seen, queue, tail, index + width, red, green, blue);
            }
        }
        // A mark that reaches the edge of its own canvas keeps pixels on that edge after a
        // clean cut; a logo whose square was taken away leaves the edge empty. A run of
        // pixels still on the edge means the cut bit into the mark itself — a photographic
        // icon, a drawn outline — so the logo is kept the way the site drew it.
        int edge = 0;
        int edgeAll = 0;
        for (int x = left; x <= right; x++) {
            for (int d = 0; d < 3; d++) {
                edgeAll += 2;
                if (((pixels[(top + d) * width + x] >>> 24) & 0xFF) >= 200) {
                    edge++;
                }
                if (((pixels[(bottom - d) * width + x] >>> 24) & 0xFF) >= 200) {
                    edge++;
                }
            }
        }
        for (int y = top; y <= bottom; y++) {
            for (int d = 0; d < 3; d++) {
                edgeAll += 2;
                if (((pixels[y * width + left + d] >>> 24) & 0xFF) >= 200) {
                    edge++;
                }
                if (((pixels[y * width + right - d] >>> 24) & 0xFF) >= 200) {
                    edge++;
                }
            }
        }
        if (edge * 100 > edgeAll) {
            return source;
        }
        if (tail * 20 > content * 19) {
            return source;
        }
        Bitmap out = source.copy(Bitmap.Config.ARGB_8888, true);
        out.setPixels(pixels, 0, width, 0, 0, width, height);
        return shadowed(out);
    }

    /**
     * A mark with a soft shadow under it. The shadow is what keeps a white mark legible on a
     * white backdrop without touching the backdrop itself.
     */
    private static Bitmap shadowed(Bitmap cut) {
        int width = cut.getWidth();
        int height = cut.getHeight();
        float scale = Math.min(1f, 256f / Math.max(width, height));
        int inner = Math.round(width * scale);
        int high = Math.round(height * scale);
        int pad = Math.max(6, Math.round(10 * scale));
        Bitmap out = Bitmap.createBitmap(inner + pad * 2, high + pad * 2,
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setShadowLayer(pad * 0.7f, 0, pad * 0.35f, 0xB3000000);
        canvas.drawBitmap(cut, null,
                new android.graphics.RectF(pad, pad, pad + inner, pad + high), paint);
        return out;
    }

    private static int seed(int[] pixels, boolean[] seen, int[] queue, int tail, int index,
                            int red, int green, int blue) {
        if (seen[index]) {
            return tail;
        }
        int pixel = pixels[index];
        if (((pixel >>> 24) & 0xFF) == 0) {
            return tail;
        }
        if (Math.abs(((pixel >> 16) & 0xFF) - red) > 40
                || Math.abs(((pixel >> 8) & 0xFF) - green) > 40
                || Math.abs((pixel & 0xFF) - blue) > 40) {
            return tail;
        }
        seen[index] = true;
        queue[tail++] = index;
        return tail;
    }

    private static int tally(int pixel, int[] buckets, int opaque) {
        if (((pixel >>> 24) & 0xFF) < 200) {
            return opaque;
        }
        int bucket = ((pixel >> 12) & 0xF00) | ((pixel >> 8) & 0xF0) | ((pixel & 0xF0) >> 4);
        buckets[bucket]++;
        return opaque + 1;
    }

    private static Bitmap wide(Context context, String key, String siteUrl, String iconUrl) {
        File file = photoFile(context, key);
        if (file != null && file.exists() && file.length() > 0) {
            Bitmap stored = decodeAt(read(file), PHOTO);
            if (stored != null && side(stored) >= 120) {
                return stored;
            }
        }
        boolean[] answered = new boolean[1];
        // The copy the grid already holds, usually the pack's own icon, is the floor here
        // at any size: a card shows the site's own mark rather than a letter, even when
        // that mark is the 16 px favicon a small site publishes.
        File packed = cacheFile(context, keyFor(siteUrl, iconUrl));
        Bitmap best = null;
        if (packed != null && packed.exists() && packed.length() > 0) {
            Bitmap stored = decodeAt(read(packed), PHOTO);
            if (stored != null && side(stored) >= 8) {
                best = stored;
            }
        }
        if (iconUrl != null && iconUrl.length() > 0) {
            best = better(best, decodeAt(got(iconUrl, MAX_PHOTO_BYTES, answered), PHOTO));
        }
        String origin = origin(siteUrl);
        if (origin != null && (best == null || side(best) < 240)) {
            boolean repo = genericHost(hostOf(origin));
            String[] declared = repo ? new String[0] : declaredIcons(origin, answered);
            for (int i = 0; i < declared.length && (best == null || side(best) < 240); i++) {
                best = better(best, decodeAt(got(declared[i], MAX_PHOTO_BYTES, answered), PHOTO));
            }
            if (answered[0] && !repo) {
                for (int i = 0; i < TOUCH.length && (best == null || side(best) < 240); i++) {
                    best = better(best,
                            decodeAt(got(origin + TOUCH[i], MAX_PHOTO_BYTES, answered), PHOTO));
                }
            }
        }
        if (best == null || side(best) < 8) {
            return null;
        }
        if (file != null) {
            savePhoto(file, best);
        }
        return best;
    }

    /** Drops the in-memory copies so a freshly unpacked pack is what every card draws. */
 static void forget() {
 MEMORY.evictAll();
 PORTRAITS.evictAll();
 CUTS.evictAll();
 }

 private static Bitmap photo(Context context, String key, String url) {
        File file = photoFile(context, key);
        if (file != null && file.exists() && file.length() > 0) {
            Bitmap stored = decodeAt(read(file), PHOTO);
            if (stored != null && side(stored) >= PHOTO_FLOOR) {
                return stored;
            }
        }
        boolean[] answered = new boolean[1];
        Bitmap fresh = decodeAt(got(url, MAX_PHOTO_BYTES, answered), PHOTO);
        if (fresh == null) {
            return null;
        }
        if (file != null) {
            savePhoto(file, fresh);
        }
        return fresh;
    }

    private static void savePhoto(File file, Bitmap bitmap) {
        try {
            FileOutputStream output = new FileOutputStream(file);
            // A logo with soft edges keeps its transparency; a photograph stays small.
            bitmap.compress(bitmap.hasAlpha() ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG,
                    bitmap.hasAlpha() ? 100 : 88, output);
            output.close();
        } catch (Exception e) {
            // A cache that cannot be written is fetched again, nothing else.
        }
    }

    static String keyFor(String siteUrl, String iconUrl) {
        return (siteUrl == null ? "" : siteUrl) + "|" + (iconUrl == null ? "" : iconUrl);
    }

    static Bitmap letter(Context context, String seed) {
        return letter(context, seed, Ui.dp(context, 56));
    }

    /** The coloured initials, at whatever size the caller needs. */
    static Bitmap letter(Context context, String seed, int pixels) {
        int size = pixels;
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

    /** True when this site already has its answer on disk, icon or letter. */
    static boolean cached(Context context, String siteUrl, String iconUrl) {
        String key = keyFor(siteUrl, iconUrl);
        File icon = cacheFile(context, key);
        return icon != null && icon.exists() && icon.length() > 0;
    }

    /**
     * Walks the whole catalogue and fills the icon cache, a few sites at a time, so the
     * grids open sharp and at once from then on. Sites already answered are skipped.
     */
    interface Progress {
 void onProgress(int done, int total);

 /** How many sites actually ended with an icon on disk. */
 void onReady(int ready, int total);

 void onDone();

 /** The phase the download is in, in the words the dialog shows. */
 void onStage(String label);
}

    static void cacheAll(final Context context, final List<String[]> sites,
                         final AtomicBoolean stop, final Progress progress,
                         final boolean packComplete) {
        final int total = sites.size();
        final AtomicInteger done = new AtomicInteger();
        final AtomicInteger ready = new AtomicInteger();
        // Count what the pack already left on disk before walking, so the dialog starts
        // at the real answer and never falls back when a sweep begins.
        for (String[] site : sites) {
            if (cached(context, site[0], site.length > 1 ? site[1] : null)) {
                ready.incrementAndGet();
            }
        }
        report(progress, ready.get(), total);
        if (total == 0) {
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    progress.onDone();
                }
            });
            return;
        }
        if (packComplete) {
            // The pack is the whole answer for this build: every mark it ships is on
            // disk, and the handful of sites it has no mark for keep their letter
            // badges. Asking those sites would only delay the finished line.
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    progress.onReady(ready.get(), total);
                    progress.onDone();
                }
            });
            return;
        }
        // One task per site on the shared IO pool: no pool of its own to start and shut
        // down, and a cancelled sweep only drains queued tasks that return at once.
        for (int index = 0; index < total; index++) {
            final String[] site = sites.get(index);
            Bg.io(new Runnable() {
                @Override
                public void run() {
                    if (stop.get()) {
                        return;
                    }
                    String siteUrl = site[0];
                    String iconUrl = site.length > 1 ? site[1] : null;
                    String key = keyFor(siteUrl, iconUrl);
                    try {
                        boolean had = cached(context, siteUrl, iconUrl);
                        if (!had) {
                            fetch(context, key, siteUrl, iconUrl, true);
                        }
                        if (!had && cached(context, siteUrl, iconUrl)) {
                            ready.incrementAndGet();
                        }
                    } catch (Exception e) {
                        // One site that cannot answer never stops the sweep.
                    }
                    final int finished = done.incrementAndGet();
                    if (finished % 4 == 0 || finished == total) {
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                // A count that only rises: the pack lands first, then each
                                // icon won, so the line never falls back mid-download.
                                progress.onProgress(ready.get(), total);
                            }
                        });
                    }
                    if (finished >= total) {
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                progress.onReady(ready.get(), total);
                                progress.onDone();
                            }
                        });
                    }
                }
            });
        }
    }

    /**
     * Fills the cache the quick way: every icon this build ships for arrives as one file,
     * in one request, at whatever the line can carry. Only when that file cannot be had is
     * the catalogue walked site by site, which is what the app does on its own anyway.
     */
    /** Progress is drawn by the dialog, so it is always handed back on the main thread. */
    private static void stage(final Progress progress, final String label) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                progress.onStage(label);
            }
        });
    }

    private static void report(final Progress progress, final int done, final int total) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                progress.onProgress(done, total);
            }
        });
    }

    private static void finished(final Progress progress) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                progress.onDone();
            }
        });
    }

    static void fillAll(final Context context, final List<String[]> sites,
 final AtomicBoolean stop, final Progress progress) {
 Bg.thread(new Runnable() {
 @Override
 public void run() {
 // The pack is only a head start: a new site, a site the pack could not
 // carry and a site whose old copy was a letter are all still walked.
 boolean packed = pack(context, stop, progress);
 if (!stop.get()) {
 cacheAll(context, sites, stop, progress, packed);
 }
 }
 }, "logo-pack").start();
}

    /** Unpacks the logo pack into the cache. False means the caller should fetch instead. */
    private static boolean pack(Context context, AtomicBoolean stop, Progress progress) {
        return unpack(context, PACK_URL, PACK_MAX, PACK_TIMEOUT, PACK_MARK, PACK_REV,
                "site logo pack", "logos", stop, progress);
    }

    /**
     * The account pack is optional. It fills the same photo cache the cards already draw
     * from, so after this one request every OnlyFans, Reddit and Twitter card opens with
     * its own picture on any later launch, with no network at all.
     */
    static void fillAccounts(final Context context, final int total, final AtomicBoolean stop,
                             final Progress progress) {
        Bg.thread(new Runnable() {
            @Override
            public void run() {
                File dir = cacheDir(context);
                int have = packed(dir, ACCOUNTS_MARK, ACCOUNTS_REV);
                if (have > 0) {
                    report(progress, have, have);
                    stage(progress, "All " + have + " account photos are already downloaded");
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            progress.onReady(have, total);
                        }
                    });
                    finished(progress);
                    return;
                }
                unpack(context, ACCOUNTS_URL, ACCOUNTS_MAX, ACCOUNTS_TIMEOUT,
                        ACCOUNTS_MARK, ACCOUNTS_REV, "account photo pack", "account photos",
                        stop, progress);
                final int done = packed(dir, ACCOUNTS_MARK, ACCOUNTS_REV);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        progress.onReady(done, total);
                    }
                });
                finished(progress);
            }
        }, "account-pack").start();
    }

    /** How many account photos the optional pack has put on disk, or zero. */
    static int accountsOnDisk(Context context) {
        return packed(cacheDir(context), ACCOUNTS_MARK, ACCOUNTS_REV);
    }

    /** True once this release's logo pack is fully unpacked. */
    static boolean logoPackInstalled(Context context) {
        return packed(cacheDir(context), PACK_MARK, PACK_REV) > 0;
    }

    /**
     * Removes the logo pack and the ordinary site marks it left on disk. Account photos
     * are kept, so the two rows in Settings can be cleared one at a time.
     */
    static void clearLogoPack(Context context) {
        clearPack(context, false);
    }

    /** Removes the account photo pack and its copies, leaving the site logos alone. */
    static void clearAccountsPack(Context context) {
        clearPack(context, true);
    }

    private static void clearPack(Context context, boolean accounts) {
        List<Catalog.Site> other = accounts
                ? Catalog.logoSites(context, true)
                : Catalog.accountSites(context);
        java.util.HashSet<String> keepIcons = new java.util.HashSet<String>();
        java.util.HashSet<String> keepPhotos = new java.util.HashSet<String>();
        for (Catalog.Site site : other) {
            String key = keyFor(site.url, site.iconUrl);
            String base = Integer.toHexString(key.hashCode());
            keepIcons.add(base + ".img");
            keepIcons.add(base + ".none");
            keepPhotos.add(Integer.toHexString(("photo|" + key).hashCode()) + ".img");
            keepPhotos.add(Integer.toHexString(("wide|" + key).hashCode()) + ".img");
        }
        File dir = cacheDir(context);
        if (dir != null && dir.isDirectory()) {
            File[] files = dir.listFiles();
            if (files != null) {
                String marker = accounts ? ACCOUNTS_MARK : PACK_MARK;
                for (File file : files) {
                    String name = file.getName();
                    if (name.equals(marker)) {
                        file.delete();
                    } else if ((name.endsWith(".img") || name.endsWith(".none"))
                            && !keepIcons.contains(name)) {
                        file.delete();
                    }
                }
            }
        }
        File photos = new File(context.getCacheDir(), "photos");
        if (photos.isDirectory()) {
            File[] files = photos.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.getName().endsWith(".img")
                            && !keepPhotos.contains(file.getName())) {
                        file.delete();
                    }
                }
            }
        }
        forget();
    }

    /**
     * One pass after the upgrade that moved the account pictures out of the logo pack.
     * A reader who already installed the current account pack keeps every file; anyone
     * else loses the sixteen old logo-pack pictures, so those cards fetch online again
     * unless they download the account pack.
     */
    static void sweepMoved(Context context) {
        File dir = cacheDir(context);
        if (dir == null || packed(dir, MOVED_MARK, MOVED_REV) > 0) {
            return;
        }
        if (accountsOnDisk(context) <= 0) {
            for (String name : MOVED) {
                File file = new File(dir, name);
                if (file.exists()) {
                    file.delete();
                }
            }
        }
        mark(dir, MOVED_MARK, MOVED_REV, 1);
    }

    /**
     * One zip, one marker: the logo pack and the account pack share the download and the
     * unpacking, and differ only in the file they read and the marker they leave.
     */
    private static boolean unpack(Context context, String address, int limit, int timeout,
                                  String markName, int revision, String label, String noun,
                                  AtomicBoolean stop, Progress progress) {
        File dir = cacheDir(context);
        if (dir == null) {
            return false;
        }
        int have = packed(dir, markName, revision);
        if (have > 0) {
            report(progress, have, have);
            stage(progress, "All " + have + " " + noun + " are already downloaded");
            return true;
        }
        stage(progress, "Fetching the " + label);
        byte[] body = downloadBytes(address, limit, timeout);
        if (body == null || body.length == 0) {
            return false;
        }
        int done = 0;
        int total = 0;
        try {
            ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(body));
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null && !stop.get()) {
                String name = entry.getName();
                if (entry.isDirectory() || name == null) {
                    continue;
                }
                if ("!count.txt".equals(name)) {
                    total = count(read(zip));
                    report(progress, 0, total);
                    continue;
                }
                if (!name.endsWith(".img") || name.indexOf('/') >= 0) {
                    continue;
                }
                if (!write(new File(dir, name), zip)) {
                    continue;
                }
                // The pack is the answer for this site, so a stale miss goes with it.
                File miss = new File(dir, name.substring(0, name.length() - 4) + ".none");
                if (miss.exists()) {
                    miss.delete();
                }
                done++;
                if (done % 24 == 0) {
                    report(progress, done, total);
                }
            }
            zip.close();
        } catch (Exception e) {
            // A pack cut short still leaves every icon it did unpack in place.
        }
        if (done == 0) {
            return false;
        }
        if (stop.get()) {
            return true;
        }
        if (total > 0 && done < total) {
            // A pack cut short is not the whole answer, so the sweep still runs.
            return false;
        }
        mark(dir, markName, revision, done);
        report(progress, done, total > 0 ? total : done);
        return true;
    }

    /** How many icons are already cached, which tells a first launch from a later one. */
    static int iconsOnDisk(Context context) {
        File dir = cacheDir(context);
        if (dir == null) {
            return 0;
        }
        String[] names = dir.list();
        if (names == null) {
            return 0;
        }
        int count = 0;
        for (String name : names) {
            if (name.endsWith(".img")) {
                count++;
            }
        }
        return count;
    }

    /** How many pictures this release's pack put on disk, or zero when it has not yet. */
    private static int packed(File dir, String name, int revision) {
        if (dir == null) {
            return 0;
        }
        File mark = new File(dir, name);
        if (!mark.exists()) {
            return 0;
        }
        String text = readText(mark);
        int split = text.indexOf(':');
        if (split <= 0) {
            return 0;
        }
        try {
            if (Integer.parseInt(text.substring(0, split).trim()) != revision) {
                return 0;
            }
            int count = Integer.parseInt(text.substring(split + 1).trim());
            return count > 0 ? count : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static void mark(File dir, String name, int revision, int count) {
        try {
            FileOutputStream output = new FileOutputStream(new File(dir, name));
            output.write((revision + ":" + count).getBytes("UTF-8"));
            output.close();
        } catch (Exception e) {
            // Without the mark the next press simply fetches again.
        }
    }

    private static String readText(File file) {
        try {
            byte[] bytes = new byte[(int) file.length()];
            FileInputStream input = new FileInputStream(file);
            int read = input.read(bytes);
            input.close();
            return read > 0 ? new String(bytes, 0, read, "UTF-8") : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static int count(byte[] bytes) {
        try {
            return Integer.parseInt(new String(bytes, "UTF-8").trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static byte[] read(InputStream input) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try {
            byte[] chunk = new byte[512];
            int read;
            while ((read = input.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
        } catch (Exception e) {
            return new byte[0];
        }
        return buffer.toByteArray();
    }

    private static boolean write(File file, InputStream input) {
        try {
            FileOutputStream output = new FileOutputStream(file);
            byte[] chunk = new byte[16384];
            int read;
            while ((read = input.read(chunk)) > 0) {
                output.write(chunk, 0, read);
            }
            output.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** A whole download kept in memory, for the one file that is the logo pack. */
    private static byte[] downloadBytes(String address, int limit, int timeout) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(timeout);
            connection.setReadTimeout(timeout);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setInstanceFollowRedirects(true);
            if (connection.getResponseCode() != 200) {
                return null;
            }
            InputStream input = connection.getInputStream();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[32768];
            int read;
            int total = 0;
            while ((read = input.read(chunk)) > 0) {
                total += read;
                if (total > limit) {
                    input.close();
                    return null;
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

    /**
     * The directory's own icon for a site is the floor: it is that site's mark even when it
     * is only 16 pixels, so it beats a letter. A page is only read to try for something
     * sharper, and a page that offers GitHub's octocat instead of its own mark is ignored,
     * which is what a repository page does.
     */
    private static Bitmap fetch(Context context, String key, String siteUrl, String iconUrl,
                                boolean retry) {
        File none = noneFile(context, key);
        if (!retry && fresh(none)) {
            return null;
        }
        File cached = cacheFile(context, key);
        if (cached != null && cached.exists() && cached.length() > 0) {
            Bitmap stored = decode(read(cached));
            if (stored != null && side(stored) >= FLOOR) {
                return stored;
            }
        }

        boolean[] answered = new boolean[1];
        Bitmap best = null;
        if (iconUrl != null && iconUrl.length() > 0) {
            best = decode(got(iconUrl, MAX_BYTES, answered));
        }
        String origin = origin(siteUrl);
        if (origin != null && (best == null || side(best) < ENOUGH)) {
            // What the page itself names, its manifest icons included, is the best copy it
            // has and usually the only one: one page read replaces a handful of guesses.
            boolean repo = genericHost(hostOf(origin));
            String[] declared = repo ? new String[0] : declaredIcons(origin, answered);
            for (int i = 0; i < declared.length && (best == null || side(best) < ENOUGH); i++) {
                best = better(best, decode(got(declared[i], MAX_BYTES, answered)));
            }
            if (answered[0] && !repo) {
                // Guesses are only worth the requests when the site answers at all.
                for (int i = 0; i < TOUCH.length && (best == null || side(best) < ENOUGH); i++) {
                    best = better(best, decode(got(origin + TOUCH[i], MAX_BYTES, answered)));
                }
                if (best == null || side(best) < ENOUGH) {
                    // Some sites serve a real PNG under the favicon name; an .ico decodes
                    // to nothing here, which is why it comes last.
                    best = better(best,
                            decode(got(origin + "/favicon.ico", MAX_BYTES, answered)));
                }
            }
            if ((best == null || side(best) < ENOUGH) && !repo) {
                // A site that keeps its own icon to itself is asked from a service that
                // answers with a real picture, or with nothing at all for a known-less host.
                String host = hostOf(origin);
                if (host != null) {
                    best = better(best,
                            decode(got(FAVICON_SERVICE + host, MAX_BYTES, answered)));
                }
            }
        }
        if (best == null || side(best) < FLOOR) {
            // Nothing worth drawing: the letter badge stands in. The miss is only kept when
            // the site actually answered, so a lost connection never locks a letter in.
            if (none != null && answered[0]) {
                save(none, null);
            }
            return null;
        }
        if (cached != null) {
            save(cached, best);
        }
        if (none != null && none.exists()) {
            none.delete();
        }
        return best;
    }

    private static boolean fresh(File miss) {
        return miss != null && miss.exists()
                && System.currentTimeMillis() - miss.lastModified() < MISS_DAYS;
    }

    private static String hostOf(String origin) {
        try {
            return new URL(origin).getHost();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * True for a repository site: it answers with GitHub's own octocat, never the app's
     * logo, so nothing it declares is worth a request.
     */
    private static boolean genericHost(String host) {
        if (host == null) {
            return false;
        }
        String lower = host.toLowerCase(Locale.US);
        return lower.equals("github.com") || lower.endsWith(".github.com")
                || lower.endsWith(".githubusercontent.com");
    }

    /** A download that also records whether the site answered at all. */
    private static byte[] got(String url, int limit, boolean[] answered) {
        return download(url, limit, answered);
    }

    /** Reads the icon links of the home page, then the icons its manifest lists. */
    private static String[] declaredIcons(String origin, boolean[] answered) {
        byte[] page = got(origin + "/", MAX_PAGE, answered);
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
        List<String> manifests = new ArrayList<String>();
        Matcher link = LINK.matcher(markup);
        while (link.find()) {
            String tag = link.group();
            Matcher rel = REL.matcher(tag);
            if (!rel.find()) {
                continue;
            }
            String relation = rel.group(1).toLowerCase(Locale.US);
            Matcher href = HREF.matcher(tag);
            if (!href.find()) {
                continue;
            }
            String address = href.group(1).trim();
            if (address.length() == 0 || address.startsWith("data:")) {
                continue;
            }
            if (relation.indexOf("manifest") >= 0) {
                String manifest = resolve(origin + "/", address);
                if (manifest != null) {
                    manifests.add(manifest);
                }
                continue;
            }
            if (relation.indexOf("icon") < 0) {
                continue;
            }
            String absolute = resolve(origin + "/", address);
            if (absolute == null || absolute.toLowerCase(Locale.US).indexOf(".svg") >= 0) {
                continue;
            }
            int score = relation.indexOf("apple-touch") >= 0 ? 1 : 0;
            Matcher sizes = SIZES.matcher(tag);
            if (sizes.find()) {
                score += pixels(sizes.group(1));
            }
            urls.add(absolute);
            scores.add(Integer.valueOf(score));
        }
        for (int i = 0; i < manifests.size() && i < 2; i++) {
            manifestIcons(manifests.get(i), urls, scores, answered);
        }
        int take = Math.min(5, urls.size());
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

    /** A web app manifest lists its icons with their sizes; the largest one wins. */
    private static void manifestIcons(String manifest, List<String> urls, List<Integer> scores,
                                      boolean[] answered) {
        byte[] body = download(manifest, MAX_PAGE, answered);
        if (body == null || body.length == 0) {
            return;
        }
        try {
            org.json.JSONObject root = new org.json.JSONObject(new String(body, "UTF-8"));
            org.json.JSONArray icons = root.optJSONArray("icons");
            if (icons == null) {
                return;
            }
            for (int i = 0; i < icons.length(); i++) {
                org.json.JSONObject icon = icons.optJSONObject(i);
                if (icon == null) {
                    continue;
                }
                String address = icon.optString("src", "").trim();
                if (address.length() == 0 || address.startsWith("data:")) {
                    continue;
                }
                String type = icon.optString("type", "").toLowerCase(Locale.US);
                if (type.indexOf("svg") >= 0
                        || address.toLowerCase(Locale.US).indexOf(".svg") >= 0) {
                    continue;
                }
                String absolute = resolve(manifest, address);
                if (absolute == null) {
                    continue;
                }
                urls.add(absolute);
                scores.add(Integer.valueOf(pixels(icon.optString("sizes", ""))));
            }
        } catch (Exception e) {
            // A manifest that is not JSON just leaves the page links to do the work.
        }
    }

    private static int pixels(String sizes) {
        if (sizes == null) {
            return 0;
        }
        Matcher matcher = PIXELS.matcher(sizes);
        if (!matcher.find()) {
            return 0;
        }
        try {
            return Integer.parseInt(matcher.group(1));
        } catch (Exception e) {
            return 0;
        }
    }

    private static String resolve(String base, String address) {
        try {
            if (address.startsWith("http://") || address.startsWith("https://")) {
                return address;
            }
            if (address.startsWith("//")) {
                return base.substring(0, base.indexOf("://") + 1) + address;
            }
            return new URL(new URL(base), address).toString();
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

    /** A response kept in memory: its validators let a repeat request skip the body. */
    private static final class Reply {
        byte[] body;
        String etag = "";
        String modified = "";
        boolean answered;
    }

    private static final int REPLY_MAX = 96;
    private static final long REPLY_BYTES = 4L * 1024L * 1024L;
    private static final LinkedHashMap<String, Reply> REPLIES =
            new LinkedHashMap<String, Reply>(32, 0.75f, true);
    private static long replyBytes = 0;
    private static final ConcurrentHashMap<String, FutureTask<Reply>> IN_FLIGHT =
            new ConcurrentHashMap<String, FutureTask<Reply>>();

    private static void remember(String slot, Reply reply) {
        synchronized (REPLIES) {
            Reply old = REPLIES.remove(slot);
            if (old != null && old.body != null) {
                replyBytes -= old.body.length;
            }
            REPLIES.put(slot, reply);
            if (reply.body != null) {
                replyBytes += reply.body.length;
            }
            Iterator<Map.Entry<String, Reply>> it = REPLIES.entrySet().iterator();
            while (it.hasNext() && (REPLIES.size() > REPLY_MAX || replyBytes > REPLY_BYTES)) {
                Map.Entry<String, Reply> eldest = it.next();
                if (eldest.getValue().body != null) {
                    replyBytes -= eldest.getValue().body.length;
                }
                it.remove();
            }
        }
    }

    /**
     * One request per URL at a time: four cards asking for the same host share one fetch.
     * A repeat request carries the stored ETag and Last-Modified, and a 304 answer reuses
     * the stored bytes instead of downloading them again.
     */
    private static byte[] download(final String url, final int limit, final boolean[] answered) {
        if (url == null || url.length() == 0) {
            return null;
        }
        final String slot = url + "|" + limit;
        FutureTask<Reply> mine = new FutureTask<Reply>(new Callable<Reply>() {
            @Override
            public Reply call() {
                return request(slot, url, limit);
            }
        });
        FutureTask<Reply> running = IN_FLIGHT.putIfAbsent(slot, mine);
        Reply reply;
        if (running == null) {
            running = mine;
            try {
                mine.run();
            } finally {
                IN_FLIGHT.remove(slot, mine);
            }
            try {
                reply = mine.get();
            } catch (Exception e) {
                reply = null;
            }
        } else {
            try {
                reply = running.get(TIMEOUT + 15000L, TimeUnit.MILLISECONDS);
            } catch (Exception e) {
                reply = null;
            }
        }
        if (reply == null) {
            return null;
        }
        if (reply.answered) {
            answered[0] = true;
        }
        return reply.body;
    }

    private static Reply request(String slot, String url, int limit) {
        Reply held;
        synchronized (REPLIES) {
            held = REPLIES.get(slot);
        }
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(TIMEOUT);
            connection.setReadTimeout(TIMEOUT);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setInstanceFollowRedirects(true);
            if (held != null && held.body != null && held.body.length > 0) {
                if (held.etag.length() > 0) {
                    connection.setRequestProperty("If-None-Match", held.etag);
                }
                if (held.modified.length() > 0) {
                    connection.setRequestProperty("If-Modified-Since", held.modified);
                }
            }
            int status = connection.getResponseCode();
            if (status == 304 && held != null) {
                Reply same = new Reply();
                same.body = held.body;
                same.etag = held.etag;
                same.modified = held.modified;
                same.answered = true;
                return same;
            }
            Reply reply = new Reply();
            // A 403 or a 404 is still an answer: the host is there, it just has no icon
            // for us, which is what decides whether this site keeps its letter badge.
            reply.answered = true;
            if (status != 200) {
                return reply;
            }
            InputStream input = connection.getInputStream();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            int total = 0;
            while ((read = input.read(chunk)) > 0) {
                total += read;
                // A page is read for its head only; an image that long is not an icon.
                if (total > limit) {
                    break;
                }
                buffer.write(chunk, 0, read);
            }
            input.close();
            reply.body = buffer.toByteArray();
            String etag = connection.getHeaderField("ETag");
            String modified = connection.getHeaderField("Last-Modified");
            if (etag != null) {
                reply.etag = etag.trim();
            }
            if (modified != null) {
                reply.modified = modified.trim();
            }
            if (reply.etag.length() > 0 || reply.modified.length() > 0) {
                remember(slot, reply);
            }
            return reply;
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
        return decodeAt(bytes, SHARP);
    }

    private static Bitmap decodeAt(byte[] bytes, int sharp) {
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
        while (largest / (sample * 2) >= sharp) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (bitmap == null) {
            return null;
        }
        if (Math.max(bitmap.getWidth(), bitmap.getHeight()) > sharp) {
            float scale = sharp / (float) Math.max(bitmap.getWidth(), bitmap.getHeight());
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

    /** An empty file is the mark that this site has no icon worth drawing. */
    private static void save(File file, Bitmap bitmap) {
        try {
            FileOutputStream output = new FileOutputStream(file);
            if (bitmap != null) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes);
                output.write(bytes.toByteArray());
            }
            output.close();
        } catch (Exception e) {
            // A cache that cannot be written just means the icon is fetched again.
        }
    }

    private static File cacheDir(Context context) {
        try {
            File dir = new File(context.getCacheDir(), "icons");
            if (!dir.exists() && !dir.mkdirs()) {
                return null;
            }
            return dir;
        } catch (Exception e) {
            return null;
        }
    }

    private static File photoFile(Context context, String key) {
        try {
            File dir = new File(context.getCacheDir(), "photos");
            if (!dir.exists() && !dir.mkdirs()) {
                return null;
            }
            return new File(dir, Integer.toHexString(key.hashCode()) + ".img");
        } catch (Exception e) {
            return null;
        }
    }

    private static File cacheFile(Context context, String key) {
        File dir = cacheDir(context);
        return dir == null ? null : new File(dir, Integer.toHexString(key.hashCode()) + ".img");
    }

    private static File noneFile(Context context, String key) {
        File dir = cacheDir(context);
        return dir == null ? null : new File(dir, Integer.toHexString(key.hashCode()) + ".none");
    }
}