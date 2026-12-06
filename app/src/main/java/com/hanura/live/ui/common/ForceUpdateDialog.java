package com.hanura.live.ui.common;

import android.app.Activity;
import android.content.DialogInterface;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.hanura.live.BuildConfig;
import com.hanura.live.R;
import com.hanura.live.data.model.AppConfig;
import com.hanura.live.util.CustomTabs;

public final class ForceUpdateDialog {

    private ForceUpdateDialog() { }

    /**
     * @param mandatory true = not cancelable (no back, no outside tap, no "Maybe later")
     * @return the dialog, or null if the activity is already closing
     */
    @Nullable
    public static AlertDialog show(Activity activity, AppConfig config, boolean mandatory,
                                   @Nullable DialogInterface.OnDismissListener onDismiss) {
        if (activity.isFinishing() || activity.isDestroyed()) return null;

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_force_update, null, false);

        ((TextView) view.findViewById(R.id.update_title)).setText(
                mandatory ? R.string.update_title_required : R.string.update_title_available);
        ((TextView) view.findViewById(R.id.update_version)).setText(
                activity.getString(R.string.update_version, BuildConfig.VERSION_NAME));

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(view)
                .setCancelable(!mandatory)
                .create();
        dialog.setCanceledOnTouchOutside(!mandatory);
        if (onDismiss != null) dialog.setOnDismissListener(onDismiss);

        view.findViewById(R.id.btn_update).setOnClickListener(
                v -> CustomTabs.open(activity, config.downloadUrl));

        View later = view.findViewById(R.id.btn_later);
        later.setVisibility(mandatory ? View.GONE : View.VISIBLE);
        later.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
        return dialog;
    }
}
