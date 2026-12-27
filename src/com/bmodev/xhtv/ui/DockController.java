package com.bmodev.xhtv.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bmodev.xhtv.data.Prefs;
import com.bmodev.xhtv.domain.LauncherRules;
import com.bmodev.xhtv.model.AppEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * Manages the Home compact Liquid Glass "Barra rápida" (dock),
 * its crystal themes, floating app label, reorder mode, and hidden-bar bottom handle.
 */
public final class DockController {

    public interface Host {
        AppEntry getAppByPkg(String pkg);
        boolean isOverlayOpen();
        void onBarLayoutChanged(boolean showDock, boolean compact);
        void onRequestIdleFocus();
        void onLaunchApp(AppEntry entry);
        void onShowAppContextMenu(AppEntry entry, boolean fromDock);
        void onOpenAllApps();
        void onOpenArtPreview();
    }

    private final Context ctx;
    private final Prefs prefs;
    private final Host host;

    private LinearLayout dockArea;
    private TextView dockFloatingLabel;
    private LinearLayout dockPill;
    private LinearLayout hiddenBarHandle;
    private TextView reorderHint;

    private final List<View> dockFocusTargets = new ArrayList<>();
    private boolean reorderMode = false;
    private String reorderPkg = null;

    public DockController(Context ctx, Prefs prefs, Host host) {
        this.ctx = ctx;
        this.prefs = prefs;
        this.host = host;
    }

    public void buildReorderHint(FrameLayout root) {
        reorderHint = new TextView(ctx);
        reorderHint.setText("Reordenar barra · ◀ ▶ para mover · OK para guardar");
        reorderHint.setTextColor(0xFF11131A);
        reorderHint.setTextSize(13f);
        reorderHint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        reorderHint.setPadding(UiFactory.dp(ctx, 20), UiFactory.dp(ctx, 8), UiFactory.dp(ctx, 20), UiFactory.dp(ctx, 8));
        reorderHint.setBackground(UiFactory.roundRect(0xF2FFFFFF, UiFactory.dp(ctx, 20), 0, 0));
        reorderHint.setVisibility(View.GONE);
        FrameLayout.LayoutParams rhLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rhLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        rhLp.topMargin = UiFactory.dp(ctx, 24);
        root.addView(reorderHint, rhLp);
    }

