package com.hanura.live.ui.earn;

import com.hanura.live.R;
import com.hanura.live.ui.common.PlaceholderFragment;

public class EarnFragment extends PlaceholderFragment {

    @Override
    protected int iconRes() { return R.drawable.ic_nav_earn; }

    @Override
    protected int titleRes() { return R.string.earn_title; }

    @Override
    protected int subtitleRes() { return R.string.earn_sub; }

    @Override
    protected Row[] rows() {
        return new Row[]{
                new Row(R.drawable.ic_nav_earn, R.color.lime, R.string.earn_r1_title, R.string.earn_r1_sub),
                new Row(R.drawable.ic_check, R.color.lime, R.string.earn_r2_title, R.string.earn_r2_sub),
                new Row(R.drawable.ic_share, R.color.text_primary, R.string.earn_r3_title, R.string.earn_r3_sub)
        };
    }
}
