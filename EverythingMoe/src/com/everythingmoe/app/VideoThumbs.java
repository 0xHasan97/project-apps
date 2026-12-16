package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Real video frames for the media library, decoded off the drawing thread and kept
 * in a small memory cache. A file that cannot be decoded falls back to the drawn
 * reel mark in the row itself.
 */
final class VideoThumbs {

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<String, Bitmap>(12 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };

    interface Loaded {
        void got(Bitmap bitmap);
    }

    private VideoThumbs() {
    }

    static void load(Context context, MediaItem item, int width, int height,
            final Loaded done) {
        if (item == null || width <= 0 || height <= 0) {
            return;
        }
        final String key = item.key() + "|" + item.size + "|" + item.duration
                + "|" + width + "x" + height;
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            done.got(cached);
            return;
        }
        final Context app = context.getApplicationContext();
        final MediaItem source = item;
        prefetch(app, source, key, width, height, done);
    }

    private static void prefetch(final Context context, final MediaItem item,
            final String key, final int width, final int height, final Loaded done) {
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = decode(context, item, width, height);
                if (bitmap == null) {
                    return;
                }
                CACHE.put(key, bitmap);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        done.got(bitmap);
                    }
                });
            }
        });
    }

    private static Bitmap decode(Context context, MediaItem item, int width, int height) {
        if (Build.VERSION.SDK_INT >= 29 && item.uri != null
                && "content".equals(item.uri.getScheme())) {
            try {
                Bitmap thumb = context.getContentResolver().loadThumbnail(
                        item.uri, new Size(width, height), null);
                if (thumb != null) {
                    Bitmap ready = fill(thumb, width, height);
                    if (ready != null) {
                        return ready;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return frameFrom(context, item, width, height);
    }

    private static Bitmap frameFrom(Context context, MediaItem item, int width, int height) {
        Bitmap frame = null;
        if (item.uri != null && "content".equals(item.uri.getScheme())) {
            frame = shot(context, item, item.uri, null);
        }
        if (frame == null && item.path != null && item.path.length() > 0) {
            frame = shot(context, item, null, item.path);
        }
        if (frame == null && item.uri != null && !"content".equals(item.uri.getScheme())) {
            frame = shot(context, item, item.uri, null);
        }
        return fill(frame, width, height);
    }

    private static Bitmap shot(Context context, MediaItem item, Uri uri, String path) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            if (uri != null) {
                retriever.setDataSource(context, uri);
            } else {
                retriever.setDataSource(path);
            }
            long duration = item.duration;
            if (duration <= 0) {
                String text = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (text != null && text.length() > 0) {
                    try {
                        duration = Long.parseLong(text);
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            long pick = duration > 0 ? Math.min(1000L, duration / 4L) : 0L;
            Bitmap frame = null;
            try {
                frame = retriever.getFrameAtTime(pick * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            } catch (Throwable ignored) {
            }
            if (frame == null) {
                try {
                    frame = retriever.getFrameAtTime();
                } catch (Throwable ignored) {
                }
            }
            return frame;
        } catch (Throwable ignored) {
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Throwable ignored) {
            }
        }
    }

    /** Scales a frame to fill the tile and crops the overflow around its middle. */
    private static Bitmap fill(Bitmap source, int width, int height) {
        if (source == null || width <= 0 || height <= 0) {
            return source;
        }
        int sw = source.getWidth();
        int sh = source.getHeight();
        if (sw <= 0 || sh <= 0) {
            return source;
        }
        float scale = Math.max((float) width / sw, (float) height / sh);
        int dw = Math.max(width, Math.round(sw * scale));
        int dh = Math.max(height, Math.round(sh * scale));
        Bitmap scaled = source;
        if (dw != sw || dh != sh) {
            scaled = Bitmap.createScaledBitmap(source, dw, dh, true);
            if (scaled != source) {
                source.recycle();
            }
        }
        int x = Math.max(0, (dw - width) / 2);
        int y = Math.max(0, (dh - height) / 2);
        if (x == 0 && y == 0 && dw == width && dh == height) {
            return scaled;
        }
        Bitmap out = Bitmap.createBitmap(scaled, x, y, width, height);
        if (out != scaled) {
            scaled.recycle();
        }
        return out;
    }
}
