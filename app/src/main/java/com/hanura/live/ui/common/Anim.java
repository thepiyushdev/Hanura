package com.hanura.live.ui.common;

import android.animation.ObjectAnimator;
import android.view.View;

public final class Anim {

    private Anim() { }

    /** Quick horizontal shake for invalid input. */
    public static void shake(View view) {
        ObjectAnimator a = ObjectAnimator.ofFloat(view, View.TRANSLATION_X,
                0f, -14f, 14f, -10f, 10f, -4f, 4f, 0f);
        a.setDuration(320);
        a.start();
    }
}
