package com.xhope.tvlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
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

    public static GradientDrawable cardBackdrop(int dominantColor) {
        int r = Color.red(dominantColor);
        int g = Color.green(dominantColor);
        int b = Color.blue(dominantColor);
        int top = Color.rgb(
                Math.min(255, (int) (r * 0.55f + 24)),
                Math.min(255, (int) (g * 0.55f + 26)),
                Math.min(255, (int) (b * 0.55f + 34))
        );
        int bottom = Color.rgb(
                (int) (r * 0.25f + 12),
                (int) (g * 0.25f + 14),
                (int) (b * 0.25f + 20)
        );
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{top, bottom});
        gd.setShape(GradientDrawable.RECTANGLE);
        return gd;
    }

    public static StateListDrawable glassButtonBg(Context ctx, float radiusDp) {
        float r = dp(ctx, radiusDp);
        GradientDrawable focused = roundRect(0xF0FFFFFF, r, 0xFFFFFFFF, dp(ctx, 1));
        GradientDrawable normal = roundRect(0x28FFFFFF, r, 0x38FFFFFF, dp(ctx, 1));
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, focused);
        sld.addState(new int[]{android.R.attr.state_pressed}, focused);
        sld.addState(new int[]{}, normal);
        return sld;
    }

    public static StateListDrawable menuRowBg(Context ctx) {
        float r = dp(ctx, 12);
        GradientDrawable focused = roundRect(0xEEFFFFFF, r, 0xFFFFFFFF, 0);
        GradientDrawable normal = roundRect(0x16FFFFFF, r, 0x20FFFFFF, dp(ctx, 1));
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
                    int a = Color.alpha(px);
                    if (a < 180) continue;
                    int r = Color.red(px);
                    int g = Color.green(px);
                    int b = Color.blue(px);
                    // Ignore near-pure white/black pixels to preserve accent character
                    int max = Math.max(r, Math.max(g, b));
                    int min = Math.min(r, Math.min(g, b));
                    if (max < 28 || (min > 230)) continue;
                    rSum += r;
                    gSum += g;
                    bSum += b;
                    count++;
                }
            }
            bmp.recycle();
            if (count == 0) return 0xFF26304A;
            return Color.rgb((int) (rSum / count), (int) (gSum / count), (int) (bSum / count));
        } catch (Throwable ignored) {
            return 0xFF26304A;
        }
    }

    public static Drawable makeGearIcon(final int color, final int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        float stroke = Math.max(2f, sizePx * 0.085f);
        p.setStrokeWidth(stroke);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        float cx = sizePx / 2f;
        float cy = sizePx / 2f;
        float outer = sizePx * 0.36f;
        float inner = sizePx * 0.25f;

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
        return new android.graphics.drawable.BitmapDrawable(null, bmp);
    }

    public static Drawable makeStarBadge(int sizePx) {
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(0x99000000);
        c.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, bg);

        Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);
        star.setColor(0xFFFFD666);
        star.setStyle(Paint.Style.FILL);
        Path path = new Path();
        float cx = sizePx / 2f;
        float cy = sizePx / 2f;
        float rOuter = sizePx * 0.30f;
        float rInner = sizePx * 0.13f;
        for (int i = 0; i < 10; i++) {
            double ang = Math.toRadians(i * 36 - 90);
            float r = (i % 2 == 0) ? rOuter : rInner;
            float px = cx + (float) Math.cos(ang) * r;
            float py = cy + (float) Math.sin(ang) * r;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        c.drawPath(path, star);
        return new android.graphics.drawable.BitmapDrawable(null, bmp);
    }
}
