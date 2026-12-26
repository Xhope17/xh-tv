package com.xhope.tvlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewOutlineProvider;

public class UiFactory {

    public static int dp(Context ctx, float value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }

    public static void applyRoundedClip(View view, final float radiusPx) {
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radiusPx);
            }
        });
        view.setClipToOutline(true);
    }

    public static GradientDrawable roundRect(int fillColor, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }

    /** Frosted Liquid Glass pill container (used for dock & continue cards). */
    public static GradientDrawable glassPill(int topColor, int bottomColor, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{topColor, bottomColor});
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }

    public static GradientDrawable cardBackdrop(int dominantColor) {
        int r = Color.red(dominantColor);
        int g = Color.green(dominantColor);
        int b = Color.blue(dominantColor);
        int top = Color.rgb(
                Math.min(255, (int) (r * 0.62f + 22)),
                Math.min(255, (int) (g * 0.62f + 24)),
                Math.min(255, (int) (b * 0.62f + 32))
        );
        int bottom = Color.rgb(
                (int) (r * 0.28f + 10),
                (int) (g * 0.28f + 12),
                (int) (b * 0.28f + 18)
        );
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{top, bottom});
        gd.setShape(GradientDrawable.RECTANGLE);
        return gd;
    }

    public static StateListDrawable glassButtonBg(Context ctx, float radiusDp) {
        float r = dp(ctx, radiusDp);
        GradientDrawable focused = roundRect(0xF0FFFFFF, r, 0xFFFFFFFF, dp(ctx, 1));
        GradientDrawable normal = roundRect(0x28FFFFFF, r, 0x45FFFFFF, dp(ctx, 1));
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, focused);
        sld.addState(new int[]{android.R.attr.state_pressed}, focused);
        sld.addState(new int[]{}, normal);
        return sld;
    }

    public static StateListDrawable menuRowBg(Context ctx) {
        float r = dp(ctx, 12);
        GradientDrawable focused = roundRect(0xF2FFFFFF, r, 0xFFFFFFFF, 0);
        GradientDrawable normal = roundRect(0x18FFFFFF, r, 0x26FFFFFF, dp(ctx, 1));
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, focused);
        sld.addState(new int[]{android.R.attr.state_pressed}, focused);
        sld.addState(new int[]{}, normal);
        return sld;
    }

    public static int extractDominantColor(Drawable drawable) {
        if (drawable == null) return 0xFF202A42;
        try {
            int size = 24;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            drawable.setBounds(0, 0, size, size);
            drawable.draw(c);

            long rSum = 0, gSum = 0, bSum = 0, count = 0;
            for (int y = 2; y < size - 2; y += 2) {
                for (int x = 2; x < size - 2; x += 2) {
                    int px = bmp.getPixel(x, y);
                    if (Color.alpha(px) < 180) continue;
                    int r = Color.red(px), g = Color.green(px), b = Color.blue(px);
                    int max = Math.max(r, Math.max(g, b));
                    int min = Math.min(r, Math.min(g, b));
                    if (max < 28 || min > 230) continue;
                    rSum += r; gSum += g; bSum += b; count++;
                }
            }
            bmp.recycle();
            if (count == 0) return 0xFF26304A;
            return Color.rgb((int) (rSum / count), (int) (gSum / count), (int) (bSum / count));
        } catch (Throwable ignored) {
            return 0xFF26304A;
        }
    }

    /** Crisp translucent cloud/sun weather icon matching the reference top chip. */
    public static Drawable makeWeatherIcon(Context ctx, int wmoCode, int color, int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.08f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        float w = sizePx;
        float h = sizePx;

        if (wmoCode == 0 || wmoCode == 1) {
            // Clear sun
            c.drawCircle(w * 0.5f, h * 0.5f, w * 0.19f, p);
            for (int i = 0; i < 8; i++) {
                double a = Math.toRadians(i * 45);
                c.drawLine(
                        w * 0.5f + (float) Math.cos(a) * w * 0.28f,
                        h * 0.5f + (float) Math.sin(a) * h * 0.28f,
                        w * 0.5f + (float) Math.cos(a) * w * 0.37f,
                        h * 0.5f + (float) Math.sin(a) * h * 0.37f, p);
            }
        } else {
            // Minimal cloud outline
            Path cloud = new Path();
            cloud.moveTo(w * 0.28f, h * 0.66f);
            cloud.lineTo(w * 0.74f, h * 0.66f);
            cloud.cubicTo(w * 0.88f, h * 0.66f, w * 0.88f, h * 0.44f, w * 0.72f, h * 0.44f);
            cloud.cubicTo(w * 0.70f, h * 0.26f, w * 0.44f, h * 0.22f, w * 0.38f, h * 0.40f);
            cloud.cubicTo(w * 0.20f, h * 0.40f, w * 0.14f, h * 0.66f, w * 0.28f, h * 0.66f);
            c.drawPath(cloud, p);
            if (wmoCode >= 51) {
                // Subtle rain drops
                c.drawLine(w * 0.36f, h * 0.76f, w * 0.32f, h * 0.86f, p);
                c.drawLine(w * 0.52f, h * 0.76f, w * 0.48f, h * 0.86f, p);
                c.drawLine(w * 0.68f, h * 0.76f, w * 0.64f, h * 0.86f, p);
            }
        }
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    /** Crisp 3-dots icon for "All Apps" inside the Liquid Glass dock. */
    public static Drawable makeDotsIcon(Context ctx, int color, int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        float r = sizePx * 0.085f;
        float cy = sizePx * 0.5f;
        c.drawCircle(sizePx * 0.24f, cy, r, p);
        c.drawCircle(sizePx * 0.50f, cy, r, p);
        c.drawCircle(sizePx * 0.76f, cy, r, p);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    /** Minimal framed-painting icon for Art Gallery screensaver button inside dock. */
    public static Drawable makeFrameIcon(Context ctx, int color, int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.075f));
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        float m = sizePx * 0.18f;
        c.drawRoundRect(new RectF(m, m + sizePx * 0.06f, sizePx - m, sizePx - m - sizePx * 0.06f), sizePx * 0.09f, sizePx * 0.09f, p);
        Path hills = new Path();
        hills.moveTo(sizePx * 0.26f, sizePx * 0.67f);
        hills.lineTo(sizePx * 0.44f, sizePx * 0.48f);
        hills.lineTo(sizePx * 0.58f, sizePx * 0.60f);
        hills.lineTo(sizePx * 0.68f, sizePx * 0.51f);
        hills.lineTo(sizePx * 0.76f, sizePx * 0.67f);
        c.drawPath(hills, p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(sizePx * 0.64f, sizePx * 0.39f, sizePx * 0.055f, p);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    public static Drawable makeGearIcon(Context ctx, int color, int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        float stroke = Math.max(2f, sizePx * 0.085f);
        p.setStrokeWidth(stroke);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        float cx = sizePx / 2f, cy = sizePx / 2f;
        float outer = sizePx * 0.36f, inner = sizePx * 0.25f;
        canvas.drawCircle(cx, cy, sizePx * 0.135f, p);

        Path teeth = new Path();
        int count = 8;
        for (int i = 0; i < count; i++) {
            double a0 = Math.toRadians(i * (360.0 / count) - 10);
            double a1 = Math.toRadians(i * (360.0 / count) + 10);
            double a2 = Math.toRadians((i + 0.5) * (360.0 / count) - 10);
            double a3 = Math.toRadians((i + 0.5) * (360.0 / count) + 10);
            float x0 = cx + (float) (Math.cos(a0) * inner);
            float y0 = cy + (float) (Math.sin(a0) * inner);
            if (i == 0) teeth.moveTo(x0, y0);
            else teeth.lineTo(x0, y0);
            teeth.lineTo(cx + (float) (Math.cos(a0 + 0.04) * outer), cy + (float) (Math.sin(a0 + 0.04) * outer));
            teeth.lineTo(cx + (float) (Math.cos(a1 - 0.04) * outer), cy + (float) (Math.sin(a1 - 0.04) * outer));
            teeth.lineTo(cx + (float) (Math.cos(a1) * inner), cy + (float) (Math.sin(a1) * inner));
            teeth.lineTo(cx + (float) (Math.cos(a2) * inner), cy + (float) (Math.sin(a2) * inner));
            teeth.lineTo(cx + (float) (Math.cos(a3) * inner), cy + (float) (Math.sin(a3) * inner));
        }
        teeth.close();
        canvas.drawPath(teeth, p);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    public static LinearGradient heroClockShader(float height) {
        return new LinearGradient(
                0f, 0f, 0f, Math.max(height, 120f),
                new int[]{0xECFFFFFF, 0xCCFFFFFF, 0x52FFFFFF},
                new float[]{0f, 0.58f, 1f},
                Shader.TileMode.CLAMP);
    }

    /** Subtle glossy top highlight overlay for focused tvOS app tiles. */
    public static GradientDrawable topGlassSheen(float radiusPx) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x38FFFFFF, 0x10FFFFFF, 0x00FFFFFF});
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static Drawable makeClockIcon(Context ctx, int color, int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.085f));
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawCircle(sizePx * 0.5f, sizePx * 0.5f, sizePx * 0.34f, p);
        c.drawLine(sizePx * 0.5f, sizePx * 0.5f, sizePx * 0.5f, sizePx * 0.30f, p);
        c.drawLine(sizePx * 0.5f, sizePx * 0.5f, sizePx * 0.65f, sizePx * 0.57f, p);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    public static Drawable makeGridIcon(Context ctx, int color, int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.08f));
        float m = sizePx * 0.18f;
        float g = sizePx * 0.08f;
        float s = (sizePx - 2 * m - g) / 2f;
        float r = sizePx * 0.07f;
        c.drawRoundRect(new RectF(m, m, m + s, m + s), r, r, p);
        c.drawRoundRect(new RectF(m + s + g, m, sizePx - m, m + s), r, r, p);
        c.drawRoundRect(new RectF(m, m + s + g, m + s, sizePx - m), r, r, p);
        c.drawRoundRect(new RectF(m + s + g, m + s + g, sizePx - m, sizePx - m), r, r, p);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    public static Drawable makeTvIcon(Context ctx, int color, int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.08f));
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawRoundRect(new RectF(sizePx * 0.15f, sizePx * 0.24f, sizePx * 0.85f, sizePx * 0.68f), sizePx * 0.08f, sizePx * 0.08f, p);
        c.drawLine(sizePx * 0.34f, sizePx * 0.80f, sizePx * 0.66f, sizePx * 0.80f, p);
        c.drawLine(sizePx * 0.50f, sizePx * 0.68f, sizePx * 0.50f, sizePx * 0.80f, p);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    public static Drawable makeSwatchIcon(Context ctx, int color, int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.085f));
        c.drawCircle(sizePx * 0.5f, sizePx * 0.5f, sizePx * 0.34f, p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(sizePx * 0.5f, sizePx * 0.33f, sizePx * 0.06f, p);
        c.drawCircle(sizePx * 0.34f, sizePx * 0.46f, sizePx * 0.06f, p);
        c.drawCircle(sizePx * 0.66f, sizePx * 0.46f, sizePx * 0.06f, p);
        c.drawCircle(sizePx * 0.42f, sizePx * 0.65f, sizePx * 0.06f, p);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }
}
