package com.snjackson.callvars;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Small view helpers shared by the feature screens, so they look like the rest of the app. */
final class Ui {
    private Ui() {}

    static int dp(Context c, int v) { return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f); }

    static Button pill(Context c, String label, int color) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, 20));
        b.setBackground(g);
        b.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        return b;
    }

    static Button pill(Context c, String label, int color, View.OnClickListener l) {
        Button b = pill(c, label, color);
        b.setOnClickListener(l);
        return b;
    }

    static TextView header(LinearLayout form, String title) {
        Context c = form.getContext();
        TextView h = new TextView(c);
        h.setText(title);
        h.setTextSize(13);
        h.setAllCaps(true);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setTextColor(0xFF2D7FF9);
        h.setPadding(0, dp(c, 22), 0, dp(c, 6));
        form.addView(h);
        return h;
    }

    static TextView note(LinearLayout form, String text) {
        TextView t = new TextView(form.getContext());
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(0xFF666666);
        form.addView(t);
        return t;
    }

    static TextView label(Context c, String text, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static EditText field(LinearLayout form, String label, String value, boolean secret) {
        Context c = form.getContext();
        TextView l = new TextView(c);
        l.setText(label);
        l.setTextColor(0xFF222222);
        form.addView(l);
        EditText e = new EditText(c);
        e.setText(value);
        e.setSingleLine(true);
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(e);
        return e;
    }

    /** A row of buttons that wraps onto the next line by giving each button its own row when there are many. */
    static LinearLayout buttonRow(Context c, Button... buttons) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(c, 4), 0, dp(c, 4));
        for (Button b : buttons) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(c, 40));
            p.setMargins(0, 0, dp(c, 8), 0);
            row.addView(b, p);
        }
        return row;
    }

    /** A full-screen page with a title bar and a Close button; returns the scrolling form to fill. */
    static LinearLayout page(Activity a, String title, Dialog[] out) {
        Dialog dlg = new Dialog(a, android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFFF4F5F7);
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        bar.setBackgroundColor(Color.WHITE);
        bar.addView(pill(a, "Close", 0xFF8E8E93, v -> dlg.dismiss()));
        TextView t = new TextView(a);
        t.setText(title);
        t.setTextSize(19);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(0xFF111111);
        t.setGravity(Gravity.CENTER);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        View spacer = new View(a);
        bar.addView(spacer, new LinearLayout.LayoutParams(dp(a, 70), 1));
        page.addView(bar);
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(a, 20), 0, dp(a, 20), dp(a, 40));
        ScrollView sv = new ScrollView(a);
        sv.addView(form);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        dlg.setContentView(page);
        if (out != null && out.length > 0) out[0] = dlg;
        dlg.show();
        return form;
    }

    static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "\n[truncated]" : s;
    }
}
