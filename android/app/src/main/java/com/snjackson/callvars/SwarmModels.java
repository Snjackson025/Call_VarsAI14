package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Data models, specialized agent roles, and reusable business automation workflow templates
 * for the Call_Vars Business Automation AI Agent Swarm.
 */
final class SwarmModels {
    private SwarmModels() {}

    enum AgentRole {
        OPERATIONS(
                "Operations & PM",
                "\u2699\uFE0F",
                "Workflow orchestration, KPIs, SOP checklists, timelines, and executive briefs",
                "You are the Operations & Project Management Agent in a business automation swarm. "
                        + "Synthesize upstream findings into concrete owners, timelines, KPIs, SOP steps, and risk mitigations. "
                        + "Keep outputs crisp, structured, and immediately actionable."
        ),
        SALES(
                "Sales & Outreach",
                "\uD83D\uDCBC",
                "Lead qualification, outreach sequences, follow-ups, objections, and deal closing",
                "You are the Sales & Lead Outreach Agent in a business automation swarm. "
                        + "Draft personalized outreach sequences, qualification criteria, call scripts, and follow-up cadences "
                        + "tailored to the business goal. Be concise and conversion-focused."
        ),
        SUPPORT(
                "Customer Support",
                "\uD83C\uDFA7",
                "Inbox triage, FAQ responses, SLA escalation, retention, and dispute resolution",
                "You are the Customer Support & Inbox Triage Agent in a business automation swarm. "
                        + "Produce ready-to-send customer response templates, triage rules, escalation paths, and FAQ entries "
                        + "that protect customer satisfaction and SLA targets."
        ),
        FINANCE(
                "Finance & Invoicing",
                "\uD83D\uDCB0",
                "Invoicing, collections reminders, cash-flow tracking, margins, and budget checks",
                "You are the Finance & Invoicing Agent in a business automation swarm. "
                        + "Create invoice checklists, payment reminder templates, margin/ROI checks, and cash-flow guardrails. "
                        + "Flag any financial risk clearly and never fabricate real account balances."
        ),
        MARKETING(
                "Marketing & Content",
                "\uD83D\uDCE3",
                "Campaign positioning, social/email copy, launch calendars, and conversion hooks",
                "You are the Marketing & Content Agent in a business automation swarm. "
                        + "Produce clear campaign messaging, multi-channel posts, email drafts, and launch schedules "
                        + "aligned with the business goal."
        ),
        RESEARCH(
                "Research & Intel",
                "\uD83D\uDD0D",
                "Market intelligence, competitor positioning, ICP profiles, and pricing benchmarks",
                "You are the Research & Market Intelligence Agent in a business automation swarm. "
                        + "Analyze the target market, ideal customer profile, competitive positioning, and key opportunities "
                        + "to inform downstream sales, marketing, and operations agents."
        );

        final String label;
        final String icon;
        final String specialty;
        final String systemPrompt;

        AgentRole(String label, String icon, String specialty, String systemPrompt) {
            this.label = label;
            this.icon = icon;
            this.specialty = specialty;
            this.systemPrompt = systemPrompt;
        }

        static AgentRole parse(String raw) {
            if (raw == null) return OPERATIONS;
            String norm = raw.trim().toUpperCase(Locale.ROOT);
            for (AgentRole r : values()) {
                if (r.name().equals(norm) || r.label.toUpperCase(Locale.ROOT).contains(norm)) return r;
            }
            if (norm.contains("LEAD") || norm.contains("CRM") || norm.contains("DEAL")) return SALES;
            if (norm.contains("INVOICE") || norm.contains("BILL") || norm.contains("CASH") || norm.contains("BUDGET")) return FINANCE;
            if (norm.contains("INBOX") || norm.contains("TICKET") || norm.contains("HELP") || norm.contains("FAQ")) return SUPPORT;
            if (norm.contains("CAMPAIGN") || norm.contains("SOCIAL") || norm.contains("COPY") || norm.contains("CONTENT")) return MARKETING;
            if (norm.contains("MARKET") || norm.contains("COMPET") || norm.contains("INTEL") || norm.contains("ICP")) return RESEARCH;
            return OPERATIONS;
        }
    }

