package com.bmodev.xhtv.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Pure Java launcher domain rules (zero Android dependencies).
 * Covers initial bar seeding, app drawer ordering, window clamping, list reordering, and color luminance.
 */
public final class LauncherRules {

    private LauncherRules() {}

    /**
     * Picks up to {@code maxApps} initial bar packages, preferring curated apps first
     * and falling back to available installed packages if none of the preferred ones exist.
     */
    public static List<String> seedInitialDock(Set<String> availablePkgs,
                                               List<String> fallbackOrder,
                                               String[] preferredPkgs,
                                               int maxApps) {
        List<String> seed = new ArrayList<>();
        if (maxApps <= 0 || availablePkgs == null || availablePkgs.isEmpty()) return seed;
        if (preferredPkgs != null) {
            for (String pkg : preferredPkgs) {
                if (availablePkgs.contains(pkg) && !seed.contains(pkg) && seed.size() < maxApps) {
                    seed.add(pkg);
                }
            }
        }
        if (seed.isEmpty() && fallbackOrder != null) {
            for (String pkg : fallbackOrder) {
                if (seed.size() >= maxApps) break;
                if (availablePkgs.contains(pkg) && !seed.contains(pkg)) {
                    seed.add(pkg);
                }
            }
        }
        return seed;
    }

    /**
     * Filters out hidden apps and orders remaining items with pinned bar apps first (in bar order),
     * followed by the rest sorted alphabetically by label.
     */
    public static <T> List<T> filterAndOrderForDrawer(List<T> allApps,
                                                      Set<String> hiddenPkgs,
                                                      final List<String> dockPkgs,
                                                      final Function<T, String> pkgFn,
                                                      final Function<T, String> labelFn) {
        List<T> pinned = new ArrayList<>();
        List<T> others = new ArrayList<>();
        if (allApps == null) return others;

        for (T entry : allApps) {
            String pkg = pkgFn.apply(entry);
            if (hiddenPkgs != null && hiddenPkgs.contains(pkg)) continue;
            if (dockPkgs != null && dockPkgs.contains(pkg)) pinned.add(entry);
            else others.add(entry);
        }
        Collections.sort(pinned, new Comparator<T>() {
            @Override
            public int compare(T a, T b) {
                return Integer.compare(dockPkgs.indexOf(pkgFn.apply(a)), dockPkgs.indexOf(pkgFn.apply(b)));
            }
        });
        Collections.sort(others, new Comparator<T>() {
            @Override
            public int compare(T a, T b) {
                String la = labelFn.apply(a);
                String lb = labelFn.apply(b);
                if (la == null) la = "";
                if (lb == null) lb = "";
                return la.compareToIgnoreCase(lb);
            }
        });
        List<T> out = new ArrayList<>(pinned.size() + others.size());
        out.addAll(pinned);
        out.addAll(others);
        return out;
    }

    /**
     * Clamps the start index of a fixed-size sliding window so it never exceeds available items.
     */
    public static int clampWindowStart(int currentStart, int totalItems, int windowSize) {
        int maxStart = Math.max(0, totalItems - Math.max(1, windowSize));
        if (currentStart < 0) return 0;
        return Math.min(currentStart, maxStart);
    }

    /**
     * Moves an element within a mutable list by {@code delta} if both indices are valid.
     * Returns true when the list was modified.
     */
    public static boolean moveItem(List<String> list, int from, int delta) {
        if (list == null) return false;
        int to = from + delta;
        if (from < 0 || from >= list.size() || to < 0 || to >= list.size() || from == to) {
            return false;
        }
        String pkg = list.remove(from);
        list.add(to, pkg);
        return true;
    }

    /**
     * Returns true when an ARGB color is visually dark (BT.601 luma below 110).
     */
    public static boolean isDarkColor(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        double lum = 0.299 * r + 0.587 * g + 0.114 * b;
        return lum < 110.0;
    }
}
