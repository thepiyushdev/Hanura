package com.hanura.live.ads;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.startapp.sdk.adsbase.Ad;
import com.startapp.sdk.adsbase.StartAppAd;
import com.startapp.sdk.adsbase.StartAppSDK;
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener;
import com.startapp.sdk.adsbase.adlisteners.AdEventListener;
import com.startapp.sdk.adsbase.adlisteners.VideoListener;

public final class RewardedAdManager {

    private static final String TAG = "HanuraAds";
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
        StartAppSDK.setTestAdsEnabled(false);
        StartAppAd.disableSplash();
        initialized = true;
        MAIN.postDelayed(RewardedAdManager::preload, 1500L);
    }

    public static boolean isReady() {
        return adReady && readyAd != null;
    }

    public static void preload() {
        if (!initialized || appContext == null || loading || adReady) return;
        loading = true;
        loadStage(0);
    }

    private static void loadStage(final int stage) {
        final StartAppAd.AdMode mode;
        final boolean isVideo;
        if (stage == 0) {
            mode = StartAppAd.AdMode.REWARDED_VIDEO;
            isVideo = true;
        } else if (stage == 1) {
            mode = StartAppAd.AdMode.FULLPAGE;
            isVideo = false;
        } else {
            mode = StartAppAd.AdMode.AUTOMATIC;
            isVideo = false;
        }

        final StartAppAd ad = new StartAppAd(appContext);
        ad.loadAd(mode, new AdEventListener() {
            @Override
            public void onReceiveAd(@NonNull Ad received) {
                Log.d(TAG, "Ad loaded stage " + stage + " (" + mode + ")");
                loading = false;
                adReady = true;
                readyAd = ad;
                readyIsVideo = isVideo;
                lastError = "";
            }

            @Override
            public void onFailedToReceiveAd(@Nullable Ad failed) {
                String err = (failed != null && failed.getErrorMessage() != null)
                        ? failed.getErrorMessage()
                        : "NO_FILL";
                lastError = err;
                Log.w(TAG, "Ad failed stage " + stage + " (" + mode + "): " + err);
                if (stage < 2) {
                    loadStage(stage + 1);
                    return;
                }
                loading = false;
                adReady = false;
                MAIN.postDelayed(RewardedAdManager::preload, 6000L);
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
            String detail = (lastError != null && !lastError.isEmpty())
                    ? " (" + lastError + ")"
                    : "";
            toast(activity, "Loading ad" + detail + "… try again in 3 seconds.");
            return;
        }

        final StartAppAd adToShow = readyAd;
        final boolean isVideo = readyIsVideo;
        readyAd = null;
        adReady = false;
        showing = true;

        final boolean[] rewarded = {false};
        final boolean[] displayed = {false};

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

        boolean shown = adToShow.showAd(new AdDisplayListener() {
            @Override
            public void adHidden(Ad ad) {
                showing = false;
                if (!isVideo && displayed[0] && !rewarded[0]) {
                    rewarded[0] = true;
                    MAIN.post(() -> {
                        if (!activity.isFinishing() && !activity.isDestroyed() && onRewarded != null) {
                            onRewarded.run();
                        }
                    });
                }
                preload();
            }

            @Override
            public void adDisplayed(Ad ad) {
                displayed[0] = true;
            }

            @Override
            public void adClicked(Ad ad) { }

            @Override
            public void adNotDisplayed(Ad ad) {
                showing = false;
                String err = (ad != null && ad.getErrorMessage() != null)
                        ? ad.getErrorMessage()
                        : "Not displayed";
                lastError = err;
                toast(activity, "Ad unavailable (" + err + "). Try again.");
                preload();
            }
        });

        if (!shown) {
            showing = false;
            toast(activity, "Ad failed to open. Retrying…");
            preload();
        }
    }

    private static void toast(final Activity activity, final String msg) {
        MAIN.post(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
