package com.snjackson.callvars;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class AgentBrowserAndCommanderTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void actionApprovalSupportsAllowDenyAndSessionCaching() {
        AtomicInteger prompts = new AtomicInteger(0);
        ActionApproval approval = new ActionApproval((cat, title, sum, det) -> {
            int n = prompts.incrementAndGet();
            if ("email_send".equals(cat)) return ActionApproval.Decision.ALLOW_SESSION;
            if ("deny_me".equals(cat)) return ActionApproval.Decision.DENY;
            return ActionApproval.Decision.ALLOW;
        });

        assertTrue(approval.request("email_send", "Send Email", "Summary", "Details"));
        assertTrue(approval.isSessionAllowed("email_send"));
        // Second call in same session should NOT prompt again
        assertTrue(approval.request("email_send", "Send Email", "Summary 2", "Details 2"));
        assertEquals(1, prompts.get());

        assertFalse(approval.request("deny_me", "Danger", "Summary", ""));
        assertEquals(2, prompts.get());

        approval.resetSession();
        assertFalse(approval.isSessionAllowed("email_send"));
    }

    @Test
    public void agentBrowserHelpersAndJsBuildersWork() {
        assertEquals("https://developers.hubspot.com/get-started",
                AgentBrowser.normalizeUrl("developers.hubspot.com/get-started"));
        assertEquals("https://duckduckgo.com/", AgentBrowser.normalizeUrl(""));

        assertEquals("CAPTCHA", AgentBrowser.detectCheckpoint("https://x.com", "Verify", "I'm not a robot", false, false, false));
        assertEquals("CAPTCHA", AgentBrowser.detectCheckpoint("https://x.com", "Title", "Normal", false, true, false));
        assertEquals("VERIFICATION_CODE", AgentBrowser.detectCheckpoint("https://app.hubspot.com", "Verify", "Enter the verification code sent to your email", false, false, false));
        assertEquals("PASSWORD", AgentBrowser.detectCheckpoint("https://app.hubspot.com", "Login", "Sign in", true, false, false));
        assertEquals("NONE", AgentBrowser.detectCheckpoint("https://developers.hubspot.com", "HubSpot Developers", "Build apps", false, false, false));

        String inspectJs = AgentBrowser.buildInspectJs();
        assertTrue(inspectJs.contains("data-cv-id"));
        assertTrue(inspectJs.contains("hasCaptcha"));

        String clickJs = AgentBrowser.buildClickJs("Create a developer account");
        assertTrue(clickJs.contains("Create a developer account"));
        assertTrue(clickJs.contains("el.click()"));

        String typeJs = AgentBrowser.buildTypeJs("email", "founder@acme.com", true, false);
        assertTrue(typeJs.contains("HTMLInputElement.prototype"));
        assertTrue(typeJs.contains("dispatchEvent(new Event('input'"));
        assertTrue(typeJs.contains("checkpoint:'PASSWORD'"));

        assertEquals("hello", AgentBrowser.unquoteJsResult("\"hello\""));
        assertEquals("", AgentBrowser.unquoteJsResult("null"));
    }

    @Test
    public void swarmCommanderRoutesHubSpotAndExecutesRealBots() throws Exception {
        assertEquals("hubspot_dev_setup",
                SwarmCommander.classifyMission("Set up a HubSpot developer account", "auto", ""));
        assertEquals("browser_mission",
                SwarmCommander.classifyMission("Sign up on Acme portal", "auto", "https://acme.com/signup"));
        assertEquals("finance_and_crm",
                SwarmCommander.classifyMission("Check my checking bank balance", "auto", ""));
        assertEquals("crm_sync",
                SwarmCommander.classifyMission("Sync my CRM customers", "auto", ""));
        assertEquals("voice_and_dialer",
                SwarmCommander.classifyMission("Check Twilio VoIP call logs", "auto", ""));
        assertEquals("full_business_ops",
                SwarmCommander.classifyMission("Lead the swarm on weekly ops", "auto", ""));

        assertEquals("https://developers.hubspot.com/get-started",
                SwarmCommander.inferUrlFromGoal("set up hubspot developer account"));
        assertEquals("https://console.twilio.com/",
                SwarmCommander.inferUrlFromGoal("configure twilio"));

        Map<String, String> store = new HashMap<>();
        RealBusinessConnectors biz = new RealBusinessConnectors(new RealBusinessConnectors.Creds() {
            @Override public String get(String key) { String v = store.get(key); return v == null ? "" : v; }
            @Override public void put(String key, String value) { store.put(key, value == null ? "" : value); }
        }, new RealBusinessConnectors.CrmStore(tmp.newFolder("cmd_crm")));

        ActionApproval allowAll = new ActionApproval((c, t, s, d) -> ActionApproval.Decision.ALLOW);
        SwarmCommander commander = new SwarmCommander(null, biz, allowAll);
        String out = commander.execute("Check my bank balance and sync CRM", "auto", "");
        assertTrue(out.contains("SWARM COMMANDER MISSION [finance_and_crm]"));
        assertTrue(out.contains("Finance Bot"));
        assertTrue(out.contains("CRM Bot"));
        assertTrue(out.contains("NOT_CONNECTED"));
    }
}
