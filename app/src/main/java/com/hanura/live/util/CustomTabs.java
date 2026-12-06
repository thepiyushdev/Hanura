package com.hanura.live.util;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.browser.customtabs.CustomTabColorSchemeParams;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.content.ContextCompat;

import com.hanura.live.R;

/** Opens links in Chrome Custom Tabs (never WebView). */
public final class CustomTabs {

    private CustomTabs() { }

    public static void open(Context context, String url) {
        Uri uri = Uri.parse(url);
        try {
            CustomTabColorSchemeParams colors = new CustomTabColorSchemeParams.Builder()
                    .setToolbarColor(ContextCompat.getColor(context, R.color.bg))
                    .build();
            CustomTabsIntent intent = new CustomTabsIntent.Builder()
                    .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
                    .setDefaultColorSchemeParams(colors)
                    .setShowTitle(true)
                    .build();
            intent.launchUrl(context, uri);
        } catch (ActivityNotFoundException e) {
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, uri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException ignored) {
                // No browser installed: nothing else to do.
            }
        }
    }
}
