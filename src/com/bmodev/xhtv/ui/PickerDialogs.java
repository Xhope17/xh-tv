package com.bmodev.xhtv.ui;

import com.bmodev.xhtv.data.Prefs;
import com.bmodev.xhtv.data.PrivateDnsRepository;
import com.bmodev.xhtv.data.WallpaperRepository;
import com.bmodev.xhtv.domain.PrivateDnsMode;
import com.bmodev.xhtv.dream.ArtGalleryView;
import com.bmodev.xhtv.model.AppEntry;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Full-screen glass picker modals for artworks, excluded/hidden apps, and local wallpaper files.
 */
public final class PickerDialogs {

    public interface AppPkgAction {
        void apply(String pkg);
    }

    public interface Host {
        void onWallpaperChanged();
        void onContinueRowChanged();
        void onRequestStoragePermission();
        void onLaunchImagePicker();
    }

    private PickerDialogs() {}

    public static void showArtworkPicker(final Context ctx, final Prefs prefs) {
        final Dialog d = new Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout backdrop = new FrameLayout(ctx);
        backdrop.setBackgroundColor(0xA605070E);
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { d.dismiss(); }
        });

        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(UiFactory.glassPill(0xF0121622, 0xF20C0F18, UiFactory.dp(ctx, 24), 0x48FFFFFF, UiFactory.dp(ctx, 1)));
        UiFactory.applyRoundedClip(panel, UiFactory.dp(ctx, 24));
        panel.setPadding(UiFactory.dp(ctx, 28), UiFactory.dp(ctx, 24), UiFactory.dp(ctx, 28), UiFactory.dp(ctx, 22));
        panel.setClickable(true);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(UiFactory.dp(ctx, 780), UiFactory.dp(ctx, 450));
        plp.gravity = Gravity.CENTER;
        backdrop.addView(panel, plp);

        TextView title = new TextView(ctx);
        title.setText("Obras y favoritas");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(21);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        panel.addView(title);

        TextView sub = new TextView(ctx);
        sub.setText("OK: marcar/quitar favorita  ·  Mantén OK: fijar como obra única");
        sub.setTextColor(0x99FFFFFF);
        sub.setTextSize(12.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = UiFactory.dp(ctx, 2);
        slp.bottomMargin = UiFactory.dp(ctx, 14);
        panel.addView(sub, slp);

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        panel.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final List<ArtGalleryView.Artwork> catalog = ArtGalleryView.buildCatalog(ctx);
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = new Runnable() {
            @Override
            public void run() {
                int focusIdx = -1;
                View focused = list.getFocusedChild();
                if (focused != null) focusIdx = list.indexOfChild(focused);
                list.removeAllViews();

                Set<String> favs = prefs.getArtFavorites();
                String fixedSrc = prefs.getArtFixedSource();
                int mode = prefs.getArtMode();

                for (final ArtGalleryView.Artwork art : catalog) {
                    final boolean isFav = favs.contains(art.source);
                    final boolean isFixed = (mode == Prefs.ART_MODE_SINGLE) && art.source.equals(fixedSrc);

                    final LinearLayout row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setFocusable(true);
                    row.setFocusableInTouchMode(false);
                    row.setBackground(UiFactory.menuRowBg(ctx));
                    row.setPadding(UiFactory.dp(ctx, 10), UiFactory.dp(ctx, 9), UiFactory.dp(ctx, 16), UiFactory.dp(ctx, 9));

                    FrameLayout thumb = new FrameLayout(ctx);
                    thumb.setLayoutParams(new LinearLayout.LayoutParams(UiFactory.dp(ctx, 96), UiFactory.dp(ctx, 54)));
                    UiFactory.applyRoundedClip(thumb, UiFactory.dp(ctx, 9));
                    ImageView iv = new ImageView(ctx);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    Drawable td = ArtGalleryView.buildArtThumb(ctx, art);
                    if (td != null) iv.setImageDrawable(td);
                    thumb.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    row.addView(thumb);

                    LinearLayout meta = new LinearLayout(ctx);
                    meta.setOrientation(LinearLayout.VERTICAL);
                    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    mlp.leftMargin = UiFactory.dp(ctx, 14);
                    final TextView tvTitle = new TextView(ctx);
                    tvTitle.setText(art.title);
                    tvTitle.setTextColor(0xF5FFFFFF);
                    tvTitle.setTextSize(15);
                    tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    meta.addView(tvTitle);
                    final TextView tvSub = new TextView(ctx);
                    tvSub.setText(art.subtitle);
                    tvSub.setTextColor(0xA6FFFFFF);
                    tvSub.setTextSize(12);
                    meta.addView(tvSub);
                    row.addView(meta, mlp);

                    final TextView badge = new TextView(ctx);
                    badge.setTextSize(10.5f);
                    badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    badge.setPadding(UiFactory.dp(ctx, 10), UiFactory.dp(ctx, 4), UiFactory.dp(ctx, 10), UiFactory.dp(ctx, 4));
                    if (isFixed) {
                        badge.setText("FIJA");
                        badge.setTextColor(0xFF10131C);
                        badge.setBackground(UiFactory.roundRect(0xFFFFD666, UiFactory.dp(ctx, 10), 0, 0));
                    } else if (isFav) {
                        badge.setText("FAVORITA");
                        badge.setTextColor(0xFF10131C);
                        badge.setBackground(UiFactory.roundRect(0xF0FFFFFF, UiFactory.dp(ctx, 10), 0, 0));
                    } else {
                        badge.setText("AÑADIR");
                        badge.setTextColor(0xB8FFFFFF);
                        badge.setBackground(UiFactory.roundRect(0x22FFFFFF, UiFactory.dp(ctx, 10), 0, 0));
                    }
                    row.addView(badge);

                    row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                        @Override
                        public void onFocusChange(View v, boolean hasFocus) {
                            tvTitle.setTextColor(hasFocus ? 0xFF10131C : 0xF5FFFFFF);
                            tvSub.setTextColor(hasFocus ? 0xB810131C : 0xA6FFFFFF);
                            if (!isFixed && !isFav) {
                                badge.setTextColor(hasFocus ? 0xFF10131C : 0xB8FFFFFF);
                                badge.setBackground(UiFactory.roundRect(hasFocus ? 0x1A000000 : 0x22FFFFFF, UiFactory.dp(ctx, 10), 0, 0));
                            }
                        }
                    });
                    row.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Set<String> f = prefs.getArtFavorites();
                            if (f.contains(art.source)) f.remove(art.source);
                            else f.add(art.source);
                            prefs.setArtFavorites(f);
                            refresh[0].run();
                        }
                    });
                    row.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View v) {
                            prefs.setArtFixedSource(art.source);
                            prefs.setArtMode(Prefs.ART_MODE_SINGLE);
                            Toast.makeText(ctx, "Obra fija: " + art.title, Toast.LENGTH_SHORT).show();
                            refresh[0].run();
                            return true;
                        }
                    });

                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = UiFactory.dp(ctx, 9);
                    list.addView(row, rlp);
                }

                if (focusIdx >= 0 && focusIdx < list.getChildCount()) {
                    list.getChildAt(focusIdx).requestFocus();
                }
            }
        };

        refresh[0].run();
        d.setContentView(backdrop);
        d.show();
        if (list.getChildCount() > 0) list.getChildAt(0).requestFocus();
    }

    public static void showWatchNextExcluded(final Context ctx, final Prefs prefs,
                                      final List<AppEntry> allApps, final Map<String, AppEntry> appByPkg,
                                      final Host host) {
        showAppIconList(
                ctx, appByPkg,
                "Excluidas de Seguir viendo",
                "Pulsa OK en una app para volver a mostrarla o añade una abajo",
                "No tienes ninguna app excluida.",
                "INCLUIR",
                prefs.getWatchNextExcluded(),
                new AppPkgAction() {
                    @Override
                    public void apply(String pkg) {
                        Set<String> updated = prefs.getWatchNextExcluded();
                        updated.remove(pkg);
                        prefs.setWatchNextExcluded(updated);
                        host.onContinueRowChanged();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() { showWatchNextExcluded(ctx, prefs, allApps, appByPkg, host); }
                },
                "+  Excluir otra app",
                new Runnable() {
                    @Override
                    public void run() { showAddExcludedApp(ctx, prefs, allApps, appByPkg, host); }
                });
    }

    public static void showAddExcludedApp(final Context ctx, final Prefs prefs,
                                   final List<AppEntry> allApps, final Map<String, AppEntry> appByPkg,
                                   final Host host) {
        Set<String> excluded = prefs.getWatchNextExcluded();
        Set<String> candidates = new HashSet<>();
        for (AppEntry e : allApps) {
            if (!excluded.contains(e.packageName)) {
                candidates.add(e.packageName);
            }
        }
        showAppIconList(
                ctx, appByPkg,
                "Excluir app de Seguir viendo",
                "Pulsa OK en cualquier app para no mostrarla en Seguir viendo",
                "Todas las apps ya están excluidas.",
                "EXCLUIR",
                candidates,
                new AppPkgAction() {
                    @Override
                    public void apply(String pkg) {
                        Set<String> updated = prefs.getWatchNextExcluded();
                        updated.add(pkg);
                        prefs.setWatchNextExcluded(updated);
                        host.onContinueRowChanged();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() { showWatchNextExcluded(ctx, prefs, allApps, appByPkg, host); }
                },
                null, null);
    }

    public static void showHiddenApps(final Context ctx, final Prefs prefs, final Map<String, AppEntry> appByPkg) {
        showAppIconList(
                ctx, appByPkg,
                "Apps ocultas",
                "Pulsa OK en una app para restaurarla en el inicio",
                "No tienes ninguna app oculta.",
                "MOSTRAR",
                prefs.getHiddenApps(),
                new AppPkgAction() {
                    @Override
                    public void apply(String pkg) {
                        Set<String> h = prefs.getHiddenApps();
                        h.remove(pkg);
                        prefs.setHiddenApps(h);
                    }
                },
                new Runnable() {
                    @Override
                    public void run() { showHiddenApps(ctx, prefs, appByPkg); }
                },
                null, null);
    }

    public static void showWallpaperPicker(final Activity act, final Prefs prefs, final Host host) {
        if (act.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            host.onRequestStoragePermission();
        }
        final Dialog d = ModalUi.createGlassDialog(act, 500);
        LinearLayout panel = ModalUi.createModalPanel(act, "Elegir imagen de fondo", "Copia imágenes a /sdcard/Pictures/Launcher");
        ScrollView sv = new ScrollView(act);
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);

        list.addView(ModalUi.createMenuRow(act, "Volver a Lago Alpino (predeterminado)", null, new Runnable() {
            @Override
            public void run() {
                prefs.setBgPreset(Prefs.BG_HERO_ALPINE);
                host.onWallpaperChanged();
                d.dismiss();
            }
        }));
        list.addView(ModalUi.createMenuRow(act, "Abrir explorador de archivos", "Elegir foto", new Runnable() {
            @Override
            public void run() {
                d.dismiss();
                host.onLaunchImagePicker();
            }
        }));

        List<File> files = WallpaperRepository.findLocalImages(act);
        if (!files.isEmpty()) {
            ModalUi.addSectionHeader(act, list, "Imágenes en la TV");
            for (final File f : files) {
                list.addView(ModalUi.createMenuRow(act, f.getName(),
                        f.getParentFile() != null ? f.getParentFile().getName() : "",
                        new Runnable() {
                            @Override
                            public void run() {
                                prefs.setCustomWallpaper(f.getAbsolutePath());
                                host.onWallpaperChanged();
                                d.dismiss();
                            }
                        }));
            }
        }
        sv.addView(list);
        panel.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiFactory.dp(act, 360)));
        d.setContentView(panel);
        d.show();
    }

    private static void showAppIconList(final Context ctx, Map<String, AppEntry> appByPkg,
                                        String titleText, String subtitleText, String emptyText,
                                        String badgeLabel, final Set<String> pkgs,
                                        final AppPkgAction onAction, final Runnable onReopen,
                                        String footerLabel, final Runnable onFooterClick) {
        final Dialog d = new Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout backdrop = new FrameLayout(ctx);
        backdrop.setBackgroundColor(0xA605070E);
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { d.dismiss(); }
        });

        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(UiFactory.glassPill(0xF0121622, 0xF20C0F18, UiFactory.dp(ctx, 24), 0x48FFFFFF, UiFactory.dp(ctx, 1)));
        UiFactory.applyRoundedClip(panel, UiFactory.dp(ctx, 24));
        panel.setPadding(UiFactory.dp(ctx, 28), UiFactory.dp(ctx, 24), UiFactory.dp(ctx, 28), UiFactory.dp(ctx, 22));
        panel.setClickable(true);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(UiFactory.dp(ctx, 620), UiFactory.dp(ctx, 410));
        plp.gravity = Gravity.CENTER;
        backdrop.addView(panel, plp);

        TextView title = new TextView(ctx);
        title.setText(titleText);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(21);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        panel.addView(title);

        TextView sub = new TextView(ctx);
        sub.setText(subtitleText);
        sub.setTextColor(0x99FFFFFF);
        sub.setTextSize(12.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = UiFactory.dp(ctx, 2);
        slp.bottomMargin = UiFactory.dp(ctx, 16);
        panel.addView(sub, slp);

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(UiFactory.dp(ctx, 2), UiFactory.dp(ctx, 2), UiFactory.dp(ctx, 2), UiFactory.dp(ctx, 4));

        if (pkgs.isEmpty()) {
            LinearLayout emptyBox = new LinearLayout(ctx);
            emptyBox.setOrientation(LinearLayout.VERTICAL);
            emptyBox.setGravity(Gravity.CENTER);
            emptyBox.setPadding(UiFactory.dp(ctx, 20), UiFactory.dp(ctx, 56), UiFactory.dp(ctx, 20), UiFactory.dp(ctx, 56));
            TextView tv = new TextView(ctx);
            tv.setText(emptyText);
            tv.setTextColor(0xB8FFFFFF);
            tv.setTextSize(15);
            tv.setGravity(Gravity.CENTER);
            emptyBox.addView(tv);
            list.addView(emptyBox);
        } else {
            PackageManager pm = ctx.getPackageManager();
            List<String> sorted = new ArrayList<>(pkgs);
            Collections.sort(sorted);
            for (final String pkg : sorted) {
                AppEntry e = appByPkg.get(pkg);
                String name = e != null ? e.label : pkg;
                Drawable icon = e != null ? e.icon : null;
                if (icon == null) {
                    try {
                        android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                        CharSequence lbl = pm.getApplicationLabel(ai);
                        if (lbl != null && lbl.length() > 0) name = lbl.toString().trim();
                        icon = pm.getApplicationIcon(ai);
                    } catch (Throwable ignored) {}
                }
                int domColor = e != null ? e.dominantColor : UiFactory.extractDominantColor(icon);

                final LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setFocusable(true);
                row.setFocusableInTouchMode(false);
                row.setBackground(UiFactory.menuRowBg(ctx));
                row.setPadding(UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 10), UiFactory.dp(ctx, 16), UiFactory.dp(ctx, 10));

                FrameLayout iconBox = new FrameLayout(ctx);
                iconBox.setLayoutParams(new LinearLayout.LayoutParams(UiFactory.dp(ctx, 42), UiFactory.dp(ctx, 42)));
                UiFactory.applyRoundedClip(iconBox, UiFactory.dp(ctx, 11));
                iconBox.setBackground(UiFactory.cardBackdrop(domColor));
                if (icon != null) {
                    ImageView iv = new ImageView(ctx);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    iv.setImageDrawable(icon);
                    iconBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                }
                row.addView(iconBox);

                LinearLayout meta = new LinearLayout(ctx);
                meta.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                mlp.leftMargin = UiFactory.dp(ctx, 14);
                mlp.rightMargin = UiFactory.dp(ctx, 12);

                final TextView tvName = new TextView(ctx);
                tvName.setText(name);
                tvName.setTextColor(0xF5FFFFFF);
                tvName.setTextSize(15);
                tvName.setSingleLine(true);
                tvName.setEllipsize(TextUtils.TruncateAt.END);
                tvName.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                meta.addView(tvName);

                final TextView tvPkg = new TextView(ctx);
                tvPkg.setText(pkg);
                tvPkg.setTextColor(0x80FFFFFF);
                tvPkg.setTextSize(11);
                tvPkg.setSingleLine(true);
                tvPkg.setEllipsize(TextUtils.TruncateAt.END);
                meta.addView(tvPkg);
                row.addView(meta, mlp);

                final TextView pill = new TextView(ctx);
                pill.setText(badgeLabel);
                pill.setTextSize(10.5f);
                pill.setLetterSpacing(0.05f);
                pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                pill.setPadding(UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 5), UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 5));
                pill.setTextColor(0xE6FFFFFF);
                pill.setBackground(UiFactory.roundRect(0x28FFFFFF, UiFactory.dp(ctx, 11), 0x38FFFFFF, UiFactory.dp(ctx, 1)));
                row.addView(pill);

                row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override
                    public void onFocusChange(View v, boolean hasFocus) {
                        tvName.setTextColor(hasFocus ? 0xFF10131C : 0xF5FFFFFF);
                        tvPkg.setTextColor(hasFocus ? 0x9910131C : 0x80FFFFFF);
                        pill.setTextColor(hasFocus ? 0xFFFFFFFF : 0xE6FFFFFF);
                        pill.setBackground(UiFactory.roundRect(hasFocus ? 0xFF141822 : 0x28FFFFFF, UiFactory.dp(ctx, 11), 0x38FFFFFF, hasFocus ? 0 : UiFactory.dp(ctx, 1)));
                    }
                });
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        onAction.apply(pkg);
                        d.dismiss();
                        onReopen.run();
                    }
                });

                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = UiFactory.dp(ctx, 9);
                list.addView(row, rlp);
            }
        }

        sv.addView(list);
        panel.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View footerBtn = null;
        if (footerLabel != null && onFooterClick != null) {
            final LinearLayout fRow = new LinearLayout(ctx);
            fRow.setOrientation(LinearLayout.HORIZONTAL);
            fRow.setGravity(Gravity.CENTER);
            fRow.setFocusable(true);
            fRow.setFocusableInTouchMode(false);
            fRow.setBackground(UiFactory.menuRowBg(ctx));
            fRow.setPadding(UiFactory.dp(ctx, 16), UiFactory.dp(ctx, 11), UiFactory.dp(ctx, 16), UiFactory.dp(ctx, 11));
            final TextView fTxt = new TextView(ctx);
            fTxt.setText(footerLabel);
            fTxt.setTextColor(0xF2FFFFFF);
            fTxt.setTextSize(14);
            fTxt.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            fRow.addView(fTxt);
            fRow.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    fTxt.setTextColor(hasFocus ? 0xFF10131C : 0xF2FFFFFF);
                }
            });
            fRow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    d.dismiss();
                    onFooterClick.run();
                }
            });
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.topMargin = UiFactory.dp(ctx, 12);
            panel.addView(fRow, flp);
            footerBtn = fRow;
        }

        d.setContentView(backdrop);
        d.show();
        if (list.getChildCount() > 0 && list.getChildAt(0).isFocusable()) {
            list.getChildAt(0).requestFocus();
        } else if (footerBtn != null) {
            footerBtn.requestFocus();
        }
    }

    public static void showCustomDnsDialog(final Context ctx, final Prefs prefs,
                                           final String currentHost, final Runnable onSaved) {
        final Dialog d = ModalUi.createGlassDialog(ctx, 480);
        if (d.getWindow() != null) {
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        LinearLayout panel = ModalUi.createModalPanel(ctx, "DNS personalizado",
                "Escribe un hostname DNS-over-TLS válido (sin https://)");

        final EditText input = new EditText(ctx);
        String initial = (currentHost != null && !currentHost.isEmpty()) ? currentHost : prefs.getCustomDnsHost();
        input.setText(initial);
        input.setSelection(input.getText().length());
        input.setHint("ej: abc123.dns.nextdns.io");
        input.setHintTextColor(0x66FFFFFF);
        input.setTextColor(0xFFFFFFFF);
        input.setTextSize(15f);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setBackground(UiFactory.roundRect(0x28FFFFFF, UiFactory.dp(ctx, 12), 0x60FFFFFF, UiFactory.dp(ctx, 1)));
        input.setPadding(UiFactory.dp(ctx, 14), UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 14), UiFactory.dp(ctx, 12));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = UiFactory.dp(ctx, 6);
        ilp.bottomMargin = UiFactory.dp(ctx, 14);
        panel.addView(input, ilp);

        panel.addView(ModalUi.createMenuRow(ctx, "Guardar y aplicar", null, new Runnable() {
            @Override
            public void run() {
                String host = PrivateDnsMode.normalizeHostname(input.getText().toString());
                if (!PrivateDnsMode.isValidHostname(host)) {
                    Toast.makeText(ctx, "Hostname inválido. Ejemplo: dns.quad9.net", Toast.LENGTH_LONG).show();
                    input.requestFocus();
                    return;
                }
                prefs.setCustomDnsHost(host);
                if (!PrivateDnsRepository.apply(ctx, PrivateDnsMode.custom(host))) {
                    Toast.makeText(ctx, "No se pudo aplicar el DNS (revisa permiso ADB)", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(ctx, "DNS aplicado: " + host, Toast.LENGTH_SHORT).show();
                }
                d.dismiss();
                if (onSaved != null) onSaved.run();
            }
        }));
        panel.addView(ModalUi.createMenuRow(ctx, "Cancelar", null, new Runnable() {
            @Override
            public void run() { d.dismiss(); }
        }));

        d.setContentView(panel);
        d.show();
        input.requestFocus();
    }
}
