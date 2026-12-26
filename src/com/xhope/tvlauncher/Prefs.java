package com.xhope.tvlauncher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class Prefs {
    private static final String NAME = "aura_tv_prefs";

    public static final int CARD_WIDE = 0;
    public static final int CARD_SQUARE = 1;

    public static final int LABEL_FOCUS = 0;
    public static final int LABEL_ALWAYS = 1;
    public static final int LABEL_HIDDEN = 2;

    public static final int CLOCK_TOP_RIGHT = 0;
    public static final int CLOCK_TOP_LEFT = 1;
    public static final int CLOCK_CENTER_LARGE = 2;
    public static final int CLOCK_HIDDEN = 3;

    public static final int CLOCK_SIZE_SMALL = 0;
    public static final int CLOCK_SIZE_MEDIUM = 1;
    public static final int CLOCK_SIZE_LARGE = 2;

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        this.sp = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public int getColumns() { return sp.getInt("columns", 5); }
    public void setColumns(int v) { sp.edit().putInt("columns", clamp(v, 4, 6)).apply(); }

    public int getCardStyle() { return sp.getInt("card_style", CARD_WIDE); }
    public void setCardStyle(int v) { sp.edit().putInt("card_style", v).apply(); }

    public int getLabelMode() { return sp.getInt("label_mode", LABEL_FOCUS); }
    public void setLabelMode(int v) { sp.edit().putInt("label_mode", v).apply(); }

    public int getClockPosition() { return sp.getInt("clock_pos", CLOCK_TOP_RIGHT); }
    public void setClockPosition(int v) { sp.edit().putInt("clock_pos", v).apply(); }

    public boolean isClock24h() { return sp.getBoolean("clock_24h", false); }
    public void setClock24h(boolean v) { sp.edit().putBoolean("clock_24h", v).apply(); }

    public boolean isShowDate() { return sp.getBoolean("show_date", true); }
    public void setShowDate(boolean v) { sp.edit().putBoolean("show_date", v).apply(); }

    public int getClockSize() { return sp.getInt("clock_size", CLOCK_SIZE_MEDIUM); }
    public void setClockSize(int v) { sp.edit().putInt("clock_size", v).apply(); }

    public int getBgPreset() { return sp.getInt("bg_preset", 0); }
    public void setBgPreset(int v) {
        sp.edit().putInt("bg_preset", v).putBoolean("use_custom_wp", false).apply();
    }

    public boolean isUseCustomWallpaper() { return sp.getBoolean("use_custom_wp", false); }
    public String getCustomWallpaperPath() { return sp.getString("custom_wp_path", ""); }
    public void setCustomWallpaper(String path) {
        sp.edit().putString("custom_wp_path", path).putBoolean("use_custom_wp", path != null && !path.isEmpty()).apply();
    }

    public int getDimLevel() { return sp.getInt("dim_level", 25); }
    public void setDimLevel(int v) { sp.edit().putInt("dim_level", clamp(v, 0, 75)).apply(); }

    public boolean isShowSideloaded() { return sp.getBoolean("show_sideloaded", true); }
    public void setShowSideloaded(boolean v) { sp.edit().putBoolean("show_sideloaded", v).apply(); }

    public Set<String> getHiddenApps() {
        return new HashSet<>(sp.getStringSet("hidden_apps", new HashSet<String>()));
    }
    public void setHiddenApps(Set<String> set) {
        sp.edit().putStringSet("hidden_apps", new HashSet<>(set)).apply();
    }

    public Set<String> getPinnedApps() {
        return new HashSet<>(sp.getStringSet("pinned_apps", new HashSet<String>()));
    }
    public void setPinnedApps(Set<String> set) {
        sp.edit().putStringSet("pinned_apps", new HashSet<>(set)).apply();
    }

    public List<String> getAppOrder() {
        String raw = sp.getString("app_order", "");
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(raw.split(",")));
    }

    public void setAppOrder(List<String> order) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(order.get(i));
        }
        sp.edit().putString("app_order", sb.toString()).apply();
    }

    public void clearAppOrder() {
        sp.edit().remove("app_order").apply();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
