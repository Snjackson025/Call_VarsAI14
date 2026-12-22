package com.snjackson.callvars;

import android.app.Activity;
import android.graphics.Color;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** v4.9.25: Compute & Infrastructure Control Plane (UAI-EOS 001) and Autonomous General Orchestrator screens. */
final class CloudControlUi {
    final UaiEosHubUi u;
    final Activity a;

    CloudControlUi(UaiEosHubUi u) { this.u = u; this.a = u.a; }

    String pref(String k) { try { return SecureStore.get(a).getString(k, "").trim(); } catch (Exception e) { return ""; } }
    void savePref(String k, String v) { SecureStore.get(a).edit().putString(k, v.trim()).apply(); }
    String base() { return CloudStack.normalizeBase(pref("callvars_backend_url")); }

    LinearLayout statusCard(String title) {
        LinearLayout c = u.card();
        c.addView(u.tv(title, 19, 0xFF38BDF8, true));
        return c;
    }

    // ---------------- Control Plane ----------------
    void controlPlane(LinearLayout body) {
        body.addView(u.tv("\uD83D\uDDA5\uFE0F Compute & Infrastructure Control Plane", 20, Color.WHITE, true), u.top());
        body.addView(u.tv("Live status of your own CallVars Cloud Stack: NGINX load balancer, 2 servers with CPU / RAM, PostgreSQL primary + read replica + shard, and CDN. Nothing here is simulated.", 15, 0xFFD1D5DB, false));
        final EditText[] url = new EditText[1], tok = new EditText[1];
        body.addView(u.inputRow("CallVars Backend URL (Load Balancer / CDN URL)", "https://api.your-domain.com", url), u.top());
        url[0].setText(pref("callvars_backend_url"));
        body.addView(u.inputRow("Backend Bearer Token", pref("callvars_backend_token").isEmpty() ? "CALLVARS_BACKEND_TOKEN from infra/.env" : "saved (paste to replace)", tok), u.top());
        body.addView(u.button("\uD83D\uDCBE Save Backend Settings", 0xFF2563EB, v -> {
            String b = url[0].getText().toString().trim();
            if (!b.isEmpty() && CloudStack.normalizeBase(b) == null) { u.toast("That backend URL isn't valid."); return; }
            savePref("callvars_backend_url", b);
            if (!tok[0].getText().toString().trim().isEmpty()) savePref("callvars_backend_token", tok[0].getText().toString());
            tok[0].setText("");
            u.toast("Saved on this phone (encrypted).");
            u.refresh.run();
        }), u.top());

        final LinearLayout results = new LinearLayout(a);
        results.setOrientation(LinearLayout.VERTICAL);
        body.addView(u.button("\uD83D\uDCE1 Probe Live Cluster", 0xFF15803D, v -> probe(results)), u.top());
        body.addView(results, u.top());
        if (base() == null) {
            LinearLayout c = statusCard("Status");
            c.addView(u.tv(CloudStack.NOT_CONNECTED, 18, 0xFFFDE68A, true));
            c.addView(u.button("\uD83D\uDCD6 Open infra/README.md on GitHub", 0xFF2563EB, v -> u.open(CloudStack.INFRA_README)), u.top());
            results.addView(c);
        } else {
            results.addView(u.tv("Backend URL saved: " + base() + "\nTap Probe Live Cluster to read live status.", 16, 0xFFD1D5DB, false));
        }

        // Backend compute job (real server-side work)
        body.addView(u.tv("Run a compute job on your backend", 18, 0xFF38BDF8, true), u.top());
        final EditText[] job = new EditText[1];
        body.addView(u.inputRow("Text to audit (SHA-256) or domains to check (comma separated)", "hello  /  example.com, example.org", job), u.top());
        final TextView jobOut = u.tv("", 15, 0xFFE5E7EB, false);
        LinearLayout jr = new LinearLayout(a);
        jr.addView(u.button("SHA-256 job", 0xFF1E3A5F, v -> runJob(results, jobOut, "sha256", job[0].getText().toString())));
        jr.addView(u.button("Domain check job", 0xFF1E3A5F, v -> runJob(results, jobOut, "domain_check", job[0].getText().toString())));
        body.addView(jr, u.top());
        body.addView(jobOut, u.top());
    }