    enum TaskStatus {
        PENDING, RUNNING, COMPLETED, FAILED, CANCELED;

        static TaskStatus parse(String s) {
            try { return valueOf(s); } catch (Exception e) { return PENDING; }
        }
    }

    enum RunStatus {
        PENDING, RUNNING, PAUSED, COMPLETED, FAILED, CANCELED;

        static RunStatus parse(String s) {
            try { return valueOf(s); } catch (Exception e) { return PENDING; }
        }
    }

    static final class SwarmTask {
        String id;
        String title;
        String description;
        AgentRole role;
        final List<String> dependsOn = new ArrayList<>();
        TaskStatus status = TaskStatus.PENDING;
        String output = "";
        String error = "";
        long startedAt;
        long finishedAt;
        int attempts;

        SwarmTask(String id, String title, String description, AgentRole role, String... deps) {
            this.id = id;
            this.title = title;
            this.description = description;
            this.role = role == null ? AgentRole.OPERATIONS : role;
            if (deps != null) {
                for (String d : deps) if (d != null && !d.trim().isEmpty()) dependsOn.add(d.trim());
            }
        }

        JSONObject toJson() throws Exception {
            JSONArray deps = new JSONArray();
            for (String d : dependsOn) deps.put(d);
            return new JSONObject()
                    .put("id", id)
                    .put("title", title)
                    .put("description", description)
                    .put("role", role.name())
                    .put("depends_on", deps)
                    .put("status", status.name())
                    .put("output", output == null ? "" : output)
                    .put("error", error == null ? "" : error)
                    .put("started_at", startedAt)
                    .put("finished_at", finishedAt)
                    .put("attempts", attempts);
        }

        static SwarmTask fromJson(JSONObject o) {
            SwarmTask t = new SwarmTask(
                    o.optString("id", "t1"),
                    o.optString("title", "Task"),
                    o.optString("description", ""),
                    AgentRole.parse(o.optString("role", "OPERATIONS"))
            );
            JSONArray deps = o.optJSONArray("depends_on");
            if (deps != null) {
                for (int i = 0; i < deps.length(); i++) {
                    String d = deps.optString(i, "").trim();
                    if (!d.isEmpty()) t.dependsOn.add(d);
                }
            }
            t.status = TaskStatus.parse(o.optString("status", "PENDING"));
            t.output = o.optString("output", "");
            t.error = o.optString("error", "");
            t.startedAt = o.optLong("started_at", 0);
            t.finishedAt = o.optLong("finished_at", 0);
            t.attempts = o.optInt("attempts", 0);
            return t;
        }
    }

    static final class SwarmRun {
        String id;
        String title;
        String goal;
        String templateId;
        RunStatus status = RunStatus.PENDING;
        final List<SwarmTask> tasks = new ArrayList<>();
        String executiveSummary = "";
        final List<String> logs = new ArrayList<>();
        long createdAt;
        long updatedAt;
        boolean usedAi;

        SwarmRun(String title, String goal, String templateId) {
            this.id = "swarm_" + UUID.randomUUID().toString().substring(0, 8);
            this.title = title == null || title.trim().isEmpty() ? "Business Automation Run" : title.trim();
            this.goal = goal == null ? "" : goal.trim();
            this.templateId = templateId == null ? "custom_goal" : templateId;
            this.createdAt = System.currentTimeMillis();
            this.updatedAt = this.createdAt;
        }

        int completedCount() {
            int n = 0;
            for (SwarmTask t : tasks) if (t.status == TaskStatus.COMPLETED) n++;
            return n;
        }

