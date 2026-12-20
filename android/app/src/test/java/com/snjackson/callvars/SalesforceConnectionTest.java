package com.snjackson.callvars;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static org.junit.Assert.*;

/** v4.9.7 Salesforce live test. Synthetic values only. */
public class SalesforceConnectionTest {

    @Test public void normalizesDomainUrls() {
        String want = "https://example-dev-ed.develop.my.salesforce.com";
        assertEquals(want, RealBusinessConnectors.normalizeSalesforceOrigin("example-dev-ed.develop.my.salesforce.com"));
        assertEquals(want, RealBusinessConnectors.normalizeSalesforceOrigin("https://example-dev-ed.develop.my.salesforce.com/"));
        assertEquals(want, RealBusinessConnectors.normalizeSalesforceOrigin("  https://example-dev-ed.develop.my.salesforce.com/lightning/setup/ExternalClientAppManager/home "));
        assertEquals(want, RealBusinessConnectors.normalizeSalesforceOrigin("http://Example-Dev-Ed.develop.my.salesforce.com"));
        assertEquals("", RealBusinessConnectors.normalizeSalesforceOrigin(""));
        assertEquals("", RealBusinessConnectors.normalizeSalesforceOrigin(null));
    }

    @Test public void encodesOauthFormBody() throws Exception {
        String body = RealBusinessConnectors.salesforceTokenBody("key+with space/slash", "sec&ret=1");
        assertEquals("grant_type=client_credentials&client_id=key%2Bwith+space%2Fslash&client_secret=sec%26ret%3D1", body);
    }

    @Test public void everyConnectionsCardIdIsRecognized() throws Exception {
        String ui = new String(Files.readAllBytes(Paths.get("src/main/java/com/snjackson/callvars/RealBusinessUi.java")), StandardCharsets.UTF_8);
        Set<String> ids = new LinkedHashSet<>();
        Matcher m = Pattern.compile("addConnCard\\(root, \"[^\"]+\", \"([a-z_]+)\"").matcher(ui);
        while (m.find()) ids.add(m.group(1));
        assertTrue("found cards: " + ids, ids.size() >= 12);
        assertTrue(ids.contains("salesforce"));
        ids.add("resend"); ids.add("sendgrid"); ids.add("gmail");
        RealBusinessConnectors biz = new RealBusinessConnectors(RealBusinessConnectors.fromMap(new HashMap<>()),
                new RealBusinessConnectors.CrmStore(Files.createTempDirectory("crm").toFile()));
        for (String id : ids) {
            RealBusinessConnectors.Result r = biz.testConnection(id);
            assertFalse(id + " -> " + r.formatted(), r.formatted().contains("Unknown connector"));
        }
    }
}
