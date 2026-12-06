package com.hanura.live.data.model;

/** Snapshot of today's check-in. cycleDay is 1..7 (today's day in the 7-day cycle). */
public final class CheckInState {

    public final int cycleDay;
    public final boolean claimedToday;
    public final boolean boostedToday;
    public final int todayReward;

    public CheckInState(int cycleDay, boolean claimedToday, boolean boostedToday, int todayReward) {
        this.cycleDay = cycleDay;
        this.claimedToday = claimedToday;
        this.boostedToday = boostedToday;
        this.todayReward = todayReward;
    }
}
