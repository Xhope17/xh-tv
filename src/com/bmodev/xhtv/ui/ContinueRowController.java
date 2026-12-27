package com.bmodev.xhtv.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.bmodev.xhtv.data.Prefs;
import com.bmodev.xhtv.data.WatchNextRepository;
import com.bmodev.xhtv.domain.LauncherRules;
import com.bmodev.xhtv.domain.WatchNextLogic;
import com.bmodev.xhtv.model.AppEntry;
import com.bmodev.xhtv.model.WatchItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;

/**
 * Manages the Home "Seguir viendo" / "Recientes" 3-card sliding row,
 * its "Ocultar" / restore pill toggle, async Watch Next refreshes, and card context menu.
 */
public final class ContinueRowController {

    private static final int WINDOW_SIZE = 3;
    private static final int MAX_ITEMS = 6;
    private static final int MAX_PER_APP = 2;

    public interface Host {
        boolean isActivityFinishing();
        AppEntry getAppByPkg(String pkg);
        void onFocusGear();
        void onHideDockFloatingLabel();
        void onFallbackFocusAfterHide();
        void onOpenAllApps();
        void onLaunchApp(AppEntry entry);
        void onShowAppContextMenu(AppEntry entry, boolean fromDock);
    }

    private final Context ctx;
    private final Prefs prefs;
    private final Handler uiHandler;
    private final ExecutorService bgExec;
    private final Host host;

    private LinearLayout continueSection;
    private TextView continueHeader;
    private TextView continueHideBtn;
    private TextView showContinuePill;
    private LinearLayout continueRow;

    private final List<WatchItem> cachedWatchItems = new ArrayList<>();
    private final List<AppEntry> cachedRecentItems = new ArrayList<>();
    private int watchWindowStart = 0;
    private int recentWindowStart = 0;

    private volatile int wnQuerySeq = 0;
    private String lastWatchNextSig = null;
    private boolean lastModeWasWatchNext = false;

    public ContinueRowController(Context ctx, Prefs prefs, Handler uiHandler, ExecutorService bgExec, Host host) {
        this.ctx = ctx;
        this.prefs = prefs;
        this.uiHandler = uiHandler;
        this.bgExec = bgExec;
        this.host = host;
    }

