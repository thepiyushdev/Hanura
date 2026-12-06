package com.hanura.live.data.mock;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.hanura.live.data.model.AppConfig;
import com.hanura.live.data.model.User;

import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Phase 1 in-memory + SharedPreferences backend. Singleton.
 * Any screen can call addCoins()/deductCoins(); listeners (top coin pill, wallet) update instantly.
 * Phase 2 swaps this for a Supabase-backed implementation.
 */
public final class MockRepository {

    public interface Listener {
        default void onBalanceChanged(int coins) { }

        default void onUserChanged(User user) { }
    }

    private static final String PREFS = "hanura_session";
    private static final String K_SIGNED_IN = "signed_in";
    private static final String K_NAME = "name";
    private static final String K_EMAIL = "email";
    private static final String K_COINS = "coins";
    private static final String K_STREAK = "streak";

    private static final int START_COINS = 1250;
    private static final int START_STREAK = 3;

    private static MockRepository instance;

    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile User user;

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
        prefs.edit()
                .putBoolean(K_SIGNED_IN, true)
                .putString(K_NAME, name)
                .putString(K_EMAIL, email)
                .putInt(K_COINS, START_COINS)
                .putInt(K_STREAK, START_STREAK)
                .apply();
        dispatchUser(user);
        return user;
    }

    public synchronized void signOut() {
        user = null;
        prefs.edit().clear().apply();
        dispatchUser(null);
    }

    public User getUser() {
        return user;
    }

    // ------------------------------------------------------------ balance

    public int getCoins() {
        User u = user;
        return u == null ? 0 : u.getCoins();
    }

    /** Adds coins (amount must be positive) and notifies listeners. */
    public synchronized void addCoins(int amount) {
        if (user == null || amount <= 0) return;
        long total = (long) user.getCoins() + amount;
        user.setCoins((int) Math.min(total, Integer.MAX_VALUE));
        persistCoins();
        dispatchBalance(user.getCoins());
    }

    /** Deducts coins. Returns false (and changes nothing) if the balance is too low. */
    public synchronized boolean deductCoins(int amount) {
        if (user == null || amount <= 0 || user.getCoins() < amount) return false;
        user.setCoins(user.getCoins() - amount);
        persistCoins();
        dispatchBalance(user.getCoins());
        return true;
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

    private User buildUser(String name, String email, int coins, int streak) {
        int h = Math.abs(email.hashCode() % 1679616);
        StringBuilder code = new StringBuilder(Integer.toString(h, 36).toUpperCase(Locale.US));
        while (code.length() < 4) code.insert(0, '0');
        return new User("mock-" + Integer.toHexString(email.hashCode()), name, email,
                "HANURA" + code, coins, streak);
    }

    private void persistCoins() {
        prefs.edit().putInt(K_COINS, user.getCoins()).apply();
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

    private void runOnMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) r.run();
        else mainHandler.post(r);
    }
}
