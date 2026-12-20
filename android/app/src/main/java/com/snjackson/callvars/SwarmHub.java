package com.snjackson.callvars;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static com.snjackson.callvars.Tools.fn;
import static com.snjackson.callvars.Tools.props;
import static com.snjackson.callvars.Tools.str;

/**
 * Business Automation AI Agent Swarm hub:
 * - Coordinates 6 specialized agents (Operations, Sales, Support, Finance, Marketing, Research)
 * - Runs reusable business workflow templates or dynamic custom goals
 * - Uses the app's configured AI provider (OpenAI / Gemini / Offline brain) with a deterministic local playbook fallback
 * - Persists run history locally, exports/shares Markdown reports, and exposes AI tools + voice commands.
 */
final class SwarmHub {
    private final Activity a;
    private final Features.Host host;
    private final SwarmStore store;
    private final SwarmEngine engine;
    private final RealBusinessConnectors biz;
    RealBusinessConnectors biz() { return biz; }
    private final RealBusinessUi bizUi;
    boolean onPaymentQrResult(int request, int result, android.content.Intent data) { return bizUi.onActivityResult(request, result, data); }
    ActionApproval approval;
    Runnable hubspotSetupLauncher;
    ApiHub apiHub;
    AgentBrowser agentBrowser;
    ConnectionAutoFetch autoFetch;

    private Dialog pageDlg;
    private LinearLayout tabBar;
    private LinearLayout tabBody;
    private LinearLayout activeContainer;
    private LinearLayout historyContainer;
    private int activeTab = 0; // 0=Connections, 1=CRM, 2=Dialer/AI, 3=Flows/Files, 4=Swarm
    private SwarmModels.SwarmRun selectedRun;

    SwarmHub(Activity a, Features.Host host) {
        this.a = a;
        this.host = host;
        this.store = new SwarmStore(a);
        this.biz = new RealBusinessConnectors(a);
        this.bizUi = new RealBusinessUi(a, this.biz, this::refreshUi);
        this.engine = new SwarmEngine(new SwarmEngine.LlmBridge() {
            @Override public boolean isAvailable() { return host.ai().configured(); }
            @Override public String complete(String systemPrompt, String userPrompt) throws Exception {
                return host.ai().complete(systemPrompt, userPrompt);
            }
        }, this::onRunUpdated, 3);

        List<SwarmModels.SwarmRun> existing = store.loadAll();
        if (!existing.isEmpty()) selectedRun = existing.get(0);
    }

    // ---------- Screen ----------

    void page() { page(activeTab); }

    void page(int initialTab) {
        activeTab = initialTab;
        a.runOnUiThread(() -> {
            if (pageDlg != null && pageDlg.isShowing()) {
                renderTabBar();
                renderTabBody();
                return;
            }
            Dialog[] out = new Dialog[1];
            LinearLayout form = Ui.page(a, "Real Business Orchestrator", out);
            pageDlg = out[0];
            pageDlg.setOnDismissListener(d -> {
                pageDlg = null;
                tabBar = null;
                tabBody = null;
                activeContainer = null;
                historyContainer = null;
            });

            HorizontalScrollView tabScroll = new HorizontalScrollView(a);
            tabScroll.setHorizontalScrollBarEnabled(false);
            tabBar = new LinearLayout(a);
            tabBar.setOrientation(LinearLayout.HORIZONTAL);
            tabBar.setPadding(0, 0, 0, Ui.dp(a, 10));
            tabScroll.addView(tabBar);
            form.addView(tabScroll);

            tabBody = new LinearLayout(a);
            tabBody.setOrientation(LinearLayout.VERTICAL);
            form.addView(tabBody);

            renderTabBar();
            renderTabBody();
        });
    }

