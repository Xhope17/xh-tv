package com.bmodev.xhtv.ui;

import com.bmodev.xhtv.data.Prefs;
import com.bmodev.xhtv.data.WallpaperRepository;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Full-screen scalable scrolling wallpaper explorer with live async preview and edge indicators.
 */
public final class WallpaperExplorer {

    public interface Host {
        void onPreviewPreset(int presetVal);
        void onSetExplorerUiHidden(boolean hidden);
        void onClosed(boolean applied, int prevPreset, boolean prevCustom);
    }

    private WallpaperExplorer() {}

    public static View show(final Context ctx, final FrameLayout root, final Prefs prefs,
                     final Handler uiHandler, int initialIndex, final Host host) {
        final int prevPreset = prefs.getBgPreset();
        final boolean prevCustom = prefs.isUseCustomWallpaper();
        final Runnable[] pendingPreview = new Runnable[1];

        host.onSetExplorerUiHidden(true);

        final FrameLayout overlay = new FrameLayout(ctx);
        overlay.setClipChildren(false);
        overlay.setClipToPadding(false);

        LinearLayout bottomBar = new LinearLayout(ctx);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setGravity(Gravity.CENTER_HORIZONTAL);
        bottomBar.setClipChildren(false);
        bottomBar.setClipToPadding(false);

        final TextView sceneName = new TextView(ctx);
        sceneName.setTextColor(0xF5FFFFFF);
        sceneName.setTextSize(14.5f);
        sceneName.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        sceneName.setShadowLayer(10f, 0f, 2f, 0xCC000000);
        LinearLayout.LayoutParams snLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        snLp.bottomMargin = UiFactory.dp(ctx, 8);
        bottomBar.addView(sceneName, snLp);

        LinearLayout stripShell = new LinearLayout(ctx);
        stripShell.setOrientation(LinearLayout.HORIZONTAL);
        stripShell.setGravity(Gravity.CENTER_VERTICAL);
        stripShell.setClipChildren(false);
        stripShell.setClipToPadding(false);
        stripShell.setPadding(UiFactory.dp(ctx, 8), UiFactory.dp(ctx, 8), UiFactory.dp(ctx, 8), UiFactory.dp(ctx, 8));
        stripShell.setBackground(UiFactory.glassPill(0x42101520, 0x2C0A0D16, UiFactory.dp(ctx, 20), 0x52FFFFFF, UiFactory.dp(ctx, 1)));

        final TextView leftArrow = makeArrow(ctx, "‹");
        final TextView rightArrow = makeArrow(ctx, "›");

        final HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipChildren(true);
        hsv.setClipToPadding(true);
        UiFactory.applyRoundedClip(hsv, UiFactory.dp(ctx, 11));

        final LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setClipChildren(false);
        strip.setClipToPadding(false);
        strip.setPadding(UiFactory.dp(ctx, 6), UiFactory.dp(ctx, 7), UiFactory.dp(ctx, 6), UiFactory.dp(ctx, 5));
        hsv.addView(strip);

        final Runnable updateArrows = new Runnable() {
            @Override
            public void run() {
                int sx = hsv.getScrollX();
                int vw = hsv.getWidth();
                int cw = strip.getWidth();
                boolean canLeft = sx > UiFactory.dp(ctx, 6);
                boolean canRight = (sx + vw) < (cw - UiFactory.dp(ctx, 6));
                leftArrow.animate().alpha(canLeft ? 0.95f : 0.16f).setDuration(120).start();
                rightArrow.animate().alpha(canRight ? 0.95f : 0.16f).setDuration(120).start();
            }
        };
        hsv.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                updateArrows.run();
            }
        });

        final Runnable cancelPreview = new Runnable() {
            @Override
            public void run() {
                if (pendingPreview[0] != null) {
                    uiHandler.removeCallbacks(pendingPreview[0]);
                    pendingPreview[0] = null;
                }
            }
        };

        final int total = WallpaperRepository.PRESET_NAMES.length;
        final View[] tiles = new View[total];
        int tw = UiFactory.dp(ctx, 70);
        int th = UiFactory.dp(ctx, 40);
        int gap = UiFactory.dp(ctx, 6);
        int naturalW = (tw * total) + (gap * (total - 1)) + UiFactory.dp(ctx, 12);
        int nineTileW = (tw * 9) + (gap * 8) + UiFactory.dp(ctx, 12);
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int maxViewportW = Math.min(dm.widthPixels - UiFactory.dp(ctx, 160), nineTileW);
        int viewportW = Math.min(naturalW, maxViewportW);
        final boolean scrollable = naturalW > maxViewportW;

        for (int i = 0; i < total; i++) {
            final int idx = i;
            final int presetVal = (i == 0) ? Prefs.BG_HERO_ALPINE : i;
            final boolean isSaved = !prevCustom && WallpaperRepository.normalizePreset(prevPreset) == idx;
            final FrameLayout outer = new FrameLayout(ctx);
            outer.setFocusable(true);
            outer.setFocusableInTouchMode(false);
            outer.setPadding(UiFactory.dp(ctx, 3), UiFactory.dp(ctx, 3), UiFactory.dp(ctx, 3), UiFactory.dp(ctx, 3));
            final GradientDrawable idleRim = UiFactory.roundRect(0x00000000, UiFactory.dp(ctx, 12), isSaved ? 0x88FFFFFF : 0x26FFFFFF, UiFactory.dp(ctx, 1));
            final GradientDrawable focRim = UiFactory.roundRect(0x1EFFFFFF, UiFactory.dp(ctx, 12), 0xFFFFFFFF, UiFactory.dp(ctx, 2));
            outer.setBackground(idleRim);

            FrameLayout inner = new FrameLayout(ctx);
            UiFactory.applyRoundedClip(inner, UiFactory.dp(ctx, 9));
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(WallpaperRepository.buildSwatchDrawable(ctx, presetVal));
            inner.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            outer.addView(inner, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            outer.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f)
                            .translationY(hasFocus ? -UiFactory.dp(ctx, 2) : 0f).setDuration(130).start();
                    outer.setBackground(hasFocus ? focRim : idleRim);
                    if (hasFocus) {
                        String hint = scrollable ? ((idx + 1) + "/" + total + "  ·  ") : "";
                        sceneName.setText(hint + WallpaperRepository.PRESET_NAMES[idx] + "   ·   OK: aplicar   ·   Atrás: cancelar");
                        if (scrollable) {
                            int targetX = (v.getLeft() + v.getWidth() / 2) - (hsv.getWidth() / 2);
                            hsv.smoothScrollTo(Math.max(0, targetX), 0);
                        }
                        cancelPreview.run();
                        pendingPreview[0] = new Runnable() {
                            @Override
                            public void run() { host.onPreviewPreset(presetVal); }
                        };
                        uiHandler.postDelayed(pendingPreview[0], 80);
                    }
                }
            });
            outer.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cancelPreview.run();
                    prefs.setBgPreset(presetVal);
                    root.removeView(overlay);
                    host.onSetExplorerUiHidden(false);
                    host.onClosed(true, prevPreset, prevCustom);
                    Toast.makeText(ctx, "Fondo aplicado: " + WallpaperRepository.PRESET_NAMES[idx], Toast.LENGTH_SHORT).show();
                }
            });
            outer.setOnKeyListener(new View.OnKeyListener() {
                @Override
                public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_BACK) {
                        cancelPreview.run();
                        root.removeView(overlay);
                        host.onSetExplorerUiHidden(false);
                        host.onClosed(false, prevPreset, prevCustom);
                        return true;
                    }
                    return false;
                }
            });

            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(tw, th);
            if (i < total - 1) tlp.rightMargin = gap;
            strip.addView(outer, tlp);
            tiles[i] = outer;
        }

        if (scrollable) stripShell.addView(leftArrow);
        stripShell.addView(hsv, new LinearLayout.LayoutParams(viewportW, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (scrollable) stripShell.addView(rightArrow);
        bottomBar.addView(stripShell, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams bbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bbLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        bbLp.bottomMargin = UiFactory.dp(ctx, 24);
        overlay.addView(bottomBar, bbLp);

        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final int start = Math.max(0, Math.min(total - 1, initialIndex));
        tiles[start].post(new Runnable() {
            @Override
            public void run() {
                tiles[start].requestFocus();
                updateArrows.run();
            }
        });
        return overlay;
    }

    private static TextView makeArrow(Context ctx, String symbol) {
        TextView tv = new TextView(ctx);
        tv.setText(symbol);
        tv.setTextColor(0xF0FFFFFF);
        tv.setTextSize(22);
        tv.setGravity(Gravity.CENTER);
        tv.setWidth(UiFactory.dp(ctx, 26));
        tv.setAlpha(0.18f);
        return tv;
    }
}
