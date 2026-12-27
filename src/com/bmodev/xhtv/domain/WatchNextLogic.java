package com.bmodev.xhtv.domain;

import com.bmodev.xhtv.model.WatchItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java ranking, deduplication, and formatting logic for Watch Next items (zero Android dependencies).
 */
public final class WatchNextLogic {

    private WatchNextLogic() {}

    public static String buildSignature(List<WatchItem> items) {
        if (items == null || items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (WatchItem it : items) {
            sb.append(it.packageName).append('|')
                    .append(it.title).append('|')
                    .append(it.subtitle).append('|')
                    .append(it.posterUri != null ? it.posterUri : "").append('|')
                    .append(it.intentUri != null ? it.intentUri : "").append('|')
                    .append(Math.round(it.progress * 100f)).append('|')
                    .append(it.lastEngagement).append(';');
        }
        return sb.toString();
    }

    public static boolean isContinueWatchingChannelName(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        String n = raw.trim().toLowerCase(Locale.ROOT);
        return n.contains("seguir viendo")
                || n.contains("seguir mirando")
                || n.contains("continuar viendo")
                || n.contains("continue watching")
                || n.contains("watch next")
                || n.contains("next up")
                || n.contains("reanudar");
    }

    public static List<WatchItem> rankAndFilter(List<WatchItem> input, int limit, int maxPerApp) {
        List<WatchItem> sorted = new ArrayList<>(input);
        Collections.sort(sorted, new Comparator<WatchItem>() {
            @Override
            public int compare(WatchItem a, WatchItem b) {
                long ta = Math.max(0L, a.lastEngagement);
                long tb = Math.max(0L, b.lastEngagement);
                if (ta != tb) return Long.compare(tb, ta);
                boolean aProg = a.progress > 0f;
                boolean bProg = b.progress > 0f;
                if (aProg != bProg) return aProg ? -1 : 1;
                int wa = a.watchNextType >= 0 ? a.watchNextType : 9;
                int wb = b.watchNextType >= 0 ? b.watchNextType : 9;
                if (wa != wb) return Integer.compare(wa, wb);
                if (a.seasonNum != b.seasonNum) return Integer.compare(b.seasonNum, a.seasonNum);
                return Integer.compare(b.episodeNum, a.episodeNum);
            }
        });

        List<WatchItem> primary = new ArrayList<>();
        List<WatchItem> overflow = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        Map<String, Integer> perAppCount = new HashMap<>();
        for (WatchItem item : sorted) {
            String dedupeKey = item.packageName + "|" + item.title.toLowerCase(Locale.ROOT);
            if (seenKeys.contains(dedupeKey)) continue;
            seenKeys.add(dedupeKey);

            int cur = perAppCount.containsKey(item.packageName) ? perAppCount.get(item.packageName) : 0;
            if (maxPerApp > 0 && cur >= maxPerApp) {
                overflow.add(item);
                continue;
            }
            perAppCount.put(item.packageName, cur + 1);
            primary.add(item);
            if (primary.size() >= limit) break;
        }
        for (WatchItem extra : overflow) {
            if (primary.size() >= limit) break;
            primary.add(extra);
        }
        return primary;
    }

    public static String buildSubtitle(String season, String epNum, String epTitle) {
        if (season != null && !season.isEmpty() && epNum != null && !epNum.isEmpty()) {
            String sub = "T" + season + " E" + epNum;
            if (epTitle != null && !epTitle.isEmpty()) sub += " · " + epTitle;
            return sub;
        }
        return (epTitle != null && !epTitle.isEmpty()) ? epTitle : "";
    }

    public static int parseLeadingInt(String s) {
        if (s == null || s.isEmpty()) return -1;
        int val = 0;
        boolean found = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                found = true;
                val = val * 10 + (c - '0');
            } else if (found) {
                break;
            }
        }
        return found ? val : -1;
    }
}