    private void renderTabBar() {
        if (tabBar == null) return;
        tabBar.removeAllViews();
        String[] labels = {"🔌 Connections", "🔑 API Hub (34+)", "👥 Real CRM", "📞 Dialer & AI", "⚡ Flows & Files", "🤖 Swarm"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean sel = (idx == activeTab);
            Button b = Ui.pill(a, labels[i], sel ? 0xFF2D7FF9 : 0xFF6B7280, v -> {
                activeTab = idx;
                renderTabBar();
                renderTabBody();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Ui.dp(a, 36));
            lp.setMargins(0, 0, Ui.dp(a, 6), 0);
            tabBar.addView(b, lp);
        }
    }

    private void renderTabBody() {
        if (tabBody == null) return;
        tabBody.removeAllViews();
        activeContainer = null;
        historyContainer = null;
        switch (activeTab) {
            case 0:
                bizUi.autoFetch = autoFetch == null ? null : autoFetch::start;
                bizUi.renderConnections(tabBody, hubspotSetupLauncher);
                break;
            case 1:
                if (apiHub != null) apiHub.renderApiHubTab(tabBody, agentBrowser, this::refreshUi);
                break;
            case 2:
                bizUi.renderCrm(tabBody);
                break;
            case 3:
                bizUi.renderDialer(tabBody);
                break;
            case 4:
                bizUi.renderFlowsAndTransfers(tabBody, selectedRun);
                break;
            default:
                renderSwarmTab(tabBody);
                break;
        }
    }

    private void renderSwarmTab(LinearLayout form) {
        AiClient ai = host.ai();
        String modeNote = ai.configured()
                ? "Live AI mode: powered by " + Provider.label(ai) + ". Agents run in parallel and coordinate real business workflows."
                : "Offline Planning mode (no AI key configured): connect OpenAI/Gemini in Settings for live AI, or use Connections/CRM/Dialer/Flows tabs for real HTTPS actions.";
        Ui.note(form, modeNote);

        Ui.header(form, "Active Specialist Agents (6)");
        HorizontalScrollView rosterScroll = new HorizontalScrollView(a);
        rosterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout rosterRow = new LinearLayout(a);
        rosterRow.setOrientation(LinearLayout.HORIZONTAL);
        for (SwarmModels.AgentRole role : SwarmModels.AgentRole.values()) {
            TextView chip = new TextView(a);
            chip.setText(role.icon + " " + role.label);
            chip.setTextSize(12);
            chip.setTextColor(0xFF1F2937);
            chip.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.WHITE);
            bg.setCornerRadius(Ui.dp(a, 14));
            bg.setStroke(Ui.dp(a, 1), 0xFFD1D5DB);
            chip.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, 0, Ui.dp(a, 6), 0);
            rosterRow.addView(chip, lp);
        }
        rosterScroll.addView(rosterRow);
        form.addView(rosterScroll);

        Ui.header(form, "Run Custom Business Goal");
        EditText goalBox = new EditText(a);
        goalBox.setHint("e.g. Automate B2B lead outreach, onboarding emails, and weekly cash-flow review");
        goalBox.setMinLines(2);
        goalBox.setMaxLines(4);
        goalBox.setTextColor(0xFF111111);
        goalBox.setBackgroundColor(Color.WHITE);
        goalBox.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        form.addView(goalBox);

        form.addView(Ui.buttonRow(a,
                Ui.pill(a, "🚀 Launch Custom Swarm", 0xFF2D7FF9, v -> {
                    String g = goalBox.getText().toString().trim();
                    if (g.isEmpty()) {
                        Toast.makeText(a, "Enter a business goal or pick a template below.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    launch(SwarmModels.TEMPLATE_CUSTOM, g);
                }),
                Ui.pill(a, "Clear", 0xFF8E8E93, v -> goalBox.setText(""))));

        Ui.header(form, "Business Automation Templates");
        for (SwarmModels.WorkflowTemplate tpl : SwarmModels.templates()) {
            LinearLayout card = cardBox();
            TextView title = Ui.label(a, tpl.name, 15, 0xFF111111);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(title);
            TextView sub = Ui.label(a, tpl.tagline, 12, 0xFF555555);
            sub.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 8));
            card.addView(sub);
            card.addView(Ui.buttonRow(a,
                    Ui.pill(a, "Run Template", 0xFF34C759, v -> launch(tpl.id, goalBox.getText().toString().trim())),
                    Ui.pill(a, "Customize Goal", 0xFF2D7FF9, v -> {
                        goalBox.setText(tpl.defaultGoal);
                        goalBox.requestFocus();
                    })));
            form.addView(card, cardParams());
        }

        Ui.header(form, "Active & Selected Swarm Run");
        activeContainer = new LinearLayout(a);
        activeContainer.setOrientation(LinearLayout.VERTICAL);
        form.addView(activeContainer);

        Ui.header(form, "Saved Run History");
        historyContainer = new LinearLayout(a);
        historyContainer.setOrientation(LinearLayout.VERTICAL);
        form.addView(historyContainer);

