package com.bmodev.xhtv.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.bmodev.xhtv.data.Prefs;
import com.bmodev.xhtv.domain.LauncherRules;
import com.bmodev.xhtv.model.AppEntry;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Full-screen "Todas las aplicaciones" overlay and per-app quick context menu.
 */
public final class AllAppsDrawer {

    public interface Host {
        void onDrawerShown(Dialog dialog);
        void onDrawerDismissed(Dialog dialog);
        void onLaunchApp(AppEntry entry);
        void onDockChanged();
        void onContinueRowChanged();
        void onStartDockReorder(String pkg);
    }

    private static final int MAX_BAR_APPS = 7;

    private AllAppsDrawer() {}

    public static Dialog show(final Context ctx, final Prefs prefs, final List<AppEntry> allApps,
                              final Dialog prevDrawer, final Host host) {
        if (prevDrawer != null && prevDrawer.isShowing()) prevDrawer.dismiss();

        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        final Dialog d = new Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        host.onDrawerShown(d);
        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface dialog) {
                host.onDrawerDismissed(d);
            }
        });

        FrameLayout overlay = new FrameLayout(ctx);
        overlay.setBackgroundColor(0x52060810);

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPadding(UiFactory.dp(ctx, 44), UiFactory.dp(ctx, 34), UiFactory.dp(ctx, 44), UiFactory.dp(ctx, 24));

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiFactory.dp(ctx, 14), 0, UiFactory.dp(ctx, 14), 0);
        TextView title = new TextView(ctx);
        title.setText("Todas las aplicaciones");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(26);
        title.setShadowLayer(12f, 0f, 2f, 0x99000000);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tip = new TextView(ctx);
        tip.setText("Mantén OK para fijar en la barra u ocultar");
        tip.setTextColor(0xDDFFFFFF);
        tip.setTextSize(13);
        tip.setShadowLayer(8f, 0f, 1f, 0x99000000);
        header.addView(tip);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = UiFactory.dp(ctx, 14);
        content.addView(header, hlp);

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        grid.setPadding(UiFactory.dp(ctx, 14), UiFactory.dp(ctx, 14), UiFactory.dp(ctx, 14), UiFactory.dp(ctx, 42));

        Set<String> hidden = prefs.getHiddenApps();
        final List<String> dockPkgs = prefs.getDockApps();
        List<AppEntry> visible = LauncherRules.filterAndOrderForDrawer(
                allApps,
                hidden,
                dockPkgs,
                new Function<AppEntry, String>() {
                    @Override public String apply(AppEntry e) { return e.packageName; }
                },
                new Function<AppEntry, String>() {
                    @Override public String apply(AppEntry e) { return e.label; }
                });

        int cols = 5;
        int gap = UiFactory.dp(ctx, 20);
        int cardW = (dm.widthPixels - UiFactory.dp(ctx, 88) - UiFactory.dp(ctx, 28) - gap * (cols - 1)) / cols;
        int cardH = Math.round(cardW * 9f / 16f);
        int rows = (visible.size() + cols - 1) / cols;

        View firstCard = null;
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = UiFactory.dp(ctx, 18);

            for (int c = 0; c < cols; c++) {
                int idx = r * cols + c;
                if (idx >= visible.size()) {
                    View empty = new View(ctx);
                    LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(cardW, 1);
                    if (c < cols - 1) elp.rightMargin = gap;
                    row.addView(empty, elp);
                    continue;
                }
                final AppEntry entry = visible.get(idx);
                View card = createDrawerCard(ctx, prefs, allApps, entry, cardW, cardH, dockPkgs.contains(entry.packageName), r == 0, d, host);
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
        content.setTranslationY(UiFactory.dp(ctx, 46));
        d.setContentView(overlay);
        d.show();
        content.animate().alpha(1f).translationY(0f).setDuration(220)
                .setInterpolator(new DecelerateInterpolator(1.8f)).start();
        if (firstCard != null) {
            final View fc = firstCard;
            fc.post(new Runnable() {
                @Override public void run() { fc.requestFocus(); }
            });
        }
        return d;
    }

    private static View createDrawerCard(final Context ctx, final Prefs prefs, final List<AppEntry> allApps,
                                         final AppEntry entry, int w, int h, boolean inDock,
                                         final boolean isFirstRow, final Dialog drawer, final Host host) {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setFocusable(true);
        wrap.setFocusableInTouchMode(false);
        wrap.setClipChildren(false);

        final int pad = UiFactory.dp(ctx, 4);
        final float outerR = UiFactory.dp(ctx, 18);
        final float innerR = UiFactory.dp(ctx, 14);
        final GradientDrawable nr = UiFactory.roundRect(0x00000000, outerR, 0x00000000, 0);
        final GradientDrawable fr = UiFactory.roundRect(0x22FFFFFF, outerR, 0xE6FFFFFF, UiFactory.dp(ctx, 1.5f));

        final FrameLayout outer = new FrameLayout(ctx);
        outer.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        outer.setPadding(pad, pad, pad, pad);
        outer.setBackground(nr);

        FrameLayout card = new FrameLayout(ctx);
        UiFactory.applyRoundedClip(card, innerR);

        if (entry.banner != null) {
            ImageView iv = new ImageView(ctx);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(entry.banner);
            card.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            card.setBackground(UiFactory.cardBackdrop(entry.dominantColor));
            if (entry.icon != null) {
                ImageView iv = new ImageView(ctx);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageDrawable(entry.icon);
                int is = Math.round(h * 0.56f);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(is, is);
                ilp.gravity = Gravity.CENTER;
                card.addView(iv, ilp);
            }
        }

        final View sheen = new View(ctx);
        sheen.setBackground(UiFactory.topGlassSheen(innerR));
        sheen.setAlpha(0f);
        card.addView(sheen, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(h * 0.45f)));

        if (inDock) {
            TextView pill = new TextView(ctx);
            pill.setText("FIJADA");
            pill.setTextColor(0xFFFFFFFF);
            pill.setTextSize(8.5f);
            pill.setLetterSpacing(0.06f);
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            pill.setPadding(UiFactory.dp(ctx, 7), UiFactory.dp(ctx, 2), UiFactory.dp(ctx, 7), UiFactory.dp(ctx, 2));
            pill.setBackground(UiFactory.roundRect(0x99080B12, UiFactory.dp(ctx, 8), 0x44FFFFFF, UiFactory.dp(ctx, 1)));
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.gravity = Gravity.TOP | Gravity.END;
            plp.topMargin = UiFactory.dp(ctx, 7);
            plp.rightMargin = UiFactory.dp(ctx, 7);
            card.addView(pill, plp);
        }
        outer.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wrap.addView(outer);

        final TextView lbl = new TextView(ctx);
        lbl.setText(entry.label);
        lbl.setTextColor(0xE6FFFFFF);
        lbl.setTextSize(13);
        lbl.setShadowLayer(8f, 0f, 1.5f, 0xCC000000);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = UiFactory.dp(ctx, 6);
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
            @Override public void onClick(View v) { drawer.dismiss(); host.onLaunchApp(entry); }
        });
        wrap.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showContextMenu(ctx, prefs, allApps, entry, false, drawer, host);
                return true;
            }
        });
        wrap.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    showContextMenu(ctx, prefs, allApps, entry, false, drawer, host);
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

    public static void showContextMenu(final Context ctx, final Prefs prefs, final List<AppEntry> allApps,
                                       final AppEntry entry, final boolean fromDock,
                                       final Dialog drawerDialog, final Host host) {
        final Dialog d = ModalUi.createGlassDialog(ctx, 390);
        final List<String> dock = prefs.getDockApps();
        final boolean inDock = dock.contains(entry.packageName);
        LinearLayout panel = ModalUi.createModalPanel(ctx, entry.label, inDock ? "Fijada en la barra" : "Opciones rápidas");

        panel.addView(ModalUi.createMenuRow(ctx, "Abrir aplicación", null, new Runnable() {
            @Override public void run() {
                d.dismiss();
                if (drawerDialog != null) drawerDialog.dismiss();
                host.onLaunchApp(entry);
            }
        }));
        panel.addView(ModalUi.createMenuRow(ctx, inDock ? "Quitar de la barra" : "Fijar en la barra", null, new Runnable() {
            @Override public void run() {
                List<String> list = prefs.getDockApps();
                if (inDock) list.remove(entry.packageName);
                else {
                    if (list.size() >= MAX_BAR_APPS) {
                        Toast.makeText(ctx, "La barra tiene un máximo de " + MAX_BAR_APPS + " apps", Toast.LENGTH_SHORT).show();
                    } else {
                        list.add(entry.packageName);
                    }
                }
                prefs.setDockApps(list);
                d.dismiss();
                host.onDockChanged();
                if (drawerDialog != null && drawerDialog.isShowing()) {
                    show(ctx, prefs, allApps, drawerDialog, host);
                }
            }
        }));
        if (fromDock && inDock) {
            panel.addView(ModalUi.createMenuRow(ctx, "Reordenar en la barra", "◀ ▶", new Runnable() {
                @Override public void run() {
                    d.dismiss();
                    host.onStartDockReorder(entry.packageName);
                }
            }));
        }
        panel.addView(ModalUi.createMenuRow(ctx, "Ocultar aplicación", null, new Runnable() {
            @Override public void run() {
                Set<String> hidden = prefs.getHiddenApps();
                hidden.add(entry.packageName);
                prefs.setHiddenApps(hidden);
                List<String> list = prefs.getDockApps();
                list.remove(entry.packageName);
                prefs.setDockApps(list);
                d.dismiss();
                host.onDockChanged();
                host.onContinueRowChanged();
                if (drawerDialog != null && drawerDialog.isShowing()) {
                    show(ctx, prefs, allApps, drawerDialog, host);
                }
            }
        }));
        panel.addView(ModalUi.createMenuRow(ctx, "Información de la app", null, new Runnable() {
            @Override public void run() {
                d.dismiss();
                try {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    i.setData(Uri.parse("package:" + entry.packageName));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                } catch (Throwable ignored) {}
            }
        }));
        d.setContentView(panel);
        d.show();
    }
}
