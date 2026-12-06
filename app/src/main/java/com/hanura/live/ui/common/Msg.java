package com.hanura.live.ui.common;

import android.view.View;

import androidx.annotation.StringRes;

import com.google.android.material.snackbar.Snackbar;
import com.hanura.live.R;

/** Short confirmation snackbar, anchored above the bottom nav when present. */
public final class Msg {

    private Msg() { }

    public static void show(View anyView, CharSequence text) {
        Snackbar bar = Snackbar.make(anyView, text, Snackbar.LENGTH_SHORT);
        View nav = anyView.getRootView().findViewById(R.id.bottom_nav);
        if (nav != null) bar.setAnchorView(nav);
        bar.show();
    }

    public static void show(View anyView, @StringRes int textRes) {
        show(anyView, anyView.getContext().getString(textRes));
    }
}
