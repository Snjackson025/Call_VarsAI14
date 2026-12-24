package com.snjackson.callvars;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

/** v4.9.27 Pack 1: Teachable Skills, n8n workflow JSON, GitHub repo ranking, Own Key Generator. */
public class Pack1SkillsDevTest {
    static File tmp() throws Exception { return Files.createTempDirectory("pack1").toFile(); }

    @Test public void skillsCrudAndJsonRoundTrip() throws Exception {
        File ws = tmp();
        SkillsEngine e = new SkillsEngine(ws);
        e.load();
        assertEquals("3 starter templates", 3, e.skills.size());
        assertNotNull(e.findByName("n8n Webhook Automator"));
        assertNotNull(e.findByName("GitHub Tool Evaluator"));
        assertNotNull(e.findByName("Client Intake Checklist"));

        SkillsEngine.Skill s = new SkillsEngine.Skill();
        s.name = "Paystub Maker"; s.goal = "Make a paystub PDF"; s.triggerPhrase = "make a paystub";
        s.steps.add("Ask for hours"); s.steps.add("Compute pay\twith \"quotes\" and unicode \u2713");
        s = e.upsert(s);
        assertEquals(4, e.skills.size());
        s.goal = "Make a paystub spreadsheet";
        e.upsert(s);
        assertEquals(4, e.skills.size());

        SkillsEngine e2 = new SkillsEngine(ws);
        e2.load();
        assertEquals(4, e2.skills.size());
        SkillsEngine.Skill r = e2.findByName("paystub maker");
        assertEquals("Make a paystub spreadsheet", r.goal);
        assertEquals(2, r.steps.size());
        assertEquals("Compute pay\twith \"quotes\" and unicode \u2713", r.steps.get(1));

        assertEquals(1, e2.search("paystub").size());
        assertEquals(0, e2.search("zzz-nothing").size());
        assertTrue(e2.linkRepo(r.id, "owner/repo"));
        assertEquals("owner/repo", e2.find(r.id).linkedRepos.get(0));

        String json = e2.exportJson();
        new JSONObject(json);
        SkillsEngine e3 = new SkillsEngine(tmp());
        e3.load();
        int n = e3.importJson(json);
        assertEquals(4, n);
        assertEquals(7, e3.skills.size());

        assertTrue(e2.delete(r.id));
        assertEquals(3, e2.skills.size());
        SkillsEngine e4 = new SkillsEngine(ws);
        e4.load();
        assertEquals(3, e4.skills.size());
    }

    @Test public void skillRunPromptHasOrderedStepsAndTriggerMatches() throws Exception {
        SkillsEngine e = new SkillsEngine(tmp());
        e.load();
        SkillsEngine.Skill s = e.findByName("Client Intake Checklist");
        String p = SkillsEngine.runPrompt(s);
        assertTrue(p.contains("1. " + s.steps.get(0)));
        assertTrue(p.indexOf("1. ") < p.indexOf("2. "));
        assertTrue(p.contains("approval"));
        assertEquals(s.id, e.matchTrigger("please run client intake checklist now").id);
        assertNull(e.matchTrigger("what is the weather"));
        e.logRun(s, "test");
        assertTrue(e.runLog().contains("Client Intake Checklist"));
    }

    @Test public void n8nWorkflowJsonIsValidForEveryCombination() throws Exception {
        for (String trig : new String[]{"webhook", "schedule"}) for (String act : new String[]{"http", "ai"}) {
            String j = N8nLab.buildWorkflow("Lead Intake " + trig, trig, act, "https://example.com/hook", "Summarize \"this\"");
            assertTrue(trig + "/" + act, N8nLab.validate(j));
            JSONObject wf = new JSONObject(j);
            String types = wf.getJSONArray("nodes").toString();
            assertTrue(types.contains(trig.equals("webhook") ? "n8n-nodes-base.webhook" : "n8n-nodes-base.scheduleTrigger"));
            assertTrue(types.contains("n8n-nodes-base.httpRequest"));
            if (trig.equals("webhook")) assertTrue(types.contains("respondToWebhook"));
            assertFalse("no secrets in workflow", j.toLowerCase().contains("bearer sk-"));
        }
        assertFalse(N8nLab.validate("{\"name\":\"x\",\"nodes\":[],\"connections\":{}}"));
        File ws = tmp();
        File f = N8nLab.saveWorkflow(ws, "Lead Intake!", N8nLab.buildWorkflow("Lead Intake!", "webhook", "http", "", ""));
        assertEquals("lead-intake.n8n.json", f.getName());
        assertTrue(N8nLab.validate(SkillsEngine.read(f)));
        assertEquals("https://n8n.example.com", N8nLab.normalizeUrl("n8n.example.com/"));
    }

