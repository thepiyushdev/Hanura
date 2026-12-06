package com.hanura.live.util;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class TimeFormat {

    private TimeFormat() { }

    public static String relative(long ts) {
        long diff = Math.max(0L, System.currentTimeMillis() - ts);
        long mins = diff / 60000L;
        if (mins < 1) return "Just now";
        if (mins < 60) return mins + "m ago";
        long hours = mins / 60L;
        if (hours < 24) return hours + "h ago";
        long days = hours / 24L;
        if (days < 7) return days + "d ago";
        return new SimpleDateFormat("dd MMM", Locale.US).format(new Date(ts));
    }
}
