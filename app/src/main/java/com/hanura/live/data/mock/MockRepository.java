package com.hanura.live.data.mock;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.hanura.live.data.model.AppConfig;
import com.hanura.live.data.model.CheckInState;
import com.hanura.live.data.model.OfferProvider;
import com.hanura.live.data.model.ReferralStats;
import com.hanura.live.data.model.Task;
import com.hanura.live.data.model.Transaction;
import com.hanura.live.data.model.User;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Phase 1 in-memory + SharedPreferences backend. Singleton.
 * Every coin change goes through credit()/debit(): balance updates, a Transaction is recorded,
 * and listeners (top coin pill, wallet) fire instantly.
 * Phase 2 swaps this for a Supabase-backed implementation.
 */
public final class MockRepository {

    public interface Listener {
        default void onBalanceChanged(int coins) { }

        default void onUserChanged(User user) { }

        default void onProgressChanged() { }
    }

    public enum CodeResult { SUCCESS, INVALID, ALREADY_CLAIMED }

    public enum TaskState { NOT_STARTED, STARTED, COMPLETED }

    public enum ClaimResult { OK, NOT_STARTED, TOO_EARLY, ALREADY_DONE }

    // ------------------------------------------------------------ economy constants

    public static final String SECRET_CODE = "DHEERU50";
    public static final int SECRET_CODE_REWARD = 50;
    public static final int REFERRAL_REWARD = 150;
    private static final int[] CHECK_IN_REWARDS = {10, 15, 20, 25, 30, 40, 75};
    private static final long TASK_MIN_MS = 5000L;
    private static final int MAX_TXNS = 200;

    private static final List<Task> TASKS = Collections.unmodifiableList(Arrays.asList(
            new Task("yt_subscribe", "Subscribe to Dheeru Gamer Live",
                    "Subscribe and turn on notifications.", 50,
                    "https://example.com/tasks/youtube"),
            new Task("tg_join", "Join Official Hanura Telegram",
                    "Get stream alerts and live codes first.", 30,
                    "https://example.com/tasks/telegram"),
            new Task("ig_follow", "Follow on Instagram",
                    "Follow the official page.", 25,
                    "https://example.com/tasks/instagram"),
            new Task("yt_highlight", "Watch the latest stream highlight",
                    "Watch the full video once.", 40,
                    "https://example.com/tasks/highlight")));

    private static final List<OfferProvider> PROVIDERS = Collections.unmodifiableList(Arrays.asList(
            new OfferProvider("timewall", "TimeWall", "Micro-tasks & clicks",
                    "5\u2013100 coins", "https://example.com/offers/timewall"),
            new OfferProvider("cpx", "CPX Research", "Quick surveys",
                    "50\u2013800 coins", "https://example.com/offers/cpx-research"),
            new OfferProvider("monlix", "Monlix", "App & game offers",
                    "100\u20132,000 coins", "https://example.com/offers/monlix")));

    // ------------------------------------------------------------ prefs keys

    private static final String PREFS = "hanura_session";
    private static final String K_SIGNED_IN = "signed_in";
    private static final String K_NAME = "name";
    private static final String K_EMAIL = "email";
    private static final String K_COINS = "coins";
    private static final String K_STREAK = "streak";
    private static final String K_LAST_CHECKIN = "last_checkin_day";
    private static final String K_STREAK_COUNT = "streak_count";
    private static final String K_BOOST_DAY = "boost_day";
    private static final String K_TASKS_DONE = "tasks_done";
    private static final String K_TXNS = "txns";

    private static final int START_COINS = 1250;
    private static final int START_STREAK = 3;
    private static final int START_STREAK_COUNT = 2; // so the first visit is "Day 3"

    private static MockRepository instance;

    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private volatile User user;
    private long lastCheckInDay;
    private int streakCount;
    private long boostDay = -1L;
    private final Set<String> tasksDone = new HashSet<>();
    private final Map<String, Long> taskStarted = new HashMap<>();
    private final Set<String> sessionClaimedCodes = new HashSet<>();
    private final List<Transaction> txns = new ArrayList<>();
    private int txnSeq;

