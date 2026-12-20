package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** v4.9.19: makes an in-app panel draggable by a grip bar, clamped to the screen, with minimize-to-pill and position memory. */
final class PanelDrag {
    private PanelDrag() {}

    /** Keeps a panel fully on screen. Returns the clamped left/top coordinate. */
    static float clamp(float pos, float panelSize, float screenSize) {
        if (panelSize >= screenSize) return 0f;
        return Math.max(0f, Math.min(pos, screenSize - panelSize));
    }

    static final class State {
        final View panel;
        final String key;
        final SharedPreferences prefs;
        boolean minimized;
        State(View panel, String key, SharedPreferences prefs) { this.panel = panel; this.key = key; this.prefs = prefs; }
    }

    /** Adds a grip row ("⠿ Drag to move", minimize, reset) at the top of a vertical panel. pillLabel e.g. "🤖 Orch". */
    static State attach(Context c, final LinearLayout panel, String key, final String pillLabel, SharedPreferences prefs) {
        final State st = new State(panel, key, prefs);
        if (panel.getParent() instanceof ViewGroup) {
            ((ViewGroup) panel.getParent()).setClipChildren(false);
            if (panel.getParent().getParent() instanceof ViewGroup) ((ViewGroup) panel.getParent().getParent()).setClipChildren(false);
        }
        final LinearLayout grip = new LinearLayout(c);
        grip.setOrientation(LinearLayout.HORIZONTAL);
        grip.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView label = chip(c, "\u283F Drag to move");
        TextView mini = chip(c, "\u2014 Minimize");
        TextView reset = chip(c, "\u2922 Reset");
        grip.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        grip.addView(mini);
        grip.addView(reset);
        panel.addView(grip, 0);

        final float[] down = new float[4];
        grip.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawX(); down[1] = e.getRawY(); down[2] = panel.getX(); down[3] = panel.getY();
                    if (panel.getParent() != null) panel.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    View root = panel.getRootView();
                    float nx = clamp(down[2] + e.getRawX() - down[0], panel.getWidth(), root.getWidth());
                    float ny = clamp(down[3] + e.getRawY() - down[1], panel.getHeight(), root.getHeight());
                    panel.setX(nx); panel.setY(ny);
                    panel.setElevation(40f);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    prefs.edit().putFloat(key + "_x", panel.getX()).putFloat(key + "_y", panel.getY()).putBoolean(key + "_moved", true).apply();
                    return true;
            }
            return false;
        });
        final int[] vis = new int[panel.getChildCount()];
        mini.setOnClickListener(v -> setMinimized(st, grip, !st.minimized, vis));
        grip.setTag(vis);
        reset.setOnClickListener(v -> {
            prefs.edit().remove(key + "_x").remove(key + "_y").putBoolean(key + "_moved", false).apply();
            panel.setTranslationX(0); panel.setTranslationY(0);
        });
        panel.post(() -> {
            if (prefs.getBoolean(key + "_moved", false)) {
                View root = panel.getRootView();
                panel.setX(clamp(prefs.getFloat(key + "_x", panel.getX()), panel.getWidth(), root.getWidth()));
                panel.setY(clamp(prefs.getFloat(key + "_y", panel.getY()), panel.getHeight(), root.getHeight()));
            }
        });
        return st;
    }

    private static void setMinimized(State st, LinearLayout grip, boolean min, int[] vis) {
        LinearLayout p = (LinearLayout) st.panel;
        st.minimized = min;
        for (int i = 1; i < p.getChildCount(); i++) {
            View ch = p.getChildAt(i);
            if (min) { vis[i] = ch.getVisibility(); ch.setVisibility(View.GONE); }
            else ch.setVisibility(vis[i]);
        }
        ((TextView) grip.getChildAt(1)).setText(min ? "\u25A1 Expand" : "\u2014 Minimize");
        st.prefs.edit().putBoolean(st.key + "_min", min).apply();
        p.post(() -> {
            View root = p.getRootView();
            p.setX(clamp(p.getX(), p.getWidth(), root.getWidth()));
            p.setY(clamp(p.getY(), p.getHeight(), root.getHeight()));
        });
    }

    private static TextView chip(Context c, String t) {
        TextView v = new TextView(c);
        v.setText(t);
        v.setTextColor(0xFFFFFFFF);
        v.setTextSize(12);
        int d = Math.round(6 * c.getResources().getDisplayMetrics().density);
        v.setPadding(d, d / 2, d, d / 2);
        return v;
    }
}
