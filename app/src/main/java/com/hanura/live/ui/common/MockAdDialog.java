package com.hanura.live.ui.common;

import android.app.Activity;

import com.hanura.live.ads.RewardedAdManager;

/** Delegates all rewarded ad triggers (2x Boost, Extra Life, Free Ticket) to Unity Ads. */
public final class MockAdDialog {

    private MockAdDialog() { }

    public static void show(Activity activity, Runnable onRewarded) {
        RewardedAdManager.show(activity, onRewarded);
    }
}
