package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * v4.9.27 Pack 1: "Skills, n8n & Dev Lab" screen: Teachable Skills, n8n Workflow Connector & Builder,
 * GitHub Repo Recommender & Downloader, Own Key Generator. High-contrast, low-vision-friendly.
 */
final class SkillsDevUi {
    final Activity a;
    final File ws;
    final java.util.function.Consumer<String> sendToAssistant;
    final SkillsEngine engine;
    Dialog dialog;
    LinearLayout body;
    String tab = "skills";

    SkillsDevUi(Activity a, File workspace, java.util.function.Consumer<String> sendToAssistant) {
        this.a = a; this.ws = workspace; this.sendToAssistant = sendToAssistant;
        this.engine = new SkillsEngine(workspace);
    }

    int dp(int v) { return Ui.dp(a, v); }
    void ui(Runnable r) { a.runOnUiThread(r); }
    void toast(String s) { android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_LONG).show(); }
    android.content.SharedPreferences prefs() { return SecureStore.get(a); }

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
        if (multi) { e.setSingleLine(false); e.setMinLines(3); e.setGravity(Gravity.TOP | Gravity.START); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); }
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
    TextView output() {
        TextView t = tv("", 16, Color.WHITE, false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF000000); g.setCornerRadius(dp(10)); g.setStroke(dp(1), 0xFF38BDF8);
        t.setBackground(g); t.setPadding(dp(10), dp(10), dp(10), dp(10));
        t.setVisibility(android.view.View.GONE);
        return t;
    }
    void setOut(TextView t, String s) { ui(() -> { t.setText(s); t.setVisibility(s == null || s.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE); }); }

    void copy(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            toast(label + " copied.");
        } catch (Exception e) { toast("Copy failed: " + e.getMessage()); }
    }

    void share(File f, String mime) {
        try { Backup.shareFile(a, f, mime, "Share " + f.getName()); } catch (Exception e) { toast("Share failed: " + e.getMessage()); }
    }

    void openUrl(String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { toast("Could not open " + url); }
    }

    static List<String> lines(String s) {
        List<String> out = new ArrayList<>();
        for (String l : (s == null ? "" : s).split("\\r?\\n")) { String x = l.replaceFirst("^\\s*(\\d+[.)]|[-*])\\s*", "").trim(); if (!x.isEmpty()) out.add(x); }
        return out;
    }

    // ---------------- screen ----------------
    void show() { show("skills"); }

    void show(String which) {
        if (dialog == null || !dialog.isShowing()) {
            Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            dialog = d;
            LinearLayout page = new LinearLayout(a);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setBackgroundColor(0xFF000000);
            page.setPadding(dp(10), dp(8), dp(10), 0);
            LinearLayout topBar = new LinearLayout(a);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.addView(button("\u2715 Close", 0xFF3A3A3C, v -> d.dismiss()));
            TextView title = tv("\uD83D\uDEE0\uFE0F Skills, n8n & Dev Lab", 21, Color.WHITE, true);
            title.setPadding(dp(12), 0, 0, 0);
            topBar.addView(title);
            page.addView(topBar);
            LinearLayout tabs = new LinearLayout(a);
            tabs.setOrientation(LinearLayout.VERTICAL);
            LinearLayout r1 = new LinearLayout(a), r2 = new LinearLayout(a);
            String[][] ts = {{"skills", "\uD83C\uDF93 Skills"}, {"n8n", "\uD83D\uDD17 n8n"}, {"repos", "\uD83D\uDC19 GitHub Repos"}, {"keys", "\uD83D\uDD11 Key Generator"}};
            for (int i = 0; i < ts.length; i++) {
                final String id = ts[i][0];
                TextView b = button(ts[i][1], 0xFF1E3A8A, v -> render(id));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f); lp.setMargins(dp(3), dp(6), dp(3), 0);
                (i < 2 ? r1 : r2).addView(b, lp);
            }
            tabs.addView(r1); tabs.addView(r2);
            page.addView(tabs);
            ScrollView sv = new ScrollView(a);
            body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(0, dp(6), 0, dp(30));
            sv.addView(body);
            page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
            d.setContentView(Ui.safe(page));
            ElevenKeyUi.keyboardFriendly(d.getWindow());
            d.show();
        }
        render(which);
    }

    void render(String which) {
        tab = which;
        body.removeAllViews();
        try { engine.load(); } catch (Exception e) { body.addView(tv("Could not load skills: " + e.getMessage(), 16, 0xFFFCA5A5, false)); }
        switch (which) {
            case "n8n": renderN8n(); break;
            case "repos": renderRepos(null); break;
            case "keys": renderKeys(); break;
            default: renderSkills("");
        }
    }

    // ---------------- Teachable Skills ----------------
    void renderSkills(String query) {
        body.removeAllViews();
        body.addView(tv("Teachable Skills", 21, Color.WHITE, true), top());
        body.addView(tv("Teach CallVars a skill once: a name, a goal, an optional trigger phrase, and ordered steps. Tap Run and CallVars follows the steps in order. Runs are logged in Workspace/skills/skill-runs.log.", 16, 0xFFD1D5DB, false));
        EditText q = input("Search skills", false); q.setText(query);
        body.addView(inputRow("Search", q), top());
        LinearLayout acts = new LinearLayout(a); acts.setOrientation(LinearLayout.VERTICAL);
        acts.addView(button("\uD83D\uDD0E Search", 0xFF2563EB, v -> renderSkills(q.getText().toString())), top());
        acts.addView(button("\u2795 New Skill", 0xFF15803D, v -> editSkill(null)), top());
        acts.addView(button("\uD83D\uDCE4 Export Skills (JSON)", 0xFF7C3AED, v -> exportSkills()), top());
        acts.addView(button("\uD83D\uDCE5 Import Skills (JSON)", 0xFF7C3AED, v -> importSkills()), top());
        acts.addView(button("\uD83D\uDCDC Run Log", 0xFF3A3A3C, v -> { String l = engine.runLog(); new AlertDialog.Builder(a).setTitle("Skill run log").setMessage(l.isEmpty() ? "No skill runs yet." : l).setPositiveButton("OK", null).show(); }), top());
        body.addView(acts);
        List<SkillsEngine.Skill> list = engine.search(query);
        body.addView(tv(list.size() + " skill(s)" + (query == null || query.trim().isEmpty() ? "" : " matching \"" + query + "\""), 17, 0xFF7DD3FC, true), top());
        for (SkillsEngine.Skill s : list) {
            LinearLayout c = card();
            c.addView(tv(s.name, 20, Color.WHITE, true));
            if (!s.goal.isEmpty()) c.addView(tv("Goal: " + s.goal, 16, 0xFFD1D5DB, false));
            if (!s.triggerPhrase.isEmpty()) c.addView(tv("Say or type: \"" + s.triggerPhrase + "\"", 16, 0xFF7DD3FC, false));
            StringBuilder st = new StringBuilder();
            for (int i = 0; i < s.steps.size(); i++) st.append(i + 1).append(". ").append(s.steps.get(i)).append("\n");
            c.addView(tv(st.toString().trim(), 16, Color.WHITE, false));
            if (!s.linkedRepos.isEmpty()) c.addView(tv("Linked repos: " + String.join(", ", s.linkedRepos), 15, 0xFFFDE68A, false));
            c.addView(tv("Updated " + s.updatedAt, 13, 0xFF9CA3AF, false));
            c.addView(button("\u25B6\uFE0F Run", 0xFF15803D, v -> runSkill(s, "screen")), top());
            c.addView(button("\u270F\uFE0F Edit", 0xFF2563EB, v -> editSkill(s)), top());
            c.addView(button("\uD83D\uDDD1\uFE0F Delete", 0xFFB91C1C, v -> new AlertDialog.Builder(a).setTitle("Delete skill?").setMessage(s.name)
                    .setPositiveButton("Delete", (d, w) -> { try { engine.delete(s.id); renderSkills(query); } catch (Exception e) { toast(e.getMessage()); } })
                    .setNegativeButton("Cancel", null).show()), top());
            body.addView(c, top());
        }
    }

    void editSkill(SkillsEngine.Skill existing) {
        body.removeAllViews();
        body.addView(tv(existing == null ? "New Skill" : "Edit Skill", 21, Color.WHITE, true), top());
        EditText name = input("Skill name", false);
        EditText goal = input("What this skill should achieve", true);
        EditText trig = input("Optional, e.g. n8n webhook automator", false);
        EditText steps = input("One step per line, in order", true);
        if (existing != null) {
            name.setText(existing.name); goal.setText(existing.goal); trig.setText(existing.triggerPhrase);
            steps.setText(String.join("\n", existing.steps));
        }
        body.addView(inputRow("Name", name), top());
        body.addView(inputRow("Goal", goal), top());
        body.addView(inputRow("Trigger phrase (optional)", trig), top());
        body.addView(inputRow("Steps (one per line, in order)", steps), top());
        if (existing != null && !existing.linkedRepos.isEmpty()) body.addView(tv("Linked repos: " + String.join(", ", existing.linkedRepos), 15, 0xFFFDE68A, false), top());
        body.addView(button("\uD83D\uDCBE Save Skill", 0xFF15803D, v -> {
            try {
                SkillsEngine.Skill s = existing == null ? new SkillsEngine.Skill() : existing;
                s.name = name.getText().toString(); s.goal = goal.getText().toString().trim(); s.triggerPhrase = trig.getText().toString().trim();
                s.steps = lines(steps.getText().toString());
                engine.upsert(s);
                toast("Skill saved.");
                renderSkills("");
            } catch (Exception e) { toast("Not saved: " + e.getMessage()); }
        }), top());
        body.addView(button("\u2B05\uFE0F Back to Skills", 0xFF3A3A3C, v -> renderSkills("")), top());
    }

    void runSkill(SkillsEngine.Skill s, String via) {
        if (s.steps.isEmpty()) { toast("Add at least one step to this skill first."); return; }
        engine.logRun(s, via);
        String prompt = SkillsEngine.runPrompt(s);
        if (dialog != null) dialog.dismiss();
        if (sendToAssistant != null) sendToAssistant.accept(prompt);
    }

    void exportSkills() {
        try {
            File f = new File(engine.dir, "callvars-skills-export.json");
            SkillsEngine.writeAtomic(f, engine.exportJson());
            share(f, "application/json");
        } catch (Exception e) { toast("Export failed: " + e.getMessage()); }
    }

    void importSkills() {
        body.removeAllViews();
        body.addView(tv("Import Skills", 21, Color.WHITE, true), top());
        body.addView(tv("Paste exported skills JSON below, or load Workspace/skills/callvars-skills-export.json. Imported skills are added with new ids, so nothing you have is overwritten.", 16, 0xFFD1D5DB, false));
        EditText js = input("{ \"skills\": [ ... ] }", true); js.setMinLines(6);
        body.addView(inputRow("Skills JSON", js), top());
        body.addView(button("\uD83D\uDCC2 Load callvars-skills-export.json from Workspace", 0xFF2563EB, v -> {
            try { js.setText(SkillsEngine.read(new File(engine.dir, "callvars-skills-export.json"))); }
            catch (Exception e) { toast("No export file in Workspace/skills yet."); }
        }), top());
        body.addView(button("\uD83D\uDCE5 Import", 0xFF15803D, v -> {
            try { int n = engine.importJson(js.getText().toString()); toast("Imported " + n + " skill(s)."); renderSkills(""); }
            catch (Exception e) { toast("Import failed: " + e.getMessage()); }
        }), top());
        body.addView(button("\u2B05\uFE0F Back to Skills", 0xFF3A3A3C, v -> renderSkills("")), top());
    }

    // ---------------- n8n ----------------
    void renderN8n() {
        body.addView(tv("n8n Workflow Connector & Builder", 21, Color.WHITE, true), top());
        body.addView(tv("Your n8n URL and API key are stored encrypted on this phone and kept out of backups. You can also change them in My Keys & Health.", 16, 0xFFD1D5DB, false));
        EditText url = input("https://your-n8n.example.com", false);
        url.setText(prefs().getString("n8n_url", ""));
        EditText key = input("n8n API key", false);
        key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (!prefs().getString("n8n_api_key", "").isEmpty()) key.setHint("saved (paste to replace)");
        body.addView(inputRow("n8n URL", url), top());
        body.addView(inputRow("n8n API key", key), top());
        TextView listOut = output();
        body.addView(button("\uD83D\uDCBE Save n8n Settings", 0xFF2563EB, v -> { saveN8n(url, key); toast("n8n settings saved."); }), top());
        body.addView(button("\uD83E\uDDEA Test & List Workflows", 0xFF15803D, v -> {
            saveN8n(url, key);
            String u = prefs().getString("n8n_url", ""), k = prefs().getString("n8n_api_key", "");
            if (u.isEmpty()) { toast("Enter your n8n URL first."); return; }
            setOut(listOut, "Contacting n8n\u2026");
            new Thread(() -> setOut(listOut, N8nLab.describeWorkflows(N8nLab.listWorkflows(u, k)))).start();
        }), top());
        body.addView(listOut, top());

        body.addView(tv("Trigger a Webhook", 20, Color.WHITE, true), top());
        EditText hook = input("https://your-n8n.example.com/webhook/my-path", false);
        EditText payload = input("{\"name\":\"Saul\"}", true); payload.setText("{\"source\":\"CallVarsAI214\"}");
        body.addView(inputRow("Webhook URL", hook), top());
        body.addView(inputRow("JSON payload", payload), top());
        TextView hookOut = output();
        body.addView(button("\uD83D\uDE80 Trigger Webhook", 0xFFB45309, v -> {
            String h = hook.getText().toString(), p = payload.getText().toString();
            setOut(hookOut, "Sending\u2026");
            new Thread(() -> setOut(hookOut, N8nLab.describeWebhook(N8nLab.triggerWebhook(h, p)))).start();
        }), top());
        body.addView(hookOut, top());

        body.addView(tv("Generate Importable n8n Workflow JSON", 20, Color.WHITE, true), top());
        EditText wname = input("My CallVars Workflow", false); wname.setText("My CallVars Workflow");
        body.addView(inputRow("Workflow name", wname), top());
        final String[] trig = {"webhook"}, act = {"http"};
        LinearLayout tr = new LinearLayout(a);
        TextView tw = button("\u2705 Webhook trigger", 0xFF1E3A8A, null), ts = button("Schedule trigger", 0xFF3A3A3C, null);
        tw.setOnClickListener(v -> { trig[0] = "webhook"; tw.setText("\u2705 Webhook trigger"); ts.setText("Schedule trigger"); });
        ts.setOnClickListener(v -> { trig[0] = "schedule"; ts.setText("\u2705 Schedule trigger"); tw.setText("Webhook trigger"); });
        tr.addView(tw, new LinearLayout.LayoutParams(0, -2, 1f)); tr.addView(ts, new LinearLayout.LayoutParams(0, -2, 1f));
        body.addView(tv("Trigger", 17, Color.WHITE, true), top()); body.addView(tr, top());
        LinearLayout ar = new LinearLayout(a);
        TextView ah = button("\u2705 HTTP Request", 0xFF1E3A8A, null), aa = button("AI Request", 0xFF3A3A3C, null);
        ah.setOnClickListener(v -> { act[0] = "http"; ah.setText("\u2705 HTTP Request"); aa.setText("AI Request"); });
        aa.setOnClickListener(v -> { act[0] = "ai"; aa.setText("\u2705 AI Request"); ah.setText("HTTP Request"); });
        ar.addView(ah, new LinearLayout.LayoutParams(0, -2, 1f)); ar.addView(aa, new LinearLayout.LayoutParams(0, -2, 1f));
        body.addView(tv("Action", 17, Color.WHITE, true), top()); body.addView(ar, top());
        EditText target = input("https://httpbin.org/anything", false);
        body.addView(inputRow("HTTP Request URL (for HTTP action)", target), top());
        EditText prompt = input("Summarize the incoming data.", true);
        body.addView(inputRow("AI instruction (for AI action)", prompt), top());
        TextView genOut = output();
        final File[] saved = {null};
        TextView shareBtn = button("\uD83D\uDCE4 Share / Download Workflow JSON", 0xFF7C3AED, v -> { if (saved[0] != null) share(saved[0], "application/json"); });
        shareBtn.setVisibility(android.view.View.GONE);
        body.addView(button("\u2699\uFE0F Generate n8n Workflow JSON", 0xFF15803D, v -> {
            try {
                String nm = wname.getText().toString();
                String json = N8nLab.buildWorkflow(nm, trig[0], act[0], target.getText().toString(), prompt.getText().toString());
                if (!N8nLab.validate(json)) { toast("Generated workflow did not validate."); return; }
                saved[0] = N8nLab.saveWorkflow(ws, nm, json);
                setOut(genOut, "Saved to Workspace/n8n/" + saved[0].getName() + "\nIn n8n: Workflows > Import from File (or paste this JSON on the canvas).\n\n" + json);
                shareBtn.setVisibility(android.view.View.VISIBLE);
            } catch (Exception e) { toast("Generate failed: " + e.getMessage()); }
        }), top());
        body.addView(shareBtn, top());
        body.addView(genOut, top());
    }

    void saveN8n(EditText url, EditText key) {
        android.content.SharedPreferences.Editor e = prefs().edit();
        e.putString("n8n_url", N8nLab.normalizeUrl(url.getText().toString()));
        if (!key.getText().toString().trim().isEmpty()) e.putString("n8n_api_key", key.getText().toString().trim());
        e.apply();
    }

    // ---------------- GitHub repos ----------------
    void renderRepos(String prefill) {
        body.removeAllViews();
        body.addView(tv("GitHub Repo Recommender & Downloader", 21, Color.WHITE, true), top());
        body.addView(tv("Type what you want to build. CallVars searches live GitHub repositories and ranks them by quality: stars, recent updates, license and how well they match.", 16, 0xFFD1D5DB, false));
        EditText q = input("e.g. n8n webhook queue, android ffmpeg, pdf paystub", false);
        if (prefill != null) q.setText(prefill);
        body.addView(inputRow("What do you want to build?", q), top());
        LinearLayout results = new LinearLayout(a); results.setOrientation(LinearLayout.VERTICAL);
        TextView status = tv("", 16, 0xFF7DD3FC, false);
        body.addView(button("\uD83D\uDD0E Find Best Repos", 0xFF15803D, v -> {
            String query = q.getText().toString().trim();
            if (query.isEmpty()) { toast("Type what you want to build first."); return; }
            results.removeAllViews();
            status.setText("Searching GitHub\u2026");
            new Thread(() -> {
                String token = prefs().getString("github_token", "");
                GithubRepoFinder.Reply r = GithubRepoFinder.search(query, token);
                if (r.status != 200) {
                    String msg = r.status == 0 ? "Could not reach GitHub: " + r.error
                            : (r.status == 403 || r.status == 429) ? "GitHub rate limit reached (HTTP " + r.status + "). Add a GitHub token in My Keys & Health for higher limits, or try again later."
                            : "GitHub said HTTP " + r.status;
                    ui(() -> status.setText(msg));
                    return;
                }
                try {
                    List<GithubRepoFinder.Repo> repos = GithubRepoFinder.rank(GithubRepoFinder.parseSearch(r.body), query, System.currentTimeMillis());
                    ui(() -> {
                        status.setText(repos.isEmpty() ? "No repositories found for \"" + query + "\"." : repos.size() + " repositories, best first" + (token.isEmpty() ? " (no GitHub token: lower rate limit)" : " (using your GitHub token)"));
                        int i = 1;
                        for (GithubRepoFinder.Repo rp : repos) results.addView(repoCard(rp, i++), top());
                    });
                } catch (Exception e) { ui(() -> status.setText("Could not read GitHub's reply: " + e.getMessage())); }
            }).start();
        }), top());
        body.addView(status, top());
        body.addView(results);
    }

    LinearLayout repoCard(GithubRepoFinder.Repo r, int rank) {
        LinearLayout c = card();
        c.addView(tv("#" + rank + "  " + r.fullName, 19, Color.WHITE, true));
        c.addView(tv("Quality " + r.score + "/100   \u2B50 " + GithubRepoFinder.stars(r.stars) + "   " + (r.language.isEmpty() ? "language n/a" : r.language), 16, 0xFF7DD3FC, true));
        c.addView(tv("License: " + (r.license.isEmpty() ? "none listed" : r.license) + "   Updated: " + GithubRepoFinder.date(r.updatedAt) + (r.archived ? "   ARCHIVED" : ""), 15, 0xFFD1D5DB, false));
        if (!r.description.isEmpty()) c.addView(tv(r.description, 16, Color.WHITE, false));
        c.addView(button("\uD83D\uDD17 Open on GitHub", 0xFF2563EB, v -> openUrl(r.htmlUrl)), top());
        TextView out = output();
        TextView shareZip = button("\uD83D\uDCE4 Share ZIP", 0xFF7C3AED, null);
        shareZip.setVisibility(android.view.View.GONE);
        c.addView(button("\u2B07\uFE0F Download Repo Snapshot / README", 0xFF15803D, v -> {
            setOut(out, "Downloading README and file list\u2026");
            new Thread(() -> {
                String s = GithubRepoFinder.downloadSnapshot(r, prefs().getString("github_token", ""), ws);
                String z = GithubRepoFinder.downloadZip(r, ws);
                setOut(out, s + "\n" + z);
                File zip = new File(new File(new File(ws, "repos"), r.folder()), r.folder() + "-" + r.defaultBranch + ".zip");
                if (zip.exists()) ui(() -> { shareZip.setVisibility(android.view.View.VISIBLE); shareZip.setOnClickListener(x -> share(zip, "application/zip")); });
            }).start();
        }), top());
        c.addView(button("\uD83D\uDCE6 Open ZIP Download Link", 0xFF3A3A3C, v -> openUrl(r.zipUrl())), top());
        c.addView(button("\uD83C\uDF93 Attach to Skill", 0xFFB45309, v -> attachDialog(r)), top());
        c.addView(shareZip, top());
        c.addView(out, top());
        return c;
    }

    void attachDialog(GithubRepoFinder.Repo r) {
        try { engine.load(); } catch (Exception ignored) { }
        if (engine.skills.isEmpty()) { toast("Create a skill first."); return; }
        String[] names = new String[engine.skills.size()];
        for (int i = 0; i < names.length; i++) names[i] = engine.skills.get(i).name;
        new AlertDialog.Builder(a).setTitle("Attach " + r.fullName + " to skill").setItems(names, (d, w) -> {
            try { engine.linkRepo(engine.skills.get(w).id, r.fullName); toast(r.fullName + " attached to " + names[w] + "."); }
            catch (Exception e) { toast("Attach failed: " + e.getMessage()); }
        }).setNegativeButton("Cancel", null).show();
    }

    // ---------------- Own Key Generator ----------------
    void renderKeys() {
        body.addView(tv("Own Key Generator", 21, Color.WHITE, true), top());
        body.addView(tv(OwnKeyGen.NOTE, 16, 0xFFFDE68A, true));
        body.addView(tv("Uses the phone's cryptographic random generator (SecureRandom).", 15, 0xFFD1D5DB, false));

        // prefixed API key
        LinearLayout c1 = card();
        c1.addView(tv("Prefixed API Key", 19, Color.WHITE, true));
        EditText prefix = input("cv_live_", false); prefix.setText("cv_live_");
        c1.addView(inputRow("Prefix (e.g. cv_live_, cv_test_, or your own)", prefix), top());
        final boolean[] hex = {false};
        TextView fmt = button("Format: base64url (tap for hex)", 0xFF3A3A3C, null);
        fmt.setOnClickListener(v -> { hex[0] = !hex[0]; fmt.setText(hex[0] ? "Format: hex (tap for base64url)" : "Format: base64url (tap for hex)"); });
        c1.addView(fmt, top());
        TextView o1 = output();
        c1.addView(button("\uD83C\uDFB2 Generate API Key", 0xFF15803D, v -> setOut(o1, OwnKeyGen.apiKey(prefix.getText().toString(), hex[0]))), top());
        c1.addView(o1, top());
        c1.addView(button("\uD83D\uDCCB Copy", 0xFF2563EB, v -> { if (o1.getText().length() == 0) toast("Generate a key first."); else copy("API key", o1.getText().toString()); }), top());
        body.addView(c1, top());

        // bearer
        LinearLayout c2 = card();
        c2.addView(tv("256-bit Bearer Token (64 hex)", 19, Color.WHITE, true));
        c2.addView(tv("Same format as CALLVARS_BACKEND_TOKEN for your CallVars infra/ backend.", 15, 0xFFD1D5DB, false));
        TextView o2 = output();
        c2.addView(button("\uD83C\uDFB2 Generate Bearer Token", 0xFF15803D, v -> setOut(o2, OwnKeyGen.bearerToken())), top());
        c2.addView(o2, top());
        c2.addView(button("\uD83D\uDCCB Copy", 0xFF2563EB, v -> { if (o2.getText().length() == 0) toast("Generate a token first."); else copy("Bearer token", o2.getText().toString()); }), top());
        c2.addView(button("\uD83D\uDCBE Save as CallVars Backend Token", 0xFF7C3AED, v -> {
            if (o2.getText().length() == 0) { toast("Generate a token first."); return; }
            prefs().edit().putString("callvars_backend_token", o2.getText().toString()).apply();
            toast("Saved as CallVars Backend Bearer Token in My Keys & Health. Put the same value in your server's CALLVARS_BACKEND_TOKEN.");
        }), top());
        body.addView(c2, top());

        // uuid
        LinearLayout c3 = card();
        c3.addView(tv("UUID v4", 19, Color.WHITE, true));
        TextView o3 = output();
        c3.addView(button("\uD83C\uDFB2 Generate UUID v4", 0xFF15803D, v -> setOut(o3, OwnKeyGen.uuidV4())), top());
        c3.addView(o3, top());
        c3.addView(button("\uD83D\uDCCB Copy", 0xFF2563EB, v -> { if (o3.getText().length() == 0) toast("Generate a UUID first."); else copy("UUID", o3.getText().toString()); }), top());
        body.addView(c3, top());

        // hmac
        LinearLayout c4 = card();
        c4.addView(tv("HMAC-SHA256 Signing Secret", 19, Color.WHITE, true));
        TextView o4 = output();
        c4.addView(button("\uD83C\uDFB2 Generate Signing Secret", 0xFF15803D, v -> setOut(o4, OwnKeyGen.hmacSecret())), top());
        c4.addView(o4, top());
        c4.addView(button("\uD83D\uDCCB Copy", 0xFF2563EB, v -> { if (o4.getText().length() == 0) toast("Generate a secret first."); else copy("Signing secret", o4.getText().toString()); }), top());
        EditText msg = input("Message to sign", true); msg.setText("hello from CallVars");
        c4.addView(inputRow("Test message (optional signature preview)", msg), top());
        TextView o5 = output();
        c4.addView(button("\u270D\uFE0F Preview HMAC Signature", 0xFFB45309, v -> {
            if (o4.getText().length() == 0) { toast("Generate a secret first."); return; }
            try { setOut(o5, "HMAC-SHA256:\n" + OwnKeyGen.hmacSha256Hex(o4.getText().toString(), msg.getText().toString())); }
            catch (Exception e) { toast("HMAC failed: " + e.getMessage()); }
        }), top());
        c4.addView(o5, top());
        body.addView(c4, top());
    }
}
