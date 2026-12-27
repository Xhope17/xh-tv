package com.bmodev.xhtv.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Shared translucent glass dialog, header, and menu-row builders used across modals.
 */
public final class ModalUi {

    private ModalUi() {}

    public static Dialog createGlassDialog(Context ctx, int widthDp) {
        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.55f);
            w.setLayout(UiFactory.dp(ctx, widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        return d;
    }

    public static LinearLayout createModalPanel(Context ctx, String title, String subtitle) {
        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(UiFactory.roundRect(0xEB151822, UiFactory.dp(ctx, 24), 0x40FFFFFF, UiFactory.dp(ctx, 1)));
        panel.setPadding(UiFactory.dp(ctx, 26), UiFactory.dp(ctx, 22), UiFactory.dp(ctx, 26), UiFactory.dp(ctx, 22));

        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(21);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        panel.addView(t);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = new TextView(ctx);
            sub.setText(subtitle);
            sub.setTextColor(0xA6FFFFFF);
            sub.setTextSize(13);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = UiFactory.dp(ctx, 2);
            slp.bottomMargin = UiFactory.dp(ctx, 12);
            panel.addView(sub, slp);
        }
        return panel;
    }

    public static View createMenuRow(Context ctx, String label, String value, final Runnable onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(false);
        row.setBackground(UiFactory.menuRowBg(ctx));
        row.setPadding(UiFactory.dp(ctx, 18), UiFactory.dp(ctx, 13), UiFactory.dp(ctx, 18), UiFactory.dp(ctx, 13));

        final TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextColor(0xF0FFFFFF);
        l.setTextSize(15);
        l.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView v = value != null ? new TextView(ctx) : null;
        if (v != null) {
            v.setText(value);
            v.setTextColor(0xB3FFFFFF);
            v.setTextSize(13.5f);
            v.setGravity(Gravity.END);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.leftMargin = UiFactory.dp(ctx, 18);
            row.addView(v, vlp);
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
            public void onClick(View view) { onClick.run(); }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiFactory.dp(ctx, 8);
        row.setLayoutParams(lp);
        return row;
    }

    public static void addSectionHeader(Context ctx, LinearLayout parent, String text) {
        TextView h = new TextView(ctx);
        h.setText(text.toUpperCase(Locale.ROOT));
        h.setTextColor(0x88FFFFFF);
        h.setTextSize(11);
        h.setLetterSpacing(0.10f);
        h.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiFactory.dp(ctx, 10);
        lp.bottomMargin = UiFactory.dp(ctx, 6);
        parent.addView(h, lp);
    }
}
