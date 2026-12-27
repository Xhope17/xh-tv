package com.bmodev.xhtv.data;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.widget.Toast;

import com.bmodev.xhtv.model.AppEntry;
import com.bmodev.xhtv.ui.UiFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Queries and launches installed Android TV and external APK applications.
 */
public final class AppRepository {

    public static final String[] PREFERRED_BAR_APPS = {
            "com.google.android.youtube.tv",
            "com.netflix.ninja",
            "com.wbd.stream",
            "com.amazon.amazonvideo.livingroom",
            "com.crunchyroll.crunchyroid",
            "com.stremio.one",
            "tv.twitch.android.app",
            "com.mercadolibre.android.mplay_tv"
    };

    private AppRepository() {}

    public static List<AppEntry> queryInstalledApps(Context ctx, boolean includeExternalApks) {
        PackageManager pm = ctx.getPackageManager();
        String selfPkg = ctx.getPackageName();
        Map<String, AppEntry> map = new HashMap<>();

        Intent tvIntent = new Intent(Intent.ACTION_MAIN);
        tvIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(tvIntent, 0)) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(selfPkg) || map.containsKey(pkg)) continue;
            AppEntry entry = new AppEntry(safeLabel(ri.loadLabel(pm), pkg), pkg,
                    new ComponentName(pkg, ri.activityInfo.name), true);
            try { entry.banner = ri.activityInfo.loadBanner(pm); } catch (Throwable ignored) {}
            if (entry.banner == null) {
                try { entry.banner = pm.getApplicationBanner(pkg); } catch (Throwable ignored) {}
            }
            try { entry.icon = ri.loadIcon(pm); } catch (Throwable ignored) {}
            entry.dominantColor = UiFactory.extractDominantColor(entry.icon);
            map.put(pkg, entry);
        }

        if (includeExternalApks) {
            Intent stdIntent = new Intent(Intent.ACTION_MAIN);
            stdIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo ri : pm.queryIntentActivities(stdIntent, 0)) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(selfPkg) || map.containsKey(pkg)) continue;
                AppEntry entry = new AppEntry(safeLabel(ri.loadLabel(pm), pkg), pkg,
                        new ComponentName(pkg, ri.activityInfo.name), false);
                try { entry.icon = ri.loadIcon(pm); } catch (Throwable ignored) {}
                entry.dominantColor = UiFactory.extractDominantColor(entry.icon);
                map.put(pkg, entry);
            }
        }
        return new ArrayList<>(map.values());
    }

    public static void launchApp(Context ctx, Prefs prefs, AppEntry entry) {
        prefs.recordRecentApp(entry.packageName);
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(entry.isTvApp ? Intent.CATEGORY_LEANBACK_LAUNCHER : Intent.CATEGORY_LAUNCHER);
            i.setComponent(entry.componentName);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            ctx.startActivity(i);
            return;
        } catch (Throwable ignored) {}
        try {
            Intent fallback = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(entry.packageName);
            if (fallback == null) fallback = ctx.getPackageManager().getLaunchIntentForPackage(entry.packageName);
            if (fallback != null) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                ctx.startActivity(fallback);
                return;
            }
        } catch (Throwable ignored) {}
        Toast.makeText(ctx, "No se pudo abrir " + entry.label, Toast.LENGTH_SHORT).show();
    }

    public static String safeLabel(CharSequence cs, String fallback) {
        return (cs == null || cs.length() == 0) ? fallback : cs.toString().trim();
    }
}
