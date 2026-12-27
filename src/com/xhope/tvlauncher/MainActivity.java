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
import android.database.ContentObserver;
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
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final int REQ_PICK_IMAGE = 1001;
    private static final int REQ_STORAGE_PERM = 1002;
    private static final int MAX_DOCK_APPS = 6;

    private static final String[] PREFERRED_DOCK = {
            "com.google.android.youtube.tv",
            "com.netflix.ninja",
            "com.wbd.stream",
            "com.amazon.amazonvideo.livingroom",
            "com.crunchyroll.crunchyroid",
            "com.stremio.one",
            "tv.twitch.android.app",
            "com.mercadolibre.android.mplay_tv"
    };

    private Prefs prefs;
    private FrameLayout root;
    private ImageView bgImage;
    private ImageView fgDepthImage;
    private View dimOverlay;
    private View bottomScrim;

    private LinearLayout gearButton;
    private LinearLayout metaHeaderBox;
    private LinearLayout heroClockBox;
    private LinearLayout weatherRow;
    private ImageView weatherIcon;
    private TextView weatherText;
    private TextView heroDateView;
    private TextClock heroClockView;

    private LinearLayout continueSection;
    private TextView continueHeader;
    private TextView continueHideBtn;
    private TextView showContinuePill;
    private LinearLayout continueRow;

    private final List<WatchNextHelper.Item> cachedWatchItems = new ArrayList<>();
    private final List<AppEntry> cachedRecentItems = new ArrayList<>();
    private int watchWindowStart = 0;
    private int recentWindowStart = 0;

    private LinearLayout dockArea;
    private TextView dockFloatingLabel;
    private LinearLayout dockPill;
    private LinearLayout hiddenBarHandle;
    private View idleFocusAnchor;
    private LinearLayout bottomStack;
    private Dialog settingsDialogRef = null;
    private View wallpaperExplorerOverlay = null;

    private final List<AppEntry> allApps = new ArrayList<>();
    private final Map<String, AppEntry> appByPkg = new HashMap<>();
    private final List<View> dockFocusTargets = new ArrayList<>();

    private boolean dockReorderMode = false;
    private String dockReorderPkg = null;
    private TextView reorderHint;

    private Dialog drawerDialog = null;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExec = Executors.newSingleThreadExecutor();
    private Runnable pendingPreviewTask = null;
    private volatile int previewSeq = 0;
    private volatile int wnQuerySeq = 0;
    private String lastWatchNextSig = null;
    private boolean lastModeWasWatchNext = false;
    private boolean previewActive = false;
    private boolean currentDarkClock = false;
    private int currentDateColor = 0xF5FFFFFF;

    private final Runnable debouncedWnRefresh = new Runnable() {
        @Override
        public void run() {
            if (!isFinishing() && !allApps.isEmpty() && prefs.isWatchNextEnabled() && prefs.isShowContinueRow()) {
                refreshContinueRowAsync(true);
            }
        }
    };

    private final ContentObserver watchNextObserver = new ContentObserver(uiHandler) {
        @Override
        public void onChange(boolean selfChange) {
            uiHandler.removeCallbacks(debouncedWnRefresh);
            uiHandler.postDelayed(debouncedWnRefresh, 450L);
        }
    };

    private final Runnable dateTick = new Runnable() {
        @Override
        public void run() {
            updateDateText();
            uiHandler.postDelayed(this, 30000);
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
        buildHomeUi();
        applyWallpaper();
        applyClockAndWeatherConfig();
        loadWeather(false);
        loadAppsAsync();

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        registerReceiver(pkgReceiver, filter);

        try {
            getContentResolver().registerContentObserver(WatchNextHelper.WATCH_NEXT_URI, true, watchNextObserver);
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        updateDateText();
        loadWeather(false);
        uiHandler.removeCallbacks(dateTick);
        uiHandler.postDelayed(dateTick, 30000);
        if (!allApps.isEmpty()) {
            refreshContinueRowAsync(true);
            // Secondary silent refresh handles streaming apps that update Watch Next shortly after exit
            uiHandler.removeCallbacks(debouncedWnRefresh);
            uiHandler.postDelayed(debouncedWnRefresh, 2500L);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        uiHandler.removeCallbacks(dateTick);
        uiHandler.removeCallbacks(debouncedWnRefresh);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacksAndMessages(null);
        bgExec.shutdownNow();
        try { unregisterReceiver(pkgReceiver); } catch (Throwable ignored) {}
        try { getContentResolver().unregisterContentObserver(watchNextObserver); } catch (Throwable ignored) {}
        try { if (settingsDialogRef != null && settingsDialogRef.isShowing()) settingsDialogRef.dismiss(); } catch (Throwable ignored) {}
        try { if (drawerDialog != null && drawerDialog.isShowing()) drawerDialog.dismiss(); } catch (Throwable ignored) {}
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    private void buildHomeUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A0D18);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // 1. Full-bleed Wallpaper
        bgImage = new ImageView(this);
        bgImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(bgImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 2. Dim overlay for custom photos
        dimOverlay = new View(this);
        root.addView(dimOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 3. Soft subtle bottom vignette so Liquid Glass dock & row pop cleanly
        bottomScrim = new View(this);
        GradientDrawable bVig = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x5805070E, 0x1A05070E, 0x00000000});
        bottomScrim.setBackground(bVig);
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiFactory.dp(this, 290));
        bLp.gravity = Gravity.BOTTOM;
        root.addView(bottomScrim, bLp);

        // 4. Giant Hero Clock Layer (sits BEHIND foreground mountain/skyscraper depth mask!)
        heroClockBox = new LinearLayout(this);
        heroClockBox.setOrientation(LinearLayout.VERTICAL);
        heroClockBox.setGravity(Gravity.CENTER_HORIZONTAL);
        heroClockBox.setClipChildren(false);

        heroClockView = new TextClock(this);
        heroClockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heroClockView.setIncludeFontPadding(false);
        heroClockView.setLetterSpacing(-0.025f);
        heroClockView.setTextColor(0xF0FFFFFF);
        heroClockView.setShadowLayer(18f, 0f, 4f, 0x26000000);
        // Cache the giant gradient/shadow clock as a single GPU texture to avoid per-frame re-rasterization
        heroClockView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.gravity = Gravity.CENTER_HORIZONTAL;
        heroClockBox.addView(heroClockView, cLp);

        root.addView(heroClockBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 4b. Depth Effect foreground cutout layer (mountain/peak/dune/skyline sits IN FRONT OF the hero clock!)
        fgDepthImage = new ImageView(this);
        fgDepthImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        fgDepthImage.setVisibility(View.GONE);
        root.addView(fgDepthImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 4c. Weather + Date metadata sits IN FRONT of depth mask so spires never cut through text!
        metaHeaderBox = new LinearLayout(this);
        metaHeaderBox.setOrientation(LinearLayout.VERTICAL);
        metaHeaderBox.setGravity(Gravity.CENTER_HORIZONTAL);

        weatherRow = new LinearLayout(this);
        weatherRow.setOrientation(LinearLayout.HORIZONTAL);
        weatherRow.setGravity(Gravity.CENTER_VERTICAL);
        weatherIcon = new ImageView(this);
        weatherText = new TextView(this);
        weatherText.setTextColor(0xF5FFFFFF);
        weatherText.setTextSize(17);
        weatherText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        weatherText.setShadowLayer(12f, 0f, 2f, 0x88000000);
        weatherText.setPadding(UiFactory.dp(this, 6), 0, 0, 0);
        weatherRow.addView(weatherIcon, new LinearLayout.LayoutParams(UiFactory.dp(this, 20), UiFactory.dp(this, 20)));
        weatherRow.addView(weatherText);
        LinearLayout.LayoutParams wrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wrLp.gravity = Gravity.CENTER_HORIZONTAL;
        metaHeaderBox.addView(weatherRow, wrLp);

        heroDateView = new TextView(this);
        heroDateView.setTextColor(0xF5FFFFFF);
        heroDateView.setTextSize(19);
        heroDateView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heroDateView.setLetterSpacing(0.01f);
        heroDateView.setShadowLayer(14f, 0f, 2f, 0x99000000);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.gravity = Gravity.CENTER_HORIZONTAL;
        dLp.topMargin = UiFactory.dp(this, 3);
        metaHeaderBox.addView(heroDateView, dLp);

        root.addView(metaHeaderBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Move bottom vignette above the foreground cutout so dock stays legible
        root.removeView(bottomScrim);
        root.addView(bottomScrim, bLp);

        // 5. Minimal discreet top-right settings gear (no harsh circle border when idle)
        gearButton = new LinearLayout(this);
        gearButton.setOrientation(LinearLayout.HORIZONTAL);
        gearButton.setGravity(Gravity.CENTER);
        gearButton.setFocusable(true);
        gearButton.setFocusableInTouchMode(false);
        gearButton.setAlpha(0.42f);
        final GradientDrawable gearIdleBg = UiFactory.roundRect(0x00000000, UiFactory.dp(this, 16), 0x00000000, 0);
        final GradientDrawable gearFocusBg = UiFactory.roundRect(0x36FFFFFF, UiFactory.dp(this, 16), 0x66FFFFFF, UiFactory.dp(this, 1));
        gearButton.setBackground(gearIdleBg);
        final Drawable gearIconIdle = UiFactory.makeGearIcon(this, 0xE6FFFFFF, UiFactory.dp(this, 15));
        final Drawable gearIconFocus = UiFactory.makeGearIcon(this, 0xFFFFFFFF, UiFactory.dp(this, 15));
        final ImageView gearIcon = new ImageView(this);
        gearIcon.setImageDrawable(gearIconIdle);
        gearButton.addView(gearIcon, new LinearLayout.LayoutParams(UiFactory.dp(this, 15), UiFactory.dp(this, 15)));
        gearButton.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                gearButton.setBackground(hasFocus ? gearFocusBg : gearIdleBg);
                gearIcon.setImageDrawable(hasFocus ? gearIconFocus : gearIconIdle);
                v.animate().alpha(hasFocus ? 1f : 0.42f).scaleX(hasFocus ? 1.12f : 1f).scaleY(hasFocus ? 1.12f : 1f).setDuration(140).start();
            }
        });
        gearButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showSettingsDialog(); }
        });
        gearButton.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (prefs.isWatchNextEnabled()) {
                        if (continueSection.getVisibility() == View.VISIBLE && continueHideBtn.getVisibility() == View.VISIBLE) {
                            continueHideBtn.requestFocus();
                            return true;
                        }
                        if (showContinuePill != null && showContinuePill.getVisibility() == View.VISIBLE) {
                            showContinuePill.requestFocus();
                            return true;
                        }
                    }
                    if (prefs.isShowDock() && !dockFocusTargets.isEmpty()) {
                        dockFocusTargets.get(0).requestFocus();
                        return true;
                    }
                    if (idleFocusAnchor != null) {
                        idleFocusAnchor.requestFocus();
                        return true;
                    }
                }
                return false;
            }
        });
        FrameLayout.LayoutParams gLp = new FrameLayout.LayoutParams(UiFactory.dp(this, 30), UiFactory.dp(this, 30));
        gLp.gravity = Gravity.TOP | Gravity.END;
        gLp.topMargin = UiFactory.dp(this, 18);
        gLp.rightMargin = UiFactory.dp(this, 22);
        root.addView(gearButton, gLp);

        // Reorder hint pill (only visible while reordering bar)
        reorderHint = new TextView(this);
        reorderHint.setText("Reordenar barra · ◀ ▶ para mover · OK para guardar");
        reorderHint.setTextColor(0xFF11131A);
        reorderHint.setTextSize(13f);
        reorderHint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        reorderHint.setPadding(UiFactory.dp(this, 20), UiFactory.dp(this, 8), UiFactory.dp(this, 20), UiFactory.dp(this, 8));
        reorderHint.setBackground(UiFactory.roundRect(0xF2FFFFFF, UiFactory.dp(this, 20), 0, 0));
        reorderHint.setVisibility(View.GONE);
        FrameLayout.LayoutParams rhLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rhLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        rhLp.topMargin = UiFactory.dp(this, 24);
        root.addView(reorderHint, rhLp);

        // 6. Bottom Stack: "Seguir viendo / Recientes" row + Liquid Glass Dock
        bottomStack = new LinearLayout(this);
        bottomStack.setOrientation(LinearLayout.VERTICAL);
        bottomStack.setGravity(Gravity.CENTER_HORIZONTAL);
        bottomStack.setClipChildren(false);
        bottomStack.setClipToPadding(false);

        continueSection = new LinearLayout(this);
        continueSection.setOrientation(LinearLayout.VERTICAL);
        continueSection.setClipChildren(false);
        continueSection.setClipToPadding(false);
        continueSection.setPadding(UiFactory.dp(this, 44), 0, UiFactory.dp(this, 44), 0);

        LinearLayout contTitleRow = new LinearLayout(this);
        contTitleRow.setOrientation(LinearLayout.HORIZONTAL);
        contTitleRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ctrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctrLp.bottomMargin = UiFactory.dp(this, 8);
        ctrLp.leftMargin = UiFactory.dp(this, 4);
        ctrLp.rightMargin = UiFactory.dp(this, 4);

        continueHeader = new TextView(this);
        continueHeader.setText("Recientes");
        continueHeader.setTextColor(0xF0FFFFFF);
        continueHeader.setTextSize(13.5f);
        continueHeader.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        continueHeader.setShadowLayer(8f, 0f, 2f, 0x88000000);
        contTitleRow.addView(continueHeader, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        continueHideBtn = new TextView(this);
        continueHideBtn.setText("Ocultar");
        continueHideBtn.setFocusable(true);
        continueHideBtn.setFocusableInTouchMode(false);
        continueHideBtn.setTextColor(0xD8FFFFFF);
        continueHideBtn.setTextSize(11);
        continueHideBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        continueHideBtn.setPadding(UiFactory.dp(this, 12), UiFactory.dp(this, 4), UiFactory.dp(this, 12), UiFactory.dp(this, 4));
        final GradientDrawable hideIdle = UiFactory.roundRect(0x2EFFFFFF, UiFactory.dp(this, 12), 0x45FFFFFF, UiFactory.dp(this, 1));
        final GradientDrawable hideFocus = UiFactory.roundRect(0xF0FFFFFF, UiFactory.dp(this, 12), 0xFFFFFFFF, 0);
        continueHideBtn.setBackground(hideIdle);
        continueHideBtn.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                continueHideBtn.setBackground(hasFocus ? hideFocus : hideIdle);
                continueHideBtn.setTextColor(hasFocus ? 0xFF10131C : 0xD8FFFFFF);
                v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f).setDuration(110).start();
            }
        });
        continueHideBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.setShowContinueRow(false);
                rebuildContinueRow();
                if (showContinuePill != null && showContinuePill.getVisibility() == View.VISIBLE) {
                    showContinuePill.post(new Runnable() {
                        @Override
                        public void run() { showContinuePill.requestFocus(); }
                    });
                } else if (prefs.isShowDock() && !dockFocusTargets.isEmpty()) {
                    dockFocusTargets.get(0).requestFocus();
                } else if (hiddenBarHandle != null && hiddenBarHandle.getVisibility() == View.VISIBLE) {
                    hiddenBarHandle.requestFocus();
                }
            }
        });
        contTitleRow.addView(continueHideBtn);
        continueSection.addView(contTitleRow, ctrLp);

        continueRow = new LinearLayout(this);
        continueRow.setOrientation(LinearLayout.HORIZONTAL);
        continueRow.setClipChildren(false);
        continueRow.setClipToPadding(false);
        continueSection.addView(continueRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csLp.bottomMargin = UiFactory.dp(this, 10);
        bottomStack.addView(continueSection, csLp);

        // Floating label directly above the focused dock icon (exact reference match!)
        dockArea = new LinearLayout(this);
        dockArea.setOrientation(LinearLayout.VERTICAL);
        dockArea.setGravity(Gravity.CENTER_HORIZONTAL);
        dockArea.setClipChildren(false);
        dockArea.setClipToPadding(false);

        // Subtle mini pill above the right edge of the dock to restore "Seguir viendo" when hidden
        LinearLayout labelRow = new LinearLayout(this);
        labelRow.setOrientation(LinearLayout.HORIZONTAL);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);
        labelRow.setClipChildren(false);

        dockFloatingLabel = new TextView(this);
        dockFloatingLabel.setTextColor(0xF5FFFFFF);
        dockFloatingLabel.setTextSize(12.5f);
        dockFloatingLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        dockFloatingLabel.setShadowLayer(10f, 0f, 2f, 0xA6000000);
        dockFloatingLabel.setAlpha(0f);
        LinearLayout.LayoutParams flLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flLp.bottomMargin = UiFactory.dp(this, 5);
        dockArea.addView(dockFloatingLabel, flLp);

        dockPill = new LinearLayout(this);
        dockPill.setOrientation(LinearLayout.HORIZONTAL);
        dockPill.setGravity(Gravity.CENTER_VERTICAL);
        dockPill.setClipChildren(false);
        dockPill.setClipToPadding(false);
        dockPill.setElevation(UiFactory.dp(this, 10));
        applyBarStyle();
        dockArea.addView(dockPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams daLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        daLp.bottomMargin = UiFactory.dp(this, 16);
        bottomStack.addView(dockArea, daLp);

        // Whisper-subtle visual bottom handle shown ONLY when the bottom bar is hidden (tappable)
        hiddenBarHandle = new LinearLayout(this);
        hiddenBarHandle.setOrientation(LinearLayout.VERTICAL);
        hiddenBarHandle.setGravity(Gravity.CENTER);
        hiddenBarHandle.setFocusable(false);
        hiddenBarHandle.setClickable(true);
        hiddenBarHandle.setPadding(UiFactory.dp(this, 24), UiFactory.dp(this, 8), UiFactory.dp(this, 24), UiFactory.dp(this, 8));
        final View handleBar = new View(this);
        handleBar.setBackground(UiFactory.roundRect(0x48FFFFFF, UiFactory.dp(this, 2), 0, 0));
        hiddenBarHandle.addView(handleBar, new LinearLayout.LayoutParams(UiFactory.dp(this, 36), UiFactory.dp(this, 3)));
        hiddenBarHandle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showAllAppsDrawer(); }
        });
        hiddenBarHandle.setVisibility(View.GONE);
        FrameLayout.LayoutParams hbhLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hbhLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        hbhLp.bottomMargin = UiFactory.dp(this, 6);
        root.addView(hiddenBarHandle, hbhLp);

        // Invisible focus parking anchor so Home can stay cleanly unselected after closing All Apps
        idleFocusAnchor = new View(this);
        idleFocusAnchor.setFocusable(true);
        idleFocusAnchor.setFocusableInTouchMode(false);
        idleFocusAnchor.setAlpha(0f);
        idleFocusAnchor.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                        || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                        || keyCode == KeyEvent.KEYCODE_ENTER) {
                    showAllAppsDrawer();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (prefs.isWatchNextEnabled()) {
                        if (continueSection.getVisibility() == View.VISIBLE && continueRow.getChildCount() > 0) {
                            View first = continueRow.getChildAt(0);
                            if (first.isFocusable()) {
                                first.requestFocus();
                                return true;
                            }
                            if (continueHideBtn.getVisibility() == View.VISIBLE) {
                                continueHideBtn.requestFocus();
                                return true;
                            }
                        }
                        if (showContinuePill != null && showContinuePill.getVisibility() == View.VISIBLE) {
                            showContinuePill.requestFocus();
                            return true;
                        }
                    }
                    gearButton.requestFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    showSettingsDialog();
                    return true;
                }
                return false;
            }
        });
        FrameLayout.LayoutParams ifaLp = new FrameLayout.LayoutParams(1, 1);
        ifaLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        root.addView(idleFocusAnchor, ifaLp);

        showContinuePill = new TextView(this);
        showContinuePill.setText("Seguir viendo");
        showContinuePill.setFocusable(true);
        showContinuePill.setFocusableInTouchMode(false);
        showContinuePill.setTextColor(0xD8FFFFFF);
        showContinuePill.setTextSize(10.5f);
        showContinuePill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        showContinuePill.setPadding(UiFactory.dp(this, 11), UiFactory.dp(this, 4), UiFactory.dp(this, 11), UiFactory.dp(this, 4));
        final GradientDrawable scpIdle = UiFactory.roundRect(0x28121722, UiFactory.dp(this, 12), 0x42FFFFFF, UiFactory.dp(this, 1));
        final GradientDrawable scpFocus = UiFactory.roundRect(0xF0FFFFFF, UiFactory.dp(this, 12), 0xFFFFFFFF, 0);
        showContinuePill.setBackground(scpIdle);
        showContinuePill.setVisibility(View.GONE);
        showContinuePill.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                showContinuePill.setBackground(hasFocus ? scpFocus : scpIdle);
                showContinuePill.setTextColor(hasFocus ? 0xFF10131C : 0xD8FFFFFF);
                v.animate().scaleX(hasFocus ? 1.06f : 1f).scaleY(hasFocus ? 1.06f : 1f).setDuration(110).start();
            }
        });
        showContinuePill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.setShowContinueRow(true);
                rebuildContinueRow();
                if (continueHideBtn != null && continueHideBtn.getVisibility() == View.VISIBLE) {
                    continueHideBtn.post(new Runnable() {
                        @Override
                        public void run() { continueHideBtn.requestFocus(); }
                    });
                }
            }
        });
        showContinuePill.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && !prefs.isShowDock()) {
                    showAllAppsDrawer();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    gearButton.requestFocus();
                    return true;
                }
                return false;
            }
        });
        FrameLayout.LayoutParams scpLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scpLp.gravity = Gravity.BOTTOM | Gravity.END;
        scpLp.rightMargin = UiFactory.dp(this, 52);
        scpLp.bottomMargin = UiFactory.dp(this, 88);
        root.addView(showContinuePill, scpLp);

        FrameLayout.LayoutParams bsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bsLp.gravity = Gravity.BOTTOM;
        root.addView(bottomStack, bsLp);

        setContentView(root);
    }

    private void applyWallpaper() {
        previewActive = false;
        previewSeq++;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        Drawable d = null;
        Drawable fg = null;
        boolean custom = prefs.isUseCustomWallpaper();
        if (custom) {
            d = WallpaperHelper.loadCustomWallpaper(this, prefs.getCustomWallpaperPath(), dm.widthPixels, dm.heightPixels);
            if (d == null) custom = false;
        }
        if (d == null) {
            int preset = prefs.getBgPreset();
            d = WallpaperHelper.buildPresetDrawable(this, preset);
            fg = WallpaperHelper.buildDepthForeground(this, preset);
        }
        bgImage.setImageDrawable(d);
        fgDepthImage.setImageDrawable(fg);
        int dimAlpha = custom ? Math.round((prefs.getDimLevel() / 100f) * 255f) : 0;
        dimOverlay.setBackgroundColor(Color.argb(dimAlpha, 0, 0, 0));
        applyClockAndWeatherConfig(custom ? -1 : prefs.getBgPreset(), custom);
    }

    private void previewScenePreset(final int presetVal) {
        previewActive = true;
        final int seq = ++previewSeq;
        final Context appCtx = getApplicationContext();
        bgExec.execute(new Runnable() {
            @Override
            public void run() {
                final Drawable d = WallpaperHelper.buildPresetDrawable(appCtx, presetVal);
                final Drawable fg = WallpaperHelper.buildDepthForeground(appCtx, presetVal);
                uiHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != previewSeq || !previewActive) return;
                        bgImage.setImageDrawable(d);
                        fgDepthImage.setImageDrawable(fg);
                        dimOverlay.setBackgroundColor(Color.TRANSPARENT);
                        applyClockAndWeatherConfig(presetVal, false);
                    }
                });
            }
        });
    }

    private void applyClockAndWeatherConfig() {
        boolean custom = prefs.isUseCustomWallpaper();
        applyClockAndWeatherConfig(custom ? -1 : prefs.getBgPreset(), custom);
    }

    private void applyClockAndWeatherConfig(int activePreset, boolean isCustomPhoto) {
        int pos = prefs.getClockPosition();
        int style = prefs.getClockStyle();
        String sep = prefs.isUseMiddleDot() ? "·" : ":";

        if (prefs.isClock24h()) {
            heroClockView.setFormat12Hour("HH'" + sep + "'mm");
            heroClockView.setFormat24Hour("HH'" + sep + "'mm");
        } else {
            heroClockView.setFormat12Hour("h'" + sep + "'mm");
            heroClockView.setFormat24Hour("h'" + sep + "'mm");
        }

        if (pos == Prefs.CLOCK_HIDDEN) {
            heroClockBox.setVisibility(View.GONE);
            metaHeaderBox.setVisibility(View.GONE);
            if (fgDepthImage != null) fgDepthImage.setVisibility(View.GONE);
            return;
        }
        heroClockBox.setVisibility(View.VISIBLE);
        metaHeaderBox.setVisibility(View.VISIBLE);

        boolean autoScene = (pos == Prefs.CLOCK_AUTO_SCENE);
        final WallpaperHelper.SceneStyle scene = WallpaperHelper.getSceneStyle(activePreset);
        boolean useDepth = autoScene && !isCustomPhoto && scene.hasDepthMask && fgDepthImage.getDrawable() != null;

        if (fgDepthImage != null) {
            fgDepthImage.setVisibility(useDepth ? View.VISIBLE : View.GONE);
        }

        FrameLayout.LayoutParams cLp = (FrameLayout.LayoutParams) heroClockBox.getLayoutParams();
        FrameLayout.LayoutParams mLp = (FrameLayout.LayoutParams) metaHeaderBox.getLayoutParams();
        int childGrav;

        if (pos == Prefs.CLOCK_AUTO_SCENE) {
            boolean customScene = !isCustomPhoto && activePreset >= 0;
            childGrav = customScene ? scene.horizGravity : Gravity.CENTER_HORIZONTAL;
            int sm = customScene ? UiFactory.dp(this, scene.sideMarginDp) : 0;

            mLp.gravity = Gravity.TOP | childGrav;
            mLp.topMargin = UiFactory.dp(this, customScene ? scene.metaTopMarginDp : 52);
            mLp.leftMargin = (childGrav == Gravity.START) ? sm : 0;
            mLp.rightMargin = (childGrav == Gravity.END) ? sm : 0;

            cLp.gravity = Gravity.TOP | childGrav;
            cLp.topMargin = UiFactory.dp(this, customScene ? scene.clockTopMarginDp : 112);
            cLp.leftMargin = (childGrav == Gravity.START) ? sm : 0;
            cLp.rightMargin = (childGrav == Gravity.END) ? sm : 0;

            heroClockBox.setGravity(childGrav);
            metaHeaderBox.setGravity(childGrav);
            heroClockView.setTextSize(customScene ? scene.clockSizeSp : 138);
            heroClockView.setLetterSpacing(customScene ? scene.letterSpacing : -0.025f);
            heroDateView.setTextSize(customScene && childGrav != Gravity.CENTER_HORIZONTAL ? 17 : 19);
            heroDateView.setTextColor(customScene ? scene.dateColor : 0xF2FFFFFF);
        } else if (pos == Prefs.CLOCK_CENTER_HERO) {
            childGrav = Gravity.CENTER_HORIZONTAL;
            mLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            mLp.topMargin = UiFactory.dp(this, 52);
            mLp.leftMargin = 0;
            mLp.rightMargin = 0;

            cLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            cLp.topMargin = UiFactory.dp(this, 112);
            cLp.leftMargin = 0;
            cLp.rightMargin = 0;

            heroClockBox.setGravity(Gravity.CENTER_HORIZONTAL);
            metaHeaderBox.setGravity(Gravity.CENTER_HORIZONTAL);
            heroClockView.setTextSize(138);
            heroClockView.setLetterSpacing(-0.025f);
            heroDateView.setTextSize(19);
            heroDateView.setTextColor(0xF2FFFFFF);
        } else if (pos == Prefs.CLOCK_TOP_LEFT) {
            childGrav = Gravity.START;
            mLp.gravity = Gravity.TOP | Gravity.START;
            mLp.topMargin = UiFactory.dp(this, 26);
            mLp.leftMargin = UiFactory.dp(this, 48);
            mLp.rightMargin = 0;

            cLp.gravity = Gravity.TOP | Gravity.START;
            cLp.topMargin = UiFactory.dp(this, 74);
            cLp.leftMargin = UiFactory.dp(this, 48);
            cLp.rightMargin = 0;

            heroClockBox.setGravity(Gravity.START);
            metaHeaderBox.setGravity(Gravity.START);
            heroClockView.setTextSize(54);
            heroClockView.setLetterSpacing(-0.02f);
            heroDateView.setTextSize(15);
            heroDateView.setTextColor(0xF0FFFFFF);
        } else { // CLOCK_TOP_RIGHT
            childGrav = Gravity.END;
            mLp.gravity = Gravity.TOP | Gravity.END;
            mLp.topMargin = UiFactory.dp(this, 26);
            mLp.leftMargin = 0;
            mLp.rightMargin = UiFactory.dp(this, 86);

            cLp.gravity = Gravity.TOP | Gravity.END;
            cLp.topMargin = UiFactory.dp(this, 74);
            cLp.leftMargin = 0;
            cLp.rightMargin = UiFactory.dp(this, 86);

            heroClockBox.setGravity(Gravity.END);
            metaHeaderBox.setGravity(Gravity.END);
            heroClockView.setTextSize(54);
            heroClockView.setLetterSpacing(-0.02f);
            heroDateView.setTextSize(15);
            heroDateView.setTextColor(0xF0FFFFFF);
        }
        ((LinearLayout.LayoutParams) weatherRow.getLayoutParams()).gravity = childGrav;
        ((LinearLayout.LayoutParams) heroDateView.getLayoutParams()).gravity = childGrav;
        heroClockBox.setLayoutParams(cLp);
        metaHeaderBox.setLayoutParams(mLp);

        heroDateView.setVisibility(prefs.isShowDate() ? View.VISIBLE : View.GONE);
        weatherRow.setVisibility(prefs.isShowWeather() && !prefs.getWeatherTemp().isEmpty() ? View.VISIBLE : View.GONE);
        updateDateText();

        if (autoScene && !isCustomPhoto && activePreset >= 0) {
            double lum = 0.299 * Color.red(scene.clockTopColor)
                    + 0.587 * Color.green(scene.clockTopColor)
                    + 0.114 * Color.blue(scene.clockTopColor);
            boolean darkClock = lum < 110.0;
            currentDarkClock = darkClock;
            currentDateColor = scene.dateColor;
            heroClockView.setTypeface(Typeface.create(scene.clockFont, Typeface.NORMAL));
            heroClockView.setTextColor(scene.clockTopColor);
            heroClockView.setShadowLayer(darkClock ? 20f : 18f, 0f, darkClock ? 2f : 4f, darkClock ? 0x70FFFFFF : 0x38000000);
            heroDateView.setShadowLayer(darkClock ? 12f : 14f, 0f, darkClock ? 1f : 2f, darkClock ? 0x80FFFFFF : 0x99000000);
            weatherText.setShadowLayer(darkClock ? 10f : 12f, 0f, darkClock ? 1f : 2f, darkClock ? 0x80FFFFFF : 0x88000000);
            weatherText.setTextColor(scene.dateColor);
            if (weatherIcon.getDrawable() != null) {
                weatherIcon.setColorFilter(darkClock ? scene.dateColor : 0xEEFFFFFF);
            }
            heroClockView.post(new Runnable() {
                @Override
                public void run() {
                    float h = heroClockView.getHeight();
                    if (h > 10) {
                        heroClockView.getPaint().setShader(new android.graphics.LinearGradient(
                                0f, 0f, 0f, h,
                                new int[]{scene.clockTopColor, scene.clockMidColor, scene.clockBotColor},
                                new float[]{0f, 0.54f, 1f},
                                android.graphics.Shader.TileMode.CLAMP));
                        heroClockView.invalidate();
                    }
                }
            });
        } else if (style == Prefs.CLOCK_STYLE_GLASS) {
            currentDarkClock = false;
            currentDateColor = 0xF5FFFFFF;
            heroClockView.setShadowLayer(18f, 0f, 4f, 0x26000000);
            heroDateView.setShadowLayer(14f, 0f, 2f, 0x99000000);
            weatherText.setShadowLayer(12f, 0f, 2f, 0x88000000);
            weatherText.setTextColor(0xF5FFFFFF);
            weatherIcon.clearColorFilter();
            heroClockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            heroClockView.setTextColor(0xE6FFFFFF);
            heroClockView.post(new Runnable() {
                @Override
                public void run() {
                    float h = heroClockView.getHeight();
                    if (h > 10) {
                        heroClockView.getPaint().setShader(UiFactory.heroClockShader(h));
                        heroClockView.invalidate();
                    }
                }
            });
        } else if (style == Prefs.CLOCK_STYLE_SOLID) {
            currentDarkClock = false;
            currentDateColor = 0xF5FFFFFF;
            heroClockView.setShadowLayer(18f, 0f, 4f, 0x26000000);
            heroDateView.setShadowLayer(14f, 0f, 2f, 0x99000000);
            weatherText.setShadowLayer(12f, 0f, 2f, 0x88000000);
            weatherText.setTextColor(0xF5FFFFFF);
            weatherIcon.clearColorFilter();
            heroClockView.getPaint().setShader(null);
            heroClockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            heroClockView.setTextColor(0xF5FFFFFF);
            heroClockView.invalidate();
        } else {
            currentDarkClock = false;
            currentDateColor = 0xF5FFFFFF;
            heroClockView.setShadowLayer(18f, 0f, 4f, 0x26000000);
            heroDateView.setShadowLayer(14f, 0f, 2f, 0x99000000);
            weatherText.setShadowLayer(12f, 0f, 2f, 0x88000000);
            weatherText.setTextColor(0xF5FFFFFF);
            weatherIcon.clearColorFilter();
            heroClockView.getPaint().setShader(null);
            heroClockView.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
            heroClockView.setTextColor(0xE6FFFFFF);
            heroClockView.invalidate();
        }

        continueSection.setVisibility((prefs.isWatchNextEnabled() && prefs.isShowContinueRow()) ? View.VISIBLE : View.GONE);
    }

    private void updateDateText() {
        SimpleDateFormat sdf = new SimpleDateFormat("EEEE d 'de' MMMM", new Locale("es", "ES"));
        String txt = sdf.format(new Date());
        if (!txt.isEmpty()) txt = txt.substring(0, 1).toUpperCase(Locale.ROOT) + txt.substring(1);
        heroDateView.setText(txt);
    }

    private void loadWeather(boolean force) {
        if (!prefs.isShowWeather()) {
            weatherRow.setVisibility(View.GONE);
            return;
        }
        WeatherHelper.fetchIfNeeded(prefs, force, new WeatherHelper.Callback() {
            @Override
            public void onWeather(final WeatherHelper.Result r) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (prefs.isShowWeather() && r != null && !r.temp.isEmpty()) {
                            weatherIcon.setImageDrawable(UiFactory.makeWeatherIcon(MainActivity.this, r.code, 0xEEFFFFFF, UiFactory.dp(MainActivity.this, 20)));
                            if (currentDarkClock) {
                                weatherIcon.setColorFilter(currentDateColor);
                                weatherText.setTextColor(currentDateColor);
                            } else {
                                weatherIcon.clearColorFilter();
                                weatherText.setTextColor(0xF5FFFFFF);
                            }
                            weatherText.setText(r.temp);
                            weatherRow.setVisibility(View.VISIBLE);
                        }
                    }
                });
            }
        });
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
                        appByPkg.clear();
                        for (AppEntry e : allApps) appByPkg.put(e.packageName, e);

                        if (!prefs.hasInitializedDock() && !allApps.isEmpty()) {
                            List<String> seed = new ArrayList<>();
                            for (String pkg : PREFERRED_DOCK) {
                                if (appByPkg.containsKey(pkg) && seed.size() < MAX_DOCK_APPS) {
                                    seed.add(pkg);
                                }
                            }
                            if (seed.isEmpty()) {
                                for (AppEntry e : allApps) {
                                    if (seed.size() >= MAX_DOCK_APPS) break;
                                    seed.add(e.packageName);
                                }
                            }
                            prefs.setDockApps(seed);
                        }

                        rebuildContinueRow();
                        rebuildDock();
                    }
                });
            }
        }).start();
    }

    private List<AppEntry> queryInstalledApps() {
        PackageManager pm = getPackageManager();
        String selfPkg = getPackageName();
        Map<String, AppEntry> map = new HashMap<>();

        Intent tvIntent = new Intent(Intent.ACTION_MAIN);
        tvIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(tvIntent, 0)) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(selfPkg) || map.containsKey(pkg)) continue;
            AppEntry entry = new AppEntry(safeLabel(ri.loadLabel(pm), pkg), pkg, new ComponentName(pkg, ri.activityInfo.name), true);
            try { entry.banner = ri.activityInfo.loadBanner(pm); } catch (Throwable ignored) {}
            if (entry.banner == null) {
                try { entry.banner = pm.getApplicationBanner(pkg); } catch (Throwable ignored) {}
            }
            try { entry.icon = ri.loadIcon(pm); } catch (Throwable ignored) {}
            entry.dominantColor = UiFactory.extractDominantColor(entry.icon);
            map.put(pkg, entry);
        }

        if (prefs.isShowSideloaded()) {
            Intent stdIntent = new Intent(Intent.ACTION_MAIN);
            stdIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo ri : pm.queryIntentActivities(stdIntent, 0)) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(selfPkg) || map.containsKey(pkg)) continue;
                AppEntry entry = new AppEntry(safeLabel(ri.loadLabel(pm), pkg), pkg, new ComponentName(pkg, ri.activityInfo.name), false);
                try { entry.icon = ri.loadIcon(pm); } catch (Throwable ignored) {}
                entry.dominantColor = UiFactory.extractDominantColor(entry.icon);
                map.put(pkg, entry);
            }
        }
        return new ArrayList<>(map.values());
    }

    private String safeLabel(CharSequence cs, String fallback) {
        return (cs == null || cs.length() == 0) ? fallback : cs.toString().trim();
    }

    private void rebuildContinueRow() {
        refreshContinueRowAsync(false);
    }

    private void refreshContinueRowAsync(final boolean skipIfUnchanged) {
        if (!prefs.isWatchNextEnabled()) {
            wnQuerySeq++;
            lastWatchNextSig = null;
            lastModeWasWatchNext = false;
            cachedWatchItems.clear();
            cachedRecentItems.clear();
            continueRow.removeAllViews();
            continueSection.setVisibility(View.GONE);
            if (showContinuePill != null) {
                showContinuePill.setVisibility(View.GONE);
            }
            return;
        }
        if (!prefs.isShowContinueRow()) {
            wnQuerySeq++;
            lastWatchNextSig = null;
            continueRow.removeAllViews();
            continueSection.setVisibility(View.GONE);
            if (showContinuePill != null) {
                showContinuePill.setText("Seguir viendo");
                showContinuePill.setVisibility(View.VISIBLE);
            }
            return;
        }
        if (showContinuePill != null) showContinuePill.setVisibility(View.GONE);

        final int seq = ++wnQuerySeq;
        final Set<String> excluded = prefs.getWatchNextExcluded();
        final Context appCtx = getApplicationContext();
        bgExec.execute(new Runnable() {
            @Override
            public void run() {
                final List<WatchNextHelper.Item> fresh = WatchNextHelper.queryWatchNext(appCtx, excluded, 6, 2);
                final String sig = WatchNextHelper.buildSignature(fresh);
                uiHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != wnQuerySeq || isFinishing()) return;
                        if (!prefs.isWatchNextEnabled() || !prefs.isShowContinueRow()) return;

                        if (!fresh.isEmpty()) {
                            if (skipIfUnchanged && lastModeWasWatchNext && sig.equals(lastWatchNextSig)) {
                                return;
                            }
                            int focusedSlot = -1;
                            View focusedChild = continueRow.getFocusedChild();
                            if (focusedChild != null) focusedSlot = continueRow.indexOfChild(focusedChild);

                            lastWatchNextSig = sig;
                            lastModeWasWatchNext = true;
                            cachedWatchItems.clear();
                            cachedWatchItems.addAll(fresh);
                            if (watchWindowStart > Math.max(0, cachedWatchItems.size() - 3)) {
                                watchWindowStart = Math.max(0, cachedWatchItems.size() - 3);
                            }
                            renderWatchNextWindow(focusedSlot);
                            return;
                        }

                        // Fallback: honest, sleek compact "Recientes" quick-access pills (NO fake progress bars!)
                        lastWatchNextSig = "";
                        lastModeWasWatchNext = false;
                        cachedWatchItems.clear();
                        cachedRecentItems.clear();
                        for (String pkg : prefs.getRecentApps()) {
                            AppEntry e = appByPkg.get(pkg);
                            if (e != null && !cachedRecentItems.contains(e) && cachedRecentItems.size() < 6) {
                                cachedRecentItems.add(e);
                            }
                        }
                        if (cachedRecentItems.isEmpty()) {
                            continueRow.removeAllViews();
                            continueSection.setVisibility(View.GONE);
                            return;
                        }
                        if (recentWindowStart > Math.max(0, cachedRecentItems.size() - 3)) {
                            recentWindowStart = Math.max(0, cachedRecentItems.size() - 3);
                        }
                        renderRecentWindow(-1);
                    }
                });
            }
        });
    }

    private void renderWatchNextWindow(final int focusSlot) {
        continueRow.removeAllViews();
        continueHeader.setText("Seguir viendo");
        continueSection.setVisibility(View.VISIBLE);

        int total = cachedWatchItems.size();
        int count = Math.min(3, total - watchWindowStart);
        continueHideBtn.setVisibility(View.VISIBLE);

        int gap = UiFactory.dp(this, 16);
        View toFocus = null;
        for (int slot = 0; slot < count; slot++) {
            final int s = slot;
            final WatchNextHelper.Item item = cachedWatchItems.get(watchWindowStart + slot);
            View card = createRealWatchNextCard(item, s, count, total);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UiFactory.dp(this, 68), 1f);
            if (slot < count - 1) lp.rightMargin = gap;
            continueRow.addView(card, lp);
            if (slot == focusSlot) toFocus = card;
        }
        // Keep exact 3-slot balanced grid width even if < 3 items
        for (int slot = count; slot < 3; slot++) {
            View empty = new View(this);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, 1, 1f);
            if (slot < 2) elp.rightMargin = gap;
            continueRow.addView(empty, elp);
        }
        if (toFocus != null) {
            final View tf = toFocus;
            tf.post(new Runnable() {
                @Override
                public void run() { tf.requestFocus(); }
            });
        }
    }

    private void renderRecentWindow(final int focusSlot) {
        continueRow.removeAllViews();
        continueHeader.setText("Recientes");
        continueSection.setVisibility(View.VISIBLE);

        int total = cachedRecentItems.size();
        int count = Math.min(3, total - recentWindowStart);
        continueHideBtn.setVisibility(View.VISIBLE);

        int gap = UiFactory.dp(this, 16);
        View toFocus = null;
        for (int slot = 0; slot < count; slot++) {
            final int s = slot;
            final AppEntry entry = cachedRecentItems.get(recentWindowStart + slot);
            View card = createRecentGlassPill(entry, s, count, total);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UiFactory.dp(this, 62), 1f);
            if (slot < count - 1) lp.rightMargin = gap;
            continueRow.addView(card, lp);
            if (slot == focusSlot) toFocus = card;
        }
        for (int slot = count; slot < 3; slot++) {
            View empty = new View(this);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, 1, 1f);
            if (slot < 2) elp.rightMargin = gap;
            continueRow.addView(empty, elp);
        }
        if (toFocus != null) {
            final View tf = toFocus;
            tf.post(new Runnable() {
                @Override
                public void run() { tf.requestFocus(); }
            });
        }
    }

    private View createRealWatchNextCard(final WatchNextHelper.Item item, final int slot, final int visibleCount, final int totalCount) {
        final AppEntry entry = appByPkg.get(item.packageName);
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setFocusable(true);
        card.setFocusableInTouchMode(false);
        card.setPadding(UiFactory.dp(this, 8), UiFactory.dp(this, 6), UiFactory.dp(this, 13), UiFactory.dp(this, 6));
        final float r = UiFactory.dp(this, 16);
        final GradientDrawable normalBg = UiFactory.glassPill(0x52EAEBF5, 0x32D4D6EA, r, 0x70FFFFFF, UiFactory.dp(this, 1));
        final GradientDrawable focusBg = UiFactory.glassPill(0x90FFFFFF, 0x66EEF1FA, r, 0xFFFFFFFF, UiFactory.dp(this, 2));
        card.setBackground(normalBg);

        FrameLayout thumb = new FrameLayout(this);
        thumb.setLayoutParams(new LinearLayout.LayoutParams(UiFactory.dp(this, 98), UiFactory.dp(this, 54)));
        UiFactory.applyRoundedClip(thumb, UiFactory.dp(this, 10));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (entry != null && entry.banner != null) {
            iv.setImageDrawable(entry.banner);
        } else if (entry != null && entry.icon != null) {
            thumb.setBackground(UiFactory.cardBackdrop(entry.dominantColor));
            iv.setImageDrawable(entry.icon);
        }
        thumb.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (item.posterUri != null && !item.posterUri.isEmpty()) {
            WatchNextHelper.loadThumbnailInto(this, item.posterUri, iv);
        }
        card.addView(thumb);

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.leftMargin = UiFactory.dp(this, 12);

        final TextView badge = new TextView(this);
        badge.setText(entry != null ? entry.label.toUpperCase(Locale.ROOT) : item.packageName);
        badge.setTextColor(0xD8FFFFFF);
        badge.setTextSize(9.5f);
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setLetterSpacing(0.08f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        meta.addView(badge);

        final TextView title = new TextView(this);
        title.setText(item.title);
        title.setTextColor(0xF8FFFFFF);
        title.setTextSize(14.5f);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        meta.addView(title);

        final TextView sub = (item.subtitle != null && !item.subtitle.isEmpty()) ? new TextView(this) : null;
        if (sub != null) {
            sub.setText(item.subtitle);
            sub.setTextColor(0xDDFFFFFF);
            sub.setTextSize(11);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            meta.addView(sub);
        }

        if (item.progress >= 0f) {
            FrameLayout track = new FrameLayout(this);
            track.setBackground(UiFactory.roundRect(0x40000000, UiFactory.dp(this, 3), 0, 0));
            View bar = new View(this);
            bar.setBackground(UiFactory.roundRect(0xF0FFFFFF, UiFactory.dp(this, 3), 0, 0));
            track.addView(bar, new FrameLayout.LayoutParams(Math.round(UiFactory.dp(this, 120) * item.progress), UiFactory.dp(this, 3.5f)));
            LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiFactory.dp(this, 3.5f));
            trLp.topMargin = UiFactory.dp(this, 5);
            meta.addView(track, trLp);
        }
        card.addView(meta, mlp);

        final DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                v.animate().scaleX(hasFocus ? 1.045f : 1f).scaleY(hasFocus ? 1.045f : 1f)
                        .setDuration(150).setInterpolator(interp).start();
                card.setBackground(hasFocus ? focusBg : normalBg);
                title.setTextColor(hasFocus ? 0xFF10131C : 0xF8FFFFFF);
                badge.setTextColor(hasFocus ? 0xB810131C : 0xD8FFFFFF);
                if (sub != null) sub.setTextColor(hasFocus ? 0xB810131C : 0xDDFFFFFF);
                if (hasFocus) dockFloatingLabel.animate().alpha(0f).setDuration(120).start();
            }
        });
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.recordRecentApp(item.packageName);
                boolean ok = WatchNextHelper.launchItem(MainActivity.this, item);
                if (!ok) {
                    Toast.makeText(MainActivity.this, "No se pudo abrir " + (entry != null ? entry.label : item.title), Toast.LENGTH_SHORT).show();
                }
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) { showWatchNextContextMenu(item, entry); return true; }
        });
        card.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    showWatchNextContextMenu(item, entry);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && slot == visibleCount - 1 && (watchWindowStart + visibleCount) < totalCount) {
                    watchWindowStart++;
                    renderWatchNextWindow(slot);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && slot == 0 && watchWindowStart > 0) {
                    watchWindowStart--;
                    renderWatchNextWindow(0);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && !prefs.isShowDock()) {
                    showAllAppsDrawer();
                    return true;
                }
                return false;
            }
        });
        return card;
    }

    private void showWatchNextContextMenu(final WatchNextHelper.Item item, final AppEntry entry) {
        final Dialog d = createGlassDialog(400);
        final String appName = entry != null ? entry.label : item.packageName;
        LinearLayout panel = createModalPanel(item.title, appName);

        panel.addView(createMenuRow("Continuar viendo", null, new Runnable() {
            @Override
            public void run() {
                d.dismiss();
                prefs.recordRecentApp(item.packageName);
                if (!WatchNextHelper.launchItem(MainActivity.this, item)) {
                    Toast.makeText(MainActivity.this, "No se pudo abrir " + appName, Toast.LENGTH_SHORT).show();
                }
            }
        }));
        panel.addView(createMenuRow("No mostrar " + appName + " aquí", null, new Runnable() {
            @Override
            public void run() {
                Set<String> ex = prefs.getWatchNextExcluded();
                ex.add(item.packageName);
                prefs.setWatchNextExcluded(ex);
                d.dismiss();
                rebuildContinueRow();
            }
        }));
        panel.addView(createMenuRow("Ocultar fila Seguir viendo", null, new Runnable() {
            @Override
            public void run() {
                prefs.setShowContinueRow(false);
                d.dismiss();
                rebuildContinueRow();
            }
        }));
        d.setContentView(panel);
        d.show();
    }

    private View createRecentGlassPill(final AppEntry entry, final int slot, final int visibleCount, final int totalCount) {
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setFocusable(true);
        card.setFocusableInTouchMode(false);
        card.setPadding(UiFactory.dp(this, 10), UiFactory.dp(this, 8), UiFactory.dp(this, 16), UiFactory.dp(this, 8));
        final float r = UiFactory.dp(this, 18);
        final GradientDrawable normalBg = UiFactory.glassPill(0x4AEAEBF5, 0x2AD4D6EA, r, 0x66FFFFFF, UiFactory.dp(this, 1));
        final GradientDrawable focusBg = UiFactory.glassPill(0x95FFFFFF, 0x6EEEF1FA, r, 0xFFFFFFFF, UiFactory.dp(this, 2));
        card.setBackground(normalBg);

        FrameLayout thumb = new FrameLayout(this);
        thumb.setLayoutParams(new LinearLayout.LayoutParams(UiFactory.dp(this, 44), UiFactory.dp(this, 44)));
        UiFactory.applyRoundedClip(thumb, UiFactory.dp(this, 12));
        if (entry.icon != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.icon);
            thumb.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (entry.banner != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.banner);
            thumb.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        card.addView(thumb);

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.leftMargin = UiFactory.dp(this, 12);

        final TextView title = new TextView(this);
        title.setText(entry.label);
        title.setTextColor(0xF8FFFFFF);
        title.setTextSize(15);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        meta.addView(title);

        final TextView sub = new TextView(this);
        sub.setText("Abierta recientemente");
        sub.setTextColor(0xB8FFFFFF);
        sub.setTextSize(11);
        sub.setSingleLine(true);
        meta.addView(sub);

        card.addView(meta, mlp);

        final DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                v.animate().scaleX(hasFocus ? 1.045f : 1f).scaleY(hasFocus ? 1.045f : 1f)
                        .setDuration(150).setInterpolator(interp).start();
                card.setBackground(hasFocus ? focusBg : normalBg);
                title.setTextColor(hasFocus ? 0xFF10131C : 0xF8FFFFFF);
                sub.setTextColor(hasFocus ? 0xB810131C : 0xB8FFFFFF);
                if (hasFocus) dockFloatingLabel.animate().alpha(0f).setDuration(120).start();
            }
        });
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { launchApp(entry); }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) { showAppContextMenu(entry, false); return true; }
        });
        card.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && slot == visibleCount - 1 && (recentWindowStart + visibleCount) < totalCount) {
                    recentWindowStart++;
                    renderRecentWindow(slot);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && slot == 0 && recentWindowStart > 0) {
                    recentWindowStart--;
                    renderRecentWindow(0);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && !prefs.isShowDock()) {
                    showAllAppsDrawer();
                    return true;
                }
                return false;
            }
        });
        return card;
    }

    private void applyBarStyle() {
        if (dockPill == null) return;
        boolean compact = prefs.isCompactBar();
        int style = prefs.getBarStyle();
        float radius = UiFactory.dp(this, compact ? 21 : 24);
        int padH = UiFactory.dp(this, compact ? 9 : 11);
        int padV = UiFactory.dp(this, compact ? 7 : 8);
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
        } else { // BAR_STYLE_DARK_GLASS (default refined minimalist tint)
            topC = 0x36121722;
            botC = 0x220C1018;
            strokeC = 0x42FFFFFF;
        }
        dockPill.setBackground(UiFactory.glassPill(topC, botC, radius, strokeC, UiFactory.dp(this, 1)));

        if (showContinuePill != null) {
            FrameLayout.LayoutParams scpLp = (FrameLayout.LayoutParams) showContinuePill.getLayoutParams();
            if (scpLp != null) {
                scpLp.bottomMargin = UiFactory.dp(this, prefs.isShowDock() ? (compact ? 86 : 98) : 34);
                showContinuePill.setLayoutParams(scpLp);
            }
        }
        if (continueSection != null) {
            LinearLayout.LayoutParams csLp = (LinearLayout.LayoutParams) continueSection.getLayoutParams();
            if (csLp != null) {
                csLp.bottomMargin = UiFactory.dp(this, prefs.isShowDock() ? 10 : 28);
                continueSection.setLayoutParams(csLp);
            }
        }
    }

    private void rebuildDock() {
        dockPill.removeAllViews();
        dockFocusTargets.clear();
        applyBarStyle();

        boolean showDock = prefs.isShowDock();
        dockArea.setVisibility(showDock ? View.VISIBLE : View.GONE);
        if (hiddenBarHandle != null) {
            hiddenBarHandle.setVisibility((!showDock && drawerDialog == null && wallpaperExplorerOverlay == null)
                    ? View.VISIBLE : View.GONE);
        }
        if (!showDock) {
            if (drawerDialog == null || !drawerDialog.isShowing()) {
                if (idleFocusAnchor != null) {
                    idleFocusAnchor.post(new Runnable() {
                        @Override
                        public void run() { idleFocusAnchor.requestFocus(); }
                    });
                }
            }
            return;
        }

        List<String> dockPkgs = prefs.getDockApps();
        List<AppEntry> dockEntries = new ArrayList<>();
        for (String pkg : dockPkgs) {
            AppEntry e = appByPkg.get(pkg);
            if (e != null && !dockEntries.contains(e)) dockEntries.add(e);
        }

        boolean compact = prefs.isCompactBar();
        int tileSize = UiFactory.dp(this, compact ? 42 : 50);
        int outerSize = tileSize + UiFactory.dp(this, 6);
        int gap = UiFactory.dp(this, compact ? 4 : 5);
        int utilIconPx = UiFactory.dp(this, compact ? 20 : 23);
        View viewToFocus = null;

        for (int i = 0; i < dockEntries.size(); i++) {
            final AppEntry entry = dockEntries.get(i);
            final int idx = i;
            View tile = createDockAppTile(entry, tileSize, idx);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(outerSize, outerSize);
            lp.rightMargin = gap;
            dockPill.addView(tile, lp);
            dockFocusTargets.add(tile);
            if (dockReorderMode && entry.packageName.equals(dockReorderPkg)) {
                viewToFocus = tile;
            }
        }

        // Subtle glass divider before utility icons
        View div = new View(this);
        div.setBackgroundColor(0x38FFFFFF);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(UiFactory.dp(this, 1), UiFactory.dp(this, compact ? 24 : 30));
        dlp.leftMargin = UiFactory.dp(this, 3);
        dlp.rightMargin = UiFactory.dp(this, 6);
        dockPill.addView(div, dlp);

        // Art gallery screensaver preview icon (optional)
        if (prefs.isShowArtButton()) {
            View artBtn = createDockUtilTile(
                    UiFactory.makeFrameIcon(this, 0xDDFFFFFF, utilIconPx),
                    UiFactory.makeFrameIcon(this, 0xFF11131A, utilIconPx),
                    "Galería de arte",
                    tileSize,
                    new Runnable() {
                        @Override
                        public void run() {
                            startActivity(new Intent(MainActivity.this, ArtPreviewActivity.class));
                        }
                    });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(outerSize, outerSize);
            alp.rightMargin = gap;
            dockPill.addView(artBtn, alp);
        }

        // All Apps (...) button -> frosted full-screen app drawer
        View moreBtn = createDockUtilTile(
                UiFactory.makeDotsIcon(this, 0xDDFFFFFF, utilIconPx),
                UiFactory.makeDotsIcon(this, 0xFF11131A, utilIconPx),
                "Todas las apps",
                tileSize,
                new Runnable() {
                    @Override
                    public void run() { showAllAppsDrawer(); }
                });
        dockPill.addView(moreBtn, new LinearLayout.LayoutParams(outerSize, outerSize));

        final View target = viewToFocus != null ? viewToFocus : (dockFocusTargets.isEmpty() ? moreBtn : dockFocusTargets.get(0));
        if (target != null && (drawerDialog == null || !drawerDialog.isShowing())) {
            target.post(new Runnable() {
                @Override
                public void run() { target.requestFocus(); }
            });
        }
    }

    private View createDockAppTile(final AppEntry entry, int iconSize, final int dockIndex) {
        final FrameLayout outer = new FrameLayout(this);
        outer.setFocusable(true);
        outer.setFocusableInTouchMode(false);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        boolean compact = prefs.isCompactBar();
        final float outerR = UiFactory.dp(this, compact ? 14 : 16);
        final float innerR = UiFactory.dp(this, compact ? 11 : 13);
        final GradientDrawable normalHalo = UiFactory.roundRect(0x00000000, outerR, 0x00000000, 0);
        final GradientDrawable focusHalo = UiFactory.roundRect(0x1CFFFFFF, outerR, 0xC8FFFFFF, UiFactory.dp(this, 1.2f));
        final GradientDrawable moveHalo = UiFactory.roundRect(0x28FFD666, outerR, 0xFFFFD666, UiFactory.dp(this, 1.6f));

        final boolean reordering = dockReorderMode && entry.packageName.equals(dockReorderPkg);
        outer.setBackground(reordering ? moveHalo : normalHalo);

        // Clipped inner squircle sits cleanly centered inside the outer halo — zero corner bleed!
        final FrameLayout iconBox = new FrameLayout(this);
        FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(iconSize, iconSize);
        boxLp.gravity = Gravity.CENTER;
        iconBox.setLayoutParams(boxLp);
        UiFactory.applyRoundedClip(iconBox, innerR);

        if (entry.icon != null) {
            iconBox.setBackground(UiFactory.cardBackdrop(entry.dominantColor));
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.icon);
            iconBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (entry.banner != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.banner);
            iconBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            iconBox.setBackground(UiFactory.cardBackdrop(entry.dominantColor));
        }

        // Subtle top glass sheen revealed softly on focus
        final View sheen = new View(this);
        sheen.setBackground(UiFactory.topGlassSheen(innerR));
        sheen.setAlpha(0f);
        iconBox.addView(sheen, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(iconSize * 0.45f)));
        outer.addView(iconBox);

        final DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
        final float lift = -UiFactory.dp(this, 2);
        outer.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                float sc = hasFocus ? 1.09f : 1f;
                v.animate().scaleX(sc).scaleY(sc)
                        .translationY(hasFocus ? lift : 0f)
                        .setDuration(140).setInterpolator(interp).start();
                sheen.animate().alpha(hasFocus ? 1f : 0f).setDuration(130).start();
                outer.setBackground((dockReorderMode && entry.packageName.equals(dockReorderPkg))
                        ? moveHalo : (hasFocus ? focusHalo : normalHalo));
                if (hasFocus) {
                    moveDockFloatingLabel(v, entry.label);
                }
            }
        });

        outer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (dockReorderMode) exitDockReorder();
                else launchApp(entry);
            }
        });
        outer.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!dockReorderMode) showAppContextMenu(entry, true);
                return true;
            }
        });
        outer.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (dockReorderMode && entry.packageName.equals(dockReorderPkg)) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { moveDockApp(dockIndex, -1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { moveDockApp(dockIndex, 1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                        exitDockReorder();
                        return true;
                    }
                }
                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    showAppContextMenu(entry, true);
                    return true;
                }
                return false;
            }
        });
        return outer;
    }

    private View createDockUtilTile(final Drawable normalIcon, final Drawable focusIcon, final String label, int iconSize, final Runnable action) {
        final FrameLayout outer = new FrameLayout(this);
        outer.setFocusable(true);
        outer.setFocusableInTouchMode(false);
        outer.setClipChildren(false);
        boolean compact = prefs.isCompactBar();
        float outerR = UiFactory.dp(this, compact ? 14 : 16);
        float innerR = UiFactory.dp(this, compact ? 11 : 13);
        int glyphPx = UiFactory.dp(this, compact ? 20 : 23);
        final GradientDrawable normalHalo = UiFactory.roundRect(0x00000000, outerR, 0x00000000, 0);
        final GradientDrawable focusHalo = UiFactory.roundRect(0x1CFFFFFF, outerR, 0xC8FFFFFF, UiFactory.dp(this, 1.2f));
        outer.setBackground(normalHalo);

        final FrameLayout tile = new FrameLayout(this);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(iconSize, iconSize);
        tlp.gravity = Gravity.CENTER;
        final GradientDrawable normalBg = UiFactory.roundRect(0x20FFFFFF, innerR, 0x30FFFFFF, UiFactory.dp(this, 1));
        final GradientDrawable focusBg = UiFactory.roundRect(0xF0FFFFFF, innerR, 0xFFFFFFFF, 0);
        tile.setBackground(normalBg);

        final ImageView iv = new ImageView(this);
        iv.setImageDrawable(normalIcon);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(glyphPx, glyphPx);
        ilp.gravity = Gravity.CENTER;
        tile.addView(iv, ilp);
        outer.addView(tile, tlp);

        final DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
        final float lift = -UiFactory.dp(this, 2);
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
            @Override
            public void onClick(View v) { action.run(); }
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
        int to = from + delta;
        if (from < 0 || from >= dock.size() || to < 0 || to >= dock.size()) return;
        String pkg = dock.remove(from);
        dock.add(to, pkg);
        prefs.setDockApps(dock);
        rebuildDock();
    }

    private void exitDockReorder() {
        dockReorderMode = false;
        dockReorderPkg = null;
        reorderHint.setVisibility(View.GONE);
        rebuildDock();
    }

    private void launchApp(AppEntry entry) {
        prefs.recordRecentApp(entry.packageName);
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(entry.isTvApp ? Intent.CATEGORY_LEANBACK_LAUNCHER : Intent.CATEGORY_LAUNCHER);
            i.setComponent(entry.componentName);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
        } catch (Throwable t) {
            try {
                Intent fallback = getPackageManager().getLeanbackLaunchIntentForPackage(entry.packageName);
                if (fallback == null) fallback = getPackageManager().getLaunchIntentForPackage(entry.packageName);
                if (fallback != null) {
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    startActivity(fallback);
                    return;
                }
            } catch (Throwable ignored) {}
            Toast.makeText(this, "No se pudo abrir " + entry.label, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (wallpaperExplorerOverlay != null && keyCode == KeyEvent.KEYCODE_BACK) {
            return true;
        }
        if (dockReorderMode && keyCode == KeyEvent.KEYCODE_BACK) {
            exitDockReorder();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            showSettingsDialog();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && !prefs.isShowDock() && wallpaperExplorerOverlay == null) {
            showAllAppsDrawer();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ==================== ALL APPS FROSTED DRAWER ====================

    private void setHomeUiHiddenForDrawer(boolean hide) {
        if (hide) {
            heroClockBox.setVisibility(View.GONE);
            metaHeaderBox.setVisibility(View.GONE);
            if (fgDepthImage != null) fgDepthImage.setVisibility(View.GONE);
            bottomStack.setVisibility(View.GONE);
            bottomScrim.setVisibility(View.GONE);
            gearButton.setVisibility(View.GONE);
            if (showContinuePill != null) showContinuePill.setVisibility(View.GONE);
            if (hiddenBarHandle != null) hiddenBarHandle.setVisibility(View.GONE);
        } else {
            bottomStack.setVisibility(View.VISIBLE);
            bottomScrim.setVisibility(View.VISIBLE);
            gearButton.setVisibility(View.VISIBLE);
            applyClockAndWeatherConfig();
            if (showContinuePill != null) {
                boolean showRestore = prefs.isWatchNextEnabled() && !prefs.isShowContinueRow();
                showContinuePill.setVisibility(showRestore ? View.VISIBLE : View.GONE);
            }
            if (hiddenBarHandle != null) {
                hiddenBarHandle.setVisibility(prefs.isShowDock() ? View.GONE : View.VISIBLE);
            }
            if (!prefs.isShowDock() && idleFocusAnchor != null) {
                idleFocusAnchor.post(new Runnable() {
                    @Override
                    public void run() { idleFocusAnchor.requestFocus(); }
                });
            }
        }
    }

    private void showAllAppsDrawer() {
        if (drawerDialog != null && drawerDialog.isShowing()) drawerDialog.dismiss();

        DisplayMetrics dm = getResources().getDisplayMetrics();
        final Dialog d = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        drawerDialog = d;
        setHomeUiHiddenForDrawer(true);
        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface dialog) {
                if (drawerDialog == d) {
                    drawerDialog = null;
                    setHomeUiHiddenForDrawer(false);
                }
            }
        });

        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0x52060810);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPadding(UiFactory.dp(this, 44), UiFactory.dp(this, 34), UiFactory.dp(this, 44), UiFactory.dp(this, 24));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiFactory.dp(this, 14), 0, UiFactory.dp(this, 14), 0);
        TextView title = new TextView(this);
        title.setText("Todas las aplicaciones");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(26);
        title.setShadowLayer(12f, 0f, 2f, 0x99000000);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tip = new TextView(this);
        tip.setText("Mantén OK para fijar en la barra u ocultar");
        tip.setTextColor(0xDDFFFFFF);
        tip.setTextSize(13);
        tip.setShadowLayer(8f, 0f, 1f, 0x99000000);
        header.addView(tip);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = UiFactory.dp(this, 14);
        content.addView(header, hlp);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        // Generous inner horizontal/top padding so 1.07x focused edge cards never clip at ScrollView bounds
        grid.setPadding(UiFactory.dp(this, 14), UiFactory.dp(this, 14), UiFactory.dp(this, 14), UiFactory.dp(this, 42));

        Set<String> hidden = prefs.getHiddenApps();
        final List<String> dockPkgs = prefs.getDockApps();
        List<AppEntry> pinned = new ArrayList<>();
        List<AppEntry> others = new ArrayList<>();
        for (AppEntry e : allApps) {
            if (hidden.contains(e.packageName)) continue;
            if (dockPkgs.contains(e.packageName)) pinned.add(e);
            else others.add(e);
        }
        Collections.sort(pinned, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return Integer.compare(dockPkgs.indexOf(a.packageName), dockPkgs.indexOf(b.packageName));
            }
        });
        Collections.sort(others, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        List<AppEntry> visible = new ArrayList<>(pinned.size() + others.size());
        visible.addAll(pinned);
        visible.addAll(others);

        int cols = 5;
        int gap = UiFactory.dp(this, 20);
        int cardW = (dm.widthPixels - UiFactory.dp(this, 88) - UiFactory.dp(this, 28) - gap * (cols - 1)) / cols;
        int cardH = Math.round(cardW * 9f / 16f);
        int rows = (visible.size() + cols - 1) / cols;

        View firstCard = null;
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = UiFactory.dp(this, 18);

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx >= visible.size()) {
                    View empty = new View(this);
                    LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(cardW, 1);
                    if (c < cols - 1) elp.rightMargin = gap;
                    row.addView(empty, elp);
                    continue;
                }
                final AppEntry entry = visible.get(idx);
                View card = createDrawerCard(entry, cardW, cardH, dockPkgs.contains(entry.packageName), r == 0, d);
                if (firstCard == null) firstCard = card;
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (c < cols - 1) clp.rightMargin = gap;
                row.addView(card, clp);
            }
            grid.addView(row, rlp);
        }

        sv.addView(grid);
        content.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        overlay.addView(content);
        content.setAlpha(0f);
        content.setTranslationY(UiFactory.dp(this, 46));
        d.setContentView(overlay);
        d.show();
        content.animate().alpha(1f).translationY(0f).setDuration(220)
                .setInterpolator(new DecelerateInterpolator(1.8f)).start();
        if (firstCard != null) {
            final View fc = firstCard;
            fc.post(new Runnable() {
                @Override
                public void run() { fc.requestFocus(); }
            });
        }
    }

    private View createDrawerCard(final AppEntry entry, int w, int h, boolean inDock, final boolean isFirstRow, final Dialog drawer) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setFocusable(true);
        wrap.setFocusableInTouchMode(false);
        wrap.setClipChildren(false);

        final int pad = UiFactory.dp(this, 4);
        final float outerR = UiFactory.dp(this, 18);
        final float innerR = UiFactory.dp(this, 14);
        final GradientDrawable nr = UiFactory.roundRect(0x00000000, outerR, 0x00000000, 0);
        final GradientDrawable fr = UiFactory.roundRect(0x22FFFFFF, outerR, 0xE6FFFFFF, UiFactory.dp(this, 1.5f));

        final FrameLayout outer = new FrameLayout(this);
        outer.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        outer.setPadding(pad, pad, pad, pad);
        outer.setBackground(nr);

        FrameLayout card = new FrameLayout(this);
        UiFactory.applyRoundedClip(card, innerR);

        if (entry.banner != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.banner);
            card.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            card.setBackground(UiFactory.cardBackdrop(entry.dominantColor));
            if (entry.icon != null) {
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageDrawable(entry.icon);
                int is = Math.round(h * 0.56f);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(is, is);
                ilp.gravity = Gravity.CENTER;
                card.addView(iv, ilp);
            }
        }

        final View sheen = new View(this);
        sheen.setBackground(UiFactory.topGlassSheen(innerR));
        sheen.setAlpha(0f);
        card.addView(sheen, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(h * 0.45f)));

        if (inDock) {
            TextView pill = new TextView(this);
            pill.setText("FIJADA");
            pill.setTextColor(0xFFFFFFFF);
            pill.setTextSize(8.5f);
            pill.setLetterSpacing(0.06f);
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            pill.setPadding(UiFactory.dp(this, 7), UiFactory.dp(this, 2), UiFactory.dp(this, 7), UiFactory.dp(this, 2));
            pill.setBackground(UiFactory.roundRect(0x99080B12, UiFactory.dp(this, 8), 0x44FFFFFF, UiFactory.dp(this, 1)));
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.gravity = Gravity.TOP | Gravity.END;
            plp.topMargin = UiFactory.dp(this, 7);
            plp.rightMargin = UiFactory.dp(this, 7);
            card.addView(pill, plp);
        }
        outer.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wrap.addView(outer);

        final TextView lbl = new TextView(this);
        lbl.setText(entry.label);
        lbl.setTextColor(0xE6FFFFFF);
        lbl.setTextSize(13);
        lbl.setShadowLayer(8f, 0f, 1.5f, 0xCC000000);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = UiFactory.dp(this, 6);
        wrap.addView(lbl, llp);

        final DecelerateInterpolator interp = new DecelerateInterpolator(1.6f);
        wrap.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f)
                        .setDuration(140).setInterpolator(interp).start();
                outer.setBackground(hasFocus ? fr : nr);
                sheen.animate().alpha(hasFocus ? 1f : 0f).setDuration(140).start();
                lbl.setTextColor(hasFocus ? 0xFFFFFFFF : 0xE6FFFFFF);
            }
        });
        wrap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { drawer.dismiss(); launchApp(entry); }
        });
        wrap.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) { showAppContextMenu(entry, false); return true; }
        });
        wrap.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    showAppContextMenu(entry, false);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP && isFirstRow) {
                    drawer.dismiss();
                    return true;
                }
                return false;
            }
        });
        return wrap;
    }

    // ==================== DIALOGS & SETTINGS ====================

    private Dialog createGlassDialog(int widthDp) { return ModalUi.createGlassDialog(this, widthDp); }
    private LinearLayout createModalPanel(String title, String subtitle) { return ModalUi.createModalPanel(this, title, subtitle); }
    private View createMenuRow(String label, String value, Runnable onClick) { return ModalUi.createMenuRow(this, label, value, onClick); }
    private void showAppContextMenu(final AppEntry entry, final boolean fromDock) {
        final Dialog d = createGlassDialog(390);
        final List<String> dock = prefs.getDockApps();
        final boolean inDock = dock.contains(entry.packageName);
        LinearLayout panel = createModalPanel(entry.label, inDock ? "Fijada en la barra" : "Opciones rápidas");

        panel.addView(createMenuRow("Abrir aplicación", null, new Runnable() {
            @Override
            public void run() { d.dismiss(); if (drawerDialog != null) drawerDialog.dismiss(); launchApp(entry); }
        }));

        panel.addView(createMenuRow(inDock ? "Quitar de la barra" : "Fijar en la barra", null, new Runnable() {
            @Override
            public void run() {
                List<String> list = prefs.getDockApps();
                if (inDock) list.remove(entry.packageName);
                else {
                    if (list.size() >= MAX_DOCK_APPS + 1) {
                        Toast.makeText(MainActivity.this, "La barra tiene un máximo de " + (MAX_DOCK_APPS + 1) + " apps", Toast.LENGTH_SHORT).show();
                    } else {
                        list.add(entry.packageName);
                    }
                }
                prefs.setDockApps(list);
                d.dismiss();
                rebuildDock();
                if (drawerDialog != null && drawerDialog.isShowing()) showAllAppsDrawer();
            }
        }));

        if (fromDock && inDock) {
            panel.addView(createMenuRow("Reordenar en la barra", "◀ ▶", new Runnable() {
                @Override
                public void run() {
                    d.dismiss();
                    dockReorderMode = true;
                    dockReorderPkg = entry.packageName;
                    reorderHint.setVisibility(View.VISIBLE);
                    rebuildDock();
                }
            }));
        }

        panel.addView(createMenuRow("Ocultar aplicación", null, new Runnable() {
            @Override
            public void run() {
                Set<String> hidden = prefs.getHiddenApps();
                hidden.add(entry.packageName);
                prefs.setHiddenApps(hidden);
                List<String> list = prefs.getDockApps();
                list.remove(entry.packageName);
                prefs.setDockApps(list);
                d.dismiss();
                rebuildDock();
                rebuildContinueRow();
                if (drawerDialog != null && drawerDialog.isShowing()) showAllAppsDrawer();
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

    private boolean settingsChipEditing = false;

    private void showSettingsDialog() {
        settingsChipEditing = false;
        final Dialog d = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_BACK && settingsChipEditing) {
                    settingsChipEditing = false;
                    View f = getCurrentFocus();
                    if (f != null && f.getTag() instanceof Runnable) {
                        ((Runnable) f.getTag()).run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        settingsDialogRef = d;
        if (d.getWindow() != null) {
            d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        final FrameLayout backdrop = new FrameLayout(this);
        backdrop.setBackgroundColor(0x8805070E);
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { d.dismiss(); }
        });

        final LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setBackground(UiFactory.glassPill(0xF0121622, 0xF20C0F18, UiFactory.dp(this, 26), 0x48FFFFFF, UiFactory.dp(this, 1)));
        UiFactory.applyRoundedClip(shell, UiFactory.dp(this, 26));
        shell.setElevation(UiFactory.dp(this, 24));
        shell.setClickable(true);
        final FrameLayout.LayoutParams shLp = new FrameLayout.LayoutParams(UiFactory.dp(this, 820), UiFactory.dp(this, 448));
        shLp.gravity = Gravity.CENTER;
        backdrop.addView(shell, shLp);

        // LEFT SIDEBAR
        LinearLayout sidebar = new LinearLayout(this);
        sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setBackground(UiFactory.roundRect(0x16FFFFFF, 0, 0, 0));
        sidebar.setPadding(UiFactory.dp(this, 18), UiFactory.dp(this, 24), UiFactory.dp(this, 18), UiFactory.dp(this, 22));
        shell.addView(sidebar, new LinearLayout.LayoutParams(UiFactory.dp(this, 215), ViewGroup.LayoutParams.MATCH_PARENT));

        TextView brand = new TextView(this);
        brand.setText("xh-tv");
        brand.setTextColor(0xFFFFFFFF);
        brand.setTextSize(22);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        sidebar.addView(brand);

        TextView brandSub = new TextView(this);
        brandSub.setText("Ajustes");
        brandSub.setTextColor(0x88FFFFFF);
        brandSub.setTextSize(12.5f);
        LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bsLp.bottomMargin = UiFactory.dp(this, 20);
        sidebar.addView(brandSub, bsLp);

        // Subtle vertical divider
        View vDiv = new View(this);
        vDiv.setBackgroundColor(0x22FFFFFF);
        shell.addView(vDiv, new LinearLayout.LayoutParams(UiFactory.dp(this, 1), ViewGroup.LayoutParams.MATCH_PARENT));

        // RIGHT DETAIL PANE
        final LinearLayout detailPane = new LinearLayout(this);
        detailPane.setOrientation(LinearLayout.VERTICAL);
        detailPane.setPadding(UiFactory.dp(this, 28), UiFactory.dp(this, 24), UiFactory.dp(this, 28), UiFactory.dp(this, 22));
        shell.addView(detailPane, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final TextView paneTitle = new TextView(this);
        paneTitle.setTextColor(0xFFFFFFFF);
        paneTitle.setTextSize(20);
        paneTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        detailPane.addView(paneTitle);

        final TextView paneSub = new TextView(this);
        paneSub.setTextColor(0x99FFFFFF);
        paneSub.setTextSize(12.5f);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.topMargin = UiFactory.dp(this, 2);
        psLp.bottomMargin = UiFactory.dp(this, 16);
        detailPane.addView(paneSub, psLp);

        final ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout detailList = new LinearLayout(this);
        detailList.setOrientation(LinearLayout.VERTICAL);
        detailList.setClipChildren(false);
        detailList.setClipToPadding(false);
        detailList.setPadding(UiFactory.dp(this, 4), UiFactory.dp(this, 2), UiFactory.dp(this, 4), UiFactory.dp(this, 8));
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        sv.addView(detailList);
        detailPane.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final int[] activeCat = {0};
        final View[] navViews = new View[5];
        final String[] catTitles = {"Apariencia", "Reloj y clima", "Inicio y apps", "Galería de arte", "Televisor"};
        final String[] catSubs = {
                "Fondo de pantalla y estilo visual del inicio",
                "Personaliza cómo y dónde aparece la hora",
                "Controla apps recientes, ocultas y accesos",
                "Obras y reloj adaptable en modo reposo",
                "Ajustes generales de tu TCL"
        };
        final Drawable[] iconsN = {
                UiFactory.makeSwatchIcon(this, 0xCCFFFFFF, UiFactory.dp(this, 18)),
                UiFactory.makeClockIcon(this, 0xCCFFFFFF, UiFactory.dp(this, 18)),
                UiFactory.makeGridIcon(this, 0xCCFFFFFF, UiFactory.dp(this, 18)),
                UiFactory.makeFrameIcon(this, 0xCCFFFFFF, UiFactory.dp(this, 18)),
                UiFactory.makeTvIcon(this, 0xCCFFFFFF, UiFactory.dp(this, 18))
        };
        final Drawable[] iconsF = {
                UiFactory.makeSwatchIcon(this, 0xFF10131C, UiFactory.dp(this, 18)),
                UiFactory.makeClockIcon(this, 0xFF10131C, UiFactory.dp(this, 18)),
                UiFactory.makeGridIcon(this, 0xFF10131C, UiFactory.dp(this, 18)),
                UiFactory.makeFrameIcon(this, 0xFF10131C, UiFactory.dp(this, 18)),
                UiFactory.makeTvIcon(this, 0xFF10131C, UiFactory.dp(this, 18))
        };

        final Runnable[] renderCategory = new Runnable[1];
        renderCategory[0] = new Runnable() {
            @Override
            public void run() {
                int focusIdx = -1;
                View focused = detailList.getFocusedChild();
                if (focused != null) focusIdx = detailList.indexOfChild(focused);
                detailList.removeAllViews();

                int cat = activeCat[0];
                paneTitle.setText(catTitles[cat]);
                paneSub.setText(catSubs[cat]);

                if (cat == 0) { // Apariencia
                    // Visual Wallpaper Swatch Strip
                    TextView swLbl = new TextView(MainActivity.this);
                    swLbl.setText("FONDOS INTEGRADOS");
                    swLbl.setTextColor(0x88FFFFFF);
                    swLbl.setTextSize(10.5f);
                    swLbl.setLetterSpacing(0.10f);
                    swLbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    slp.bottomMargin = UiFactory.dp(MainActivity.this, 8);
                    detailList.addView(swLbl, slp);

                    int totalPresets = WallpaperHelper.PRESET_NAMES.length;
                    int swCols = 6;
                    int maxSlots = 12;
                    boolean hasOverflow = totalPresets > maxSlots;
                    int visibleSlots = hasOverflow ? (maxSlots - 1) : totalPresets;
                    int displayCount = hasOverflow ? maxSlots : totalPresets;
                    int swGap = UiFactory.dp(MainActivity.this, 7);
                    int swRows = (displayCount + swCols - 1) / swCols;
                    LinearLayout swatchGrid = new LinearLayout(MainActivity.this);
                    swatchGrid.setOrientation(LinearLayout.VERTICAL);
                    swatchGrid.setClipChildren(false);
                    swatchGrid.setClipToPadding(false);
                    swatchGrid.setPadding(UiFactory.dp(MainActivity.this, 6), UiFactory.dp(MainActivity.this, 6), UiFactory.dp(MainActivity.this, 6), UiFactory.dp(MainActivity.this, 6));
                    for (int r = 0; r < swRows; r++) {
                        LinearLayout swatchRow = new LinearLayout(MainActivity.this);
                        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
                        swatchRow.setClipChildren(false);
                        swatchRow.setClipToPadding(false);
                        for (int c = 0; c < swCols; c++) {
                            int idxVal = r * swCols + c;
                            if (idxVal >= displayCount) {
                                View empty = new View(MainActivity.this);
                                LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, 1, 1f);
                                if (c < swCols - 1) elp.rightMargin = swGap;
                                swatchRow.addView(empty, elp);
                                continue;
                            }
                            View sw;
                            if (hasOverflow && idxVal == maxSlots - 1) {
                                int extraCount = totalPresets - visibleSlots;
                                sw = createMoreWallpapersTile(extraCount, new Runnable() {
                                    @Override
                                    public void run() {
                                        d.dismiss();
                                        showWallpaperExplorer(visibleSlots);
                                    }
                                });
                            } else {
                                final int idx = idxVal;
                                final boolean selected = !prefs.isUseCustomWallpaper() && WallpaperHelper.normalizePreset(prefs.getBgPreset()) == idx;
                                sw = createWallpaperSwatch(idx, selected, new Runnable() {
                                    @Override
                                    public void run() {
                                        d.dismiss();
                                        showWallpaperExplorer(idx);
                                    }
                                });
                            }
                            if (c == 0) {
                                sw.setOnKeyListener(new View.OnKeyListener() {
                                    @Override
                                    public boolean onKey(View v, int keyCode, KeyEvent event) {
                                        if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                            if (navViews[activeCat[0]] != null) navViews[activeCat[0]].requestFocus();
                                            return true;
                                        }
                                        return false;
                                    }
                                });
                            }
                            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(0, UiFactory.dp(MainActivity.this, 44), 1f);
                            if (c < swCols - 1) swLp.rightMargin = swGap;
                            swatchRow.addView(sw, swLp);
                        }
                        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        if (r < swRows - 1) srLp.bottomMargin = UiFactory.dp(MainActivity.this, 7);
                        swatchGrid.addView(swatchRow, srLp);
                    }
                    LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rowLp.bottomMargin = UiFactory.dp(MainActivity.this, 14);
                    detailList.addView(swatchGrid, rowLp);

                    detailList.addView(createSettingsActionRow("Explorar fondos (pantalla completa)", "Vista previa", new Runnable() {
                        @Override
                        public void run() {
                            d.dismiss();
                            showWallpaperExplorer(WallpaperHelper.normalizePreset(prefs.getBgPreset()));
                        }
                    }));
                    detailList.addView(createSettingsActionRow("Imagen propia (PC / TV)", "Elegir", new Runnable() {
                        @Override
                        public void run() { d.dismiss(); showWallpaperPickerDialog(); }
                    }));
                    final int[] dimSteps = {0, 15, 30, 45, 60};
                    detailList.addView(createSettingsChipRow("Oscurecer foto propia", prefs.getDimLevel() + "%", new Runnable() {
                        @Override
                        public void run() {
                            int prev = dimSteps[dimSteps.length - 1];
                            for (int i = 0; i < dimSteps.length; i++) {
                                if (dimSteps[i] == prefs.getDimLevel()) { prev = dimSteps[(i - 1 + dimSteps.length) % dimSteps.length]; break; }
                            }
                            prefs.setDimLevel(prev);
                            applyWallpaper();
                            renderCategory[0].run();
                        }
                    }, new Runnable() {
                        @Override
                        public void run() {
                            int next = dimSteps[0];
                            for (int i = 0; i < dimSteps.length; i++) {
                                if (dimSteps[i] == prefs.getDimLevel()) { next = dimSteps[(i + 1) % dimSteps.length]; break; }
                            }
                            prefs.setDimLevel(next);
                            applyWallpaper();
                            renderCategory[0].run();
                        }
                    }));
                } else if (cat == 1) { // Reloj y clima
                    final String[] posNames = {"Según el fondo", "Centro grande", "Arriba derecha", "Arriba izquierda", "Oculto"};
                    detailList.addView(createSettingsChipRow("Posición del reloj", posNames[Math.min(4, prefs.getClockPosition())],
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setClockPosition((prefs.getClockPosition() + 4) % 5);
                                    applyClockAndWeatherConfig();
                                    renderCategory[0].run();
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setClockPosition((prefs.getClockPosition() + 1) % 5);
                                    applyClockAndWeatherConfig();
                                    renderCategory[0].run();
                                }
                            }));
                    final String[] styleNames = {"Cristal translúcido", "Blanco sólido", "Minimal fino"};
                    detailList.addView(createSettingsChipRow("Estilo visual", styleNames[prefs.getClockStyle()],
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setClockStyle((prefs.getClockStyle() + 2) % 3);
                                    applyClockAndWeatherConfig();
                                    renderCategory[0].run();
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setClockStyle((prefs.getClockStyle() + 1) % 3);
                                    applyClockAndWeatherConfig();
                                    renderCategory[0].run();
                                }
                            }));
                    Runnable flip24 = new Runnable() {
                        @Override
                        public void run() {
                            prefs.setClock24h(!prefs.isClock24h());
                            applyClockAndWeatherConfig();
                            renderCategory[0].run();
                        }
                    };
                    detailList.addView(createSettingsChipRow("Formato de hora", prefs.isClock24h() ? "24 horas" : "12 horas", flip24, flip24));
                    Runnable flipDot = new Runnable() {
                        @Override
                        public void run() {
                            prefs.setUseMiddleDot(!prefs.isUseMiddleDot());
                            applyClockAndWeatherConfig();
                            renderCategory[0].run();
                        }
                    };
                    detailList.addView(createSettingsChipRow("Separador", prefs.isUseMiddleDot() ? "Punto (23·13)" : "Dos puntos (23:13)", flipDot, flipDot));
                    detailList.addView(createSettingsToggleRow("Mostrar fecha", prefs.isShowDate(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowDate(!prefs.isShowDate());
                            applyClockAndWeatherConfig();
                            renderCategory[0].run();
                        }
                    }));
                    String wxTxt = prefs.isShowWeather() && !prefs.getWeatherTemp().isEmpty() ? "Clima (" + prefs.getWeatherTemp() + ")" : "Mostrar clima";
                    detailList.addView(createSettingsToggleRow(wxTxt, prefs.isShowWeather(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowWeather(!prefs.isShowWeather());
                            applyClockAndWeatherConfig();
                            if (prefs.isShowWeather()) loadWeather(true);
                            renderCategory[0].run();
                        }
                    }));
                } else if (cat == 2) { // Inicio y apps
                    detailList.addView(createSettingsToggleRow("Mostrar barra rápida", prefs.isShowDock(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowDock(!prefs.isShowDock());
                            rebuildDock();
                            renderCategory[0].run();
                        }
                    }));
                    Runnable flipBarSize = new Runnable() {
                        @Override
                        public void run() {
                            prefs.setCompactBar(!prefs.isCompactBar());
                            rebuildDock();
                            renderCategory[0].run();
                        }
                    };
                    detailList.addView(createSettingsChipRow("Tamaño de la barra", prefs.isCompactBar() ? "Compacta" : "Estándar", flipBarSize, flipBarSize));
                    final String[] barStyles = {"Cristal oscuro", "Cristal claro", "Ultra sutil"};
                    detailList.addView(createSettingsChipRow("Estilo de cristal", barStyles[Math.min(2, prefs.getBarStyle())],
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setBarStyle((prefs.getBarStyle() + 2) % 3);
                                    applyBarStyle();
                                    renderCategory[0].run();
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setBarStyle((prefs.getBarStyle() + 1) % 3);
                                    applyBarStyle();
                                    renderCategory[0].run();
                                }
                            }));
                    boolean wnEnabled = prefs.isWatchNextEnabled();
                    detailList.addView(createSettingsToggleRow("Seguir viendo", wnEnabled, new Runnable() {
                        @Override
                        public void run() {
                            boolean next = !prefs.isWatchNextEnabled();
                            prefs.setWatchNextEnabled(next);
                            rebuildContinueRow();
                            renderCategory[0].run();
                        }
                    }));
                    View showRow = createSettingsToggleRow("Mostrar en el inicio", wnEnabled && prefs.isShowContinueRow(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowContinueRow(!prefs.isShowContinueRow());
                            rebuildContinueRow();
                            renderCategory[0].run();
                        }
                    });
                    if (!wnEnabled) {
                        showRow.setAlpha(0.36f);
                        showRow.setFocusable(false);
                        showRow.setClickable(false);
                    }
                    detailList.addView(showRow);
                    int exCount = prefs.getWatchNextExcluded().size();
                    View exRow = createSettingsActionRow("Excluidas de Seguir viendo", wnEnabled ? (exCount + (exCount == 1 ? " app" : " apps")) : "Desactivado", new Runnable() {
                        @Override
                        public void run() { d.dismiss(); showWatchNextExcludedDialog(); }
                    });
                    if (!wnEnabled) {
                        exRow.setAlpha(0.36f);
                        exRow.setFocusable(false);
                        exRow.setClickable(false);
                    }
                    detailList.addView(exRow);
                    int hidCount = prefs.getHiddenApps().size();
                    detailList.addView(createSettingsActionRow("Apps ocultas del inicio", hidCount + (hidCount == 1 ? " oculta" : " ocultas"), new Runnable() {
                        @Override
                        public void run() { d.dismiss(); showHiddenAppsDialog(); }
                    }));
                    detailList.addView(createSettingsToggleRow("Apps externas (APK)", prefs.isShowSideloaded(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowSideloaded(!prefs.isShowSideloaded());
                            loadAppsAsync();
                            renderCategory[0].run();
                        }
                    }));
                    TextView note = new TextView(MainActivity.this);
                    note.setText("Incluye apps instaladas fuera de Google Play TV (como Downloader o APKs). Si ocultas la barra, pulsa ▼ en el inicio para abrir Todas las apps.");
                    note.setTextColor(0x88FFFFFF);
                    note.setTextSize(11.5f);
                    note.setPadding(UiFactory.dp(MainActivity.this, 6), UiFactory.dp(MainActivity.this, 8), UiFactory.dp(MainActivity.this, 6), 0);
                    detailList.addView(note);
                } else if (cat == 3) { // Galería de arte
                    final String[] modeNames = {"Rotar todas", "Solo favoritas", "Obra fija"};
                    detailList.addView(createSettingsChipRow("Modo de galería", modeNames[prefs.getArtMode()],
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setArtMode((prefs.getArtMode() + 2) % 3);
                                    renderCategory[0].run();
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setArtMode((prefs.getArtMode() + 1) % 3);
                                    renderCategory[0].run();
                                }
                            }));
                    int favCount = prefs.getArtFavorites().size();
                    detailList.addView(createSettingsActionRow("Obras y favoritas", favCount + " favoritas", new Runnable() {
                        @Override
                        public void run() { d.dismiss(); showArtworkPickerDialog(); }
                    }));
                    final int[] ivs = {20, 45, 90, 180};
                    detailList.addView(createSettingsChipRow("Cambiar obra cada", prefs.getArtIntervalSec() + " segundos",
                            new Runnable() {
                                @Override
                                public void run() {
                                    int prev = ivs[ivs.length - 1];
                                    for (int i = 0; i < ivs.length; i++) {
                                        if (ivs[i] == prefs.getArtIntervalSec()) { prev = ivs[(i - 1 + ivs.length) % ivs.length]; break; }
                                    }
                                    prefs.setArtIntervalSec(prev);
                                    renderCategory[0].run();
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    int next = ivs[0];
                                    for (int i = 0; i < ivs.length; i++) {
                                        if (ivs[i] == prefs.getArtIntervalSec()) { next = ivs[(i + 1) % ivs.length]; break; }
                                    }
                                    prefs.setArtIntervalSec(next);
                                    renderCategory[0].run();
                                }
                            }));
                    detailList.addView(createSettingsToggleRow("Mostrar título y autor", prefs.isArtShowCaption(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setArtShowCaption(!prefs.isArtShowCaption());
                            renderCategory[0].run();
                        }
                    }));
                    detailList.addView(createSettingsToggleRow("Botón de galería en la barra", prefs.isShowArtButton(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowArtButton(!prefs.isShowArtButton());
                            rebuildDock();
                            renderCategory[0].run();
                        }
                    }));
                    detailList.addView(createSettingsActionRow("Abrir Galería de arte ahora", "Vista previa", new Runnable() {
                        @Override
                        public void run() {
                            d.dismiss();
                            startActivity(new Intent(MainActivity.this, ArtPreviewActivity.class));
                        }
                    }));
                } else { // Televisor
                    detailList.addView(createSettingsActionRow("Ajustes del sistema TV", "Abrir", new Runnable() {
                        @Override
                        public void run() {
                            d.dismiss();
                            try { startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                            catch (Throwable ignored) {}
                        }
                    }));
                    detailList.addView(createSettingsActionRow("Salvapantallas del sistema", "Configurar", new Runnable() {
                        @Override
                        public void run() {
                            d.dismiss();
                            try { startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                            catch (Throwable t) {
                                try { startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                                catch (Throwable ignored) {}
                            }
                        }
                    }));
                }

                if (focusIdx >= 0 && focusIdx < detailList.getChildCount()) {
                    detailList.getChildAt(focusIdx).requestFocus();
                }

                // Ensure DPAD_LEFT from any right-pane row always returns to the active sidebar tab
                final View activeNav = navViews[cat];
                for (int i = 0; i < detailList.getChildCount(); i++) {
                    View row = detailList.getChildAt(i);
                    if (row.isFocusable() && activeNav != null) {
                        row.setNextFocusLeftId(activeNav.getId());
                    }
                }
            }
        };

        for (int i = 0; i < catTitles.length; i++) {
            final int idx = i;
            final LinearLayout nav = new LinearLayout(this);
            nav.setOrientation(LinearLayout.HORIZONTAL);
            nav.setGravity(Gravity.CENTER_VERTICAL);
            nav.setFocusable(true);
            nav.setFocusableInTouchMode(false);
            nav.setPadding(UiFactory.dp(this, 14), UiFactory.dp(this, 11), UiFactory.dp(this, 14), UiFactory.dp(this, 11));
            final float nr = UiFactory.dp(this, 12);
            final GradientDrawable bgIdle = UiFactory.roundRect(0x00000000, nr, 0, 0);
            final GradientDrawable bgSelected = UiFactory.roundRect(0x28FFFFFF, nr, 0, 0);
            final GradientDrawable bgFocus = UiFactory.roundRect(0xF5FFFFFF, nr, 0, 0);

            final ImageView ic = new ImageView(this);
            ic.setImageDrawable(iconsN[idx]);
            nav.addView(ic, new LinearLayout.LayoutParams(UiFactory.dp(this, 18), UiFactory.dp(this, 18)));

            final TextView lbl = new TextView(this);
            lbl.setText(catTitles[idx]);
            lbl.setTextSize(14.5f);
            lbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            lbl.setTextColor(0xD8FFFFFF);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            llp.leftMargin = UiFactory.dp(this, 11);
            nav.addView(lbl, llp);

            nav.setId(View.generateViewId());
            nav.setBackground(idx == 0 ? bgSelected : bgIdle);
            nav.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    if (hasFocus && activeCat[0] != idx) {
                        int old = activeCat[0];
                        activeCat[0] = idx;
                        if (navViews[old] != null) navViews[old].setBackground(bgIdle);
                        renderCategory[0].run();
                    }
                    v.setBackground(hasFocus ? bgFocus : (activeCat[0] == idx ? bgSelected : bgIdle));
                    ic.setImageDrawable(hasFocus ? iconsF[idx] : iconsN[idx]);
                    lbl.setTextColor(hasFocus ? 0xFF10131C : 0xE6FFFFFF);
                }
            });
            nav.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    int old = activeCat[0];
                    activeCat[0] = idx;
                    if (navViews[old] != null && old != idx) navViews[old].setBackground(bgIdle);
                    v.setBackground(bgSelected);
                    renderCategory[0].run();
                    focusFirstControlInList(detailList);
                }
            });
            nav.setOnKeyListener(new View.OnKeyListener() {
                @Override
                public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        focusFirstControlInList(detailList);
                        return true;
                    }
                    return false;
                }
            });
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.bottomMargin = UiFactory.dp(this, 5);
            sidebar.addView(nav, nlp);
            navViews[i] = nav;
        }

        renderCategory[0].run();
        d.setContentView(backdrop);
        d.show();
        navViews[0].post(new Runnable() {
            @Override
            public void run() { navViews[0].requestFocus(); }
        });
    }

    private PickerDialogs.Host pickerHost() {
        return new PickerDialogs.Host() {
            @Override public void onWallpaperChanged() { applyWallpaper(); }
            @Override public void onContinueRowChanged() { rebuildContinueRow(); }
            @Override public void onRequestStoragePermission() {
                requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE_PERM);
            }
            @Override public void onLaunchImagePicker() {
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("image/*");
                    startActivityForResult(i, REQ_PICK_IMAGE);
                } catch (Throwable t) {
                    Toast.makeText(MainActivity.this, "No hay explorador instalado en la TV", Toast.LENGTH_SHORT).show();
                }
            }
        };
    }

    private void showWallpaperExplorer(int initialIndex) {
        if (wallpaperExplorerOverlay != null) {
            root.removeView(wallpaperExplorerOverlay);
            wallpaperExplorerOverlay = null;
        }
        wallpaperExplorerOverlay = WallpaperExplorer.show(this, root, prefs, uiHandler, initialIndex, new WallpaperExplorer.Host() {
            @Override
            public void onPreviewPreset(int presetVal) { previewScenePreset(presetVal); }

            @Override
            public void onSetExplorerUiHidden(boolean hidden) {
                bottomStack.setVisibility(hidden ? View.GONE : View.VISIBLE);
                gearButton.setVisibility(hidden ? View.GONE : View.VISIBLE);
                if (hidden) {
                    if (showContinuePill != null) showContinuePill.setVisibility(View.GONE);
                    if (hiddenBarHandle != null) hiddenBarHandle.setVisibility(View.GONE);
                } else {
                    if (hiddenBarHandle != null) {
                        hiddenBarHandle.setVisibility(prefs.isShowDock() ? View.GONE : View.VISIBLE);
                    }
                }
            }

            @Override
            public void onClosed(boolean applied, int prevPreset, boolean prevCustom) {
                wallpaperExplorerOverlay = null;
                if (!applied && prevCustom && !prefs.getCustomWallpaperPath().isEmpty()) {
                    prefs.setCustomWallpaper(prefs.getCustomWallpaperPath());
                }
                applyWallpaper();
                rebuildContinueRow();
                if (applied) {
                    if (!prefs.isShowDock() && idleFocusAnchor != null) {
                        idleFocusAnchor.post(new Runnable() {
                            @Override public void run() { idleFocusAnchor.requestFocus(); }
                        });
                    }
                } else {
                    showSettingsDialog();
                }
            }
        });
    }

    private final SettingsRows.EditState chipEditState = new SettingsRows.EditState() {
        @Override public boolean isEditing() { return settingsChipEditing; }
        @Override public void setEditing(boolean editing) { settingsChipEditing = editing; }
    };

    private boolean focusFirstControlInList(ViewGroup group) { return SettingsRows.focusFirstControlInList(group); }
    private View createMoreWallpapersTile(int extraCount, Runnable onPick) { return SettingsRows.createMoreWallpapersTile(this, extraCount, onPick); }
    private View createWallpaperSwatch(int presetIdx, boolean selected, Runnable onPick) { return SettingsRows.createWallpaperSwatch(this, presetIdx, selected, onPick); }
    private View createSettingsToggleRow(String label, boolean on, Runnable onToggle) { return SettingsRows.createToggleRow(this, label, on, onToggle); }
    private View createSettingsChipRow(String label, String value, Runnable onPrev, Runnable onNext) { return SettingsRows.createChipRow(this, label, value, chipEditState, onPrev, onNext); }
    private View createSettingsActionRow(String label, String actionLabel, Runnable onClick) { return SettingsRows.createActionRow(this, label, actionLabel, onClick); }

    private void showArtworkPickerDialog() { PickerDialogs.showArtworkPicker(this, prefs); }
    private void showWatchNextExcludedDialog() { PickerDialogs.showWatchNextExcluded(this, prefs, allApps, appByPkg, pickerHost()); }
    private void showHiddenAppsDialog() { PickerDialogs.showHiddenApps(this, prefs, appByPkg); }
    private void showWallpaperPickerDialog() { PickerDialogs.showWallpaperPicker(this, prefs, pickerHost()); }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            String saved = WallpaperHelper.copyUriToInternal(this, data.getData());
            if (saved != null) {
                prefs.setCustomWallpaper(saved);
                applyWallpaper();
                Toast.makeText(this, "Fondo aplicado", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
