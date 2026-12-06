package com.hanura.live.ads;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.startapp.sdk.adsbase.Ad;
import com.startapp.sdk.adsbase.StartAppAd;
import com.startapp.sdk.adsbase.StartAppSDK;
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener;
import com.startapp.sdk.adsbase.adlisteners.AdEventListener;
import com.startapp.sdk.adsbase.adlisteners.VideoListener;

/**
 * Manages Start.io Rewarded Video ads with auto-preload and strict completion check.
 * Rewards fire ONLY when VideoListener.onVideoCompleted() is triggered.
 */
public final class RewardedAdManager {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static Context appContext;
    private static StartAppAd rewardedAd;
    private static volatile boolean initialized = false;
    private static volatile boolean adReady = false;
    private static volatile boolean loading = false;
    private static volatile boolean showing = false;
    private static volatile String lastError = "";

    private RewardedAdManager() { }

    public static void init(Context context) {
        if (initialized || context == null) return;
        appContext = context.getApplicationContext();
        StartAppSDK.init(appContext, AdConfig.STARTIO_APP_ID, false);
        StartAppAd.disableSplash();
        initialized = true;
        preload();
    }

    public static void preload() {
        if (!initialized || appContext == null || loading || adReady) return;
        loading = true;
        final StartAppAd ad = new StartAppAd(appContext);
        ad.loadAd(StartAppAd.AdMode.REWARDED_VIDEO, new AdEventListener() {
            @Override
            public void onReceiveAd(@NonNull Ad received) {
                loading = false;
                adReady = true;
                rewardedAd = ad;
                lastError = "";
            }

            @Override
            public void onFailedToReceiveAd(@Nullable Ad failed) {
                loading = false;
                adReady = false;
                String msg = failed != null && failed.getErrorMessage() != null
                        ? failed.getErrorMessage() : "No ad available right now";
                lastError = "Ad load failed: " + msg;
                MAIN.postDelayed(RewardedAdManager::preload, 10000L);
            }
        });
    }

    public static void show(final Activity activity, final Runnable onRewarded) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (showing) return;

        if (!initialized) {
            init(activity);
            toast(activity, "Ads initializing… try again in 3 seconds.");
            return;
        }

        if (!adReady || rewardedAd == null) {
            preload();
            toast(activity, lastError.isEmpty() ? "Loading rewarded video… tap again in 3 seconds." : lastError);
            return;
        }

        final StartAppAd adToShow = rewardedAd;
        rewardedAd = null;
        adReady = false;
        showing = true;

        final boolean[] completed = {false};

        adToShow.setVideoListener(new VideoListener() {
            @Override
            public void onVideoCompleted() {
                completed[0] = true;
                MAIN.post(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed() && onRewarded != null) {
                        onRewarded.run();
                    }
                });
            }
        });

        boolean started = adToShow.showAd(new AdDisplayListener() {
            @Override
            public void adHidden(Ad ad) {
                showing = false;
                preload();
                if (!completed[0]) {
                    MAIN.post(() -> toast(activity, "Watch the full video to claim your reward."));
                }
            }

            @Override
            public void adDisplayed(Ad ad) { }

            @Override
            public void adClicked(Ad ad) { }

            @Override
            public void adNotDisplayed(Ad ad) {
                showing = false;
                preload();
                MAIN.post(() -> toast(activity, "Could not display ad. Try again shortly."));
            }
        });

        if (!started) {
            showing = false;
            preload();
            toast(activity, "Ad not ready yet. Tap again in 3 seconds.");
        }
    }

    private static void toast(Context ctx, String msg) {
        Toast.makeText(ctx.getApplicationContext(), msg, Toast.LENGTH_LONG).show();
    }
}
