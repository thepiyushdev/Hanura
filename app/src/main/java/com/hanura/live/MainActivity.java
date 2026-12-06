package com.hanura.live;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.hanura.live.data.mock.MockRepository;
import com.hanura.live.data.model.AppConfig;
import com.hanura.live.data.model.User;
import com.hanura.live.data.remote.SupabaseClient;
import com.hanura.live.ui.arena.ArenaFragment;
import com.hanura.live.ui.common.ForceUpdateDialog;
import com.hanura.live.ui.common.Msg;
import com.hanura.live.ui.earn.EarnFragment;
import com.hanura.live.ui.home.HomeFragment;
import com.hanura.live.ui.login.LoginActivity;
import com.hanura.live.ui.wallet.WalletFragment;
import com.hanura.live.util.CoinCounter;

/** App shell: top bar + 4-tab bottom nav + live Supabase profile & Force Update sync. */
public class MainActivity extends AppCompatActivity implements MockRepository.Listener {

    private static final String KEY_TAB = "tab";
    private static final String KEY_DEBUG_DIALOG = "debug_update_dialog";

    private static final int TAB_HOME = 0;
    private static final int TAB_WALLET = 3;

    private static final String[] TAGS = {"home", "earn", "arena", "wallet"};
    private static final int[] ICONS = {
            R.drawable.ic_nav_home, R.drawable.ic_nav_earn,
            R.drawable.ic_nav_arena, R.drawable.ic_nav_wallet};
    private static final int[] LABELS = {
            R.string.nav_home, R.string.nav_earn, R.string.nav_arena, R.string.nav_wallet};

    private final View[] navItems = new View[4];
    private final View[] navIndicators = new View[4];

    private MockRepository repo;
    private boolean redirected;
    private TextView topTitle;
    private CoinCounter coinCounter;
    private int currentTab = TAB_HOME;
    private AlertDialog updateDialog;
    private boolean debugDialogShowing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        repo = MockRepository.get();
        if (!SupabaseClient.get().hasSession() || !repo.isSignedIn()) {
            redirected = true;
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_main);
        topTitle = findViewById(R.id.top_title);
        coinCounter = new CoinCounter((TextView) findViewById(R.id.coin_text));

        buildBottomNav();

        findViewById(R.id.coin_pill).setOnClickListener(v -> selectTab(TAB_WALLET));

        // Debug: long-press the Hanura logo to preview the Force Update dialog.
        findViewById(R.id.logo_mark).setOnLongClickListener(v -> {
            showDebugUpdateDialog();
            return true;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (currentTab != TAB_HOME) selectTab(TAB_HOME);
                else finish();
            }
        });

        int startTab = savedInstanceState != null
                ? savedInstanceState.getInt(KEY_TAB, TAB_HOME) : TAB_HOME;
        selectTab(startTab);

        boolean restoreDebug = savedInstanceState != null
                && savedInstanceState.getBoolean(KEY_DEBUG_DIALOG, false);
        if (restoreDebug) showDebugUpdateDialog();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (redirected) return;
        repo.addListener(this);
        coinCounter.setImmediate(repo.getCoins());
        updateTitle();
        syncWithSupabase();
    }

    @Override
    protected void onStop() {
        if (!redirected) repo.removeListener(this);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_TAB, currentTab);
        outState.putBoolean(KEY_DEBUG_DIALOG, debugDialogShowing);
    }

    @Override
    protected void onDestroy() {
        if (updateDialog != null) {
            updateDialog.dismiss();
            updateDialog = null;
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------ Live Supabase sync

    private void syncWithSupabase() {
        SupabaseClient.get().syncProfileAndConfig(new SupabaseClient.SyncCallback() {
            @Override
            public void onSynced(User user, AppConfig config) {
                if (isFinishing() || isDestroyed()) return;
                if (user != null) {
                    repo.applyRemoteUser(user);
                }
                if (config != null && config.isUpdateAvailable(BuildConfig.VERSION_CODE)) {
                    showUpdateDialog(config, config.forceUpdate, false);
                }
            }

            @Override
            public void onSessionExpired(String reason) {
                if (isFinishing() || isDestroyed()) return;
                repo.signOut();
            }

            @Override
            public void onNetworkError(String message) {
                // Silent offline fallback: keep cached user visible.
            }
        });
    }

    // ------------------------------------------------------------ MockRepository.Listener

    @Override
    public void onBalanceChanged(int coins) {
        coinCounter.animateTo(coins);
    }

    @Override
    public void onUserChanged(User user) {
        if (user == null) {
            SupabaseClient.get().clearSession();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        } else {
            updateTitle();
        }
    }

    // ------------------------------------------------------------ navigation

    private void buildBottomNav() {
        LinearLayout bar = findViewById(R.id.bottom_nav);
        for (int i = 0; i < TAGS.length; i++) {
            final int index = i;
            View item = getLayoutInflater().inflate(R.layout.view_nav_item, bar, false);
            ((ImageView) item.findViewById(R.id.nav_icon)).setImageResource(ICONS[i]);
            ((TextView) item.findViewById(R.id.nav_label)).setText(LABELS[i]);
            item.setContentDescription(getString(LABELS[i]));
            item.setOnClickListener(v -> selectTab(index));
            bar.addView(item);
            navItems[i] = item;
            navIndicators[i] = item.findViewById(R.id.nav_indicator);
        }
    }

    public void selectTab(int index) {
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction().setReorderingAllowed(true);
        for (int i = 0; i < TAGS.length; i++) {
            Fragment existing = fm.findFragmentByTag(TAGS[i]);
            if (i == index) {
                if (existing == null) tx.add(R.id.fragment_container, createFragment(i), TAGS[i]);
                else tx.show(existing);
            } else if (existing != null) {
                tx.hide(existing);
            }
        }
        tx.commitNow();

        currentTab = index;
        for (int i = 0; i < TAGS.length; i++) {
            boolean active = i == index;
            navItems[i].setSelected(active);
            navIndicators[i].setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        }
        updateTitle();
    }

    private Fragment createFragment(int index) {
        switch (index) {
            case 1: return new EarnFragment();
            case 2: return new ArenaFragment();
            case 3: return new WalletFragment();
            default: return new HomeFragment();
        }
    }

    private void updateTitle() {
        if (topTitle == null) return;
        switch (currentTab) {
            case 1:
                topTitle.setText(R.string.title_earn);
                break;
            case 2:
                topTitle.setText(R.string.title_arena);
                break;
            case 3:
                topTitle.setText(R.string.title_wallet);
                break;
            default:
                User user = repo.getUser();
                String first = user == null ? "Gamer" : user.getFirstName();
                topTitle.setText(getString(R.string.title_home_greeting, first));
        }
    }

    // ------------------------------------------------------------ force update

    private void showDebugUpdateDialog() {
        AppConfig real = repo.getAppConfig();
        AppConfig forced = new AppConfig(BuildConfig.VERSION_CODE + 1, true, real.downloadUrl);
        showUpdateDialog(forced, true, true);
    }

    private void showUpdateDialog(AppConfig config, boolean mandatory, boolean debug) {
        if (updateDialog != null) updateDialog.dismiss();
        debugDialogShowing = debug;
        updateDialog = ForceUpdateDialog.show(this, config, mandatory, d -> {
            if (debug) debugDialogShowing = false;
            updateDialog = null;
        });
    }
}
