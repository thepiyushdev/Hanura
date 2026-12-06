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
 * Start.io ad manager with automatic Rewarded Video -> Fullpage fallback
 * so new/unpublished apps always get fill and never block user rewards.
 */
public final class RewardedAdManager {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static Context appContext;
    private static StartAppAd readyAd;
    private static boolean readyIsVideo = false;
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
        loadMode(StartAppAd.AdMode.REWARDED_VIDEO, true);
    }

    private static void loadMode(final StartAppAd.AdMode mode, final boolean isVideo) {
        final StartAppAd ad = new StartAppAd(appContext);
        ad.loadAd(mode, new AdEventListener() {
            @Override
            public void onReceiveAd(@NonNull Ad received) {
                loading = false;
                adReady = true;
                readyAd = ad;
                readyIsVideo = isVideo;
                lastError = "";
            }

            @Override
            public void onFailedToReceiveAd(@Nullable Ad failed) {
                if (isVideo) {
                    // Fallback to Fullpage interstitial when Rewarded Video has no fill
                    loadMode(StartAppAd.AdMode.FULLPAGE, false);
                    return;
                }
                loading = false;
                adReady = false;
                String msg = failed != null && failed.getErrorMessage() != null
                        ? failed.getErrorMessage() : "No ad available right now";
                lastError = "Ad load failed: " + msg;
                MAIN.postDelayed(RewardedAdManager::preload, 8000L);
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

        if (!adReady || readyAd == null) {
            preload();
            toast(activity, lastError.isEmpty() ? "Loading ad… tap again in 3 seconds." : lastError);
            return;
        }

        final StartAppAd adToShow = readyAd;
        final boolean isVideo = readyIsVideo;
        readyAd = null;
        adReady = false;
        showing = true;

        final boolean[] rewarded = {false};

        if (isVideo) {
            adToShow.setVideoListener(new VideoListener() {
                @Override
                public void onVideoCompleted() {
                    if (rewarded[0]) return;
                    rewarded[0] = true;
                    MAIN.post(() -> {
                        if (!activity.isFinishing() && !activity.isDestroyed() && onRewarded != null) {
                            onRewarded.run();
                        }
                    });
                }
            });
        }

        boolean started = adToShow.showAd(new AdDisplayListener() {
            @Override
            public void adHidden(Ad ad) {
                showing = false;
                preload();
                MAIN.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (!isVideo && !rewarded[0]) {
                        rewarded[0] = true;
                        if (onRewarded != null) onRewarded.run();
                    } else if (isVideo && !rewarded[0]) {
                        toast(activity, "Watch the full video to claim your reward.");
                    }
                });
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
