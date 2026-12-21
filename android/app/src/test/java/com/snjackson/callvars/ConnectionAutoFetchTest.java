package com.snjackson.callvars;

import org.junit.Test;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import static org.junit.Assert.*;

/** v4.9.2 Auto-Fetch Keys. All sample keys below are synthetic test patterns, not real credentials. */
public class ConnectionAutoFetchTest {

    @Test public void allProviderSpecsExistWithHttpsUrlsAndTargetKeys() {
        String[] ids = {"plaid", "mercury", "stripe", "hubspot", "twilio", "vapi", "email_api", "github", "cloudinary", "gmail", "salesforce", "webhook"};
        assertTrue(ConnectionAutoFetch.SPECS.size() >= 12);
        for (String id : ids) {
            ConnectionAutoFetch.ProviderFetchSpec s = ConnectionAutoFetch.find(id);
            assertNotNull("missing spec " + id, s);
            assertEquals(id, s.id);
            assertTrue(id + " url must be https", s.url.startsWith("https://"));
            assertTrue(id + " needs target keys", s.targetKeys.length > 0);
        }
        assertEquals("https://dashboard.plaid.com/developers/keys", ConnectionAutoFetch.find("plaid").url);
        assertEquals("https://myaccount.google.com/apppasswords", ConnectionAutoFetch.find("gmail").url);
        assertEquals("email_api", ConnectionAutoFetch.specForCard("email"));
        assertEquals("webhook", ConnectionAutoFetch.specForCard("upload"));
        assertEquals("plaid", ConnectionAutoFetch.specForCard("plaid"));
        assertEquals("gmail", ConnectionAutoFetch.find("connect my Gmail").id);
        assertNull(ConnectionAutoFetch.find(""));
    }

    @Test public void extractsStripeKey() {
        Map<String, String> m = ConnectionAutoFetch.extract("stripe", "Secret key sk_test_SAMPLEONLY0000000001 Publishable pk_test_SAMPLEONLY");
        assertEquals("sk_test_SAMPLEONLY0000000001", m.get(RealBusinessConnectors.K_STRIPE_KEY));
        assertEquals("rk_live_SAMPLEONLY0000000002", ConnectionAutoFetch.extract("stripe", "rk_live_SAMPLEONLY0000000002").get(RealBusinessConnectors.K_STRIPE_KEY));
    }

    @Test public void extractsHubSpotPat() {
        String pat = "pat-" + "na1-" + "11111111-2222-3333-4444-555555555555";
        assertEquals(pat, ConnectionAutoFetch.extract("hubspot", "Access token " + pat).get(RealBusinessConnectors.K_HUBSPOT_TOKEN));
    }

    @Test public void extractsTwilioSidAuthAndPhone() {
        String sid = "AC" + "0123456789abcdef0123456789abcdef";
        String auth = "fedcba9876543210fedcba9876543210";
        Map<String, String> m = ConnectionAutoFetch.extract("twilio", "Account SID " + sid + "\nAuth Token " + auth + "\nMy Twilio phone number +15555550123");
        assertEquals(sid, m.get(RealBusinessConnectors.K_TWILIO_SID));
        assertEquals(auth, m.get(RealBusinessConnectors.K_TWILIO_TOKEN));
        assertEquals("+15555550123", m.get(RealBusinessConnectors.K_TWILIO_FROM));
    }

    @Test public void extractsResendAndSendGrid() {
        assertEquals("re_SAMPLEONLY_1234567890abcdef", ConnectionAutoFetch.extract("email_api", "re_SAMPLEONLY_1234567890abcdef").get(RealBusinessConnectors.K_RESEND_KEY));
        String sg = "SG.SAMPLEONLYSAMPLEONLY.SAMPLEONLYSAMPLEONLYSAMPLEONLY";
        assertEquals(sg, ConnectionAutoFetch.extract("resend", sg).get(RealBusinessConnectors.K_SENDGRID_KEY));
    }

    @Test public void extractsGitHubTokens() {
        String ghp = "ghp_" + "A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7r8";
        assertEquals(ghp, ConnectionAutoFetch.extract("github", ghp).get(RealBusinessConnectors.K_GITHUB_TOKEN));
        String pat = "github_pat_" + "11ABCDEFG0abcdefghijkl_MNOPQRSTUVWXYZ0123456789abcdefghijklmnop";
        assertEquals(pat, ConnectionAutoFetch.extract("github", pat).get(RealBusinessConnectors.K_GITHUB_TOKEN));
    }

    @Test public void extractsPlaidClientSecretAndSandboxAccess() {
        String client = "0123456789abcdef01234567";
        String secret = "0123456789abcdef0123456789abcd";
        String access = "access-sandbox-11111111-2222-3333-4444-555555555555";
        Map<String, String> m = ConnectionAutoFetch.extract("plaid", "client_id " + client + "\nSandbox secret " + secret + "\n" + access);
        assertEquals(client, m.get(RealBusinessConnectors.K_PLAID_CLIENT_ID));
        assertEquals(secret, m.get(RealBusinessConnectors.K_PLAID_SECRET));
        assertEquals(access, m.get(RealBusinessConnectors.K_PLAID_ACCESS_TOKEN));
        assertEquals("sandbox", m.get(RealBusinessConnectors.K_PLAID_ENV));
        Map<String, String> p = ConnectionAutoFetch.extract("plaid", "client_id " + client);
        assertEquals("production", p.get(RealBusinessConnectors.K_PLAID_ENV));
    }

