package com.xhope.tvlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Reads genuine Android TV "Watch Next" programs and loads their poster thumbnails.
 */
public class WatchNextHelper {

    public static final Uri WATCH_NEXT_URI = Uri.parse("content://android.media.tv/watch_next_program");
    private static final Uri CHANNEL_URI = Uri.parse("content://android.media.tv/channel");
    private static final Uri PREVIEW_URI = Uri.parse("content://android.media.tv/preview_program");

    private static boolean isContinueWatchingChannelName(String raw) {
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

    /**
     * Reads genuine "Continue Watching / Seguir viendo" rows from preview channels
     * (used by streaming apps that publish their resume row as a channel instead of watch_next_program).
     * Queries without SQL selection/sort because TvProvider rejects selection on preview_program for third-party callers.
     */
    private static void appendContinuePreviewChannels(Context ctx, Prefs prefs, Set<String> excludedPkgs, List<Item> out) {
        Map<Long, String> matchingChannels = new HashMap<>();
        Cursor ch = null;
        try {
            ch = ctx.getContentResolver().query(
                    CHANNEL_URI,
                    new String[]{"_id", "package_name", "display_name"},
                    null, null, null);
            if (ch != null) {
                while (ch.moveToNext()) {
                    long id = getLong(ch, "_id");
                    String pkg = getStr(ch, "package_name");
                    String name = getStr(ch, "display_name");
                    if (id < 0 || pkg == null) continue;
                    if (excludedPkgs != null && excludedPkgs.contains(pkg)) continue;
                    if (isContinueWatchingChannelName(name)) {
                        matchingChannels.put(id, pkg);
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (ch != null) try { ch.close(); } catch (Throwable ignored) {}
        }
        if (matchingChannels.isEmpty()) return;

        // Collect all rows from matching Continue Watching channels (filtering in Java to avoid SecurityException)
        Map<Long, List<WeightedItem>> byChannel = new HashMap<>();
        Cursor pr = null;
        try {
            pr = ctx.getContentResolver().query(
                    PREVIEW_URI,
                    new String[]{
                            "_id",
                            "channel_id",
                            "package_name",
                            "title",
                            "episode_title",
                            "season_display_number",
                            "episode_display_number",
                            "poster_art_uri",
                            "thumbnail_uri",
                            "intent_uri",
                            "last_playback_position_millis",
                            "duration_millis",
                            "weight"
                    },
                    null, null, null);
            if (pr != null) {
                while (pr.moveToNext()) {
                    long chId = getLong(pr, "channel_id");
                    if (!matchingChannels.containsKey(chId)) continue;

                    String pkg = getStr(pr, "package_name");
                    if (pkg == null) pkg = matchingChannels.get(chId);
                    if (excludedPkgs != null && excludedPkgs.contains(pkg)) continue;

                    String title = getStr(pr, "title");
                    if (title == null || title.trim().isEmpty()) continue;

                    long pos = getLong(pr, "last_playback_position_millis");
                    long dur = getLong(pr, "duration_millis");
                    float progress = (pos > 0 && dur > 0) ? Math.min(1f, Math.max(0.02f, (float) pos / (float) dur)) : -1f;
                    if (progress >= 0.97f) continue;

                    String epTitle = getStr(pr, "episode_title");
                    String season = getStr(pr, "season_display_number");
                    String epNum = getStr(pr, "episode_display_number");
                    String subtitle = "";
                    if (season != null && !season.isEmpty() && epNum != null && !epNum.isEmpty()) {
                        subtitle = "T" + season + " E" + epNum;
                        if (epTitle != null && !epTitle.isEmpty()) subtitle += " · " + epTitle;
                    } else if (epTitle != null && !epTitle.isEmpty()) {
                        subtitle = epTitle;
                    }

                    String thumb = getStr(pr, "thumbnail_uri");
                    if (thumb == null || thumb.isEmpty()) thumb = getStr(pr, "poster_art_uri");
                    String intentUri = getStr(pr, "intent_uri");
                    long weight = getLong(pr, "weight");
                    long rowId = getLong(pr, "_id");

                    List<WeightedItem> list = byChannel.get(chId);
                    if (list == null) {
                        list = new ArrayList<>();
                        byChannel.put(chId, list);
                    }
                    list.add(new WeightedItem(weight, rowId, new Item(
                            pkg, title.trim(), subtitle, thumb, intentUri,
                            progress, 0L, 0,
                            parseLeadingInt(season), parseLeadingInt(epNum))));
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (pr != null) try { pr.close(); } catch (Throwable ignored) {}
        }

        // Default fallback anchor for preview-channel resume rows that omit timestamps:
        // placed cleanly after items watched in the last 72h until we record a real open timestamp.
        long now = System.currentTimeMillis();
        long unknownRecencyAnchor = now - (72L * 60L * 60L * 1000L);

        for (Map.Entry<Long, List<WeightedItem>> chEntry : byChannel.entrySet()) {
            List<WeightedItem> list = chEntry.getValue();
            // Sort by explicit weight DESC when present; when weights tie/null (-1), preserve insertion order (rowId ASC = newest first!)
            Collections.sort(list, new Comparator<WeightedItem>() {
                @Override
                public int compare(WeightedItem a, WeightedItem b) {
                    if (a.weight != b.weight) return Long.compare(b.weight, a.weight);
                    return Long.compare(a.rowId, b.rowId);
                }
            });
            String chPkg = matchingChannels.get(chEntry.getKey());
            long openedAt = (prefs != null) ? prefs.getAppOpenedAt(chPkg) : 0L;
            long baseTs = openedAt > 0L ? openedAt : unknownRecencyAnchor;

            for (int i = 0; i < Math.min(4, list.size()); i++) {
                Item raw = list.get(i).item;
                // Only the top item (#0) can be reasonably attributed to the app's last open time;
                // older items have unknown watch dates (0L) so they are never falsely clustered next to item #0.
                long estTs = (i == 0) ? baseTs : 0L;
                out.add(new Item(
                        raw.packageName, raw.title, raw.subtitle, raw.posterUri, raw.intentUri,
                        raw.progress, estTs, raw.watchNextType, raw.seasonNum, raw.episodeNum));
            }
        }
    }

    private static class WeightedItem {
        final long weight;
        final long rowId;
        final Item item;

        WeightedItem(long weight, long rowId, Item item) {
            this.weight = weight;
            this.rowId = rowId;
            this.item = item;
        }
    }

    private static final int MAX_CACHE_ITEMS = 24;
    private static final int MAX_IMAGE_BYTES = 4 * 1024 * 1024;
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<>(MAX_CACHE_ITEMS);
    private static final ExecutorService THUMB_EXEC = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static class Item {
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

        public Item(String packageName, String title, String subtitle, String posterUri, String intentUri,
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

    public static String buildSignature(List<Item> items) {
        if (items == null || items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Item it : items) {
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

    public static List<Item> queryWatchNext(Context ctx, Set<String> excludedPkgs, int limit, int maxPerApp) {
        return queryWatchNext(ctx, new Prefs(ctx), excludedPkgs, limit, maxPerApp);
    }

    public static List<Item> queryWatchNext(Context ctx, Prefs prefs, Set<String> excludedPkgs, int limit, int maxPerApp) {
        List<Item> rawCandidates = new ArrayList<>();
        String[] projection = new String[]{
                "package_name",
                "title",
                "episode_title",
                "season_display_number",
                "episode_display_number",
                "poster_art_uri",
                "thumbnail_uri",
                "intent_uri",
                "last_playback_position_millis",
                "duration_millis",
                "last_engagement_time_utc_millis",
                "watch_next_type",
                "browsable"
        };
        Cursor cursor = null;
        try {
            cursor = ctx.getContentResolver().query(
                    WATCH_NEXT_URI,
                    projection,
                    null,
                    null,
                    "last_engagement_time_utc_millis DESC"
            );
            if (cursor == null) return rawCandidates;
            while (cursor.moveToNext()) {
                String pkg = getStr(cursor, "package_name");
                String title = getStr(cursor, "title");
                if (pkg == null || title == null || title.trim().isEmpty()) continue;
                if (excludedPkgs != null && excludedPkgs.contains(pkg)) continue;

                // Skip explicitly hidden/non-browsable entries (keep null/-1 rows from apps that omit it)
                long browsable = getLong(cursor, "browsable");
                if (browsable == 0L) continue;

                long pos = getLong(cursor, "last_playback_position_millis");
                long dur = getLong(cursor, "duration_millis");
                float progress = (pos > 0 && dur > 0) ? Math.min(1f, Math.max(0.02f, (float) pos / (float) dur)) : -1f;
                int wnType = (int) getLong(cursor, "watch_next_type");
                long lastEng = getLong(cursor, "last_engagement_time_utc_millis");

                // Skip finished episodes on CONTINUE type (type 0)
                if (wnType == 0 && progress >= 0.97f) continue;

                String epTitle = getStr(cursor, "episode_title");
                String season = getStr(cursor, "season_display_number");
                String epNum = getStr(cursor, "episode_display_number");
                String subtitle = "";
                if (season != null && !season.isEmpty() && epNum != null && !epNum.isEmpty()) {
                    subtitle = "T" + season + " E" + epNum;
                    if (epTitle != null && !epTitle.isEmpty()) subtitle += " · " + epTitle;
                } else if (epTitle != null && !epTitle.isEmpty()) {
                    subtitle = epTitle;
                }

                String thumb = getStr(cursor, "thumbnail_uri");
                if (thumb == null || thumb.isEmpty()) thumb = getStr(cursor, "poster_art_uri");
                String intentUri = getStr(cursor, "intent_uri");

                rawCandidates.add(new Item(
                        pkg, title.trim(), subtitle, thumb, intentUri,
                        progress, lastEng, wnType,
                        parseLeadingInt(season), parseLeadingInt(epNum)));
            }
        } catch (Throwable ignored) {
            // Device/ROM denied Watch Next access or provider empty
        } finally {
            if (cursor != null) {
                try { cursor.close(); } catch (Throwable ignored) {}
            }
        }

        // Also include genuine "Continue Watching / Seguir viendo" preview channels from apps that omit watch_next_program
        appendContinuePreviewChannels(ctx, prefs, excludedPkgs, rawCandidates);

        // Smart ranking BEFORE deduplication so the genuinely newest episode always wins!
        // 1. Most recently engaged first (strict global recency — never bury today's watch under weeks-old shows!)
        // 2. If engagement timestamp ties/missing, prefer in-progress CONTINUE (0) then NEXT (1) then NEW (2)
        // 3. Higher season/episode number tie-breaker for series
        Collections.sort(rawCandidates, new Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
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

        // Deduplicate by app + series title, keep strict global recency, and apply per-app anti-spam cap.
        // Any overflow beyond maxPerApp is held as fallback so if fewer apps exist, slots still fill usefully.
        List<Item> primary = new ArrayList<>();
        List<Item> overflow = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        Map<String, Integer> perAppCount = new HashMap<>();
        for (Item item : rawCandidates) {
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
        for (Item extra : overflow) {
            if (primary.size() >= limit) break;
            primary.add(extra);
        }
        return primary;
    }

    public static void loadThumbnailInto(final Context ctx, final String uriStr, final ImageView target) {
        if (uriStr == null || uriStr.isEmpty()) return;
        Bitmap cached = THUMB_CACHE.get(uriStr);
        if (cached != null && !cached.isRecycled()) {
            target.setTag(uriStr);
            target.setImageBitmap(cached);
            return;
        }
        target.setTag(uriStr);
        final Context appCtx = ctx.getApplicationContext();
        THUMB_EXEC.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                InputStream is = null;
                HttpURLConnection conn = null;
                try {
                    if (uriStr.startsWith("http://") || uriStr.startsWith("https://")) {
                        conn = (HttpURLConnection) new URL(uriStr).openConnection();
                        conn.setConnectTimeout(6000);
                        conn.setReadTimeout(6000);
                        conn.setInstanceFollowRedirects(true);
                        conn.setRequestProperty("User-Agent", "xh-tv-launcher/0.3");
                        int code = conn.getResponseCode();
                        if (code >= 200 && code < 300) {
                            is = conn.getInputStream();
                        }
                    } else {
                        is = appCtx.getContentResolver().openInputStream(Uri.parse(uriStr));
                    }
                    if (is != null) {
                        byte[] bytes = readBytesLimited(is, MAX_IMAGE_BYTES);
                        if (bytes != null && bytes.length > 0) {
                            BitmapFactory.Options bounds = new BitmapFactory.Options();
                            bounds.inJustDecodeBounds = true;
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                                int sample = 1;
                                int maxW = 360;
                                while ((bounds.outWidth / sample) > maxW * 2) sample *= 2;
                                BitmapFactory.Options opts = new BitmapFactory.Options();
                                opts.inSampleSize = sample;
                                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                                Bitmap raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                                if (raw != null) {
                                    if (raw.getWidth() > maxW) {
                                        int newH = Math.max(1, Math.round(raw.getHeight() * (maxW / (float) raw.getWidth())));
                                        bmp = Bitmap.createScaledBitmap(raw, maxW, newH, true);
                                        if (bmp != raw) raw.recycle();
                                    } else {
                                        bmp = raw;
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    try { if (is != null) is.close(); } catch (Throwable ignored) {}
                    if (conn != null) conn.disconnect();
                }
                if (bmp == null) return;
                THUMB_CACHE.put(uriStr, bmp);
                final Bitmap finalBmp = bmp;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (uriStr.equals(target.getTag())) {
                            target.setImageBitmap(finalBmp);
                        }
                    }
                });
            }
        });
    }

    /**
     * Launches a Watch Next deep link safely, verifying it resolves to the owning streaming app
     * and clearing stale playback tasks so streaming apps reload cleanly.
     */
    public static boolean launchItem(Context ctx, Item item) {
        if (item == null) return false;
        PackageManager pm = ctx.getPackageManager();
        if (item.intentUri != null && !item.intentUri.isEmpty()) {
            try {
                Intent i = Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME | Intent.URI_ANDROID_APP_SCHEME);
                // Clear any untrusted selector so resolution targets the owning app directly
                i.setSelector(null);
                if (i.getPackage() == null && i.getComponent() == null) {
                    i.setPackage(item.packageName);
                }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);

                ResolveInfo ri = pm.resolveActivity(i, 0);
                if (ri != null && ri.activityInfo != null && item.packageName.equals(ri.activityInfo.packageName)) {
                    ctx.startActivity(i);
                    return true;
                }
                // Try forcing the owning package if an implicit URI matched a generic handler
                i.setComponent(null);
                i.setPackage(item.packageName);
                ri = pm.resolveActivity(i, 0);
                if (ri != null && ri.activityInfo != null) {
                    ctx.startActivity(i);
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        try {
            Intent fb = pm.getLeanbackLaunchIntentForPackage(item.packageName);
            if (fb == null) fb = pm.getLaunchIntentForPackage(item.packageName);
            if (fb != null) {
                fb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                ctx.startActivity(fb);
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static byte[] readBytesLimited(InputStream is, int maxBytes) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(16384);
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        while ((n = is.read(buf)) > 0) {
            total += n;
            if (total > maxBytes) return null;
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static int parseLeadingInt(String s) {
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

    private static String getStr(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        return (i >= 0 && !c.isNull(i)) ? c.getString(i) : null;
    }

    private static long getLong(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        return (i >= 0 && !c.isNull(i)) ? c.getLong(i) : -1L;
    }
}
