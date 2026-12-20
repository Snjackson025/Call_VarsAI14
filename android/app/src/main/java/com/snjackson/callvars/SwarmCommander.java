package com.snjackson.callvars;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Swarm Commander: lets CallVars actively LEAD specialist bots and execute REAL tools
 * (AgentBrowser web automation, RealBusinessConnectors APIs, CrmStore syncs, HubSpot dev setup)
 * instead of generating passive text advice.
 */
final class SwarmCommander {
    private final AgentBrowser browser;
    private final RealBusinessConnectors biz;
    private final ActionApproval approval;

    SwarmCommander(AgentBrowser browser, RealBusinessConnectors biz, ActionApproval approval) {
        this.browser = browser;
        this.biz = biz;
        this.approval = approval;
    }

    /** Pure JVM-testable intent classifier for Commander routing. */
    static String classifyMission(String goal, String mode, String url) {
        String m = mode == null ? "" : mode.trim().toLowerCase(Locale.ROOT);
        if (!m.isEmpty() && !"auto".equals(m)) return m;
        String g = goal == null ? "" : goal.toLowerCase(Locale.ROOT);
        if (g.contains("hubspot") && (g.contains("dev") || g.contains("account") || g.contains("setup") || g.contains("set up") || g.contains("sign up") || g.contains("create"))) {
            return "hubspot_dev_setup";
        }
        if ((url != null && !url.trim().isEmpty()) || g.contains("sign up") || g.contains("create account")
                || g.contains("set up") || g.contains("website") || g.contains("browser") || g.contains("portal") || g.contains("developer account")) {
            return "browser_mission";
        }
        if (g.contains("bank") || g.contains("balance") || g.contains("checking") || g.contains("stripe") || g.contains("plaid") || g.contains("mercury")) {
            return "finance_and_crm";
        }
        if (g.contains("crm") || g.contains("customer") || g.contains("leads") || g.contains("sales lead") || g.contains("hubspot")) {
            return "crm_sync";
        }
        if (g.contains("call") || g.contains("dialer") || g.contains("voip") || g.contains("answering") || g.contains("twilio") || g.contains("vapi")) {
            return "voice_and_dialer";
        }
        return "full_business_ops";
    }