    void probe(LinearLayout results) {
        final String b = base();
        results.removeAllViews();
        if (b == null) {
            LinearLayout c = statusCard("Status");
            c.addView(u.tv(CloudStack.NOT_CONNECTED, 18, 0xFFFDE68A, true));
            c.addView(u.button("\uD83D\uDCD6 Open infra/README.md on GitHub", 0xFF2563EB, v -> u.open(CloudStack.INFRA_README)), u.top());
            results.addView(c);
            return;
        }
        results.addView(u.tv("Probing " + b + " \u2026", 16, 0xFFD1D5DB, false));
        u.work(() -> {
            String err = null;
            UaiEosEngines.Resp h = null, m = null, rw = null, rr = null;
            try {
                h = UaiEosEngines.http(b + "/health", "GET", null, null, 15000);
                m = UaiEosEngines.http(b + "/metrics", "GET", null, null, 15000);
                rw = UaiEosEngines.http(b + "/api/shard/route?key=test&op=write", "GET", null, null, 15000);
                rr = UaiEosEngines.http(b + "/api/shard/route?key=test&op=read", "GET", null, null, 15000);
            } catch (Exception e) { err = e.getMessage(); }
            final UaiEosEngines.Resp fh = h, fm = m, frw = rw, frr = rr; final String ferr = err;
            u.ui(() -> {
                results.removeAllViews();
                if (ferr != null || fh == null || fh.code < 0) {
                    LinearLayout c = statusCard("Status");
                    c.addView(u.tv("Could not reach " + b + (ferr != null ? ": " + ferr : fh != null ? ": " + fh.body : ""), 17, 0xFFFCA5A5, true));
                    results.addView(c);
                    return;
                }
                LinearLayout lb = statusCard("\u2696\uFE0F Load Balancer & CDN");
                lb.addView(u.tv(CloudStack.lbCard(b, fh), 16, fh.code == 200 ? 0xFFA7F3D0 : 0xFFFCA5A5, false));
                results.addView(lb, u.top());
                JSONObject hj = parse(fh.body);
                LinearLayout sv = statusCard("\uD83D\uDDA5\uFE0F Server answering this probe + CPU / RAM");
                sv.addView(u.tv(hj == null ? "HTTP " + fh.code + ": " + fh.body : CloudStack.serverCard(hj), 16, Color.WHITE, false));
                if (fm != null && fm.code == 200) {
                    JSONObject mj = parse(fm.body);
                    if (mj != null) {
                        JSONObject rq = mj.optJSONObject("requests"), jb = mj.optJSONObject("jobs");
                        sv.addView(u.tv("Metrics: requests " + (rq == null ? "?" : rq.optInt("total")) + " \u00B7 jobs completed " + (jb == null ? "?" : jb.optInt("completed"))
                                + " \u00B7 process RAM " + CloudStack.fmtBytes(mj.optJSONObject("memory") == null ? 0 : mj.optJSONObject("memory").optLong("processRssBytes")), 15, 0xFFD1D5DB, false));
                    }
                } else if (fm != null) sv.addView(u.tv("/metrics: HTTP " + fm.code, 15, 0xFFFCA5A5, false));
                sv.addView(u.tv("Each probe is answered by one of the 2 servers chosen by the load balancer. Probe again to see the other one.", 14, 0xFFD1D5DB, false));
                results.addView(sv, u.top());
                LinearLayout db = statusCard("\uD83D\uDDC4\uFE0F Database Topology");
                db.addView(u.tv(CloudStack.dbCard(hj, frw != null && frw.code == 200 ? parse(frw.body) : null, frr != null && frr.code == 200 ? parse(frr.body) : null), 16, Color.WHITE, false));
                results.addView(db, u.top());
            });
        });
    }

    static JSONObject parse(String s) { try { return new JSONObject(s); } catch (Exception e) { return null; } }

    void runJob(LinearLayout results, TextView out, String type, String text) {
        final String b = base();
        if (b == null) { out.setText(CloudStack.NOT_CONNECTED); return; }
        if (text.trim().isEmpty()) { out.setText("Type something first."); return; }
        final String token = pref("callvars_backend_token");
        out.setText("Sending job to backend\u2026");
        u.work(() -> {
            try {
                JSONObject body = new JSONObject().put("type", type);
                if (type.equals("sha256")) body.put("text", text); else body.put("domains", text);
                Map<String, String> hd = new java.util.LinkedHashMap<>();
                hd.put("Content-Type", "application/json");
                if (!token.isEmpty()) hd.put("Authorization", "Bearer " + token);
                UaiEosEngines.Resp r = UaiEosEngines.http(b + "/api/jobs", "POST", hd, body.toString().getBytes("UTF-8"), 60000);
                String msg = "HTTP " + r.code + " in " + r.ms + " ms\n" + r.body;
                u.ui(() -> out.setText(msg));
            } catch (Exception e) { u.ui(() -> out.setText("Job failed: " + e.getMessage())); }
        });
    }

