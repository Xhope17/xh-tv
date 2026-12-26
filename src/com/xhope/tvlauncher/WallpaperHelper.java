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

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class WallpaperHelper {

    public static final String[] PRESET_NAMES = {
            "Medianoche (Índigo)",
            "Grafito (Apple Dark)",
            "Atardecer Ártico",
            "Aurora Nocturna",
            "Ciruela Oscura",
            "Obsidiana Puro"
    };

    private static final int[][] PRESET_COLORS = {
            {0xFF0A1024, 0xFF141E42, 0xFF283A73, 0xFF070912},
            {0xFF121418, 0xFF1F232A, 0xFF333944, 0xFF0C0E11},
            {0xFF0B1622, 0xFF16324A, 0xFF285978, 0xFF080E16},
            {0xFF071516, 0xFF0E2C2E, 0xFF1D5452, 0xFF050D0E},
            {0xFF160B1E, 0xFF2A143B, 0xFF4B2466, 0xFF0C0711},
            {0xFF040507, 0xFF0A0C10, 0xFF151922, 0xFF020304}
    };

    public static Drawable buildPresetDrawable(Context ctx, int presetIndex) {
        int idx = Math.max(0, Math.min(PRESET_COLORS.length - 1, presetIndex));
        int[] c = PRESET_COLORS[idx];
        int w = 960;
        int h = 540;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        Paint base = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        base.setShader(new LinearGradient(0, 0, w, h, new int[]{c[0], c[1], c[3]}, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, base);

        Paint glowTop = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        glowTop.setShader(new RadialGradient(w * 0.28f, h * 0.14f, w * 0.68f,
                new int[]{withAlpha(c[2], 195), withAlpha(c[1], 70), Color.TRANSPARENT},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, glowTop);

        Paint glowRight = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        glowRight.setShader(new RadialGradient(w * 0.85f, h * 0.88f, w * 0.55f,
                new int[]{withAlpha(c[2], 130), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, glowRight);

        return new BitmapDrawable(ctx.getResources(), bmp);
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
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeFile(tmp.getAbsolutePath(), opts);
            tmp.delete();
            if (bmp == null) return null;
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos);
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
                    if (!containsPath(result, f.getAbsolutePath())) {
                        result.add(f);
                    }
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
