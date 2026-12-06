package com.hanura.live.ui.common;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;

import com.hanura.live.R;

/** Beginner-friendly preview screen used until a tab's real content is built. */
public abstract class PlaceholderFragment extends Fragment {

    public static final class Row {
        @DrawableRes public final int icon;
        @ColorRes public final int tintRes;
        @StringRes public final int title;
        @StringRes public final int subtitle;

        public Row(@DrawableRes int icon, @ColorRes int tintRes,
                   @StringRes int title, @StringRes int subtitle) {
            this.icon = icon;
            this.tintRes = tintRes;
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    @DrawableRes
    protected abstract int iconRes();

    @StringRes
    protected abstract int titleRes();

    @StringRes
    protected abstract int subtitleRes();

    protected abstract Row[] rows();

    /** Optional extra content between the intro card and the preview rows. */
    protected void onExtraContent(@NonNull LayoutInflater inflater, @NonNull ViewGroup extraContainer) { }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_placeholder, container, false);

        ((ImageView) root.findViewById(R.id.ph_icon)).setImageResource(iconRes());
        ((TextView) root.findViewById(R.id.ph_title)).setText(titleRes());
        ((TextView) root.findViewById(R.id.ph_subtitle)).setText(subtitleRes());

        LinearLayout rowsCard = root.findViewById(R.id.ph_rows);
        for (Row r : rows()) {
            UiRows.addRow(rowsCard, r.icon, r.tintRes, R.drawable.bg_icon_tile,
                    getString(r.title), getString(r.subtitle));
        }

        onExtraContent(inflater, root.findViewById(R.id.ph_extra));
        return root;
    }
}
