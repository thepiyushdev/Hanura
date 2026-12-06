package com.hanura.live.data.model;

public final class Withdrawal {

    public enum Method { PLAY_CODE, UPI }

    public enum Status { PENDING, PAID, REJECTED }

    private final String id;
    private final Method method;
    private final int rupees;
    private final int coins;
    private final String destination;
    private final Status status;
    private final String deliveredCode;
    private final long timestamp;

    public Withdrawal(String id, Method method, int rupees, int coins, String destination,
                      Status status, String deliveredCode, long timestamp) {
        this.id = id;
        this.method = method;
        this.rupees = rupees;
        this.coins = coins;
        this.destination = destination;
        this.status = status;
        this.deliveredCode = deliveredCode;
        this.timestamp = timestamp;
    }

    public String getId() { return id; }

    public Method getMethod() { return method; }

    public int getRupees() { return rupees; }

    public int getCoins() { return coins; }

    public String getDestination() { return destination; }

    public Status getStatus() { return status; }

    public String getDeliveredCode() { return deliveredCode; }

    public long getTimestamp() { return timestamp; }
}
