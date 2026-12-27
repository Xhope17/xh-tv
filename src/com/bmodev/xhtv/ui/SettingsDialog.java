package com.bmodev.xhtv.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.bmodev.xhtv.data.Prefs;
import com.bmodev.xhtv.data.PrivateDnsRepository;
import com.bmodev.xhtv.data.WallpaperRepository;
import com.bmodev.xhtv.domain.PrivateDnsMode;
import com.bmodev.xhtv.dream.ArtPreviewActivity;

/**
 * Two-pane Apple TV inspired Settings dialog (Apariencia, Reloj y clima, Inicio y apps, Galería de arte, Televisor).
 */
public final class SettingsDialog {

    public interface Host {
        void onOpenWallpaperExplorer(int initialIndex);
        void onOpenWallpaperPicker();
        void onWallpaperChanged();
        void onClockConfigChanged();
        void onRefreshWeather();
        void onContinueRowChanged();
        void onOpenExcludedApps();
        void onOpenHiddenApps();
        void onReloadApps();
        void onDockChanged();
        void onBarStyleChanged();
        void onOpenArtworkPicker();
    }

    private SettingsDialog() {}

    public static Dialog show(final Context ctx, final Prefs prefs, final Host host) {
        final boolean[] editing = {false};
        final SettingsRows.EditState editState = new SettingsRows.EditState() {
            @Override public boolean isEditing() { return editing[0]; }
            @Override public void setEditing(boolean v) { editing[0] = v; }
        };
        final Dialog d = new Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_BACK && editing[0]) {
                                View f = getCurrentFocus();
                    if (f != null && f.getTag() instanceof Runnable) {
                        ((Runnable) f.getTag()).run();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        if (d.getWindow() != null) {
            d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        final FrameLayout backdrop = new FrameLayout(ctx);
        backdrop.setBackgroundColor(0x8805070E);
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { d.dismiss(); }
        });

        final LinearLayout shell = new LinearLayout(ctx);
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setBackground(UiFactory.glassPill(0xF0121622, 0xF20C0F18, UiFactory.dp(ctx, 26), 0x48FFFFFF, UiFactory.dp(ctx, 1)));
        UiFactory.applyRoundedClip(shell, UiFactory.dp(ctx, 26));
        shell.setElevation(UiFactory.dp(ctx, 24));
        shell.setClickable(true);
        final FrameLayout.LayoutParams shLp = new FrameLayout.LayoutParams(UiFactory.dp(ctx, 820), UiFactory.dp(ctx, 448));
        shLp.gravity = Gravity.CENTER;
        backdrop.addView(shell, shLp);

        // LEFT SIDEBAR
        LinearLayout sidebar = new LinearLayout(ctx);
        sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setBackground(UiFactory.roundRect(0x16FFFFFF, 0, 0, 0));
        sidebar.setPadding(UiFactory.dp(ctx, 18), UiFactory.dp(ctx, 24), UiFactory.dp(ctx, 18), UiFactory.dp(ctx, 22));
        shell.addView(sidebar, new LinearLayout.LayoutParams(UiFactory.dp(ctx, 215), ViewGroup.LayoutParams.MATCH_PARENT));

        TextView brand = new TextView(ctx);
        brand.setText("xh-tv");
        brand.setTextColor(0xFFFFFFFF);
        brand.setTextSize(22);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        sidebar.addView(brand);

        TextView brandSub = new TextView(ctx);
        brandSub.setText("Ajustes");
        brandSub.setTextColor(0x88FFFFFF);
        brandSub.setTextSize(12.5f);
        LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bsLp.bottomMargin = UiFactory.dp(ctx, 20);
        sidebar.addView(brandSub, bsLp);

        // Subtle vertical divider
        View vDiv = new View(ctx);
        vDiv.setBackgroundColor(0x22FFFFFF);
        shell.addView(vDiv, new LinearLayout.LayoutParams(UiFactory.dp(ctx, 1), ViewGroup.LayoutParams.MATCH_PARENT));

        // RIGHT DETAIL PANE
        final LinearLayout detailPane = new LinearLayout(ctx);
        detailPane.setOrientation(LinearLayout.VERTICAL);
        detailPane.setPadding(UiFactory.dp(ctx, 28), UiFactory.dp(ctx, 24), UiFactory.dp(ctx, 28), UiFactory.dp(ctx, 22));
        shell.addView(detailPane, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final TextView paneTitle = new TextView(ctx);
        paneTitle.setTextColor(0xFFFFFFFF);
        paneTitle.setTextSize(20);
        paneTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        detailPane.addView(paneTitle);

        final TextView paneSub = new TextView(ctx);
        paneSub.setTextColor(0x99FFFFFF);
        paneSub.setTextSize(12.5f);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.topMargin = UiFactory.dp(ctx, 2);
        psLp.bottomMargin = UiFactory.dp(ctx, 16);
        detailPane.addView(paneSub, psLp);

        final ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout detailList = new LinearLayout(ctx);
        detailList.setOrientation(LinearLayout.VERTICAL);
        detailList.setClipChildren(false);
        detailList.setClipToPadding(false);
        detailList.setPadding(UiFactory.dp(ctx, 4), UiFactory.dp(ctx, 2), UiFactory.dp(ctx, 4), UiFactory.dp(ctx, 8));
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        sv.addView(detailList);
        detailPane.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final int[] activeCat = {0};
        final boolean[] dnsCustomPending = {false};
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
                UiFactory.makeSwatchIcon(ctx, 0xCCFFFFFF, UiFactory.dp(ctx, 18)),
                UiFactory.makeClockIcon(ctx, 0xCCFFFFFF, UiFactory.dp(ctx, 18)),
                UiFactory.makeGridIcon(ctx, 0xCCFFFFFF, UiFactory.dp(ctx, 18)),
                UiFactory.makeFrameIcon(ctx, 0xCCFFFFFF, UiFactory.dp(ctx, 18)),
                UiFactory.makeTvIcon(ctx, 0xCCFFFFFF, UiFactory.dp(ctx, 18))
        };
        final Drawable[] iconsF = {
                UiFactory.makeSwatchIcon(ctx, 0xFF10131C, UiFactory.dp(ctx, 18)),
                UiFactory.makeClockIcon(ctx, 0xFF10131C, UiFactory.dp(ctx, 18)),
                UiFactory.makeGridIcon(ctx, 0xFF10131C, UiFactory.dp(ctx, 18)),
                UiFactory.makeFrameIcon(ctx, 0xFF10131C, UiFactory.dp(ctx, 18)),
                UiFactory.makeTvIcon(ctx, 0xFF10131C, UiFactory.dp(ctx, 18))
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
                    TextView swLbl = new TextView(ctx);
                    swLbl.setText("FONDOS INTEGRADOS");
                    swLbl.setTextColor(0x88FFFFFF);
                    swLbl.setTextSize(10.5f);
                    swLbl.setLetterSpacing(0.10f);
                    swLbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    slp.bottomMargin = UiFactory.dp(ctx, 8);
                    detailList.addView(swLbl, slp);

                    int totalPresets = WallpaperRepository.PRESET_NAMES.length;
                    int swCols = 6;
                    int maxSlots = 12;
                    boolean hasOverflow = totalPresets > maxSlots;
                    int visibleSlots = hasOverflow ? (maxSlots - 1) : totalPresets;
                    int displayCount = hasOverflow ? maxSlots : totalPresets;
                    int swGap = UiFactory.dp(ctx, 7);
                    int swRows = (displayCount + swCols - 1) / swCols;
                    LinearLayout swatchGrid = new LinearLayout(ctx);
                    swatchGrid.setOrientation(LinearLayout.VERTICAL);
                    swatchGrid.setClipChildren(false);
                    swatchGrid.setClipToPadding(false);
                    swatchGrid.setPadding(UiFactory.dp(ctx, 6), UiFactory.dp(ctx, 6), UiFactory.dp(ctx, 6), UiFactory.dp(ctx, 6));
                    for (int r = 0; r < swRows; r++) {
                        LinearLayout swatchRow = new LinearLayout(ctx);
                        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
                        swatchRow.setClipChildren(false);
                        swatchRow.setClipToPadding(false);
                        for (int c = 0; c < swCols; c++) {
                            int idxVal = r * swCols + c;
                            if (idxVal >= displayCount) {
                                View empty = new View(ctx);
                                LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, 1, 1f);
                                if (c < swCols - 1) elp.rightMargin = swGap;
                                swatchRow.addView(empty, elp);
                                continue;
                            }
                            View sw;
                            if (hasOverflow && idxVal == maxSlots - 1) {
                                int extraCount = totalPresets - visibleSlots;
                                sw = SettingsRows.createMoreWallpapersTile(ctx, extraCount, new Runnable() {
                                    @Override
                                    public void run() {
                                        d.dismiss();
                                        host.onOpenWallpaperExplorer(visibleSlots);
                                    }
                                });
                            } else {
                                final int idx = idxVal;
                                final boolean selected = !prefs.isUseCustomWallpaper() && WallpaperRepository.normalizePreset(prefs.getBgPreset()) == idx;
                                sw = SettingsRows.createWallpaperSwatch(ctx, idx, selected, new Runnable() {
                                    @Override
                                    public void run() {
                                        d.dismiss();
                                        host.onOpenWallpaperExplorer(idx);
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
                            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(0, UiFactory.dp(ctx, 44), 1f);
                            if (c < swCols - 1) swLp.rightMargin = swGap;
                            swatchRow.addView(sw, swLp);
                        }
                        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        if (r < swRows - 1) srLp.bottomMargin = UiFactory.dp(ctx, 7);
                        swatchGrid.addView(swatchRow, srLp);
                    }
                    LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rowLp.bottomMargin = UiFactory.dp(ctx, 14);
                    detailList.addView(swatchGrid, rowLp);

                    detailList.addView(SettingsRows.createActionRow(ctx, "Explorar fondos (pantalla completa)", "Vista previa", new Runnable() {
                        @Override
                        public void run() {
                            d.dismiss();
                            host.onOpenWallpaperExplorer(WallpaperRepository.normalizePreset(prefs.getBgPreset()));
                        }
                    }));
                    detailList.addView(SettingsRows.createActionRow(ctx, "Imagen propia (PC / TV)", "Elegir", new Runnable() {
                        @Override
                        public void run() { d.dismiss(); host.onOpenWallpaperPicker(); }
                    }));
                    final int[] dimSteps = {0, 15, 30, 45, 60};
                    detailList.addView(SettingsRows.createChipRow(ctx, "Oscurecer foto propia", prefs.getDimLevel() + "%", editState, new Runnable() {
                        @Override
                        public void run() {
                            int prev = dimSteps[dimSteps.length - 1];
                            for (int i = 0; i < dimSteps.length; i++) {
                                if (dimSteps[i] == prefs.getDimLevel()) { prev = dimSteps[(i - 1 + dimSteps.length) % dimSteps.length]; break; }
                            }
                            prefs.setDimLevel(prev);
                            host.onWallpaperChanged();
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
                            host.onWallpaperChanged();
                            renderCategory[0].run();
                        }
                    }));
                } else if (cat == 1) { // Reloj y clima
                    final String[] posNames = {"Según el fondo", "Centro grande", "Arriba derecha", "Arriba izquierda", "Oculto"};
                    detailList.addView(SettingsRows.createChipRow(ctx, "Posición del reloj", posNames[Math.min(4, prefs.getClockPosition())], editState,
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setClockPosition((prefs.getClockPosition() + 4) % 5);
                                    host.onClockConfigChanged();
                                    renderCategory[0].run();
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setClockPosition((prefs.getClockPosition() + 1) % 5);
                                    host.onClockConfigChanged();
                                    renderCategory[0].run();
                                }
                            }));
                    final String[] styleNames = {"Cristal translúcido", "Blanco sólido", "Minimal fino"};
                    detailList.addView(SettingsRows.createChipRow(ctx, "Estilo visual", styleNames[prefs.getClockStyle()],
                            editState, new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setClockStyle((prefs.getClockStyle() + 2) % 3);
                                    host.onClockConfigChanged();
                                    renderCategory[0].run();
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setClockStyle((prefs.getClockStyle() + 1) % 3);
                                    host.onClockConfigChanged();
                                    renderCategory[0].run();
                                }
                            }));
                    Runnable flip24 = new Runnable() {
                        @Override
                        public void run() {
                            prefs.setClock24h(!prefs.isClock24h());
                            host.onClockConfigChanged();
                            renderCategory[0].run();
                        }
                    };
                    detailList.addView(SettingsRows.createChipRow(ctx, "Formato de hora", prefs.isClock24h() ? "24 horas" : "12 horas", editState, flip24, flip24));
                    Runnable flipDot = new Runnable() {
                        @Override
                        public void run() {
                            prefs.setUseMiddleDot(!prefs.isUseMiddleDot());
                            host.onClockConfigChanged();
                            renderCategory[0].run();
                        }
                    };
                    detailList.addView(SettingsRows.createChipRow(ctx, "Separador", prefs.isUseMiddleDot() ? "Punto (23·13)" : "Dos puntos (23:13)", editState, flipDot, flipDot));
                    detailList.addView(SettingsRows.createToggleRow(ctx, "Mostrar fecha", prefs.isShowDate(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowDate(!prefs.isShowDate());
                            host.onClockConfigChanged();
                            renderCategory[0].run();
                        }
                    }));
                    String wxTxt = prefs.isShowWeather() && !prefs.getWeatherTemp().isEmpty() ? "Clima (" + prefs.getWeatherTemp() + ")" : "Mostrar clima";
                    detailList.addView(SettingsRows.createToggleRow(ctx, wxTxt, prefs.isShowWeather(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowWeather(!prefs.isShowWeather());
                            host.onClockConfigChanged();
                            if (prefs.isShowWeather()) host.onRefreshWeather();
                            renderCategory[0].run();
                        }
                    }));
                } else if (cat == 2) { // Inicio y apps
                    detailList.addView(SettingsRows.createToggleRow(ctx, "Mostrar barra rápida", prefs.isShowDock(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowDock(!prefs.isShowDock());
                            host.onDockChanged();
                            renderCategory[0].run();
                        }
                    }));
                    Runnable flipBarSize = new Runnable() {
                        @Override
                        public void run() {
                            prefs.setCompactBar(!prefs.isCompactBar());
                            host.onDockChanged();
                            renderCategory[0].run();
                        }
                    };
                    detailList.addView(SettingsRows.createChipRow(ctx, "Tamaño de la barra", prefs.isCompactBar() ? "Compacta" : "Estándar", editState, flipBarSize, flipBarSize));
                    final String[] barStyles = {"Cristal oscuro", "Cristal claro", "Ultra sutil"};
                    detailList.addView(SettingsRows.createChipRow(ctx, "Estilo de cristal", barStyles[Math.min(2, prefs.getBarStyle())], editState,
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setBarStyle((prefs.getBarStyle() + 2) % 3);
                                    host.onBarStyleChanged();
                                    renderCategory[0].run();
                                }
                            },
                            new Runnable() {
                                @Override
                                public void run() {
                                    prefs.setBarStyle((prefs.getBarStyle() + 1) % 3);
                                    host.onBarStyleChanged();
                                    renderCategory[0].run();
                                }
                            }));
                    boolean wnEnabled = prefs.isWatchNextEnabled();
                    detailList.addView(SettingsRows.createToggleRow(ctx, "Seguir viendo", wnEnabled, new Runnable() {
                        @Override
                        public void run() {
                            boolean next = !prefs.isWatchNextEnabled();
                            prefs.setWatchNextEnabled(next);
                            host.onContinueRowChanged();
                            renderCategory[0].run();
                        }
                    }));
                    View showRow = SettingsRows.createToggleRow(ctx, "Mostrar en el inicio", wnEnabled && prefs.isShowContinueRow(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowContinueRow(!prefs.isShowContinueRow());
                            host.onContinueRowChanged();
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
                    View exRow = SettingsRows.createActionRow(ctx, "Excluidas de Seguir viendo", wnEnabled ? (exCount + (exCount == 1 ? " app" : " apps")) : "Desactivado", new Runnable() {
                        @Override
                        public void run() { d.dismiss(); host.onOpenExcludedApps(); }
                    });
                    if (!wnEnabled) {
                        exRow.setAlpha(0.36f);
                        exRow.setFocusable(false);
                        exRow.setClickable(false);
                    }
                    detailList.addView(exRow);
                    int hidCount = prefs.getHiddenApps().size();
                    detailList.addView(SettingsRows.createActionRow(ctx, "Apps ocultas del inicio", hidCount + (hidCount == 1 ? " oculta" : " ocultas"), new Runnable() {
                        @Override
                        public void run() { d.dismiss(); host.onOpenHiddenApps(); }
                    }));
                    detailList.addView(SettingsRows.createToggleRow(ctx, "Apps externas (APK)", prefs.isShowSideloaded(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowSideloaded(!prefs.isShowSideloaded());
                            host.onReloadApps();
                            renderCategory[0].run();
                        }
                    }));
                    TextView note = new TextView(ctx);
                    note.setText("Incluye apps instaladas fuera de Google Play TV (como Downloader o APKs). Si ocultas la barra, pulsa ▼ en el inicio para abrir Todas las apps.");
                    note.setTextColor(0x88FFFFFF);
                    note.setTextSize(11.5f);
                    note.setPadding(UiFactory.dp(ctx, 6), UiFactory.dp(ctx, 8), UiFactory.dp(ctx, 6), 0);
                    detailList.addView(note);
                } else if (cat == 3) { // Galería de arte
                    final String[] modeNames = {"Rotar todas", "Solo favoritas", "Obra fija"};
                    detailList.addView(SettingsRows.createChipRow(ctx, "Modo de galería", modeNames[prefs.getArtMode()],
                            editState, new Runnable() {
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
                    detailList.addView(SettingsRows.createActionRow(ctx, "Obras y favoritas", favCount + " favoritas", new Runnable() {
                        @Override
                        public void run() { d.dismiss(); host.onOpenArtworkPicker(); }
                    }));
                    final int[] ivs = {20, 45, 90, 180};
                    detailList.addView(SettingsRows.createChipRow(ctx, "Cambiar obra cada", prefs.getArtIntervalSec() + " segundos",
                            editState, new Runnable() {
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
                    detailList.addView(SettingsRows.createToggleRow(ctx, "Mostrar título y autor", prefs.isArtShowCaption(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setArtShowCaption(!prefs.isArtShowCaption());
                            renderCategory[0].run();
                        }
                    }));
                    detailList.addView(SettingsRows.createToggleRow(ctx, "Botón de galería en la barra", prefs.isShowArtButton(), new Runnable() {
                        @Override
                        public void run() {
                            prefs.setShowArtButton(!prefs.isShowArtButton());
                            host.onDockChanged();
                            renderCategory[0].run();
                        }
                    }));
                    detailList.addView(SettingsRows.createActionRow(ctx, "Abrir Galería de arte ahora", "Vista previa", new Runnable() {
                        @Override
                        public void run() {
                            d.dismiss();
                            ctx.startActivity(new Intent(ctx, ArtPreviewActivity.class));
                        }
                    }));
                } else { // Televisor
                    final PrivateDnsMode sysDns = PrivateDnsRepository.readCurrent(ctx);
                    if (sysDns.isCustom && sysDns.hostname != null && !sysDns.hostname.isEmpty()
                            && prefs.getCustomDnsHost().isEmpty()) {
                        prefs.setCustomDnsHost(sysDns.hostname);
                    }
                    final boolean isCustomActive = dnsCustomPending[0] || sysDns.isCustom;
                    final PrivateDnsMode displayDns = isCustomActive ? PrivateDnsMode.CUSTOM_SLOT : sysDns;
                    final boolean canWriteDns = PrivateDnsRepository.hasWritePermission(ctx);
                    final String savedCustom = (sysDns.isCustom && sysDns.hostname != null && !sysDns.hostname.isEmpty())
                            ? sysDns.hostname : prefs.getCustomDnsHost();

                    if (canWriteDns) {
                        final Runnable[] stepDns = new Runnable[2];
                        stepDns[0] = new Runnable() {
                            @Override
                            public void run() {
                                PrivateDnsMode next = PrivateDnsMode.step(displayDns, -1);
                                if (next.isCustom) {
                                    String host = prefs.getCustomDnsHost();
                                    if (PrivateDnsMode.isValidHostname(host)) {
                                        dnsCustomPending[0] = false;
                                        if (!PrivateDnsRepository.apply(ctx, PrivateDnsMode.custom(host))) {
                                            Toast.makeText(ctx, "No se pudo cambiar el DNS privado", Toast.LENGTH_SHORT).show();
                                        }
                                    } else {
                                        dnsCustomPending[0] = true;
                                    }
                                } else {
                                    dnsCustomPending[0] = false;
                                    if (!PrivateDnsRepository.apply(ctx, next)) {
                                        Toast.makeText(ctx, "No se pudo cambiar el DNS privado", Toast.LENGTH_SHORT).show();
                                    }
                                }
                                renderCategory[0].run();
                            }
                        };
                        stepDns[1] = new Runnable() {
                            @Override
                            public void run() {
                                PrivateDnsMode next = PrivateDnsMode.step(displayDns, 1);
                                if (next.isCustom) {
                                    String host = prefs.getCustomDnsHost();
                                    if (PrivateDnsMode.isValidHostname(host)) {
                                        dnsCustomPending[0] = false;
                                        if (!PrivateDnsRepository.apply(ctx, PrivateDnsMode.custom(host))) {
                                            Toast.makeText(ctx, "No se pudo cambiar el DNS privado", Toast.LENGTH_SHORT).show();
                                        }
                                    } else {
                                        dnsCustomPending[0] = true;
                                    }
                                } else {
                                    dnsCustomPending[0] = false;
                                    if (!PrivateDnsRepository.apply(ctx, next)) {
                                        Toast.makeText(ctx, "No se pudo cambiar el DNS privado", Toast.LENGTH_SHORT).show();
                                    }
                                }
                                renderCategory[0].run();
                            }
                        };
                        detailList.addView(SettingsRows.createChipRow(ctx, "DNS privado", displayDns.label,
                                editState, stepDns[0], stepDns[1]));
                    } else {
                        detailList.addView(SettingsRows.createActionRow(ctx, "DNS privado", displayDns.label, new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(ctx, "Requiere permiso WRITE_SECURE_SETTINGS por ADB", Toast.LENGTH_LONG).show();
                            }
                        }));
                    }

                    String customVal = savedCustom.isEmpty() ? (isCustomActive ? "Escribir host" : "Sin configurar") : savedCustom;
                    View customRow = SettingsRows.createActionRow(ctx, "Host personalizado", customVal, new Runnable() {
                        @Override
                        public void run() {
                            editing[0] = false;
                            PickerDialogs.showCustomDnsDialog(ctx, prefs, savedCustom, new Runnable() {
                                @Override
                                public void run() {
                                    dnsCustomPending[0] = false;
                                    renderCategory[0].run();
                                }
                            });
                        }
                    });
                    if (!canWriteDns || !isCustomActive) {
                        customRow.setAlpha(0.36f);
                        customRow.setFocusable(false);
                        customRow.setClickable(false);
                    }
                    detailList.addView(customRow);

                    detailList.addView(SettingsRows.createActionRow(ctx, "Ajustes del sistema TV", "Abrir", new Runnable() {
                        @Override
                        public void run() {
                            d.dismiss();
                            try { ctx.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                            catch (Throwable ignored) {}
                        }
                    }));
                    detailList.addView(SettingsRows.createActionRow(ctx, "Salvapantallas del sistema", "Configurar", new Runnable() {
                        @Override
                        public void run() {
                            d.dismiss();
                            try { ctx.startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                            catch (Throwable t) {
                                try { ctx.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                                catch (Throwable ignored) {}
                            }
                        }
                    }));
                    TextView dnsNote = new TextView(ctx);
                    dnsNote.setText(canWriteDns
                            ? "AdGuard bloquea anuncios y rastreadores; AdGuard Family añade filtro adulto y SafeSearch. Cloudflare y Google no bloquean contenido. Si eliges Personalizado, puedes editar el host guardado."
                            : "Para cambiar el DNS desde aquí hay que conceder WRITE_SECURE_SETTINGS una vez por ADB.");
                    dnsNote.setTextColor(0x88FFFFFF);
                    dnsNote.setTextSize(11.5f);
                    dnsNote.setPadding(UiFactory.dp(ctx, 6), UiFactory.dp(ctx, 10), UiFactory.dp(ctx, 6), 0);
                    detailList.addView(dnsNote);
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
            final LinearLayout nav = new LinearLayout(ctx);
            nav.setOrientation(LinearLayout.HORIZONTAL);
            nav.setGravity(Gravity.CENTER_VERTICAL);
            nav.setFocusable(true);
            nav.setFocusableInTouchMode(false);
            nav.setPadding(UiFactory.dp(ctx, 14), UiFactory.dp(ctx, 11), UiFactory.dp(ctx, 14), UiFactory.dp(ctx, 11));
            final float nr = UiFactory.dp(ctx, 12);
            final GradientDrawable bgIdle = UiFactory.roundRect(0x00000000, nr, 0, 0);
            final GradientDrawable bgSelected = UiFactory.roundRect(0x28FFFFFF, nr, 0, 0);
            final GradientDrawable bgFocus = UiFactory.roundRect(0xF5FFFFFF, nr, 0, 0);

            final ImageView ic = new ImageView(ctx);
            ic.setImageDrawable(iconsN[idx]);
            nav.addView(ic, new LinearLayout.LayoutParams(UiFactory.dp(ctx, 18), UiFactory.dp(ctx, 18)));

            final TextView lbl = new TextView(ctx);
            lbl.setText(catTitles[idx]);
            lbl.setTextSize(14.5f);
            lbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            lbl.setTextColor(0xD8FFFFFF);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            llp.leftMargin = UiFactory.dp(ctx, 11);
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
                    SettingsRows.focusFirstControlInList(detailList);
                }
            });
            nav.setOnKeyListener(new View.OnKeyListener() {
                @Override
                public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        SettingsRows.focusFirstControlInList(detailList);
                        return true;
                    }
                    return false;
                }
            });
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.bottomMargin = UiFactory.dp(ctx, 5);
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
        return d;
    }
}
