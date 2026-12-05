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
        dlg.setContentView(safe(page));
        lightBars(dlg.getWindow());
        if (out != null && out.length > 0) out[0] = dlg;
        dlg.show();
        return form;
    }


    /**
     * 4.1: keeps a screen's content clear of the status bar, the phone's navigation bar (gesture bar or
     * back/home/recents buttons), camera cutouts and the keyboard. Android 15+ draws every app edge to edge, so
     * without this the typing box, Send and video controls sat under the navigation bar.
     */
    static View safe(View v) {
        // Android 14 and older still fit windows inside the bars themselves; only 15+ forces edge to edge.
        if (android.os.Build.VERSION.SDK_INT < 35) return v;
        final int l = v.getPaddingLeft(), t = v.getPaddingTop(), r = v.getPaddingRight(), b = v.getPaddingBottom();
        v.setOnApplyWindowInsetsListener((view, ins) -> {
            int il, it, ir, ib;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets x = ins.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                il = x.left; it = x.top; ir = x.right; ib = x.bottom;
            } else {
                il = ins.getSystemWindowInsetLeft(); it = ins.getSystemWindowInsetTop();
                ir = ins.getSystemWindowInsetRight(); ib = ins.getSystemWindowInsetBottom();
            }
            view.setPadding(l + il, t + it, r + ir, b + ib);
            return android.os.Build.VERSION.SDK_INT >= 30 ? android.view.WindowInsets.CONSUMED : ins.consumeSystemWindowInsets();
        });
        if (v.isAttachedToWindow()) v.requestApplyInsets();
        else v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View x) { x.requestApplyInsets(); x.removeOnAttachStateChangeListener(this); }
            @Override public void onViewDetachedFromWindow(View x) { }
        });
        return v;
    }

    /** Dark status and navigation icons on light pages (so the clock and nav buttons stay readable). */
    static void lightBars(android.view.Window w) {
        if (w == null) return;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int m = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(m, m);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(w.getDecorView().getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (android.os.Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        }
    }

    /** 4.1: full-screen video player with play/pause, seek bar and Close, all above the navigation bar. */
    static void playVideo(Activity a, android.net.Uri uri) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar);
        android.widget.FrameLayout box = new android.widget.FrameLayout(a);
        box.setBackgroundColor(Color.BLACK);
        android.widget.VideoView v = new android.widget.VideoView(a);
        box.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        android.widget.MediaController mc = new android.widget.MediaController(a);
        mc.setAnchorView(v);
        v.setMediaController(mc);
        Button close = pill(a, "Close", 0xCC000000, x -> d.dismiss());
        android.widget.FrameLayout.LayoutParams cp = new android.widget.FrameLayout.LayoutParams(-2, dp(a, 40), Gravity.TOP | Gravity.END);
        cp.setMargins(0, dp(a, 10), dp(a, 10), 0);
        box.addView(close, cp);
        d.setContentView(safe(box));
        v.setVideoURI(uri);
        v.setOnPreparedListener(mp -> { mp.setLooping(true); mc.show(3000); });
        v.setOnErrorListener((mp, what, extra) -> {
            android.widget.Toast.makeText(a, "This phone can't play that video file.", android.widget.Toast.LENGTH_LONG).show();
            return true;
        });
        v.setOnClickListener(x -> { if (mc.isShowing()) mc.hide(); else mc.show(3000); });
        d.setOnDismissListener(x -> { v.stopPlayback(); mc.hide(); });
        v.start();
        d.show();
    }

    static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "\n[truncated]" : s;
    }
}