    // ---------------- Autonomous General Orchestrator ----------------
    boolean running = false;

    void orchestrator(LinearLayout body) {
        body.addView(u.tv("\uD83E\uDDE0 Autonomous General Orchestrator", 20, Color.WHITE, true), u.top());
        body.addView(u.tv("A multi-model planning and verification orchestrator. It uses your connected AI models and tools to plan, execute and check multi-step goals. It is not sentient AGI.", 15, 0xFFD1D5DB, false));
        body.addView(u.tv("Backend compute server: " + (base() == null ? "not connected (steps run on the AI models)" : base()), 15, 0xFFD1D5DB, false));
        final EditText[] goal = new EditText[1];
        body.addView(u.inputRow("Goal", "e.g. Plan a landing page for my bakery and write the HTML", goal), u.top());
        goal[0].setSingleLine(false);
        final LinearLayout out = new LinearLayout(a);
        out.setOrientation(LinearLayout.VERTICAL);
        body.addView(u.button("\u25B6\uFE0F Plan, Execute & Verify", 0xFF15803D, v -> run(goal[0].getText().toString().trim(), out)), u.top());
        body.addView(out, u.top());
    }

    TextView line(LinearLayout out, String s, int color) {
        TextView t = u.tv(s, 16, color, false);
        out.addView(t, u.top());
        return t;
    }

    void run(String goal, LinearLayout out) {
        if (running) { u.toast("The orchestrator is already running."); return; }
        if (goal.isEmpty()) { u.toast("Type a goal first."); return; }
        if (!StoreAgent.aiReady(a)) { u.toast("Add your AI key in Settings first."); return; }
        running = true;
        out.removeAllViews();
        final TextView planView = line(out, "1. Planning\u2026", 0xFFD1D5DB);
        u.work(() -> {
            List<CloudStack.Step> steps = new ArrayList<>();
            try {
                boolean backend = base() != null;
                String raw = StoreAgent.complete(a, CloudStack.planSystem().replace("AVAILABLE_FLAG", backend ? "is connected" : "is NOT connected, so do not choose backend"), "Goal: " + goal);
                steps = CloudStack.parsePlan(raw, backend);
                StringBuilder pb = new StringBuilder("Plan (" + steps.size() + " steps):");
                for (int i = 0; i < steps.size(); i++) pb.append("\n").append(i + 1).append(". ").append(steps.get(i).title).append("  [").append(steps.get(i).tool).append("]");
                final String ps = pb.toString();
                u.ui(() -> planView.setText(ps));
                StringBuilder context = new StringBuilder();
                for (int i = 0; i < steps.size(); i++) {
                    CloudStack.Step s = steps.get(i);
                    final int n = i + 1;
                    final TextView[] sv = new TextView[1];
                    u.ui(() -> { sv[0] = line(out, "Step " + n + ": " + s.title + " \u2014 running\u2026", 0xFFD1D5DB); });
                    Thread.sleep(50);
                    String state = "retry";
                    String fix = "";
                    while (true) {
                        s.attempts++;
                        s.status = "running";
                        String output;
                        try {
                            output = execute(goal, s, context.toString(), fix);
                        } catch (Exception e) {
                            output = "";
                            s.verify = "Step failed: " + e.getMessage();
                            state = CloudStack.nextState(s, false);
                            if (state.equals("retry")) continue;
                            break;
                        }
                        s.output = output;
                        boolean ok;
                        if (output.trim().isEmpty()) { ok = false; s.verify = "Not verified: empty output"; }
                        else {
                            try { ok = CloudStack.parseVerify(StoreAgent.complete(a, CloudStack.verifySystem(), CloudStack.verifyUser(goal, s, output)), s); }
                            catch (Exception e) { ok = false; s.verify = "Verification call failed: " + e.getMessage(); }
                        }
                        state = CloudStack.nextState(s, ok);
                        if (!state.equals("retry")) break;
                        fix = s.verify;
                    }
                    final String txt = "Step " + n + ": " + s.title + " [" + s.tool + "] \u2014 " + s.status.toUpperCase() + "\n" + s.verify + "\n\n" + s.output;
                    final int col = s.status.equals("done") ? 0xFFA7F3D0 : 0xFFFCA5A5;
                    u.ui(() -> { if (sv[0] != null) { sv[0].setText(txt); sv[0].setTextColor(col); } });
                    if (state.equals("stop")) break;
                    context.append("\n\n## ").append(s.title).append("\n").append(s.output);
                }
                final String sum = CloudStack.summary(goal, steps);
                final String next = CloudStack.whatsNext(steps);
                saveKnowledge(goal, sum, steps);
                u.ui(() -> {
                    line(out, sum + "\nSaved to 007 Memory & Knowledge.", 0xFF38BDF8);
                    line(out, next, 0xFFFDE68A);
                });
                announce(next);
            } catch (Exception e) {
                final String msg = "Orchestrator stopped: " + e.getMessage();
                u.ui(() -> line(out, msg + "\nWhat's next: check your AI key and connection, then try again.", 0xFFFCA5A5));
            } finally { running = false; }
        });
    }

