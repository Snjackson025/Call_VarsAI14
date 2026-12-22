package com.snjackson.callvars;

import org.json.JSONObject;
import org.junit.Test;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/** v4.9.25: Control Plane parsing, shard route parsing, URL / SSRF validation and orchestrator plan/verify state machine. */
public class CloudStackOrchestratorTest {
    static UaiEosEngines.Resp resp(int code, String body) {
        UaiEosEngines.Resp r = new UaiEosEngines.Resp();
        r.code = code; r.body = body; r.ms = 42;
        return r;
    }

    @Test public void backendUrlNormalization() {
        assertEquals("https://api.example.com", CloudStack.normalizeBase("api.example.com/"));
        assertEquals("http://203.0.113.5", CloudStack.normalizeBase(" http://203.0.113.5// "));
        assertNull(CloudStack.normalizeBase(""));
        assertNull(CloudStack.normalizeBase(null));
        assertNull(CloudStack.normalizeBase("https://"));
        assertNull(CloudStack.normalizeBase("https://user:pw@example.com"));
        assertTrue(CloudStack.isHttps("https://a.com"));
        assertFalse(CloudStack.isHttps("http://a.com"));
    }

    @Test public void ssrfAndProxyTargetValidation() throws Exception {
        assertNotNull(CloudStack.proxyTargetProblem("http://api.github.com/", null));
        assertNotNull(CloudStack.proxyTargetProblem("https://localhost/", null));
        assertNotNull(CloudStack.proxyTargetProblem("not a url", null));
        assertNotNull(CloudStack.proxyTargetProblem("https://api.github.com/", Arrays.asList(InetAddress.getByName("127.0.0.1"))));
        assertNotNull(CloudStack.proxyTargetProblem("https://api.github.com/", Arrays.asList(InetAddress.getByName("10.1.2.3"))));
        assertNotNull(CloudStack.proxyTargetProblem("https://api.github.com/", Arrays.asList(InetAddress.getByName("169.254.169.254"))));
        assertNotNull(CloudStack.proxyTargetProblem("https://api.github.com/", Arrays.asList(InetAddress.getByName("192.168.0.9"))));
        assertNotNull(CloudStack.proxyTargetProblem("https://api.github.com/", Arrays.asList(InetAddress.getByName("100.64.0.1"))));
        assertNull(CloudStack.proxyTargetProblem("https://api.github.com/", Arrays.asList(InetAddress.getByName("8.8.8.8"))));
    }

    @Test public void healthAndLoadBalancerParsing() throws Exception {
        UaiEosEngines.Resp h = resp(200, "{}");
        h.headers.put("x-load-balancer", "callvars-nginx");
        h.headers.put("x-upstream-server", "172.18.0.4:8080");
        h.headers.put("cf-ray", "abc123-IAD");
        h.headers.put("cf-cache-status", "DYNAMIC");
        String card = CloudStack.lbCard("https://api.example.com", h);
        assertTrue(card, card.contains("callvars-nginx"));
        assertTrue(card, card.contains("172.18.0.4:8080"));
        assertTrue(card, card.contains("CF-Ray abc123-IAD"));
        assertTrue(card, card.contains("DYNAMIC"));
        UaiEosEngines.Resp plain = resp(200, "{}");
        String p = CloudStack.lbCard("http://203.0.113.5", plain);
        assertTrue(p, p.contains("no Cloudflare headers"));
        assertTrue(p, p.contains("not https"));

        JSONObject health = new JSONObject("{\"serverId\":\"callvars-server-2\",\"hostname\":\"h2\",\"version\":\"4.9.25\",\"uptimeSec\":3725,"
                + "\"cpu\":{\"cores\":4,\"model\":\"Test CPU\",\"loadavg\":[0.5,0.4,0.3]},"
                + "\"memory\":{\"totalBytes\":8589934592,\"freeBytes\":4294967296},"
                + "\"dbTopology\":{\"primary\":\"pg-primary\",\"replica\":\"pg-replica\",\"shards\":[{\"name\":\"shard-0\",\"host\":\"pg-primary\"},{\"name\":\"shard-1\",\"host\":\"pg-shard-1\"}]}}");
        String s = CloudStack.serverCard(health);
        assertTrue(s, s.contains("callvars-server-2"));
        assertTrue(s, s.contains("4 cores"));
        assertTrue(s, s.contains("0.5, 0.4, 0.3"));
        assertTrue(s, s.contains("4.00 GB of 8.00 GB"));
        assertTrue(s, s.contains("1h 2m 5s"));
    }