    public void buildDockArea(LinearLayout bottomStack) {
        dockArea = new LinearLayout(ctx);
        dockArea.setOrientation(LinearLayout.VERTICAL);
        dockArea.setGravity(Gravity.CENTER_HORIZONTAL);
        dockArea.setClipChildren(false);
        dockArea.setClipToPadding(false);

        dockFloatingLabel = new TextView(ctx);
        dockFloatingLabel.setTextColor(0xF5FFFFFF);
        dockFloatingLabel.setTextSize(12.5f);
        dockFloatingLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        dockFloatingLabel.setShadowLayer(10f, 0f, 2f, 0xA6000000);
        dockFloatingLabel.setAlpha(0f);
        LinearLayout.LayoutParams flLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flLp.bottomMargin = UiFactory.dp(ctx, 5);
        dockArea.addView(dockFloatingLabel, flLp);

        dockPill = new LinearLayout(ctx);
        dockPill.setOrientation(LinearLayout.HORIZONTAL);
        dockPill.setGravity(Gravity.CENTER_VERTICAL);
        dockPill.setClipChildren(false);
        dockPill.setClipToPadding(false);
        dockPill.setElevation(UiFactory.dp(ctx, 10));
        applyBarStyle();
        dockArea.addView(dockPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams daLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        daLp.bottomMargin = UiFactory.dp(ctx, 16);
        bottomStack.addView(dockArea, daLp);
    }

    public void buildHiddenHandle(FrameLayout root) {
        hiddenBarHandle = new LinearLayout(ctx);
        hiddenBarHandle.setOrientation(LinearLayout.VERTICAL);
        hiddenBarHandle.setGravity(Gravity.CENTER);
        hiddenBarHandle.setFocusable(false);
        hiddenBarHandle.setClickable(true);
        hiddenBarHandle.setPadding(UiFactory.dp(ctx, 24), UiFactory.dp(ctx, 8), UiFactory.dp(ctx, 24), UiFactory.dp(ctx, 8));
        final View handleBar = new View(ctx);
        handleBar.setBackground(UiFactory.roundRect(0x48FFFFFF, UiFactory.dp(ctx, 2), 0, 0));
        hiddenBarHandle.addView(handleBar, new LinearLayout.LayoutParams(UiFactory.dp(ctx, 36), UiFactory.dp(ctx, 3)));
        hiddenBarHandle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.onOpenAllApps(); }
        });
        hiddenBarHandle.setVisibility(View.GONE);
        FrameLayout.LayoutParams hbhLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hbhLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        hbhLp.bottomMargin = UiFactory.dp(ctx, 6);
        root.addView(hiddenBarHandle, hbhLp);
    }

    public void applyBarStyle() {
        if (dockPill == null) return;
        boolean compact = prefs.isCompactBar();
        int style = prefs.getBarStyle();
        float radius = UiFactory.dp(ctx, compact ? 21 : 24);
        int padH = UiFactory.dp(ctx, compact ? 9 : 11);
        int padV = UiFactory.dp(ctx, compact ? 7 : 8);
        dockPill.setPadding(padH, padV, padH, padV);

        int topC, botC, strokeC;
        if (style == Prefs.BAR_STYLE_LIGHT_GLASS) {
            topC = 0x2EFFFFFF;
            botC = 0x1AE8EEF8;
            strokeC = 0x52FFFFFF;
        } else if (style == Prefs.BAR_STYLE_MINIMAL) {
            topC = 0x18121722;
            botC = 0x0C0A0D14;
            strokeC = 0x2AFFFFFF;
        } else {
            topC = 0x36121722;
            botC = 0x220C1018;
            strokeC = 0x42FFFFFF;
        }
        dockPill.setBackground(UiFactory.glassPill(topC, botC, radius, strokeC, UiFactory.dp(ctx, 1)));
        host.onBarLayoutChanged(prefs.isShowDock(), compact);
    }

    public void rebuild() {
        dockPill.removeAllViews();
        dockFocusTargets.clear();
        applyBarStyle();

        boolean showDock = prefs.isShowDock();
        dockArea.setVisibility(showDock ? View.VISIBLE : View.GONE);
        if (hiddenBarHandle != null) {
            hiddenBarHandle.setVisibility((!showDock && !host.isOverlayOpen()) ? View.VISIBLE : View.GONE);
        }
        if (!showDock) {
            if (!host.isOverlayOpen()) {
                host.onRequestIdleFocus();
            }
            return;
        }

        List<String> dockPkgs = prefs.getDockApps();
        List<AppEntry> dockEntries = new ArrayList<>();
        for (String pkg : dockPkgs) {
            AppEntry e = host.getAppByPkg(pkg);
            if (e != null && !dockEntries.contains(e)) dockEntries.add(e);
        }

        boolean compact = prefs.isCompactBar();
        int tileSize = UiFactory.dp(ctx, compact ? 42 : 50);
        int outerSize = tileSize + UiFactory.dp(ctx, 6);
        int gap = UiFactory.dp(ctx, compact ? 4 : 5);
        int utilIconPx = UiFactory.dp(ctx, compact ? 20 : 23);
        View viewToFocus = null;

        for (int i = 0; i < dockEntries.size(); i++) {
            final AppEntry entry = dockEntries.get(i);
            View tile = createDockAppTile(entry, tileSize, i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(outerSize, outerSize);
            lp.rightMargin = gap;
            dockPill.addView(tile, lp);
            dockFocusTargets.add(tile);
            if (reorderMode && entry.packageName.equals(reorderPkg)) {
                viewToFocus = tile;
            }
        }

        View div = new View(ctx);
        div.setBackgroundColor(0x38FFFFFF);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(UiFactory.dp(ctx, 1), UiFactory.dp(ctx, compact ? 24 : 30));
        dlp.leftMargin = UiFactory.dp(ctx, 3);
        dlp.rightMargin = UiFactory.dp(ctx, 6);
        dockPill.addView(div, dlp);

        if (prefs.isShowArtButton()) {
            View artBtn = createDockUtilTile(
                    UiFactory.makeFrameIcon(ctx, 0xDDFFFFFF, utilIconPx),
                    UiFactory.makeFrameIcon(ctx, 0xFF11131A, utilIconPx),
                    "Galería de arte",
                    tileSize,
                    new Runnable() {
                        @Override public void run() { host.onOpenArtPreview(); }
                    });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(outerSize, outerSize);
            alp.rightMargin = gap;
            dockPill.addView(artBtn, alp);
        }

        View moreBtn = createDockUtilTile(
                UiFactory.makeDotsIcon(ctx, 0xDDFFFFFF, utilIconPx),
                UiFactory.makeDotsIcon(ctx, 0xFF11131A, utilIconPx),
                "Todas las apps",
                tileSize,
                new Runnable() {
                    @Override public void run() { host.onOpenAllApps(); }
                });
        dockPill.addView(moreBtn, new LinearLayout.LayoutParams(outerSize, outerSize));

        final View target = viewToFocus != null ? viewToFocus : (dockFocusTargets.isEmpty() ? moreBtn : dockFocusTargets.get(0));
        if (target != null && !host.isOverlayOpen()) {
            target.post(new Runnable() {
                @Override public void run() { target.requestFocus(); }
            });
        }
    }

    public boolean focusFirst() {
        if (prefs.isShowDock() && !dockFocusTargets.isEmpty()) {
            dockFocusTargets.get(0).requestFocus();
            return true;
        }
        return false;
    }

    public void fadeOutFloatingLabel() {
        if (dockFloatingLabel != null) {
            dockFloatingLabel.animate().alpha(0f).setDuration(120).start();
        }
    }

    public void setHiddenHandleVisibleForOverlay(boolean overlayHidden) {
        if (hiddenBarHandle == null) return;
        hiddenBarHandle.setVisibility((!overlayHidden && !prefs.isShowDock()) ? View.VISIBLE : View.GONE);
    }

    public boolean isReordering() {
        return reorderMode;
    }

    public void startReorder(String pkg) {
        reorderMode = true;
        reorderPkg = pkg;
        if (reorderHint != null) reorderHint.setVisibility(View.VISIBLE);
        rebuild();
    }

    public void exitReorder() {
        reorderMode = false;
        reorderPkg = null;
        if (reorderHint != null) reorderHint.setVisibility(View.GONE);
        rebuild();
    }

    private View createDockAppTile(final AppEntry entry, int iconSize, final int dockIndex) {
        final FrameLayout outer = new FrameLayout(ctx);
        outer.setFocusable(true);
        outer.setFocusableInTouchMode(false);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        boolean compact = prefs.isCompactBar();
        final float outerR = UiFactory.dp(ctx, compact ? 14 : 16);
        final float innerR = UiFactory.dp(ctx, compact ? 11 : 13);
        final GradientDrawable normalHalo = UiFactory.roundRect(0x00000000, outerR, 0x00000000, 0);
        final GradientDrawable focusHalo = UiFactory.roundRect(0x1CFFFFFF, outerR, 0xC8FFFFFF, UiFactory.dp(ctx, 1.2f));
        final GradientDrawable moveHalo = UiFactory.roundRect(0x28FFD666, outerR, 0xFFFFD666, UiFactory.dp(ctx, 1.6f));

        final boolean reordering = reorderMode && entry.packageName.equals(reorderPkg);
        outer.setBackground(reordering ? moveHalo : normalHalo);

        final FrameLayout iconBox = new FrameLayout(ctx);
        FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(iconSize, iconSize);
        boxLp.gravity = Gravity.CENTER;
        iconBox.setLayoutParams(boxLp);
        UiFactory.applyRoundedClip(iconBox, innerR);

        if (entry.icon != null) {
            iconBox.setBackground(UiFactory.cardBackdrop(entry.dominantColor));
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.icon);
            iconBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (entry.banner != null) {
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.banner);
            iconBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            iconBox.setBackground(UiFactory.cardBackdrop(entry.dominantColor));
        }

        final View sheen = new View(ctx);
        sheen.setBackground(UiFactory.topGlassSheen(innerR));
        sheen.setAlpha(0f);
        iconBox.addView(sheen, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(iconSize * 0.45f)));
        outer.addView(iconBox);

        final DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
        final float lift = -UiFactory.dp(ctx, 2);
        outer.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                float sc = hasFocus ? 1.09f : 1f;
                v.animate().scaleX(sc).scaleY(sc)
                        .translationY(hasFocus ? lift : 0f)
                        .setDuration(140).setInterpolator(interp).start();
                sheen.animate().alpha(hasFocus ? 1f : 0f).setDuration(130).start();
                outer.setBackground((reorderMode && entry.packageName.equals(reorderPkg))
                        ? moveHalo : (hasFocus ? focusHalo : normalHalo));
                if (hasFocus) {
                    moveDockFloatingLabel(v, entry.label);
                }
            }
        });

        outer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (reorderMode) exitReorder();
                else host.onLaunchApp(entry);
            }
        });
        outer.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!reorderMode) host.onShowAppContextMenu(entry, true);
                return true;
            }
        });
        outer.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (reorderMode && entry.packageName.equals(reorderPkg)) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { moveDockApp(dockIndex, -1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { moveDockApp(dockIndex, 1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                        exitReorder();
                        return true;
                    }
                }
                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    host.onShowAppContextMenu(entry, true);
                    return true;
                }
                return false;
            }
        });
        return outer;
    }

    private View createDockUtilTile(final Drawable normalIcon, final Drawable focusIcon,
                                    final String label, int iconSize, final Runnable action) {
        final FrameLayout outer = new FrameLayout(ctx);
        outer.setFocusable(true);
        outer.setFocusableInTouchMode(false);
        outer.setClipChildren(false);
        boolean compact = prefs.isCompactBar();
        float outerR = UiFactory.dp(ctx, compact ? 14 : 16);
        float innerR = UiFactory.dp(ctx, compact ? 11 : 13);
        int glyphPx = UiFactory.dp(ctx, compact ? 20 : 23);
        final GradientDrawable normalHalo = UiFactory.roundRect(0x00000000, outerR, 0x00000000, 0);
        final GradientDrawable focusHalo = UiFactory.roundRect(0x1CFFFFFF, outerR, 0xC8FFFFFF, UiFactory.dp(ctx, 1.2f));
        outer.setBackground(normalHalo);

        final FrameLayout tile = new FrameLayout(ctx);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(iconSize, iconSize);
        tlp.gravity = Gravity.CENTER;
        final GradientDrawable normalBg = UiFactory.roundRect(0x20FFFFFF, innerR, 0x30FFFFFF, UiFactory.dp(ctx, 1));
        final GradientDrawable focusBg = UiFactory.roundRect(0xF0FFFFFF, innerR, 0xFFFFFFFF, 0);
        tile.setBackground(normalBg);

        final ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(normalIcon);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(glyphPx, glyphPx);
        ilp.gravity = Gravity.CENTER;
        tile.addView(iv, ilp);
        outer.addView(tile, tlp);

        final DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
        final float lift = -UiFactory.dp(ctx, 2);
        outer.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                v.animate().scaleX(hasFocus ? 1.09f : 1f).scaleY(hasFocus ? 1.09f : 1f)
                        .translationY(hasFocus ? lift : 0f)
                        .setDuration(140).setInterpolator(interp).start();
                outer.setBackground(hasFocus ? focusHalo : normalHalo);
                tile.setBackground(hasFocus ? focusBg : normalBg);
                iv.setImageDrawable(hasFocus ? focusIcon : normalIcon);
                if (hasFocus) {
                    moveDockFloatingLabel(v, label);
                }
            }
        });
        outer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        return outer;
    }

    private void moveDockFloatingLabel(final View tile, String text) {
        dockFloatingLabel.setText(text);
        dockFloatingLabel.post(new Runnable() {
            @Override
            public void run() {
                float pillW = dockPill.getWidth();
                if (pillW <= 0) return;
                float centerTile = tile.getLeft() + tile.getWidth() / 2f;
                float targetX = centerTile - (pillW / 2f);
                dockFloatingLabel.animate().translationX(targetX).alpha(1f).setDuration(140).start();
            }
        });
    }

    private void moveDockApp(int from, int delta) {
        List<String> dock = prefs.getDockApps();
        if (LauncherRules.moveItem(dock, from, delta)) {
            prefs.setDockApps(dock);
            rebuild();
        }
    }
}
