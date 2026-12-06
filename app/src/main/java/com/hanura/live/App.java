package com.hanura.live;

import android.app.Application;

import com.hanura.live.data.mock.MockRepository;

public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        MockRepository.init(this);
    }
}
