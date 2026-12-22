package com.snjackson.callvars;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** v4.9.26: Interview Mode screen (before-call prep, narrow during-call mode, report with human approval gate). */
final class InterviewModeUi {
    static final int REQ_VOICE = 7626;
    final Activity a;
    final File ws;
    InterviewMode iv = new InterviewMode();
    Dialog dialog;
    LinearLayout body;
    long questionAskedAt = 0;
    boolean inCall = false;
    String reportText = null;
    File reportFile = null;
    java.util.function.Consumer<String> voiceSink;
    TextToSpeech tts;
    MediaPlayer player;

    InterviewModeUi(Activity a, File workspace) { this.a = a; this.ws = workspace; }

    int dp(int v) { return Ui.dp(a, v); }
    File dir() { File d = new File(a.getFilesDir(), "interviews"); d.mkdirs(); return d; }
    void ui(Runnable r) { a.runOnUiThread(r); }
    void toast(String s) { android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show(); }

    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextIsSelectable(true);
        return t;
    }
    TextView button(String s, int color, android.view.View.OnClickListener l) {
        TextView b = ElevenKeyUi.bigButton(a, s, color, l);
        b.setMinHeight(dp(56));
        return b;
    }
    LinearLayout.LayoutParams top() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(8); return p; }
    LinearLayout card() {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0F172A); g.setCornerRadius(dp(14)); g.setStroke(dp(2), 0xFF38BDF8);
        c.setBackground(g);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        return c;
    }
    EditText input(String hint, boolean multi) {
        EditText e = ElevenKeyUi.keyField(a);
        e.setHint(hint);
        e.setTextSize(18);
        e.setHintTextColor(0xFF9CA3AF);
        if (multi) { e.setSingleLine(false); e.setMinLines(3); e.setGravity(Gravity.TOP | Gravity.START); }
        return e;
    }
    LinearLayout inputRow(String label, EditText e) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(tv(label, 17, Color.WHITE, true));
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(e, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView paste = button("\uD83D\uDCCB Paste", 0xFF2563EB, v -> {
            String k = ElevenKeyUi.clipboard(a);
            if (k.isEmpty()) toast("Clipboard is empty."); else { e.setText(k); e.setSelection(e.getText().length()); }
        });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2); pp.leftMargin = dp(6);
        row.addView(paste, pp);
        wrap.addView(row, top());
        return wrap;
    }

    static boolean online(Activity a) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) a.getSystemService(Activity.CONNECTIVITY_SERVICE);
            android.net.Network n = cm.getActiveNetwork();
            if (n == null) return false;
            android.net.NetworkCapabilities c = cm.getNetworkCapabilities(n);
            return c != null && c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) { return false; }
    }

    // ---------------- voice: consistent male voice (OpenAI onyx / ElevenLabs Adam through the app's engine, phone male voice offline) ----------------
    void speak(String text) { speak(text, null); }
    void speak(String text, Runnable after) { phoneSpeak(text, after); }

    boolean playFile(File f) {
        try {
            stopPlayer();
            MediaPlayer p = new MediaPlayer();
            player = p;
            p.setDataSource(f.getPath());
            p.prepare();
            final Object lock = new Object();
            final boolean[] ended = {false};
            p.setOnCompletionListener(mp -> { synchronized (lock) { ended[0] = true; lock.notifyAll(); } });
            p.setOnErrorListener((mp, w, e) -> { synchronized (lock) { ended[0] = true; lock.notifyAll(); } return true; });
            p.start();
            synchronized (lock) { while (!ended[0]) lock.wait(30000); if (!ended[0]) return true; }
            return true;
        } catch (Exception e) { return false; }
    }
    void stopPlayer() { try { if (player != null) { player.release(); player = null; } } catch (Exception ignored) { } }
    void phoneSpeak(String text, Runnable after) {
        ui(() -> {
            try {
                if (tts == null) {
                    tts = new TextToSpeech(a.getApplicationContext(), st -> {
                        if (st == TextToSpeech.SUCCESS) { MaleVoice.apply(tts); tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "interview"); }
                        if (after != null) after.run();
                    });
                } else { MaleVoice.apply(tts); tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "interview"); if (after != null) after.run(); }
            } catch (Exception e) { if (after != null) after.run(); }
        });
    }

    // ---------------- screen ----------------
    void show() {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog = d;
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF000000);
        page.setPadding(dp(10), dp(8), dp(10), 0);
        LinearLayout topBar = new LinearLayout(a);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.addView(button("\u2715 Close", 0xFF3A3A3C, v -> { pauseIfInCall(); d.dismiss(); }));
        TextView title = tv("\uD83C\uDF99\uFE0F Interview Mode", 22, Color.WHITE, true);
        title.setPadding(dp(12), 0, 0, 0);
        topBar.addView(title);
        page.addView(topBar);
        ScrollView sv = new ScrollView(a);
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(6), 0, dp(30));
        sv.addView(body);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        d.setOnDismissListener(x -> { stopPlayer(); });
        d.setContentView(Ui.safe(page));
        ElevenKeyUi.keyboardFriendly(d.getWindow());
        d.show();
        prep();
    }

    void pauseIfInCall() {
        if (inCall && !iv.finished) { try { iv.save(); } catch (Exception ignored) { } }
        inCall = false;
    }

    List<String> savedSessions() {
        List<String> out = new ArrayList<>();
        File[] fs = dir().listFiles((x, n) -> n.startsWith("interview-") && n.endsWith(".save"));
        if (fs != null) for (File f : fs) out.add(f.getName());
        java.util.Collections.sort(out);
        return out;
    }

    /** Before-call prep: broad thinking happens here, before the call. */
    void prep() {
        inCall = false;
        body.removeAllViews();
        body.addView(tv("Before the call", 21, Color.WHITE, true), top());
        body.addView(tv("Set up the client, purpose and questions now. Once the interview starts, CallVars stays narrow and on-script. Every answer is saved on this phone the second it is given, so a crash or close resumes from the last saved line.", 15, 0xFFD1D5DB, false));
        EditText client = input("Client name", false);
        EditText purpose = input("intake interview", false); purpose.setText("intake interview");
        EditText script = input("One question per line", true);
        StringBuilder sb = new StringBuilder();
        for (String q : InterviewMode.DEFAULT_SCRIPT) sb.append(q).append("\n");
        script.setText(sb.toString().trim());
        body.addView(inputRow("Client name", client), top());
        body.addView(inputRow("Purpose", purpose), top());
        body.addView(inputRow("Questions, in order (one per line)", script), top());
        TextView draftOut = tv("", 15, 0xFFD1D5DB, false);
        body.addView(button("\u2728 AI Draft Questions Before Call", 0xFF7C3AED, v -> {
            if (inCall) { toast("Questions can only be changed before the call."); return; }
            if (!StoreAgent.aiReady(a)) { toast("Add your AI key in Settings first."); return; }
            draftOut.setText("Drafting questions\u2026");
            String c = client.getText().toString(), p = purpose.getText().toString();
            new Thread(() -> {
                try {
                    String r = StoreAgent.complete(a, "You prepare interview questions BEFORE a client interview. Write 5 to 8 clear questions, one per line, no numbering, no other text.",
                            "Client: " + c + "\nPurpose: " + p + "\nCurrent questions:\n" + script.getText());
                    ui(() -> { if (!inCall) { script.setText(r.trim()); draftOut.setText("Draft ready. Edit it before starting."); } });
                } catch (Exception e) { ui(() -> draftOut.setText("Draft failed: " + e.getMessage())); }
            }).start();
        }), top());
        body.addView(draftOut, top());
        body.addView(button("\u25B6\uFE0F Start Interview", 0xFF15803D, v -> {
            String c = client.getText().toString().trim();
            if (c.isEmpty()) c = "Client";
            File f = InterviewMode.saveFile(dir(), c);
            InterviewMode m = new InterviewMode();
            m.client = c;
            m.purpose = purpose.getText().toString().trim().isEmpty() ? "intake interview" : purpose.getText().toString().trim();
            m.file = f;
            boolean resumed = false;
            try { resumed = m.resume() && !m.finished; } catch (Exception ignored) { }
            if (!resumed) {
                m = new InterviewMode();
                m.client = c; m.file = f;
                m.purpose = purpose.getText().toString().trim().isEmpty() ? "intake interview" : purpose.getText().toString().trim();
                m.setScriptBeforeCall(Arrays.asList(script.getText().toString().split("\n")));
                m.started = true;
                try { m.save(); } catch (Exception e) { toast("Could not save: " + e.getMessage()); }
            }
            iv = m;
            startCall(resumed);
        }), top());

        List<String> saved = savedSessions();
        if (!saved.isEmpty()) {
            body.addView(tv("Saved interviews on this phone", 18, 0xFF38BDF8, true), top());
            for (String n : saved) {
                File f = new File(dir(), n);
                body.addView(button("\u21A9\uFE0F Open / resume " + n, 0xFF1E3A5F, v -> {
                    InterviewMode m = new InterviewMode();
                    m.file = f;
                    try {
                        m.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
                        m.started = true;
                        m.finished = m.next >= m.script.size();
                    } catch (Exception e) { toast("Could not read " + n); return; }
                    iv = m;
                    if (m.finished) showReport(false); else startCall(!m.done.isEmpty() || m.next > 0);
                }), top());
            }
        }
        body.addView(tv("Nothing is emailed, uploaded or shared until you approve it after the interview.", 14, 0xFFD1D5DB, false), top());
    }

    void startCall(boolean resumed) {
        inCall = true;
        reportText = null;
        if (iv.finished) { showReport(false); return; }
        renderCall(resumed ? iv.welcomeBack() : "Hello " + iv.client + ". I will ask " + iv.script.size() + " questions. Take your time.");
    }

    EditText answerBox;
    TextView statusLine;

    void renderCall(String intro) {
        body.removeAllViews();
        body.addView(tv("Interview in progress \u00B7 " + iv.client + " \u00B7 " + iv.purpose, 18, 0xFF38BDF8, true), top());
        if (intro != null) { body.addView(tv(intro, 18, 0xFFFDE68A, true), top()); speak(intro); }
        LinearLayout qc = card();
        qc.addView(tv("Question " + (iv.next + 1) + " of " + iv.script.size(), 16, 0xFFD1D5DB, true));
        TextView q = tv(iv.currentQuestion(), 22, Color.WHITE, true);
        qc.addView(q, top());
        qc.addView(button("\uD83D\uDD0A Repeat question", 0xFF1E3A5F, v -> { try { iv.questionRepeated(); } catch (Exception ignored) { } speak(iv.currentQuestion()); refreshWatch(); }), top());
        body.addView(qc, top());

        answerBox = input("Answer (speak with Mic, or type / paste)", true);
        body.addView(inputRow("Answer", answerBox), top());
        LinearLayout row = new LinearLayout(a);
        row.addView(button("\uD83C\uDF99\uFE0F Mic", 0xFF7C3AED, v -> listen()));
        TextView save = button("\uD83D\uDCBE Save Answer", 0xFF15803D, v -> saveAnswer());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.leftMargin = dp(6);
        row.addView(save, lp);
        body.addView(row, top());
        statusLine = tv("Saved answers: " + iv.done.size(), 15, 0xFFA7F3D0, false);
        body.addView(statusLine, top());

        LinearLayout cc = card();
        cc.addView(tv("Context window: last 3 exchanges \u2014 no looping", 16, 0xFF38BDF8, true));
        TextView ctx = tv(iv.context().isEmpty() ? "(no answers yet)" : iv.context().trim(), 15, 0xFFE5E7EB, false);
        ctx.setTag("ctx");
        cc.addView(ctx, top());
        body.addView(cc, top());

        LinearLayout wc = card();
        wc.addView(tv("System watch", 16, 0xFF38BDF8, true));
        TextView wl = tv(watchText(), 14, 0xFFE5E7EB, false);
        wl.setTag("watch");
        wc.addView(wl, top());
        wc.addView(button("\u26A0\uFE0F Log Freeze / Drop", 0xFFB45309, v -> { try { iv.note("freeze / line drop logged by interviewer"); } catch (Exception e) { toast(e.getMessage()); } refreshWatch(); }), top());
        body.addView(wc, top());

        body.addView(button("\u23F8\uFE0F Pause / Save & Exit", 0xFF3A3A3C, v -> {
            try { iv.note("paused - session saved"); } catch (Exception ignored) { }
            inCall = false;
            prep();
            toast("Saved. Reopen this client to resume from the last saved line.");
        }), top());
        questionAskedAt = System.currentTimeMillis();
        if (intro == null) speak(iv.currentQuestion());
        else new Thread(() -> { try { Thread.sleep(3500); } catch (InterruptedException ignored) { } if (inCall && !iv.finished) speak(iv.currentQuestion()); }).start();
    }

    String watchText() {
        if (iv.watch.isEmpty()) return "(nothing logged yet)";
        StringBuilder s = new StringBuilder();
        int start = Math.max(0, iv.watch.size() - 8);
        for (int i = start; i < iv.watch.size(); i++) s.append("[").append(iv.watch.get(i).at).append("] ").append(iv.watch.get(i).event).append("\n");
        return s.toString().trim();
    }
    void refreshWatch() {
        TextView w = body.findViewWithTag("watch");
        if (w != null) w.setText(watchText());
        TextView c = body.findViewWithTag("ctx");
        if (c != null) c.setText(iv.context().isEmpty() ? "(no answers yet)" : iv.context().trim());
    }

    void listen() {
        voiceSink = text -> { answerBox.setText(text); saveAnswer(); };
        try {
            a.startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say the answer"), REQ_VOICE);
        } catch (Exception e) { voiceSink = null; toast("Speech input isn't available on this phone. Type the answer instead."); }
    }

    boolean onResult(int req, int res, Intent data) {
        if (req != REQ_VOICE) return false;
        java.util.function.Consumer<String> s = voiceSink; voiceSink = null;
        if (res == Activity.RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty() && s != null) s.accept(r.get(0));
        }
        return true;
    }

    void saveAnswer() {
        if (!inCall || iv.finished) return;
        String ans = answerBox.getText().toString().trim();
        if (ans.isEmpty()) { toast("No answer yet."); return; }
        long latency = questionAskedAt == 0 ? 0 : System.currentTimeMillis() - questionAskedAt;
        try { iv.answer(ans, latency); } catch (Exception e) { toast("Save failed: " + e.getMessage()); return; }
        if (iv.finished) { inCall = false; showReport(true); }
        else renderCall(null);
    }

    /** After the call: report is shown for review. Nothing sends until the human says yes. */
    void showReport(boolean justFinished) {
        inCall = false;
        reportText = iv.report();
        try {
            File d = new File(ws, "interviews"); d.mkdirs();
            reportFile = new File(d, "interview-" + InterviewMode.slug(iv.client) + "-report.txt");
            Files.write(reportFile.toPath(), reportText.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
        body.removeAllViews();
        body.addView(tv(justFinished ? "That is everything. Thank you, " + iv.client + "." : "Interview report", 20, Color.WHITE, true), top());
        body.addView(tv("Report ready. Nothing sends until you say yes.", 18, 0xFFFDE68A, true), top());
        LinearLayout c = card();
        c.addView(tv(reportText, 15, Color.WHITE, false));
        body.addView(c, top());
        if (reportFile != null) body.addView(tv("Saved in Workspace: interviews/" + reportFile.getName(), 14, 0xFFD1D5DB, false), top());
        body.addView(button("\u2705 Approve & Share Report", 0xFF15803D, v -> shareReport()), top());
        body.addView(button("\uD83D\uDCCB Copy Report", 0xFF2563EB, v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Activity.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Interview report", reportText));
            toast("Report copied.");
        }), top());
        body.addView(button("\uD83C\uDD95 New Interview", 0xFF3A3A3C, v -> {
            new android.app.AlertDialog.Builder(a).setTitle("Start a new interview?")
                    .setMessage("This clears the saved session for " + iv.client + " from this phone. Share or copy the report first if you need it.")
                    .setPositiveButton("New Interview", (dd, w) -> { if (iv.file != null) iv.file.delete(); prep(); })
                    .setNegativeButton("Cancel", null).show();
        }), top());
        speak((justFinished ? "That is everything. Thank you, " + iv.client + ". " : "") + "Report ready. Nothing sends until you say yes.");
    }

    void shareReport() {
        if (reportText == null) return;
        try {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Interview report - " + iv.client).putExtra(Intent.EXTRA_TEXT, reportText);
            if (reportFile != null && reportFile.isFile()) {
                try {
                    android.net.Uri u = androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".files", reportFile);
                    send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_TEXT, reportText).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) { }
            }
            a.startActivity(Intent.createChooser(send, "Share approved interview report"));
        } catch (Exception e) { toast("Can't share: " + e.getMessage()); }
    }
}
