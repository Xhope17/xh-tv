package com.bmodev.xhtv;

import com.bmodev.xhtv.data.AppRepository;
import com.bmodev.xhtv.data.Prefs;
import com.bmodev.xhtv.data.WallpaperRepository;
import com.bmodev.xhtv.data.WatchNextRepository;
import com.bmodev.xhtv.data.WeatherRepository;
import com.bmodev.xhtv.domain.LauncherRules;
import com.bmodev.xhtv.dream.ArtPreviewActivity;
import com.bmodev.xhtv.model.AppEntry;
import com.bmodev.xhtv.model.SceneStyle;
import com.bmodev.xhtv.ui.AllAppsDrawer;
import com.bmodev.xhtv.ui.ContinueRowController;
import com.bmodev.xhtv.ui.DockController;
import com.bmodev.xhtv.ui.PickerDialogs;
import com.bmodev.xhtv.ui.SettingsDialog;
import com.bmodev.xhtv.ui.UiFactory;
import com.bmodev.xhtv.ui.WallpaperExplorer;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Thin Home Activity coordinator: owns lifecycle, wallpaper/depth-mask layers,
 * hero clock/weather, focus parking, and delegates sections to modular UI controllers.
 */
public class MainActivity extends Activity {

    private static final int REQ_PICK_IMAGE = 1001;
    private static final int REQ_STORAGE_PERM = 1002;
    private static final int MAX_DOCK_APPS = 6;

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

    private View idleFocusAnchor;
    private LinearLayout bottomStack;
    private Dialog settingsDialogRef = null;
    private Dialog drawerDialog = null;
    private View wallpaperExplorerOverlay = null;

    private ContinueRowController continueController;
    private DockController dockController;

    private final List<AppEntry> allApps = new ArrayList<>();
    private final Map<String, AppEntry> appByPkg = new HashMap<>();

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExec = Executors.newSingleThreadExecutor();
    private volatile int previewSeq = 0;
    private boolean previewActive = false;
    private boolean currentDarkClock = false;
    private int currentDateColor = 0xF5FFFFFF;

