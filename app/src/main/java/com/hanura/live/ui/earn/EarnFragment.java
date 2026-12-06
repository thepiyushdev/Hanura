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

/** Earning hub: offerwalls (Custom Tabs), special tasks, refer and earn. */
public class EarnFragment extends Fragment {

    private MockRepository repo;
    private LinearLayout tasksCard;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_earn, container, false);
        repo = MockRepository.get();

        buildOffers(inflater, root.<LinearLayout>findViewById(R.id.offers_card));
        tasksCard = root.findViewById(R.id.tasks_card);
        buildTasks(inflater);
        setupRefer(root);
        return root;
    }

    // ------------------------------------------------------------ offerwalls

    private void buildOffers(LayoutInflater inflater, LinearLayout card) {
        for (OfferProvider p : repo.getOfferProviders()) {
            UiRows.addDividerIfNeeded(card);
            View row = inflater.inflate(R.layout.item_offer_row, card, false);

            ((ImageView) row.findViewById(R.id.offer_icon)).setImageResource(offerIcon(p.getId()));
            ((TextView) row.findViewById(R.id.offer_name)).setText(p.getName());
            ((TextView) row.findViewById(R.id.offer_desc)).setText(p.getDescription());
            ((TextView) row.findViewById(R.id.offer_badge)).setText(p.getRewardRange());

            row.setOnClickListener(v -> {
                // Custom Tab only, never a WebView. Appends ?uid=<mockUserId>.
                if (!CustomTabs.open(requireContext(), repo.buildOfferUrl(p))) {
                    Msg.show(requireView(), R.string.no_browser);
                }
            });
            card.addView(row);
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

    // ------------------------------------------------------------ special tasks

    private void buildTasks(LayoutInflater inflater) {
        for (Task t : repo.getTasks()) {
            UiRows.addDividerIfNeeded(tasksCard);
            View row = inflater.inflate(R.layout.item_task_row, tasksCard, false);

            ((ImageView) row.findViewById(R.id.task_icon)).setImageResource(taskIcon(t.getId()));
            ((TextView) row.findViewById(R.id.task_title)).setText(t.getTitle());
            ((TextView) row.findViewById(R.id.task_desc)).setText(t.getDescription());
            ((TextView) row.findViewById(R.id.task_reward)).setText(
                    getString(R.string.task_claim_ok, t.getReward()));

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

    /** Start -> (opens link) -> Claim -> Done. */
    private void bindTaskRow(View row, Task task) {
        View start = row.findViewById(R.id.task_start);
        View claim = row.findViewById(R.id.task_claim);
        View done = row.findViewById(R.id.task_done);

        MockRepository.TaskState state = repo.getTaskState(task.getId());
        start.setVisibility(state == MockRepository.TaskState.NOT_STARTED ? View.VISIBLE : View.GONE);
        claim.setVisibility(state == MockRepository.TaskState.STARTED ? View.VISIBLE : View.GONE);
        done.setVisibility(state == MockRepository.TaskState.COMPLETED ? View.VISIBLE : View.GONE);

        start.setOnClickListener(v -> {
            if (CustomTabs.open(requireContext(), task.getUrl())) {
                repo.startTask(task.getId());
                bindTaskRow(row, task);
            } else {
                Msg.show(requireView(), R.string.no_browser);
            }
        });

        claim.setOnClickListener(v -> {
            switch (repo.claimTask(task.getId())) {
                case OK:
                    bindTaskRow(row, task);
                    Msg.show(requireView(), getString(R.string.task_claim_ok, task.getReward()));
                    break;
                case TOO_EARLY:
                    Msg.show(requireView(), R.string.task_too_early);
                    break;
                default:
                    bindTaskRow(row, task);
            }
        });
    }

    // ------------------------------------------------------------ refer and earn

    private void setupRefer(View root) {
        User user = repo.getUser();
        final String code = user == null ? "HANURA" : user.getReferralCode();

        ((TextView) root.findViewById(R.id.refer_code)).setText(code);

        root.findViewById(R.id.btn_copy).setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager)
                    requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Hanura referral code", code));
                Msg.show(requireView(), R.string.refer_copied);
            }
        });

        root.findViewById(R.id.btn_share).setOnClickListener(v -> {
            String text = getString(R.string.refer_invite_text, code, repo.getAppConfig().downloadUrl);
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, getString(R.string.refer_share_title)));
        });

        ReferralStats stats = repo.getReferralStats();
        ((TextView) root.findViewById(R.id.refer_stats)).setText(
                getString(R.string.refer_stats, stats.invited, CoinFormat.coins(stats.earnedCoins)));
    }
}
