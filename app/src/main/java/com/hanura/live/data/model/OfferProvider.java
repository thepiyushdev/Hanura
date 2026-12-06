package com.hanura.live.data.model;

/** An offerwall / survey partner opened in a Chrome Custom Tab. */
public final class OfferProvider {

    private final String id;
    private final String name;
    private final String description;
    private final String rewardRange;
    private final String baseUrl;

    public OfferProvider(String id, String name, String description, String rewardRange, String baseUrl) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.rewardRange = rewardRange;
        this.baseUrl = baseUrl;
    }

    public String getId() { return id; }

    public String getName() { return name; }

    public String getDescription() { return description; }

    public String getRewardRange() { return rewardRange; }

    public String getBaseUrl() { return baseUrl; }
}