    @Test public void shardRouteParsing() throws Exception {
        JSONObject health = new JSONObject("{\"dbTopology\":{\"primary\":\"pg-primary\",\"replica\":\"pg-replica\",\"shards\":[{\"name\":\"shard-0\",\"host\":\"pg-primary\"},{\"name\":\"shard-1\",\"host\":\"pg-shard-1\"}]}}");
        JSONObject w = new JSONObject("{\"key\":\"test\",\"op\":\"write\",\"shard\":\"shard-1\",\"target\":\"pg-shard-1\",\"targetRole\":\"shard-primary\"}");
        JSONObject r = new JSONObject("{\"key\":\"test\",\"op\":\"read\",\"shard\":\"shard-1\",\"target\":\"pg-replica\",\"targetRole\":\"read-replica\",\"fallback\":\"pg-shard-1\"}");
        String c = CloudStack.dbCard(health, w, r);
        assertTrue(c, c.contains("Primary: pg-primary"));
        assertTrue(c, c.contains("Read replica: pg-replica"));
        assertTrue(c, c.contains("shard-1 on pg-shard-1"));
        assertTrue(c, c.contains("write -> pg-shard-1 (shard-1)"));
        assertTrue(c, c.contains("read -> pg-replica (read-replica, fallback pg-shard-1)"));
        assertTrue(CloudStack.dbCard(new JSONObject(), null, null).contains("No dbTopology"));
    }

    @Test public void notConnectedMessageIsHonest() {
        assertEquals("Not Connected \u2014 deploy infra/ stack on your host and paste your Load Balancer / CDN URL", CloudStack.NOT_CONNECTED);
        assertTrue(CloudStack.planSystem().contains("not sentient AGI"));
    }

    @Test public void planParsingAssignsTools() throws Exception {
        String fence = "\u0060\u0060\u0060";
        String raw = fence + "json\n{\"steps\":[{\"title\":\"Outline\",\"tool\":\"reasoning\",\"instruction\":\"outline it\"},"
                + "{\"title\":\"Hash\",\"tool\":\"backend\",\"instruction\":\"hash it\"},"
                + "{\"title\":\"Weird\",\"tool\":\"magic\",\"instruction\":\"do it\"},"
                + "{\"title\":\"Empty\",\"tool\":\"code\",\"instruction\":\"\"}]}\n" + fence;
        List<CloudStack.Step> s = CloudStack.parsePlan(raw, true);
        assertEquals(3, s.size());
        assertEquals("backend", s.get(1).tool);
        assertEquals("reasoning", s.get(2).tool);
        List<CloudStack.Step> nb = CloudStack.parsePlan(raw, false);
        assertEquals("code", nb.get(1).tool);
        try { CloudStack.parsePlan("no json", true); fail("should reject"); } catch (Exception expected) { }
        try { CloudStack.parsePlan("{\"steps\":[]}", true); fail("should reject"); } catch (Exception expected) { }
    }

    @Test public void verifyParsingAndStateMachine() {
        CloudStack.Step s = new CloudStack.Step();
        assertTrue(CloudStack.parseVerify("{\"ok\":true,\"reason\":\"good\"}", s));
        assertTrue(s.verify.startsWith("Verified"));
        s.attempts = 1;
        assertEquals("next", CloudStack.nextState(s, true));
        assertEquals("done", s.status);

        CloudStack.Step f = new CloudStack.Step();
        f.attempts = 1;
        assertFalse(CloudStack.parseVerify("{\"ok\":false,\"reason\":\"missing\",\"fix\":\"add it\"}", f));
        assertTrue(f.verify.contains("Fix: add it"));
        assertEquals("retry", CloudStack.nextState(f, false));
        f.attempts = 2;
        assertEquals("stop", CloudStack.nextState(f, false));
        assertEquals("failed", f.status);

        CloudStack.Step t = new CloudStack.Step();
        assertTrue(CloudStack.parseVerify("Yes, it looks right", t));
        assertFalse(CloudStack.parseVerify("No", t));

        List<CloudStack.Step> all = Arrays.asList(s, f);
        assertTrue(CloudStack.summary("g", all).startsWith("Orchestrator finished 1 of 2 steps."));
        assertTrue(CloudStack.whatsNext(all).contains("did not pass"));
        assertTrue(CloudStack.whatsNext(Arrays.asList(s)).startsWith("What's next: review"));
    }
}
