package com.hanura.live.ui.common;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.hanura.live.R;

/**
 * Demo stand-in for a Unity rewarded ad: a 2-second dialog. onRewarded runs only if the
 * user watches it to the end (tap outside / back skips it with no reward).
 */
public final class MockAdDialog {

    private static final int DURATION_MS = 2000;

    private MockAdDialog() { }

    public static void show(Activity activity, Runnable onRewarded) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_mock_ad, null, false);
        final ProgressBar bar = view.findViewById(R.id.ad_progress);
        final TextView countdown = view.findViewById(R.id.ad_countdown);
        countdown.setText(activity.getString(R.string.ad_countdown, 2));

        final AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(view)
                .setCancelable(true)
                .create();

        final boolean[] skipped = {false};
        final ValueAnimator anim = ValueAnimator.ofInt(0, 100);
        anim.setDuration(DURATION_MS);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            int p = (int) a.getAnimatedValue();
            bar.setProgress(p);
            int secondsLeft = Math.max(0, (int) Math.ceil((100 - p) / 50.0));
            countdown.setText(activity.getString(R.string.ad_countdown, secondsLeft));
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (skipped[0]) return;
                dialog.dismiss();
                onRewarded.run();
            }
        });

        dialog.setOnCancelListener(d -> {
            skipped[0] = true;
            anim.cancel();
        });
        dialog.setOnDismissListener(d -> {
            if (anim.isRunning()) {
                skipped[0] = true;
                anim.cancel();
            }
        });

        dialog.show();
        anim.start();
    }
}
