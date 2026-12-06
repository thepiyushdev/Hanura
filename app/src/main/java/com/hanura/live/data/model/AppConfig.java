package com.hanura.live.data.model;

/** Remote app config (mocked now, fetched from Supabase in Phase 2). */
public final class AppConfig {

    public final int latestVersionCode;
    public final boolean forceUpdate;
    public final String downloadUrl;

    public AppConfig(int latestVersionCode, boolean forceUpdate, String downloadUrl) {
        this.latestVersionCode = latestVersionCode;
        this.forceUpdate = forceUpdate;
        this.downloadUrl = downloadUrl;
    }

    public boolean isUpdateAvailable(int installedVersionCode) {
        return latestVersionCode > installedVersionCode;
    }
}
