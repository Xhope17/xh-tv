package com.bmodev.xhtv.model;

import android.content.ComponentName;
import android.graphics.drawable.Drawable;

/**
 * Represents an installed TV or sideloaded app shown in the bottom bar and app drawer.
 */
public class AppEntry {
    public final String label;
    public final String packageName;
    public final ComponentName componentName;
    public final boolean isTvApp;
    public Drawable banner;
    public Drawable icon;
    public int dominantColor;

    public AppEntry(String label, String packageName, ComponentName componentName, boolean isTvApp) {
        this.label = label;
        this.packageName = packageName;
        this.componentName = componentName;
        this.isTvApp = isTvApp;
        this.dominantColor = 0xFF1F273B;
    }
}
