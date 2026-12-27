package com.xhope.tvlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Environment;
import android.view.Gravity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class WallpaperHelper {

    public static class SceneStyle {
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

    private static final Map<Integer, Drawable> SWATCH_CACHE = new HashMap<>();
    private static final android.util.LruCache<Integer, Bitmap> HERO_CACHE = new android.util.LruCache<>(1);
    private static final android.util.LruCache<Integer, Bitmap> FG_CACHE = new android.util.LruCache<>(1);

    public static final String[] PRESET_NAMES = {
            "Lago Alpino",
            "El Muro",
            "La Batalla",
            "Mont Saint-Michel",
            "Desembarco del Rey",
            "Vía Láctea",
            "Pico Nevado",
            "Dunas (Hora Azul)",
            "Monte Fuji (Otoño)",
            "Aurora Boreal",
            "Manhattan",
            "Obsidiana Puro"
    };

    private static final int[] OBSIDIAN_COLORS = {0xFF040507, 0xFF0A0C10, 0xFF151922, 0xFF020304};

    public static SceneStyle getSceneStyle(int presetIndex) {
        int key = normalizePreset(presetIndex);
        switch (key) {
            case 0: // Lago Alpino v2 (Depth Mask)
                return new SceneStyle("Lago Alpino", true, Gravity.CENTER_HORIZONTAL, 0,
                        152, 82, 30, -0.02f, "sans-serif-medium",
                        0xFAFFF8F4, 0xEEFEECE3, 0xA8E8B8AE, 0xF5FFF6F0);
            case 1: // El Muro (GoT ice cliff) — glacial steel serif in misty upper-left sky pocket
                return new SceneStyle("El Muro", false, Gravity.START, 186,
                        116, 108, 56, 0.015f, "serif",
                        0xF515293E, 0xEB223F5C, 0xCC446B8E, 0xEE183048);
            case 2: // La Batalla (Battle in fog) — crisp serif high in dark storm clouds above warrior
                return new SceneStyle("La Batalla", false, Gravity.CENTER_HORIZONTAL, 0,
                        116, 58, 16, 0.025f, "serif",
                        0xFAFFFFFF, 0xF2EDF2F7, 0xD4C5D0DA, 0xF5F4F7FA);
            case 3: // Mont Saint-Michel — warm champagne serif in deep indigo sky right of spire
                return new SceneStyle("Mont Saint-Michel", false, Gravity.END, 56,
                        116, 114, 60, 0.015f, "serif",
                        0xFAFDF1D6, 0xECEFD9AA, 0xB8C7A468, 0xF2F7E8CC);
            case 4: // Desembarco del Rey (Dubrovnik dusk) — regal antique-gold serif in starry center gap
                return new SceneStyle("Desembarco del Rey", false, Gravity.CENTER_HORIZONTAL, 0,
                        126, 98, 44, 0.02f, "serif",
                        0xFAFBEFD4, 0xECEED6A8, 0xB8CFA96E, 0xF0F5E6C8);
            case 5: // Vía Láctea mountain traveler — calm starry upper-left
                return new SceneStyle("Vía Láctea", false, Gravity.START, 60,
                        114, 96, 44, -0.02f, "sans-serif-light",
                        0xFAF5FAF7, 0xE6E0EDE6, 0xB8A6C0B8, 0xF0E6F0EB);
            case 6: // Pico Nevado (Depth Mask)
                return new SceneStyle("Pico Nevado", true, Gravity.CENTER_HORIZONTAL, 0,
                        158, 82, 30, -0.02f, "sans-serif-medium",
                        0xFAF8FAFF, 0xE8EAEFF8, 0x99A6BBD6, 0xF5EEF3FA);
            case 7: // Dunas (Hora Azul, Depth Mask)
                return new SceneStyle("Dunas (Hora Azul)", true, Gravity.CENTER_HORIZONTAL, 0,
                        150, 88, 34, 0.01f, "serif",
                        0xFAFFF6EB, 0xF0FFE9D0, 0xB3E4B58E, 0xF5FFF4E8);
            case 8: // Monte Fuji (Otoño) — open blue sky upper-left opposite maple branch
                return new SceneStyle("Monte Fuji (Otoño)", false, Gravity.START, 58,
                        112, 92, 40, -0.02f, "sans-serif-light",
                        0xFAFFFFFF, 0xF2FFFFFF, 0xD8F2F7FF, 0xF5FFFFFF);
            case 9: // Aurora Boreal — calm starry dark pocket on the right
                return new SceneStyle("Aurora Boreal", false, Gravity.END, 60,
                        112, 166, 114, -0.02f, "sans-serif-light",
                        0xFAF2FFF9, 0xE8DCFCEF, 0xB8A6E8D4, 0xF0E6FFF6);
            case 10: // Manhattan twilight — clean silver-blue sky high center above golden skyline
                return new SceneStyle("Manhattan", false, Gravity.CENTER_HORIZONTAL, 0,
                        124, 72, 24, -0.025f, "sans-serif-medium",
                        0xF8FFFFFF, 0xE6FFFFFF, 0xB8DCE6F2, 0xF5FFFFFF);
            default: // Obsidiana Puro
                return new SceneStyle("Obsidiana Puro", false, Gravity.CENTER_HORIZONTAL, 0,
                        136, 120, 56, -0.025f, "sans-serif-medium",
                        0xF2FFFFFF, 0xD8FFFFFF, 0x7AFFFFFF, 0xF2FFFFFF);
        }
    }

    public static int normalizePreset(int presetIndex) {
        if (presetIndex == Prefs.BG_HERO_ALPINE || presetIndex <= 0) return 0;
        if (presetIndex >= PRESET_NAMES.length) return 0;
        return presetIndex;
    }

    private static int getHeroResId(int key) {
        switch (key) {
            case 0: return R.drawable.hero_alpine;
            case 1: return R.drawable.hero_the_wall;
            case 2: return R.drawable.hero_battle_fog;
            case 3: return R.drawable.hero_mont_saint_michel;
            case 4: return R.drawable.hero_got_kingslanding;
            case 5: return R.drawable.hero_lotr_stars;
            case 6: return R.drawable.hero_peak;
            case 7: return R.drawable.hero_dunes;
            case 8: return R.drawable.hero_fuji;
            case 9: return R.drawable.hero_aurora;
            case 10: return R.drawable.hero_nyc;
            default: return 0;
        }
    }

    private static int getHeroFgResId(int key) {
        if (key == 0) return R.drawable.hero_alpine_fg;
        if (key == 6) return R.drawable.hero_peak_fg;
        if (key == 7) return R.drawable.hero_dunes_fg;
        return 0;
    }

    public static Drawable buildSwatchDrawable(Context ctx, int presetIndex) {
        int key = normalizePreset(presetIndex);
        Drawable cached = SWATCH_CACHE.get(key);
        if (cached != null) return cached;

        int w = 160, h = 90;
        int resId = getHeroResId(key);
        Bitmap bmp;
        if (resId != 0) {
            bmp = decodeResourceSampled(ctx, resId, w, h, Bitmap.Config.RGB_565);
            if (bmp == null) bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        } else {
            int[] c = OBSIDIAN_COLORS;
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            Canvas canvas = new Canvas(bmp);
            Paint base = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            base.setShader(new LinearGradient(0, 0, w, h, new int[]{c[0], c[1], c[3]}, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, base);
            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            glow.setShader(new RadialGradient(w * 0.28f, h * 0.14f, w * 0.68f,
                    new int[]{withAlpha(c[2], 195), Color.TRANSPARENT},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, glow);
        }
        Drawable d = new BitmapDrawable(ctx.getResources(), bmp);
        SWATCH_CACHE.put(key, d);
        return d;
    }

    public static Drawable buildPresetDrawable(Context ctx, int presetIndex) {
        int key = normalizePreset(presetIndex);
        Bitmap cached = HERO_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return new BitmapDrawable(ctx.getResources(), cached);
        }
        int resId = getHeroResId(key);
        if (resId != 0) {
            try {
                // Opaque wallpaper JPGs need no alpha channel; RGB_565 cuts native RAM & GPU texture memory in half
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap bmp = BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
                if (bmp != null) {
                    HERO_CACHE.put(key, bmp);
                    return new BitmapDrawable(ctx.getResources(), bmp);
                }
            } catch (Throwable ignored) {}
        }
        int[] c = OBSIDIAN_COLORS;
        int w = 960, h = 540;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas canvas = new Canvas(bmp);
        Paint base = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        base.setShader(new LinearGradient(0, 0, w, h, new int[]{c[0], c[1], c[3]}, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, base);
        HERO_CACHE.put(key, bmp);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    public static Drawable buildDepthForeground(Context ctx, int presetIndex) {
        int key = normalizePreset(presetIndex);
        int resId = getHeroFgResId(key);
        if (resId == 0) return null;
        Bitmap cached = FG_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return new BitmapDrawable(ctx.getResources(), cached);
        }
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
            if (bmp != null) {
                FG_CACHE.put(key, bmp);
                return new BitmapDrawable(ctx.getResources(), bmp);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static String getPresetLabel(int presetIndex) {
        return PRESET_NAMES[normalizePreset(presetIndex)];
    }

    private static Bitmap decodeResourceSampled(Context ctx, int resId, int reqW, int reqH, Bitmap.Config cfg) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeResource(ctx.getResources(), resId, bounds);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = calcInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH);
            opts.inPreferredConfig = cfg;
            Bitmap raw = BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
            if (raw == null) return null;
            Bitmap scaled = Bitmap.createScaledBitmap(raw, reqW, reqH, true);
            if (scaled != raw) raw.recycle();
            return scaled;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Drawable loadCustomWallpaper(Context ctx, String path, int targetW, int targetH) {
        if (path == null || path.isEmpty()) return null;
        File f = new File(path);
        if (!f.exists() || !f.canRead()) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = calcInSampleSize(bounds.outWidth, bounds.outHeight, Math.max(targetW, 1280), Math.max(targetH, 720));
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeFile(path, opts);
            if (bmp == null) return null;
            return new BitmapDrawable(ctx.getResources(), bmp);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Bitmap loadAssetBitmap(Context ctx, String assetPath) {
        try (InputStream is = ctx.getAssets().open(assetPath)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeStream(is, null, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String copyUriToInternal(Context ctx, Uri uri) {
        File outFile = new File(ctx.getFilesDir(), "custom_wallpaper.jpg");
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            File tmp = new File(ctx.getFilesDir(), "wp_tmp");
            try (FileOutputStream os = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(tmp.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                tmp.delete();
                return null;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = calcInSampleSize(bounds.outWidth, bounds.outHeight, 1920, 1080);
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeFile(tmp.getAbsolutePath(), opts);
            tmp.delete();
            if (bmp == null) return null;
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos);
            }
            bmp.recycle();
            return outFile.getAbsolutePath();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static List<File> findLocalImages(Context ctx) {
        List<File> result = new ArrayList<>();
        List<File> dirs = new ArrayList<>();
        File extApp = ctx.getExternalFilesDir("wallpapers");
        if (extApp != null) {
            if (!extApp.exists()) extApp.mkdirs();
            dirs.add(extApp);
        }
        File sd = Environment.getExternalStorageDirectory();
        if (sd != null) {
            dirs.add(new File(sd, "Pictures/Launcher"));
            dirs.add(new File(sd, "Pictures"));
            dirs.add(new File(sd, "Download"));
        }

        File internalSaved = new File(ctx.getFilesDir(), "custom_wallpaper.jpg");
        if (internalSaved.exists()) result.add(internalSaved);

        for (File dir : dirs) {
            if (dir == null || !dir.exists() || !dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            Arrays.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return Long.compare(b.lastModified(), a.lastModified());
                }
            });
            for (File f : files) {
                if (!f.isFile()) continue;
                String name = f.getName().toLowerCase(Locale.ROOT);
                if (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp")) {
                    if (!containsPath(result, f.getAbsolutePath())) result.add(f);
                    if (result.size() >= 25) return result;
                }
            }
        }
        return result;
    }

    private static boolean containsPath(List<File> list, String path) {
        for (File f : list) {
            if (f.getAbsolutePath().equals(path)) return true;
        }
        return false;
    }

    private static int calcInSampleSize(int rawW, int rawH, int reqW, int reqH) {
        int inSample = 1;
        while ((rawW / inSample) > reqW * 1.5f || (rawH / inSample) > reqH * 1.5f) {
            inSample *= 2;
        }
        return inSample;
    }

    private static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }
}
