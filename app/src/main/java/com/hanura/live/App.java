package com.hanura.live;

import android.app.Application;

import com.hanura.live.ads.RewardedAdManager;
import com.hanura.live.data.mock.MockRepository;
import com.hanura.live.data.remote.SupabaseClient;

public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        SupabaseClient.init(this);
        MockRepository.init(this);
        RewardedAdManager.init(this);
    }
}
