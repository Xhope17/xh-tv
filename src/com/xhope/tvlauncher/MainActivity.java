package com.xhope.tvlauncher;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {

    private static final int REQ_PICK_IMAGE = 1001;
    private static final int REQ_STORAGE_PERM = 1002;

    private Prefs prefs;
    private FrameLayout root;
    private ImageView bgImage;
    private View dimOverlay;
    private LinearLayout headerBar;
    private LinearLayout clockContainer;
    private TextClock clockView;
    private TextView dateView;
    private LinearLayout gearButton;
    private TextView reorderBanner;
    private ScrollView scrollView;
    private LinearLayout gridContainer;

    private final List<AppEntry> allApps = new ArrayList<>();
    private final List<AppEntry> visibleApps = new ArrayList<>();
    private final List<View> cardHolders = new ArrayList<>();

    private boolean reorderMode = false;
    private String reorderPkg = null;
    private String lastFocusedPkg = null;

    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private final Runnable dateTick = new Runnable() {
        @Override
        public void run() {
            updateDateText();
            clockHandler.postDelayed(this, 30000);
        }
    };

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadAppsAsync();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        buildUi();
        applyWallpaper();
        applyClockConfig();
        loadAppsAsync();

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        registerReceiver(pkgReceiver, filter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        updateDateText();
        clockHandler.removeCallbacks(dateTick);
        clockHandler.postDelayed(dateTick, 30000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        clockHandler.removeCallbacks(dateTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { unregisterReceiver(pkgReceiver); } catch (Throwable ignored) {}
    }

    private void hideSystemBars() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A0D18);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // Background layer
        bgImage = new ImageView(this);
        bgImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(bgImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Configurable dim overlay
        dimOverlay = new View(this);
        root.addView(dimOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Soft top vignette for clock readability
        View topVignette = new View(this);
        GradientDrawable vig = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x70000000, 0x00000000});
        topVignette.setBackground(vig);
        root.addView(topVignette, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiFactory.dp(this, 180)));

        // Main vertical content
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);

        // Header bar (clock + subtle settings icon)
        headerBar = new LinearLayout(this);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setPadding(UiFactory.dp(this, 56), UiFactory.dp(this, 30), UiFactory.dp(this, 56), UiFactory.dp(this, 16));
        headerBar.setClipChildren(false);
        headerBar.setClipToPadding(false);

        clockContainer = new LinearLayout(this);
        clockContainer.setOrientation(LinearLayout.VERTICAL);

        clockView = new TextClock(this);
        clockView.setTextColor(0xF2FFFFFF);
        clockView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clockView.setShadowLayer(12f, 0f, 3f, 0x66000000);
        clockContainer.addView(clockView);

        dateView = new TextView(this);
        dateView.setTextColor(0xB8FFFFFF);
        dateView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        dateView.setLetterSpacing(0.04f);
        dateView.setShadowLayer(8f, 0f, 2f, 0x55000000);
        clockContainer.addView(dateView);

        gearButton = new LinearLayout(this);
        gearButton.setOrientation(LinearLayout.HORIZONTAL);
        gearButton.setGravity(Gravity.CENTER);
        gearButton.setFocusable(true);
        gearButton.setFocusableInTouchMode(false);
        int gearBtnSize = UiFactory.dp(this, 42);
        gearButton.setBackground(UiFactory.glassButtonBg(this, 21));
        final ImageView gearIcon = new ImageView(this);
        gearIcon.setImageDrawable(UiFactory.makeGearIcon(0xDDFFFFFF, UiFactory.dp(this, 22)));
        gearButton.addView(gearIcon, new LinearLayout.LayoutParams(UiFactory.dp(this, 22), UiFactory.dp(this, 22)));
        gearButton.setLayoutParams(new LinearLayout.LayoutParams(gearBtnSize, gearBtnSize));
        gearButton.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                gearIcon.setImageDrawable(UiFactory.makeGearIcon(hasFocus ? 0xFF11131A : 0xDDFFFFFF, UiFactory.dp(MainActivity.this, 22)));
                v.animate().scaleX(hasFocus ? 1.12f : 1f).scaleY(hasFocus ? 1.12f : 1f).setDuration(140).start();
            }
        });
        gearButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettingsDialog();
            }
        });

        content.addView(headerBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Reorder pill banner (hidden unless reordering)
        reorderBanner = new TextView(this);
        reorderBanner.setText("Modo reordenar · Usa las flechas para mover · OK para guardar");
        reorderBanner.setTextColor(0xFF11131A);
        reorderBanner.setTextSize(14);
        reorderBanner.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        reorderBanner.setPadding(UiFactory.dp(this, 22), UiFactory.dp(this, 9), UiFactory.dp(this, 22), UiFactory.dp(this, 9));
        reorderBanner.setBackground(UiFactory.roundRect(0xF0FFFFFF, UiFactory.dp(this, 20), 0, 0));
        reorderBanner.setVisibility(View.GONE);
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rbLp.gravity = Gravity.CENTER_HORIZONTAL;
        rbLp.bottomMargin = UiFactory.dp(this, 10);
        content.addView(reorderBanner, rbLp);

        // Scrollable app grid
        scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scrollView.setClipChildren(false);
        scrollView.setClipToPadding(false);
        scrollView.setFillViewport(false);

        gridContainer = new LinearLayout(this);
        gridContainer.setOrientation(LinearLayout.VERTICAL);
        gridContainer.setPadding(UiFactory.dp(this, 56), UiFactory.dp(this, 14), UiFactory.dp(this, 56), UiFactory.dp(this, 60));
        gridContainer.setClipChildren(false);
        gridContainer.setClipToPadding(false);

        scrollView.addView(gridContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
    }

    private void applyWallpaper() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        Drawable d = null;
        if (prefs.isUseCustomWallpaper()) {
            d = WallpaperHelper.loadCustomWallpaper(this, prefs.getCustomWallpaperPath(), dm.widthPixels, dm.heightPixels);
        }
        if (d == null) {
            d = WallpaperHelper.buildPresetDrawable(this, prefs.getBgPreset());
        }
        bgImage.setImageDrawable(d);
        int dimAlpha = prefs.isUseCustomWallpaper() ? Math.round((prefs.getDimLevel() / 100f) * 255f) : 0;
        dimOverlay.setBackgroundColor(Color.argb(dimAlpha, 0, 0, 0));
    }

    private void applyClockConfig() {
        headerBar.removeAllViews();

        int pos = prefs.getClockPosition();
        boolean is24 = prefs.isClock24h();
        int size = prefs.getClockSize();

        if (is24) {
            clockView.setFormat12Hour("HH:mm");
            clockView.setFormat24Hour("HH:mm");
        } else {
            clockView.setFormat12Hour("h:mm a");
            clockView.setFormat24Hour("h:mm a");
        }

        float timeSp;
        float dateSp;
        if (pos == Prefs.CLOCK_CENTER_LARGE) {
            timeSp = size == Prefs.CLOCK_SIZE_SMALL ? 44 : (size == Prefs.CLOCK_SIZE_LARGE ? 74 : 58);
            dateSp = size == Prefs.CLOCK_SIZE_SMALL ? 14 : (size == Prefs.CLOCK_SIZE_LARGE ? 19 : 16);
        } else {
            timeSp = size == Prefs.CLOCK_SIZE_SMALL ? 22 : (size == Prefs.CLOCK_SIZE_LARGE ? 38 : 30);
            dateSp = size == Prefs.CLOCK_SIZE_SMALL ? 12 : (size == Prefs.CLOCK_SIZE_LARGE ? 16 : 13);
        }
        clockView.setTextSize(timeSp);
        dateView.setTextSize(dateSp);
        dateView.setVisibility(prefs.isShowDate() ? View.VISIBLE : View.GONE);
        updateDateText();

        View spacer = new View(this);
        LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, 1, 1f);

        if (pos == Prefs.CLOCK_HIDDEN) {
            headerBar.addView(spacer, spacerLp);
            headerBar.addView(gearButton);
        } else if (pos == Prefs.CLOCK_TOP_LEFT) {
            clockContainer.setGravity(Gravity.START);
            headerBar.addView(clockContainer);
            headerBar.addView(spacer, spacerLp);
            headerBar.addView(gearButton);
        } else if (pos == Prefs.CLOCK_CENTER_LARGE) {
            clockContainer.setGravity(Gravity.CENTER_HORIZONTAL);
            View leftBalance = new View(this);
            headerBar.addView(leftBalance, new LinearLayout.LayoutParams(UiFactory.dp(this, 42), 1));
            headerBar.addView(spacer, spacerLp);
            headerBar.addView(clockContainer);
            View rightSpacer = new View(this);
            headerBar.addView(rightSpacer, new LinearLayout.LayoutParams(0, 1, 1f));
            headerBar.addView(gearButton);
        } else { // TOP_RIGHT
            clockContainer.setGravity(Gravity.END);
            headerBar.addView(gearButton);
            headerBar.addView(spacer, spacerLp);
            headerBar.addView(clockContainer);
        }
    }

    private void updateDateText() {
        SimpleDateFormat sdf = new SimpleDateFormat("EEE, d MMM", new Locale("es", "ES"));
        String txt = sdf.format(new Date()).replace(".", "");
        if (!txt.isEmpty()) {
            txt = txt.substring(0, 1).toUpperCase(Locale.ROOT) + txt.substring(1);
        }
        dateView.setText(txt);
    }

    private void loadAppsAsync() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AppEntry> loaded = queryInstalledApps();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        allApps.clear();
                        allApps.addAll(loaded);
                        rebuildGrid();
                    }
                });
            }
        }).start();
    }

    private List<AppEntry> queryInstalledApps() {
        PackageManager pm = getPackageManager();
        String selfPkg = getPackageName();
        Map<String, AppEntry> map = new HashMap<>();

        // 1. Leanback TV apps first (preferred for banner assets)
        Intent tvIntent = new Intent(Intent.ACTION_MAIN);
        tvIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        List<ResolveInfo> tvList = pm.queryIntentActivities(tvIntent, 0);
        for (ResolveInfo ri : tvList) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(selfPkg)) continue;
            if (map.containsKey(pkg)) continue;
            ComponentName cn = new ComponentName(pkg, ri.activityInfo.name);
            String label = safeLabel(ri.loadLabel(pm), pkg);
            AppEntry entry = new AppEntry(label, pkg, cn, true);
            try { entry.banner = ri.activityInfo.loadBanner(pm); } catch (Throwable ignored) {}
            if (entry.banner == null) {
                try { entry.banner = pm.getApplicationBanner(pkg); } catch (Throwable ignored) {}
            }
            try { entry.icon = ri.loadIcon(pm); } catch (Throwable ignored) {}
            entry.dominantColor = UiFactory.extractDominantColor(entry.icon);
            map.put(pkg, entry);
        }

        // 2. Standard phone/sideloaded launcher apps (if enabled)
        if (prefs.isShowSideloaded()) {
            Intent stdIntent = new Intent(Intent.ACTION_MAIN);
            stdIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> stdList = pm.queryIntentActivities(stdIntent, 0);
            for (ResolveInfo ri : stdList) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(selfPkg) || map.containsKey(pkg)) continue;
                ComponentName cn = new ComponentName(pkg, ri.activityInfo.name);
                String label = safeLabel(ri.loadLabel(pm), pkg);
                AppEntry entry = new AppEntry(label, pkg, cn, false);
                try { entry.icon = ri.loadIcon(pm); } catch (Throwable ignored) {}
                entry.dominantColor = UiFactory.extractDominantColor(entry.icon);
                map.put(pkg, entry);
            }
        }

        return new ArrayList<>(map.values());
    }

    private String safeLabel(CharSequence cs, String fallback) {
        if (cs == null || cs.length() == 0) return fallback;
        return cs.toString().trim();
    }

    private void rebuildGrid() {
        Set<String> hidden = prefs.getHiddenApps();
        Set<String> pinned = prefs.getPinnedApps();
        final List<String> order = prefs.getAppOrder();
        final Map<String, Integer> orderIdx = new HashMap<>();
        for (int i = 0; i < order.size(); i++) {
            orderIdx.put(order.get(i), i);
        }

        visibleApps.clear();
        for (AppEntry e : allApps) {
            if (hidden.contains(e.packageName)) continue;
            e.isPinned = pinned.contains(e.packageName);
            visibleApps.add(e);
        }

        Collections.sort(visibleApps, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                if (a.isPinned != b.isPinned) return a.isPinned ? -1 : 1;
                Integer ia = orderIdx.get(a.packageName);
                Integer ib = orderIdx.get(b.packageName);
                if (ia != null && ib != null) return Integer.compare(ia, ib);
                if (ia != null) return -1;
                if (ib != null) return 1;
                return a.label.compareToIgnoreCase(b.label);
            }
        });

        gridContainer.removeAllViews();
        cardHolders.clear();

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int cols = prefs.getColumns();
        int sidePad = UiFactory.dp(this, 56);
        int gap = UiFactory.dp(this, cols >= 6 ? 16 : 22);
        int availW = dm.widthPixels - (sidePad * 2);
        int cardW = (availW - gap * (cols - 1)) / cols;
        boolean wide = prefs.getCardStyle() == Prefs.CARD_WIDE;
        int cardH = wide ? Math.round(cardW * 9f / 16f) : cardW;
        int labelMode = prefs.getLabelMode();

        int rows = (visibleApps.size() + cols - 1) / cols;
        View viewToFocus = null;

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = UiFactory.dp(this, labelMode == Prefs.LABEL_HIDDEN ? 22 : 18);

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx >= visibleApps.size()) {
                    View empty = new View(this);
                    LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(cardW, 1);
                    if (c < cols - 1) elp.rightMargin = gap;
                    row.addView(empty, elp);
                    continue;
                }

                final AppEntry entry = visibleApps.get(idx);
                final View itemView = createAppCard(entry, cardW, cardH, wide, labelMode, idx);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (c < cols - 1) ilp.rightMargin = gap;
                row.addView(itemView, ilp);
                cardHolders.add(itemView);

                if (reorderMode && entry.packageName.equals(reorderPkg)) {
                    viewToFocus = itemView;
                } else if (!reorderMode && entry.packageName.equals(lastFocusedPkg)) {
                    viewToFocus = itemView;
                }
            }
            gridContainer.addView(row, rowLp);
        }

        if (visibleApps.isEmpty()) {
            TextView emptyTxt = new TextView(this);
            emptyTxt.setText("No hay aplicaciones visibles. Abre Ajustes para restaurarlas.");
            emptyTxt.setTextColor(0xBBFFFFFF);
            emptyTxt.setTextSize(17);
            emptyTxt.setGravity(Gravity.CENTER);
            emptyTxt.setPadding(0, UiFactory.dp(this, 80), 0, 0);
            gridContainer.addView(emptyTxt);
        }

        final View target = viewToFocus != null ? viewToFocus : (cardHolders.isEmpty() ? gearButton : cardHolders.get(0));
        if (target != null) {
            target.post(new Runnable() {
                @Override
                public void run() {
                    target.requestFocus();
                }
            });
        }
    }

    private View createAppCard(final AppEntry entry, int cardW, int cardH, boolean wide, final int labelMode, final int index) {
        final LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setFocusable(true);
        wrapper.setFocusableInTouchMode(false);
        wrapper.setClipChildren(false);
        wrapper.setClipToPadding(false);
        wrapper.setTag(entry.packageName);

        final FrameLayout card = new FrameLayout(this);
        card.setLayoutParams(new LinearLayout.LayoutParams(cardW, cardH));
        float radius = UiFactory.dp(this, wide ? 16 : 22);
        UiFactory.applyRoundedClip(card, radius);

        // Card image content
        if (wide && entry.banner != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.banner);
            card.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            card.setBackground(UiFactory.cardBackdrop(entry.dominantColor));
            if (entry.icon != null) {
                int iconSize = Math.round(Math.min(cardW, cardH) * (wide ? 0.56f : 0.62f));
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageDrawable(entry.icon);
                FrameLayout.LayoutParams icLp = new FrameLayout.LayoutParams(iconSize, iconSize);
                icLp.gravity = Gravity.CENTER;
                card.addView(iv, icLp);
            }
        }

        // Subtle focus border overlay (Apple TV glass ring)
        final boolean isBeingReordered = reorderMode && entry.packageName.equals(reorderPkg);
        final View focusRing = new View(this);
        final GradientDrawable normalRing = UiFactory.roundRect(0x00000000, radius, 0x24FFFFFF, UiFactory.dp(this, 1));
        final GradientDrawable focusedRing = UiFactory.roundRect(0x10FFFFFF, radius, 0xF2FFFFFF, UiFactory.dp(this, 3));
        final GradientDrawable reorderRing = UiFactory.roundRect(0x14FFD666, radius, 0xFFFFD666, UiFactory.dp(this, 4));
        focusRing.setBackground(isBeingReordered ? reorderRing : normalRing);
        card.addView(focusRing, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Pinned tiny star indicator
        if (entry.isPinned) {
            ImageView star = new ImageView(this);
            int ss = UiFactory.dp(this, 20);
            star.setImageDrawable(UiFactory.makeStarBadge(ss));
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ss, ss);
            slp.gravity = Gravity.TOP | Gravity.END;
            slp.topMargin = UiFactory.dp(this, 8);
            slp.rightMargin = UiFactory.dp(this, 8);
            card.addView(star, slp);
        }

        wrapper.addView(card);

        // Label below card
        final TextView label = new TextView(this);
        label.setText(entry.label);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setTextSize(13.5f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setShadowLayer(6f, 0f, 2f, 0x99000000);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = UiFactory.dp(this, 8);
        label.setLayoutParams(llp);

        if (labelMode == Prefs.LABEL_HIDDEN) {
            label.setVisibility(View.GONE);
        } else if (labelMode == Prefs.LABEL_FOCUS) {
            label.setAlpha(isBeingReordered ? 1f : 0f);
            label.setTextColor(0xFFFFFFFF);
        } else {
            label.setAlpha(0.76f);
            label.setTextColor(0xFFFFFFFF);
        }
        wrapper.addView(label);

        final DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
        wrapper.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) lastFocusedPkg = entry.packageName;
                boolean active = hasFocus || (reorderMode && entry.packageName.equals(reorderPkg));
                float scale = active ? 1.08f : 1.0f;
                v.animate().scaleX(scale).scaleY(scale).translationZ(active ? 18f : 0f)
                        .setDuration(160).setInterpolator(interp).start();
                focusRing.setBackground((reorderMode && entry.packageName.equals(reorderPkg))
                        ? reorderRing : (hasFocus ? focusedRing : normalRing));
                if (labelMode == Prefs.LABEL_FOCUS) {
                    label.animate().alpha(active ? 1f : 0f).setDuration(140).start();
                } else if (labelMode == Prefs.LABEL_ALWAYS) {
                    label.animate().alpha(active ? 1f : 0.72f).setDuration(140).start();
                }
            }
        });

        wrapper.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (reorderMode) {
                    exitReorderMode();
                } else {
                    launchApp(entry);
                }
            }
        });

        wrapper.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!reorderMode) {
                    showAppContextMenu(entry);
                }
                return true;
            }
        });

        wrapper.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (reorderMode && entry.packageName.equals(reorderPkg)) {
                    int cols = prefs.getColumns();
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { moveApp(index, -1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { moveApp(index, 1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP) { moveApp(index, -cols); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { moveApp(index, cols); return true; }
                    if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                        exitReorderMode();
                        return true;
                    }
                }
                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    showAppContextMenu(entry);
                    return true;
                }
                return false;
            }
        });

        return wrapper;
    }

    private void launchApp(AppEntry entry) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(entry.isTvApp ? Intent.CATEGORY_LEANBACK_LAUNCHER : Intent.CATEGORY_LAUNCHER);
            i.setComponent(entry.componentName);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
        } catch (Throwable t) {
            Intent fallback = getPackageManager().getLeanbackLaunchIntentForPackage(entry.packageName);
            if (fallback == null) fallback = getPackageManager().getLaunchIntentForPackage(entry.packageName);
            if (fallback != null) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(fallback);
            } else {
                Toast.makeText(this, "No se pudo abrir " + entry.label, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void enterReorderMode(String pkg) {
        reorderMode = true;
        reorderPkg = pkg;
        reorderBanner.setVisibility(View.VISIBLE);
        rebuildGrid();
    }

    private void exitReorderMode() {
        reorderMode = false;
        reorderPkg = null;
        reorderBanner.setVisibility(View.GONE);
        rebuildGrid();
    }

    private void moveApp(int fromIdx, int delta) {
        int toIdx = fromIdx + delta;
        if (toIdx < 0 || toIdx >= visibleApps.size() || fromIdx == toIdx) return;

        AppEntry moved = visibleApps.get(fromIdx);
        AppEntry target = visibleApps.get(toIdx);
        // Keep pin consistency when crossing pinned boundary
        if (moved.isPinned != target.isPinned) {
            Set<String> pinned = prefs.getPinnedApps();
            if (target.isPinned) pinned.add(moved.packageName);
            else pinned.remove(moved.packageName);
            prefs.setPinnedApps(pinned);
            moved.isPinned = target.isPinned;
        }

        visibleApps.remove(fromIdx);
        visibleApps.add(toIdx, moved);

        List<String> newOrder = new ArrayList<>();
        for (AppEntry e : visibleApps) newOrder.add(e.packageName);
        prefs.setAppOrder(newOrder);
        rebuildGrid();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (reorderMode && keyCode == KeyEvent.KEYCODE_BACK) {
            exitReorderMode();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            showSettingsDialog();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // Home launcher shouldn't close on back
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ==================== DIALOGS ====================

    private Dialog createGlassDialog(int widthDp) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.55f);
            w.setLayout(UiFactory.dp(this, widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        return d;
    }

    private LinearLayout createModalPanel(String title, String subtitle) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(UiFactory.roundRect(0xE8161922, UiFactory.dp(this, 22), 0x33FFFFFF, UiFactory.dp(this, 1)));
        panel.setPadding(UiFactory.dp(this, 26), UiFactory.dp(this, 22), UiFactory.dp(this, 26), UiFactory.dp(this, 22));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(21);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        panel.addView(t);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = new TextView(this);
            sub.setText(subtitle);
            sub.setTextColor(0x99FFFFFF);
            sub.setTextSize(13);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = UiFactory.dp(this, 2);
            slp.bottomMargin = UiFactory.dp(this, 14);
            panel.addView(sub, slp);
        } else {
            View sp = new View(this);
            panel.addView(sp, new LinearLayout.LayoutParams(1, UiFactory.dp(this, 14)));
        }
        return panel;
    }

    private View createMenuRow(String label, String value, final Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(false);
        row.setBackground(UiFactory.menuRowBg(this));
        row.setPadding(UiFactory.dp(this, 18), UiFactory.dp(this, 13), UiFactory.dp(this, 18), UiFactory.dp(this, 13));

        final TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(0xF0FFFFFF);
        l.setTextSize(15.5f);
        l.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView v = value != null ? new TextView(this) : null;
        if (v != null) {
            v.setText(value);
            v.setTextColor(0xB3FFFFFF);
            v.setTextSize(14f);
            row.addView(v, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean hasFocus) {
                l.setTextColor(hasFocus ? 0xFF10131A : 0xF0FFFFFF);
                if (v != null) v.setTextColor(hasFocus ? 0xCC10131A : 0xB3FFFFFF);
            }
        });
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onClick.run();
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiFactory.dp(this, 8);
        row.setLayoutParams(lp);
        return row;
    }

    private void addSectionHeader(LinearLayout parent, String text) {
        TextView h = new TextView(this);
        h.setText(text.toUpperCase(Locale.ROOT));
        h.setTextColor(0x88FFFFFF);
        h.setTextSize(11.5f);
        h.setLetterSpacing(0.10f);
        h.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiFactory.dp(this, 10);
        lp.bottomMargin = UiFactory.dp(this, 6);
        parent.addView(h, lp);
    }

    private void showAppContextMenu(final AppEntry entry) {
        final Dialog d = createGlassDialog(380);
        LinearLayout panel = createModalPanel(entry.label, entry.isPinned ? "Fijada en favoritos" : "Opciones rápidas");

        panel.addView(createMenuRow("Abrir aplicación", null, new Runnable() {
            @Override
            public void run() { d.dismiss(); launchApp(entry); }
        }));
        panel.addView(createMenuRow(
                entry.isPinned ? "Quitar de favoritos" : "Fijar arriba (Favoritos)", null,
                new Runnable() {
                    @Override
                    public void run() {
                        Set<String> pinned = prefs.getPinnedApps();
                        if (entry.isPinned) pinned.remove(entry.packageName);
                        else pinned.add(entry.packageName);
                        prefs.setPinnedApps(pinned);
                        d.dismiss();
                        rebuildGrid();
                    }
                }));
        panel.addView(createMenuRow("Mover / Reordenar con flechas", null, new Runnable() {
            @Override
            public void run() {
                d.dismiss();
                enterReorderMode(entry.packageName);
            }
        }));
        panel.addView(createMenuRow("Ocultar del inicio", null, new Runnable() {
            @Override
            public void run() {
                Set<String> hidden = prefs.getHiddenApps();
                hidden.add(entry.packageName);
                prefs.setHiddenApps(hidden);
                d.dismiss();
                rebuildGrid();
            }
        }));
        panel.addView(createMenuRow("Información de la app", null, new Runnable() {
            @Override
            public void run() {
                d.dismiss();
                try {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    i.setData(Uri.parse("package:" + entry.packageName));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Throwable ignored) {}
            }
        }));

        d.setContentView(panel);
        d.show();
    }

    private void showSettingsDialog() {
        final Dialog d = createGlassDialog(520);
        final LinearLayout panel = createModalPanel("Ajustes de xh-tv", "Todos los cambios se aplican al instante");

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        final Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] = new Runnable() {
            @Override
            public void run() {
                int focusIdx = -1;
                View focused = list.getFocusedChild();
                if (focused != null) focusIdx = list.indexOfChild(focused);
                list.removeAllViews();

                addSectionHeader(list, "Fondo de pantalla");
                String wpVal = prefs.isUseCustomWallpaper()
                        ? "Imagen personalizada"
                        : WallpaperHelper.PRESET_NAMES[Math.max(0, Math.min(WallpaperHelper.PRESET_NAMES.length - 1, prefs.getBgPreset()))];
                list.addView(createMenuRow("Cambiar degradado", wpVal, new Runnable() {
                    @Override
                    public void run() {
                        int next = prefs.isUseCustomWallpaper() ? 0 : (prefs.getBgPreset() + 1) % WallpaperHelper.PRESET_NAMES.length;
                        prefs.setBgPreset(next);
                        applyWallpaper();
                        refreshRef[0].run();
                    }
                }));
                list.addView(createMenuRow("Elegir imagen propia (PC / TV)", "Galería / Carpeta", new Runnable() {
                    @Override
                    public void run() {
                        d.dismiss();
                        showWallpaperPickerDialog();
                    }
                }));
                list.addView(createMenuRow("Oscurecer fondo", prefs.getDimLevel() + "%", new Runnable() {
                    @Override
                    public void run() {
                        int[] steps = {0, 15, 25, 40, 55, 70};
                        int cur = prefs.getDimLevel();
                        int next = steps[0];
                        for (int i = 0; i < steps.length; i++) {
                            if (steps[i] == cur) { next = steps[(i + 1) % steps.length]; break; }
                        }
                        prefs.setDimLevel(next);
                        applyWallpaper();
                        refreshRef[0].run();
                    }
                }));

                addSectionHeader(list, "Reloj y fecha");
                final String[] posNames = {"Arriba derecha", "Arriba izquierda", "Centro grande", "Oculto"};
                list.addView(createMenuRow("Posición", posNames[prefs.getClockPosition()], new Runnable() {
                    @Override
                    public void run() {
                        prefs.setClockPosition((prefs.getClockPosition() + 1) % 4);
                        applyClockConfig();
                        refreshRef[0].run();
                    }
                }));
                list.addView(createMenuRow("Formato de hora", prefs.isClock24h() ? "24 horas" : "12 horas", new Runnable() {
                    @Override
                    public void run() {
                        prefs.setClock24h(!prefs.isClock24h());
                        applyClockConfig();
                        refreshRef[0].run();
                    }
                }));
                list.addView(createMenuRow("Mostrar fecha", prefs.isShowDate() ? "Sí" : "No", new Runnable() {
                    @Override
                    public void run() {
                        prefs.setShowDate(!prefs.isShowDate());
                        applyClockConfig();
                        refreshRef[0].run();
                    }
                }));
                final String[] sizeNames = {"Discreto", "Mediano", "Grande"};
                list.addView(createMenuRow("Tamaño del reloj", sizeNames[prefs.getClockSize()], new Runnable() {
                    @Override
                    public void run() {
                        prefs.setClockSize((prefs.getClockSize() + 1) % 3);
                        applyClockConfig();
                        refreshRef[0].run();
                    }
                }));

                addSectionHeader(list, "Cuadrícula y tarjetas");
                list.addView(createMenuRow("Columnas", prefs.getColumns() + " por fila", new Runnable() {
                    @Override
                    public void run() {
                        int next = prefs.getColumns() == 6 ? 4 : prefs.getColumns() + 1;
                        prefs.setColumns(next);
                        rebuildGrid();
                        refreshRef[0].run();
                    }
                }));
                list.addView(createMenuRow("Estilo de tarjetas", prefs.getCardStyle() == Prefs.CARD_WIDE ? "Panorámica 16:9" : "Cuadrada redondeada", new Runnable() {
                    @Override
                    public void run() {
                        prefs.setCardStyle(prefs.getCardStyle() == Prefs.CARD_WIDE ? Prefs.CARD_SQUARE : Prefs.CARD_WIDE);
                        rebuildGrid();
                        refreshRef[0].run();
                    }
                }));
                final String[] lblNames = {"Solo al enfocar", "Siempre visible", "Ocultos"};
                list.addView(createMenuRow("Nombres de apps", lblNames[prefs.getLabelMode()], new Runnable() {
                    @Override
                    public void run() {
                        prefs.setLabelMode((prefs.getLabelMode() + 1) % 3);
                        rebuildGrid();
                        refreshRef[0].run();
                    }
                }));

                addSectionHeader(list, "Aplicaciones");
                int hiddenCount = prefs.getHiddenApps().size();
                list.addView(createMenuRow("Apps ocultas", hiddenCount + " ocultas", new Runnable() {
                    @Override
                    public void run() {
                        d.dismiss();
                        showHiddenAppsDialog();
                    }
                }));
                list.addView(createMenuRow("Mostrar apps sideloaded", prefs.isShowSideloaded() ? "Sí" : "No", new Runnable() {
                    @Override
                    public void run() {
                        prefs.setShowSideloaded(!prefs.isShowSideloaded());
                        loadAppsAsync();
                        refreshRef[0].run();
                    }
                }));
                list.addView(createMenuRow("Restablecer orden de apps", null, new Runnable() {
                    @Override
                    public void run() {
                        prefs.clearAppOrder();
                        rebuildGrid();
                        Toast.makeText(MainActivity.this, "Orden restablecido", Toast.LENGTH_SHORT).show();
                    }
                }));

                addSectionHeader(list, "Televisor");
                list.addView(createMenuRow("Ajustes del sistema TV", null, new Runnable() {
                    @Override
                    public void run() {
                        d.dismiss();
                        try { startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                        catch (Throwable ignored) {}
                    }
                }));

                if (focusIdx >= 0 && focusIdx < list.getChildCount()) {
                    list.getChildAt(focusIdx).requestFocus();
                }
            }
        };

        refreshRef[0].run();
        sv.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiFactory.dp(this, 440));
        panel.addView(sv, svLp);

        d.setContentView(panel);
        d.show();
    }

    private void showHiddenAppsDialog() {
        final Dialog d = createGlassDialog(420);
        final Set<String> hidden = prefs.getHiddenApps();
        LinearLayout panel = createModalPanel("Apps ocultas", "Pulsa OK en una app para volver a mostrarla");

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        if (hidden.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("No tienes ninguna aplicación oculta.");
            tv.setTextColor(0xAAFFFFFF);
            tv.setTextSize(15);
            tv.setPadding(0, UiFactory.dp(this, 16), 0, UiFactory.dp(this, 16));
            list.addView(tv);
        } else {
            for (final String pkg : hidden) {
                String label = pkg;
                for (AppEntry e : allApps) {
                    if (e.packageName.equals(pkg)) { label = e.label; break; }
                }
                final String finalLabel = label;
                list.addView(createMenuRow(finalLabel, "Mostrar", new Runnable() {
                    @Override
                    public void run() {
                        Set<String> h = prefs.getHiddenApps();
                        h.remove(pkg);
                        prefs.setHiddenApps(h);
                        rebuildGrid();
                        d.dismiss();
                        showHiddenAppsDialog();
                    }
                }));
            }
        }

        sv.addView(list);
        panel.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.min(UiFactory.dp(this, 360), ViewGroup.LayoutParams.WRAP_CONTENT)));
        d.setContentView(panel);
        d.show();
    }

    private void showWallpaperPickerDialog() {
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE_PERM);
        }

        final Dialog d = createGlassDialog(500);
        LinearLayout panel = createModalPanel(
                "Elegir imagen de fondo",
                "Copia imágenes a /sdcard/Pictures/Launcher o abre el explorador");

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        list.addView(createMenuRow("Abrir explorador de archivos", "Elegir foto", new Runnable() {
            @Override
            public void run() {
                d.dismiss();
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("image/*");
                    startActivityForResult(i, REQ_PICK_IMAGE);
                } catch (Throwable t) {
                    Toast.makeText(MainActivity.this, "No hay explorador instalado en la TV", Toast.LENGTH_SHORT).show();
                }
            }
        }));

        List<File> files = WallpaperHelper.findLocalImages(this);
        if (!files.isEmpty()) {
            addSectionHeader(list, "Imágenes encontradas en la TV");
            for (final File f : files) {
                String tag = f.getParentFile() != null ? f.getParentFile().getName() : "";
                list.addView(createMenuRow(f.getName(), tag, new Runnable() {
                    @Override
                    public void run() {
                        prefs.setCustomWallpaper(f.getAbsolutePath());
                        applyWallpaper();
                        d.dismiss();
                        Toast.makeText(MainActivity.this, "Fondo actualizado", Toast.LENGTH_SHORT).show();
                    }
                }));
            }
        } else {
            TextView tip = new TextView(this);
            tip.setText("Aún no se encontraron imágenes locales.\nPuedes enviarme una imagen desde tu laptop y la pongo directo en la TV.");
            tip.setTextColor(0x99FFFFFF);
            tip.setTextSize(13.5f);
            tip.setPadding(UiFactory.dp(this, 6), UiFactory.dp(this, 10), UiFactory.dp(this, 6), UiFactory.dp(this, 10));
            list.addView(tip);
        }

        sv.addView(list);
        panel.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiFactory.dp(this, 360)));
        d.setContentView(panel);
        d.show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            String saved = WallpaperHelper.copyUriToInternal(this, data.getData());
            if (saved != null) {
                prefs.setCustomWallpaper(saved);
                applyWallpaper();
                Toast.makeText(this, "Fondo aplicado", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "No se pudo cargar la imagen", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
