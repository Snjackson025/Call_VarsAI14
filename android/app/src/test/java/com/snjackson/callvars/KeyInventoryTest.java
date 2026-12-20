package com.snjackson.callvars;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

/** v4.9.14: key inventory catalog, masking, health/renewal rules, task matching and export. Synthetic values only. */
public class KeyInventoryTest {
    @Test public void catalogIsOrderedCompleteAndUnique() {
        List<KeyInventory.Entry> cat = KeyInventory.catalog();
        assertTrue(cat.size() >= 50);
        Set<String> ids = new HashSet<>();
        int last = 0;
        Set<String> cats = new HashSet<>();
        for (KeyInventory.Entry e : cat) {
            assertTrue("duplicate " + e.id, ids.add(e.id));
            int idx = KeyInventory.categoriesOf().indexOf(e.category);
            assertTrue(e.id + " category", idx >= 0);
            assertTrue("out of order " + e.id, idx >= last);
            last = idx;
            cats.add(e.category);
            assertFalse(e.id + " provides", e.provides.trim().isEmpty());
            assertFalse(e.id + " renewal", e.renewalPolicy.trim().isEmpty());
            assertTrue(e.id + " caps", e.caps.length > 0);
            assertTrue(e.id + " storage", e.storage.length > 0);
        }
        for (String c : KeyInventory.CATEGORIES) assertTrue(c, cats.contains(c));
        for (String need : new String[]{"openai", "gemini", "xai", "anthropic", "groq", "openrouter", "deepseek", "mistral", "perplexity",
                "elevenlabs", "replicate", "salesforce", "hubspot", "twilio", "vapi", "github", "gmail", "resend", "sendgrid", "cloudinary",
                "stripe", "plaid", "mercury", "square", "paypal", "cashapp", "venmo", "chime", "live_youtube", "live_facebook",
                "live_instagram", "live_tiktok", "live_twitch", "live_kick", "live_x", "live_custom", "live_tagged"})
            assertTrue("missing " + need, ids.contains(need));
    }

    @Test public void maskingNeverShowsTheSecret() {
        String secret = "sk-test-SYNTHETIC-9876";
        assertEquals("\u2022\u2022\u2022\u20229876", KeyInventory.mask(secret));
        assertFalse(KeyInventory.mask(secret).contains("SYNTHETIC"));
        assertEquals("\u2022\u2022\u2022\u2022", KeyInventory.mask("short"));
        assertEquals("", KeyInventory.mask(""));
    }

    private static KeyInventory.Row row(String id, String status, boolean configured, String masked) {
        KeyInventory.Row r = new KeyInventory.Row();
        for (KeyInventory.Entry e : KeyInventory.catalog()) if (e.id.equals(id)) r.e = e;
        r.status = status; r.configured = configured; r.masked = masked; r.label = r.e.label; r.savedAt = 1000L;
        return r;
    }

    @Test public void exportAndDigestStyleTextStayMasked() {
        String raw = "FB-SYNTHETICKEY-4321";
        List<KeyInventory.Row> rows = new ArrayList<>();
        rows.add(row("live_facebook", KeyInventory.RENEW, true, KeyInventory.mask(raw)));
        rows.add(row("twilio", KeyInventory.NOT_SET, false, ""));
        String out = KeyInventory.exportText(rows, "all");
        assertFalse(out.contains(raw));
        assertTrue(out.contains("\u2022\u2022\u2022\u20224321"));
        assertTrue(out.contains("5. Live Streaming (RTMP)"));
        assertTrue(out.indexOf("Twilio phone & SMS") < out.indexOf("Facebook Live stream key"));
        assertTrue(out.contains("Provides: Broadcasts live video"));
        assertTrue(out.contains("Per-session key"));
        assertTrue(KeyInventory.exportText(rows, "missing").contains("Twilio"));
        assertFalse(KeyInventory.exportText(rows, "missing").contains("Facebook Live"));
    }

    @Test public void statusRules() {
        long now = 200 * KeyInventory.DAY;
        assertEquals(KeyInventory.NOT_SET, KeyInventory.statusOf(false, true, true, false, 0, 90, now));
        assertEquals(KeyInventory.UNTESTED, KeyInventory.statusOf(true, false, false, false, now, 90, now));
        assertEquals(KeyInventory.WORKING, KeyInventory.statusOf(true, true, true, false, now - 10 * KeyInventory.DAY, 90, now));
        assertEquals(KeyInventory.BROKEN, KeyInventory.statusOf(true, true, false, false, now, 90, now));
        assertEquals(KeyInventory.BROKEN, KeyInventory.statusOf(true, true, false, true, now, 0, now));
        assertEquals(KeyInventory.RENEW, KeyInventory.statusOf(true, true, true, false, now - 91 * KeyInventory.DAY, 90, now));
        assertEquals(KeyInventory.RENEW, KeyInventory.statusOf(true, true, true, true, now, 0, now));
        assertEquals(KeyInventory.WORKING, KeyInventory.statusOf(true, true, true, false, now - 20 * KeyInventory.DAY, 30, now));
        assertEquals(KeyInventory.RENEW, KeyInventory.statusOf(true, true, true, false, now - 31 * KeyInventory.DAY, 30, now));
    }

    @Test public void taskMatching() {
        assertEquals("sms", KeyInventory.capabilityFor("send sms"));
        assertEquals("media_upload", KeyInventory.capabilityFor("upload video"));
        assertEquals("crm", KeyInventory.capabilityFor("sync crm"));
        assertEquals("payments", KeyInventory.capabilityFor("take payments"));
        assertEquals("live_stream", KeyInventory.capabilityFor("stream to youtube"));
        assertEquals("images", KeyInventory.capabilityFor("generate images"));
        assertEquals("", KeyInventory.capabilityFor("fly to the moon"));
        assertEquals("twilio", covers("sms").get(0));
        assertTrue(covers("media_upload").contains("cloudinary"));
        assertTrue(covers("crm").containsAll(java.util.Arrays.asList("salesforce", "hubspot")));
        assertTrue(covers("payments").containsAll(java.util.Arrays.asList("stripe", "square", "paypal", "cashapp", "venmo")));
        assertTrue(covers("live_stream").containsAll(java.util.Arrays.asList("live_youtube", "live_facebook", "live_custom")));
    }

    private static List<String> covers(String cap) {
        List<String> out = new ArrayList<>();
        for (KeyInventory.Entry e : KeyInventory.catalog()) if (KeyInventory.hasCap(e, cap)) out.add(e.id);
        return out;
    }

    @Test public void perSessionPlatforms() {
        for (KeyInventory.Entry e : KeyInventory.catalog()) {
            if (e.id.equals("live_facebook") || e.id.equals("live_instagram") || e.id.equals("live_tiktok") || e.id.equals("live_x"))
                assertTrue(e.id, e.perSession);
            if (e.id.equals("live_youtube")) assertFalse(e.perSession);
        }
    }
}