    @Test public void extractsGmailAppPasswordAndStripsSpaces() {
        Map<String, String> m = ConnectionAutoFetch.extract("gmail", "Your app password for your device:\nabcd efgh ijkl mnop");
        assertEquals("abcdefghijklmnop", m.get("mail_pass"));
        assertEquals("gmail.com", m.get("mail_host"));
        assertEquals(16, m.get("mail_pass").length());
    }

    @Test public void extractsMercuryCloudinarySalesforceWebhookVapi() {
        assertEquals("secret-token:mercury_production_SAMPLEONLYTOKEN1234",
                ConnectionAutoFetch.extract("mercury", "secret-token:mercury_production_SAMPLEONLYTOKEN1234").get(RealBusinessConnectors.K_MERCURY_TOKEN));
        assertEquals("samplecloud", ConnectionAutoFetch.extract("cloudinary", "CLOUDINARY_URL=cloudinary://123456789012345:SAMPLESECRET@samplecloud").get(RealBusinessConnectors.K_CLOUDINARY_CLOUD));
        assertEquals("https://sample-dev-ed.my.salesforce.com",
                ConnectionAutoFetch.extract("salesforce", "open https://sample-dev-ed.my.salesforce.com/lightning").get(ConnectionAutoFetch.SF_DOMAIN));
        assertEquals("https://hooks.zapier.com/hooks/catch/123/abc/",
                ConnectionAutoFetch.extract("webhook", "https://hooks.zapier.com/hooks/catch/123/abc/").get(RealBusinessConnectors.K_WEBHOOK_URL));
        String uuid = "11111111-2222-3333-4444-555555555555";
        assertEquals(uuid, ConnectionAutoFetch.extract("vapi", "Private Key " + uuid).get(RealBusinessConnectors.K_VAPI_KEY));
    }

    @Test public void extractsSalesforceMyDomainUrls() {
        assertEquals("https://acme-dev-ed.develop.my.salesforce.com",
                ConnectionAutoFetch.extractUrls("Lightning https://acme-dev-ed.develop.my.salesforce.com/lightning/setup/home").get(ConnectionAutoFetch.SF_DOMAIN));
        assertEquals("https://acme.my.salesforce.com",
                ConnectionAutoFetch.extract("salesforce", "https://acme.my.salesforce.com/").get(ConnectionAutoFetch.SF_DOMAIN));
        assertFalse(ConnectionAutoFetch.extractUrls("https://login.salesforce.com/").containsKey(ConnectionAutoFetch.SF_DOMAIN));
    }

    @Test public void extractsWebhookUrls() {
        assertEquals("https://hooks.zapier.com/hooks/catch/123/abc/",
                ConnectionAutoFetch.extractUrls("POST to https://hooks.zapier.com/hooks/catch/123/abc/").get(RealBusinessConnectors.K_WEBHOOK_URL));
        assertEquals("https://hooks.slack.com/services/T000/B000/XXXX",
                ConnectionAutoFetch.extract("webhook", "https://hooks.slack.com/services/T000/B000/XXXX").get(RealBusinessConnectors.K_WEBHOOK_URL));
        assertEquals("https://discord.com/api/webhooks/1/abc",
                ConnectionAutoFetch.extractUrls("https://discord.com/api/webhooks/1/abc").get(RealBusinessConnectors.K_WEBHOOK_URL));
        assertEquals("https://example.com/my-webhook/endpoint",
                ConnectionAutoFetch.extractUrls("https://example.com/my-webhook/endpoint").get(RealBusinessConnectors.K_WEBHOOK_URL));
    }

    @Test public void extractsRtmpsStreamUrls() {
        Map<String, String> m = ConnectionAutoFetch.extractUrls("Server URL: rtmps://live.example-kick.test:443/app/");
        assertEquals("rtmps://live.example-kick.test:443/app/", m.get("live_url_kick"));
        assertEquals("rtmp://a.rtmp.youtube.com/live2", ConnectionAutoFetch.extractUrls("rtmp://a.rtmp.youtube.com/live2").get("live_url_youtube"));
        assertEquals("custom", ConnectionAutoFetch.streamPlatformFor("rtmp://live.restream.io/live"));
    }

