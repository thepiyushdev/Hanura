package com.hanura.live.util;

import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

/** Drives a TextView with a count-up / count-down roll. Use with tabular numerals. */
public final class CoinCounter {

    private final TextView view;
    private int shown;
    private ValueAnimator animator;

    public CoinCounter(TextView view) {
        this.view = view;
    }

    public void setImmediate(int coins) {
        cancel();
        shown = coins;
        view.setText(CoinFormat.coins(coins));
    }

    public void animateTo(int coins) {
        if (coins == shown) return;
        cancel();
        animator = ValueAnimator.ofInt(shown, coins);
        animator.setDuration(500);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            shown = (int) a.getAnimatedValue();
            view.setText(CoinFormat.coins(shown));
        });
        animator.start();
    }

    private void cancel() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }
}
