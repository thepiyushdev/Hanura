package com.hanura.live.ui.home;

import com.hanura.live.R;
import com.hanura.live.ui.common.PlaceholderFragment;

public class HomeFragment extends PlaceholderFragment {

    @Override
    protected int iconRes() { return R.drawable.ic_nav_home; }

    @Override
    protected int titleRes() { return R.string.home_title; }

    @Override
    protected int subtitleRes() { return R.string.home_sub; }

    @Override
    protected Row[] rows() {
        return new Row[]{
                new Row(R.drawable.ic_live, R.color.lime, R.string.home_r1_title, R.string.home_r1_sub),
                new Row(R.drawable.ic_flame, R.color.lime, R.string.home_r2_title, R.string.home_r2_sub),
                new Row(R.drawable.ic_timer, R.color.text_primary, R.string.home_r3_title, R.string.home_r3_sub)
        };
    }
}