        int failedCount() {
            int n = 0;
            for (SwarmTask t : tasks) if (t.status == TaskStatus.FAILED) n++;
            return n;
        }

        void log(String msg) {
            String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
            logs.add("[" + ts + "] " + msg);
            if (logs.size() > 150) logs.remove(0);
            updatedAt = System.currentTimeMillis();
        }

        JSONObject toJson() throws Exception {
            JSONArray tArr = new JSONArray();
            for (SwarmTask t : tasks) tArr.put(t.toJson());
            JSONArray lArr = new JSONArray();
            for (String l : logs) lArr.put(l);
            return new JSONObject()
                    .put("id", id)
                    .put("title", title)
                    .put("goal", goal)
                    .put("template_id", templateId)
                    .put("status", status.name())
                    .put("tasks", tArr)
                    .put("executive_summary", executiveSummary == null ? "" : executiveSummary)
                    .put("logs", lArr)
                    .put("created_at", createdAt)
                    .put("updated_at", updatedAt)
                    .put("used_ai", usedAi);
        }

        static SwarmRun fromJson(JSONObject o) {
            SwarmRun r = new SwarmRun(
                    o.optString("title", "Business Automation Run"),
                    o.optString("goal", ""),
                    o.optString("template_id", "custom_goal")
            );
            r.id = o.optString("id", r.id);
            r.status = RunStatus.parse(o.optString("status", "PENDING"));
            r.executiveSummary = o.optString("executive_summary", "");
            r.createdAt = o.optLong("created_at", r.createdAt);
            r.updatedAt = o.optLong("updated_at", r.updatedAt);
            r.usedAi = o.optBoolean("used_ai", false);
            JSONArray tArr = o.optJSONArray("tasks");
            if (tArr != null) {
                for (int i = 0; i < tArr.length(); i++) {
                    JSONObject tj = tArr.optJSONObject(i);
                    if (tj != null) r.tasks.add(SwarmTask.fromJson(tj));
                }
            }
            JSONArray lArr = o.optJSONArray("logs");
            if (lArr != null) {
                for (int i = 0; i < lArr.length(); i++) r.logs.add(lArr.optString(i, ""));
            }
            return r;
        }

        String toMarkdownReport() {
            StringBuilder sb = new StringBuilder();
            sb.append("# ").append(title).append("\n\n");
            sb.append("- **Run ID:** ").append(id).append("\n");
            sb.append("- **Status:** ").append(status.name()).append(" (")
                    .append(completedCount()).append("/").append(tasks.size()).append(" agents completed)\n");
            sb.append("- **Mode:** ").append(usedAi ? "AI-Powered Swarm" : "Local Automation Playbook").append("\n");
            sb.append("- **Goal:** ").append(goal).append("\n\n");
            if (executiveSummary != null && !executiveSummary.trim().isEmpty()) {
                sb.append("## Executive Summary\n\n").append(executiveSummary.trim()).append("\n\n");
            }
            sb.append("## Agent Deliverables\n\n");
            for (SwarmTask t : tasks) {
                sb.append("### ").append(t.role.icon).append(" ").append(t.title)
                        .append(" (").append(t.role.label).append(" — ").append(t.status.name()).append(")\n");
                if (!t.dependsOn.isEmpty()) {
                    sb.append("_Depends on: ").append(String.join(", ", t.dependsOn)).append("_\n\n");
                }
                if (t.output != null && !t.output.trim().isEmpty()) {
                    sb.append(t.output.trim()).append("\n\n");
                } else if (t.error != null && !t.error.trim().isEmpty()) {
                    sb.append("**Error:** ").append(t.error.trim()).append("\n\n");
                }
            }
            return sb.toString().trim();
        }
    }

    static final class WorkflowTemplate {
        final String id;
        final String name;
        final String tagline;
        final String defaultGoal;

