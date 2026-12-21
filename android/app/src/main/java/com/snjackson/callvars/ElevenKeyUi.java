package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** v4.9.21: big, high-contrast ElevenLabs key entry (bordered field with a thick bright underline, Paste, Save & Test). */
final class ElevenKeyUi {
    private ElevenKeyUi() {}

    static final String SLOT = "api_elevenlabs_key";

    static int dp(Context c, int v) { return Ui.dp(c, v); }

    static String saved(Context c) {
        try { return SecureStore.get(c).getString(SLOT, "").trim(); } catch (Exception e) { return ""; }
    }

    static void save(Context c, String key) {
        SecureStore.get(c).edit().putString(SLOT, key == null ? "" : key.trim()).apply();
    }

    static String clipboard(Context c) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData d = cm == null ? null : cm.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return "";
            CharSequence t = d.getItemAt(0).coerceToText(c);
            return t == null ? "" : t.toString().trim();
        } catch (Exception e) { return ""; }
    }

    /** Dark slate field, bright cyan border, thick cyan underline bar, 18sp white text, 56dp tall. */
    static EditText keyField(Context c) {
        EditText e = new EditText(c);
        GradientDrawable box = new GradientDrawable();
        box.setColor(0xFF1A2233);
        box.setCornerRadius(dp(c, 10));
        box.setStroke(dp(c, 2), 0xFF38BDF8);
        GradientDrawable line = new GradientDrawable();
        line.setColor(0xFF38BDF8);
        line.setCornerRadius(dp(c, 2));
        LayerDrawable ld = new LayerDrawable(new android.graphics.drawable.Drawable[]{box, line});
        ld.setLayerGravity(1, Gravity.BOTTOM);
        ld.setLayerHeight(1, dp(c, 4));
        ld.setLayerInset(1, dp(c, 10), 0, dp(c, 10), dp(c, 5));
        e.setBackground(ld);
        e.setTextColor(Color.WHITE);
        e.setTextSize(18);
        e.setHintTextColor(0xFFB6C2D6);
        e.setHint("sk_... (tap here to paste)");
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setFocusable(true);
        e.setFocusableInTouchMode(true);
        e.setClickable(true);
        e.setLongClickable(true);
        e.setMinHeight(dp(c, 56));
        e.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 14));
        e.setContentDescription("ElevenLabs API key line");
        return e;
    }

    static TextView bigButton(Context c, String label, int bg, android.view.View.OnClickListener l) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(17);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(c, 12));
        t.setBackground(g);
        t.setMinHeight(dp(c, 52));
        t.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        t.setOnClickListener(l);
        return t;
    }

    static TextView label(Context c, String s, int sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Lets a dialog window take keyboard focus and resize for the keyboard. */
    static void keyboardFriendly(Window w) {
        if (w == null) return;
        w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    static void showKeyboard(Activity a, EditText e) {
        e.requestFocus();
        e.post(() -> {
            try {
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(e, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            } catch (Exception ignored) { }
        });
    }

    /**
     * Builds the key card. status is updated by Save & Test. onSaved runs on the UI thread after a save.
     */
    static LinearLayout card(final Activity a, final Runnable onSaved) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0F172A);
        bg.setCornerRadius(dp(a, 14));
        bg.setStroke(dp(a, 2), 0xFF38BDF8);
        box.setBackground(bg);
        int p = dp(a, 12);
        box.setPadding(p, p, p, p);
        box.addView(label(a, "\uD83D\uDD11 ELEVENLABS API KEY", 16, Color.WHITE, true));
        box.addView(label(a, "Paste your sk_... key on the line below:", 13, 0xFFD1D5DB, false));
        final EditText field = keyField(a);
        String have = saved(a);
        if (!have.isEmpty()) field.setHint("Key saved (" + have.length() + " characters). Paste a new one to replace it.");
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
        fp.topMargin = dp(a, 8);
        box.addView(field, fp);
        final TextView status = label(a, have.isEmpty() ? "No ElevenLabs key saved yet." : "An ElevenLabs key is saved. Tap Save & Test Key to check it.", 15,
                have.isEmpty() ? 0xFFFBBF24 : 0xFF7DD3FC, true);
        final TextView paste = bigButton(a, "\uD83D\uDCCB Paste Key", 0xFF2563EB, v -> {
            String k = clipboard(a);
            if (k.isEmpty()) { Toast.makeText(a, "The clipboard is empty. Copy your ElevenLabs key first.", Toast.LENGTH_LONG).show(); return; }
            field.setText(k);
            field.setSelection(field.getText().length());
            Toast.makeText(a, "Pasted \u2014 tap Save & Test", Toast.LENGTH_LONG).show();
        });
        final TextView save = bigButton(a, "\uD83D\uDCBE Save & Test Key", 0xFF15803D, v -> {
            String k = field.getText().toString().trim();
            if (k.isEmpty()) k = saved(a);
            if (k.isEmpty()) { status.setText("Nothing to save. Paste your key on the line first."); status.setTextColor(0xFFFBBF24); return; }
            save(a, k);
            status.setText("Saved. Testing the key with ElevenLabs\u2026");
            status.setTextColor(0xFF7DD3FC);
            final String key = k;
            new Thread(() -> {
                String msg;
                boolean ok = false;
                try {
                    VoiceoverEngine.elevenLabsVoice(key, "pNInz6obpgDQGcFmaJgB", "Ok.", 0.5, 0.75, 0.0);
                    ok = true;
                    msg = "\u2705 ElevenLabs Connected (Scoped TTS)";
                } catch (Exception ex) {
                    String hint = ScreenplayStudio.invalidKeyHint(key, String.valueOf(ex.getMessage()));
                    msg = "\u274C " + (hint != null ? hint : "ElevenLabs did not accept the key: " + ex.getMessage());
                }
                final String m = msg; final boolean good = ok;
                a.runOnUiThread(() -> {
                    status.setText(m);
                    status.setTextColor(good ? 0xFF4ADE80 : 0xFFF87171);
                    if (onSaved != null) onSaved.run();
                });
            }).start();
        });
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1f);
        bp.topMargin = dp(a, 10);
        bp.rightMargin = dp(a, 6);
        row.addView(paste, bp);
        LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(0, -2, 1f);
        bp2.topMargin = dp(a, 10);
        bp2.leftMargin = dp(a, 6);
        row.addView(save, bp2);
        box.addView(row);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(a, 8);
        box.addView(status, sp);
        return box;
    }

    /** Dialog with the same field, a Paste button, and Save & Test. */
    static void dialog(final Activity a, final Runnable onSaved) {
        LinearLayout box = card(a, onSaved);
        AlertDialog d = new AlertDialog.Builder(a).setView(box).setNegativeButton("Close", null).create();
        d.setOnShowListener(x -> {
            keyboardFriendly(d.getWindow());
            if (d.getWindow() != null) d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            EditText f = findField(box);
            if (f != null) showKeyboard(a, f);
        });
        d.show();
    }

    static EditText findField(android.view.View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { EditText e = findField(g.getChildAt(i)); if (e != null) return e; }
        }
        return null;
    }
}
