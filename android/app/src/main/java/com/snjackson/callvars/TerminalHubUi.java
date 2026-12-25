package com.snjackson.callvars;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** v4.9.32: "Terminal, Kernel & Server" screen. High-contrast green/cyan monospace on black, big font. */
final class TerminalHubUi {
    final Activity a;
    final TerminalEngine engine;
    Dialog dialog;
    TextView kernelBar, activeBadge, output;
    ScrollView outScroll;
    EditText cmdBox, urlBox;
    final List<TextView> serverBtns = new ArrayList<>();
    final Handler main = new Handler(Looper.getMainLooper());
    final StringBuilder log = new StringBuilder();

    TerminalHubUi(Activity a, File workspace) {
        this.a = a;
        TerminalEngine.Store st = new TerminalEngine.Store() {
            final android.content.SharedPreferences p = a.getSharedPreferences("callvars_terminal", Context.MODE_PRIVATE);
            public String get(String k, String def) { return p.getString(k, def); }
            public void put(String k, String v) { p.edit().putString(k, v).apply(); }
        };
        engine = new TerminalEngine(st, workspace);
        refreshBackend();
    }

    void refreshBackend() {
        try {
            engine.backendUrl = SecureStore.get(a).getString("callvars_backend_url", "");
            engine.backendToken = SecureStore.get(a).getString("callvars_backend_token", "");
        } catch (Exception ignored) { }
    }

    int dp(int v) { return Ui.dp(a, v); }

    TextView mono(String s, int sp, int color) {
        TextView t = new TextView(a);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        return t;
    }

