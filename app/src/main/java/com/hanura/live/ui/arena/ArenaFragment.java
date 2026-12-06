package com.hanura.live.ui.arena;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.hanura.live.R;
import com.hanura.live.data.mock.MockRepository;
import com.hanura.live.data.model.GiveawayInfo;
import com.hanura.live.data.model.QuizQuestion;
import com.hanura.live.ui.common.Anim;
import com.hanura.live.ui.common.MockAdDialog;
import com.hanura.live.ui.common.Msg;
import com.hanura.live.util.CoinFormat;

import java.util.List;
import java.util.Locale;

/** Arena tab wired to live Supabase complete_daily_quiz & enter_giveaway RPCs. */
public class ArenaFragment extends Fragment {

    private static final String[] LETTERS = {"A", "B", "C", "D"};
    private static final int START_LIVES = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final MockRepository.Listener repoListener = new MockRepository.Listener() {
        @Override
        public void onProgressChanged() {
            if (isAdded() && getView() != null) {
                if (!playing && !outOfLives) renderQuizState();
                renderGiveaway();
            }
        }
    };

    private int gwSecondsLeft = 22462;
    private final Runnable gwTick = new Runnable() {
        @Override
        public void run() {
            gwSecondsLeft = gwSecondsLeft <= 0 ? 86400 : gwSecondsLeft - 1;
            renderGiveawayTimer();
            handler.postDelayed(this, 1000);
        }
    };

    private MockRepository repo;
    private String selectedGame = "bgmi";
    private List<QuizQuestion> activeQuestions;
    private boolean playing;
    private boolean outOfLives;
    private boolean answeringLocked;
    private boolean extraLifeUsed;
    private boolean quizSubmitting;
    private boolean gwBusy;
    private int currentIndex;
    private int lives;
    private int correctCount;

    private TextView chipBgmi, chipFf, chipHcr;
    private View quizIdleGroup, quizPlayGroup, quizOutGroup, quizDoneGroup;
    private TextView quizQCounter, quizLiveCoins, quizQuestionText, quizDoneScoreText;
    private ImageView heart1, heart2;
    private ProgressBar quizProgressBar;
    private LinearLayout quizOptionsContainer;
    private View extraLifeRow;
    private AppCompatButton btnQuizCollect;