        refreshSwarmContainers();
    }

    SwarmModels.SwarmRun launch(String templateId, String customGoal) {
        SwarmModels.SwarmRun run = SwarmModels.createRun(templateId, customGoal);
        selectedRun = run;
        host.ai().projectFocus.setProject(run.title, run.goal);
        store.save(run);
        host.status("Business Swarm started: " + run.title);
        engine.startAsync(run);
        refreshUi();
        return run;
    }

    /** Stops the currently active swarm run immediately (wired to the main screen's Stop button). */
    void stopActive() {
        SwarmModels.SwarmRun r = selectedRun;
        if (r != null && (r.status == SwarmModels.RunStatus.RUNNING || r.status == SwarmModels.RunStatus.PAUSED)) {
            engine.cancel(r.id);
        }
        OrchestratorGuard.LiveOrchestratorState.get().stop("Stopped by user");
    }

    private void onRunUpdated(SwarmModels.SwarmRun run) {
        store.save(run);
        if (selectedRun == null || selectedRun.id.equals(run.id)) {
            selectedRun = run;
        }
        a.runOnUiThread(() -> {
            if (run.status == SwarmModels.RunStatus.COMPLETED) {
                host.status("Swarm finished: " + run.title);
            } else if (run.status == SwarmModels.RunStatus.FAILED) {
                host.status("Swarm finished with errors: " + run.title);
            }
            refreshUi();
        });
    }

    private void refreshUi() {
        if (pageDlg == null || !pageDlg.isShowing()) return;
        if (activeTab != 5) {
            renderTabBar();
            renderTabBody();
            return;
        }
        refreshSwarmContainers();
    }

    private void refreshSwarmContainers() {
        if (activeContainer == null || historyContainer == null) return;
        renderActiveRun();
        renderHistory();
    }

    private void renderActiveRun() {
        activeContainer.removeAllViews();
        SwarmModels.SwarmRun run = selectedRun;
        if (run == null) {
            Ui.note(activeContainer, "No swarm run yet. Launch a custom goal or pick a business automation template above.");
            return;
        }

        LinearLayout headerCard = cardBox();
        LinearLayout titleRow = new LinearLayout(a);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView tvTitle = Ui.label(a, run.title, 16, 0xFF111111);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(tvTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        titleRow.addView(statusBadge(run.status.name(), runStatusColor(run.status)));
        headerCard.addView(titleRow);

        int activeNow = 0;
        java.util.Set<SwarmModels.AgentRole> usedRoles = new java.util.HashSet<>();
        for (SwarmModels.SwarmTask t : run.tasks) {
            if (t.status == SwarmModels.TaskStatus.RUNNING) activeNow++;
            if (t.status != SwarmModels.TaskStatus.PENDING) usedRoles.add(t.role);
        }
        long elapsedSec = Math.max(0L, ((run.status == SwarmModels.RunStatus.RUNNING ? System.currentTimeMillis() : run.updatedAt) - run.createdAt) / 1000L);
        OrchestratorGuard.LiveOrchestratorState.Snapshot liveSnap = OrchestratorGuard.LiveOrchestratorState.get().snapshot();
        TextView telemetry = Ui.label(a,
                "Active bots: " + activeNow
                        + "  \u2022  Bots used: " + usedRoles.size()
                        + "  \u2022  Tasks: " + run.completedCount() + "/" + run.tasks.size()
                        + "  \u2022  Tools: " + liveSnap.toolCallsExecuted
                        + "  \u2022  Elapsed: " + elapsedSec + "s",
                12, 0xFF1D4ED8);
        telemetry.setTypeface(Typeface.DEFAULT_BOLD);
        telemetry.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 2));
        headerCard.addView(telemetry);

        TextView meta = Ui.label(a,
                (run.usedAi ? "AI-Powered Swarm" : "Local Playbook Swarm") + "\nGoal: " + run.goal,
                12, 0xFF555555);
        meta.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 10));
        headerCard.addView(meta);

        HorizontalScrollView ctrlScroll = new HorizontalScrollView(a);
        ctrlScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout ctrlRow = new LinearLayout(a);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        if (run.status == SwarmModels.RunStatus.RUNNING) {
            ctrlRow.addView(smallBtn("Pause", 0xFFFF9500, v -> engine.pause(run.id)));
            ctrlRow.addView(smallBtn("Cancel", 0xFFFF3B30, v -> engine.cancel(run.id)));
        } else if (run.status == SwarmModels.RunStatus.PAUSED) {
            ctrlRow.addView(smallBtn("Resume", 0xFF34C759, v -> engine.resume(run)));
            ctrlRow.addView(smallBtn("Cancel", 0xFFFF3B30, v -> engine.cancel(run.id)));
        }
        if (run.failedCount() > 0 || run.status == SwarmModels.RunStatus.CANCELED || run.status == SwarmModels.RunStatus.FAILED) {
            ctrlRow.addView(smallBtn("Retry Failed", 0xFF2D7FF9, v -> engine.retryFailed(run)));
        }
        ctrlRow.addView(smallBtn("Share Report", 0xFF5856D6, v -> shareReport(run)));
        ctrlRow.addView(smallBtn("Copy Markdown", 0xFF6B7280, v -> copyMarkdown(run)));
        ctrlScroll.addView(ctrlRow);
        headerCard.addView(ctrlScroll);
        activeContainer.addView(headerCard, cardParams());

        if (run.executiveSummary != null && !run.executiveSummary.trim().isEmpty()) {
            LinearLayout sumCard = cardBox();
            TextView st = Ui.label(a, "\u2728 Executive Summary", 14, 0xFF1D4ED8);
            st.setTypeface(Typeface.DEFAULT_BOLD);
            sumCard.addView(st);
            TextView sb = Ui.label(a, run.executiveSummary, 13, 0xFF1F2937);
            sb.setTextIsSelectable(true);
            sb.setPadding(0, Ui.dp(a, 6), 0, 0);
            sumCard.addView(sb);
            activeContainer.addView(sumCard, cardParams());
        }

        for (SwarmModels.SwarmTask task : run.tasks) {
            LinearLayout tCard = cardBox();
            LinearLayout top = new LinearLayout(a);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = Ui.label(a, task.role.icon + " " + task.role.label + " — " + task.title, 14, 0xFF111111);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            top.addView(statusBadge(task.status.name(), taskStatusColor(task.status)));
            tCard.addView(top);

            String dur = "";
            if (task.startedAt > 0) {
                long end = task.finishedAt > 0 ? task.finishedAt : System.currentTimeMillis();
                dur = String.format(Locale.US, " \u2022 %.1fs", Math.max(0L, end - task.startedAt) / 1000.0);
            }
            TextView subInfo = Ui.label(a,
                    (task.dependsOn.isEmpty() ? "Wave 1 (independent)" : "Depends on: " + String.join(", ", task.dependsOn)) + dur,
                    11, 0xFF6B7280);
            subInfo.setPadding(0, Ui.dp(a, 2), 0, 0);
            tCard.addView(subInfo);
            if (task.output != null && !task.output.isEmpty()) {
                TextView body = Ui.label(a, task.output, 13, 0xFF222222);
                body.setTextIsSelectable(true);
                body.setPadding(0, Ui.dp(a, 8), 0, 0);
                tCard.addView(body);
            } else if (task.error != null && !task.error.isEmpty()) {
                TextView err = Ui.label(a, "Error: " + task.error, 12, 0xFFDC2626);
                err.setPadding(0, Ui.dp(a, 6), 0, 0);
                tCard.addView(err);
            } else {
                TextView pending = Ui.label(a, task.status == SwarmModels.TaskStatus.RUNNING
                        ? "Agent is working on this deliverable\u2026"
                        : "Waiting for upstream tasks\u2026", 12, 0xFF6B7280);
                pending.setPadding(0, Ui.dp(a, 6), 0, 0);
                tCard.addView(pending);
            }
            activeContainer.addView(tCard, cardParams());
        }

        if (!run.logs.isEmpty()) {
            LinearLayout logCard = cardBox();
            TextView lt = Ui.label(a, "Coordinator Activity Log (" + run.logs.size() + ")", 13, 0xFF374151);
            lt.setTypeface(Typeface.DEFAULT_BOLD);
            logCard.addView(lt);
            StringBuilder lb = new StringBuilder();
            int start = Math.max(0, run.logs.size() - 12);
            for (int i = start; i < run.logs.size(); i++) {
                lb.append(run.logs.get(i)).append('\n');
            }
            TextView logText = Ui.label(a, lb.toString().trim(), 11, 0xFF4B5563);
            logText.setTypeface(Typeface.MONOSPACE);
            logText.setPadding(0, Ui.dp(a, 6), 0, 0);
            logCard.addView(logText);
            activeContainer.addView(logCard, cardParams());
        }
    }

    private void renderHistory() {
        historyContainer.removeAllViews();
        List<SwarmModels.SwarmRun> all = store.loadAll();
        if (all.isEmpty()) {
            Ui.note(historyContainer, "No saved swarm runs yet.");
            return;
        }
        DateFormat df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
        for (SwarmModels.SwarmRun r : all) {
            LinearLayout card = cardBox();
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = Ui.label(a, r.title, 14, 0xFF111111);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(statusBadge(r.status.name(), runStatusColor(r.status)));
            card.addView(row);

            TextView info = Ui.label(a, df.format(new Date(r.createdAt)) + " \u2022 "
                    + r.completedCount() + "/" + r.tasks.size() + " agents", 12, 0xFF666666);
            info.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 6));
            card.addView(info);

            card.addView(Ui.buttonRow(a,
                    Ui.pill(a, "Open", 0xFF2D7FF9, v -> { selectedRun = r; refreshUi(); }),
                    Ui.pill(a, "Share", 0xFF5856D6, v -> shareReport(r)),
                    Ui.pill(a, "Delete", 0xFF8E8E93, v -> {
                        store.delete(r.id);
                        if (selectedRun != null && selectedRun.id.equals(r.id)) selectedRun = null;
                        refreshUi();
                    })));
            historyContainer.addView(card, cardParams());
        }
    }

    private void copyMarkdown(SwarmModels.SwarmRun run) {
        ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(run.title, run.toMarkdownReport()));
            Toast.makeText(a, "Copied swarm report to clipboard.", Toast.LENGTH_SHORT).show();
        }
    }

    private void shareReport(SwarmModels.SwarmRun run) {
        try {
            File dir = new File(a.getCacheDir(), "exports");
            File md = store.exportMarkdown(dir, run);
            Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".files", md);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/markdown");
            i.putExtra(Intent.EXTRA_SUBJECT, "Business Swarm Report: " + run.title);
            i.putExtra(Intent.EXTRA_TEXT, run.executiveSummary == null || run.executiveSummary.isEmpty()
                    ? run.toMarkdownReport() : run.executiveSummary);
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(i, "Share Swarm Report"));
        } catch (Exception e) {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_SUBJECT, "Business Swarm Report: " + run.title);
            i.putExtra(Intent.EXTRA_TEXT, run.toMarkdownReport());
            a.startActivity(Intent.createChooser(i, "Share Swarm Report"));
        }
    }

    private LinearLayout cardBox() {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(Ui.dp(a, 12));
        bg.setStroke(Ui.dp(a, 1), 0xFFE5E7EB);
        card.setBackground(bg);
        return card;
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, 0, 0, Ui.dp(a, 10));
        return p;
    }

    private TextView statusBadge(String text, int color) {
        TextView b = new TextView(a);
        b.setText(text);
        b.setTextSize(10);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setPadding(Ui.dp(a, 8), Ui.dp(a, 3), Ui.dp(a, 8), Ui.dp(a, 3));
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Ui.dp(a, 10));
        b.setBackground(g);
        return b;
    }

    private Button smallBtn(String label, int color, View.OnClickListener l) {
        Button b = Ui.pill(a, label, color, l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, Ui.dp(a, 36));
        p.setMargins(0, 0, Ui.dp(a, 8), 0);
        b.setLayoutParams(p);
        return b;
    }

    private static int runStatusColor(SwarmModels.RunStatus s) {
        switch (s) {
            case RUNNING: return 0xFF2D7FF9;
            case COMPLETED: return 0xFF34C759;
            case PAUSED: return 0xFFFF9500;
            case FAILED: return 0xFFFF3B30;
            case CANCELED: return 0xFF8E8E93;
            default: return 0xFF6B7280;
        }
    }

    private static int taskStatusColor(SwarmModels.TaskStatus s) {
        switch (s) {
            case RUNNING: return 0xFF2D7FF9;
            case COMPLETED: return 0xFF34C759;
            case FAILED: return 0xFFFF3B30;
            case CANCELED: return 0xFF8E8E93;
            default: return 0xFFF59E0B;
        }
    }

    // ---------- AI Tools & Voice Intercept ----------

    void schema(JSONArray t) throws Exception {
        t.put(fn("list_real_connections",
                "List which real external business connections are currently CONNECTED vs NOT_CONNECTED (Plaid, Mercury, Stripe, HubSpot CRM, Twilio Dialer/SMS, Vapi AI Answering, Resend/SendGrid Email, Webhook/Flow, GitHub, Cloudinary, Custom Upload).",
                props(), (String[]) null));
        t.put(fn("check_bank_balance",
                "Check real live checking/banking/payment balances via Plaid, Mercury, or Stripe. Never fakes data; returns NOT_CONNECTED if credentials are missing.",
                props("provider", str("Optional: plaid, mercury, stripe, or empty to auto-check all connected")),
                (String[]) null));
        t.put(fn("stripe_payment_link",
                "Create a real live Stripe Payment Link URL for a product and amount in cents.",
                props("product_name", str("Product or invoice title"),
                        "amount_cents", str("Amount in cents, e.g. 5000 for $50.00"),
                        "currency", str("3-letter currency code, default usd")),
                "product_name", "amount_cents"));
        t.put(fn("crm_list_customers",
                "List real customers currently saved in the persistent CRM (zero fake customers).",
                props(), (String[]) null));
        t.put(fn("crm_add_customer",
                "Add a real customer to the persistent CRM and optionally push live to HubSpot/Stripe if connected.",
                props("name", str("Customer full name"),
                        "email", str("Customer email address"),
                        "phone", str("Customer phone number (+1...)"),
                        "company", str("Company name")),
                "name"));
        t.put(fn("crm_sync_customers",
                "Sync real live customers from Stripe and/or HubSpot CRM into local CRM.",
                props("provider", str("stripe, hubspot, or all")),
                (String[]) null));
        t.put(fn("place_real_call",
                "Place a REAL outbound phone call via Vapi AI Answering Service or Twilio Cloud Dialer.",
                props("to", str("Destination phone number in E.164 format, e.g. +15551234567"),
                        "message", str("Spoken greeting or AI call instructions"),
                        "provider", str("Optional: vapi or twilio (auto-selects connected provider)")),
                "to"));
        t.put(fn("send_real_sms",
                "Send a REAL SMS text message via Twilio.",
                props("to", str("Destination phone number (+1...)"),
                        "message", str("SMS body text")),
                "to", "message"));
        t.put(fn("list_real_calls",
                "Fetch REAL inbound/outbound call logs, durations, AI summaries, and transcripts from Vapi or Twilio, optionally syncing callers to CRM.",
                props("provider", str("Optional: vapi or twilio"),
                        "sync_to_crm", str("true or false — sync caller phone numbers into CRM")),
                (String[]) null));
        t.put(fn("send_real_email",
                "Send a REAL email via Resend or SendGrid.",
                props("to", str("Recipient email"),
                        "subject", str("Email subject"),
                        "body", str("Plain text email body")),
                "to", "subject", "body"));
        t.put(fn("run_real_webhook",
                "Execute a REAL live HTTPS request / webhook (Zapier, Make, n8n, Slack, Discord, or custom API).",
                props("url", str("Target HTTPS URL (or empty to use saved WEBHOOK_URL)"),
                        "method", str("HTTP method: POST, GET, PUT, PATCH"),
                        "body", str("JSON or text request body"),
                        "auth_header", str("Optional Authorization header")),
                (String[]) null));
        t.put(fn("upload_real_file",
                "Upload a REAL file or text artifact to GitHub (Contents API), Cloudinary, or a custom multipart HTTPS endpoint.",
                props("target", str("github, cloudinary, or multipart"),
                        "owner", str("GitHub repo owner (for target=github)"),
                        "repo", str("GitHub repo name (for target=github)"),
                        "path", str("Repo file path (for target=github)"),
                        "content", str("Text content to upload (if not providing file_path)"),
                        "file_path", str("Optional local file path on device"),
                        "endpoint_url", str("Optional custom upload URL for multipart")),
                "target"));
        t.put(fn("download_real_file",
                "Download a REAL file from GitHub (public or private using saved GITHUB_TOKEN) or any HTTPS URL to local storage.",
                props("url", str("HTTPS download URL (including github.com release/raw/file links)"),
                        "filename", str("Optional output filename")),
                "url"));
        t.put(fn("run_business_swarm",
                "Launch the 6-agent Business Automation Swarm (Operations, Sales, Support, Finance, Marketing, Research).",
                props("goal", str("The business automation goal to execute"),
                        "template", str("Optional template: lead_pipeline, weekly_ops, invoice_collections, launch_campaign, or custom_goal")),
                "goal"));
        t.put(fn("swarm_status",
                "Check the status and executive summary of the latest or specified Business Automation Swarm run, or list recent runs.",
                props("run_id", str("Optional run id; empty for the latest run"), "list", Tools.bool("True to list recent runs and their statuses instead")),
                (String[]) null));

    }

    String run(String name, JSONObject args) throws Exception {
        switch (name) {
            case "list_real_connections":
                return biz.listConnectionsSummary();
            case "check_bank_balance":
                return recordLive("Bank Balance", biz.checkBankBalance(args.optString("provider", "")));
            case "stripe_payment_link": {
                long cents = 0;
                try { cents = Long.parseLong(args.optString("amount_cents", "0").trim()); } catch (Exception ignored) { }
                return recordLive("Stripe Payment Link", biz.stripeCreatePaymentLink(
                        args.optString("product_name", "Invoice"), cents, args.optString("currency", "usd")));
            }
            case "crm_list_customers": {
                List<RealBusinessConnectors.Customer> list = biz.crm().loadAll();
                if (list.isEmpty()) return "CRM has 0 real customers. Use crm_sync_customers (Stripe/HubSpot) or crm_add_customer to add real customers.";
                StringBuilder sb = new StringBuilder("Real CRM Customers (" + list.size() + "):\n");
                for (RealBusinessConnectors.Customer c : list) {
                    sb.append("- ").append(c.name).append(" | ").append(c.email)
                            .append(c.phone.isEmpty() ? "" : " | " + c.phone)
                            .append(c.company.isEmpty() ? "" : " | " + c.company)
                            .append(" [").append(c.source).append("]\n");
                }
                return sb.toString().trim();
            }
            case "crm_add_customer":
                return recordLive("CRM Add Customer", biz.addRealCustomer(
                        args.optString("name", ""), args.optString("email", ""),
                        args.optString("phone", ""), args.optString("company", ""), true));
            case "crm_sync_customers": {
                String p = args.optString("provider", "all").trim().toLowerCase(Locale.ROOT);
                if ("stripe".equals(p)) return recordLive("Sync Stripe CRM", biz.syncStripeCustomers());
                if ("hubspot".equals(p)) return recordLive("Sync HubSpot CRM", biz.syncHubSpotContacts());
                StringBuilder sb = new StringBuilder();
                if (biz.isStripeConnected()) sb.append(recordLive("Sync Stripe CRM", biz.syncStripeCustomers())).append("\n\n");
                if (biz.isHubSpotConnected()) sb.append(recordLive("Sync HubSpot CRM", biz.syncHubSpotContacts())).append("\n\n");
                if (sb.length() == 0) {
                    return "NOT_CONNECTED: Connect STRIPE_SECRET_KEY or HUBSPOT_ACCESS_TOKEN in Orch -> Connections to sync live CRM customers.";
                }
                return sb.toString().trim();
            }
            case "place_real_call": {
                String to = args.optString("to", "");
                if (approval != null && !approval.request("voip_call", "Place Real Phone Call", "Call " + to + " via Vapi/Twilio?", args.optString("message", ""))) return "User denied placing call to " + to + ".";
                return recordLive("Real Phone Call", biz.placeRealCall(to, args.optString("message", ""), args.optString("provider", "")));
            }
            case "send_real_sms": {
                String to = args.optString("to", "");
                if (approval != null && !approval.request("sms_send", "Send Real SMS", "Send SMS to " + to + " via Twilio?", args.optString("message", ""))) return "User denied sending SMS to " + to + ".";
                return recordLive("Real SMS", biz.twilioSendSms(to, args.optString("message", "")));
            }
            case "list_real_calls":
                return recordLive("Real Call Logs", biz.listRealCalls(
                        args.optString("provider", ""), "true".equalsIgnoreCase(args.optString("sync_to_crm", "false"))));
            case "send_real_email": {
                String to = args.optString("to", ""), subj = args.optString("subject", "");
                if (approval != null && !approval.request("email_send", "Send Real Email", "Send email to " + to + "?", "Subject: " + subj)) return "User denied sending email to " + to + ".";
                return recordLive("Real Email", biz.sendEmail(to, subj, args.optString("body", "")));
            }
            case "run_real_webhook": {
                String u = args.optString("url", ""), m = args.optString("method", "POST");
                if (!"GET".equalsIgnoreCase(m) && approval != null && !approval.request("webhook_write", "Run Live Webhook", "Send " + m + " request to " + (u.isEmpty() ? "saved WEBHOOK_URL" : u) + "?", "")) return "User denied webhook execution.";
                return recordLive("Real Webhook", biz.runWebhook(u, m, args.optString("body", "{}"), args.optString("auth_header", "")));
            }
            case "upload_real_file": {
                String target = args.optString("target", "github").trim().toLowerCase(Locale.ROOT);
                String content = args.optString("content", "");
                String fp = args.optString("file_path", "").trim();
                if ("github".equals(target)) {
                    byte[] bytes;
                    if (!fp.isEmpty() && new File(fp).isFile()) {
                        bytes = java.nio.file.Files.readAllBytes(new File(fp).toPath());
                    } else {
                        bytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    }
                    return recordLive("GitHub Upload", biz.uploadGitHub(
                            args.optString("owner", ""), args.optString("repo", ""),
                            args.optString("path", "callvars_upload.txt"), bytes, "Upload from CallVarsAI214"));
                }
                File f;
                if (!fp.isEmpty() && new File(fp).isFile()) {
                    f = new File(fp);
                } else {
                    File dir = new File(a.getCacheDir(), "exports");
                    if (!dir.isDirectory()) dir.mkdirs();
                    f = new File(dir, "upload_" + System.currentTimeMillis() + ".txt");
                    try (java.io.FileOutputStream fos = new java.io.FileOutputStream(f)) {
                        fos.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                }
                if ("cloudinary".equals(target)) return recordLive("Cloudinary Upload", biz.uploadCloudinary(f));
                return recordLive("Multipart Upload", biz.uploadMultipart(args.optString("endpoint_url", ""), "", f, "file"));
            }
            case "download_real_file": {
                File dir = new File(a.getCacheDir(), "exports");
                return recordLive("Real Download", biz.downloadFile(
                        args.optString("url", ""), dir, args.optString("filename", "")));
            }
            case "run_business_swarm": {
                String goal = args.optString("goal", "").trim();
                String tpl = args.optString("template", SwarmModels.TEMPLATE_CUSTOM);
                SwarmModels.SwarmRun r = SwarmModels.createRun(tpl, goal);
                selectedRun = r;
                store.save(r);
                engine.executeSync(r);
                store.save(r);
                a.runOnUiThread(this::refreshUi);
                return "Swarm run " + r.id + " (" + r.status + ", " + r.completedCount() + "/" + r.tasks.size()
                        + " agents completed):\n\n" + r.executiveSummary;
            }
            case "swarm_status": {
                if (args.optBoolean("list", false)) return run("list_swarm_runs", args);
                String id = args.optString("run_id", "").trim();
                SwarmModels.SwarmRun r = id.isEmpty() ? selectedRun : store.findById(id);
                if (r == null) {
                    List<SwarmModels.SwarmRun> all = store.loadAll();
                    if (!all.isEmpty()) r = all.get(0);
                }
                if (r == null) return "No business automation swarm runs yet.";
                return "Run " + r.id + " (" + r.title + ") \u2014 " + r.status + " (" + r.completedCount() + "/" + r.tasks.size()
                        + " agents).\n" + (r.executiveSummary == null || r.executiveSummary.isEmpty()
                        ? "Still in progress." : r.executiveSummary);
            }
            case "list_swarm_runs": {
                List<SwarmModels.SwarmRun> all = store.loadAll();
                if (all.isEmpty()) return "No saved business automation swarm runs yet.";
                StringBuilder sb = new StringBuilder();
                int n = Math.min(all.size(), 10);
                for (int i = 0; i < n; i++) {
                    SwarmModels.SwarmRun r = all.get(i);
                    sb.append("- ").append(r.id).append(": ").append(r.title).append(" [").append(r.status).append("] ")
                            .append(r.completedCount()).append("/").append(r.tasks.size()).append(" agents\n");
                }
                return sb.toString().trim();
            }
            default:
                return null;
        }
    }

    private String recordLive(String label, RealBusinessConnectors.Result r) {
        OrchestratorGuard.LiveOrchestratorState orch = OrchestratorGuard.LiveOrchestratorState.get();
        if (r.ok) {
            orch.botCompleted("\u26A1 " + label, "HTTP " + r.httpCode, r.summary, 1, 1);
            orch.finish(label + " OK (HTTP " + r.httpCode + ")", true);
        } else {
            orch.botFailed("\u26A1 " + label, r.summary, 0, 1);
            orch.finish(label + (r.connected ? " HTTP " + r.httpCode : " NOT_CONNECTED"), false);
        }
        a.runOnUiThread(this::refreshUi);
        return r.formatted();
    }

    String intercept(String heard) {
        if (heard == null) return null;
        String h = heard.toLowerCase(Locale.ROOT).trim();
        if (h.matches(".*\\b(open|show)\\b.*\\b(api hub|apis|api keys|llm gateway|openrouter|litellm)\\b.*")) {
            page(1);
            return "Opening the 34-Provider API Hub & LLM Gateway.";
        }
        if (h.matches(".*\\b(open|show)\\b.*\\b(crm|customers|contacts)\\b.*")) {
            page(2);
            return "Opening your Real CRM.";
        }
        if (h.matches(".*\\b(open|show)\\b.*\\b(dialer|answering|call log|calls)\\b.*")) {
            page(3);
            return "Opening the Real Dialer and AI Answering Service.";
        }
        if (h.matches(".*\\b(open|show)\\b.*\\b(download|downloads|upload|uploads|webhook|flow|flows)\\b.*")) {
            page(4);
            return "Opening Live Flows, Uploads, and Real Downloads.";
        }
        if (h.matches(".*\\b(open|show)\\b.*\\b(connections|connectors|bank|checking|plaid|mercury|stripe)\\b.*")) {
            page(0);
            return "Opening Real Business Connections.";
        }
        if (h.matches(".*\\b(open|show)\\b.*\\b(orchestrator|agent swarm|business swarm|business automation|swarm)\\b.*")) {
            page(5);
            return "Opening the Business Agent Swarm Orchestrator.";
        }
        if (h.matches(".*\\b(run|start|launch|execute|automate)\\b.*\\b(swarm|orchestrator|business automation|lead pipeline|weekly ops|invoice|campaign)\\b.*")) {
            SwarmModels.WorkflowTemplate tpl = SwarmModels.findTemplate(h);
            SwarmModels.SwarmRun r = launch(tpl != null ? tpl.id : SwarmModels.TEMPLATE_CUSTOM, heard);
            page(5);
            return "Started the Business Agent Swarm for " + r.title + ". Watch live progress in the Orchestrator.";
        }
        return null;
    }

    String promptNote() {
        return " REAL BUSINESS AUTOMATION TOOLS (v4.6 — NEVER say 'nothing is real'): "
                + "You have live HTTPS tools: list_real_connections, check_bank_balance (Plaid/Mercury/Stripe), stripe_payment_link, "
                + "crm_list_customers, crm_add_customer, crm_sync_customers (Stripe/HubSpot), "
                + "place_real_call (Vapi AI / Twilio), send_real_sms (Twilio), list_real_calls (live transcripts & CRM sync), "
                + "send_real_email (Resend/SendGrid), run_real_webhook (Zapier/Make/n8n/Slack), "
                + "upload_real_file (GitHub/Cloudinary/multipart), and download_real_file (GitHub & HTTPS streaming download). "
                + "Always invoke the real tool directly. If a tool returns NOT_CONNECTED, tell the user the exact key to add in Orch -> Connections.";
    }

    void release() {
        engine.shutdown();
        bizUi.release();
        a.runOnUiThread(() -> {
            if (pageDlg != null && pageDlg.isShowing()) {
                try { pageDlg.dismiss(); } catch (Exception ignored) { }
            }
            pageDlg = null;
        });
    }
}