    TextView btn(String s, int bg, View.OnClickListener l) {
        TextView b = new TextView(a);
        b.setText(s); b.setTextSize(17); b.setTextColor(Color.WHITE); b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.setMinHeight(dp(52));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg); g.setCornerRadius(dp(10));
        b.setBackground(g);
        b.setOnClickListener(l);
        b.setClickable(true);
        return b;
    }

    LinearLayout.LayoutParams top(int m) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(m); return p; }

    void show() { show(null, null); }

    /** Opens the terminal; optionally switches server and/or runs a command right away. */
    void show(String switchTo, String runCmd) {
        refreshBackend();
        if (switchTo != null && !switchTo.isEmpty()) engine.switchTo(switchTo);
        if (dialog == null || !dialog.isShowing()) build();
        refreshServers();
        refreshKernel();
        if (runCmd != null && !runCmd.trim().isEmpty()) { cmdBox.setText(runCmd); runCurrent(); }
    }

    boolean isShowing() { return dialog != null && dialog.isShowing(); }

    void build() {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog = d;
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.BLACK);
        page.setPadding(dp(8), dp(6), dp(8), dp(6));

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = mono("\uD83D\uDCBB Terminal, Kernel & Server", 22, 0xFF22D3EE);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(btn("\u2715 CLOSE", 0xFFB91C1C, v -> d.dismiss()));
        page.addView(head);

        kernelBar = mono("", 16, 0xFF4ADE80);
        kernelBar.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable kg = new GradientDrawable();
        kg.setColor(0xFF020617); kg.setStroke(dp(2), 0xFF22C55E); kg.setCornerRadius(dp(8));
        kernelBar.setBackground(kg);
        page.addView(kernelBar, top(6));

        TextView sw = mono("SWITCH SERVER (tap one)", 16, 0xFFFDE047);
        page.addView(sw, top(6));
        HorizontalScrollView hs = new HorizontalScrollView(a);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        serverBtns.clear();
        for (int i = 0; i < TerminalEngine.IDS.length; i++) {
            final String id = TerminalEngine.IDS[i];
            TextView b = btn(TerminalEngine.LABELS[i], 0xFF1F2937, v -> { append(engine.switchTo(id) + "\n"); refreshServers(); refreshKernel(); });
            serverBtns.add(b);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.rightMargin = dp(6);
            row.addView(b, bp);
        }
        hs.addView(row);
        page.addView(hs, top(4));

        activeBadge = mono("", 17, 0xFF67E8F9);
        page.addView(activeBadge, top(4));

        LinearLayout urlRow = new LinearLayout(a);
        urlRow.setGravity(Gravity.CENTER_VERTICAL);
        urlBox = new EditText(a);
        urlBox.setHint("Server URL for the selected server (https://...)");
        urlBox.setHintTextColor(0xFF9CA3AF);
        urlBox.setTextColor(0xFF4ADE80);
        urlBox.setTextSize(17);
        urlBox.setSingleLine(true);
        urlBox.setTypeface(Typeface.MONOSPACE);
        urlBox.setBackgroundColor(0xFF0B1220);
        urlRow.addView(urlBox, new LinearLayout.LayoutParams(0, -2, 1f));
        urlRow.addView(btn("SAVE URL", 0xFF0369A1, v -> {
            String act = engine.active();
            if (TerminalEngine.LOCAL.equals(act)) { append("Local Phone Kernel has no URL. Pick a remote server first.\n"); return; }
            engine.setUrl(act, urlBox.getText().toString());
            append("Saved " + TerminalEngine.label(act) + " URL: " + engine.urlFor(act) + "\n");
            refreshServers(); refreshKernel();
        }));
        urlRow.addView(btn("PING / HEALTH", 0xFF15803D, v -> work(() -> append(engine.ping(12) + "\n"))));
        page.addView(urlRow, top(4));

        output = mono("", 17, 0xFF4ADE80);
        output.setPadding(dp(8), dp(8), dp(8), dp(8));
        outScroll = new ScrollView(a);
        outScroll.setBackgroundColor(0xFF000000);
        outScroll.addView(output);
        page.addView(outScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        HorizontalScrollView qs = new HorizontalScrollView(a);
        LinearLayout chips = new LinearLayout(a);
        for (String c : new String[]{"uname -a", "ls -la", "df -h", "cat /proc/meminfo", "ip addr", "uptime", "health", "metrics", "help"}) {
            TextView b = btn(c, 0xFF111827, v -> { cmdBox.setText(c); runCurrent(); });
            ((GradientDrawable) b.getBackground()).setStroke(dp(1), 0xFF22D3EE);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.rightMargin = dp(6);
            chips.addView(b, bp);
        }
        qs.addView(chips);
        page.addView(qs, top(4));

        LinearLayout in = new LinearLayout(a);
        in.setGravity(Gravity.CENTER_VERTICAL);
        in.addView(btn("\u25B2", 0xFF374151, v -> cmdBox.setText(engine.histPrev())));
        in.addView(btn("\u25BC", 0xFF374151, v -> cmdBox.setText(engine.histNext())));
        TextView prompt = mono(" $ ", 22, 0xFF22D3EE);
        in.addView(prompt);
        cmdBox = new EditText(a);
        cmdBox.setHint("type a command");
        cmdBox.setHintTextColor(0xFF6B7280);
        cmdBox.setTextColor(0xFF4ADE80);
        cmdBox.setTextSize(19);
        cmdBox.setSingleLine(true);
        cmdBox.setTypeface(Typeface.MONOSPACE);
        cmdBox.setBackgroundColor(0xFF0B1220);
        cmdBox.setImeOptions(EditorInfo.IME_ACTION_GO);
        cmdBox.setOnEditorActionListener((t, id, ev) -> { runCurrent(); return true; });
        in.addView(cmdBox, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(in, top(4));

        LinearLayout acts = new LinearLayout(a);
        TextView run = btn("\u25B6 RUN", 0xFF15803D, v -> runCurrent());
        TextView clear = btn("CLEAR", 0xFF374151, v -> { log.setLength(0); output.setText(""); });
        TextView stop = btn("\u25A0 STOP", 0xFFB91C1C, v -> engine.stop());
        for (TextView b : new TextView[]{run, clear, stop}) {
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1f);
            bp.rightMargin = dp(6);
            acts.addView(b, bp);
        }
        page.addView(acts, top(4));

        page.addView(buildDailyReportCard(), top(6));   // v4.9.32

        d.setContentView(page);
        d.show();
        if (log.length() == 0) append("CallVars Terminal ready. Type 'help' for built-in commands.\n");
    }

    LinearLayout buildDailyReportCard() {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        DailyReport.Store st = DailyReport.prefs(a);
        TextView state = mono("", 16, 0xFFFDE047);
        Runnable refresh = () -> state.setText("\uD83D\uDCCB Daily Report: " + (st.getBool(DailyReport.K_ENABLED, false) ? "ON, every day at " + DailyReport.timeText(st) : "OFF")
                + (st.get(DailyReport.K_LAST, "").isEmpty() ? "" : " \u00B7 last delivered " + st.get(DailyReport.K_LAST, "")));
        refresh.run();
        c.addView(state);
        LinearLayout row = new LinearLayout(a);
        EditText time = new EditText(a);
        time.setHint("8:00 AM");
        time.setText(DailyReport.timeText(st));
        time.setTextColor(0xFF4ADE80);
        time.setHintTextColor(0xFF9CA3AF);
        time.setTextSize(17);
        time.setSingleLine(true);
        time.setBackgroundColor(0xFF0B1220);
        row.addView(time, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(btn("SAVE / ON", 0xFF0369A1, v -> {
            int[] t = DailyReport.parseTime("at " + time.getText().toString().trim());
            if (t == null) t = new int[]{8, 0};
            DailyReport.schedule(st, t[0], t[1]);
            DailyReport.arm(a);
            refresh.run();
        }));
        row.addView(btn("OFF", 0xFF374151, v -> { DailyReport.cancel(a); refresh.run(); }));
        row.addView(btn("RUN NOW", 0xFF15803D, v -> work(() -> {
            String r = DailyReport.deliver(a, "chat");
            append(r + "\n");
            DailyReport.chatSinkPost(r);
            main.post(refresh);
        })));
        c.addView(row, top(4));
        return c;
    }

    void refreshServers() {
        String act = engine.active();
        for (int i = 0; i < serverBtns.size(); i++) {
            boolean on = TerminalEngine.IDS[i].equals(act);
            ((GradientDrawable) serverBtns.get(i).getBackground()).setColor(on ? 0xFF0E7490 : 0xFF1F2937);
            serverBtns.get(i).setText((on ? "\u25CF " : "") + TerminalEngine.LABELS[i]);
        }
        String u = engine.urlFor(act);
        if (activeBadge != null) activeBadge.setText("Active Server: " + TerminalEngine.label(act) + (u.isEmpty() ? "" : "  " + u));
        if (urlBox != null && !TerminalEngine.LOCAL.equals(act)) urlBox.setText(u);
    }

    void refreshKernel() {
        work(() -> {
            String s = engine.kernelBar();
            main.post(() -> { if (kernelBar != null) kernelBar.setText(s); });
        });
    }

    void runCurrent() {
        String cmd = cmdBox.getText().toString().trim();
        if (cmd.isEmpty()) return;
        engine.remember(cmd);
        cmdBox.setText("");
        append((TerminalEngine.LOCAL.equals(engine.active()) ? "$ " : engine.active() + "> ") + cmd + "\n");
        work(() -> {
            engine.run(cmd, 15, s -> append(s));
            main.post(() -> { refreshServers(); refreshKernel(); });
        });
    }

    /** Runs a command from chat/voice and returns its output (call off the main thread). */
    String runForAi(String cmd) {
        StringBuilder sb = new StringBuilder();
        main.post(() -> { if (isShowing()) append((TerminalEngine.LOCAL.equals(engine.active()) ? "$ " : engine.active() + "> ") + cmd + "\n"); });
        engine.run(cmd, 15, s -> { sb.append(s); main.post(() -> { if (isShowing()) append(s); }); });
        return sb.toString();
    }

    void append(String s) {
        main.post(() -> {
            log.append(s);
            if (log.length() > 200000) log.delete(0, log.length() - 150000);
            if (output != null) output.setText(log.toString());
            if (outScroll != null) outScroll.post(() -> outScroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    void work(Runnable r) { new Thread(r).start(); }
}
