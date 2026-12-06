package com.hanura.live.ui.arena;

import com.hanura.live.R;
import com.hanura.live.ui.common.PlaceholderFragment;

public class ArenaFragment extends PlaceholderFragment {

    @Override
    protected int iconRes() { return R.drawable.ic_nav_arena; }

    @Override
    protected int titleRes() { return R.string.arena_title; }

    @Override
    protected int subtitleRes() { return R.string.arena_sub; }

    @Override
    protected Row[] rows() {
        return new Row[]{
                new Row(R.drawable.ic_nav_arena, R.color.lime, R.string.arena_r1_title, R.string.arena_r1_sub),
                new Row(R.drawable.ic_ticket, R.color.text_primary, R.string.arena_r2_title, R.string.arena_r2_sub),
                new Row(R.drawable.ic_crosshair, R.color.text_primary, R.string.arena_r3_title, R.string.arena_r3_sub)
        };
    }
}
