package com.hanura.live.data.model;

/** Logged-in user. Balance is mutated only through MockRepository so listeners fire. */
public final class User {

    private final String uid;
    private final String name;
    private final String email;
    private final String referralCode;
    private int coins;
    private int streakDay;

    public User(String uid, String name, String email, String referralCode, int coins, int streakDay) {
        this.uid = uid;
        this.name = name;
        this.email = email;
        this.referralCode = referralCode;
        this.coins = coins;
        this.streakDay = streakDay;
    }

    public String getUid() { return uid; }

    public String getName() { return name; }

    public String getEmail() { return email; }

    public String getReferralCode() { return referralCode; }

    public int getCoins() { return coins; }

    public void setCoins(int coins) { this.coins = coins; }

    public int getStreakDay() { return streakDay; }

    public void setStreakDay(int streakDay) { this.streakDay = streakDay; }

    public String getFirstName() {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return "Gamer";
        int space = n.indexOf(' ');
        return space > 0 ? n.substring(0, space) : n;
    }
}
