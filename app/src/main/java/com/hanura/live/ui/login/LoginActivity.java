package com.hanura.live.ui.login;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.hanura.live.MainActivity;
import com.hanura.live.R;
import com.hanura.live.data.mock.MockRepository;
import com.hanura.live.ui.common.UiRows;

public class LoginActivity extends AppCompatActivity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (MockRepository.get().isSignedIn()) {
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

        final View button = findViewById(R.id.btn_google);
        final TextView label = findViewById(R.id.btn_google_label);
        button.setOnClickListener(v -> {
            if (busy) return;
            busy = true;
            button.setEnabled(false);
            label.setText(R.string.login_signing_in);
            label.setTextColor(ContextCompat.getColor(this, R.color.text_disabled));
            // Mock Google sign-in. Phase 2 replaces this with the real Google + Supabase flow.
            handler.postDelayed(() -> {
                MockRepository.get().signInWithGoogleMock();
                openMain();
            }, 700);
        });
    }

    private void openMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
