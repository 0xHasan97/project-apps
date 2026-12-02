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
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

final class SiteAdapter extends BaseAdapter {

    /**
     * The accounts section is drawn as name cards: the creator's own picture fills the
     * box and her name sits across the lower edge.
     */
    private static final String PORTRAIT_SECTION = "OnlyFans Accounts";

    /**
     * The anime section is drawn the same way: the site's own logo fills the box and its
     * name sits across the lower edge.
     */
    private static final String LOGO_SECTION = "Anime Streaming";

    private final Context context;
    private List<Catalog.Site> items = new ArrayList<Catalog.Site>();
    private boolean showSection = false;

    SiteAdapter(Context context) {
        this.context = context;
    }

    void setItems(List<Catalog.Site> sites) {
        this.items = sites == null ? new ArrayList<Catalog.Site>() : sites;
        notifyDataSetChanged();
    }

    void setShowSection(boolean value) {
        this.showSection = value;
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
        if (PORTRAIT_SECTION.equals(site.sectionTitle)) {
            return card(site, true);
        }
        if (LOGO_SECTION.equals(site.sectionTitle)) {
            return card(site, false);
        }

        // The prototype card recycles nothing, so a stray recycled wrapper is dropped here.
        if (convertView != null && !(convertView.getTag() instanceof Object[])) {
            convertView = null;
        }

        LinearLayout wrapper;
        LinearLayout card;
        ImageView icon;
        TextView name;
        TextView meta;

        if (convertView == null) {
            wrapper = new LinearLayout(context);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(Ui.dp(context, 5), Ui.dp(context, 5), Ui.dp(context, 5), Ui.dp(context, 5));

            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(Ui.dp(context, 10), Ui.dp(context, 12), Ui.dp(context, 10), Ui.dp(context, 12));
            card.setBackground(Ui.rounded(context, Ui.SURFACE, Ui.STROKE, 14f));

            icon = new ImageView(context);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                    Ui.dp(context, 56), Ui.dp(context, 56));
            icon.setLayoutParams(iconLp);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);

            name = Ui.centered(context, "", 13f, Ui.TEXT);
            name.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nameLp.topMargin = Ui.dp(context, 8);
            name.setLayoutParams(nameLp);

            meta = Ui.centered(context, "", 10f, Ui.TEXT_DIM);
            meta.setMaxLines(1);
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            metaLp.topMargin = Ui.dp(context, 3);
            meta.setLayoutParams(metaLp);

            card.addView(icon);
            card.addView(name);
            card.addView(meta);
            wrapper.addView(card);
            wrapper.setTag(new Object[]{icon, name, meta, card});
        } else {
            wrapper = (LinearLayout) convertView;
            Object[] holder = (Object[]) wrapper.getTag();
            icon = (ImageView) holder[0];
            name = (TextView) holder[1];
            meta = (TextView) holder[2];
            card = (LinearLayout) holder[3];
        }

        name.setText(site.name);
        String secondary = showSection ? site.sectionTitle : site.domain();
        meta.setText(secondary);
        name.setTextColor(Ui.TEXT);
        meta.setTextColor(Ui.TEXT_DIM);
        card.setBackground(Ui.rounded(context,
                site.nsfw ? Ui.RED_SURFACE : Ui.SURFACE,
                site.nsfw ? Ui.RED_STROKE : Ui.STROKE, 14f));
        Icons.bind(context, icon, site.iconUrl, site.url, site.name);

        wrapper.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(context, BrowserActivity.class);
                intent.putExtra(BrowserActivity.EXTRA_URL, site.url);
                intent.putExtra(BrowserActivity.EXTRA_NAME, site.name);
                context.startActivity(intent);
            }
        });
        return wrapper;
    }

    /**
     * The whole box is the card, whatever the section: the picture fills it from the top
     * edge, the name runs across the lower edge and the rim is red only on adult rows.
     */
    private View card(final Catalog.Site site, final boolean portrait) {
        final int radius = 14;
        final boolean picture = site.iconUrl != null && site.iconUrl.length() > 0;

        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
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
            frame.addView(front, new FrameLayout.LayoutParams(
                    Ui.dp(context, 84), Ui.dp(context, 84), Gravity.CENTER));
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
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lines.addView(name);

        TextView meta = Ui.label(context, site.domain(), 10f,
                ink ? Ui.TEXT_DIM : 0xCCFFFFFF, false);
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
        if (portrait) {
            if (picture) {
                Icons.bindPhoto(context, hero, site.iconUrl, site.name);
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
