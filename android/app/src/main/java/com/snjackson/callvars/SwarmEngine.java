package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Multi-agent DAG coordinator for Business Automation.
 * Decomposes goals into specialized agent tasks, runs independent agents concurrently,
 * passes upstream artifacts to downstream dependents, supports pause/resume/cancel/retry,
 * and synthesizes an executive summary. Works both with an online/offline LLM and with
 * a deterministic local automation playbook fallback when no AI key is configured.
 */
final class SwarmEngine {

    /** Bridge to any LLM backend (AiClient in production, mocks in unit tests). */
    interface LlmBridge {
        boolean isAvailable();
        String complete(String systemPrompt, String userPrompt) throws Exception;
    }

    interface Listener {
        void onRunUpdated(SwarmModels.SwarmRun run);
    }

    private final LlmBridge llm;
    private final Listener listener;
    private final ExecutorService coordinatorExec = Executors.newSingleThreadExecutor();
    private final ExecutorService agentPool;
    private final Map<String, RunControl> controls = new ConcurrentHashMap<>();
    private volatile boolean shutDown;

    private static final class RunControl {
        final AtomicBoolean paused = new AtomicBoolean(false);
        final AtomicBoolean canceled = new AtomicBoolean(false);
        final List<Future<?>> activeFutures = new ArrayList<>();
    }

    SwarmEngine(LlmBridge llm, Listener listener) {
        this(llm, listener, 3);
    }

    SwarmEngine(LlmBridge llm, Listener listener, int maxConcurrency) {
        this.llm = llm;
        this.listener = listener;
        this.agentPool = Executors.newFixedThreadPool(Math.max(1, Math.min(maxConcurrency, 6)));
    }

    /** Starts or resumes a swarm run asynchronously on the coordinator thread. */
    Future<?> startAsync(SwarmModels.SwarmRun run) {
        if (shutDown) throw new IllegalStateException("SwarmEngine has been shut down.");
        RunControl ctrl = controls.computeIfAbsent(run.id, k -> new RunControl());
        ctrl.canceled.set(false);
        ctrl.paused.set(false);
        return coordinatorExec.submit(() -> executeSync(run, ctrl));
    }

    /** Runs a swarm synchronously (useful for unit tests and AI tool calls). */
    void executeSync(SwarmModels.SwarmRun run) {
        RunControl ctrl = controls.computeIfAbsent(run.id, k -> new RunControl());
        ctrl.canceled.set(false);
        ctrl.paused.set(false);
        executeSync(run, ctrl);
    }

    void pause(String runId) {
        RunControl ctrl = controls.get(runId);
        if (ctrl != null) ctrl.paused.set(true);
    }

    void resume(SwarmModels.SwarmRun run) {
        RunControl ctrl = controls.computeIfAbsent(run.id, k -> new RunControl());
        ctrl.paused.set(false);
        if (run.status == SwarmModels.RunStatus.PAUSED) {
            startAsync(run);
        }
    }

    void cancel(String runId) {
        RunControl ctrl = controls.get(runId);
        if (ctrl == null) return;
        ctrl.canceled.set(true);
        ctrl.paused.set(false);
        synchronized (ctrl.activeFutures) {
            for (Future<?> f : ctrl.activeFutures) f.cancel(true);
            ctrl.activeFutures.clear();
        }
    }

    /** Resets FAILED and CANCELED tasks back to PENDING so the run can be retried cleanly. */
    void retryFailed(SwarmModels.SwarmRun run) {
        synchronized (run) {
            for (SwarmModels.SwarmTask t : run.tasks) {
                if (t.status == SwarmModels.TaskStatus.FAILED || t.status == SwarmModels.TaskStatus.CANCELED) {
                    t.status = SwarmModels.TaskStatus.PENDING;
                    t.error = "";
                }
            }
            run.status = SwarmModels.RunStatus.PENDING;
            run.log("Coordinator: retrying failed/canceled tasks.");
        }
        notifyUpdate(run);
        startAsync(run);
    }

