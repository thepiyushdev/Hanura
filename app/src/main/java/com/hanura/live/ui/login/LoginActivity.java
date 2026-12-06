package com.hanura.live.ui.login;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.hanura.live.MainActivity;
import com.hanura.live.R;
import com.hanura.live.data.mock.MockRepository;
import com.hanura.live.data.model.User;
import com.hanura.live.data.remote.SupabaseClient;
import com.hanura.live.data.remote.SupabaseConfig;
import com.hanura.live.ui.common.Msg;
import com.hanura.live.ui.common.UiRows;
import com.hanura.live.util.CustomTabs;

/** Real Google Sign-In via Supabase OAuth (Chrome Custom Tabs + deep-link callback). */
public class LoginActivity extends AppCompatActivity {

    private View googleBtn;
    private TextView googleLabel;
    private boolean waitingForBrowser;
    private boolean verifyingCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (SupabaseClient.get().hasSession() && MockRepository.get().isSignedIn()) {
            openMain();
            return;
        }

        setContentView(R.layout.activity_login);

        LinearLayout rows = findViewById(R.id.value_rows);
        UiRows.addRow(rows, R.drawable.ic_coin, 0, R.drawable.bg_icon_tile_gold,
                getString(R.string.login_v1_title), getString(R.string.login_v1_sub));
        UiRows.addRow(rows, R.drawable.ic_gift, R.color.lime, R.drawable.bg_icon_tile,
                getString(R.string.login_v2_title), getString(R.string.login_v2_sub));
        UiRows.addRow(rows, R.drawable.ic_live, R.color.lime, R.drawable.bg_icon_tile,
                getString(R.string.login_v3_title), getString(R.string.login_v3_sub));

        googleBtn = findViewById(R.id.btn_google);
        googleLabel = findViewById(R.id.btn_google_label);

        googleBtn.setOnClickListener(v -> startGoogleSignIn());

        handleAuthIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleAuthIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingForBrowser && !verifyingCallback) {
            waitingForBrowser = false;
            setButtonBusy(false, getString(R.string.login_google));
        }
    }

    private void startGoogleSignIn() {
        if (verifyingCallback) return;
        if (!SupabaseConfig.isConfigured()) {
            Msg.show(googleBtn, "Supabase URL & anon key not configured.");
            return;
        }
        waitingForBrowser = true;
        setButtonBusy(true, getString(R.string.login_signing_in));
        if (!CustomTabs.open(this, SupabaseClient.get().getGoogleAuthUrl())) {
            waitingForBrowser = false;
            setButtonBusy(false, getString(R.string.login_google));
            Msg.show(googleBtn, R.string.no_browser);
        }
    }

    private void handleAuthIntent(Intent intent) {
        if (intent == null) return;
        Uri data = intent.getData();
        if (data == null || !"com.hanura.live".equals(data.getScheme())) return;

        waitingForBrowser = false;
        verifyingCallback = true;
        setButtonBusy(true, getString(R.string.login_signing_in));

        SupabaseClient.get().completeOAuthCallback(data, new SupabaseClient.Callback<User>() {
            @Override
            public void onSuccess(User user) {
                verifyingCallback = false;
                MockRepository.get().applyRemoteUser(user);
                openMain();
            }

            @Override
            public void onError(String message) {
                verifyingCallback = false;
                setButtonBusy(false, getString(R.string.login_google));
                Msg.show(googleBtn, message);
            }
        });
    }

    private void setButtonBusy(boolean busy, String text) {
        if (googleBtn == null || googleLabel == null) return;
        googleBtn.setEnabled(!busy);
        googleLabel.setText(text);
        googleLabel.setTextColor(ContextCompat.getColor(
                this, busy ? R.color.text_disabled : R.color.on_lime));
    }

    private void openMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
