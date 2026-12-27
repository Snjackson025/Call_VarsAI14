package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 4.4.3 Report AI output (Google Play generative-AI policy): every AI reply, caption, generated picture or video and Live
 * Studio line can be reported without leaving the app. A report hides that output on this phone, is kept in a local log
 * (Settings > Reports), and is sent to the developer with an email the user sends from their own mail app (nothing is
 * uploaded silently). Also "Report a problem" for anything else.
 */
final class AiReport {
    /** Where reports go. One constant, easy to change. */
    static final String DEV_CONTACT_EMAIL = "sacredspacesflint27@gmail.com";

    static final String[] REASONS = {"Offensive", "Harmful or dangerous", "Sexual", "Hateful", "False or misleading", "Other"};
    private static final String PREFS = "callvars_reports";
    private static final String LOG = "reports", HIDDEN = "hidden";
    private static final int MAX_LOG = 200, MAX_HIDDEN = 500;

    private AiReport() {}

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** A short stable id for a piece of output (its text, or a file path). */
    static String id(String content) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((content == null ? "" : content.trim()).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format(Locale.US, "%02x", d[i]));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(String.valueOf(content).hashCode());
        }
    }

    /** True when the user reported (and so hid) this output. */
    static boolean isHidden(Context c, String content) {
        if (content == null || content.trim().isEmpty()) return false;
        return prefs(c).getStringSet(HIDDEN, new HashSet<>()).contains(id(content));
    }

    /** Hides one piece of output by its key (for pictures: the file path). */
    static void markHidden(Context c, String key) { hide(c, key); }

    private static void hide(Context c, String content) {
        if (content == null || content.trim().isEmpty()) return;
        Set<String> s = new HashSet<>(prefs(c).getStringSet(HIDDEN, new HashSet<>()));
        if (s.size() > MAX_HIDDEN) s.clear();
        s.add(id(content));
        prefs(c).edit().putStringSet(HIDDEN, s).apply();
    }

    static JSONArray log(Context c) {
        try { return new JSONArray(prefs(c).getString(LOG, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static void save(Context c, JSONObject r) {
        JSONArray old = log(c), out = new JSONArray();
        int start = Math.max(0, old.length() - (MAX_LOG - 1));
        for (int i = start; i < old.length(); i++) out.put(old.opt(i));
        out.put(r);
        prefs(c).edit().putString(LOG, out.toString()).apply();
    }

    /**
     * The Report dialog for one piece of AI output.
     * @param where   where it was shown ("Chat reply", "Live caption", "Generated image", "Live Studio", ...)
     * @param content the output itself (text, or a description and file name for media)
     * @param onHide  runs on the main thread after submitting, to hide the output on screen (may be null)
     */
    static void show(Activity a, String where, String content, Runnable onHide) {
        a.runOnUiThread(() -> dialog(a, where, content, onHide, false));
    }

    /** Settings / About: report a problem with the app (not tied to one reply). */
    static void problem(Activity a) {
        a.runOnUiThread(() -> dialog(a, "Problem report", "", null, true));
    }

    private static void dialog(Activity a, String where, String content, Runnable onHide, boolean problem) {
        if (a.isFinishing()) return;
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 20);
        f.setPadding(pad, Ui.dp(a, 8), pad, 0);
        TextView intro = new TextView(a);
        intro.setTextColor(0xFF333333);
        intro.setTextSize(14);
        intro.setText(problem
                ? "Tell the developer what went wrong. Your mail app opens with the report filled in; you press Send."
                : "Why are you reporting this " + where.toLowerCase(Locale.ROOT) + "? It will be hidden on this phone, saved in "
                + "Settings > Reports, and your mail app opens with the report for the developer (you press Send).");
        f.addView(intro);
        if (!problem && content != null && !content.trim().isEmpty()) {
            TextView quote = new TextView(a);
            quote.setText("\u201C" + Ui.clip(content.trim(), 220) + "\u201D");
            quote.setTextSize(12);
            quote.setTextColor(0xFF777777);
            quote.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
            f.addView(quote);
        }
        RadioGroup rg = new RadioGroup(a);
        String[] reasons = problem ? new String[]{"Something doesn't work", "Crash or freeze", "AI output problem", "Privacy or safety concern", "Other"} : REASONS;
        for (int i = 0; i < reasons.length; i++) {
            RadioButton rb = new RadioButton(a);
            rb.setId(1000 + i);
            rb.setText(reasons[i]);
            rg.addView(rb);
        }
        f.addView(rg);
        EditText note = new EditText(a);
        note.setHint(problem ? "What happened (required)" : "Note (optional)");
        note.setMinLines(2);
        note.setMaxLines(5);
        f.addView(note);
        ScrollView sv = new ScrollView(a);
        sv.addView(f);
        AlertDialog d = new AlertDialog.Builder(a).setTitle(problem ? "Report a problem" : "Report AI output").setView(sv)
                .setPositiveButton(problem ? "Send" : "Report", null).setNegativeButton("Cancel", null).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int checked = rg.getCheckedRadioButtonId();
            String n = note.getText().toString().trim();
            if (checked < 1000) { Toast.makeText(a, "Pick a reason", Toast.LENGTH_SHORT).show(); return; }
            if (problem && n.isEmpty()) { Toast.makeText(a, "Say what happened", Toast.LENGTH_SHORT).show(); return; }
            String reason = reasons[checked - 1000];
            d.dismiss();
            submit(a, where, content, reason, n, onHide, problem);
        }));
        d.show();
    }

    private static void submit(Activity a, String where, String content, String reason, String note, Runnable onHide, boolean problem) {
        long now = System.currentTimeMillis();
        try {
            JSONObject r = new JSONObject().put("time", now).put("where", where).put("reason", reason).put("note", note)
                    .put("content", content == null ? "" : Ui.clip(content, 4000)).put("app", Updater.version(a)).put("problem", problem);
            save(a, r);
        } catch (Exception ignored) { }
        if (!problem) {
            hide(a, content);
            if (onHide != null) try { onHide.run(); } catch (Exception ignored) { }
        }
        String body = body(a, where, content, reason, note, now);
        boolean sent = email(a, (problem ? BuildConfig.DISPLAY_NAME + " problem report: " : BuildConfig.DISPLAY_NAME + " AI output report: ") + reason, body);
        Toast.makeText(a, (problem ? "Saved. " : "Reported and hidden. ") + (sent ? "Press Send in your mail app." : "No mail app found; it's saved in Settings > Reports."),
                Toast.LENGTH_LONG).show();
    }

    private static String body(Context c, String where, String content, String reason, String note, long time) {
        String when = new SimpleDateFormat("yyyy-MM-dd HH:mm z", Locale.US).format(new Date(time));
        return "Report from " + BuildConfig.DISPLAY_NAME + "\n"
                + "App version: " + Updater.version(c) + "\n"
                + "Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), " + Build.MANUFACTURER + " " + Build.MODEL + "\n"
                + "When: " + when + "\n"
                + "Where: " + where + "\n"
                + "Reason: " + reason + "\n"
                + (note == null || note.isEmpty() ? "" : "Note: " + note + "\n")
                + (content == null || content.trim().isEmpty() ? "" : "\nReported output:\n" + Ui.clip(content.trim(), 3000) + "\n")
                + "\n(No keys, passwords or contacts are included.)";
    }

    /** Opens the user's mail app (ACTION_SENDTO mailto:) with the report filled in. False when there's no mail app. */
    static boolean email(Activity a, String subject, String body) {
        try {
            Uri uri = Uri.parse("mailto:" + DEV_CONTACT_EMAIL + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body));
            Intent i = new Intent(Intent.ACTION_SENDTO, uri)
                    .putExtra(Intent.EXTRA_EMAIL, new String[]{DEV_CONTACT_EMAIL})
                    .putExtra(Intent.EXTRA_SUBJECT, subject)
                    .putExtra(Intent.EXTRA_TEXT, body);
            a.startActivity(Intent.createChooser(i, "Send report"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Settings > Reports: what was reported on this phone, with Send again and Clear. */
    static void showLog(Activity a) {
        JSONArray l = log(a);
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat fmt = new SimpleDateFormat("MMM d, HH:mm", Locale.US);
        for (int i = l.length() - 1; i >= 0; i--) {
            JSONObject r = l.optJSONObject(i);
            if (r == null) continue;
            sb.append(fmt.format(new Date(r.optLong("time")))).append(" \u00B7 ").append(r.optString("where")).append(" \u00B7 ")
                    .append(r.optString("reason")).append('\n');
            if (!r.optString("note").isEmpty()) sb.append("Note: ").append(r.optString("note")).append('\n');
            if (!r.optString("content").isEmpty()) sb.append("\u201C").append(Ui.clip(r.optString("content"), 300)).append("\u201D\n");
            sb.append('\n');
        }
        TextView t = new TextView(a);
        t.setText(sb.length() == 0 ? "No reports yet. Use Report under any AI reply, caption, picture or video to flag it." : sb.toString().trim());
        t.setTextSize(13);
        t.setTextColor(0xFF222222);
        t.setTextIsSelectable(true);
        t.setPadding(Ui.dp(a, 22), Ui.dp(a, 10), Ui.dp(a, 22), Ui.dp(a, 10));
        ScrollView sv = new ScrollView(a);
        sv.addView(t);
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("Reports (" + l.length() + ")").setView(sv).setPositiveButton("OK", null);
        if (l.length() > 0) {
            b.setNeutralButton("Send newest again", (d, w) -> {
                JSONObject r = l.optJSONObject(l.length() - 1);
                if (r != null) email(a, BuildConfig.DISPLAY_NAME + " report: " + r.optString("reason"),
                        body(a, r.optString("where"), r.optString("content"), r.optString("reason"), r.optString("note"), r.optLong("time")));
            });
            b.setNegativeButton("Clear log", (d, w) -> new AlertDialog.Builder(a).setMessage("Clear the reports log? Reported replies stay hidden.")
                    .setPositiveButton("Clear", (d2, w2) -> prefs(a).edit().remove(LOG).apply()).setNegativeButton("Keep", null).show());
        }
        b.show();
    }

    /** Settings section: Reports log and Report a problem. */
    static void settingsSection(Activity a, LinearLayout form) {
        Ui.header(form, "Reports and feedback");
        Ui.note(form, "Tap Report under any AI reply, live caption, generated picture or video, or in Live Studio to flag offensive, "
                + "harmful or wrong AI output. It's hidden on this phone and sent to the developer (" + DEV_CONTACT_EMAIL + ") from your mail app.");
        form.addView(Ui.buttonRow(a,
                Ui.pill(a, "Reports", 0xFF2D7FF9, v -> showLog(a)),
                Ui.pill(a, "Report a problem", 0xFFFF9500, v -> problem(a))));
    }

    /** A small "Report" link to put under a piece of AI output. */
    static TextView link(Activity a, boolean dark, android.view.View.OnClickListener l) {
        TextView t = new TextView(a);
        t.setText("\u2691 Report");
        t.setTextSize(12);
        t.setTextColor(dark ? 0xCCFFFFFF : 0xFF8E8E93);
        t.setPadding(Ui.dp(a, 8), Ui.dp(a, 2), Ui.dp(a, 8), Ui.dp(a, 4));
        t.setContentDescription("Report this AI output");
        t.setOnClickListener(l);
        return t;
    }
}