    void shutdown() {
        shutDown = true;
        for (String id : controls.keySet()) cancel(id);
        coordinatorExec.shutdownNow();
        agentPool.shutdownNow();
    }

    private void executeSync(SwarmModels.SwarmRun run, RunControl ctrl) {
        synchronized (run) {
            run.status = SwarmModels.RunStatus.RUNNING;
            run.log("Coordinator: started swarm for goal: " + run.goal);
        }
        OrchestratorGuard.LiveOrchestratorState.get().startRun(run.title, run.tasks.size());
        notifyUpdate(run);

        // 1. Decompose custom goals if no tasks exist yet.
        if (run.tasks.isEmpty()) {
            List<SwarmModels.SwarmTask> plan = decomposeGoal(run);
            synchronized (run) {
                run.tasks.addAll(plan);
                run.log("Coordinator: planned " + plan.size() + " agent tasks.");
            }
            notifyUpdate(run);
        }

        // 2. Execute DAG waves until all tasks are terminal, paused, or canceled.
        while (!shutDown) {
            if (ctrl.canceled.get()) {
                synchronized (run) {
                    for (SwarmModels.SwarmTask t : run.tasks) {
                        if (t.status == SwarmModels.TaskStatus.PENDING || t.status == SwarmModels.TaskStatus.RUNNING) {
                            t.status = SwarmModels.TaskStatus.CANCELED;
                        }
                    }
                    run.status = SwarmModels.RunStatus.CANCELED;
                    run.log("Coordinator: run canceled by user.");
                }
                OrchestratorGuard.LiveOrchestratorState.get().stop("Swarm canceled by user");
                notifyUpdate(run);
                return;
            }
            if (ctrl.paused.get()) {
                synchronized (run) {
                    run.status = SwarmModels.RunStatus.PAUSED;
                    run.log("Coordinator: run paused.");
                }
                notifyUpdate(run);
                return;
            }

            List<SwarmModels.SwarmTask> ready = findReadyTasksAndFailBlocked(run);
            if (ready.isEmpty()) {
                break;
            }

            // Dispatch this wave concurrently across the agent pool.
            List<Future<?>> waveFutures = new ArrayList<>();
            for (SwarmModels.SwarmTask task : ready) {
                synchronized (run) {
                    task.status = SwarmModels.TaskStatus.RUNNING;
                    task.startedAt = System.currentTimeMillis();
                    task.attempts++;
                    run.log(task.role.icon + " " + task.role.label + " started: " + task.title);
                }
                OrchestratorGuard.LiveOrchestratorState.get().botStarted(
                        run.title, task.role.icon + " " + task.role.label, task.title,
                        run.completedCount(), run.tasks.size());
                notifyUpdate(run);

                Future<?> f = agentPool.submit(() -> runSingleTask(run, task, ctrl));
                waveFutures.add(f);
            }
            synchronized (ctrl.activeFutures) {
                ctrl.activeFutures.addAll(waveFutures);
            }
            for (Future<?> f : waveFutures) {
                try {
                    f.get();
                } catch (Exception ignored) {
                }
            }
            synchronized (ctrl.activeFutures) {
                ctrl.activeFutures.removeAll(waveFutures);
            }
        }

        // 3. Finalize status & synthesize executive summary.
        if (ctrl.canceled.get()) {
            synchronized (run) {
                for (SwarmModels.SwarmTask t : run.tasks) {
                    if (t.status == SwarmModels.TaskStatus.PENDING || t.status == SwarmModels.TaskStatus.RUNNING) {
                        t.status = SwarmModels.TaskStatus.CANCELED;
                    }
                }
                run.status = SwarmModels.RunStatus.CANCELED;
                run.log("Coordinator: run canceled.");
            }
            notifyUpdate(run);
            return;
        }

        boolean anyFailed = false;
        boolean anyPending = false;
        synchronized (run) {
            for (SwarmModels.SwarmTask t : run.tasks) {
                if (t.status == SwarmModels.TaskStatus.FAILED) anyFailed = true;
                if (t.status == SwarmModels.TaskStatus.PENDING) {
                    t.status = SwarmModels.TaskStatus.FAILED;
                    t.error = "Blocked by unmet or cyclic dependency.";
                    anyFailed = true;
                    anyPending = true;
                }
            }
        }
        if (anyPending) {
            synchronized (run) { run.log("Coordinator: unresolved task dependencies detected."); }
        }

        String summary = synthesizeSummary(run);
        synchronized (run) {
            run.executiveSummary = summary;
            run.status = anyFailed ? SwarmModels.RunStatus.FAILED : SwarmModels.RunStatus.COMPLETED;
            run.log("Coordinator: finished (" + run.completedCount() + "/" + run.tasks.size() + " completed).");
        }
        OrchestratorGuard.LiveOrchestratorState.get().finish(
                run.title + " (" + run.completedCount() + "/" + run.tasks.size() + " agents done)", !anyFailed);
        notifyUpdate(run);
    }

