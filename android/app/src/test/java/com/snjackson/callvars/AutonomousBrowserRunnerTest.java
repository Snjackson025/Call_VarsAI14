package com.snjackson.callvars;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

/** v4.9.3 You Do It autopilot. No real credentials are used here. */
public class AutonomousBrowserRunnerTest {

    @Test public void parsesEveryActionType() {
        for (String a : new String[]{"click", "type", "scroll", "navigate", "wait", "ask_user", "done"}) {
            AutonomousBrowserRunner.Action act = AutonomousBrowserRunner.parseAction(
                    "{\"action\":\"" + a + "\",\"index\":12,\"text\":\"down\",\"url\":\"https://example.com\",\"reason\":\"r\"}");
            assertEquals(a, act.action);
            assertEquals(12, act.index);
            assertEquals("r", act.reason);
        }
        AutonomousBrowserRunner.Action c = AutonomousBrowserRunner.parseAction("{\"action\":\"CLICK\",\"index\":3}");
        assertEquals("click", c.action);
        assertEquals(3, c.index);
    }

    @Test public void cleansFencedMarkdownJson() {
        String fence = AutonomousBrowserRunner.FENCE;
        String raw = "Sure!\n" + fence + "json\n{\"action\":\"click\",\"index\":5,\"reason\":\"Open API keys\"}\n" + fence;
        AutonomousBrowserRunner.Action a = AutonomousBrowserRunner.parseAction(raw);
        assertEquals("click", a.action);
        assertEquals(5, a.index);
        assertEquals("Open API keys", a.reason);
    }

    @Test public void malformedJsonFallsBackToWait() {
        assertEquals("wait", AutonomousBrowserRunner.parseAction("not json at all").action);
        assertEquals("wait", AutonomousBrowserRunner.parseAction("{\"action\":\"explode\"}").action);
        assertEquals("wait", AutonomousBrowserRunner.parseAction(null).action);
        assertEquals("wait", AutonomousBrowserRunner.parseAction("").action);
    }

    @Test public void detectsRepeatedActions() {
        assertFalse(AutonomousBrowserRunner.isLoop(Collections.singletonList("click|1||")));
        assertFalse(AutonomousBrowserRunner.isLoop(Arrays.asList("click|1||", "scroll|down")));
        assertTrue(AutonomousBrowserRunner.isLoop(Arrays.asList("scroll|down", "click|1||", "click|1||")));
    }

    @Test public void checkpointDetectionAndSecretRedaction() {
        assertEquals("PASSWORD", AgentBrowser.detectCheckpoint("https://x.test/login", "Sign in", "", true, false, false));
        assertEquals("VERIFICATION_CODE", AgentBrowser.detectCheckpoint("https://x.test", "", "Enter the code we sent", false, false, false));
        assertEquals("CAPTCHA", AgentBrowser.detectCheckpoint("https://x.test", "", "", false, true, false));
        assertEquals("NONE", AgentBrowser.detectCheckpoint("https://dashboard.stripe.com/apikeys", "API keys", "Secret key", false, false, false));
        String red = AutonomousBrowserRunner.redactSecrets("business Acme; password: hunter2secret and email a@b.c");
        assertFalse(red.contains("hunter2secret"));
        assertTrue(red.contains("Acme"));
        assertFalse(AutonomousBrowserRunner.SYSTEM.contains("hunter2"));
    }

    @Test public void providerGoalsCoverConnections() {
        for (String p : new String[]{"plaid", "stripe", "hubspot", "twilio", "vapi", "gmail", "salesforce"}) {
            String g = AutonomousBrowserRunner.goalForProvider(p);
            assertNotNull(g);
            assertTrue(p, g.toLowerCase().contains(p.equals("email_api") ? "" : p) || g.length() > 20);
        }
        assertTrue(AutonomousBrowserRunner.goalForProvider("stripe").contains("Stripe"));
        assertTrue(AutonomousBrowserRunner.goalForProvider("gmail").contains("App Password"));
        assertTrue(AutonomousBrowserRunner.goalForProvider("").contains("fill in forms"));
    }

    @Test public void heuristicPicksKeyButtons() throws Exception {
        org.json.JSONArray els = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("i", 0).put("label", "Home"))
                .put(new org.json.JSONObject().put("i", 1).put("label", "Create secret key"));
        assertEquals(1, AutonomousBrowserRunner.heuristicTarget(els));
    }
}