    private final Runnable debouncedWnRefresh = new Runnable() {
        @Override
        public void run() {
            if (!isFinishing() && !allApps.isEmpty() && prefs.isWatchNextEnabled() && prefs.isShowContinueRow()) {
                continueController.refreshAsync(true);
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
        initControllers();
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
            getContentResolver().registerContentObserver(WatchNextRepository.WATCH_NEXT_URI, true, watchNextObserver);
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
            continueController.refreshAsync(true);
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

    private void initControllers() {
        continueController = new ContinueRowController(this, prefs, uiHandler, bgExec, new ContinueRowController.Host() {
            @Override public boolean isActivityFinishing() { return isFinishing(); }
            @Override public AppEntry getAppByPkg(String pkg) { return appByPkg.get(pkg); }
            @Override public void onFocusGear() { gearButton.requestFocus(); }
            @Override public void onHideDockFloatingLabel() { dockController.fadeOutFloatingLabel(); }
            @Override public void onFallbackFocusAfterHide() {
                if (!dockController.focusFirst()) requestIdleFocus();
            }
            @Override public void onOpenAllApps() { showAllAppsDrawer(); }
            @Override public void onLaunchApp(AppEntry entry) { launchApp(entry); }
            @Override public void onShowAppContextMenu(AppEntry entry, boolean fromDock) {
                showAppContextMenu(entry, fromDock);
            }
        });

        dockController = new DockController(this, prefs, new DockController.Host() {
            @Override public AppEntry getAppByPkg(String pkg) { return appByPkg.get(pkg); }
            @Override public boolean isOverlayOpen() {
                return (drawerDialog != null && drawerDialog.isShowing()) || wallpaperExplorerOverlay != null;
            }
            @Override public void onBarLayoutChanged(boolean showDock, boolean compact) {
                continueController.applyBarLayoutMargins(showDock, compact);
            }
            @Override public void onRequestIdleFocus() { requestIdleFocus(); }
            @Override public void onLaunchApp(AppEntry entry) { launchApp(entry); }
            @Override public void onShowAppContextMenu(AppEntry entry, boolean fromDock) {
                showAppContextMenu(entry, fromDock);
            }
            @Override public void onOpenAllApps() { showAllAppsDrawer(); }
            @Override public void onOpenArtPreview() {
                startActivity(new Intent(MainActivity.this, ArtPreviewActivity.class));
            }
        });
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

        // 3. Giant Hero Clock Layer (sits behind foreground depth mask)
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
        // Cache giant gradient/shadow clock as a single GPU texture to avoid per-frame re-rasterization
        heroClockView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.gravity = Gravity.CENTER_HORIZONTAL;
        heroClockBox.addView(heroClockView, cLp);

        root.addView(heroClockBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 3b. Depth Effect foreground cutout sits in front of the hero clock
        fgDepthImage = new ImageView(this);
        fgDepthImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        fgDepthImage.setVisibility(View.GONE);
        root.addView(fgDepthImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 3c. Weather + Date metadata sits in front of depth mask so spires never clip text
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

        // 4. Soft subtle bottom vignette above depth cutout so bottom controls stay legible
        bottomScrim = new View(this);
        GradientDrawable bVig = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x5805070E, 0x1A05070E, 0x00000000});
        bottomScrim.setBackground(bVig);
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiFactory.dp(this, 290));
        bLp.gravity = Gravity.BOTTOM;
        root.addView(bottomScrim, bLp);

        // 5. Minimal discreet top-right settings gear
        gearButton = buildGearButton();
        FrameLayout.LayoutParams gLp = new FrameLayout.LayoutParams(UiFactory.dp(this, 30), UiFactory.dp(this, 30));
        gLp.gravity = Gravity.TOP | Gravity.END;
        gLp.topMargin = UiFactory.dp(this, 18);
        gLp.rightMargin = UiFactory.dp(this, 22);
        root.addView(gearButton, gLp);

        dockController.buildReorderHint(root);

        // 6. Bottom stack: Continue row + Liquid Glass bar
        bottomStack = new LinearLayout(this);
        bottomStack.setOrientation(LinearLayout.VERTICAL);
        bottomStack.setGravity(Gravity.CENTER_HORIZONTAL);
        bottomStack.setClipChildren(false);
        bottomStack.setClipToPadding(false);

        continueController.buildSection(bottomStack);
        dockController.buildDockArea(bottomStack);
        dockController.buildHiddenHandle(root);

        // Invisible focus parking anchor so Home stays cleanly unselected when bar is hidden
        idleFocusAnchor = buildIdleFocusAnchor();
        FrameLayout.LayoutParams ifaLp = new FrameLayout.LayoutParams(1, 1);
        ifaLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        root.addView(idleFocusAnchor, ifaLp);

        continueController.buildRestorePill(root);

        FrameLayout.LayoutParams bsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bsLp.gravity = Gravity.BOTTOM;
        root.addView(bottomStack, bsLp);

        setContentView(root);
    }

    private LinearLayout buildGearButton() {
        final LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(false);
        btn.setAlpha(0.42f);
        final GradientDrawable idleBg = UiFactory.roundRect(0x00000000, UiFactory.dp(this, 16), 0x00000000, 0);
        final GradientDrawable focusBg = UiFactory.roundRect(0x36FFFFFF, UiFactory.dp(this, 16), 0x66FFFFFF, UiFactory.dp(this, 1));
        btn.setBackground(idleBg);
        final Drawable iconIdle = UiFactory.makeGearIcon(this, 0xE6FFFFFF, UiFactory.dp(this, 15));
        final Drawable iconFocus = UiFactory.makeGearIcon(this, 0xFFFFFFFF, UiFactory.dp(this, 15));
        final ImageView icon = new ImageView(this);
        icon.setImageDrawable(iconIdle);
        btn.addView(icon, new LinearLayout.LayoutParams(UiFactory.dp(this, 15), UiFactory.dp(this, 15)));
        btn.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                btn.setBackground(hasFocus ? focusBg : idleBg);
                icon.setImageDrawable(hasFocus ? iconFocus : iconIdle);
                v.animate().alpha(hasFocus ? 1f : 0.42f).scaleX(hasFocus ? 1.12f : 1f).scaleY(hasFocus ? 1.12f : 1f).setDuration(140).start();
            }
        });
        btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettingsDialog(); }
        });
        btn.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (continueController.focusFromGearDown()) return true;
                    if (dockController.focusFirst()) return true;
                    if (idleFocusAnchor != null) {
                        idleFocusAnchor.requestFocus();
                        return true;
                    }
                }
                return false;
            }
        });
        return btn;
    }

    private View buildIdleFocusAnchor() {
        View anchor = new View(this);
        anchor.setFocusable(true);
        anchor.setFocusableInTouchMode(false);
        anchor.setAlpha(0f);
        anchor.setOnKeyListener(new View.OnKeyListener() {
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
                    if (continueController.focusFromIdleUp()) return true;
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
        return anchor;
    }

    private void requestIdleFocus() {
        if (idleFocusAnchor != null) {
            idleFocusAnchor.post(new Runnable() {
                @Override public void run() { idleFocusAnchor.requestFocus(); }
            });
        }
    }

    private void applyWallpaper() {
        previewActive = false;
        previewSeq++;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        Drawable d = null;
        Drawable fg = null;
        boolean custom = prefs.isUseCustomWallpaper();
        if (custom) {
            d = WallpaperRepository.loadCustomWallpaper(this, prefs.getCustomWallpaperPath(), dm.widthPixels, dm.heightPixels);
            if (d == null) custom = false;
        }
        if (d == null) {
            int preset = prefs.getBgPreset();
            d = WallpaperRepository.buildPresetDrawable(this, preset);
            fg = WallpaperRepository.buildDepthForeground(this, preset);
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
                final Drawable d = WallpaperRepository.buildPresetDrawable(appCtx, presetVal);
                final Drawable fg = WallpaperRepository.buildDepthForeground(appCtx, presetVal);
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
        String fmt = (prefs.isClock24h() ? "HH'" : "h'") + sep + "'mm";
        heroClockView.setFormat12Hour(fmt);
        heroClockView.setFormat24Hour(fmt);

        if (pos == Prefs.CLOCK_HIDDEN) {
            heroClockBox.setVisibility(View.GONE);
            metaHeaderBox.setVisibility(View.GONE);
            if (fgDepthImage != null) fgDepthImage.setVisibility(View.GONE);
            return;
        }
        heroClockBox.setVisibility(View.VISIBLE);
        metaHeaderBox.setVisibility(View.VISIBLE);

        boolean autoScene = (pos == Prefs.CLOCK_AUTO_SCENE);
        final SceneStyle scene = WallpaperRepository.getSceneStyle(activePreset);
        boolean useDepth = autoScene && !isCustomPhoto && scene.hasDepthMask && fgDepthImage.getDrawable() != null;
        if (fgDepthImage != null) fgDepthImage.setVisibility(useDepth ? View.VISIBLE : View.GONE);

        FrameLayout.LayoutParams cLp = (FrameLayout.LayoutParams) heroClockBox.getLayoutParams();
        FrameLayout.LayoutParams mLp = (FrameLayout.LayoutParams) metaHeaderBox.getLayoutParams();
        int childGrav;

        if (autoScene) {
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
        } else {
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
            boolean darkClock = LauncherRules.isDarkColor(scene.clockTopColor);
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
            applyClockShader(new int[]{scene.clockTopColor, scene.clockMidColor, scene.clockBotColor});
        } else {
            currentDarkClock = false;
            currentDateColor = 0xF5FFFFFF;
            heroClockView.setShadowLayer(18f, 0f, 4f, 0x26000000);
            heroDateView.setShadowLayer(14f, 0f, 2f, 0x99000000);
            weatherText.setShadowLayer(12f, 0f, 2f, 0x88000000);
            weatherText.setTextColor(0xF5FFFFFF);
            weatherIcon.clearColorFilter();
            if (style == Prefs.CLOCK_STYLE_GLASS) {
                heroClockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                heroClockView.setTextColor(0xE6FFFFFF);
                heroClockView.post(new Runnable() {
                    @Override public void run() {
                        float h = heroClockView.getHeight();
                        if (h > 10) {
                            heroClockView.getPaint().setShader(UiFactory.heroClockShader(h));
                            heroClockView.invalidate();
                        }
                    }
                });
            } else {
                heroClockView.getPaint().setShader(null);
                heroClockView.setTypeface(Typeface.create(
                        style == Prefs.CLOCK_STYLE_SOLID ? "sans-serif-medium" : "sans-serif-thin", Typeface.NORMAL));
                heroClockView.setTextColor(style == Prefs.CLOCK_STYLE_SOLID ? 0xF5FFFFFF : 0xE6FFFFFF);
                heroClockView.invalidate();
            }
        }
        continueController.syncSectionVisibility();
    }

    private void applyClockShader(final int[] colors) {
        heroClockView.post(new Runnable() {
            @Override
            public void run() {
                float h = heroClockView.getHeight();
                if (h > 10) {
                    heroClockView.getPaint().setShader(new LinearGradient(
                            0f, 0f, 0f, h, colors, new float[]{0f, 0.54f, 1f}, Shader.TileMode.CLAMP));
                    heroClockView.invalidate();
                }
            }
        });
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
        WeatherRepository.fetchIfNeeded(prefs, force, new WeatherRepository.Callback() {
            @Override
            public void onWeather(final WeatherRepository.Result r) {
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
                final List<AppEntry> loaded = AppRepository.queryInstalledApps(MainActivity.this, prefs.isShowSideloaded());
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        allApps.clear();
                        allApps.addAll(loaded);
                        appByPkg.clear();
                        List<String> fallbackOrder = new ArrayList<>(allApps.size());
                        for (AppEntry e : allApps) {
                            appByPkg.put(e.packageName, e);
                            fallbackOrder.add(e.packageName);
                        }
                        if (!prefs.hasInitializedDock() && !allApps.isEmpty()) {
                            prefs.setDockApps(LauncherRules.seedInitialDock(
                                    appByPkg.keySet(), fallbackOrder, AppRepository.PREFERRED_BAR_APPS, MAX_DOCK_APPS));
                        }
                        continueController.rebuild();
                        dockController.rebuild();
                    }
                });
            }
        }).start();
    }

    private void launchApp(AppEntry entry) {
        AppRepository.launchApp(this, prefs, entry);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (wallpaperExplorerOverlay != null && keyCode == KeyEvent.KEYCODE_BACK) return true;
        if (dockController.isReordering() && keyCode == KeyEvent.KEYCODE_BACK) {
            dockController.exitReorder();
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
        if (keyCode == KeyEvent.KEYCODE_BACK) return true;
        return super.onKeyDown(keyCode, event);
    }

    private void setHomeUiHiddenForDrawer(boolean hide) {
        if (hide) {
            heroClockBox.setVisibility(View.GONE);
            metaHeaderBox.setVisibility(View.GONE);
            if (fgDepthImage != null) fgDepthImage.setVisibility(View.GONE);
            bottomStack.setVisibility(View.GONE);
            bottomScrim.setVisibility(View.GONE);
            gearButton.setVisibility(View.GONE);
            continueController.setRestorePillVisibleForOverlay(true);
            dockController.setHiddenHandleVisibleForOverlay(true);
        } else {
            bottomStack.setVisibility(View.VISIBLE);
            bottomScrim.setVisibility(View.VISIBLE);
            gearButton.setVisibility(View.VISIBLE);
            applyClockAndWeatherConfig();
            continueController.setRestorePillVisibleForOverlay(false);
            dockController.setHiddenHandleVisibleForOverlay(false);
            if (!prefs.isShowDock()) requestIdleFocus();
        }
    }

    private AllAppsDrawer.Host drawerHost() {
        return new AllAppsDrawer.Host() {
            @Override public void onDrawerShown(Dialog dialog) {
                drawerDialog = dialog;
                setHomeUiHiddenForDrawer(true);
            }
            @Override public void onDrawerDismissed(Dialog dialog) {
                if (drawerDialog == dialog) {
                    drawerDialog = null;
                    setHomeUiHiddenForDrawer(false);
                }
            }
            @Override public void onLaunchApp(AppEntry entry) { launchApp(entry); }
            @Override public void onDockChanged() { dockController.rebuild(); }
            @Override public void onContinueRowChanged() { continueController.rebuild(); }
            @Override public void onStartDockReorder(String pkg) { dockController.startReorder(pkg); }
        };
    }

    private void showAllAppsDrawer() {
        drawerDialog = AllAppsDrawer.show(this, prefs, allApps, drawerDialog, drawerHost());
    }

    private void showAppContextMenu(AppEntry entry, boolean fromDock) {
        AllAppsDrawer.showContextMenu(this, prefs, allApps, entry, fromDock, drawerDialog, drawerHost());
    }

    private void showSettingsDialog() {
        settingsDialogRef = SettingsDialog.show(this, prefs, new SettingsDialog.Host() {
            @Override public void onOpenWallpaperExplorer(int initialIndex) { showWallpaperExplorer(initialIndex); }
            @Override public void onOpenWallpaperPicker() { showWallpaperPickerDialog(); }
            @Override public void onWallpaperChanged() { applyWallpaper(); }
            @Override public void onClockConfigChanged() { applyClockAndWeatherConfig(); }
            @Override public void onRefreshWeather() { loadWeather(true); }
            @Override public void onContinueRowChanged() { continueController.rebuild(); }
            @Override public void onOpenExcludedApps() { showWatchNextExcludedDialog(); }
            @Override public void onOpenHiddenApps() { showHiddenAppsDialog(); }
            @Override public void onReloadApps() { loadAppsAsync(); }
            @Override public void onDockChanged() { dockController.rebuild(); }
            @Override public void onBarStyleChanged() { dockController.applyBarStyle(); }
            @Override public void onOpenArtworkPicker() { PickerDialogs.showArtworkPicker(MainActivity.this, prefs); }
        });
    }

    private PickerDialogs.Host pickerHost() {
        return new PickerDialogs.Host() {
            @Override public void onWallpaperChanged() { applyWallpaper(); }
            @Override public void onContinueRowChanged() { continueController.rebuild(); }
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
            @Override public void onPreviewPreset(int presetVal) { previewScenePreset(presetVal); }
            @Override public void onSetExplorerUiHidden(boolean hidden) {
                bottomStack.setVisibility(hidden ? View.GONE : View.VISIBLE);
                gearButton.setVisibility(hidden ? View.GONE : View.VISIBLE);
                continueController.setRestorePillVisibleForOverlay(hidden);
                dockController.setHiddenHandleVisibleForOverlay(hidden);
            }
            @Override public void onClosed(boolean applied, int prevPreset, boolean prevCustom) {
                wallpaperExplorerOverlay = null;
                if (!applied && prevCustom && !prefs.getCustomWallpaperPath().isEmpty()) {
                    prefs.setCustomWallpaper(prefs.getCustomWallpaperPath());
                }
                applyWallpaper();
                continueController.rebuild();
                if (applied) {
                    if (!prefs.isShowDock()) requestIdleFocus();
                } else {
                    showSettingsDialog();
                }
            }
        });
    }

    private void showWatchNextExcludedDialog() {
        PickerDialogs.showWatchNextExcluded(this, prefs, allApps, appByPkg, pickerHost());
    }

    private void showHiddenAppsDialog() {
        PickerDialogs.showHiddenApps(this, prefs, appByPkg);
    }

    private void showWallpaperPickerDialog() {
        PickerDialogs.showWallpaperPicker(this, prefs, pickerHost());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            String saved = WallpaperRepository.copyUriToInternal(this, data.getData());
            if (saved != null) {
                prefs.setCustomWallpaper(saved);
                applyWallpaper();
                Toast.makeText(this, "Fondo aplicado", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
