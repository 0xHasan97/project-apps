package com.everythingmoe.app;

import android.content.Context;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

final class SiteAdapter extends BaseAdapter {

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
        name.setTextColor(site.nsfw ? Ui.RED : Ui.TEXT);
        meta.setTextColor(site.nsfw ? Ui.RED_DIM : Ui.TEXT_DIM);
        card.setBackground(Ui.rounded(context,
                site.nsfw ? Ui.RED_SURFACE : Ui.SURFACE,
                site.nsfw ? Ui.RED_STROKE : Ui.STROKE, 14f));
        Icons.bind(context, icon, site.iconUrl, site.name, site.nsfw);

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
}