    private List<SwarmModels.SwarmTask> findReadyTasksAndFailBlocked(SwarmModels.SwarmRun run) {
        List<SwarmModels.SwarmTask> ready = new ArrayList<>();
        synchronized (run) {
            Map<String, SwarmModels.SwarmTask> byId = new HashMap<>();
            for (SwarmModels.SwarmTask t : run.tasks) byId.put(t.id, t);

            boolean changed;
            do {
                changed = false;
                for (SwarmModels.SwarmTask t : run.tasks) {
                    if (t.status != SwarmModels.TaskStatus.PENDING) continue;
                    for (String depId : t.dependsOn) {
                        SwarmModels.SwarmTask dep = byId.get(depId);
                        if (dep != null && (dep.status == SwarmModels.TaskStatus.FAILED || dep.status == SwarmModels.TaskStatus.CANCELED)) {
                            t.status = SwarmModels.TaskStatus.FAILED;
                            t.error = "Upstream dependency '" + dep.title + "' did not complete.";
                            t.finishedAt = System.currentTimeMillis();
                            run.log("Skipped '" + t.title + "' because '" + dep.title + "' failed.");
                            changed = true;
                            break;
                        }
                    }
                }
            } while (changed);

            for (SwarmModels.SwarmTask t : run.tasks) {
                if (t.status != SwarmModels.TaskStatus.PENDING) continue;
                boolean allMet = true;
                for (String depId : t.dependsOn) {
                    SwarmModels.SwarmTask dep = byId.get(depId);
                    if (dep != null && dep.status != SwarmModels.TaskStatus.COMPLETED) {
                        allMet = false;
                        break;
                    }
                }
                if (allMet) ready.add(t);
            }
        }
        return ready;
    }

