package com.snjackson.callvars;

import org.junit.Test;
import java.util.Arrays;
import java.util.Map;
import static org.junit.Assert.*;

/** v4.9.5 What's Next guidance and male voice selection. Synthetic values only. */
public class WhatsNextVoiceTest {
    @Test public void plaidSandboxReady() {
        String s = AutonomousBrowserRunner.buildDeterministicWhatsNext("plaid", "https://dashboard.plaid.com/developers/keys", "",
                new String[]{"Plaid client id", "Plaid secret"}, new String[]{"Plaid access token"}, "", "sandbox");
        assertTrue(s, s.contains("Sandbox"));
        assertTrue(s, s.contains("Test Live Connection") || s.contains("ready"));
    }

    @Test public void plaidMissingSecret() {
        String s = AutonomousBrowserRunner.buildDeterministicWhatsNext("plaid", "https://dashboard.plaid.com/developers/keys", "",
                new String[]{"Plaid client id"}, new String[]{"Plaid secret"}, "", "sandbox");
        assertTrue(s, s.toLowerCase().contains("secret"));
    }

    @Test public void plaidPartialAndLoginPause() {
        String login = AutonomousBrowserRunner.buildDeterministicWhatsNext("stripe", "https://dashboard.stripe.com/login", "Sign in",
                new String[]{}, new String[]{"Stripe secret key"}, "paused for PASSWORD", "");
        assertTrue(login, login.toLowerCase().contains("sign in") || login.toLowerCase().contains("password"));
        String stripe = AutonomousBrowserRunner.buildDeterministicWhatsNext("stripe", "https://dashboard.stripe.com/apikeys", "",
                new String[]{}, new String[]{"Stripe secret key"}, "", "");
        assertTrue(stripe, stripe.contains("Stripe"));
        String gmail = AutonomousBrowserRunner.buildDeterministicWhatsNext("gmail", "https://myaccount.google.com/apppasswords", "",
                new String[]{}, new String[]{"Mail pass"}, "", "");
        assertTrue(gmail, gmail.toLowerCase().contains("app password"));
    }

    @Test public void maleVoicePreferred() {
        assertEquals("en-us-x-iom-local", MaleVoice.pickMaleVoiceName(Arrays.asList(
                "en-us-x-sfg-local", "en-us-x-iob-local", "en-us-x-iom-local")));
        assertNull(MaleVoice.pickMaleVoiceName(Arrays.asList("en-us-x-sfg-network", "en-us-x-tpf-local")));
        assertTrue(MaleVoice.isFemale("en-us-x-sfg-local"));
        assertFalse(MaleVoice.isFemale("en-us-x-iom-local"));
    }

    @Test public void plaidSandboxOverridesStoredProduction() {
        String page = "Client ID\n0123456789abcdef01234567\nSandbox secret\nfedcba9876543210fedcba98765432\nProduction secret\nYou don't have access\nproduction.plaid.com";
        Map<String, String> m = ConnectionAutoFetch.extract("plaid", page);
        assertEquals("sandbox", m.get(RealBusinessConnectors.K_PLAID_ENV));
        assertEquals("0123456789abcdef01234567", m.get(RealBusinessConnectors.K_PLAID_CLIENT_ID));
    }
}
