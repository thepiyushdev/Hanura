package com.hanura.live.ui.common;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.core.content.ContextCompat;

import com.hanura.live.R;

/** Builds "icon tile + title + helper line" rows inside a vertical LinearLayout card. */
public final class UiRows {

    private UiRows() { }

    /** Adds a 1dp hairline before the next row if the card already has content. */
    public static void addDividerIfNeeded(LinearLayout parent) {
        if (parent.getChildCount() == 0) return;
        Context ctx = parent.getContext();
        View divider = new View(ctx);
        divider.setBackgroundColor(ContextCompat.getColor(ctx, R.color.hairline));
        int h = Math.max(1, Math.round(ctx.getResources().getDisplayMetrics().density));
        parent.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));
    }

    /**
     * @param tintRes icon tint color resource, or 0 to keep the icon's own colors (e.g. the coin)
     * @param tileBg  one of bg_icon_tile, bg_icon_tile_lime, bg_icon_tile_gold
     */
    public static View addRow(LinearLayout parent, @DrawableRes int icon, @ColorRes int tintRes,
                              @DrawableRes int tileBg, CharSequence title, CharSequence sub) {
        Context ctx = parent.getContext();
        addDividerIfNeeded(parent);

        View row = LayoutInflater.from(ctx).inflate(R.layout.item_row, parent, false);
        row.findViewById(R.id.row_tile).setBackgroundResource(tileBg);

        ImageView iv = row.findViewById(R.id.row_icon);
        iv.setImageResource(icon);
        iv.setImageTintList(tintRes == 0
                ? null
                : ColorStateList.valueOf(ContextCompat.getColor(ctx, tintRes)));

        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        ((TextView) row.findViewById(R.id.row_sub)).setText(sub);

        parent.addView(row);
        return row;
    }
}