    @Test public void githubSearchParsingAndQualityRanking() throws Exception {
        String json = "{\"total_count\":3,\"items\":["
            + "{\"full_name\":\"old/abandoned\",\"html_url\":\"https://github.com/old/abandoned\",\"description\":\"webhook queue\",\"stargazers_count\":900,\"language\":\"Go\",\"license\":null,\"pushed_at\":\"2018-01-01T00:00:00Z\",\"default_branch\":\"master\",\"archived\":true},"
            + "{\"full_name\":\"good/n8n-queue\",\"html_url\":\"https://github.com/good/n8n-queue\",\"description\":\"n8n webhook queue worker\",\"stargazers_count\":5000,\"language\":\"TypeScript\",\"license\":{\"spdx_id\":\"MIT\"},\"pushed_at\":\"2026-12-01T00:00:00Z\",\"default_branch\":\"main\"},"
            + "{\"full_name\":\"small/unrelated\",\"html_url\":\"https://github.com/small/unrelated\",\"description\":\"a game\",\"stargazers_count\":3,\"language\":null,\"license\":null,\"pushed_at\":\"2024-01-01T00:00:00Z\",\"default_branch\":\"main\"}]}";
        List<GithubRepoFinder.Repo> repos = GithubRepoFinder.parseSearch(json);
        assertEquals(3, repos.size());
        GithubRepoFinder.Repo g = repos.get(1);
        assertEquals("good/n8n-queue", g.fullName);
        assertEquals(5000, g.stars);
        assertEquals("MIT", g.license);
        assertEquals("TypeScript", g.language);
        assertEquals("", repos.get(2).language);
        assertEquals("https://github.com/good/n8n-queue/archive/refs/heads/main.zip", g.zipUrl());
        long now = java.time.Instant.parse("2026-12-24T00:00:00Z").toEpochMilli();
        List<GithubRepoFinder.Repo> ranked = GithubRepoFinder.rank(repos, "n8n webhook queue", now);
        assertEquals("good/n8n-queue", ranked.get(0).fullName);
        assertEquals("small/unrelated", ranked.get(2).fullName);
        assertTrue(ranked.get(0).score > ranked.get(1).score);
        assertTrue(ranked.get(0).score <= 100);
        assertTrue(GithubRepoFinder.searchUrl("n8n webhook queue").contains("q=n8n+webhook+queue"));
        assertTrue(GithubRepoFinder.searchUrl("x").endsWith("&sort=stars&order=desc&per_page=8"));
    }

    @Test public void ownKeyGeneratorFormatsAndEntropy() throws Exception {
        String k = OwnKeyGen.apiKey("cv_live_", false);
        assertTrue(k, k.startsWith("cv_live_"));
        assertEquals(43, k.length() - "cv_live_".length());
        assertTrue(k.substring(8).matches("[A-Za-z0-9_\\-]+"));
        String kh = OwnKeyGen.apiKey("cv_test_", true);
        assertTrue(kh.matches("cv_test_[0-9a-f]{64}"));
        assertEquals("my.prefix-1", OwnKeyGen.cleanPrefix(" my.prefix-1! "));
        String b = OwnKeyGen.bearerToken();
        assertTrue(b.matches("[0-9a-f]{64}"));
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) { assertTrue(seen.add(OwnKeyGen.bearerToken())); assertTrue(seen.add(OwnKeyGen.uuidV4())); }
        for (int i = 0; i < 50; i++) assertTrue(OwnKeyGen.isUuidV4(OwnKeyGen.uuidV4()));
        assertFalse(OwnKeyGen.isUuidV4("00000000-0000-0000-0000-000000000000"));
        String secret = OwnKeyGen.hmacSecret();
        assertTrue(secret.matches("[0-9a-f]{64}"));
        // RFC 4231 test case 2
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843", OwnKeyGen.hmacSha256Hex("Jefe", "what do ya want for nothing?"));
    }

    @Test public void versionBumped() throws Exception {
        File g = new File("build.gradle");
        if (!g.exists()) g = new File("app/build.gradle");
        String s = new String(Files.readAllBytes(g.toPath()), "UTF-8");
        assertTrue(s.contains("versionCode 59"));
        assertTrue(s.contains("versionName '4.9.28'"));
    }
}
