package com.bmodev.xhtv.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class Prefs {
    private static final String NAME = "xh_tv_prefs_v2";

    public static final int CLOCK_AUTO_SCENE = 0;
    public static final int CLOCK_CENTER_HERO = 1;
    public static final int CLOCK_TOP_RIGHT = 2;
    public static final int CLOCK_TOP_LEFT = 3;
    public static final int CLOCK_HIDDEN = 4;

    public static final int CLOCK_STYLE_GLASS = 0;
    public static final int CLOCK_STYLE_SOLID = 1;
    public static final int CLOCK_STYLE_MINIMAL = 2;

    public static final int BAR_STYLE_DARK_GLASS = 0;
    public static final int BAR_STYLE_LIGHT_GLASS = 1;
    public static final int BAR_STYLE_MINIMAL = 2;

    public static final int BG_HERO_ALPINE = -1;

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        this.sp = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    // Background
    public int getBgPreset() { return sp.getInt("bg_preset", BG_HERO_ALPINE); }
    public void setBgPreset(int v) {
        sp.edit().putInt("bg_preset", v).putBoolean("use_custom_wp", false).apply();
    }

    public boolean isUseCustomWallpaper() { return sp.getBoolean("use_custom_wp", false); }
    public String getCustomWallpaperPath() { return sp.getString("custom_wp_path", ""); }
    public void setCustomWallpaper(String path) {
        sp.edit().putString("custom_wp_path", path).putBoolean("use_custom_wp", path != null && !path.isEmpty()).apply();
    }

    public int getDimLevel() { return sp.getInt("dim_level", 15); }
    public void setDimLevel(int v) { sp.edit().putInt("dim_level", clamp(v, 0, 70)).apply(); }

    // Hero Clock & Weather
    public int getClockPosition() { return sp.getInt("clock_pos", CLOCK_AUTO_SCENE); }
    public void setClockPosition(int v) { sp.edit().putInt("clock_pos", v).apply(); }

    public int getClockStyle() { return sp.getInt("clock_style", CLOCK_STYLE_GLASS); }
    public void setClockStyle(int v) { sp.edit().putInt("clock_style", v).apply(); }

    public boolean isClock24h() { return sp.getBoolean("clock_24h", true); }
    public void setClock24h(boolean v) { sp.edit().putBoolean("clock_24h", v).apply(); }

    public boolean isUseMiddleDot() { return sp.getBoolean("use_middot", true); }
    public void setUseMiddleDot(boolean v) { sp.edit().putBoolean("use_middot", v).apply(); }

    public boolean isShowDate() { return sp.getBoolean("show_date", true); }
    public void setShowDate(boolean v) { sp.edit().putBoolean("show_date", v).apply(); }

    public boolean isShowWeather() { return sp.getBoolean("show_weather", true); }
    public void setShowWeather(boolean v) { sp.edit().putBoolean("show_weather", v).apply(); }

    public boolean isWatchNextEnabled() { return sp.getBoolean("wn_enabled", true); }
    public void setWatchNextEnabled(boolean v) { sp.edit().putBoolean("wn_enabled", v).apply(); }

    public boolean isShowContinueRow() { return sp.getBoolean("show_continue_row", true); }
    public void setShowContinueRow(boolean v) { sp.edit().putBoolean("show_continue_row", v).apply(); }

    public boolean isShowArtButton() { return sp.getBoolean("show_art_btn", true); }
    public void setShowArtButton(boolean v) { sp.edit().putBoolean("show_art_btn", v).apply(); }

    public boolean isShowDock() { return sp.getBoolean("show_dock", true); }
    public void setShowDock(boolean v) { sp.edit().putBoolean("show_dock", v).apply(); }

    public boolean isCompactBar() { return sp.getBoolean("compact_bar", true); }
    public void setCompactBar(boolean v) { sp.edit().putBoolean("compact_bar", v).apply(); }

    public int getBarStyle() { return sp.getInt("bar_style", BAR_STYLE_DARK_GLASS); }
    public void setBarStyle(int v) { sp.edit().putInt("bar_style", v).apply(); }

    // Cached Weather
    public String getWeatherTemp() { return sp.getString("weather_temp", ""); }
    public int getWeatherCode() { return sp.getInt("weather_code", 2); }
    public String getWeatherCity() { return sp.getString("weather_city", ""); }
    public long getWeatherTimestamp() { return sp.getLong("weather_ts", 0); }
    public double getWeatherLat() { return Double.longBitsToDouble(sp.getLong("weather_lat", Double.doubleToLongBits(Double.NaN))); }
    public double getWeatherLon() { return Double.longBitsToDouble(sp.getLong("weather_lon", Double.doubleToLongBits(Double.NaN))); }

    public void saveWeather(String temp, int code, String city, double lat, double lon) {
        sp.edit()
                .putString("weather_temp", temp)
                .putInt("weather_code", code)
                .putString("weather_city", city)
                .putLong("weather_lat", Double.doubleToLongBits(lat))
                .putLong("weather_lon", Double.doubleToLongBits(lon))
                .putLong("weather_ts", System.currentTimeMillis())
                .apply();
    }

    // Apps & Dock
    public boolean isShowSideloaded() { return sp.getBoolean("show_sideloaded", true); }
    public void setShowSideloaded(boolean v) { sp.edit().putBoolean("show_sideloaded", v).apply(); }

    public boolean hasInitializedDock() { return sp.getBoolean("dock_init", false); }
    public void setDockInitialized() { sp.edit().putBoolean("dock_init", true).apply(); }

    public List<String> getDockApps() {
        return splitList(sp.getString("dock_apps", ""));
    }
    public void setDockApps(List<String> list) {
        sp.edit().putString("dock_apps", joinList(list)).putBoolean("dock_init", true).apply();
    }

    public List<String> getRecentApps() {
        return splitList(sp.getString("recent_apps", ""));
    }
    public void recordRecentApp(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        List<String> list = getRecentApps();
        list.remove(pkg);
        list.add(0, pkg);
        while (list.size() > 8) list.remove(list.size() - 1);
        sp.edit()
                .putString("recent_apps", joinList(list))
                .putLong("app_open_ts_" + pkg, System.currentTimeMillis())
                .apply();
    }

    public long getAppOpenedAt(String pkg) {
        if (pkg == null || pkg.isEmpty()) return 0L;
        return sp.getLong("app_open_ts_" + pkg, 0L);
    }

    public Set<String> getHiddenApps() {
        return new HashSet<>(sp.getStringSet("hidden_apps", new HashSet<String>()));
    }
    public void setHiddenApps(Set<String> set) {
        sp.edit().putStringSet("hidden_apps", new HashSet<>(set)).apply();
    }

    public Set<String> getWatchNextExcluded() {
        Set<String> def = new HashSet<>();
        def.add("com.tcl.browser"); // Hide random browser news articles by default
        return new HashSet<>(sp.getStringSet("wn_excluded", def));
    }
    public void setWatchNextExcluded(Set<String> set) {
        sp.edit().putStringSet("wn_excluded", new HashSet<>(set)).apply();
    }

    public List<String> getAppOrder() {
        return splitList(sp.getString("app_order", ""));
    }
    public void setAppOrder(List<String> order) {
        sp.edit().putString("app_order", joinList(order)).apply();
    }
    public void clearAppOrder() {
        sp.edit().remove("app_order").apply();
    }

    // Screensaver
    public static final int ART_MODE_ALL = 0;
    public static final int ART_MODE_FAVORITES = 1;
    public static final int ART_MODE_SINGLE = 2;

    public int getArtIntervalSec() { return sp.getInt("art_interval", 45); }
    public void setArtIntervalSec(int sec) { sp.edit().putInt("art_interval", sec).apply(); }

    public boolean isArtShowCaption() { return sp.getBoolean("art_caption", true); }
    public void setArtShowCaption(boolean v) { sp.edit().putBoolean("art_caption", v).apply(); }

    public int getArtMode() { return sp.getInt("art_mode", ART_MODE_ALL); }
    public void setArtMode(int mode) { sp.edit().putInt("art_mode", mode).apply(); }

    public Set<String> getArtFavorites() {
        return new HashSet<>(sp.getStringSet("art_favorites", new HashSet<String>()));
    }
    public void setArtFavorites(Set<String> favs) {
        sp.edit().putStringSet("art_favorites", new HashSet<>(favs)).apply();
    }

    public String getArtFixedSource() { return sp.getString("art_fixed_src", ""); }
    public void setArtFixedSource(String src) {
        sp.edit().putString("art_fixed_src", src != null ? src : "").apply();
    }

    // Custom Private DNS hostname (saved separately so switching presets remembers it)
    public String getCustomDnsHost() { return sp.getString("dns_custom_host", ""); }
    public void setCustomDnsHost(String host) {
        sp.edit().putString("dns_custom_host", host != null ? host.trim() : "").apply();
    }

    private static List<String> splitList(String raw) {
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(raw.split(",")));
    }

    private static String joinList(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
