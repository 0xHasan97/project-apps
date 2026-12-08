package com.everythingmoe.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

/**
 * A surface view that hands the player its own buffer to draw into, the way a video
 * player works. Letting the window own the picture instead lets the system swap the
 * buffer at frame rate, and this phone reports that swap to the player as a broken
 * file. The buffer lives as long as the view, so it is never swapped while playing.
 */
final class SurfaceSlab extends SurfaceView implements SurfaceHolder.Callback {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Bitmap slab;
    private Canvas canvas;
    private boolean attached;
    private boolean quiet;

    SurfaceSlab(Context context) {
        super(context);
        getHolder().addCallback(this);
    }

    /** While quiet the view leaves the buffer alone, so picture in picture can draw on it. */
    void setQuiet(boolean quiet) {
        this.quiet = quiet;
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        attached = true;
        handler.removeCallbacks(drawSlab);
        handler.post(drawSlab);
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        handler.removeCallbacks(drawSlab);
        handler.post(drawSlab);
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        attached = false;
        canvas = null;
        handler.removeCallbacks(drawSlab);
    }

    /** Paints the slab onto the surface buffer and keeps hold of that buffer. */
    void drawSlab() {
        if (quiet || !attached || canvas != null) {
            return;
        }
        Surface surface = getHolder().getSurface();
        if (surface == null || !surface.isValid()) {
            return;
        }
        try {
            canvas = getHolder().lockCanvas(null);
        } catch (Throwable e) {
            canvas = null;
            return;
        }
        if (canvas == null) {
            return;
        }
        canvas.drawColor(0xFF000000);
        if (slab != null) {
            canvas.drawBitmap(slab, 0f, 0f, null);
        }
    }

    private final Runnable drawSlab = new Runnable() {
        @Override
        public void run() {
            drawSlab();
        }
    };

    boolean holdsBuffer() {
        return canvas != null;
    }

    /** Gives the buffer back, after which the system may draw in the view again. */
    void releaseBuffer() {
        Canvas held = canvas;
        canvas = null;
        if (held != null) {
            try {
                getHolder().unlockCanvasAndPost(held);
            } catch (Throwable ignored) {
            }
        }
    }
}
