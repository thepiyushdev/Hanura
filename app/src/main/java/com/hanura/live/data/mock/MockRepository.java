package com.hanura.live.data.mock;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.hanura.live.data.model.AppConfig;
import com.hanura.live.data.model.CheckInState;
import com.hanura.live.data.model.GiveawayInfo;
import com.hanura.live.data.model.OfferProvider;
import com.hanura.live.data.model.QuizQuestion;
import com.hanura.live.data.model.ReferralStats;
import com.hanura.live.data.model.Task;
import com.hanura.live.data.model.Transaction;
import com.hanura.live.data.model.User;
import com.hanura.live.data.model.Withdrawal;
import com.hanura.live.data.remote.SupabaseClient;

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
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live Supabase-backed reactive repository & local cache.
 * All coin mutations execute on Supabase PostgreSQL RPCs (zero client-side balance cheats).
 */
public final class MockRepository {

    public interface Listener {
        default void onBalanceChanged(int coins) { }
        default void onUserChanged(User user) { }
        default void onProgressChanged() { }
    }

    public interface ActionCallback {
        void onSuccess(int rewardOrValue, int newBalance);
        void onError(String message);
    }

    public enum TaskState { NOT_STARTED, STARTED, COMPLETED }

    public static final int QUIZ_COINS_PER_RIGHT = 10;
    public static final int GIVEAWAY_TICKET_COST = 50;
    public static final int UPI_MIN_COINS = 10000;

    private static final int[] CHECK_IN_REWARDS = {10, 15, 20, 25, 30, 40, 75};
    private static final long TASK_MIN_MS = 5000L;

    private static final Map<String, List<QuizQuestion>> QUIZ_BANK = buildQuizBank();

    private static final String PREFS = "hanura_session";
    private static final String K_SIGNED_IN = "signed_in";
    private static final String K_UID = "uid";
    private static final String K_NAME = "name";
    private static final String K_EMAIL = "email";
    private static final String K_REF = "referral_code";
    private static final String K_COINS = "coins";
    private static final String K_STREAK = "streak";

    private static MockRepository instance;

    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private volatile User user;
    private AppConfig appConfig = new AppConfig(1, false, "https://github.com/thepiyushdev/Hanura/releases");
    private int streakCount = 0;
    private String lastCheckInDate = "";
    private String lastBoostDate = "";
    private boolean quizCompletedToday = false;
    private int quizScoreToday = 0;
    private int quizRewardToday = 0;
    private GiveawayInfo giveawayInfo = new GiveawayInfo(0, 0, false);

