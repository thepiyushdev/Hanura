package com.hanura.live.ui.wallet;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.snackbar.Snackbar;
import com.hanura.live.R;
import com.hanura.live.data.mock.MockRepository;
import com.hanura.live.ui.common.PlaceholderFragment;
import com.hanura.live.util.CoinFormat;

public class WalletFragment extends PlaceholderFragment {

    private TextView coinsText;
    private TextView inrText;

    private final MockRepository.Listener listener = new MockRepository.Listener() {
        @Override
        public void onBalanceChanged(int coins) {
            refreshBalance(coins);
        }
    };

    @Override
    protected int iconRes() { return R.drawable.ic_nav_wallet; }

    @Override
    protected int titleRes() { return R.string.wallet_title; }

    @Override
    protected int subtitleRes() { return R.string.wallet_sub; }

    @Override
    protected Row[] rows() {
        return new Row[]{
                new Row(R.drawable.ic_gift, R.color.lime, R.string.wallet_r1_title, R.string.wallet_r1_sub),
                new Row(R.drawable.ic_bank, R.color.lime, R.string.wallet_r2_title, R.string.wallet_r2_sub),
                new Row(R.drawable.ic_timer, R.color.text_primary, R.string.wallet_r3_title, R.string.wallet_r3_sub)
        };
    }

    @Override
    protected void onExtraContent(@NonNull LayoutInflater inflater, @NonNull ViewGroup extra) {
        View card = inflater.inflate(R.layout.card_balance_preview, extra, false);
        extra.addView(card);

        coinsText = card.findViewById(R.id.bal_coins);
        inrText = card.findViewById(R.id.bal_inr);

        // Test buttons: prove the top coin pill updates live from any screen.
        card.findViewById(R.id.btn_add_test).setOnClickListener(
                v -> MockRepository.get().addCoins(100));
        card.findViewById(R.id.btn_remove_test).setOnClickListener(v -> {
            if (!MockRepository.get().deductCoins(100)) {
                Snackbar.make(v, R.string.balance_not_enough, Snackbar.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        MockRepository repo = MockRepository.get();
        repo.addListener(listener);
        refreshBalance(repo.getCoins());
    }

    @Override
    public void onStop() {
        MockRepository.get().removeListener(listener);
        super.onStop();
    }

    private void refreshBalance(int coins) {
        if (coinsText == null || inrText == null) return;
        coinsText.setText(CoinFormat.coins(coins));
        inrText.setText(getString(R.string.balance_equals, CoinFormat.inr(coins)));
    }
}
