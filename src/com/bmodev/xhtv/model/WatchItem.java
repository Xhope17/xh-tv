package com.bmodev.xhtv.model;

/**
 * Immutable representation of a Watch Next or Continue Watching program item.
 */
public class WatchItem {
    public final String packageName;
    public final String title;
    public final String subtitle;
    public final String posterUri;
    public final String intentUri;
    public final float progress; // 0..1, or -1 if unknown
    public final long lastEngagement;
    public final int watchNextType;
    public final int seasonNum;
    public final int episodeNum;

    public WatchItem(String packageName, String title, String subtitle, String posterUri, String intentUri,
                     float progress, long lastEngagement, int watchNextType, int seasonNum, int episodeNum) {
        this.packageName = packageName;
        this.title = title;
        this.subtitle = subtitle;
        this.posterUri = posterUri;
        this.intentUri = intentUri;
        this.progress = progress;
        this.lastEngagement = lastEngagement;
        this.watchNextType = watchNextType;
        this.seasonNum = seasonNum;
        this.episodeNum = episodeNum;
    }
}
