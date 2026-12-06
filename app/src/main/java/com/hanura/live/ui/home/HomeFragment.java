package com.hanura.live.ui.home;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.fragment.app.Fragment;

import com.hanura.live.MainActivity;
import com.hanura.live.R;
import com.hanura.live.data.mock.MockRepository;
import com.hanura.live.data.model.CheckInState;
import com.hanura.live.ui.common.Anim;
import com.hanura.live.ui.common.MockAdDialog;
import com.hanura.live.ui.common.Msg;

import java.util.Locale;

/** Daily hub wired to live Supabase RPCs (Secret Code, Daily Check-in, 2x Boost). */
public class HomeFragment extends Fragment {

    private static final int CODE_WINDOW_SECONDS = 300;
    private static final int TAB_ARENA = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final MockRepository.Listener repoListener = new MockRepository.Listener() {
        @Override
        public void onProgressChanged() {
            if (isAdded() && getView() != null) renderCheckIn();
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            secondsLeft = secondsLeft <= 0 ? CODE_WINDOW_SECONDS : secondsLeft - 1;
            renderTimer();
            handler.postDelayed(this, 1000);
        }
    };

    private MockRepository repo;
    private int secondsLeft = 272;
    private ObjectAnimator dotPulse;
    private boolean codeBusy;
    private boolean checkInBusy;

    private View liveDot;
    private TextView timerText;
    private EditText codeInput;
    private TextView codeError;
    private View codeSuccess;
    private TextView codeSuccessText;
    private AppCompatButton claimBtn;