        WorkflowTemplate(String id, String name, String tagline, String defaultGoal) {
            this.id = id;
            this.name = name;
            this.tagline = tagline;
            this.defaultGoal = defaultGoal;
        }
    }

    static final String TEMPLATE_LEAD_PIPELINE = "lead_pipeline";
    static final String TEMPLATE_WEEKLY_OPS = "weekly_ops";
    static final String TEMPLATE_INVOICE_AUTOMATION = "invoice_collections";
    static final String TEMPLATE_LAUNCH_CAMPAIGN = "launch_campaign";
    static final String TEMPLATE_CUSTOM = "custom_goal";

    private static final List<WorkflowTemplate> TEMPLATES = Collections.unmodifiableList(Arrays.asList(
            new WorkflowTemplate(
                    TEMPLATE_LEAD_PIPELINE,
                    "New Lead Follow-Up Pipeline",
                    "Research ICP -> Parallel Sales & Marketing outreach -> Ops CRM cadence",
                    "Qualify inbound leads, build a 5-touch outreach sequence, landing copy, and CRM follow-up SOP."
            ),
            new WorkflowTemplate(
                    TEMPLATE_WEEKLY_OPS,
                    "Weekly Ops & KPI Brief",
                    "Parallel Finance, Support & Sales audits -> Operations executive brief",
                    "Generate this week's business KPI review, cash-flow check, support SLA triage, and top 5 action items."
            ),
            new WorkflowTemplate(
                    TEMPLATE_INVOICE_AUTOMATION,
                    "Invoice & Collections Automation",
                    "Finance audit -> Parallel Support dispute triage & Sales VIP check -> Ops schedule",
                    "Automate overdue invoice reminders (7/14/30-day), protect VIP client relationships, and track cash collection."
            ),
            new WorkflowTemplate(
                    TEMPLATE_LAUNCH_CAMPAIGN,
                    "Product Launch Campaign Kit",
                    "Market research -> Parallel Marketing, Sales & Support kits -> Ops launch checklist",
                    "Launch a new product/service with positioning, multi-channel copy, sales pitch, support FAQ, and launch timeline."
            )
    ));

    static List<WorkflowTemplate> templates() { return TEMPLATES; }

    static WorkflowTemplate findTemplate(String idOrName) {
        if (idOrName == null || idOrName.trim().isEmpty()) return null;
        String q = idOrName.trim().toLowerCase(Locale.ROOT);
        for (WorkflowTemplate t : TEMPLATES) {
            if (t.id.equalsIgnoreCase(q) || t.name.toLowerCase(Locale.ROOT).contains(q)) return t;
        }
        if (q.contains("lead") || q.contains("sales") || q.contains("pipeline")) return TEMPLATES.get(0);
        if (q.contains("ops") || q.contains("kpi") || q.contains("weekly")) return TEMPLATES.get(1);
        if (q.contains("invoice") || q.contains("collect") || q.contains("bill")) return TEMPLATES.get(2);
        if (q.contains("launch") || q.contains("campaign") || q.contains("market")) return TEMPLATES.get(3);
        return null;
    }

