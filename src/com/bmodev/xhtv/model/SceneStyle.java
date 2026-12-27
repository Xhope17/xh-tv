package com.bmodev.xhtv.model;

/**
 * Per-wallpaper clock placement, typography, and color scheme.
 */
public class SceneStyle {
    public final String name;
    public final boolean hasDepthMask;
    public final int horizGravity;
    public final int sideMarginDp;
    public final int clockSizeSp;
    public final int clockTopMarginDp;
    public final int metaTopMarginDp;
    public final float letterSpacing;
    public final String clockFont;
    public final int clockTopColor;
    public final int clockMidColor;
    public final int clockBotColor;
    public final int dateColor;

    public SceneStyle(String name, boolean hasDepthMask, int horizGravity, int sideMarginDp,
                      int clockSizeSp, int clockTopMarginDp, int metaTopMarginDp,
                      float letterSpacing, String clockFont,
                      int clockTopColor, int clockMidColor, int clockBotColor, int dateColor) {
        this.name = name;
        this.hasDepthMask = hasDepthMask;
        this.horizGravity = horizGravity;
        this.sideMarginDp = sideMarginDp;
        this.clockSizeSp = clockSizeSp;
        this.clockTopMarginDp = clockTopMarginDp;
        this.metaTopMarginDp = metaTopMarginDp;
        this.letterSpacing = letterSpacing;
        this.clockFont = clockFont;
        this.clockTopColor = clockTopColor;
        this.clockMidColor = clockMidColor;
        this.clockBotColor = clockBotColor;
        this.dateColor = dateColor;
    }
}
