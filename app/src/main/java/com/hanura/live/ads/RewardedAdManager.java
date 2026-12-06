package com.hanura.live.ads;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.unity3d.ads.IUnityAdsInitializationListener;
import com.unity3d.ads.IUnityAdsLoadListener;
import com.unity3d.ads.IUnityAdsShowListener;
import com.unity3d.ads.UnityAds;
import com.unity3d.ads.UnityAdsShowOptions;

/**
 * Manages Unity Rewarded Video ads with auto-preload and strict completion verification.
 * Rewards fire ONLY when UnityAdsShowCompletionState == COMPLETED.
 */
public final class RewardedAdManager {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile boolean initialized = false;
    private static volatile boolean initializing = false;
    private static volatile boolean adReady = false;
    private static volatile boolean loading = false;
    private static volatile boolean showing = false;

    private RewardedAdManager() { }

    public static void init(Context context) {
        if (initialized || initializing) return;
        if (AdConfig.UNITY_GAME_ID == null || AdConfig.UNITY_GAME_ID.trim().isEmpty()) return;

        initializing = true;
        UnityAds.initialize(
                context.getApplicationContext(),
                AdConfig.UNITY_GAME_ID,
                AdConfig.TEST_MODE,
                new IUnityAdsInitializationListener() {
                    @Override
                    public void onInitializationComplete() {
                        initializing = false;
                        initialized = true;
                        preload();
                    }

                    @Override
                    public void onInitializationFailed(UnityAds.UnityAdsInitializationError error, String message) {
                        initializing = false;
                        initialized = false;
                    }
                }
        );
    }

    public static void preload() {
        if (!initialized || loading || adReady) return;
        loading = true;
        UnityAds.load(AdConfig.REWARDED_PLACEMENT_ID, new IUnityAdsLoadListener() {
            @Override
            public void onUnityAdsAdLoaded(String placementId) {
                loading = false;
                adReady = true;
            }

            @Override
            public void onUnityAdsFailedToLoad(String placementId, UnityAds.UnityAdsLoadError error, String message) {
                loading = false;
                adReady = false;
                // Retry once after 10s
                MAIN.postDelayed(RewardedAdManager::preload, 10000L);
            }
        });
    }

    public static void show(final Activity activity, final Runnable onRewarded) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (showing) return;

        if (!initialized) {
            init(activity);
            toast(activity, "Ads are initializing… try again in a few seconds.");
            return;
        }

        if (!adReady) {
            preload();
            toast(activity, "Loading rewarded video… tap again in 3 seconds.");
            return;
        }

        showing = true;
        adReady = false;

        UnityAds.show(activity, AdConfig.REWARDED_PLACEMENT_ID, new UnityAdsShowOptions(), new IUnityAdsShowListener() {
            @Override
            public void onUnityAdsShowFailure(String placementId, UnityAds.UnityAdsShowError error, String message) {
                showing = false;
                preload();
                MAIN.post(() -> toast(activity, "Could not load ad right now. Try again shortly."));
            }

            @Override
            public void onUnityAdsShowStart(String placementId) { }

            @Override
            public void onUnityAdsShowClick(String placementId) { }

            @Override
            public void onUnityAdsShowComplete(String placementId, UnityAds.UnityAdsShowCompletionState state) {
                showing = false;
                preload();
                MAIN.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                        if (onRewarded != null) onRewarded.run();
                    } else {
                        toast(activity, "Watch the full video to claim your reward.");
                    }
                });
            }
        });
    }

    private static void toast(Context ctx, String msg) {
        Toast.makeText(ctx.getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
    }
}
