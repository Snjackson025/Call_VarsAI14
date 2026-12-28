package com.snjackson.callvars;

import org.junit.Test;

import static org.junit.Assert.*;

/** v4.9.37: OpenAI billing classification and organization/project header parsing. Synthetic values only. */
public class OpenAiBillingTest {
    static final String QUOTA = "{\"error\":{\"message\":\"You have no credits remaining. Add credits to continue using the API.\",\"type\":\"insufficient_quota\",\"code\":\"insufficient_quota\"}}";
    static final String RATE = "{\"error\":{\"message\":\"Rate limit reached for requests\",\"type\":\"requests\",\"code\":\"rate_limit_exceeded\"}}";
    static final String BAD = "{\"error\":{\"message\":\"Incorrect API key provided\",\"type\":\"invalid_request_error\",\"code\":\"invalid_api_key\"}}";
    static final String FAKE = "sk-proj-SYNTHETIC-abcd";

    @Test public void okIsWorking() {
        OpenAiBilling.Result r = OpenAiBilling.classify(200, "{\"choices\":[]}", "user-abc123", "proj_123", FAKE);
        assertEquals(OpenAiBilling.WORKING, r.state);
        assertTrue(r.ok());
        assertTrue(r.report().startsWith("WORKING"));
        assertTrue(r.report().contains("Key ending \u2026abcd"));
        assertTrue(r.report().contains("Bills to organization: user-abc123"));
        assertTrue(r.report().contains("Project: proj_123"));
        assertFalse(r.report().contains(FAKE));
    }

    @Test public void insufficientQuotaIsNoCredit() {
        OpenAiBilling.Result r = OpenAiBilling.classify(429, QUOTA, "personal", "proj_x", FAKE);
        assertEquals(OpenAiBilling.NO_CREDIT, r.state);
        assertFalse(r.ok());
        String rep = r.report();
        assertTrue(rep.startsWith("NO CREDIT ON THIS ACCOUNT"));
        assertTrue(rep.contains("This key belongs to an OpenAI account with $0. Add credit to THAT account, or paste a key from the account you funded."));
        assertTrue(rep.contains("Each device keeps its own key. Test on every device; the one that says NO CREDIT needs a key from the account you funded."));
        assertFalse(rep.contains("CONNECTED"));
        assertTrue(KeyInventory.isNoCreditMsg(rep));
        assertTrue(KeyInventory.isNoCreditMsg(r.shortLine()));
    }

    @Test public void quotaMessageWithoutCodeStillNoCredit() {
        assertTrue(OpenAiBilling.isNoCredit(429, "{\"error\":{\"message\":\"You exceeded your current quota\"}}"));
        assertFalse(OpenAiBilling.isNoCredit(429, RATE));
        assertFalse(OpenAiBilling.isNoCredit(200, QUOTA));
    }

    @Test public void plain429IsRateLimited() {
        OpenAiBilling.Result r = OpenAiBilling.classify(429, RATE, "", "", FAKE);
        assertEquals(OpenAiBilling.RATE_LIMITED, r.state);
        assertTrue(r.report().startsWith("RATE LIMITED, try again in a minute"));
        assertFalse(KeyInventory.isNoCreditMsg(r.report()));
    }

    @Test public void unauthorizedIsKeyRejected() {
        OpenAiBilling.Result r = OpenAiBilling.classify(401, BAD, "", "", FAKE);
        assertEquals(OpenAiBilling.KEY_REJECTED, r.state);
        assertTrue(r.report().startsWith("KEY REJECTED"));
    }

    @Test public void otherErrorsGiveSpecificReason() {
        OpenAiBilling.Result r = OpenAiBilling.classify(500, "{\"error\":{\"message\":\"server exploded\"}}", "", "", FAKE);
        assertEquals(OpenAiBilling.OTHER, r.state);
        assertTrue(r.headline.contains("HTTP 500"));
        assertTrue(r.explain.contains("server exploded"));
        OpenAiBilling.Result n = OpenAiBilling.classify(0, "", "", "", FAKE);
        assertEquals("COULD NOT REACH OPENAI", n.headline);
    }

    @Test public void headersAreCleanedAndOptional() {
        assertEquals("org-name", OpenAiBilling.cleanHeader("  org-name \n"));
        assertEquals("", OpenAiBilling.cleanHeader(null));
        OpenAiBilling.Result r = OpenAiBilling.classify(200, "{}", null, null, FAKE);
        assertFalse(r.report().contains("Bills to organization"));
        assertFalse(r.report().contains("Project:"));
        assertEquals("abcd", OpenAiBilling.last4(FAKE));
        assertEquals("", OpenAiBilling.last4("ab"));
    }

    @Test public void noCreditPillAndStatus() {
        assertTrue(KeyInventory.pill(KeyInventory.NO_CREDIT).contains("NO CREDIT ON THIS ACCOUNT"));
        assertFalse(KeyInventory.pill(KeyInventory.NO_CREDIT).contains("WORKING"));
    }
}