    public void buildSection(LinearLayout bottomStack) {
        continueSection = new LinearLayout(ctx);
        continueSection.setOrientation(LinearLayout.VERTICAL);
        continueSection.setClipChildren(false);
        continueSection.setClipToPadding(false);
        continueSection.setPadding(UiFactory.dp(ctx, 44), 0, UiFactory.dp(ctx, 44), 0);

        LinearLayout contTitleRow = new LinearLayout(ctx);
        contTitleRow.setOrientation(LinearLayout.HORIZONTAL);
        contTitleRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ctrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctrLp.bottomMargin = UiFactory.dp(ctx, 8);
        ctrLp.leftMargin = UiFactory.dp(ctx, 4);
        ctrLp.rightMargin = UiFactory.dp(ctx, 4);

        continueHeader = new TextView(ctx);
        continueHeader.setText("Recientes");
        continueHeader.setTextColor(0xF0FFFFFF);
        continueHeader.setTextSize(13.5f);
        continueHeader.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        continueHeader.setShadowLayer(8f, 0f, 2f, 0x88000000);
        contTitleRow.addView(continueHeader, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        continueHideBtn = new TextView(ctx);
        continueHideBtn.setText("Ocultar");
        continueHideBtn.setFocusable(true);
        continueHideBtn.setFocusableInTouchMode(false);
        continueHideBtn.setTextColor(0xD8FFFFFF);
        continueHideBtn.setTextSize(11);
        continueHideBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        continueHideBtn.setPadding(UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 4), UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 4));
        final GradientDrawable hideIdle = UiFactory.roundRect(0x2EFFFFFF, UiFactory.dp(ctx, 12), 0x45FFFFFF, UiFactory.dp(ctx, 1));
        final GradientDrawable hideFocus = UiFactory.roundRect(0xF0FFFFFF, UiFactory.dp(ctx, 12), 0xFFFFFFFF, 0);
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
                rebuild();
                if (showContinuePill != null && showContinuePill.getVisibility() == View.VISIBLE) {
                    showContinuePill.post(new Runnable() {
                        @Override public void run() { showContinuePill.requestFocus(); }
                    });
                } else {
                    host.onFallbackFocusAfterHide();
                }
            }
        });
        contTitleRow.addView(continueHideBtn);
        continueSection.addView(contTitleRow, ctrLp);

        continueRow = new LinearLayout(ctx);
        continueRow.setOrientation(LinearLayout.HORIZONTAL);
        continueRow.setClipChildren(false);
        continueRow.setClipToPadding(false);
        continueSection.addView(continueRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csLp.bottomMargin = UiFactory.dp(ctx, 10);
        bottomStack.addView(continueSection, csLp);
    }

    public void buildRestorePill(FrameLayout root) {
        showContinuePill = new TextView(ctx);
        showContinuePill.setText("Seguir viendo");
        showContinuePill.setFocusable(true);
        showContinuePill.setFocusableInTouchMode(false);
        showContinuePill.setTextColor(0xD8FFFFFF);
        showContinuePill.setTextSize(10.5f);
        showContinuePill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        showContinuePill.setPadding(UiFactory.dp(ctx, 11), UiFactory.dp(ctx, 4), UiFactory.dp(ctx, 11), UiFactory.dp(ctx, 4));
        final GradientDrawable scpIdle = UiFactory.roundRect(0x28121722, UiFactory.dp(ctx, 12), 0x42FFFFFF, UiFactory.dp(ctx, 1));
        final GradientDrawable scpFocus = UiFactory.roundRect(0xF0FFFFFF, UiFactory.dp(ctx, 12), 0xFFFFFFFF, 0);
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
                rebuild();
                if (continueHideBtn != null && continueHideBtn.getVisibility() == View.VISIBLE) {
                    continueHideBtn.post(new Runnable() {
                        @Override public void run() { continueHideBtn.requestFocus(); }
                    });
                }
            }
        });
        showContinuePill.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && !prefs.isShowDock()) {
                    host.onOpenAllApps();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    host.onFocusGear();
                    return true;
                }
                return false;
            }
        });
        FrameLayout.LayoutParams scpLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scpLp.gravity = Gravity.BOTTOM | Gravity.END;
        scpLp.rightMargin = UiFactory.dp(ctx, 52);
        scpLp.bottomMargin = UiFactory.dp(ctx, 88);
        root.addView(showContinuePill, scpLp);
    }

    public void applyBarLayoutMargins(boolean showDock, boolean compactBar) {
        if (showContinuePill != null) {
            FrameLayout.LayoutParams scpLp = (FrameLayout.LayoutParams) showContinuePill.getLayoutParams();
            if (scpLp != null) {
                scpLp.bottomMargin = UiFactory.dp(ctx, showDock ? (compactBar ? 86 : 98) : 34);
                showContinuePill.setLayoutParams(scpLp);
            }
        }
        if (continueSection != null) {
            LinearLayout.LayoutParams csLp = (LinearLayout.LayoutParams) continueSection.getLayoutParams();
            if (csLp != null) {
                csLp.bottomMargin = UiFactory.dp(ctx, showDock ? 10 : 28);
                continueSection.setLayoutParams(csLp);
            }
        }
    }

    public void syncSectionVisibility() {
        if (continueSection != null) {
            continueSection.setVisibility((prefs.isWatchNextEnabled() && prefs.isShowContinueRow())
                    ? View.VISIBLE : View.GONE);
        }
    }

    public void setRestorePillVisibleForOverlay(boolean overlayHidden) {
        if (showContinuePill == null) return;
        if (overlayHidden) {
            showContinuePill.setVisibility(View.GONE);
        } else {
            boolean showRestore = prefs.isWatchNextEnabled() && !prefs.isShowContinueRow();
            showContinuePill.setVisibility(showRestore ? View.VISIBLE : View.GONE);
        }
    }

    public boolean focusFromGearDown() {
        if (!prefs.isWatchNextEnabled()) return false;
        if (continueSection.getVisibility() == View.VISIBLE && continueHideBtn.getVisibility() == View.VISIBLE) {
            continueHideBtn.requestFocus();
            return true;
        }
        if (showContinuePill != null && showContinuePill.getVisibility() == View.VISIBLE) {
            showContinuePill.requestFocus();
            return true;
        }
        return false;
    }

    public boolean focusFromIdleUp() {
        if (!prefs.isWatchNextEnabled()) return false;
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
        return false;
    }

    public void rebuild() {
        refreshAsync(false);
    }

    public void refreshAsync(final boolean skipIfUnchanged) {
        if (!prefs.isWatchNextEnabled()) {
            wnQuerySeq++;
            lastWatchNextSig = null;
            lastModeWasWatchNext = false;
            cachedWatchItems.clear();
            cachedRecentItems.clear();
            continueRow.removeAllViews();
            continueSection.setVisibility(View.GONE);
            if (showContinuePill != null) showContinuePill.setVisibility(View.GONE);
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
        final Context appCtx = ctx.getApplicationContext();
        bgExec.execute(new Runnable() {
            @Override
            public void run() {
                final List<WatchItem> fresh = WatchNextRepository.queryWatchNext(appCtx, prefs, excluded, MAX_ITEMS, MAX_PER_APP);
                final String sig = WatchNextLogic.buildSignature(fresh);
                uiHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (seq != wnQuerySeq || host.isActivityFinishing()) return;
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
                            watchWindowStart = LauncherRules.clampWindowStart(watchWindowStart, cachedWatchItems.size(), WINDOW_SIZE);
                            renderWatchNextWindow(focusedSlot);
                            return;
                        }

                        // Fallback: honest, sleek compact "Recientes" quick-access pills (NO fake progress bars!)
                        lastWatchNextSig = "";
                        lastModeWasWatchNext = false;
                        cachedWatchItems.clear();
                        cachedRecentItems.clear();
                        for (String pkg : prefs.getRecentApps()) {
                            AppEntry e = host.getAppByPkg(pkg);
                            if (e != null && !cachedRecentItems.contains(e) && cachedRecentItems.size() < MAX_ITEMS) {
                                cachedRecentItems.add(e);
                            }
                        }
                        if (cachedRecentItems.isEmpty()) {
                            continueRow.removeAllViews();
                            continueSection.setVisibility(View.GONE);
                            return;
                        }
                        recentWindowStart = LauncherRules.clampWindowStart(recentWindowStart, cachedRecentItems.size(), WINDOW_SIZE);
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
        int count = Math.min(WINDOW_SIZE, total - watchWindowStart);
        continueHideBtn.setVisibility(View.VISIBLE);

        int gap = UiFactory.dp(ctx, 16);
        View toFocus = null;
        for (int slot = 0; slot < count; slot++) {
            final WatchItem item = cachedWatchItems.get(watchWindowStart + slot);
            View card = createRealWatchNextCard(item, slot, count, total);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UiFactory.dp(ctx, 68), 1f);
            if (slot < count - 1) lp.rightMargin = gap;
            continueRow.addView(card, lp);
            if (slot == focusSlot) toFocus = card;
        }
        // Keep exact 3-slot balanced grid width even if < 3 items
        for (int slot = count; slot < WINDOW_SIZE; slot++) {
            View empty = new View(ctx);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, 1, 1f);
            if (slot < WINDOW_SIZE - 1) elp.rightMargin = gap;
            continueRow.addView(empty, elp);
        }
        if (toFocus != null) {
            final View tf = toFocus;
            tf.post(new Runnable() {
                @Override public void run() { tf.requestFocus(); }
            });
        }
    }

    private void renderRecentWindow(final int focusSlot) {
        continueRow.removeAllViews();
        continueHeader.setText("Recientes");
        continueSection.setVisibility(View.VISIBLE);

        int total = cachedRecentItems.size();
        int count = Math.min(WINDOW_SIZE, total - recentWindowStart);
        continueHideBtn.setVisibility(View.VISIBLE);

        int gap = UiFactory.dp(ctx, 16);
        View toFocus = null;
        for (int slot = 0; slot < count; slot++) {
            final AppEntry entry = cachedRecentItems.get(recentWindowStart + slot);
            View card = createRecentGlassPill(entry, slot, count, total);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UiFactory.dp(ctx, 62), 1f);
            if (slot < count - 1) lp.rightMargin = gap;
            continueRow.addView(card, lp);
            if (slot == focusSlot) toFocus = card;
        }
        for (int slot = count; slot < WINDOW_SIZE; slot++) {
            View empty = new View(ctx);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, 1, 1f);
            if (slot < WINDOW_SIZE - 1) elp.rightMargin = gap;
            continueRow.addView(empty, elp);
        }
        if (toFocus != null) {
            final View tf = toFocus;
            tf.post(new Runnable() {
                @Override public void run() { tf.requestFocus(); }
            });
        }
    }

    private View createRealWatchNextCard(final WatchItem item, final int slot, final int visibleCount, final int totalCount) {
        final AppEntry entry = host.getAppByPkg(item.packageName);
        final LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setFocusable(true);
        card.setFocusableInTouchMode(false);
        card.setPadding(UiFactory.dp(ctx, 8), UiFactory.dp(ctx, 6), UiFactory.dp(ctx, 13), UiFactory.dp(ctx, 6));
        final float r = UiFactory.dp(ctx, 16);
        final GradientDrawable normalBg = UiFactory.glassPill(0x52EAEBF5, 0x32D4D6EA, r, 0x70FFFFFF, UiFactory.dp(ctx, 1));
        final GradientDrawable focusBg = UiFactory.glassPill(0x90FFFFFF, 0x66EEF1FA, r, 0xFFFFFFFF, UiFactory.dp(ctx, 2));
        card.setBackground(normalBg);

        FrameLayout thumb = new FrameLayout(ctx);
        thumb.setLayoutParams(new LinearLayout.LayoutParams(UiFactory.dp(ctx, 98), UiFactory.dp(ctx, 54)));
        UiFactory.applyRoundedClip(thumb, UiFactory.dp(ctx, 10));
        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (entry != null && entry.banner != null) {
            iv.setImageDrawable(entry.banner);
        } else if (entry != null && entry.icon != null) {
            thumb.setBackground(UiFactory.cardBackdrop(entry.dominantColor));
            iv.setImageDrawable(entry.icon);
        }
        thumb.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (item.posterUri != null && !item.posterUri.isEmpty()) {
            WatchNextRepository.loadThumbnailInto(ctx, item.posterUri, iv);
        }
        card.addView(thumb);

        LinearLayout meta = new LinearLayout(ctx);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.leftMargin = UiFactory.dp(ctx, 12);

        final TextView badge = new TextView(ctx);
        badge.setText(entry != null ? entry.label.toUpperCase(Locale.ROOT) : item.packageName);
        badge.setTextColor(0xD8FFFFFF);
        badge.setTextSize(9.5f);
        badge.setSingleLine(true);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badge.setLetterSpacing(0.08f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        meta.addView(badge);

        final TextView title = new TextView(ctx);
        title.setText(item.title);
        title.setTextColor(0xF8FFFFFF);
        title.setTextSize(14.5f);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        meta.addView(title);

        final TextView sub = (item.subtitle != null && !item.subtitle.isEmpty()) ? new TextView(ctx) : null;
        if (sub != null) {
            sub.setText(item.subtitle);
            sub.setTextColor(0xDDFFFFFF);
            sub.setTextSize(11);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            meta.addView(sub);
        }

        if (item.progress >= 0f) {
            FrameLayout track = new FrameLayout(ctx);
            track.setBackground(UiFactory.roundRect(0x40000000, UiFactory.dp(ctx, 3), 0, 0));
            View bar = new View(ctx);
            bar.setBackground(UiFactory.roundRect(0xF0FFFFFF, UiFactory.dp(ctx, 3), 0, 0));
            track.addView(bar, new FrameLayout.LayoutParams(Math.round(UiFactory.dp(ctx, 120) * item.progress), UiFactory.dp(ctx, 3.5f)));
            LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiFactory.dp(ctx, 3.5f));
            trLp.topMargin = UiFactory.dp(ctx, 5);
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
                if (hasFocus) host.onHideDockFloatingLabel();
            }
        });
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.recordRecentApp(item.packageName);
                boolean ok = WatchNextRepository.launchItem(ctx, item);
                if (!ok) {
                    Toast.makeText(ctx, "No se pudo abrir " + (entry != null ? entry.label : item.title), Toast.LENGTH_SHORT).show();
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
                    host.onOpenAllApps();
                    return true;
                }
                return false;
            }
        });
        return card;
    }

    private void showWatchNextContextMenu(final WatchItem item, final AppEntry entry) {
        final Dialog d = ModalUi.createGlassDialog(ctx, 400);
        final String appName = entry != null ? entry.label : item.packageName;
        LinearLayout panel = ModalUi.createModalPanel(ctx, item.title, appName);

        panel.addView(ModalUi.createMenuRow(ctx, "Continuar viendo", null, new Runnable() {
            @Override
            public void run() {
                d.dismiss();
                prefs.recordRecentApp(item.packageName);
                if (!WatchNextRepository.launchItem(ctx, item)) {
                    Toast.makeText(ctx, "No se pudo abrir " + appName, Toast.LENGTH_SHORT).show();
                }
            }
        }));
        panel.addView(ModalUi.createMenuRow(ctx, "No mostrar " + appName + " aquí", null, new Runnable() {
            @Override
            public void run() {
                Set<String> ex = prefs.getWatchNextExcluded();
                ex.add(item.packageName);
                prefs.setWatchNextExcluded(ex);
                d.dismiss();
                rebuild();
            }
        }));
        panel.addView(ModalUi.createMenuRow(ctx, "Ocultar fila Seguir viendo", null, new Runnable() {
            @Override
            public void run() {
                prefs.setShowContinueRow(false);
                d.dismiss();
                rebuild();
            }
        }));
        d.setContentView(panel);
        d.show();
    }

    private View createRecentGlassPill(final AppEntry entry, final int slot, final int visibleCount, final int totalCount) {
        final LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setFocusable(true);
        card.setFocusableInTouchMode(false);
        card.setPadding(UiFactory.dp(ctx, 10), UiFactory.dp(ctx, 8), UiFactory.dp(ctx, 16), UiFactory.dp(ctx, 8));
        final float r = UiFactory.dp(ctx, 18);
        final GradientDrawable normalBg = UiFactory.glassPill(0x4AEAEBF5, 0x2AD4D6EA, r, 0x66FFFFFF, UiFactory.dp(ctx, 1));
        final GradientDrawable focusBg = UiFactory.glassPill(0x95FFFFFF, 0x6EEEF1FA, r, 0xFFFFFFFF, UiFactory.dp(ctx, 2));
        card.setBackground(normalBg);

        FrameLayout thumb = new FrameLayout(ctx);
        thumb.setLayoutParams(new LinearLayout.LayoutParams(UiFactory.dp(ctx, 44), UiFactory.dp(ctx, 44)));
        UiFactory.applyRoundedClip(thumb, UiFactory.dp(ctx, 12));
        if (entry.icon != null) {
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.icon);
            thumb.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (entry.banner != null) {
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.banner);
            thumb.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        card.addView(thumb);

        LinearLayout meta = new LinearLayout(ctx);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.leftMargin = UiFactory.dp(ctx, 12);

        final TextView title = new TextView(ctx);
        title.setText(entry.label);
        title.setTextColor(0xF8FFFFFF);
        title.setTextSize(15);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        meta.addView(title);

        final TextView sub = new TextView(ctx);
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
                if (hasFocus) host.onHideDockFloatingLabel();
            }
        });
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.onLaunchApp(entry); }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { host.onShowAppContextMenu(entry, false); return true; }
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
                    host.onOpenAllApps();
                    return true;
                }
                return false;
            }
        });
        return card;
    }
}
