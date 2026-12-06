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
import com.yandex.mobile.ads.common.InitializationListener;
import com.yandex.mobile.ads.common.MobileAds;
import com.yandex.mobile.ads.rewarded.RewardedAd;
import com.yandex.mobile.ads.rewarded.RewardedAdEventListener;
import com.yandex.mobile.ads.rewarded.RewardedAdLoadListener;
import com.yandex.mobile.ads.rewarded.RewardedAdLoader;
import com.yandex.mobile.ads.rewarded.Reward;
import com.yandex.mobile.ads.common.AdRequestError;
import com.yandex.mobile.ads.common.ImpressionData;

/**
 * Waterfall Ad Manager: Tries Start.io first; if no fill, falls back to Yandex Rewarded Ad.
 */
public final class RewardedAdManager {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static Context appContext;
    
    // Start.io state
    private static StartAppAd startAppAd;
    private static boolean startAppReady = false;

    // Yandex state
    private static RewardedAd yandexRewardedAd;
    private static RewardedAdLoader yandexLoader;
    private static boolean yandexReady = false;

    private static volatile boolean initialized = false;
    private static volatile boolean loading = false;
    private static volatile boolean showing = false;

    private RewardedAdManager() { }

    public static void init(Context context) {
        if (initialized || context == null) return;
        appContext = context.getApplicationContext();

        // 1. Init Start.io
        StartAppSDK.init(appContext, AdConfig.STARTIO_APP_ID, false);
        StartAppAd.disableSplash();

        // 2. Init Yandex Mobile Ads
        MobileAds.initialize(appContext, () -> { });

        yandexLoader = new RewardedAdLoader(appContext);
        yandexLoader.setAdLoadListener(new RewardedAdLoadListener() {
            @Override
            public void onAdLoaded(@NonNull RewardedAd rewardedAd) {
                yandexRewardedAd = rewardedAd;
                yandexReady = true;
                loading = false;
            }

            @Override
            public void onAdFailedToLoad(@NonNull AdRequestError adRequestError) {
                yandexReady = false;
                loading = false;
                MAIN.postDelayed(RewardedAdManager::preload, 10000L);
            }
        });

        initialized = true;
        preload();
    }

    public static void preload() {
        if (!initialized || appContext == null || loading) return;
        if (startAppReady || yandexReady) return;

        loading = true;

        // Try Start.io Rewarded Video first
        final StartAppAd ad = new StartAppAd(appContext);
        ad.loadAd(StartAppAd.AdMode.REWARDED_VIDEO, new AdEventListener() {
            @Override
            public void onReceiveAd(@NonNull Ad received) {
                loading = false;
                startAppReady = true;
                startAppAd = ad;
            }

            @Override
            public void onFailedToReceiveAd(@Nullable Ad failed) {
                // Fallback to Yandex if Start.io fails
                try {
                    com.yandex.mobile.ads.common.AdRequestConfiguration request = new com.yandex.mobile.ads.common.AdRequestConfiguration.Builder(AdConfig.YANDEX_REWARDED_UNIT_ID).build();
                    if (yandexLoader != null) {
                        yandexLoader.loadAd(request);
                    } else {
                        loading = false;
                    }
                } catch (Exception e) {
                    loading = false;
                }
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

        // Check Start.io Ready
        if (startAppReady && startAppAd != null) {
            final StartAppAd showAd = startAppAd;
            startAppAd = null;
            startAppReady = false;
            showing = true;

            final boolean[] rewarded = {false};
            showAd.setVideoListener(new VideoListener() {
                @Override
                public void onVideoCompleted() {
                    rewarded[0] = true;
                    MAIN.post(() -> {
                        if (!activity.isFinishing() && !activity.isDestroyed() && onRewarded != null) {
                            onRewarded.run();
                        }
                    });
                }
            });

            boolean started = showAd.showAd(new AdDisplayListener() {
                @Override
                public void adHidden(Ad ad) {
                    showing = false;
                    preload();
                    if (!rewarded[0]) {
                        toast(activity, "Watch the full video to claim your reward.");
                    }
                }
                @Override public void adDisplayed(Ad ad) { }
                @Override public void adClicked(Ad ad) { }
                @Override
                public void adNotDisplayed(Ad ad) {
                    showing = false;
                    preload();
                    toast(activity, "Ad not available. Try again shortly.");
                }
            });

            if (!started) {
                showing = false;
                preload();
                toast(activity, "Try again in a few seconds.");
            }
            return;
        }

        // Check Yandex Ready (Fallback)
        if (yandexReady && yandexRewardedAd != null) {
            final RewardedAd yAd = yandexRewardedAd;
            yandexRewardedAd = null;
            yandexReady = false;
            showing = true;

            final boolean[] rewarded = {false};
            yAd.setRewardedAdEventListener(new RewardedAdEventListener() {
                @Override
                public void onAdShown() { }

                @Override
                public void onAdFailedToShow(@NonNull com.yandex.mobile.ads.common.AdError adError) {
                    showing = false;
                    preload();
                }

                @Override
                public void onAdDismissed() {
                    showing = false;
                    preload();
                }

                @Override
                public void onRewarded(@NonNull Reward reward) {
                    rewarded[0] = true;
                    MAIN.post(() -> {
                        if (!activity.isFinishing() && !activity.isDestroyed() && onRewarded != null) {
                            onRewarded.run();
                        }
                    });
                }

                @Override
                public void onAdClicked() { }

                @Override
                public void onImpression(@Nullable ImpressionData impressionData) { }
            });

            yAd.show(activity);
            return;
        }

        preload();
        toast(activity, "Loading ad… try again in 3 seconds.");
    }

    private static void toast(Context ctx, String msg) {
        Toast.makeText(ctx.getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
    }
}