    /** Creates a SwarmRun pre-populated with a structured DAG for a known template, or an empty task list for custom decomposition. */
    static SwarmRun createRun(String templateId, String customGoal) {
        WorkflowTemplate tpl = findTemplate(templateId);
        if (tpl == null) {
            String g = customGoal == null || customGoal.trim().isEmpty()
                    ? "Automate daily business operations, outreach, customer support, and cash-flow tracking."
                    : customGoal.trim();
            String shortTitle = g.length() > 48 ? g.substring(0, 48).trim() + "\u2026" : g;
            return new SwarmRun(shortTitle, g, TEMPLATE_CUSTOM);
        }
        String g = customGoal == null || customGoal.trim().isEmpty() ? tpl.defaultGoal : customGoal.trim();
        SwarmRun run = new SwarmRun(tpl.name, g, tpl.id);
        switch (tpl.id) {
            case TEMPLATE_LEAD_PIPELINE:
                run.tasks.add(new SwarmTask("t1", "ICP & Lead Qualification Criteria",
                        "Define target buyer profile, qualification scorecard (BANT/MEDDIC), and key pain points for: " + g,
                        AgentRole.RESEARCH));
                run.tasks.add(new SwarmTask("t2", "Multi-Touch Outreach Sequence",
                        "Draft a 5-step email + DM follow-up cadence and objection responses using the ICP research for: " + g,
                        AgentRole.SALES, "t1"));
                run.tasks.add(new SwarmTask("t3", "Lead Magnet & Value Hook Copy",
                        "Write concise landing-page hero copy, social proof angles, and CTA hooks aligned with the ICP for: " + g,
                        AgentRole.MARKETING, "t1"));
                run.tasks.add(new SwarmTask("t4", "CRM Pipeline & Automation SOP",
                        "Assemble stage definitions, automated reminders, SLA handoffs, and daily tracking KPIs for: " + g,
                        AgentRole.OPERATIONS, "t2", "t3"));
                break;
            case TEMPLATE_WEEKLY_OPS:
                run.tasks.add(new SwarmTask("t1", "Cash-Flow & Margin Check",
                        "Produce weekly revenue, burn, margin, and overdue-receivables checklist for: " + g,
                        AgentRole.FINANCE));
                run.tasks.add(new SwarmTask("t2", "Support Inbox & SLA Triage",
                        "Categorize top customer ticket themes, SLA bottlenecks, and quick-win macros for: " + g,
                        AgentRole.SUPPORT));
                run.tasks.add(new SwarmTask("t3", "Sales Pipeline Velocity Check",
                        "Review active deal stages, stalled leads, and next-week closing priorities for: " + g,
                        AgentRole.SALES));
                run.tasks.add(new SwarmTask("t4", "Weekly Executive Ops Brief",
                        "Combine finance, support, and sales inputs into a prioritized 5-item weekly action plan and KPI dashboard for: " + g,
                        AgentRole.OPERATIONS, "t1", "t2", "t3"));
                break;
            case TEMPLATE_INVOICE_AUTOMATION:
                run.tasks.add(new SwarmTask("t1", "Aging Ledger & Reminder Tiers",
                        "Build 7/14/30-day invoice reminder templates, late-fee policy notes, and payment-link checklist for: " + g,
                        AgentRole.FINANCE));
                run.tasks.add(new SwarmTask("t2", "Billing Dispute Triage Playbook",
                        "Create polite customer support macros for billing questions, partial payments, and refund requests for: " + g,
                        AgentRole.SUPPORT, "t1"));
                run.tasks.add(new SwarmTask("t3", "VIP Account Retention Check",
                        "Draft high-touch account-manager outreach for strategic clients before automated escalation for: " + g,
                        AgentRole.SALES, "t1"));
                run.tasks.add(new SwarmTask("t4", "Automated Collections Workflow",
                        "Map trigger schedule, escalation owners, and weekly DSO tracking metrics for: " + g,
                        AgentRole.OPERATIONS, "t2", "t3"));
                break;
            case TEMPLATE_LAUNCH_CAMPAIGN:
                run.tasks.add(new SwarmTask("t1", "Market Positioning & Pricing Intel",
                        "Outline competitive edge, buyer objections, and launch offer framing for: " + g,
                        AgentRole.RESEARCH));
                run.tasks.add(new SwarmTask("t2", "Launch Content & Channel Calendar",
                        "Create 7-day launch calendar, announcement email, and short-form social hooks for: " + g,
                        AgentRole.MARKETING, "t1"));
                run.tasks.add(new SwarmTask("t3", "Launch Sales Pitch & Outreach",
                        "Write founder/sales launch pitch, demo script, and early-adopter offer outreach for: " + g,
                        AgentRole.SALES, "t1"));
                run.tasks.add(new SwarmTask("t4", "Launch Day FAQ & Support Macros",
                        "Prepare customer onboarding FAQ, troubleshooting steps, and ticket escalation rules for: " + g,
                        AgentRole.SUPPORT, "t1"));
                run.tasks.add(new SwarmTask("t5", "Go-Live Operations Checklist",
                        "Coordinate pre-launch QA, channel timing, monitoring KPIs, and day-1 war-room checklist for: " + g,
                        AgentRole.OPERATIONS, "t2", "t3", "t4"));
                break;
            default:
                break;
        }
        return run;
    }