    /** Executes a real multi-bot mission, reporting every bot live into LiveOrchestratorState. */
    String execute(String goal, String mode, String url) {
        String mission = classifyMission(goal, mode, url);
        OrchestratorGuard.LiveOrchestratorState orch = OrchestratorGuard.LiveOrchestratorState.get();
        List<String> report = new ArrayList<>();
        report.add("SWARM COMMANDER MISSION [" + mission + "]: " + (goal == null ? "" : goal.trim()));

        switch (mission) {
            case "hubspot_dev_setup": {
                orch.botStarted("HubSpot Dev Setup", "\uD83C\uDF10 Browser Agent", "Opening developers.hubspot.com/get-started", 0, 2);
                String snap = browser.open("https://developers.hubspot.com/get-started");
                // Try clicking Create a developer account / Get started automatically if present
                String lower = snap.toLowerCase(Locale.ROOT);
                if (lower.contains("create a developer account")) {
                    orch.botStarted("HubSpot Dev Setup", "\uD83C\uDF10 Browser Agent", "Clicking Create a developer account", 1, 2);
                    snap = browser.click("Create a developer account");
                } else if (lower.contains("create an app developer account")) {
                    snap = browser.click("Create an app developer account");
                }
                orch.botCompleted("\uD83C\uDF10 Browser Agent", "LIVE", "Opened HubSpot Developer signup flow", 1, 2);

                orch.botStarted("HubSpot Dev Setup", "\uD83D\uDC65 CRM Bot", "Checking live HubSpot token status", 1, 2);
                String crmState = biz.isHubSpotConnected()
                        ? biz.syncHubSpotContacts().formatted()
                        : "HubSpot token not saved yet — once you create your Private App token in the browser, tap 'Save Token & Test CRM' on the top orange bar.";
                orch.botCompleted("\uD83D\uDC65 CRM Bot", biz.isHubSpotConnected() ? "CONNECTED" : "READY_FOR_TOKEN", crmState, 2, 2);
                orch.finish("HubSpot Developer Setup active in Agent Browser", true);

                report.add("\n[1] \uD83C\uDF10 Browser Agent (LIVE on screen):\n" + snap);
                report.add("\n[2] \uD83D\uDC65 CRM Bot:\n" + crmState);
                break;
            }
            case "browser_mission": {
                String targetUrl = (url != null && !url.trim().isEmpty()) ? url.trim() : inferUrlFromGoal(goal);
                orch.botStarted(goal, "\uD83C\uDF10 Browser Agent", "Opening " + targetUrl, 0, 1);
                String snap = browser.open(targetUrl);
                orch.botCompleted("\uD83C\uDF10 Browser Agent", "LIVE", "Loaded " + targetUrl, 1, 1);
                orch.finish("Browser Agent ready on " + targetUrl, true);
                report.add("\n[\uD83C\uDF10 Browser Agent LIVE]:\n" + snap);
                break;
            }
            case "finance_and_crm": {
                orch.botStarted(goal, "\uD83D\uDCB0 Finance Bot", "Checking live checking & payment balances", 0, 2);
                RealBusinessConnectors.Result fin = biz.checkBankBalance("");
                orch.botCompleted("\uD83D\uDCB0 Finance Bot", fin.ok ? "HTTP " + fin.httpCode : "CHECKED", fin.summary, 1, 2);

                orch.botStarted(goal, "\uD83D\uDC65 CRM Bot", "Checking live CRM & Stripe/HubSpot sync", 1, 2);
                String crmRes = runLiveCrmBot();
                orch.botCompleted("\uD83D\uDC65 CRM Bot", "DONE", "CRM count: " + biz.crm().loadAll().size(), 2, 2);
                orch.finish("Finance & CRM bots completed", fin.ok);

                report.add("\n[1] \uD83D\uDCB0 Finance Bot:\n" + fin.formatted());
                report.add("\n[2] \uD83D\uDC65 CRM Bot:\n" + crmRes);
                break;
            }
            case "crm_sync": {
                orch.botStarted(goal, "\uD83D\uDC65 CRM Bot", "Syncing live Stripe & HubSpot customers", 0, 1);
                String crmRes = runLiveCrmBot();
                orch.botCompleted("\uD83D\uDC65 CRM Bot", "DONE", "CRM count: " + biz.crm().loadAll().size(), 1, 1);
                orch.finish("CRM Bot completed", true);
                report.add("\n[\uD83D\uDC65 CRM Bot]:\n" + crmRes);
                break;
            }
            case "voice_and_dialer": {
                orch.botStarted(goal, "\uD83D\uDCDE Dialer & Voice Bot", "Pulling live Vapi/Twilio call logs", 0, 1);
                RealBusinessConnectors.Result calls = biz.listRealCalls("", true);
                orch.botCompleted("\uD83D\uDCDE Dialer & Voice Bot", calls.ok ? "HTTP " + calls.httpCode : "CHECKED", calls.summary, 1, 1);
                orch.finish("Dialer & Voice Bot completed", calls.ok);
                report.add("\n[\uD83D\uDCDE Dialer & Voice Bot]:\n" + calls.formatted());
                break;
            }
            default: {
                // Full business ops sweep: Finance + CRM + Voice + Connections inventory
                orch.botStarted(goal, "\uD83D\uDCB0 Finance Bot", "Live balance check", 0, 3);
                RealBusinessConnectors.Result fin = biz.checkBankBalance("");
                orch.botCompleted("\uD83D\uDCB0 Finance Bot", fin.ok ? "LIVE" : "STATUS", fin.summary, 1, 3);

                orch.botStarted(goal, "\uD83D\uDC65 CRM Bot", "Live CRM check", 1, 3);
                String crmRes = runLiveCrmBot();
                orch.botCompleted("\uD83D\uDC65 CRM Bot", "DONE", "Customers: " + biz.crm().loadAll().size(), 2, 3);

                orch.botStarted(goal, "\u26A1 Ops Bot", "Auditing live connections", 2, 3);
                String conns = biz.listConnectionsSummary();
                orch.botCompleted("\u26A1 Ops Bot", "READY", "Live connections audited", 3, 3);
                orch.finish("Swarm Commander sweep complete", true);

                report.add("\n[1] \uD83D\uDCB0 Finance Bot:\n" + fin.formatted());
                report.add("\n[2] \uD83D\uDC65 CRM Bot:\n" + crmRes);
                report.add("\n[3] \u26A1 Ops Bot — Connections:\n" + conns);
                break;
            }
        }
        return String.join("\n", report);
    }

    private String runLiveCrmBot() {
        StringBuilder sb = new StringBuilder();
        if (biz.isStripeConnected()) sb.append(biz.syncStripeCustomers().formatted()).append("\n");
        if (biz.isHubSpotConnected()) sb.append(biz.syncHubSpotContacts().formatted()).append("\n");
        if (sb.length() == 0) {
            sb.append("CRM has ").append(biz.crm().loadAll().size())
                    .append(" local customer(s). Stripe & HubSpot are NOT_CONNECTED — say 'set up HubSpot developer account' or add keys in Orch -> Connections.");
        }
        return sb.toString().trim();
    }

    static String inferUrlFromGoal(String goal) {
        String g = goal == null ? "" : goal.toLowerCase(Locale.ROOT);
        if (g.contains("hubspot")) return "https://developers.hubspot.com/get-started";
        if (g.contains("stripe")) return "https://dashboard.stripe.com/";
        if (g.contains("twilio")) return "https://console.twilio.com/";
        if (g.contains("vapi")) return "https://dashboard.vapi.ai/";
        if (g.contains("plaid")) return "https://dashboard.plaid.com/";
        if (g.contains("mercury")) return "https://app.mercury.com/";
        if (g.contains("resend")) return "https://resend.com/api-keys";
        if (g.contains("sendgrid")) return "https://app.sendgrid.com/";
        if (g.contains("github")) return "https://github.com/";
        return "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(goal == null ? "" : goal.trim());
    }
}
