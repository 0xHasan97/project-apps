package com.everythingmoe.app;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Outline;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

final class SiteAdapter extends BaseAdapter {

    /**
     * Rows that are photographs are drawn as picture cards: the image fills the box and
     * the name sits across the lower edge. The accounts section is one of them.
     */
    private static final String PORTRAIT_SECTION = "OnlyFans Accounts";

     /** The grids currently drawn, so a fresh pack can rebind them without a restart. */
 private static final List<WeakReference<SiteAdapter>> LIVE =
 new ArrayList<WeakReference<SiteAdapter>>();

 private final Context context;
 private List<Catalog.Site> items = new ArrayList<Catalog.Site>();
    private boolean showSection = false;
 /** History rows carry the time of the visit under the name instead of the domain. */
 private boolean showTime = false;
 /** Adds the bookmark in the corner a tap toggles, in every section. */
 private boolean pinnable = true;

     SiteAdapter(Context context) {
 this.context = context;
 synchronized (LIVE) {
 LIVE.add(new WeakReference<SiteAdapter>(this));
 }
 }

     /**
 * Rebinds every grid that is open after the icon cache has changed underneath it,
 * so a pack that has just landed is drawn without closing and reopening a screen.
 * Called on the main thread.
 */
 static void refreshAll() {
 List<SiteAdapter> open = new ArrayList<SiteAdapter>();
 synchronized (LIVE) {
 for (int i = LIVE.size() - 1; i >= 0; i--) {
 SiteAdapter adapter = LIVE.get(i).get();
 if (adapter == null) {
 LIVE.remove(i);
 } else if (!open.contains(adapter)) {
 open.add(adapter);
 }
 }
 }
 for (SiteAdapter adapter : open) {
 adapter.notifyDataSetChanged();
 }
 }

 void setItems(List<Catalog.Site> sites) {
        this.items = sites == null ? new ArrayList<Catalog.Site>() : sites;
        notifyDataSetChanged();
    }

    void setShowSection(boolean value) {
        this.showSection = value;
    }

 void setShowTime(boolean value) {
 this.showTime = value;
 }

 void setPinnable(boolean value) {
 this.pinnable = value;
 }


 /**
 * Told after a pin is set, so a collection can drop the row that was just
 * unpinned or put a newly pinned site at the top.
 */
 interface OnPin {
 void onPin(boolean pinned);
 }

 private OnPin onPin;

 void setOnPin(OnPin listener) {
 this.onPin = listener;
 }

 /**
 * A long press asks the screen to lift the card. The position is the row under the
 * finger, so the screen can exchange it with whichever row the finger drops on.
 */
 interface OnSiteLongPress {
 boolean onSiteLongPress(View view, int position);
 }

 private OnSiteLongPress onSiteLongPress;

