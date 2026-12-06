package com.hanura.live.data.model;

/** A creator / sponsored task: Start (opens link) -> Claim -> Completed. */
public final class Task {

    private final String id;
    private final String title;
    private final String description;
    private final int reward;
    private final String url;

    public Task(String id, String title, String description, int reward, String url) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.reward = reward;
        this.url = url;
    }

    public String getId() { return id; }

    public String getTitle() { return title; }

    public String getDescription() { return description; }

    public int getReward() { return reward; }

    public String getUrl() { return url; }
}