    public static synchronized void init(Context context) {
        if (instance == null) {
            instance = new MockRepository(context.getApplicationContext());
        }
    }

    public static synchronized MockRepository get() {
        if (instance == null) {
            throw new IllegalStateException("MockRepository.init() was not called");
        }
        return instance;
    }

    private MockRepository(Context appContext) {
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean(K_SIGNED_IN, false)) {
            user = buildUser(
                    prefs.getString(K_NAME, "Hanura Fan"),
                    prefs.getString(K_EMAIL, "fan@example.com"),
                    prefs.getInt(K_COINS, START_COINS),
                    prefs.getInt(K_STREAK, START_STREAK));
            loadProgress();
            loadTransactions();
            if (txns.isEmpty()) {
                addTxn(Transaction.Type.BONUS, "Opening balance", user.getCoins());
            }
            user.setStreakDay(getCheckInState().cycleDay);
        }
    }

    // ------------------------------------------------------------ session

    public boolean isSignedIn() {
        return user != null;
    }

    /** Mock Google sign-in: creates a demo user and saves the session. */
    public synchronized User signInWithGoogleMock() {
        String name = "Hanura Fan";
        String email = "fan@example.com";
        user = buildUser(name, email, START_COINS, START_STREAK);
        resetState();
        prefs.edit()
                .putBoolean(K_SIGNED_IN, true)
                .putString(K_NAME, name)
                .putString(K_EMAIL, email)
                .putInt(K_COINS, START_COINS)
                .putInt(K_STREAK, START_STREAK)
                .apply();
        persistProgress();
        addTxn(Transaction.Type.BONUS, "Welcome bonus", START_COINS);
        user.setStreakDay(getCheckInState().cycleDay);
        dispatchUser(user);
        return user;
    }

    public synchronized void signOut() {
        user = null;
        resetState();
        prefs.edit().clear().apply();
        dispatchUser(null);
    }

    public User getUser() {
        return user;
    }

    // ------------------------------------------------------------ balance + ledger

    public int getCoins() {
        User u = user;
        return u == null ? 0 : u.getCoins();
    }

    /** Adds coins, records a Transaction, notifies listeners. amount must be positive. */
    public synchronized void credit(Transaction.Type type, String title, int amount) {
        if (user == null || amount <= 0) return;
        long total = (long) user.getCoins() + amount;
        user.setCoins((int) Math.min(total, Integer.MAX_VALUE));
        persistCoins();
        addTxn(type, title, amount);
        dispatchBalance(user.getCoins());
    }

    /** Deducts coins and records a Transaction. Returns false (no change) if balance is too low. */
    public synchronized boolean debit(Transaction.Type type, String title, int amount) {
        if (user == null || amount <= 0 || user.getCoins() < amount) return false;
        user.setCoins(user.getCoins() - amount);
        persistCoins();
        addTxn(type, title, -amount);
        dispatchBalance(user.getCoins());
        return true;
    }

    /** Kept from Step 3 (Wallet test buttons). */
    public void addCoins(int amount) {
        credit(Transaction.Type.ADJUSTMENT, "Test adjustment", amount);
    }

    /** Kept from Step 3 (Wallet test buttons). */
    public boolean deductCoins(int amount) {
        return debit(Transaction.Type.ADJUSTMENT, "Test adjustment", amount);
    }

    /** Newest first. */
    public synchronized List<Transaction> getTransactions() {
        return new ArrayList<>(txns);
    }

    // ------------------------------------------------------------ daily check-in

    public static int rewardForDay(int day) {
        return CHECK_IN_REWARDS[((day - 1) % 7 + 7) % 7];
    }

    public synchronized CheckInState getCheckInState() {
        long today = today();
        boolean claimedToday = lastCheckInDay == today;
        int count = (claimedToday || lastCheckInDay == today - 1) ? streakCount : 0;
        int cycleDay = ((count - (claimedToday ? 1 : 0)) % 7) + 1;
        boolean boosted = claimedToday && boostDay == today;
        return new CheckInState(cycleDay, claimedToday, boosted, rewardForDay(cycleDay));
    }

    /** Claims today's check-in. No-op if already claimed. Returns the new state. */
    public synchronized CheckInState checkIn() {
        CheckInState before = getCheckInState();
        if (before.claimedToday || user == null) return before;
        long today = today();
        int count = (lastCheckInDay == today - 1) ? streakCount : 0;
        streakCount = count + 1;
        lastCheckInDay = today;
        persistProgress();
        user.setStreakDay(before.cycleDay);
        credit(Transaction.Type.CHECK_IN, "Daily check-in (Day " + before.cycleDay + ")", before.todayReward);
        return getCheckInState();
    }

    /** Optional 2x boost (after a rewarded ad): credits today's reward a second time. */
    public synchronized boolean boostCheckIn() {
        CheckInState s = getCheckInState();
        if (user == null || !s.claimedToday || s.boostedToday) return false;
        boostDay = today();
        persistProgress();
        credit(Transaction.Type.BOOST, "2x boost (Day " + s.cycleDay + ")", s.todayReward);
        return true;
    }

    // ------------------------------------------------------------ secret code

    public synchronized boolean hasClaimedSecretCode() {
        return sessionClaimedCodes.contains(SECRET_CODE);
    }

    /** Mock live-stream code. Each valid code can be claimed once per app session. */
    public synchronized CodeResult redeemSecretCode(String input) {
        if (user == null || input == null) return CodeResult.INVALID;
        String code = input.trim().toUpperCase(Locale.US);
        if (!SECRET_CODE.equals(code)) return CodeResult.INVALID;
        if (!sessionClaimedCodes.add(code)) return CodeResult.ALREADY_CLAIMED;
        credit(Transaction.Type.SECRET_CODE, "Live stream secret code", SECRET_CODE_REWARD);
        return CodeResult.SUCCESS;
    }

    // ------------------------------------------------------------ tasks

    public List<Task> getTasks() {
        return TASKS;
    }

    public synchronized TaskState getTaskState(String taskId) {
        if (tasksDone.contains(taskId)) return TaskState.COMPLETED;
        if (taskStarted.containsKey(taskId)) return TaskState.STARTED;
        return TaskState.NOT_STARTED;
    }

    public synchronized void startTask(String taskId) {
        if (!tasksDone.contains(taskId)) {
            taskStarted.put(taskId, System.currentTimeMillis());
        }
    }

    public synchronized ClaimResult claimTask(String taskId) {
        if (tasksDone.contains(taskId)) return ClaimResult.ALREADY_DONE;
        Long startedAt = taskStarted.get(taskId);
        if (startedAt == null) return ClaimResult.NOT_STARTED;
        if (System.currentTimeMillis() - startedAt < TASK_MIN_MS) return ClaimResult.TOO_EARLY;
        for (Task t : TASKS) {
            if (t.getId().equals(taskId)) {
                tasksDone.add(taskId);
                taskStarted.remove(taskId);
                persistProgress();
                credit(Transaction.Type.TASK, "Task: " + t.getTitle(), t.getReward());
                return ClaimResult.OK;
            }
        }
        return ClaimResult.NOT_STARTED;
    }

    // ------------------------------------------------------------ offerwalls + referrals

    public List<OfferProvider> getOfferProviders() {
        return PROVIDERS;
    }

    /** Provider URL with the user id appended: ...?uid=<mockUserId> */
    public String buildOfferUrl(OfferProvider provider) {
        User u = user;
        String uid = u == null ? "guest" : u.getUid();
        return provider.getBaseUrl() + "?uid=" + android.net.Uri.encode(uid);
    }

    /** Mock numbers. Phase 2 reads real referral rows from Supabase. */
    public ReferralStats getReferralStats() {
        return new ReferralStats(3, 3 * REFERRAL_REWARD);
    }

    // ------------------------------------------------------------ demo helpers

    /** Debug: makes today's check-in, boost, secret code and tasks claimable again. */
    public synchronized void resetDemoProgress() {
        long today = today();
        lastCheckInDay = today - 1;
        streakCount = START_STREAK_COUNT;
        boostDay = -1L;
        tasksDone.clear();
        taskStarted.clear();
        sessionClaimedCodes.clear();
        persistProgress();
        if (user != null) user.setStreakDay(getCheckInState().cycleDay);
        dispatchProgress();
    }

    // ------------------------------------------------------------ config

    public AppConfig getAppConfig() {
        // Replace with the real APK link. Phase 2 reads this from Supabase.
        return new AppConfig(1, false, "https://example.com/hanura-latest.apk");
    }

    // ------------------------------------------------------------ listeners

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    // ------------------------------------------------------------ internals

    private static long today() {
        long now = System.currentTimeMillis();
        return (now + TimeZone.getDefault().getOffset(now)) / 86400000L;
    }

    private User buildUser(String name, String email, int coins, int streak) {
        int h = Math.abs(email.hashCode() % 1679616);
        StringBuilder code = new StringBuilder(Integer.toString(h, 36).toUpperCase(Locale.US));
        while (code.length() < 4) code.insert(0, '0');
        return new User("mock-" + Integer.toHexString(email.hashCode()), name, email,
                "HANURA" + code, coins, streak);
    }

    private void resetState() {
        long today = today();
        lastCheckInDay = today - 1;
        streakCount = START_STREAK_COUNT;
        boostDay = -1L;
        tasksDone.clear();
        taskStarted.clear();
        sessionClaimedCodes.clear();
        txns.clear();
        txnSeq = 0;
    }

    private void loadProgress() {
        long today = today();
        lastCheckInDay = prefs.getLong(K_LAST_CHECKIN, today - 1);
        streakCount = prefs.getInt(K_STREAK_COUNT, START_STREAK_COUNT);
        boostDay = prefs.getLong(K_BOOST_DAY, -1L);
        tasksDone.clear();
        String done = prefs.getString(K_TASKS_DONE, "");
        for (String s : done.split(",")) {
            if (!s.isEmpty()) tasksDone.add(s);
        }
    }

    private void persistProgress() {
        StringBuilder done = new StringBuilder();
        for (String s : tasksDone) {
            if (done.length() > 0) done.append(',');
            done.append(s);
        }
        prefs.edit()
                .putLong(K_LAST_CHECKIN, lastCheckInDay)
                .putInt(K_STREAK_COUNT, streakCount)
                .putLong(K_BOOST_DAY, boostDay)
                .putString(K_TASKS_DONE, done.toString())
                .apply();
    }

    private void persistCoins() {
        prefs.edit().putInt(K_COINS, user.getCoins()).apply();
    }

    private void addTxn(Transaction.Type type, String title, int signedAmount) {
        long now = System.currentTimeMillis();
        txns.add(0, new Transaction("tx-" + now + "-" + (txnSeq++), type, title, signedAmount, now));
        while (txns.size() > MAX_TXNS) txns.remove(txns.size() - 1);
        persistTransactions();
    }

    private void persistTransactions() {
        JSONArray arr = new JSONArray();
        for (Transaction t : txns) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", t.getId());
                o.put("type", t.getType().name());
                o.put("title", t.getTitle());
                o.put("amount", t.getAmount());
                o.put("ts", t.getTimestamp());
                arr.put(o);
            } catch (JSONException ignored) {
                // Skip a malformed entry.
            }
        }
        prefs.edit().putString(K_TXNS, arr.toString()).apply();
    }

    private void loadTransactions() {
        txns.clear();
        String raw = prefs.getString(K_TXNS, "");
        if (raw.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Transaction.Type type;
                try {
                    type = Transaction.Type.valueOf(o.getString("type"));
                } catch (IllegalArgumentException e) {
                    type = Transaction.Type.ADJUSTMENT;
                }
                txns.add(new Transaction(o.getString("id"), type, o.getString("title"),
                        o.getInt("amount"), o.getLong("ts")));
            }
        } catch (JSONException e) {
            txns.clear();
        }
    }

    private void dispatchBalance(final int coins) {
        runOnMain(() -> {
            for (Listener l : listeners) l.onBalanceChanged(coins);
        });
    }

    private void dispatchUser(final User u) {
        runOnMain(() -> {
            for (Listener l : listeners) l.onUserChanged(u);
        });
    }

    private void dispatchProgress() {
        runOnMain(() -> {
            for (Listener l : listeners) l.onProgressChanged();
        });
    }

    private void runOnMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) r.run();
        else mainHandler.post(r);
    }
}
