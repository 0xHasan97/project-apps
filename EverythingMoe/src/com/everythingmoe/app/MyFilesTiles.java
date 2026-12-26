package com.everythingmoe.app;

import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * List rows and grid tiles for My Files. Each builder makes one view from a Row and
 * binds tap and long press to the host activity.
 */
final class MyFilesTiles {

    private final MyFilesActivity host;

    MyFilesTiles(MyFilesActivity host) {
        this.host = host;
    }

    /** The views of one recycled list row. */
    static final class RowHolder {
        FrameLayout iconBox;
        TextView name;
        TextView sub;
        FrameLayout check;
        ImageView chevron;
    }

    View listRow(final MyFilesActivity.Row r) {
        return listRow(r, null);
    }

    View listRow(final MyFilesActivity.Row r, View convertView) {
        if (r.type == MyFilesActivity.ROW_HEADER) {
            TextView head = convertView instanceof TextView ? (TextView) convertView
                    : host.serif(r.name, 15.5f, Ui.TEXT, true);
            head.setText(r.name);
            head.setPadding(Ui.dp(host, 4), Ui.dp(host, 14), Ui.dp(host, 4), Ui.dp(host, 4));
            head.setLayoutParams(new AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return head;
        }
        final int iconSize = r.type == MyFilesActivity.ROW_APP ? 44 : 46;
        final boolean folderLike = r.type == MyFilesActivity.ROW_FOLDER || r.type == MyFilesActivity.ROW_VALBUM
                || (r.type == MyFilesActivity.ROW_ARCH && r.folder);
        final boolean boldName = r.type == MyFilesActivity.ROW_FOLDER || r.type == MyFilesActivity.ROW_VALBUM
                || (r.type == MyFilesActivity.ROW_ARCH && r.folder);
        final boolean canPick = host.pickerStage == MyFilesActivity.PICK_NONE
                || host.pickerStage == MyFilesActivity.PICK_FILES;
        final String shape = r.type + "/" + iconSize + "/" + folderLike + "/" + canPick;
        LinearLayout wrap;
        RowHolder holder;
        if (convertView instanceof LinearLayout && shape.equals(convertView.getTag())
                && ((LinearLayout) convertView).getChildCount() > 0) {
            wrap = (LinearLayout) convertView;
            LinearLayout oldRow = (LinearLayout) wrap.getChildAt(0);
            holder = (RowHolder) oldRow.getTag();
        } else {
            wrap = new LinearLayout(host);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setLayoutParams(new AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout rowView = new LinearLayout(host);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setGravity(Gravity.CENTER_VERTICAL);
            rowView.setPadding(Ui.dp(host, 2), Ui.dp(host, 9), Ui.dp(host, 2), Ui.dp(host, 9));
            holder = new RowHolder();
            holder.iconBox = new FrameLayout(host);
            rowView.addView(holder.iconBox, new LinearLayout.LayoutParams(
                    Ui.dp(host, 48), Ui.dp(host, 48)));
            LinearLayout texts = new LinearLayout(host);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(host, 12), 0, Ui.dp(host, 6), 0);
            holder.name = host.serif(r.name, boldName ? 16.5f : 15.5f, Ui.TEXT, boldName);
            holder.name.setMaxLines(2);
            holder.name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(holder.name);
            holder.sub = Ui.label(host, R.string.lbl_sym_blank, 12f, Ui.TEXT_DIM, false);
            holder.sub.setSingleLine(true);
            holder.sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            holder.sub.setPadding(0, Ui.dp(host, 2), 0, 0);
            texts.addView(holder.sub);
            rowView.addView(texts, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (canPick) {
                holder.check = host.makeCheckBox(null, false);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        Ui.dp(host, 22), Ui.dp(host, 22));
                clp.rightMargin = Ui.dp(host, 6);
                rowView.addView(holder.check, clp);
            }
            if (folderLike) {
                holder.chevron = MyFilesArt.mark(host, MyFilesArt.CHEVRON, Ui.TEXT_DIM, 18f);
                LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(
                        Ui.dp(host, 18), Ui.dp(host, 18));
                chlp.rightMargin = Ui.dp(host, 6);
                rowView.addView(holder.chevron, chlp);
            }
            rowView.setTag(holder);
            wrap.setTag(shape);
            wrap.addView(rowView);
            wrap.addView(host.rowDivider(Ui.dp(host, 64)));
        }
        LinearLayout rowView = (LinearLayout) wrap.getChildAt(0);
        // The icon view is built again on each bind; its thumbnail loader checks the tag,
        // so a picture that arrives late cannot land on another row.
        holder.iconBox.removeAllViews();
        holder.iconBox.addView(host.rowIcon(r, iconSize), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        holder.name.setText(r.name);
        holder.name.setTypeface(Typeface.create(Typeface.SERIF,
                boldName ? Typeface.BOLD : Typeface.NORMAL));
        holder.name.setTextSize(boldName ? 16.5f : 15.5f);
        holder.sub.setText(host.subFor(r));
        if (holder.check != null) {
            host.checkBoxes.put(r.key, holder.check);
            holder.check.setVisibility(host.selecting ? View.VISIBLE : View.GONE);
            host.paintCheckBox(holder.check, host.selecting && host.selected.contains(r.key));
        }
        if (holder.chevron != null) {
            holder.chevron.setVisibility(host.selecting && canPick ? View.GONE : View.VISIBLE);
            if (!host.listMode) {
                host.rowChevrons.add(holder.chevron);
            }
        }
        rowView.setClickable(true);
        rowView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onRowClick(r);
            }
        });
        rowView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                host.onRowLong(r);
                return true;
            }
        });
        return wrap;
    }

    View gridTile(final MyFilesActivity.Row r, final int cell) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        FrameLayout visual = new FrameLayout(host);
        visual.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 14f));
        visual.setClipToOutline(true);
        if (r.type == MyFilesActivity.ROW_PHOTO && r.photo != null) {
            ImageView img = new ImageView(host);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            visual.addView(img, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            host.loadPhoto(img, r.photo, cell);
        } else {
            View icon = host.rowIcon(r, r.type == MyFilesActivity.ROW_FOLDER ? 52 : 46);
            visual.addView(icon, new FrameLayout.LayoutParams(
                    Ui.dp(host, 52), Ui.dp(host, 52), Gravity.CENTER));
        }
        View cb = host.makeCheckBox(r.key, host.selected.contains(r.key));
        cb.setVisibility(host.selecting ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Ui.dp(host, 22), Ui.dp(host, 22), Gravity.TOP | Gravity.END);
        clp.topMargin = Ui.dp(host, 6);
        clp.rightMargin = Ui.dp(host, 6);
        visual.addView(cb, clp);
        box.addView(visual, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, cell));
        TextView name = host.serif(r.name, 12.5f, Ui.TEXT, false);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0, Ui.dp(host, 6), 0, 0);
        box.addView(name);
        TextView sub = Ui.label(host, host.subFor(r), 10f, Ui.TEXT_DIM, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setPadding(0, Ui.dp(host, 1), 0, 0);
        box.addView(sub);
        box.setClickable(true);
        box.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onRowClick(r);
            }
        });
        box.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                host.onRowLong(r);
                return true;
            }
        });
        return box;
    }

    View photoTile(final MyFilesActivity.Row r, final int cell) {
        FrameLayout frame = new FrameLayout(host);
        frame.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        frame.setClipToOutline(true);
        ImageView img = new ImageView(host);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(img, new FrameLayout.LayoutParams(cell, cell));
        frame.setMinimumHeight(cell);
        host.loadPhoto(img, r.photo, cell);
        int tag = host.tagIndex(r.key);
        if (tag >= 0) {
            View dot = new View(host);
            dot.setBackground(Ui.solid(host, MyFilesActivity.TAG_COLORS[tag], 5f));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    Ui.dp(host, 10), Ui.dp(host, 10), Gravity.TOP | Gravity.START);
            dlp.leftMargin = Ui.dp(host, 6);
            dlp.topMargin = Ui.dp(host, 6);
            frame.addView(dot, dlp);
        }
        View cb = host.makeCheckBox(r.key, host.selected.contains(r.key));
        cb.setVisibility(host.selecting ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Ui.dp(host, 22), Ui.dp(host, 22), Gravity.BOTTOM | Gravity.END);
        clp.rightMargin = Ui.dp(host, 6);
        clp.bottomMargin = Ui.dp(host, 6);
        frame.addView(cb, clp);
        frame.setClickable(true);
        frame.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onRowClick(r);
            }
        });
        frame.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                host.onRowLong(r);
                return true;
            }
        });
        frame.setLayoutParams(new LinearLayout.LayoutParams(cell, cell));
        return frame;
    }

    void extTag(FrameLayout frame, String name) {
        String ext = MediaFile.extension(name == null ? "" : name).toUpperCase(Locale.US);
        if (ext.length() > 4) {
            ext = ext.substring(0, 4);
        }
        if (ext.length() == 0) {
            return;
        }
        TextView tag = new TextView(host);
        tag.setText(ext);
        tag.setTextColor(Color.WHITE);
        tag.setTextSize(9f);
        tag.setTypeface(Typeface.DEFAULT_BOLD);
        tag.setSingleLine(true);
        tag.setBackground(Ui.solid(host, MyFilesArt.BLUE, 4f));
        tag.setPadding(Ui.dp(host, 5), Ui.dp(host, 1), Ui.dp(host, 5), Ui.dp(host, 2));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        lp.topMargin = Ui.dp(host, 6);
        lp.rightMargin = Ui.dp(host, 6);
        frame.addView(tag, lp);
    }

    View photoWaveTile(final MyFilesActivity.Row r, final int colWidth, final int[] outHeight) {
        float ratio = 1f;
        if (r.photo != null && r.photo.width > 0 && r.photo.height > 0) {
            ratio = (float) r.photo.height / r.photo.width;
        }
        ratio = Math.max(0.75f, Math.min(1.6f, ratio));
        int height = Math.round(colWidth * ratio);
        outHeight[0] = height;
        FrameLayout frame = new FrameLayout(host);
        frame.setBackground(Ui.rounded(host, Ui.SURFACE_ALT, Ui.STROKE, 12f));
        frame.setClipToOutline(true);
        ImageView img = new ImageView(host);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(img, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        host.loadPhoto(img, r.photo, colWidth);
        extTag(frame, r.name);
        int tag = host.tagIndex(r.key);
        if (tag >= 0) {
            View dot = new View(host);
            dot.setBackground(Ui.solid(host, MyFilesActivity.TAG_COLORS[tag], 5f));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    Ui.dp(host, 10), Ui.dp(host, 10), Gravity.TOP | Gravity.START);
            dlp.leftMargin = Ui.dp(host, 6);
            dlp.topMargin = Ui.dp(host, 6);
            frame.addView(dot, dlp);
        }
        View cb = host.makeCheckBox(r.key, host.selected.contains(r.key));
        cb.setVisibility(host.selecting ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Ui.dp(host, 22), Ui.dp(host, 22), Gravity.BOTTOM | Gravity.END);
        clp.rightMargin = Ui.dp(host, 6);
        clp.bottomMargin = Ui.dp(host, 6);
        frame.addView(cb, clp);
        frame.setClickable(true);
        frame.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onRowClick(r);
            }
        });
        frame.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                host.onRowLong(r);
                return true;
            }
        });
        frame.setLayoutParams(new LinearLayout.LayoutParams(colWidth, height));
        return frame;
    }

    View fileWaveTile(final MyFilesActivity.Row r, final int colWidth, final int[] outHeight) {
        int visual = Math.round(colWidth * 0.72f);
        outHeight[0] = visual + Ui.dp(host, 52);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        FrameLayout top = new FrameLayout(host);
        top.setBackground(Ui.rounded(host, Ui.SURFACE, Ui.STROKE, 14f));
        top.setClipToOutline(true);
        View icon = host.rowIcon(r, r.type == MyFilesActivity.ROW_FOLDER ? 54 : 48);
        top.addView(icon, new FrameLayout.LayoutParams(
                Ui.dp(host, 54), Ui.dp(host, 54), Gravity.CENTER));
        if (MyFilesUtil.isImageName(r.name) || r.type == MyFilesActivity.ROW_PHOTO || r.type == MyFilesActivity.ROW_VALBUM) {
            extTag(top, r.name);
        }
        View cb = host.makeCheckBox(r.key, host.selected.contains(r.key));
        cb.setVisibility(host.selecting ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Ui.dp(host, 22), Ui.dp(host, 22), Gravity.TOP | Gravity.END);
        clp.topMargin = Ui.dp(host, 6);
        clp.rightMargin = Ui.dp(host, 6);
        top.addView(cb, clp);
        box.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, visual));
        TextView name = host.serif(r.name, 12.5f, Ui.TEXT, false);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0, Ui.dp(host, 6), 0, 0);
        box.addView(name);
        TextView sub = Ui.label(host, host.subFor(r), 10f, Ui.TEXT_DIM, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setPadding(0, Ui.dp(host, 1), 0, 0);
        box.addView(sub);
        box.setClickable(true);
        box.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onRowClick(r);
            }
        });
        box.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                host.onRowLong(r);
                return true;
            }
        });
        return box;
    }
}
