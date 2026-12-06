package com.hanura.live.ui.earn;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.hanura.live.R;
import com.hanura.live.data.mock.MockRepository;
import com.hanura.live.data.model.OfferProvider;
import com.hanura.live.data.model.ReferralStats;
import com.hanura.live.data.model.Task;
import com.hanura.live.data.model.User;
import com.hanura.live.ui.common.Msg;
import com.hanura.live.ui.common.UiRows;
import com.hanura.live.util.CoinFormat;
import com.hanura.live.util.CustomTabs;

import java.util.List;

/** Earning hub wired to live Supabase offer_providers, tasks & claim_task RPC. */
public class EarnFragment extends Fragment {

    private MockRepository repo;
    private LinearLayout offersCard;
    private LinearLayout tasksCard;
    private TextView referCodeText;
    private TextView referStatsText;

    private final MockRepository.Listener repoListener = new MockRepository.Listener() {
        @Override
        public void onProgressChanged() {
            if (isAdded() && getView() != null) {
                renderOffers();
                renderTasks();
                renderRefer();
            }
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_earn, container, false);
        repo = MockRepository.get();

        offersCard = root.findViewById(R.id.offers_card);
        tasksCard = root.findViewById(R.id.tasks_card);
        referCodeText = root.findViewById(R.id.refer_code);
        referStatsText = root.findViewById(R.id.refer_stats);

        root.findViewById(R.id.btn_copy).setOnClickListener(v -> {
            User user = repo.getUser();
            String code = user == null ? "HANURA" : user.getReferralCode();
            ClipboardManager cm = (ClipboardManager)
                    requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Hanura referral code", code));
                Msg.show(requireView(), R.string.refer_copied);
            }
        });

        root.findViewById(R.id.btn_share).setOnClickListener(v -> {
            User user = repo.getUser();
            String code = user == null ? "HANURA" : user.getReferralCode();
            String text = getString(R.string.refer_invite_text, code, repo.getAppConfig().downloadUrl);
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, getString(R.string.refer_share_title)));
        });

        renderOffers();
        renderTasks();
        renderRefer();
        return root;
    }

    @Override
    public void onStart() {
        super.onStart();
        repo.addListener(repoListener);
        renderOffers();
        renderTasks();
        renderRefer();
    }

    @Override
    public void onStop() {
        repo.removeListener(repoListener);
        super.onStop();
    }

    private void renderOffers() {
        offersCard.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        List<OfferProvider> list = repo.getOfferProviders();
        if (list.isEmpty()) {
            addEmptyNote(offersCard, "Loading offers…");
            return;
        }
        for (OfferProvider p : list) {
            UiRows.addDividerIfNeeded(offersCard);
            View row = inflater.inflate(R.layout.item_offer_row, offersCard, false);

            ((ImageView) row.findViewById(R.id.offer_icon)).setImageResource(offerIcon(p.getId()));
            ((TextView) row.findViewById(R.id.offer_name)).setText(p.getName());
            ((TextView) row.findViewById(R.id.offer_desc)).setText(p.getDescription());
            ((TextView) row.findViewById(R.id.offer_badge)).setText(p.getRewardRange());

            row.setOnClickListener(v -> {
                if (!CustomTabs.open(requireContext(), repo.buildOfferUrl(p))) {
                    Msg.show(requireView(), R.string.no_browser);
                }
            });
            offersCard.addView(row);
        }
    }

    @DrawableRes
    private static int offerIcon(String id) {
        switch (id) {
            case "timewall": return R.drawable.ic_timer;
            case "cpx": return R.drawable.ic_check;
            default: return R.drawable.ic_gift;
        }
    }

    private void renderTasks() {
        tasksCard.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        List<Task> list = repo.getTasks();
        if (list.isEmpty()) {
            addEmptyNote(tasksCard, "Loading tasks…");
            return;
        }
        for (Task t : list) {
            UiRows.addDividerIfNeeded(tasksCard);
            View row = inflater.inflate(R.layout.item_task_row, tasksCard, false);

            ((ImageView) row.findViewById(R.id.task_icon)).setImageResource(taskIcon(t.getId()));
            ((TextView) row.findViewById(R.id.task_title)).setText(t.getTitle());
            ((TextView) row.findViewById(R.id.task_desc)).setText(t.getDescription());
            ((TextView) row.findViewById(R.id.task_reward)).setText("+" + t.getReward() + " coins");

            bindTaskRow(row, t);
            tasksCard.addView(row);
        }
    }

    @DrawableRes
    private static int taskIcon(String id) {
        switch (id) {
            case "yt_subscribe": return R.drawable.ic_live;
            case "tg_join": return R.drawable.ic_share;
            case "ig_follow": return R.drawable.ic_heart;
            default: return R.drawable.ic_timer;
        }
    }

    private void bindTaskRow(View row, Task task) {
        View start = row.findViewById(R.id.task_start);
        View claim = row.findViewById(R.id.task_claim);
        View done = row.findViewById(R.id.task_done);

        MockRepository.TaskState state = repo.getTaskState(task.getId());
        start.setVisibility(state == MockRepository.TaskState.NOT_STARTED ? View.VISIBLE : View.GONE);
        claim.setVisibility(state == MockRepository.TaskState.STARTED ? View.VISIBLE : View.GONE);
        done.setVisibility(state == MockRepository.TaskState.COMPLETED ? View.VISIBLE : View.GONE);
        claim.setEnabled(true);

        start.setOnClickListener(v -> {
            if (CustomTabs.open(requireContext(), task.getUrl())) {
                repo.startTask(task.getId());
                bindTaskRow(row, task);
            } else {
                Msg.show(requireView(), R.string.no_browser);
            }
        });

        claim.setOnClickListener(v -> {
            claim.setEnabled(false);
            repo.claimTaskLive(task.getId(), new MockRepository.ActionCallback() {
                @Override
                public void onSuccess(int reward, int newBalance) {
                    if (!isAdded() || getView() == null) return;
                    bindTaskRow(row, task);
                    Msg.show(requireView(), getString(R.string.task_claim_ok, reward));
                }

                @Override
                public void onError(String message) {
                    if (!isAdded() || getView() == null) return;
                    claim.setEnabled(true);
                    Msg.show(requireView(), message);
                }
            });
        });
    }

    private void renderRefer() {
        User user = repo.getUser();
        String code = user == null ? "HANURA" : user.getReferralCode();
        referCodeText.setText(code);

        ReferralStats stats = repo.getReferralStats();
        referStatsText.setText(getString(R.string.refer_stats,
                stats.invited, CoinFormat.coins(stats.earnedCoins)));
    }

    private void addEmptyNote(LinearLayout parent, String text) {
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTextAppearance(R.style.TextAppearance_Hanura_Body_Secondary);
        int pad = getResources().getDimensionPixelSize(R.dimen.space_md);
        tv.setPadding(0, pad, 0, pad);
        parent.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
