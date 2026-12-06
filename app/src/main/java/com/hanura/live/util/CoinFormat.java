package com.hanura.live.util;

import java.text.NumberFormat;
import java.util.Locale;

/** 1,000 coins = Rs 10, so 1 coin = 1 paisa. Indian digit grouping (1,00,000). */
public final class CoinFormat {

    public static final int COINS_PER_RUPEE = 100;

    private static final NumberFormat INTEGER =
            NumberFormat.getIntegerInstance(Locale.forLanguageTag("en-IN"));

    private CoinFormat() { }

    public static synchronized String coins(long coins) {
        return INTEGER.format(coins);
    }

    /** e.g. 1250 coins -> "₹12.50", 1000 coins -> "₹10". */
    public static synchronized String inr(long coins) {
        long rupees = coins / COINS_PER_RUPEE;
        long paise = coins % COINS_PER_RUPEE;
        String base = "\u20B9" + INTEGER.format(rupees);
        return paise == 0 ? base : base + String.format(Locale.US, ".%02d", paise);
    }
}