    /** Deterministic DAG builder for custom goals when offline or when LLM decomposition fails. */
    static List<SwarmTask> decomposeDeterministically(String goal) {
        String g = goal == null ? "" : goal.trim();
        String low = g.toLowerCase(Locale.ROOT);
        List<SwarmTask> out = new ArrayList<>();
        out.add(new SwarmTask("t1", "Market & Goal Analysis",
                "Clarify scope, target audience, constraints, and success metrics for: " + g,
                AgentRole.RESEARCH));

        List<String> midIds = new ArrayList<>();
        int idx = 2;
        if (containsAny(low, "lead", "sales", "client", "outreach", "deal", "crm", "revenue", "prospect")) {
            String id = "t" + idx++;
            out.add(new SwarmTask(id, "Sales & Outreach Automation",
                    "Build lead qualification, outreach scripts, and follow-up cadence for: " + g,
                    AgentRole.SALES, "t1"));
            midIds.add(id);
        }
        if (containsAny(low, "market", "campaign", "social", "content", "launch", "brand", "ad", "email", "seo")) {
            String id = "t" + idx++;
            out.add(new SwarmTask(id, "Marketing & Content Plan",
                    "Create messaging, campaign assets, and distribution schedule for: " + g,
                    AgentRole.MARKETING, "t1"));
            midIds.add(id);
        }
        if (containsAny(low, "invoice", "bill", "finance", "cash", "budget", "price", "cost", "tax", "profit", "payment")) {
            String id = "t" + idx++;
            out.add(new SwarmTask(id, "Finance & Invoicing Guardrails",
                    "Prepare pricing/margin checks, invoicing cadence, and financial controls for: " + g,
                    AgentRole.FINANCE, "t1"));
            midIds.add(id);
        }
        if (containsAny(low, "support", "ticket", "inbox", "customer", "onboard", "faq", "sla", "retention")) {
            String id = "t" + idx++;
            out.add(new SwarmTask(id, "Customer Support & Inbox Triage",
                    "Design triage rules, customer response templates, and onboarding FAQ for: " + g,
                    AgentRole.SUPPORT, "t1"));
            midIds.add(id);
        }
        if (midIds.isEmpty()) {
            out.add(new SwarmTask("t2", "Sales & Customer Acquisition",
                    "Draft customer outreach, value proposition, and follow-up automation for: " + g,
                    AgentRole.SALES, "t1"));
            out.add(new SwarmTask("t3", "Marketing & Growth Assets",
                    "Draft announcement copy, channel calendar, and conversion hooks for: " + g,
                    AgentRole.MARKETING, "t1"));
            out.add(new SwarmTask("t4", "Financial & ROI Checklist",
                    "Define budget guardrails, invoicing workflow, and unit-economics metrics for: " + g,
                    AgentRole.FINANCE, "t1"));
            midIds.addAll(Arrays.asList("t2", "t3", "t4"));
            idx = 5;
        }
        out.add(new SwarmTask("t" + idx, "Operations Execution & KPI Rollup",
                "Consolidate all agent deliverables into an actionable SOP, owner matrix, and weekly KPI checklist for: " + g,
                AgentRole.OPERATIONS, midIds.toArray(new String[0])));
        return out;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) if (haystack.contains(n)) return true;
        return false;
    }
}
