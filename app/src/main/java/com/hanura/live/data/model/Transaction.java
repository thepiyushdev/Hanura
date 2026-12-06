package com.hanura.live.data.model;

/** One entry in the coin ledger (Step 5's Wallet history reads these). amount is signed. */
public final class Transaction {

    public enum Type {
        CHECK_IN, BOOST, SECRET_CODE, TASK, REFERRAL, OFFER,
        QUIZ, GIVEAWAY, WITHDRAWAL, BONUS, ADJUSTMENT
    }

    private final String id;
    private final Type type;
    private final String title;
    private final int amount;
    private final long timestamp;

    public Transaction(String id, Type type, String title, int amount, long timestamp) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.amount = amount;
        this.timestamp = timestamp;
    }

    public String getId() { return id; }

    public Type getType() { return type; }

    public String getTitle() { return title; }

    public int getAmount() { return amount; }

    public long getTimestamp() { return timestamp; }

    public boolean isCredit() { return amount >= 0; }
}