    private void runSingleTask(SwarmModels.SwarmRun run, SwarmModels.SwarmTask task, RunControl ctrl) {
        if (ctrl.canceled.get() || Thread.currentThread().isInterrupted()) {
            synchronized (run) {
                task.status = SwarmModels.TaskStatus.CANCELED;
                task.finishedAt = System.currentTimeMillis();
            }
            notifyUpdate(run);
            return;
        }
        try {
            String upstreamContext = buildUpstreamContext(run, task);
            String result;
            boolean aiOk = llm != null && llm.isAvailable();
            if (aiOk) {
                String prompt = "Business Goal: " + run.goal + "\n\n"
                        + "Your Assigned Task: " + task.title + "\n"
                        + "Instructions: " + task.description + "\n"
                        + (upstreamContext.isEmpty() ? "" : "\nUpstream Agent Outputs:\n" + upstreamContext)
                        + "\nProvide a concise, structured deliverable with concrete next steps, templates, or metrics.";
                result = llm.complete(task.role.systemPrompt, prompt);
                if (result == null || result.trim().isEmpty()) {
                    result = localAgentFallback(run.goal, task, upstreamContext);
                } else {
                    synchronized (run) { run.usedAi = true; }
                }
            } else {
                result = localAgentFallback(run.goal, task, upstreamContext);
            }
            synchronized (run) {
                task.output = result.trim();
                task.error = "";
                task.status = SwarmModels.TaskStatus.COMPLETED;
                task.finishedAt = System.currentTimeMillis();
                run.log(task.role.icon + " " + task.role.label + " completed: " + task.title);
            }
            String firstLine = task.output == null ? "" : task.output.split("\\n")[0].trim();
            OrchestratorGuard.LiveOrchestratorState.get().botCompleted(
                    task.role.icon + " " + task.role.label, task.title,
                    firstLine, run.completedCount(), run.tasks.size());
        } catch (Exception e) {
            synchronized (run) {
                if (ctrl.canceled.get() || e instanceof InterruptedException) {
                    task.status = SwarmModels.TaskStatus.CANCELED;
                } else {
                    task.status = SwarmModels.TaskStatus.FAILED;
                    task.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    run.log(task.role.icon + " " + task.role.label + " failed: " + task.error);
                    OrchestratorGuard.LiveOrchestratorState.get().botFailed(
                            task.role.icon + " " + task.role.label, task.error,
                            run.completedCount(), run.tasks.size());
                }
                task.finishedAt = System.currentTimeMillis();
            }
        }
        notifyUpdate(run);
    }