    private TextView streakText;
    private TextView checkInHelp;
    private LinearLayout streakRow;
    private AppCompatButton checkInBtn;
    private View boostRow;
    private AppCompatButton boostBtn;
    private TextView boostHelp;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_home, container, false);
        repo = MockRepository.get();

        liveDot = root.findViewById(R.id.live_dot);
        timerText = root.findViewById(R.id.code_timer);
        codeInput = root.findViewById(R.id.code_input);
        codeError = root.findViewById(R.id.code_error);
        codeSuccess = root.findViewById(R.id.code_success);
        codeSuccessText = root.findViewById(R.id.code_success_text);
        claimBtn = root.findViewById(R.id.btn_claim);

        streakText = root.findViewById(R.id.streak_text);
        checkInHelp = root.findViewById(R.id.checkin_help);
        streakRow = root.findViewById(R.id.streak_row);
        checkInBtn = root.findViewById(R.id.btn_checkin);
        boostRow = root.findViewById(R.id.boost_row);
        boostBtn = root.findViewById(R.id.btn_boost);
        boostHelp = root.findViewById(R.id.boost_help);

        codeInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (codeInput.isActivated()) clearCodeError();
                if (codeSuccess.getVisibility() == View.VISIBLE && s.length() > 0) {
                    codeSuccess.setVisibility(View.GONE);
                }
            }
        });
        codeInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                onClaimCode();
                return true;
            }
            return false;
        });
        claimBtn.setOnClickListener(v -> onClaimCode());
        checkInBtn.setOnClickListener(v -> onCheckIn());
        boostBtn.setOnClickListener(v -> onBoost());

        root.findViewById(R.id.quick_quiz).setOnClickListener(v -> goToArena());
        root.findViewById(R.id.quick_giveaway).setOnClickListener(v -> goToArena());

        renderTimer();
        renderCheckIn();
        return root;
    }

    @Override
    public void onStart() {
        super.onStart();
        repo.addListener(repoListener);
        renderCheckIn();

        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000);

        dotPulse = ObjectAnimator.ofFloat(liveDot, View.ALPHA, 1f, 0.3f);
        dotPulse.setDuration(900);
        dotPulse.setRepeatMode(ValueAnimator.REVERSE);
        dotPulse.setRepeatCount(ValueAnimator.INFINITE);
        dotPulse.start();
    }

    @Override
    public void onStop() {
        handler.removeCallbacks(tick);
        repo.removeListener(repoListener);
        if (dotPulse != null) {
            dotPulse.cancel();
            dotPulse = null;
        }
        if (liveDot != null) liveDot.setAlpha(1f);
        super.onStop();
    }

    // ------------------------------------------------------------ Secret code (live)

    private void renderTimer() {
        if (timerText != null) {
            timerText.setText(String.format(Locale.US, "%02d:%02d", secondsLeft / 60, secondsLeft % 60));
        }
    }

    private void onClaimCode() {
        if (codeBusy) return;
        String input = codeInput.getText().toString().trim();
        if (input.isEmpty()) {
            showCodeError(getString(R.string.code_error_empty));
            return;
        }
        hideKeyboard();
        clearCodeError();
        codeSuccess.setVisibility(View.GONE);
        codeBusy = true;
        claimBtn.setEnabled(false);

        repo.redeemSecretCodeLive(input, new MockRepository.ActionCallback() {
            @Override
            public void onSuccess(int reward, int newBalance) {
                if (!isAdded() || getView() == null) return;
                codeBusy = false;
                claimBtn.setEnabled(true);
                codeInput.setText("");
                codeSuccessText.setText(getString(R.string.code_success, reward));
                codeSuccess.setVisibility(View.VISIBLE);
                claimBtn.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            }

            @Override
            public void onError(String message) {
                if (!isAdded() || getView() == null) return;
                codeBusy = false;
                claimBtn.setEnabled(true);
                showCodeError(message);
            }
        });
    }

    private void showCodeError(String message) {
        codeInput.setActivated(true);
        codeError.setText(message);
        codeError.setVisibility(View.VISIBLE);
        Anim.shake(codeInput);
    }

    private void clearCodeError() {
        codeInput.setActivated(false);
        codeError.setVisibility(View.GONE);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager)
                requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(codeInput.getWindowToken(), 0);
    }

    // ------------------------------------------------------------ Daily check-in (live)

    private void renderCheckIn() {
        CheckInState s = repo.getCheckInState();

        streakText.setText(getString(R.string.streak_pill, s.cycleDay));
        buildStreakRow(s);

        if (s.claimedToday) {
            int nextDay = s.cycleDay % 7 + 1;
            checkInHelp.setText(getString(R.string.checkin_help_done,
                    nextDay, MockRepository.rewardForDay(nextDay)));
            checkInBtn.setEnabled(false);
            checkInBtn.setText(R.string.checkin_done_button);

            boostRow.setVisibility(View.VISIBLE);
            if (s.boostedToday) {
                boostBtn.setEnabled(false);
                boostBtn.setText(R.string.boost_claimed);
                boostHelp.setText(R.string.boost_help_used);
            } else {
                boostBtn.setEnabled(!checkInBusy);
                boostBtn.setText(getString(R.string.boost_button, s.todayReward));
                boostHelp.setText(getString(R.string.boost_help, s.todayReward * 2));
            }
        } else {
            checkInHelp.setText(R.string.checkin_help_open);
            checkInBtn.setEnabled(!checkInBusy);
            checkInBtn.setText(getString(R.string.checkin_button, s.todayReward));
            boostRow.setVisibility(View.GONE);
        }
    }

    private void buildStreakRow(CheckInState s) {
        streakRow.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int day = 1; day <= 7; day++) {
            View cell = inflater.inflate(R.layout.item_streak_day, streakRow, false);
            TextView label = cell.findViewById(R.id.sd_label);
            View tile = cell.findViewById(R.id.sd_tile);
            TextView amount = cell.findViewById(R.id.sd_amount);
            ImageView check = cell.findViewById(R.id.sd_check);

            boolean isToday = day == s.cycleDay;
            boolean done = day < s.cycleDay || (isToday && s.claimedToday);

            label.setText(getString(R.string.streak_day_short, day));
            label.setTextColor(requireContext().getColor(isToday ? R.color.lime : R.color.text_secondary));

            if (isToday) {
                tile.setBackgroundResource(done ? R.drawable.bg_streak_today_done : R.drawable.bg_streak_today);
            } else {
                tile.setBackgroundResource(done ? R.drawable.bg_streak_done : R.drawable.bg_inset);
            }

            check.setVisibility(done ? View.VISIBLE : View.GONE);
            amount.setVisibility(done ? View.GONE : View.VISIBLE);
            amount.setText(String.valueOf(MockRepository.rewardForDay(day)));

            streakRow.addView(cell);
        }
    }

    private void onCheckIn() {
        CheckInState before = repo.getCheckInState();
        if (before.claimedToday || checkInBusy) return;
        checkInBusy = true;
        checkInBtn.setEnabled(false);

        repo.claimDailyCheckInLive(new MockRepository.ActionCallback() {
            @Override
            public void onSuccess(int reward, int newBalance) {
                if (!isAdded() || getView() == null) return;
                checkInBusy = false;
                renderCheckIn();
                checkInBtn.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                Msg.show(requireView(), getString(R.string.checkin_done_msg, before.cycleDay, reward));
            }

            @Override
            public void onError(String message) {
                if (!isAdded() || getView() == null) return;
                checkInBusy = false;
                renderCheckIn();
                Msg.show(requireView(), message);
            }
        });
    }

    private void onBoost() {
        CheckInState s = repo.getCheckInState();
        if (!s.claimedToday || s.boostedToday || checkInBusy) return;

        MockAdDialog.show(requireActivity(), () -> {
            if (!isAdded() || getView() == null) return;
            checkInBusy = true;
            boostBtn.setEnabled(false);

            repo.claimCheckInBoostLive(new MockRepository.ActionCallback() {
                @Override
                public void onSuccess(int reward, int newBalance) {
                    if (!isAdded() || getView() == null) return;
                    checkInBusy = false;
                    renderCheckIn();
                    Msg.show(requireView(), getString(R.string.boost_done_msg, reward));
                }

                @Override
                public void onError(String message) {
                    if (!isAdded() || getView() == null) return;
                    checkInBusy = false;
                    renderCheckIn();
                    Msg.show(requireView(), message);
                }
            });
        });
    }

    private void goToArena() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).selectTab(TAB_ARENA);
        }
    }
}