    @Test public void extractsCloudinaryGithubAndApiBaseUrls() {
        Map<String, String> c = ConnectionAutoFetch.extractUrls("CLOUDINARY_URL=cloudinary://123456789012345:SAMPLESECRET@samplecloud");
        assertEquals("cloudinary://123456789012345:SAMPLESECRET@samplecloud", c.get(ConnectionAutoFetch.CLOUDINARY_URL));
        assertEquals("samplecloud", c.get(RealBusinessConnectors.K_CLOUDINARY_CLOUD));
        assertEquals("https://github.com/example-owner/example-repo",
                ConnectionAutoFetch.extract("github", "https://github.com/example-owner/example-repo/releases").get(ConnectionAutoFetch.GITHUB_REPO_URL));
        assertFalse(ConnectionAutoFetch.extractUrls("https://github.com/settings/tokens").containsKey(ConnectionAutoFetch.GITHUB_REPO_URL));
        assertEquals("https://openrouter.ai/api/v1",
                ConnectionAutoFetch.extractUrls("base URL https://openrouter.ai/api/v1").get(ConnectionAutoFetch.API_BASE_URL));
        assertEquals("sandbox", ConnectionAutoFetch.extract("plaid", "host sandbox.plaid.com").get(RealBusinessConnectors.K_PLAID_ENV));
    }

    @Test public void detectsProviderFromCurrentUrl() {
        assertEquals("plaid", ConnectionAutoFetch.detectProviderFromUrl("https://dashboard.plaid.com/developers/keys", "webhook"));
        assertEquals("webhook", ConnectionAutoFetch.detectProviderFromUrl("https://dashboard.plaid.com/developers/webhooks", "webhook"));
        assertEquals("plaid", ConnectionAutoFetch.detectProviderFromUrl("https://dashboard.plaid.com/developers/webhooks", "stripe"));
        assertEquals("stripe", ConnectionAutoFetch.detectProviderFromUrl("https://dashboard.stripe.com/apikeys", "webhook"));
        assertEquals("mercury", ConnectionAutoFetch.detectProviderFromUrl("https://app.mercury.com/settings/tokens", ""));
        assertEquals("hubspot", ConnectionAutoFetch.detectProviderFromUrl("https://app.hubspot.com/private-apps", ""));
        assertEquals("twilio", ConnectionAutoFetch.detectProviderFromUrl("https://console.twilio.com/", ""));
        assertEquals("vapi", ConnectionAutoFetch.detectProviderFromUrl("https://dashboard.vapi.ai/org/api-keys", ""));
        assertEquals("email_api", ConnectionAutoFetch.detectProviderFromUrl("https://resend.com/api-keys", ""));
        assertEquals("email_api", ConnectionAutoFetch.detectProviderFromUrl("https://app.sendgrid.com/settings/api_keys", ""));
        assertEquals("github", ConnectionAutoFetch.detectProviderFromUrl("https://github.com/settings/tokens", ""));
        assertEquals("cloudinary", ConnectionAutoFetch.detectProviderFromUrl("https://console.cloudinary.com/settings/api-keys", ""));
        assertEquals("gmail", ConnectionAutoFetch.detectProviderFromUrl("https://myaccount.google.com/apppasswords", ""));
        assertEquals("salesforce", ConnectionAutoFetch.detectProviderFromUrl("https://acme.my.salesforce.com/setup", ""));
        assertEquals("webhook", ConnectionAutoFetch.detectProviderFromUrl("https://example.com/page", "webhook"));
        assertEquals("webhook", ConnectionAutoFetch.detectProviderFromUrl("", "webhook"));
    }

    @Test public void extractsPlaidDashboardKeysLayoutWithSyntheticValues() {
        String client = "0123456789abcdef01234567";
        String secret = "89abcdef0123456789abcdef012345";
        String page = "Keys\nClient ID\nClient ID\n" + client + "\nSandbox secret\nSandbox secret\n" + secret
                + "\nProduction secret\nYou don't have access";
        Map<String, String> m = ConnectionAutoFetch.extract("plaid", page);
        assertEquals(client, m.get(RealBusinessConnectors.K_PLAID_CLIENT_ID));
        assertEquals(secret, m.get(RealBusinessConnectors.K_PLAID_SECRET));
        assertEquals("sandbox", m.get(RealBusinessConnectors.K_PLAID_ENV));
        // Same page scanned while browser was opened from the Webhook card: URL detection picks plaid.
        String prov = ConnectionAutoFetch.detectProviderFromUrl("https://dashboard.plaid.com/developers/keys", "webhook");
        assertEquals(secret, ConnectionAutoFetch.extract(prov, page).get(RealBusinessConnectors.K_PLAID_SECRET));
    }

    @Test public void maskNeverShowsFullKey() {
        String v = "sk_test_SAMPLEONLY0000000001";
        String masked = ConnectionAutoFetch.mask(v);
        assertFalse(masked.contains("SAMPLEONLY"));
        assertTrue(masked.endsWith("0001"));
    }

    @Test public void leadingAtSignMailHostNormalizes() {
        assertEquals("imap.gmail.com", Tools.normalizeMailHost("@gmail.com", "", false));
        assertEquals("smtp.gmail.com", Tools.normalizeMailHost("@gmail.com", "", true));
        assertEquals("imap.gmail.com", Tools.normalizeMailHost("@@gmail.com", "", false));
    }

    @Test public void versionIs492() throws Exception {
        String gradle = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("../app/build.gradle")));
        if (!new java.io.File("../app/build.gradle").exists()) gradle = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/build.gradle")));
        assertTrue(gradle.contains("versionCode 51"));
        assertTrue(gradle.contains("versionName '4.9.20'"));
    }
}
