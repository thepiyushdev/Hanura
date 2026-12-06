package com.hanura.live.data.model;

public final class GiveawayInfo {

    public final int totalPoolTickets;
    public final int userTickets;
    public final boolean freeAdTicketUsed;

    public GiveawayInfo(int totalPoolTickets, int userTickets, boolean freeAdTicketUsed) {
        this.totalPoolTickets = totalPoolTickets;
        this.userTickets = userTickets;
        this.freeAdTicketUsed = freeAdTicketUsed;
    }
}
