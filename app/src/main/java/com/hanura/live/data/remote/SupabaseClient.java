package com.hanura.live.data.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import com.hanura.live.data.model.AppConfig;
import com.hanura.live.data.model.GiveawayInfo;
import com.hanura.live.data.model.OfferProvider;
import com.hanura.live.data.model.Task;
import com.hanura.live.data.model.Transaction;
import com.hanura.live.data.model.User;
import com.hanura.live.data.model.Withdrawal;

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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pure-Java Supabase REST + Auth + RPC client (zero external SDK dependencies).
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

    public interface FullSyncCallback {
        void onSynced(RemoteSnapshot snapshot);
        void onSessionExpired(String reason);
        void onNetworkError(String message);
    }

    /** Complete live snapshot fetched from Supabase in one background pass. */
    public static final class RemoteSnapshot {
        public User user;
        public AppConfig config;
        public int streakCount;
        public String lastCheckInDate;
        public String lastBoostDate;
        public List<Task> tasks;
        public Set<String> completedTaskIds;
        public List<OfferProvider> providers;
        public boolean quizCompletedToday;
        public int quizScoreToday;
        public int quizRewardToday;
        public GiveawayInfo giveawayInfo;
        public List<Withdrawal> withdrawals;
        public List<Transaction> transactions;
    }

    private static final String PREFS = "hanura_auth";
    private static final String K_ACCESS = "access_token";
    private static final String K_REFRESH = "refresh_token";
    private static final String K_UID = "uid";

    private static SupabaseClient instance;

    private final Context appContext;
    private final SharedPreferences prefs;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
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

    // ------------------------------------------------------------ IST & ISO helpers

    /** Returns YYYY-MM-DD in Asia/Kolkata (matches PostgreSQL ist_today()). */
    public static String istDate(int offsetDays) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return sdf.format(new Date(System.currentTimeMillis() + offsetDays * 86400000L));
    }

    /** Parses PostgREST UTC ISO-8601 timestamptz safely on API 24+. */
    public static long parseIsoTimestamp(String iso) {
        if (iso == null || iso.length() < 19) return System.currentTimeMillis();
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = sdf.parse(iso.substring(0, 19));
            return d == null ? System.currentTimeMillis() : d.getTime();
        } catch (Exception e) {
            return System.currentTimeMillis();
        }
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
                String userJson = rawRequest("GET", "/auth/v1/user", null, true, false);
                JSONObject authUser = new JSONObject(userJson);
                String uid = authUser.getString("id");
                prefs.edit().putString(K_UID, uid).apply();

                String deviceId = Settings.Secure.getString(
                        appContext.getContentResolver(), Settings.Secure.ANDROID_ID);
                if (deviceId == null || deviceId.trim().length() < 8) {
                    deviceId = "fallback-" + uid.substring(0, 12);
                }
                JSONObject bindBody = new JSONObject();
                bindBody.put("p_device_id", deviceId);
                rpcBlocking("bind_device", bindBody);

                JSONObject profileObj = fetchProfileObjectBlocking(uid);
                if (profileObj == null) {
                    Thread.sleep(600);
                    profileObj = fetchProfileObjectBlocking(uid);
                }
                if (profileObj == null) {
                    clearSession();
                    postError(callback, "Profile setup failed. Run Step 6 SQL in Supabase first.");
                    return;
                }

                User profile = parseProfileUser(profileObj);
                postSuccess(callback, profile);
            } catch (Exception e) {
                clearSession();
                postError(callback, cleanError(e));
            }
        });
    }

    // ------------------------------------------------------------ Full live sync

    public void syncFullState(final FullSyncCallback cb) {
        executor.execute(() -> {
            try {
                RemoteSnapshot snap = new RemoteSnapshot();
                snap.config = fetchAppConfigBlocking();

                if (!hasSession()) {
                    mainHandler.post(() -> cb.onSynced(snap));
                    return;
                }

                String uid = getUserId();
                if (uid == null || uid.isEmpty()) {
                    JSONObject authUser = new JSONObject(rawRequest("GET", "/auth/v1/user", null, true, true));
                    uid = authUser.getString("id");
                    prefs.edit().putString(K_UID, uid).apply();
                }

                JSONObject profileObj = fetchProfileObjectBlocking(uid);
                if (profileObj == null) {
                    clearSession();
                    mainHandler.post(() -> cb.onSessionExpired("Session expired. Please sign in again."));
                    return;
                }

                snap.user = parseProfileUser(profileObj);
                snap.streakCount = profileObj.optInt("streak_count", 0);
                snap.lastCheckInDate = nullableString(profileObj, "last_checkin_date");
                snap.lastBoostDate = nullableString(profileObj, "last_boost_date");

                String encUid = URLEncoder.encode(uid, "UTF-8");
                String todayIst = istDate(0);

                snap.tasks = fetchTasksBlocking();
                snap.completedTaskIds = fetchTaskClaimsBlocking(encUid);
                snap.providers = fetchProvidersBlocking();
                fetchQuizTodayBlocking(encUid, todayIst, snap);
                snap.giveawayInfo = fetchGiveawayTodayBlocking();
                snap.withdrawals = fetchWithdrawalsBlocking(encUid);
                snap.transactions = fetchTransactionsBlocking(encUid);

                mainHandler.post(() -> cb.onSynced(snap));
            } catch (AuthExpiredException e) {
                clearSession();
                mainHandler.post(() -> cb.onSessionExpired(e.getMessage()));
            } catch (Exception e) {
                mainHandler.post(() -> cb.onNetworkError(cleanError(e)));
            }
        });
    }

    /** Kept for compatibility with Step 7A callers. */
    public void syncProfileAndConfig(final SyncCallback cb) {
        syncFullState(new FullSyncCallback() {
            @Override
            public void onSynced(RemoteSnapshot snapshot) {
                cb.onSynced(snapshot.user, snapshot.config);
            }

            @Override
            public void onSessionExpired(String reason) {
                cb.onSessionExpired(reason);
            }

            @Override
            public void onNetworkError(String message) {
                cb.onNetworkError(message);
            }
        });
    }

    // ------------------------------------------------------------ Public RPC & Select helpers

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

    // ------------------------------------------------------------ Blocking fetch helpers

    public String rpcBlocking(String fnName, JSONObject body) throws IOException {
        String payload = body == null ? "{}" : body.toString();
        return rawRequest("POST", "/rest/v1/rpc/" + fnName, payload, true, true);
    }

    private JSONObject fetchProfileObjectBlocking(String uid) throws IOException, JSONException {
        String q = "/rest/v1/profiles?id=eq." + URLEncoder.encode(uid, "UTF-8")
                + "&select=id,name,email,referral_code,coins,streak_count,last_checkin_date,last_boost_date,is_banned,ban_reason";
        String raw = rawRequest("GET", q, null, true, true);
        JSONArray arr = new JSONArray(raw);
        if (arr.length() == 0) return null;
        JSONObject o = arr.getJSONObject(0);
        if (o.optBoolean("is_banned", false)) {
            String reason = o.optString("ban_reason", "Account suspended.");
            throw new AuthExpiredException(reason.isEmpty() ? "Account suspended." : reason);
        }
        return o;
    }

    private static User parseProfileUser(JSONObject o) throws JSONException {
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

    private List<Task> fetchTasksBlocking() {
        try {
            String raw = rawRequest("GET",
                    "/rest/v1/tasks?is_active=eq.true&order=sort_order.asc&select=id,title,description,reward_coins,url",
                    null, true, true);
            JSONArray arr = new JSONArray(raw);
            List<Task> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new Task(
                        o.getString("id"),
                        o.getString("title"),
                        o.optString("description", ""),
                        o.optInt("reward_coins", 0),
                        o.optString("url", "")));
            }
            return out;
        } catch (Exception ignored) {
            return null;
        }
    }

    private Set<String> fetchTaskClaimsBlocking(String encUid) {
        try {
            String raw = rawRequest("GET",
                    "/rest/v1/task_claims?user_id=eq." + encUid + "&select=task_id",
                    null, true, true);
            JSONArray arr = new JSONArray(raw);
            Set<String> out = new HashSet<>();
            for (int i = 0; i < arr.length(); i++) {
                out.add(arr.getJSONObject(i).getString("task_id"));
            }
            return out;
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<OfferProvider> fetchProvidersBlocking() {
        try {
            String raw = rawRequest("GET",
                    "/rest/v1/offer_providers?is_active=eq.true&order=sort_order.asc&select=id,name,description,reward_range,base_url",
                    null, true, true);
            JSONArray arr = new JSONArray(raw);
            List<OfferProvider> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new OfferProvider(
                        o.getString("id"),
                        o.getString("name"),
                        o.optString("description", ""),
                        o.optString("reward_range", ""),
                        o.optString("base_url", "")));
            }
            return out;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void fetchQuizTodayBlocking(String encUid, String todayIst, RemoteSnapshot snap) {
        try {
            String raw = rawRequest("GET",
                    "/rest/v1/quiz_attempts?user_id=eq." + encUid + "&quiz_date=eq." + todayIst
                            + "&select=correct_count,reward_coins",
                    null, true, true);
            JSONArray arr = new JSONArray(raw);
            if (arr.length() > 0) {
                JSONObject o = arr.getJSONObject(0);
                snap.quizCompletedToday = true;
                snap.quizScoreToday = o.optInt("correct_count", 0);
                snap.quizRewardToday = o.optInt("reward_coins", 0);
            }
        } catch (Exception ignored) { }
    }

    private GiveawayInfo fetchGiveawayTodayBlocking() {
        try {
            String raw = rpcBlocking("get_giveaway_today", new JSONObject());
            JSONObject o = new JSONObject(raw);
            return new GiveawayInfo(
                    o.optInt("total_pool_tickets", 0),
                    o.optInt("user_tickets", 0),
                    o.optBoolean("free_ad_used", false));
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<Withdrawal> fetchWithdrawalsBlocking(String encUid) {
        try {
            String raw = rawRequest("GET",
                    "/rest/v1/withdrawals?user_id=eq." + encUid
                            + "&order=created_at.desc&limit=30&select=id,method,rupees,coins,destination,status,delivered_code,created_at",
                    null, true, true);
            JSONArray arr = new JSONArray(raw);
            List<Withdrawal> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Withdrawal.Method method = "UPI".equalsIgnoreCase(o.optString("method"))
                        ? Withdrawal.Method.UPI : Withdrawal.Method.PLAY_CODE;
                Withdrawal.Status status;
                try {
                    status = Withdrawal.Status.valueOf(o.optString("status", "PENDING"));
                } catch (IllegalArgumentException e) {
                    status = Withdrawal.Status.PENDING;
                }
                out.add(new Withdrawal(
                        o.getString("id"),
                        method,
                        o.optInt("rupees", 0),
                        o.optInt("coins", 0),
                        o.optString("destination", ""),
                        status,
                        nullableString(o, "delivered_code"),
                        parseIsoTimestamp(o.optString("created_at", ""))));
            }
            return out;
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<Transaction> fetchTransactionsBlocking(String encUid) {
        try {
            String raw = rawRequest("GET",
                    "/rest/v1/transactions?user_id=eq." + encUid
                            + "&order=created_at.desc&limit=50&select=id,type,title,amount,created_at",
                    null, true, true);
            JSONArray arr = new JSONArray(raw);
            List<Transaction> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Transaction.Type type;
                try {
                    type = Transaction.Type.valueOf(o.optString("type", "ADJUSTMENT"));
                } catch (IllegalArgumentException e) {
                    type = Transaction.Type.ADJUSTMENT;
                }
                out.add(new Transaction(
                        o.getString("id"),
                        type,
                        o.optString("title", "Coins"),
                        o.optInt("amount", 0),
                        parseIsoTimestamp(o.optString("created_at", ""))));
            }
            return out;
        } catch (Exception ignored) {
            return null;
        }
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

    private static String nullableString(JSONObject o, String key) {
        if (o.isNull(key)) return "";
        String v = o.optString(key, "");
        return "null".equals(v) ? "" : v;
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