    private List<Task> tasks = new ArrayList<>();
    private final Set<String> tasksDone = new HashSet<>();
    private final Map<String, Long> taskStarted = new HashMap<>();
    private List<OfferProvider> providers = new ArrayList<>();
    private List<Transaction> txns = new ArrayList<>();
    private List<Withdrawal> withdrawals = new ArrayList<>();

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
        if (prefs.getBoolean(K_SIGNED_IN, false) && SupabaseClient.get().hasSession()) {
            user = new User(
                    prefs.getString(K_UID, SupabaseClient.get().getUserId()),
                    prefs.getString(K_NAME, "Hanura Fan"),
                    prefs.getString(K_EMAIL, ""),
                    prefs.getString(K_REF, "HANURA"),
                    prefs.getInt(K_COINS, 0),
                    prefs.getInt(K_STREAK, 1));
        }
    }

    // ------------------------------------------------------------ Session & Sync

    public boolean isSignedIn() {
        return user != null && SupabaseClient.get().hasSession();
    }

    public User getUser() {
        return user;
    }

    public int getCoins() {
        User u = user;
        return u == null ? 0 : u.getCoins();
    }

    public AppConfig getAppConfig() {
        return appConfig;
    }

    public synchronized void applyRemoteUser(User remoteUser) {
        if (remoteUser == null) return;
        user = remoteUser;
        persistUserCache(remoteUser);
        dispatchUser(user);
        dispatchBalance(user.getCoins());
    }

    public synchronized void signOut() {
        user = null;
        streakCount = 0;
        lastCheckInDate = "";
        lastBoostDate = "";
        quizCompletedToday = false;
        quizScoreToday = 0;
        quizRewardToday = 0;
        giveawayInfo = new GiveawayInfo(0, 0, false);
        tasks.clear();
        tasksDone.clear();
        taskStarted.clear();
        providers.clear();
        txns.clear();
        withdrawals.clear();
        prefs.edit().clear().apply();
        SupabaseClient.get().clearSession();
        dispatchUser(null);
    }

    public void syncAllFromSupabase(final SupabaseClient.FullSyncCallback externalCb) {
        SupabaseClient.get().syncFullState(new SupabaseClient.FullSyncCallback() {
            @Override
            public void onSynced(SupabaseClient.RemoteSnapshot snap) {
                applySnapshot(snap);
                if (externalCb != null) externalCb.onSynced(snap);
            }

            @Override
            public void onSessionExpired(String reason) {
                signOut();
                if (externalCb != null) externalCb.onSessionExpired(reason);
            }

            @Override
            public void onNetworkError(String message) {
                if (externalCb != null) externalCb.onNetworkError(message);
            }
        });
    }

    private synchronized void applySnapshot(SupabaseClient.RemoteSnapshot snap) {
        if (snap == null) return;
        if (snap.config != null) appConfig = snap.config;
        if (snap.user != null) {
            user = snap.user;
            persistUserCache(user);
        }
        streakCount = snap.streakCount;
        lastCheckInDate = snap.lastCheckInDate == null ? "" : snap.lastCheckInDate;
        lastBoostDate = snap.lastBoostDate == null ? "" : snap.lastBoostDate;
        if (snap.tasks != null) tasks = snap.tasks;
        if (snap.completedTaskIds != null) {
            tasksDone.clear();
            tasksDone.addAll(snap.completedTaskIds);
        }
        if (snap.providers != null) providers = snap.providers;
        quizCompletedToday = snap.quizCompletedToday;
        quizScoreToday = snap.quizScoreToday;
        quizRewardToday = snap.quizRewardToday;
        if (snap.giveawayInfo != null) giveawayInfo = snap.giveawayInfo;
        if (snap.withdrawals != null) withdrawals = snap.withdrawals;
        if (snap.transactions != null) txns = snap.transactions;

        if (user != null) {
            dispatchUser(user);
            dispatchBalance(user.getCoins());
        }
        dispatchProgress();
    }

    private synchronized void updateLocalBalance(int newBalance) {
        if (user == null) return;
        user.setCoins(Math.max(0, newBalance));
        prefs.edit().putInt(K_COINS, user.getCoins()).apply();
        dispatchBalance(user.getCoins());
    }

    // ------------------------------------------------------------ Daily Check-In (Live RPC)

    public static int rewardForDay(int day) {
        return CHECK_IN_REWARDS[((day - 1) % 7 + 7) % 7];
    }

    public synchronized CheckInState getCheckInState() {
        String today = SupabaseClient.istDate(0);
        String yesterday = SupabaseClient.istDate(-1);
        boolean claimedToday = today.equals(lastCheckInDate);
        int count = (claimedToday || yesterday.equals(lastCheckInDate)) ? streakCount : 0;
        int cycleDay = claimedToday
                ? (((Math.max(count, 1) - 1) % 7) + 1)
                : ((count % 7) + 1);
        boolean boostedToday = claimedToday && today.equals(lastBoostDate);
        return new CheckInState(cycleDay, claimedToday, boostedToday, rewardForDay(cycleDay));
    }

    public void claimDailyCheckInLive(final ActionCallback cb) {
        SupabaseClient.get().callRpc("claim_daily_checkin", new JSONObject(), new SupabaseClient.Callback<String>() {
            @Override
            public void onSuccess(String raw) {
                try {
                    JSONObject o = new JSONObject(raw);
                    int reward = o.optInt("reward", 0);
                    int newBal = o.optInt("new_balance", getCoins());
                    synchronized (MockRepository.this) {
                        String today = SupabaseClient.istDate(0);
                        String yesterday = SupabaseClient.istDate(-1);
                        streakCount = yesterday.equals(lastCheckInDate) ? streakCount + 1 : 1;
                        lastCheckInDate = today;
                    }
                    updateLocalBalance(newBal);
                    dispatchProgress();
                    syncAllFromSupabase(null);
                    cb.onSuccess(reward, newBal);
                } catch (Exception e) {
                    cb.onError("Could not read check-in response.");
                }
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    public void claimCheckInBoostLive(final ActionCallback cb) {
        SupabaseClient.get().callRpc("claim_checkin_boost", new JSONObject(), new SupabaseClient.Callback<String>() {
            @Override
            public void onSuccess(String raw) {
                try {
                    JSONObject o = new JSONObject(raw);
                    int reward = o.optInt("reward", 0);
                    int newBal = o.optInt("new_balance", getCoins());
                    synchronized (MockRepository.this) {
                        lastBoostDate = SupabaseClient.istDate(0);
                    }
                    updateLocalBalance(newBal);
                    dispatchProgress();
                    syncAllFromSupabase(null);
                    cb.onSuccess(reward, newBal);
                } catch (Exception e) {
                    cb.onError("Could not read boost response.");
                }
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    // ------------------------------------------------------------ Live Secret Code (Live RPC)

    public void redeemSecretCodeLive(String code, final ActionCallback cb) {
        JSONObject body = new JSONObject();
        try {
            body.put("p_code", code == null ? "" : code.trim().toUpperCase(Locale.US));
        } catch (Exception ignored) { }

        SupabaseClient.get().callRpc("redeem_secret_code", body, new SupabaseClient.Callback<String>() {
            @Override
            public void onSuccess(String raw) {
                try {
                    JSONObject o = new JSONObject(raw);
                    int reward = o.optInt("reward", 0);
                    int newBal = o.optInt("new_balance", getCoins());
                    updateLocalBalance(newBal);
                    syncAllFromSupabase(null);
                    cb.onSuccess(reward, newBal);
                } catch (Exception e) {
                    cb.onError("Could not verify secret code.");
                }
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    // ------------------------------------------------------------ Tasks & Offerwalls (Live RPC)

    public synchronized List<Task> getTasks() {
        return new ArrayList<>(tasks);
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

    public synchronized boolean isTaskReadyToClaim(String taskId) {
        Long startedAt = taskStarted.get(taskId);
        return startedAt != null && (System.currentTimeMillis() - startedAt) >= TASK_MIN_MS;
    }

    public void claimTaskLive(final String taskId, final ActionCallback cb) {
        if (!isTaskReadyToClaim(taskId)) {
            cb.onError("Finish the task first (wait a few seconds), then tap Claim.");
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("p_task_id", taskId);
        } catch (Exception ignored) { }

        SupabaseClient.get().callRpc("claim_task", body, new SupabaseClient.Callback<String>() {
            @Override
            public void onSuccess(String raw) {
                try {
                    JSONObject o = new JSONObject(raw);
                    int reward = o.optInt("reward", 0);
                    int newBal = o.optInt("new_balance", getCoins());
                    synchronized (MockRepository.this) {
                        tasksDone.add(taskId);
                        taskStarted.remove(taskId);
                    }
                    updateLocalBalance(newBal);
                    dispatchProgress();
                    syncAllFromSupabase(null);
                    cb.onSuccess(reward, newBal);
                } catch (Exception e) {
                    cb.onError("Could not claim task.");
                }
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    public synchronized List<OfferProvider> getOfferProviders() {
        return new ArrayList<>(providers);
    }

    public String buildOfferUrl(OfferProvider provider) {
        User u = user;
        String uid = u == null ? "guest" : u.getUid();
        String base = provider.getBaseUrl();
        String sep = base.contains("?") ? "&" : "?";
        return base + sep + "uid=" + Uri.encode(uid);
    }

    public synchronized ReferralStats getReferralStats() {
        int invited = 0;
        int earned = 0;
        for (Transaction t : txns) {
            if (t.getType() == Transaction.Type.REFERRAL && t.getAmount() > 0) {
                invited++;
                earned += t.getAmount();
            }
        }
        return new ReferralStats(invited, earned);
    }

    // ------------------------------------------------------------ Quiz (Live RPC)

    public List<QuizQuestion> getQuizQuestions(String gameKey) {
        List<QuizQuestion> list = QUIZ_BANK.get(gameKey);
        return list != null ? list : QUIZ_BANK.get("bgmi");
    }

    public synchronized boolean isQuizCompletedToday() {
        return quizCompletedToday;
    }

    public synchronized int getQuizScoreToday() {
        return quizScoreToday;
    }

    public synchronized int getQuizRewardToday() {
        return quizRewardToday;
    }

    public void completeQuizLive(final String gameKey, final int correctCount, final ActionCallback cb) {
        JSONObject body = new JSONObject();
        try {
            body.put("p_game", gameKey);
            body.put("p_correct_count", correctCount);
        } catch (Exception ignored) { }

        SupabaseClient.get().callRpc("complete_daily_quiz", body, new SupabaseClient.Callback<String>() {
            @Override
            public void onSuccess(String raw) {
                try {
                    JSONObject o = new JSONObject(raw);
                    int reward = o.optInt("reward", 0);
                    int newBal = o.optInt("new_balance", getCoins());
                    synchronized (MockRepository.this) {
                        quizCompletedToday = true;
                        quizScoreToday = correctCount;
                        quizRewardToday = reward;
                    }
                    updateLocalBalance(newBal);
                    dispatchProgress();
                    syncAllFromSupabase(null);
                    cb.onSuccess(reward, newBal);
                } catch (Exception e) {
                    cb.onError("Could not save quiz score.");
                }
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    // ------------------------------------------------------------ Giveaway (Live RPC)

    public synchronized GiveawayInfo getGiveawayInfo() {
        return giveawayInfo;
    }

    public void enterGiveawayLive(final boolean useFreeAd, final ActionCallback cb) {
        JSONObject body = new JSONObject();
        try {
            body.put("p_use_free_ad", useFreeAd);
        } catch (Exception ignored) { }

        SupabaseClient.get().callRpc("enter_giveaway", body, new SupabaseClient.Callback<String>() {
            @Override
            public void onSuccess(String raw) {
                try {
                    JSONObject o = new JSONObject(raw);
                    int newBal = o.optInt("new_balance", getCoins());
                    GiveawayInfo updated = new GiveawayInfo(
                            o.optInt("total_pool_tickets", 0),
                            o.optInt("user_tickets", 0),
                            o.optBoolean("free_ad_used", false));
                    synchronized (MockRepository.this) {
                        giveawayInfo = updated;
                    }
                    updateLocalBalance(newBal);
                    dispatchProgress();
                    syncAllFromSupabase(null);
                    cb.onSuccess(updated.userTickets, newBal);
                } catch (Exception e) {
                    cb.onError("Could not enter giveaway.");
                }
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    // ------------------------------------------------------------ Withdrawals & Ledger (Live RPC)

    public synchronized List<Withdrawal> getWithdrawals() {
        return new ArrayList<>(withdrawals);
    }

    public synchronized List<Transaction> getTransactions() {
        return new ArrayList<>(txns);
    }

    public void submitWithdrawalLive(Withdrawal.Method method, int rupees, String destination,
                                     final ActionCallback cb) {
        JSONObject body = new JSONObject();
        try {
            body.put("p_method", method == Withdrawal.Method.UPI ? "UPI" : "PLAY_CODE");
            body.put("p_rupees", rupees);
            body.put("p_destination", destination == null ? "" : destination.trim());
        } catch (Exception ignored) { }

        SupabaseClient.get().callRpc("submit_withdrawal", body, new SupabaseClient.Callback<String>() {
            @Override
            public void onSuccess(String raw) {
                try {
                    JSONObject o = new JSONObject(raw);
                    int newBal = o.optInt("new_balance", getCoins());
                    updateLocalBalance(newBal);
                    syncAllFromSupabase(null);
                    cb.onSuccess(rupees, newBal);
                } catch (Exception e) {
                    cb.onError("Could not submit withdrawal.");
                }
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    // ------------------------------------------------------------ Listeners & Internals

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void persistUserCache(User u) {
        prefs.edit()
                .putBoolean(K_SIGNED_IN, true)
                .putString(K_UID, u.getUid())
                .putString(K_NAME, u.getName())
                .putString(K_EMAIL, u.getEmail())
                .putString(K_REF, u.getReferralCode())
                .putInt(K_COINS, u.getCoins())
                .putInt(K_STREAK, u.getStreakDay())
                .apply();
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

    private static Map<String, List<QuizQuestion>> buildQuizBank() {
        Map<String, List<QuizQuestion>> bank = new HashMap<>();

        bank.put("bgmi", Collections.unmodifiableList(Arrays.asList(
                new QuizQuestion("Which ammo does the M24 sniper rifle use in BGMI?",
                        new String[]{"5.56mm", "7.62mm", ".300 Magnum", "9mm"}, 1),
                new QuizQuestion("Which classic map is famous for Pochinki and School?",
                        new String[]{"Miramar", "Sanhok", "Erangel", "Livik"}, 2),
                new QuizQuestion("How many players start in a standard Classic Erangel match?",
                        new String[]{"50 players", "60 players", "100 players", "120 players"}, 2),
                new QuizQuestion("Which gun is an airdrop-exclusive sniper using .300 Magnum?",
                        new String[]{"Kar98k", "AWM", "Mini14", "Mosin Nagant"}, 1),
                new QuizQuestion("What does a Level 3 Vest protect best against?",
                        new String[]{"Fall damage", "Blue zone damage", "Body bullet damage", "Smoke grenades"}, 2))));

        bank.put("ff", Collections.unmodifiableList(Arrays.asList(
                new QuizQuestion("Which Free Fire character has the 'Drop the Beat' healing aura?",
                        new String[]{"Chrono", "DJ Alok", "Kelly", "Hayato"}, 1),
                new QuizQuestion("Which item creates instant temporary cover during fights?",
                        new String[]{"Medkit", "Gloo Wall", "Landmine", "Flashbang"}, 1),
                new QuizQuestion("What is the name of Free Fire's classic first map?",
                        new String[]{"Bermuda", "Purgatory", "Kalahari", "Alpine"}, 0),
                new QuizQuestion("How many rounds do you need to win a Clash Squad match?",
                        new String[]{"2 rounds", "3 rounds", "4 rounds", "6 rounds"}, 2),
                new QuizQuestion("Which shotgun in Free Fire fires 2 quick high-damage shells?",
                        new String[]{"M1014", "M1887", "SPAS12", "MAG-7"}, 1))));

        bank.put("hcr", Collections.unmodifiableList(Arrays.asList(
                new QuizQuestion("What ends your run immediately in Hill Climb Racing besides running out of fuel?",
                        new String[]{"Hitting a coin", "Breaking the driver's neck", "Doing a flip", "Low tire pressure"}, 1),
                new QuizQuestion("Which classic vehicle do all players start with?",
                        new String[]{"Monster Truck", "Jeep", "Rally Car", "Super Diesel"}, 1),
                new QuizQuestion("Which stage has super low gravity for huge airtime bonuses?",
                        new String[]{"Countryside", "Arctic", "Moon", "Highway"}, 2),
                new QuizQuestion("What do you collect along the track to keep the engine running?",
                        new String[]{"Fuel canisters", "Water bottles", "Nitro stars", "Wrenches"}, 0),
                new QuizQuestion("How do you earn extra bonus coins while flying mid-air?",
                        new String[]{"Honking the horn", "Doing flips & long airtime", "Stopping on hills", "Driving backwards"}, 1))));

        return bank;
    }
}
