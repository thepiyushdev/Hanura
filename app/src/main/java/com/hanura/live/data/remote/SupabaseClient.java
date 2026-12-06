package com.hanura.live.data.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import com.hanura.live.data.model.AppConfig;
import com.hanura.live.data.model.User;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight pure-Java Supabase REST + Auth client (zero extra dependencies).
 * Handles Google OAuth deep-link callback, JWT auto-refresh, bind_device anti-fraud,
 * profile sync, and server-side RPC calls.
 */
public final class SupabaseClient {

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(String message);
    }

    public interface SyncCallback {
        void onSynced(User user, AppConfig config);
        void onSessionExpired(String reason);
        void onNetworkError(String message);
    }

    private static final String PREFS = "hanura_auth";
    private static final String K_ACCESS = "access_token";
    private static final String K_REFRESH = "refresh_token";
    private static final String K_UID = "uid";

    private static SupabaseClient instance;

    private final Context appContext;
    private final SharedPreferences prefs;
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static synchronized void init(Context context) {
        if (instance == null) {
            instance = new SupabaseClient(context.getApplicationContext());
        }
    }

    public static synchronized SupabaseClient get() {
        if (instance == null) {
            throw new IllegalStateException("SupabaseClient.init() was not called");
        }
        return instance;
    }

    private SupabaseClient(Context appContext) {
        this.appContext = appContext;
        this.prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------ Session state

    public boolean hasSession() {
        String token = prefs.getString(K_ACCESS, "");
        return token != null && !token.isEmpty();
    }

    public String getAccessToken() {
        return prefs.getString(K_ACCESS, "");
    }

    public String getUserId() {
        return prefs.getString(K_UID, "");
    }

    public synchronized void saveTokens(String accessToken, String refreshToken) {
        prefs.edit()
                .putString(K_ACCESS, accessToken == null ? "" : accessToken)
                .putString(K_REFRESH, refreshToken == null ? "" : refreshToken)
                .apply();
    }

    public synchronized void clearSession() {
        prefs.edit().clear().apply();
    }

    public String getGoogleAuthUrl() {
        try {
            String encodedRedirect = URLEncoder.encode(SupabaseConfig.REDIRECT_URI, "UTF-8");
            return SupabaseConfig.URL + "/auth/v1/authorize?provider=google&redirect_to=" + encodedRedirect;
        } catch (Exception e) {
            return SupabaseConfig.URL + "/auth/v1/authorize?provider=google";
        }
    }

    // ------------------------------------------------------------ OAuth callback + login

    public void completeOAuthCallback(final Uri uri, final Callback<User> callback) {
        Map<String, String> params = new HashMap<>();
        parseParams(uri.getQuery(), params);
        parseParams(uri.getFragment(), params);

        String err = params.get("error_description");
        if (err == null || err.isEmpty()) err = params.get("error");
        if (err != null && !err.isEmpty()) {
            postError(callback, err);
            return;
        }

        final String access = params.get("access_token");
        final String refresh = params.get("refresh_token");
        if (access == null || access.isEmpty()) {
            postError(callback, "Sign-in was cancelled or incomplete. Please try again.");
            return;
        }

        saveTokens(access, refresh);

        executor.execute(() -> {
            try {
                // 1. Fetch authenticated user ID from Supabase Auth
                String userJson = rawRequest("GET", "/auth/v1/user", null, true, false);
                JSONObject authUser = new JSONObject(userJson);
                String uid = authUser.getString("id");
                prefs.edit().putString(K_UID, uid).apply();

                // 2. Bind Android device ID (1 device = 1 account anti-fraud)
                String deviceId = Settings.Secure.getString(
                        appContext.getContentResolver(), Settings.Secure.ANDROID_ID);
                if (deviceId == null || deviceId.trim().length() < 8) {
                    deviceId = "fallback-" + uid.substring(0, 12);
                }
                JSONObject bindBody = new JSONObject();
                bindBody.put("p_device_id", deviceId);
                rpcBlocking("bind_device", bindBody);

                // 3. Fetch profile created by handle_new_user trigger (retry once if trigger just ran)
                User profile = fetchProfileBlocking(uid);
                if (profile == null) {
                    Thread.sleep(600);
                    profile = fetchProfileBlocking(uid);
                }
                if (profile == null) {
                    clearSession();
                    postError(callback, "Profile setup failed. Run Step 6 SQL in Supabase first.");
                    return;
                }

                postSuccess(callback, profile);
            } catch (Exception e) {
                clearSession();
                postError(callback, cleanError(e));
            }
        });
    }

    // ------------------------------------------------------------ Live sync (profile + app_config)

    public void syncProfileAndConfig(final SyncCallback cb) {
        executor.execute(() -> {
            try {
                AppConfig config = fetchAppConfigBlocking();
                if (!hasSession()) {
                    mainHandler.post(() -> cb.onSynced(null, config));
                    return;
                }

                String uid = getUserId();
                if (uid == null || uid.isEmpty()) {
                    JSONObject authUser = new JSONObject(rawRequest("GET", "/auth/v1/user", null, true, true));
                    uid = authUser.getString("id");
                    prefs.edit().putString(K_UID, uid).apply();
                }

                User profile = fetchProfileBlocking(uid);
                if (profile == null) {
                    clearSession();
                    mainHandler.post(() -> cb.onSessionExpired("Session expired. Please sign in again."));
                    return;
                }
                final User finalProfile = profile;
                mainHandler.post(() -> cb.onSynced(finalProfile, config));
            } catch (AuthExpiredException e) {
                clearSession();
                mainHandler.post(() -> cb.onSessionExpired(e.getMessage()));
            } catch (Exception e) {
                mainHandler.post(() -> cb.onNetworkError(cleanError(e)));
            }
        });
    }

    // ------------------------------------------------------------ Public RPC & Select helpers (for Step 7B)

    public void callRpc(final String fnName, final JSONObject body, final Callback<String> cb) {
        executor.execute(() -> {
            try {
                String res = rpcBlocking(fnName, body);
                postSuccess(cb, res);
            } catch (Exception e) {
                postError(cb, cleanError(e));
            }
        });
    }

    public void select(final String tableAndQuery, final Callback<JSONArray> cb) {
        executor.execute(() -> {
            try {
                String raw = rawRequest("GET", "/rest/v1/" + tableAndQuery, null, hasSession(), true);
                postSuccess(cb, new JSONArray(raw));
            } catch (Exception e) {
                postError(cb, cleanError(e));
            }
        });
    }

    // ------------------------------------------------------------ Blocking internals

    public String rpcBlocking(String fnName, JSONObject body) throws IOException {
        String payload = body == null ? "{}" : body.toString();
        return rawRequest("POST", "/rest/v1/rpc/" + fnName, payload, true, true);
    }

    private User fetchProfileBlocking(String uid) throws IOException, JSONException {
        String q = "/rest/v1/profiles?id=eq." + URLEncoder.encode(uid, "UTF-8")
                + "&select=id,name,email,referral_code,coins,streak_count,is_banned,ban_reason";
        String raw = rawRequest("GET", q, null, true, true);
        JSONArray arr = new JSONArray(raw);
        if (arr.length() == 0) return null;

        JSONObject o = arr.getJSONObject(0);
        if (o.optBoolean("is_banned", false)) {
            String reason = o.optString("ban_reason", "Account suspended.");
            throw new AuthExpiredException(reason.isEmpty() ? "Account suspended." : reason);
        }

        int streakCount = o.optInt("streak_count", 0);
        int cycleDay = streakCount <= 0 ? 1 : (((streakCount - 1) % 7) + 1);
        return new User(
                o.getString("id"),
                o.optString("name", "Hanura Fan"),
                o.optString("email", ""),
                o.optString("referral_code", "HANURA"),
                o.optInt("coins", 0),
                cycleDay);
    }

    private AppConfig fetchAppConfigBlocking() {
        try {
            String raw = rawRequest("GET",
                    "/rest/v1/app_config?id=eq.1&select=latest_version_code,force_update,download_url",
                    null, false, false);
            JSONArray arr = new JSONArray(raw);
            if (arr.length() > 0) {
                JSONObject o = arr.getJSONObject(0);
                return new AppConfig(
                        o.optInt("latest_version_code", 1),
                        o.optBoolean("force_update", false),
                        o.optString("download_url", "https://github.com/thepiyushdev/Hanura/releases"));
            }
        } catch (Exception ignored) { }
        return null;
    }

    private String rawRequest(String method, String path, String jsonBody,
                              boolean useUserToken, boolean allowRefresh) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(SupabaseConfig.URL + path);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("apikey", SupabaseConfig.ANON_KEY);
            conn.setRequestProperty("Accept", "application/json");

            String bearer = useUserToken ? getAccessToken() : SupabaseConfig.ANON_KEY;
            if (bearer != null && !bearer.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + bearer);
            }

            if (jsonBody != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bytes = jsonBody.getBytes("UTF-8");
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                }
            }

            int code = conn.getResponseCode();
            if (code == 401 && useUserToken && allowRefresh && refreshSessionBlocking()) {
                conn.disconnect();
                return rawRequest(method, path, jsonBody, true, false);
            }

            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readAll(is);

            if (code == 401 && useUserToken) {
                throw new AuthExpiredException("Session expired. Please sign in again.");
            }
            if (code < 200 || code >= 300) {
                throw new IOException(extractSupabaseError(body, "Server error (" + code + ")"));
            }
            return body;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private synchronized boolean refreshSessionBlocking() {
        String refresh = prefs.getString(K_REFRESH, "");
        if (refresh == null || refresh.isEmpty()) return false;
        HttpURLConnection conn = null;
        try {
            URL url = new URL(SupabaseConfig.URL + "/auth/v1/token?grant_type=refresh_token");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setDoOutput(true);
            conn.setRequestProperty("apikey", SupabaseConfig.ANON_KEY);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");

            JSONObject body = new JSONObject();
            body.put("refresh_token", refresh);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes("UTF-8"));
            }

            if (conn.getResponseCode() == 200) {
                JSONObject res = new JSONObject(readAll(conn.getInputStream()));
                String newAccess = res.optString("access_token", "");
                String newRefresh = res.optString("refresh_token", refresh);
                if (!newAccess.isEmpty()) {
                    saveTokens(newAccess, newRefresh);
                    return true;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return false;
    }

    private static String readAll(InputStream is) throws IOException {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    private static String extractSupabaseError(String raw, String fallback) {
        if (raw == null || raw.trim().isEmpty()) return fallback;
        try {
            JSONObject o = new JSONObject(raw);
            String msg = o.optString("message", "");
            if (msg.isEmpty()) msg = o.optString("error_description", "");
            if (msg.isEmpty()) msg = o.optString("msg", "");
            if (msg.isEmpty()) msg = o.optString("error", "");
            return msg.isEmpty() ? fallback : msg;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static void parseParams(String raw, Map<String, String> out) {
        if (raw == null || raw.isEmpty()) return;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                try {
                    String k = URLDecoder.decode(pair.substring(0, eq), "UTF-8");
                    String v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                    out.put(k, v);
                } catch (Exception ignored) { }
            }
        }
    }

    private static String cleanError(Exception e) {
        String m = e.getMessage();
        return (m == null || m.trim().isEmpty()) ? "Network error. Check your internet connection." : m;
    }

    private <T> void postSuccess(Callback<T> cb, T val) {
        mainHandler.post(() -> cb.onSuccess(val));
    }

    private <T> void postError(Callback<T> cb, String msg) {
        mainHandler.post(() -> cb.onError(msg));
    }

    private static final class AuthExpiredException extends IOException {
        AuthExpiredException(String msg) { super(msg); }
    }
}
