package com.bmodev.xhtv.ui;

import com.bmodev.xhtv.data.Prefs;
import com.bmodev.xhtv.data.WallpaperRepository;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Reusable row, toggle, chip, and wallpaper-swatch view builders for the Settings dialog.
 */
public final class SettingsRows {

    public interface EditState {
        boolean isEditing();
        void setEditing(boolean editing);
    }

    private SettingsRows() {}

    public static boolean focusFirstControlInList(ViewGroup group) {
        if (group == null) return false;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child.isFocusable()) {
                child.requestFocus();
                return true;
            }
            if (child instanceof ViewGroup && focusFirstControlInList((ViewGroup) child)) {
                return true;
            }
        }
        return false;
    }

    public static View createToggleRow(final Context ctx, String label, final boolean isOn, final Runnable onToggle) {
        LinearLayout row = createBaseRow(ctx, label);
        final TextView pill = new TextView(ctx);
        pill.setText(isOn ? "ACTIVADO" : "DESACTIVADO");
        pill.setTextSize(10.5f);
        pill.setLetterSpacing(0.05f);
        pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pill.setPadding(UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 5), UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 5));
        pill.setTextColor(isOn ? 0xFF0E141C : 0xCCFFFFFF);
        pill.setBackground(UiFactory.roundRect(isOn ? 0xF0FFFFFF : 0x26FFFFFF, UiFactory.dp(ctx, 12), 0, 0));
        row.addView(pill);

        final TextView lbl = (TextView) row.getChildAt(0);
        row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean hasFocus) {
                lbl.setTextColor(hasFocus ? 0xFF10131C : 0xF2FFFFFF);
                if (hasFocus) {
                    pill.setTextColor(isOn ? 0xFFFFFFFF : 0xFF282E3A);
                    pill.setBackground(UiFactory.roundRect(isOn ? 0xFF141822 : 0x1A000000, UiFactory.dp(ctx, 12), 0, 0));
                } else {
                    pill.setTextColor(isOn ? 0xFF0E141C : 0xCCFFFFFF);
                    pill.setBackground(UiFactory.roundRect(isOn ? 0xF0FFFFFF : 0x26FFFFFF, UiFactory.dp(ctx, 12), 0, 0));
                }
            }
        });
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) { onToggle.run(); }
        });
        return row;
    }

    public static View createChipRow(final Context ctx, String label, String value, final EditState state,
                              final Runnable onPrev, final Runnable onNext) {
        final LinearLayout row = createBaseRow(ctx, label);
        final TextView chip = new TextView(ctx);
        chip.setText("‹  " + value + "  ›");
        chip.setTextSize(12.5f);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        chip.setPadding(UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 5), UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 5));
        row.addView(chip);

        final TextView lbl = (TextView) row.getChildAt(0);
        final Runnable refreshStyle = new Runnable() {
            @Override
            public void run() {
                boolean hasFocus = row.hasFocus();
                lbl.setTextColor(hasFocus ? 0xFF10131C : 0xF2FFFFFF);
                if (hasFocus && state.isEditing()) {
                    chip.setTextColor(0xFFFFFFFF);
                    chip.setBackground(UiFactory.roundRect(0xFF141822, UiFactory.dp(ctx, 11), 0xFF141822, 0));
                } else if (hasFocus) {
                    chip.setTextColor(0xFF10131C);
                    chip.setBackground(UiFactory.roundRect(0x18000000, UiFactory.dp(ctx, 11), 0x22000000, UiFactory.dp(ctx, 1)));
                } else {
                    chip.setTextColor(0xE6FFFFFF);
                    chip.setBackground(UiFactory.roundRect(0x22FFFFFF, UiFactory.dp(ctx, 11), 0x2AFFFFFF, UiFactory.dp(ctx, 1)));
                }
            }
        };
        row.setTag(refreshStyle);
        refreshStyle.run();

        row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean hasFocus) { refreshStyle.run(); }
        });
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                state.setEditing(!state.isEditing());
                refreshStyle.run();
            }
        });
        row.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View view, int keyCode, KeyEvent event) {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (state.isEditing()) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { onNext.run(); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { onPrev.run(); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        state.setEditing(false);
                        refreshStyle.run();
                        return false;
                    }
                } else {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        state.setEditing(true);
                        onNext.run();
                        return true;
                    }
                }
                return false;
            }
        });
        return row;
    }

    public static View createActionRow(Context ctx, String label, String actionLabel, final Runnable onClick) {
        LinearLayout row = createBaseRow(ctx, label);
        final TextView act = new TextView(ctx);
        act.setText(actionLabel + "  ›");
        act.setTextSize(13f);
        act.setTextColor(0xB8FFFFFF);
        row.addView(act);

        final TextView lbl = (TextView) row.getChildAt(0);
        row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean hasFocus) {
                lbl.setTextColor(hasFocus ? 0xFF10131C : 0xF2FFFFFF);
                act.setTextColor(hasFocus ? 0xCC10131C : 0xB8FFFFFF);
            }
        });
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) { onClick.run(); }
        });
        return row;
    }

    public static LinearLayout createBaseRow(Context ctx, String label) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(false);
        row.setBackground(UiFactory.menuRowBg(ctx));
        row.setPadding(UiFactory.dp(ctx, 16), UiFactory.dp(ctx, 12), UiFactory.dp(ctx, 16), UiFactory.dp(ctx, 12));

        TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextColor(0xF2FFFFFF);
        l.setTextSize(14.5f);
        l.setSingleLine(true);
        l.setEllipsize(TextUtils.TruncateAt.END);
        l.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        llp.rightMargin = UiFactory.dp(ctx, 14);
        row.addView(l, llp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiFactory.dp(ctx, 9);
        row.setLayoutParams(lp);
        return row;
    }

    public static View createMoreWallpapersTile(Context ctx, int extraCount, final Runnable onPick) {
        final FrameLayout outer = new FrameLayout(ctx);
        outer.setFocusable(true);
        outer.setFocusableInTouchMode(false);
        outer.setPadding(UiFactory.dp(ctx, 3), UiFactory.dp(ctx, 3), UiFactory.dp(ctx, 3), UiFactory.dp(ctx, 3));
        final float outerR = UiFactory.dp(ctx, 13);
        final float innerR = UiFactory.dp(ctx, 10);
        final GradientDrawable normalRim = UiFactory.roundRect(0x00000000, outerR, 0x38FFFFFF, UiFactory.dp(ctx, 1));
        final GradientDrawable focusRim = UiFactory.roundRect(0x1AFFFFFF, outerR, 0xEEFFFFFF, UiFactory.dp(ctx, 1.5f));
        outer.setBackground(normalRim);

        LinearLayout inner = new LinearLayout(ctx);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER);
        inner.setBackground(UiFactory.roundRect(0x28FFFFFF, innerR, 0, 0));

        TextView count = new TextView(ctx);
        count.setText("+" + extraCount + " más");
        count.setTextColor(0xF2FFFFFF);
        count.setTextSize(12);
        count.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        inner.addView(count);

        TextView sub = new TextView(ctx);
        sub.setText("Ver todos ›");
        sub.setTextColor(0xB8FFFFFF);
        sub.setTextSize(9.5f);
        inner.addView(sub);

        outer.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        outer.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f).setDuration(110).start();
                outer.setBackground(hasFocus ? focusRim : normalRim);
            }
        });
        outer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { onPick.run(); }
        });
        return outer;
    }

    public static View createWallpaperSwatch(Context ctx, int presetIdx, final boolean selected, final Runnable onPick) {
        final FrameLayout outer = new FrameLayout(ctx);
        outer.setFocusable(true);
        outer.setFocusableInTouchMode(false);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        final int pad = UiFactory.dp(ctx, 3);
        final float outerR = UiFactory.dp(ctx, 13);
        final float innerR = UiFactory.dp(ctx, 10);

        final GradientDrawable normalRim = UiFactory.roundRect(
                0x00000000, outerR, selected ? 0x66FFFFFF : 0x22FFFFFF, UiFactory.dp(ctx, 1));
        final GradientDrawable focusRim = UiFactory.roundRect(
                0x1AFFFFFF, outerR, 0xEEFFFFFF, UiFactory.dp(ctx, 1.5f));

        outer.setBackground(normalRim);
        outer.setPadding(pad, pad, pad, pad);

        FrameLayout inner = new FrameLayout(ctx);
        UiFactory.applyRoundedClip(inner, innerR);

        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageDrawable(WallpaperRepository.buildSwatchDrawable(ctx, presetIdx == 0 ? Prefs.BG_HERO_ALPINE : presetIdx));
        inner.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (selected) {
            View dotOuter = new View(ctx);
            dotOuter.setBackground(UiFactory.roundRect(0xD9000000, UiFactory.dp(ctx, 6), 0xEEFFFFFF, UiFactory.dp(ctx, 1.5f)));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(UiFactory.dp(ctx, 10), UiFactory.dp(ctx, 10));
            dlp.gravity = Gravity.BOTTOM | Gravity.END;
            dlp.bottomMargin = UiFactory.dp(ctx, 5);
            dlp.rightMargin = UiFactory.dp(ctx, 5);
            inner.addView(dotOuter, dlp);
        }

        outer.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        outer.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f).setDuration(110).start();
                outer.setBackground(hasFocus ? focusRim : normalRim);
            }
        });
        outer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { onPick.run(); }
        });
        return outer;
    }
}