    private TextView gwTimer, gwMeta, gwUserTickets;
    private AppCompatButton btnGwEnter, btnGwFree;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_arena, container, false);
        repo = MockRepository.get();

        chipBgmi = root.findViewById(R.id.chip_bgmi);
        chipFf = root.findViewById(R.id.chip_ff);
        chipHcr = root.findViewById(R.id.chip_hcr);

        quizIdleGroup = root.findViewById(R.id.quiz_idle_group);
        quizPlayGroup = root.findViewById(R.id.quiz_play_group);
        quizOutGroup = root.findViewById(R.id.quiz_out_group);
        quizDoneGroup = root.findViewById(R.id.quiz_done_group);

        quizQCounter = root.findViewById(R.id.quiz_q_counter);
        quizLiveCoins = root.findViewById(R.id.quiz_live_coins);
        quizQuestionText = root.findViewById(R.id.quiz_question_text);
        quizDoneScoreText = root.findViewById(R.id.quiz_done_score_text);
        heart1 = root.findViewById(R.id.quiz_heart_1);
        heart2 = root.findViewById(R.id.quiz_heart_2);
        quizProgressBar = root.findViewById(R.id.quiz_progress_bar);
        quizOptionsContainer = root.findViewById(R.id.quiz_options_container);
        extraLifeRow = root.findViewById(R.id.quiz_extra_life_row);
        btnQuizCollect = root.findViewById(R.id.btn_quiz_collect);

        gwTimer = root.findViewById(R.id.gw_timer);
        gwMeta = root.findViewById(R.id.gw_meta);
        gwUserTickets = root.findViewById(R.id.gw_user_tickets);
        btnGwEnter = root.findViewById(R.id.btn_gw_enter);
        btnGwFree = root.findViewById(R.id.btn_gw_free);

        chipBgmi.setOnClickListener(v -> selectGame("bgmi"));
        chipFf.setOnClickListener(v -> selectGame("ff"));
        chipHcr.setOnClickListener(v -> selectGame("hcr"));

        root.findViewById(R.id.btn_quiz_start).setOnClickListener(v -> startQuiz());
        root.findViewById(R.id.btn_extra_life).setOnClickListener(v -> onExtraLifeAd());
        btnQuizCollect.setOnClickListener(v -> finishQuiz());

        btnGwEnter.setOnClickListener(v -> onBuyGiveawayTicket());
        btnGwFree.setOnClickListener(v -> onFreeGiveawayTicketAd());

        updateGameChips();
        renderQuizState();
        renderGiveaway();
        renderGiveawayTimer();
        return root;
    }

    @Override
    public void onStart() {
        super.onStart();
        repo.addListener(repoListener);
        handler.removeCallbacks(gwTick);
        handler.postDelayed(gwTick, 1000);
        if (!playing && !outOfLives) renderQuizState();
        renderGiveaway();
    }

    @Override
    public void onStop() {
        handler.removeCallbacksAndMessages(null);
        repo.removeListener(repoListener);
        super.onStop();
    }

    // ------------------------------------------------------------ Quiz flow

    private void selectGame(String gameKey) {
        if (playing || outOfLives) return;
        selectedGame = gameKey;
        updateGameChips();
    }

    private void updateGameChips() {
        boolean locked = playing || outOfLives;
        chipBgmi.setSelected("bgmi".equals(selectedGame));
        chipFf.setSelected("ff".equals(selectedGame));
        chipHcr.setSelected("hcr".equals(selectedGame));
        chipBgmi.setEnabled(!locked);
        chipFf.setEnabled(!locked);
        chipHcr.setEnabled(!locked);
    }

    private void renderQuizState() {
        updateGameChips();
        if (repo.isQuizCompletedToday()) {
            quizIdleGroup.setVisibility(View.GONE);
            quizPlayGroup.setVisibility(View.GONE);
            quizOutGroup.setVisibility(View.GONE);
            quizDoneGroup.setVisibility(View.VISIBLE);
            int total = repo.getQuizQuestions(selectedGame).size();
            int score = repo.getQuizScoreToday();
            int reward = repo.getQuizRewardToday();
            if (reward > 0) {
                quizDoneScoreText.setText(getString(R.string.quiz_done_score, score, total, reward));
            } else {
                quizDoneScoreText.setText(getString(R.string.quiz_done_zero, total));
            }
        } else if (outOfLives) {
            quizIdleGroup.setVisibility(View.GONE);
            quizPlayGroup.setVisibility(View.GONE);
            quizOutGroup.setVisibility(View.VISIBLE);
            quizDoneGroup.setVisibility(View.GONE);
            extraLifeRow.setVisibility(extraLifeUsed ? View.GONE : View.VISIBLE);
            btnQuizCollect.setEnabled(!quizSubmitting);
            btnQuizCollect.setText(getString(R.string.quiz_finish_now,
                    correctCount * MockRepository.QUIZ_COINS_PER_RIGHT));
        } else if (playing) {
            quizIdleGroup.setVisibility(View.GONE);
            quizPlayGroup.setVisibility(View.VISIBLE);
            quizOutGroup.setVisibility(View.GONE);
            quizDoneGroup.setVisibility(View.GONE);
            renderCurrentQuestion();
        } else {
            quizIdleGroup.setVisibility(View.VISIBLE);
            quizPlayGroup.setVisibility(View.GONE);
            quizOutGroup.setVisibility(View.GONE);
            quizDoneGroup.setVisibility(View.GONE);
        }
    }

    private void startQuiz() {
        if (repo.isQuizCompletedToday()) return;
        activeQuestions = repo.getQuizQuestions(selectedGame);
        playing = true;
        outOfLives = false;
        answeringLocked = false;
        extraLifeUsed = false;
        quizSubmitting = false;
        currentIndex = 0;
        lives = START_LIVES;
        correctCount = 0;
        renderQuizState();
    }

    private void renderCurrentQuestion() {
        if (activeQuestions == null || currentIndex >= activeQuestions.size()) {
            finishQuiz();
            return;
        }
        QuizQuestion q = activeQuestions.get(currentIndex);
        int total = activeQuestions.size();

        quizQCounter.setText(getString(R.string.quiz_progress, currentIndex + 1, total));
        quizLiveCoins.setText(getString(R.string.quiz_earned_live,
                correctCount * MockRepository.QUIZ_COINS_PER_RIGHT));
        quizProgressBar.setMax(total);
        quizProgressBar.setProgress(currentIndex + 1);
        quizQuestionText.setText(q.getQuestion());

        int limeColor = ContextCompat.getColor(requireContext(), R.color.lime);
        int offColor = ContextCompat.getColor(requireContext(), R.color.hairline);
        heart1.setImageTintList(ColorStateList.valueOf(lives >= 1 ? limeColor : offColor));
        heart2.setImageTintList(ColorStateList.valueOf(lives >= 2 ? limeColor : offColor));

        quizOptionsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        String[] opts = q.getOptions();
        for (int i = 0; i < opts.length; i++) {
            final int optionIdx = i;
            View row = inflater.inflate(R.layout.item_quiz_option, quizOptionsContainer, false);
            ((TextView) row.findViewById(R.id.opt_letter)).setText(LETTERS[i]);
            ((TextView) row.findViewById(R.id.opt_text)).setText(opts[i]);
            row.setOnClickListener(v -> onAnswerSelected(row, optionIdx, q.getCorrectIndex()));
            quizOptionsContainer.addView(row);
        }
    }

    private void onAnswerSelected(View tappedRow, int chosenIdx, int correctIdx) {
        if (answeringLocked) return;
        answeringLocked = true;

        if (chosenIdx == correctIdx) {
            correctCount++;
            tappedRow.setBackgroundResource(R.drawable.bg_quiz_opt_correct);
            tappedRow.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        } else {
            lives = Math.max(0, lives - 1);
            tappedRow.setBackgroundResource(R.drawable.bg_quiz_opt_wrong);
            Anim.shake(tappedRow);
            View rightRow = quizOptionsContainer.getChildAt(correctIdx);
            if (rightRow != null) rightRow.setBackgroundResource(R.drawable.bg_quiz_opt_correct);
        }

        handler.postDelayed(() -> {
            if (!isAdded() || getView() == null) return;
            answeringLocked = false;
            currentIndex++;
            if (currentIndex >= activeQuestions.size()) {
                finishQuiz();
            } else if (lives <= 0) {
                playing = false;
                outOfLives = true;
                renderQuizState();
            } else {
                renderCurrentQuestion();
            }
        }, 750);
    }

    private void onExtraLifeAd() {
        if (extraLifeUsed) return;
        MockAdDialog.show(requireActivity(), () -> {
            if (!isAdded() || getView() == null) return;
            extraLifeUsed = true;
            lives = 1;
            outOfLives = false;
            playing = true;
            Msg.show(requireView(), R.string.quiz_life_restored);
            renderQuizState();
        });
    }

    private void finishQuiz() {
        if (quizSubmitting) return;
        quizSubmitting = true;
        btnQuizCollect.setEnabled(false);

        repo.completeQuizLive(selectedGame, correctCount, new MockRepository.ActionCallback() {
            @Override
            public void onSuccess(int reward, int newBalance) {
                if (!isAdded() || getView() == null) return;
                quizSubmitting = false;
                playing = false;
                outOfLives = false;
                renderQuizState();
                if (reward > 0) {
                    Msg.show(requireView(), getString(R.string.code_success, reward));
                }
            }

            @Override
            public void onError(String message) {
                if (!isAdded() || getView() == null) return;
                quizSubmitting = false;
                playing = false;
                outOfLives = false;
                renderQuizState();
                Msg.show(requireView(), message);
            }
        });
    }

    // ------------------------------------------------------------ Giveaway flow (live)

    private void renderGiveaway() {
        GiveawayInfo info = repo.getGiveawayInfo();
        gwMeta.setText(getString(R.string.gw_prize_meta, CoinFormat.coins(info.totalPoolTickets)));
        gwUserTickets.setText(getString(R.string.gw_your_tickets, info.userTickets));

        btnGwEnter.setEnabled(!gwBusy);
        btnGwFree.setEnabled(!gwBusy && !info.freeAdTicketUsed);
        btnGwFree.setText(info.freeAdTicketUsed ? R.string.gw_free_used : R.string.gw_free_btn);
    }

    private void renderGiveawayTimer() {
        if (gwTimer == null) return;
        int h = gwSecondsLeft / 3600;
        int m = (gwSecondsLeft % 3600) / 60;
        int s = gwSecondsLeft % 60;
        gwTimer.setText(String.format(Locale.US, "%02d:%02d:%02d", h, m, s));
    }

    private void onBuyGiveawayTicket() {
        if (gwBusy) return;
        if (repo.getCoins() < MockRepository.GIVEAWAY_TICKET_COST) {
            Msg.show(requireView(), R.string.gw_not_enough);
            return;
        }
        gwBusy = true;
        renderGiveaway();

        repo.enterGiveawayLive(false, new MockRepository.ActionCallback() {
            @Override
            public void onSuccess(int totalUserTickets, int newBalance) {
                if (!isAdded() || getView() == null) return;
                gwBusy = false;
                btnGwEnter.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                renderGiveaway();
                Msg.show(requireView(), getString(R.string.gw_entered_msg, totalUserTickets));
            }

            @Override
            public void onError(String message) {
                if (!isAdded() || getView() == null) return;
                gwBusy = false;
                renderGiveaway();
                Msg.show(requireView(), message);
            }
        });
    }

    private void onFreeGiveawayTicketAd() {
        if (gwBusy || repo.getGiveawayInfo().freeAdTicketUsed) return;
        MockAdDialog.show(requireActivity(), () -> {
            if (!isAdded() || getView() == null) return;
            gwBusy = true;
            renderGiveaway();

            repo.enterGiveawayLive(true, new MockRepository.ActionCallback() {
                @Override
                public void onSuccess(int totalUserTickets, int newBalance) {
                    if (!isAdded() || getView() == null) return;
                    gwBusy = false;
                    renderGiveaway();
                    Msg.show(requireView(), R.string.gw_free_msg);
                }

                @Override
                public void onError(String message) {
                    if (!isAdded() || getView() == null) return;
                    gwBusy = false;
                    renderGiveaway();
                    Msg.show(requireView(), message);
                }
            });
        });
    }
}
