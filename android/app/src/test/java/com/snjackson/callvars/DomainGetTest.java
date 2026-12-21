package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class DomainGetTest {
    @Test public void normalization() {
        assertEquals("mybrand.com", DomainGet.normalize("  HTTPS://www.MyBrand.com/about?x=1 "));
        assertEquals("mybrand", DomainGet.normalize("My Brand!"));
        assertEquals("my-brand.io", DomainGet.normalize("my-brand.IO"));
        assertEquals("brand", DomainGet.baseLabel("https://brand.co.uk/"));
    }

    @Test public void tldExpansion() {
        List<String> bare = DomainGet.expand("mybrand");
        assertEquals(6, bare.size());
        assertEquals("mybrand.com", bare.get(0));
        assertTrue(bare.contains("mybrand.ai"));
        assertTrue(bare.contains("mybrand.co"));
        List<String> tld = DomainGet.expand("mybrand.org");
        assertEquals("mybrand.org", tld.get(0));
        assertEquals(6, tld.size());
        assertFalse(tld.subList(1, tld.size()).contains("mybrand.org"));
        List<String> other = DomainGet.expand("shop.dev");
        assertEquals("shop.dev", other.get(0));
        assertEquals(7, other.size());
        assertTrue(DomainGet.expand("  ").isEmpty());
    }

    @Test public void rdapUrlsAndDecision() {
        assertEquals("https://rdap.verisign.com/com/v1/domain/a.com", DomainGet.rdapUrl("a.com"));
        assertEquals("https://rdap.verisign.com/net/v1/domain/a.net", DomainGet.rdapUrl("a.net"));
        assertEquals("https://rdap.publicinterestregistry.org/rdap/domain/a.org", DomainGet.rdapUrl("a.org"));
        assertEquals("https://rdap.org/domain/a.io", DomainGet.rdapUrl("a.io"));
        assertEquals(DomainGet.AVAILABLE, DomainGet.decide(404, true, false));
        assertEquals(DomainGet.TAKEN, DomainGet.decide(200, true, false));
        assertEquals(DomainGet.TAKEN, DomainGet.decide(404, true, true));
        assertEquals(DomainGet.VERIFY, DomainGet.decide(429, true, false));
        assertEquals(DomainGet.VERIFY, DomainGet.decide(-1, true, false));
        assertEquals(DomainGet.VERIFY, DomainGet.decide(404, false, false));
    }

    @Test public void rdapDetailsAndPorkbun() {
        String rdap = "{\"entities\":[{\"roles\":[\"registrar\"],\"vcardArray\":[\"vcard\",[[\"version\",{},\"text\",\"4.0\"],[\"fn\",{},\"text\",\"Example Registrar, Inc.\"]]]}],"
                + "\"events\":[{\"eventAction\":\"registration\",\"eventDate\":\"2020-01-01T00:00:00Z\"},{\"eventAction\":\"expiration\",\"eventDate\":\"2027-05-06T00:00:00Z\"}]}";
        String d = DomainGet.rdapDetails(rdap);
        assertTrue(d.contains("Example Registrar"));
        assertTrue(d.contains("2027-05-06"));
        String pb = DomainGet.parsePorkbunCheck("{\"status\":\"SUCCESS\",\"response\":{\"avail\":\"yes\",\"price\":\"11.08\",\"regularPrice\":\"11.08\",\"premium\":\"no\",\"additional\":{\"renewal\":{\"price\":\"11.08\"}}}}");
        assertTrue(pb.contains("available"));
        assertTrue(pb.contains("register $11.08"));
        assertTrue(pb.contains("renew $11.08"));
        assertTrue(DomainGet.parsePorkbunCheck("{\"status\":\"ERROR\",\"message\":\"Invalid API key.\"}").contains("Invalid API key"));
    }

    @Test public void wirePayloads() throws Exception {
        JSONArray recs = DomainGet.wireRecords("Owner");
        assertEquals(5, recs.length());
        for (int i = 0; i < recs.length(); i++) assertNotEquals("MX", recs.getJSONObject(i).getString("type"));
        assertEquals("CNAME", recs.getJSONObject(4).getString("type"));
        assertEquals("owner.github.io", recs.getJSONObject(4).getString("content"));
        JSONObject p = DomainGet.porkbunDnsPayload("k", "s", recs.getJSONObject(0));
        assertEquals("A", p.getString("type"));
        assertEquals("185.199.108.153", p.getString("content"));
        assertFalse(p.has("name"));
        JSONObject pw = DomainGet.porkbunDnsPayload("k", "s", recs.getJSONObject(4));
        assertEquals("www", pw.getString("name"));
        JSONObject c = DomainGet.cloudflareDnsPayload("brand.com", recs.getJSONObject(1));
        assertEquals("brand.com", c.getString("name"));
        assertFalse(c.getBoolean("proxied"));
        assertEquals("www.brand.com", DomainGet.cloudflareDnsPayload("brand.com", recs.getJSONObject(4)).getString("name"));
    }
}
