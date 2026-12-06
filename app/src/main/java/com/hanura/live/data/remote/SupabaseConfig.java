package com.hanura.live.data.remote;

/** Public Supabase client config (protected by strict RLS on the server). */
public final class SupabaseConfig {

    public static final String URL = "https://btpswadpvdwagspjbucg.supabase.co";
    public static final String ANON_KEY = "sb_publishable_vBIsQxSohoFEDQWD03AiFQ_oHTxqZVT";
    public static final String REDIRECT_URI = "com.hanura.live://login-callback";

    private SupabaseConfig() { }

    public static boolean isConfigured() {
        return URL.startsWith("https://") && ANON_KEY.length() > 20;
    }
}