    private String buildUpstreamContext(SwarmModels.SwarmRun run, SwarmModels.SwarmTask task) {
        if (task.dependsOn.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        synchronized (run) {
            for (String depId : task.dependsOn) {
                for (SwarmModels.SwarmTask other : run.tasks) {
                    if (depId.equals(other.id) && other.output != null && !other.output.isEmpty()) {
                        String snippet = other.output.length() > 1400 ? other.output.substring(0, 1400) + "\u2026" : other.output;
                        sb.append("--- ").append(other.role.label).append(" (").append(other.title).append(") ---\n")
                                .append(snippet).append("\n\n");
                    }
                }
            }
        }
        return sb.toString().trim();
    }

    /** Decomposes a custom goal into a valid DAG of SwarmTasks (AI JSON when available, deterministic fallback otherwise). */
    List<SwarmModels.SwarmTask> decomposeGoal(SwarmModels.SwarmRun run) {
        if (llm != null && llm.isAvailable()) {
            try {
                String sys = "You are a Business Automation Swarm Coordinator. Break the user's business goal into 4 to 6 "
                        + "specialized agent tasks with dependencies so independent tasks run in parallel and a final OPERATIONS "
                        + "task synthesizes the rollout. Respond ONLY with a JSON array of objects with fields: "
                        + "id (\"t1\",\"t2\"...), title, description, role (one of OPERATIONS, SALES, SUPPORT, FINANCE, MARKETING, RESEARCH), "
                        + "depends_on (array of task ids).";
                String raw = llm.complete(sys, "Business Goal: " + run.goal);
                List<SwarmModels.SwarmTask> parsed = parseDecomposedTasks(raw);
                if (!parsed.isEmpty()) {
                    synchronized (run) { run.usedAi = true; }
                    return parsed;
                }
            } catch (Exception e) {
                synchronized (run) {
                    run.log("Coordinator: AI planning fallback (" + e.getMessage() + "), using deterministic planner.");
                }
            }
        }
        return SwarmModels.decomposeDeterministically(run.goal);
    }

    /** Parses an LLM JSON array into a validated, cycle-free task list. */
    static List<SwarmModels.SwarmTask> parseDecomposedTasks(String raw) {
        List<SwarmModels.SwarmTask> out = new ArrayList<>();
        if (raw == null) return out;
        int start = raw.indexOf('[');
        int end = raw.lastIndexOf(']');
        if (start < 0 || end <= start) return out;
        try {
            JSONArray arr = new JSONArray(raw.substring(start, end + 1));
            Set<String> seenIds = new HashSet<>();
            for (int i = 0; i < arr.length() && i < 8; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "t" + (i + 1)).trim();
                if (id.isEmpty() || seenIds.contains(id)) id = "t" + (i + 1);
                seenIds.add(id);
                String title = o.optString("title", "Agent Task " + (i + 1)).trim();
                String desc = o.optString("description", title).trim();
                SwarmModels.AgentRole role = SwarmModels.AgentRole.parse(o.optString("role", "OPERATIONS"));
                SwarmModels.SwarmTask t = new SwarmModels.SwarmTask(id, title, desc, role);
                JSONArray deps = o.optJSONArray("depends_on");
                if (deps != null) {
                    for (int j = 0; j < deps.length(); j++) {
                        String d = deps.optString(j, "").trim();
                        if (!d.isEmpty() && !d.equals(id)) t.dependsOn.add(d);
                    }
                }
                out.add(t);
            }
            Set<String> validSoFar = new HashSet<>();
            for (SwarmModels.SwarmTask t : out) {
                t.dependsOn.removeIf(d -> !validSoFar.contains(d));
                validSoFar.add(t.id);
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
        return out;
    }

    private String synthesizeSummary(SwarmModels.SwarmRun run) {
        StringBuilder combined = new StringBuilder();
        synchronized (run) {
            for (SwarmModels.SwarmTask t : run.tasks) {
                if (t.status == SwarmModels.TaskStatus.COMPLETED && t.output != null && !t.output.isEmpty()) {
                    String clip = t.output.length() > 900 ? t.output.substring(0, 900) + "\u2026" : t.output;
                    combined.append("- ").append(t.role.label).append(" (").append(t.title).append("): ")
                            .append(clip).append("\n\n");
                }
            }
        }
        if (combined.length() == 0) {
            return "No agent deliverables completed. Review task errors and tap Retry Failed.";
        }
        if (llm != null && llm.isAvailable()) {
            try {
                String sys = "You are the Chief of Staff synthesizing a multi-agent business automation run. "
                        + "Write a crisp executive summary (max 6 bullet points) highlighting key deliverables, "
                        + "immediate next actions, and KPIs to monitor.";
                String s = llm.complete(sys, "Goal: " + run.goal + "\n\nAgent Deliverables:\n" + combined);
                if (s != null && !s.trim().isEmpty()) {
                    synchronized (run) { run.usedAi = true; }
                    return s.trim();
                }
            } catch (Exception ignored) {
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Executive Rollup for \"").append(run.title).append("\":\n");
        synchronized (run) {
            sb.append("\u2022 Completed ").append(run.completedCount()).append(" of ").append(run.tasks.size()).append(" specialized agents.\n");
            for (SwarmModels.SwarmTask t : run.tasks) {
                String firstLine = t.output == null ? "" : t.output.split("\\n")[0].trim();
                if (firstLine.length() > 110) firstLine = firstLine.substring(0, 110) + "\u2026";
                sb.append("\u2022 ").append(t.role.icon).append(" ").append(t.role.label).append(" [")
                        .append(t.status.name().toLowerCase(Locale.ROOT)).append("]: ")
                        .append(firstLine.isEmpty() ? t.title : firstLine).append("\n");
            }
        }
        sb.append("\u2022 Next Step: Connect your live API keys in Orch -> Connections (Plaid, Mercury, Stripe, HubSpot, Twilio, Vapi, Resend, Webhook, GitHub) to execute real banking, CRM, calling, email, and upload actions.");
        return sb.toString().trim();
    }

    /** Structured, actionable local automation playbook when no API key is configured or offline. */
    static String localAgentFallback(String goal, SwarmModels.SwarmTask task, String upstreamContext) {
        String g = goal == null || goal.isEmpty() ? "your business workflow" : goal;
        switch (task.role) {
            case RESEARCH:
                return "ICP & Market Brief (" + task.title + ")\n"
                        + "1. Target Segment: Focus on high-intent buyers directly impacted by: " + g + "\n"
                        + "2. Qualification Scorecard: Need (1-5), Budget Fit (1-5), Urgency (1-5), Decision Authority (1-5).\n"
                        + "3. Positioning Angle: Lead with measurable time saved, reliability, and clear ROI within 30 days.\n"
                        + "4. Key Risk to Validate: Confirm pricing sensitivity and top 2 competitor alternatives before scaling spend.";
            case SALES:
                return "Sales Outreach Playbook (" + task.title + ")\n"
                        + "\u2022 Day 1 (Intro Email/DM): Reference buyer pain point tied to \"" + g + "\" + 1 clear outcome + soft CTA.\n"
                        + "\u2022 Day 3 (Value Follow-Up): Share a 3-bullet mini case study or quick ROI estimate.\n"
                        + "\u2022 Day 7 (Objection Check): Address timing/budget friction with a low-risk pilot option.\n"
                        + "\u2022 Day 12 (Breakup): Polite close-the-loop note keeping the door open for next quarter.\n"
                        + "\u2022 Qualification Gate: Move to Proposal only when pain, budget range, and target date are confirmed.";
            case MARKETING:
                return "Marketing & Content Kit (" + task.title + ")\n"
                        + "\u2022 Core Hook: Solve the core bottleneck behind \"" + g + "\" without adding manual busywork.\n"
                        + "\u2022 Channel Mix: 1 announcement email, 3 short-form social posts (Problem -> Proof -> Offer), 1 FAQ carousel.\n"
                        + "\u2022 Landing CTA: Single focused action (Book a 15-min walkthrough / Claim launch offer).\n"
                        + "\u2022 Tracking: Tag every link with UTM campaign parameters to measure lead-to-close conversion.";
            case FINANCE:
                return "Finance & Invoicing Controls (" + task.title + ")\n"
                        + "\u2022 Billing Cadence: Issue invoices immediately upon milestone/delivery with one-click payment link.\n"
                        + "\u2022 Automated Reminders: Friendly nudge at +7 days, firm follow-up at +14 days, escalation review at +30 days.\n"
                        + "\u2022 Margin Guardrail: Track gross margin, customer acquisition cost (CAC), and Days Sales Outstanding (DSO) weekly.\n"
                        + "\u2022 Approval Gate: Require owner sign-off before issuing credits, refunds, or net-60 terms.";
            case SUPPORT:
                return "Support & Inbox Triage SOP (" + task.title + ")\n"
                        + "\u2022 Priority Tiers: P1 Billing/Outage (<1h SLA), P2 Active Order/Onboarding (<4h), P3 General Inquiry (<24h).\n"
                        + "\u2022 Auto-Triage Rules: Tag incoming messages by Billing, Onboarding, Feature, or Escalation.\n"
                        + "\u2022 Retention Macro: Acknowledge issue immediately, state exact next step + timestamp, confirm resolution.\n"
                        + "\u2022 Knowledge Loop: Convert any question asked 3+ times into a public FAQ entry.";
            case OPERATIONS:
            default:
                return "Operations Rollout & KPI Checklist (" + task.title + ")\n"
                        + "1. Owners & Cadence: Assign 1 owner per workflow stage; run a 15-minute Monday KPI review.\n"
                        + "2. Core KPIs: Lead response time, conversion rate, on-time delivery, support SLA %, and weekly net cash flow.\n"
                        + "3. Automation Handoffs: Trigger CRM updates, invoice generation, and support alerts automatically at each stage.\n"
                        + "4. Weekly Audit: Review bottlenecks from upstream agents"
                        + (upstreamContext == null || upstreamContext.isEmpty() ? "." : " and close all open action items.");
        }
    }

    private void notifyUpdate(SwarmModels.SwarmRun run) {
        if (listener != null) {
            try { listener.onRunUpdated(run); } catch (Exception ignored) { }
        }
    }
}
