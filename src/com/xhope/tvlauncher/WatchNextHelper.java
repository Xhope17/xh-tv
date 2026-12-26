package com.xhope.tvlauncher;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads genuine Android TV "Watch Next" programs and loads their poster thumbnails.
 */
public class WatchNextHelper {

    private static final Map<String, Bitmap> THUMB_CACHE = new HashMap<>();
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

        public Item(String packageName, String title, String subtitle, String posterUri, String intentUri,
                    float progress, long lastEngagement, int watchNextType) {
            this.packageName = packageName;
            this.title = title;
            this.subtitle = subtitle;
            this.posterUri = posterUri;
            this.intentUri = intentUri;
            this.progress = progress;
            this.lastEngagement = lastEngagement;
            this.watchNextType = watchNextType;
        }
    }

    private static final Uri WATCH_NEXT_URI = Uri.parse("content://android.media.tv/watch_next_program");

    public static List<Item> queryWatchNext(Context ctx, Set<String> excludedPkgs, int limit, int maxPerApp) {
        List<Item> candidates = new ArrayList<>();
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
            if (cursor == null) return candidates;
            Set<String> seenKeys = new HashSet<>();
            int totalRows = 0;
            Map<String, Integer> seenPkgs = new HashMap<>();
            while (cursor.moveToNext()) {
                totalRows++;
                String pkg = getStr(cursor, "package_name");
                String title = getStr(cursor, "title");
                if (pkg != null) seenPkgs.put(pkg, (seenPkgs.containsKey(pkg) ? seenPkgs.get(pkg) : 0) + 1);
                if (pkg == null || title == null || title.trim().isEmpty()) continue;
                if (excludedPkgs != null && excludedPkgs.contains(pkg)) continue;

                // Skip explicitly hidden/non-browsable entries
                long browsable = getLong(cursor, "browsable");
                if (browsable == 0L) continue;

                long pos = getLong(cursor, "last_playback_position_millis");
                long dur = getLong(cursor, "duration_millis");
                float progress = (pos > 0 && dur > 0) ? Math.min(1f, Math.max(0.02f, (float) pos / (float) dur)) : -1f;
                int wnType = (int) getLong(cursor, "watch_next_type");
                long lastEng = getLong(cursor, "last_engagement_time_utc_millis");

                // Skip finished episodes on CONTINUE type
                if (wnType == 0 && progress >= 0.97f) continue;

                String dedupeKey = pkg + "|" + title.trim().toLowerCase();
                if (seenKeys.contains(dedupeKey)) continue;
                seenKeys.add(dedupeKey);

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

                candidates.add(new Item(pkg, title.trim(), subtitle, thumb, intentUri, progress, lastEng, wnType));
            }
            Log.i("XHTV_WN", "watch_next rows=" + totalRows + " pkgs=" + seenPkgs.toString());
        } catch (Throwable ignored) {
            // Device/ROM denied Watch Next access or provider empty
        } finally {
            if (cursor != null) {
                try { cursor.close(); } catch (Throwable ignored) {}
            }
        }

        // Smart ranking:
        // 1. Most recently engaged first (strict recency)
        // 2. If engagement timestamp ties/missing, prefer in-progress CONTINUE (0) then NEXT (1) then NEW (2)
        Collections.sort(candidates, new Comparator<Item>() {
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
                return Integer.compare(wa, wb);
            }
        });

        // Apply per-app diversity cap (e.g. max 2 items per app) and overall limit (e.g. 6)
        List<Item> balanced = new ArrayList<>();
        Map<String, Integer> perAppCount = new HashMap<>();
        for (Item item : candidates) {
            int cur = perAppCount.containsKey(item.packageName) ? perAppCount.get(item.packageName) : 0;
            if (maxPerApp > 0 && cur >= maxPerApp) continue;
            perAppCount.put(item.packageName, cur + 1);
            balanced.add(item);
            if (balanced.size() >= limit) break;
        }
        return balanced;
    }

    public static void loadThumbnailInto(final Context ctx, final String uriStr, final ImageView target) {
        if (uriStr == null || uriStr.isEmpty()) return;
        Bitmap cached = THUMB_CACHE.get(uriStr);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            return;
        }
        target.setTag(uriStr);
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                InputStream is = null;
                HttpURLConnection conn = null;
                try {
                    if (uriStr.startsWith("http://") || uriStr.startsWith("https://")) {
                        conn = (HttpURLConnection) new URL(uriStr).openConnection();
                        conn.setConnectTimeout(5000);
                        conn.setReadTimeout(5000);
                        is = conn.getInputStream();
                    } else {
                        is = ctx.getContentResolver().openInputStream(Uri.parse(uriStr));
                    }
                    if (is != null) {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inPreferredConfig = Bitmap.Config.RGB_565;
                        Bitmap raw = BitmapFactory.decodeStream(is, null, opts);
                        if (raw != null) {
                            int maxW = 360;
                            if (raw.getWidth() > maxW) {
                                int newH = Math.max(1, Math.round(raw.getHeight() * (maxW / (float) raw.getWidth())));
                                bmp = Bitmap.createScaledBitmap(raw, maxW, newH, true);
                                if (bmp != raw) raw.recycle();
                            } else {
                                bmp = raw;
                            }
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    try { if (is != null) is.close(); } catch (Throwable ignored) {}
                    if (conn != null) conn.disconnect();
                }
                if (bmp == null) return;
                synchronized (THUMB_CACHE) {
                    if (THUMB_CACHE.size() > 16) THUMB_CACHE.clear();
                    THUMB_CACHE.put(uriStr, bmp);
                }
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
        }).start();
    }

    public static void launchItem(Context ctx, Item item) {
        try {
            if (item.intentUri != null && !item.intentUri.isEmpty()) {
                Intent i = Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return;
            }
        } catch (Throwable ignored) {}
        try {
            Intent fb = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(item.packageName);
            if (fb == null) fb = ctx.getPackageManager().getLaunchIntentForPackage(item.packageName);
            if (fb != null) {
                fb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(fb);
            }
        } catch (Throwable ignored) {}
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
