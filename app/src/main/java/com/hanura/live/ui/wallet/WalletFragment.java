package com.hanura.live.ui.wallet;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.hanura.live.R;
import com.hanura.live.data.mock.MockRepository;
import com.hanura.live.data.model.Transaction;
import com.hanura.live.data.model.User;
import com.hanura.live.data.model.Withdrawal;
import com.hanura.live.ui.common.Anim;
import com.hanura.live.ui.common.Msg;
import com.hanura.live.ui.common.UiRows;
import com.hanura.live.util.CoinFormat;
import com.hanura.live.util.TimeFormat;

import java.util.List;

/** Wallet tab: live balance, Google Play (Rs 10/30/50) & UPI (min Rs 100) withdraw, History. */
public class WalletFragment extends Fragment {

    private static final int[] PLAY_RUPEES = {10, 30, 50};
    private static final int[] PLAY_COINS = {1000, 3000, 5000};
    private static final int[] UPI_RUPEES = {100, 200, 500};
    private static final int[] UPI_COINS = {10000, 20000, 50000};

    private MockRepository repo;
    private Withdrawal.Method selectedMethod = Withdrawal.Method.PLAY_CODE;
    private int selectedAmountIdx = 0;
    private boolean showWithdrawals = true;

    private TextView wdCoins, wdInr;
    private TextView tabPlay, tabUpi, wdMethodHelp, wdShortfall;
    private final View[] amtTiles = new View[3];
    private final TextView[] amtInrTexts = new TextView[3];
    private final TextView[] amtCoinTexts = new TextView[3];
    private View upiInputGroup;
    private EditText upiInput;
    private TextView upiError;
    private AppCompatButton btnWithdraw;

    private TextView histTabWd, histTabTx;
    private LinearLayout histCard;
    private TextView acctName, acctEmail;

    private final MockRepository.Listener repoListener = new MockRepository.Listener() {
        @Override
        public void onBalanceChanged(int coins) {
            if (isAdded() && getView() != null) {
                refreshBalance(coins);
                refreshWithdrawCta();
            }
        }

        @Override
        public void onProgressChanged() {
            if (isAdded() && getView() != null) {
                refreshBalance(repo.getCoins());
                refreshWithdrawCta();
                renderHistory();
            }
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_wallet, container, false);
        repo = MockRepository.get();

        wdCoins = root.findViewById(R.id.wd_coins);
        wdInr = root.findViewById(R.id.wd_inr);

        // Hidden demo helper: long-press "Available balance" label to add +5,000 coins for UPI testing.
        root.findViewById(R.id.wd_balance_label).setOnLongClickListener(v -> {
            repo.credit(Transaction.Type.BONUS, "Demo test coins", 5000);
            Msg.show(v, R.string.wd_demo_coins);
            return true;
        });

        tabPlay = root.findViewById(R.id.tab_play);
        tabUpi = root.findViewById(R.id.tab_upi);
        wdMethodHelp = root.findViewById(R.id.wd_method_help);
        wdShortfall = root.findViewById(R.id.wd_shortfall);

        amtTiles[0] = root.findViewById(R.id.amt_tile_0);
        amtTiles[1] = root.findViewById(R.id.amt_tile_1);
        amtTiles[2] = root.findViewById(R.id.amt_tile_2);
        amtInrTexts[0] = root.findViewById(R.id.amt_inr_0);
        amtInrTexts[1] = root.findViewById(R.id.amt_inr_1);
        amtInrTexts[2] = root.findViewById(R.id.amt_inr_2);
        amtCoinTexts[0] = root.findViewById(R.id.amt_coins_0);
        amtCoinTexts[1] = root.findViewById(R.id.amt_coins_1);
        amtCoinTexts[2] = root.findViewById(R.id.amt_coins_2);

        upiInputGroup = root.findViewById(R.id.upi_input_group);
        upiInput = root.findViewById(R.id.upi_input);
        upiError = root.findViewById(R.id.upi_error);
        btnWithdraw = root.findViewById(R.id.btn_withdraw);

        histTabWd = root.findViewById(R.id.hist_tab_wd);
        histTabTx = root.findViewById(R.id.hist_tab_tx);
        histCard = root.findViewById(R.id.hist_card);

        acctName = root.findViewById(R.id.acct_name);
        acctEmail = root.findViewById(R.id.acct_email);

        tabPlay.setOnClickListener(v -> selectMethod(Withdrawal.Method.PLAY_CODE));
        tabUpi.setOnClickListener(v -> selectMethod(Withdrawal.Method.UPI));

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            amtTiles[i].setOnClickListener(v -> {
                selectedAmountIdx = idx;
                refreshAmountTiles();
                refreshWithdrawCta();
            });
        }

        upiInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (upiInput.isActivated()) {
                    upiInput.setActivated(false);
                    upiError.setVisibility(View.GONE);
                }
            }
        });

        btnWithdraw.setOnClickListener(v -> onWithdrawTap());

        histTabWd.setOnClickListener(v -> {
            showWithdrawals = true;
            renderHistoryTabs();
            renderHistory();
        });
        histTabTx.setOnClickListener(v -> {
            showWithdrawals = false;
            renderHistoryTabs();
            renderHistory();
        });

        root.findViewById(R.id.btn_sign_out).setOnClickListener(v -> repo.signOut());

        User u = repo.getUser();
        if (u != null) {
            acctName.setText(u.getName());
            acctEmail.setText(u.getEmail());
        }

        selectMethod(Withdrawal.Method.PLAY_CODE);
        renderHistoryTabs();
        refreshBalance(repo.getCoins());
        renderHistory();
        return root;
    }

    @Override
    public void onStart() {
        super.onStart();
        repo.addListener(repoListener);
        refreshBalance(repo.getCoins());
        refreshWithdrawCta();
        renderHistory();
    }

    @Override
    public void onStop() {
        repo.removeListener(repoListener);
        super.onStop();
    }

    // ------------------------------------------------------------ Balance + Withdraw UI

    private void refreshBalance(int coins) {
        wdCoins.setText(CoinFormat.coins(coins));
        wdInr.setText(getString(R.string.balance_equals, CoinFormat.inr(coins)));
    }

    private void selectMethod(Withdrawal.Method method) {
        selectedMethod = method;
        selectedAmountIdx = 0;
        boolean isPlay = method == Withdrawal.Method.PLAY_CODE;
        tabPlay.setSelected(isPlay);
        tabUpi.setSelected(!isPlay);
        wdMethodHelp.setText(isPlay ? R.string.wd_play_help : R.string.wd_upi_help);
        upiInputGroup.setVisibility(isPlay ? View.GONE : View.VISIBLE);
        upiInput.setActivated(false);
        upiError.setVisibility(View.GONE);
        refreshAmountTiles();
        refreshWithdrawCta();
    }

    private void refreshAmountTiles() {
        int[] rupees = selectedMethod == Withdrawal.Method.PLAY_CODE ? PLAY_RUPEES : UPI_RUPEES;
        int[] coins = selectedMethod == Withdrawal.Method.PLAY_CODE ? PLAY_COINS : UPI_COINS;
        for (int i = 0; i < 3; i++) {
            amtTiles[i].setSelected(i == selectedAmountIdx);
            amtInrTexts[i].setText("\u20B9" + rupees[i]);
            amtCoinTexts[i].setText(getString(R.string.wd_coins_cost, CoinFormat.coins(coins[i])));
        }
    }

    private void refreshWithdrawCta() {
        int[] rupees = selectedMethod == Withdrawal.Method.PLAY_CODE ? PLAY_RUPEES : UPI_RUPEES;
        int[] coins = selectedMethod == Withdrawal.Method.PLAY_CODE ? PLAY_COINS : UPI_COINS;
        int rs = rupees[selectedAmountIdx];
        int cost = coins[selectedAmountIdx];
        int balance = repo.getCoins();

        btnWithdraw.setText(selectedMethod == Withdrawal.Method.PLAY_CODE
                ? getString(R.string.wd_cta_play, rs)
                : getString(R.string.wd_cta_upi, rs));

        boolean enough = balance >= cost;
        btnWithdraw.setEnabled(enough);
        if (enough) {
            wdShortfall.setVisibility(View.GONE);
        } else {
            wdShortfall.setVisibility(View.VISIBLE);
            wdShortfall.setText(getString(R.string.wd_need_more,
                    CoinFormat.coins(cost - balance), rs));
        }
    }

    private void onWithdrawTap() {
        int[] rupees = selectedMethod == Withdrawal.Method.PLAY_CODE ? PLAY_RUPEES : UPI_RUPEES;
        int[] coins = selectedMethod == Withdrawal.Method.PLAY_CODE ? PLAY_COINS : UPI_COINS;
        int rs = rupees[selectedAmountIdx];
        int cost = coins[selectedAmountIdx];

        if (repo.getCoins() < cost) {
            Msg.show(requireView(), R.string.balance_not_enough);
            return;
        }

        String destination;
        if (selectedMethod == Withdrawal.Method.UPI) {
            destination = upiInput.getText().toString().trim();
            if (!isValidUpi(destination)) {
                upiInput.setActivated(true);
                upiError.setVisibility(View.VISIBLE);
                Anim.shake(upiInput);
                return;
            }
        } else {
            User u = repo.getUser();
            destination = u == null ? "fan@example.com" : u.getEmail();
        }

        showConfirmSheet(selectedMethod, rs, cost, destination);
    }

    private static boolean isValidUpi(String upi) {
        if (upi == null || upi.contains(" ")) return false;
        int at = upi.indexOf('@');
        return at >= 2 && at == upi.lastIndexOf('@') && upi.length() - at >= 3;
    }

    private void showConfirmSheet(Withdrawal.Method method, int rs, int cost, String dest) {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.sheet_confirm_withdraw, null, false);

        ImageView icon = v.findViewById(R.id.sheet_icon);
        icon.setImageResource(method == Withdrawal.Method.PLAY_CODE ? R.drawable.ic_gift : R.drawable.ic_bank);

        String rewardLabel = (method == Withdrawal.Method.PLAY_CODE ? "Google Play \u20B9" : "UPI \u20B9") + rs;
        ((TextView) v.findViewById(R.id.sheet_reward)).setText(rewardLabel);
        ((TextView) v.findViewById(R.id.sheet_dest)).setText(dest);
        ((TextView) v.findViewById(R.id.sheet_cost)).setText("-" + CoinFormat.coins(cost) + " coins");
        ((TextView) v.findViewById(R.id.sheet_after)).setText(
                CoinFormat.coins(Math.max(0, repo.getCoins() - cost)) + " coins");

        v.findViewById(R.id.btn_sheet_confirm).setOnClickListener(btn -> {
            if (repo.submitWithdrawal(method, rs, cost, dest)) {
                sheet.dismiss();
                if (method == Withdrawal.Method.UPI) upiInput.setText("");
                showWithdrawals = true;
                renderHistoryTabs();
                renderHistory();
                btnWithdraw.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                Msg.show(requireView(), R.string.wd_submitted_msg);
            } else {
                sheet.dismiss();
                Msg.show(requireView(), R.string.balance_not_enough);
            }
        });
        v.findViewById(R.id.btn_sheet_cancel).setOnClickListener(btn -> sheet.dismiss());

        sheet.setContentView(v);
        sheet.show();
    }

    // ------------------------------------------------------------ History UI

    private void renderHistoryTabs() {
        histTabWd.setSelected(showWithdrawals);
        histTabTx.setSelected(!showWithdrawals);
    }

    private void renderHistory() {
        histCard.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());

        if (showWithdrawals) {
            List<Withdrawal> list = repo.getWithdrawals();
            if (list.isEmpty()) {
                addEmptyHistoryText(R.string.hist_empty_wd);
                return;
            }
            for (Withdrawal w : list) {
                UiRows.addDividerIfNeeded(histCard);
                View row = inflater.inflate(R.layout.item_withdrawal_row, histCard, false);

                boolean isPlay = w.getMethod() == Withdrawal.Method.PLAY_CODE;
                ((ImageView) row.findViewById(R.id.wd_row_icon)).setImageResource(
                        isPlay ? R.drawable.ic_gift : R.drawable.ic_bank);
                ((TextView) row.findViewById(R.id.wd_row_title)).setText(
                        (isPlay ? "Google Play \u20B9" : "UPI \u20B9") + w.getRupees());
                ((TextView) row.findViewById(R.id.wd_row_sub)).setText(
                        w.getDestination() + " • " + TimeFormat.relative(w.getTimestamp()));
                ((TextView) row.findViewById(R.id.wd_row_coins)).setText(
                        "-" + CoinFormat.coins(w.getCoins()));

                TextView status = row.findViewById(R.id.wd_row_status);
                applyStatusBadge(status, w.getStatus());

                View codeBox = row.findViewById(R.id.wd_code_box);
                if (w.getStatus() == Withdrawal.Status.PAID
                        && w.getDeliveredCode() != null && !w.getDeliveredCode().isEmpty()) {
                    codeBox.setVisibility(View.VISIBLE);
                    ((TextView) row.findViewById(R.id.wd_code_text)).setText(w.getDeliveredCode());
                    row.findViewById(R.id.wd_code_copy).setOnClickListener(v -> copyCode(w.getDeliveredCode()));
                } else {
                    codeBox.setVisibility(View.GONE);
                }
                histCard.addView(row);
            }
        } else {
            List<Transaction> txns = repo.getTransactions();
            if (txns.isEmpty()) {
                addEmptyHistoryText(R.string.hist_empty_tx);
                return;
            }
            int limit = Math.min(txns.size(), 30);
            int gold = ContextCompat.getColor(requireContext(), R.color.gold);
            int secondary = ContextCompat.getColor(requireContext(), R.color.text_secondary);

            for (int i = 0; i < limit; i++) {
                Transaction t = txns.get(i);
                UiRows.addDividerIfNeeded(histCard);
                View row = inflater.inflate(R.layout.item_txn_row, histCard, false);
                ((TextView) row.findViewById(R.id.tx_title)).setText(t.getTitle());
                ((TextView) row.findViewById(R.id.tx_time)).setText(TimeFormat.relative(t.getTimestamp()));

                TextView amt = row.findViewById(R.id.tx_amount);
                String prefix = t.isCredit() ? "+" : "-";
                amt.setText(prefix + CoinFormat.coins(Math.abs(t.getAmount())));
                amt.setTextColor(t.isCredit() ? gold : secondary);
                histCard.addView(row);
            }
        }
    }

    private void applyStatusBadge(TextView badge, Withdrawal.Status status) {
        switch (status) {
            case PAID:
                badge.setText(R.string.hist_status_paid);
                badge.setBackgroundResource(R.drawable.bg_badge_lime_outline);
                badge.setTextColor(ContextCompat.getColor(requireContext(), R.color.lime));
                break;
            case REJECTED:
                badge.setText(R.string.hist_status_rejected);
                badge.setBackgroundResource(R.drawable.bg_badge_error);
                badge.setTextColor(ContextCompat.getColor(requireContext(), R.color.error));
                break;
            default:
                badge.setText(R.string.hist_status_pending);
                badge.setBackgroundResource(R.drawable.bg_badge_neutral);
                badge.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
        }
    }

    private void addEmptyHistoryText(int textRes) {
        TextView tv = new TextView(requireContext());
        tv.setText(textRes);
        tv.setTextAppearance(R.style.TextAppearance_Hanura_Body_Secondary);
        int pad = getResources().getDimensionPixelSize(R.dimen.space_md);
        tv.setPadding(0, pad, 0, pad);
        histCard.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void copyCode(String code) {
        ClipboardManager cm = (ClipboardManager)
                requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Google Play Redeem Code", code));
            Msg.show(requireView(), R.string.hist_code_copied);
        }
    }
}