    String execute(String goal, CloudStack.Step s, String context, String fix) throws Exception {
        String user = "Goal: " + goal + "\n\nStep: " + s.title + "\nInstruction: " + s.instruction + (context.isEmpty() ? "" : "\n\nResults of earlier steps:" + context)
                + (fix.isEmpty() ? "" : "\n\nThe previous attempt was not verified. " + fix);
        if (s.tool.equals("image")) {
            return "Image step: " + s.instruction + "\n(Open Creative Studio to render this picture. Plan: " + StoreAgent.complete(a, "Write a detailed image prompt for this request.", s.instruction) + ")";
        }
        if (s.tool.equals("backend")) {
            String b = base();
            if (b == null) return StoreAgent.complete(a, CloudStack.execSystem(s), user);
            // Real backend job: ask the model for the job JSON, then run it on the server.
            String js = StoreAgent.complete(a, "Turn the step into ONE backend job. Reply ONLY JSON: {\"type\":\"sha256|json_transform|code_transform|domain_check\", ...fields}. sha256 uses \"text\"; json_transform uses \"json\" and \"op\"; code_transform uses \"code\" and \"op\"; domain_check uses \"domains\".", user);
            int x = js.indexOf('{'), y = js.lastIndexOf('}');
            JSONObject body = new JSONObject(js.substring(x, y + 1));
            Map<String, String> hd = new java.util.LinkedHashMap<>();
            hd.put("Content-Type", "application/json");
            String token = pref("callvars_backend_token");
            if (!token.isEmpty()) hd.put("Authorization", "Bearer " + token);
            UaiEosEngines.Resp r = UaiEosEngines.http(b + "/api/jobs", "POST", hd, body.toString().getBytes("UTF-8"), 90000);
            if (r.code != 200) throw new Exception("backend job HTTP " + r.code + ": " + r.body);
            return "Backend job result:\n" + r.body;
        }
        return StoreAgent.complete(a, CloudStack.execSystem(s), user);
    }

    void saveKnowledge(String goal, String sum, List<CloudStack.Step> steps) {
        try {
            File d = new File(u.ws, "studio/knowledge"); d.mkdirs();
            File f = new File(d, "vault.json");
            JSONArray arr = UaiEosHub.readArray(f);
            StringBuilder sb = new StringBuilder(sum);
            for (CloudStack.Step s : steps) sb.append("\n\n## ").append(s.title).append("\n").append(s.output.length() > 3000 ? s.output.substring(0, 3000) : s.output);
            arr.put(new JSONObject().put("title", "Orchestrator: " + (goal.length() > 80 ? goal.substring(0, 80) : goal)).put("text", sb.toString())
                    .put("tags", "orchestrator").put("permission", "Private").put("created", System.currentTimeMillis()));
            UaiEosHub.write(f, arr);
        } catch (Exception ignored) { }
    }

    void announce(String text) {
        try {
            if (a instanceof Features.Host) {
                ((Features.Host) a).postChatMessage("CallVars", text);
                ((Features.Host) a).announce(text, false);
            }
        } catch (Exception ignored) { }
    }
}