 void setOnSiteLongPress(OnSiteLongPress listener) {
 this.onSiteLongPress = listener;
 }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Object getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        final Catalog.Site site = items.get(position);
        // Every section is drawn as a name card, except the accounts section and any row
        // the catalog marks as a picture, which keep a photograph instead of a logo.
        if (site.photo || PORTRAIT_SECTION.equals(site.sectionTitle)) {
            return card(site, true, position);
        }
        return card(site, false, position);
    }

    /**
     * The whole box is the card, whatever the section: the picture fills it from the top
     * edge, the name runs across the lower edge and the rim is red only on adult rows.
     */
    private View card(final Catalog.Site site, final boolean portrait, final int position) {
        final int radius = 14;
        // A picture row fills its box even when the catalog leaves the icon empty: the
        // pack still carries the artwork under the same key.
        final boolean picture = site.photo
                || (site.iconUrl != null && site.iconUrl.length() > 0);

        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        // A recycled row starts opaque even if a drag left it faded.
        wrapper.setAlpha(1f);
        wrapper.setPadding(Ui.dp(context, 5), Ui.dp(context, 5), Ui.dp(context, 5), Ui.dp(context, 5));

        FrameLayout frame = new FrameLayout(context);
        frame.setBackground(Ui.rounded(context, site.nsfw ? Ui.RED_SURFACE : Ui.SURFACE,
                Ui.STROKE, radius));
        // The picture and the rim must be cut with one arc. A LayerDrawable does not hand
        // its outline to the frame, so the corner is set here rather than taken from the
        // background.
        final int corner = Ui.corner(context, radius);
        frame.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner);
            }
        });
        frame.setClipToOutline(true);

        // A portrait covers the whole box from the top edge, which is where a head stays a
        // head. A logo card is the site's own mark, with its square taken away, in the
        // middle of the theme's own surface.
        final ImageView hero;
        final ImageView front;
        if (portrait) {
            hero = picture ? new TopCrop(context) : new ImageView(context);
            hero.setScaleType(picture ? ImageView.ScaleType.MATRIX
                    : ImageView.ScaleType.FIT_CENTER);
            if (picture) {
                frame.addView(hero, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                        Gravity.TOP));
            } else {
                frame.addView(hero, new FrameLayout.LayoutParams(
                        Ui.dp(context, 84), Ui.dp(context, 84),
                        Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            }
            front = null;
        } else {
            hero = null;
            front = new ImageView(context);
            front.setScaleType(ImageView.ScaleType.FIT_CENTER);
            // The mark sits inside the card with air around it on every side, never
            // touching the corner of the box or the name below it.
            int air = Ui.dp(context, 20);
            front.setPadding(air, air, air, air);
            frame.addView(front, new FrameLayout.LayoutParams(
                    Ui.dp(context, 112), Ui.dp(context, 112), Gravity.CENTER));
        }

        // The wash is there to keep white text legible over a picture. A card without one
        // is the theme's own surface, so it takes the theme's ink and no wash.
        final boolean ink = !portrait || !picture;
        if (!ink) {
            View wash = new View(context);
            wash.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00000000, 0x55000000, 0xE6000000}));
            frame.addView(wash, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 88), Gravity.BOTTOM));
        }

        LinearLayout lines = new LinearLayout(context);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setPadding(Ui.dp(context, 11), 0, Ui.dp(context, 11), Ui.dp(context, 9));

        TextView name = Ui.label(context, site.name, 17f,
                ink ? Ui.TEXT : 0xFFFFFFFF, false);
        name.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        // The mark can run under the name, so the words carry a halo of the card's own
        // surface: white on a dark card, white on a light one, either way they read as
        // lying on top of the picture rather than being part of it.
        name.setShadowLayer(Ui.dp(context, 4), 0, Ui.dp(context, 1),
                Ui.light ? 0xE6FFFFFF : 0xCC000000);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lines.addView(name);

        String metaText = showSection ? site.sectionTitle : site.domain();
 if (showTime) {
 String when = Marks.when(context, Collections.lastVisit(context, site.url));
 metaText = when.length() == 0 ? metaText : when + " \u00b7 " + site.domain();
 }
 TextView meta = Ui.label(context, metaText, 10f,
                ink ? Ui.TEXT_DIM : 0xCCFFFFFF, false);
        meta.setShadowLayer(Ui.dp(context, 3), 0, Ui.dp(context, 1),
                Ui.light ? 0xE6FFFFFF : 0xCC000000);
        meta.setMaxLines(1);
        meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = Ui.dp(context, 2);
        lines.addView(meta, metaLp);

        frame.addView(lines, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        // A photograph covers the card's own edge, so the theme's rim is drawn last.
        View rim = new View(context);
        rim.setBackground(Ui.rim(context, site.nsfw ? Ui.RED : Ui.STROKE, radius));
        frame.addView(rim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

 if (pinnable) {
 // The bookmark floats over the card's own top right corner, above the picture
 // and the rim, and takes the tap itself so the card underneath never opens.
 frame.addView(bookmark(site), new FrameLayout.LayoutParams(
 Ui.dp(context, 34), Ui.dp(context, 34), Gravity.TOP | Gravity.END));
 }

        wrapper.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 152)));
        wrapper.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(context, BrowserActivity.class);
                intent.putExtra(BrowserActivity.EXTRA_URL, site.url);
                intent.putExtra(BrowserActivity.EXTRA_NAME, site.name);
                context.startActivity(intent);
            }
        });
        wrapper.setLongClickable(true);
        wrapper.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                return onSiteLongPress != null && onSiteLongPress.onSiteLongPress(v, position);
            }
        });
        if (portrait) {
            if (picture) {
                // A portrait card is backed by whichever pack is installed: the logo pack
                // for picture rows, the account pack for the OnlyFans section. Both write
                // the same photo cache, so every one of them is answered before the first
                // frame instead of being fetched again online.
                Icons.bindPhoto(context, hero, site.url, site.iconUrl, site.name, true);
            } else {
                // No picture anywhere, so the box keeps the site's initials.
                hero.setImageBitmap(Icons.letter(context, site.name, Ui.dp(context, 84)));
            }
        } else {
            // A logo card wants the page's largest icon, not the grid's 144 px copy.
            Icons.bindCard(context, front, site.url, site.iconUrl, site.name);
        }
        return wrapper;

 }
 private View bookmark(final Catalog.Site site) {
 final Bookmark view = new Bookmark(context);
 view.setMark(Collections.isFavourite(context, site.url));
 view.setOnClickListener(new View.OnClickListener() {
 @Override
 public void onClick(View v) {
 boolean now = Collections.toggleFavourite(context, site.url, site.name);
 view.setMark(now);
 android.widget.Toast.makeText(context, now
 ? site.name + " added to Favourite"
 : site.name + " removed from Favourite",
 android.widget.Toast.LENGTH_SHORT).show();
 if (onPin != null) {
 onPin.onPin(now);
 } else {
 notifyDataSetChanged();
 }
 }
 });
 return view;
 }

 /** The bookmark drawing: a disc, then the mark in the theme's ink. */
 private static final class Bookmark extends View {

 private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
 private boolean filled;

 Bookmark(Context context) {
 super(context);
 ink.setStrokeWidth(Ui.dp(context, 1.6f));
 rim.setStyle(Paint.Style.STROKE);
 rim.setStrokeWidth(Ui.dp(context, 1f));
 rim.setColor(Ui.withAlpha(Ui.TEXT, 0.16f));
 }

 void setMark(boolean pinned) {
 filled = pinned;
 ink.setColor(pinned ? Ui.ACCENT : (Ui.light ? 0xE62A3440 : 0xE6FFFFFF));
 invalidate();
 }

 @Override
 protected void onDraw(Canvas canvas) {
 float w = getWidth();
 float h = getHeight();
 float radius = Math.min(w, h) / 2f - Ui.dp(getContext(), 5f);
 float cx = w - Ui.dp(getContext(), 5f) - radius;
 float cy = Ui.dp(getContext(), 5f) + radius;
 disc.setColor(Ui.light ? 0xE6FFFFFF : 0xB30A0E13);
 canvas.drawCircle(cx, cy, radius, disc);
 canvas.drawCircle(cx, cy, radius, rim);
 float size = radius * 1.0f;
 Marks.bookmark(canvas, cx - size / 2f, cy - size * 0.55f,
 cx + size / 2f, cy + size * 0.55f, ink, filled);
 }
 }
 /**
 * A picture that fills the box from the top edge instead of the middle, so a square
 * portrait keeps the head instead of losing the top of it.
     */
    private static final class TopCrop extends ImageView {

        TopCrop(Context context) {
            super(context);
            setScaleType(ScaleType.MATRIX);
        }

        @Override
        public void setImageDrawable(Drawable drawable) {
            super.setImageDrawable(drawable);
            fit();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            fit();
        }

        private void fit() {
            Drawable drawable = getDrawable();
            if (drawable == null || getWidth() == 0 || getHeight() == 0) {
                return;
            }
            int dw = drawable.getIntrinsicWidth();
            int dh = drawable.getIntrinsicHeight();
            if (dw <= 0 || dh <= 0) {
                return;
            }
            float scale = Math.max(getWidth() / (float) dw, getHeight() / (float) dh);
            Matrix matrix = new Matrix();
            matrix.setScale(scale, scale);
            matrix.postTranslate((getWidth() - dw * scale) / 2f, 0f);
            setImageMatrix(matrix);
        }
    }
}