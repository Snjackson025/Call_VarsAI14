package com.snjackson.callvars;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/** v4.9.33: Terminal engine, fast-path intents, brain rules, tap-through planning, daily reports, lead enrichment. */
public class TerminalBrowserBrainTest {

    static File src(String name) {
        File d = new File("src/main/java/com/snjackson/callvars");
        if (!d.isDirectory()) d = new File("app/src/main/java/com/snjackson/callvars");
        return new File(d, name);
    }
    static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), "UTF-8"); }

    @Test public void localShellRunsInWorkspace() throws Exception {
        File ws = Files.createTempDirectory("cvws").toFile();
        TerminalEngine e = new TerminalEngine(new TerminalEngine.MemStore(), ws);
        String out = e.run("uname -s", 15, null);
        assertTrue(out, out.toLowerCase().contains("linux"));
        assertTrue(out, out.contains("[exit 0]"));
        String pwd = e.run("pwd; echo hello-cv", 15, null);
        assertTrue(pwd, pwd.contains(ws.getCanonicalPath()) || pwd.contains(ws.getAbsolutePath()));
        assertTrue(pwd, pwd.contains("hello-cv"));
        String k = e.run("kernel", 15, null);
        assertTrue(k, k.contains("Active Server: Local Phone Kernel"));
    }

    @Test public void timeoutStopsLongCommand() {
        TerminalEngine e = new TerminalEngine(new TerminalEngine.MemStore(), new File(System.getProperty("java.io.tmpdir")));
        long t0 = System.currentTimeMillis();
        String out = e.run("sleep 20", 2, null);
        assertTrue("took " + (System.currentTimeMillis() - t0), System.currentTimeMillis() - t0 < 10000);
        assertTrue(out, out.contains("stopped"));
    }

    @Test public void switchServerPersists() {
        TerminalEngine.MemStore st = new TerminalEngine.MemStore();
        TerminalEngine e = new TerminalEngine(st, null);
        assertEquals("local", e.active());
        e.setUrl("server2", "example.org");
        e.setUrl("custom", "https://custom.example.com/");
        assertTrue(e.switchTo("server 1").contains("CallVars Server 1"));
        assertEquals("server1", e.active());
        e.switchTo("server 2");
        assertEquals("server2", new TerminalEngine(st, null).active());
        assertEquals("https://example.org", e.urlFor("server2"));
        e.switchTo("load balancer");
        assertEquals("lb", e.active());
        e.switchTo("termux");
        assertEquals("http://127.0.0.1:8080", e.urlFor("termux"));
        e.switchTo("custom");
        assertEquals("https://custom.example.com", e.urlFor("custom"));
        e.run("switch local", 5, null);
        assertEquals("local", e.active());
        assertTrue(e.switchTo("nonsense xyz").startsWith("Unknown server"));
    }

    @Test public void terminalIntents() {
        for (String s : new String[]{"open terminal", "open your terminal", "command prompt", "show kernel", "kernel", "I thought I asked for a Terminal", "open the command prompt screen"}) {
            ScreenIntents.Intent i = ScreenIntents.terminal(s);
            assertNotNull(s, i);
            assertEquals(s, "terminal", i.screen);
        }
        ScreenIntents.Intent sw = ScreenIntents.terminal("switch server");
        assertNotNull(sw);
        assertEquals("switch", sw.mode);
        ScreenIntents.Intent sw2 = ScreenIntents.terminal("switch to server 2");
        assertNotNull(sw2);
        assertEquals("server2", sw2.arg);
        ScreenIntents.Intent run = ScreenIntents.terminal("run uname -a in the terminal");
        assertNotNull(run);
        assertEquals("run", run.mode);
        assertNull(ScreenIntents.terminal("what's the weather"));
    }

    @Test public void browserIntents() {
        for (String s : new String[]{"open browser", "open your browser", "tap through", "open tap through browser", "open and tapp through browser", "browser"}) {
            ScreenIntents.Intent i = ScreenIntents.browser(s);
            assertNotNull(s, i);
            assertEquals(s, "browser", i.screen);
        }
        ScreenIntents.Intent b = ScreenIntents.browser("browse example.com");
        assertNotNull(b);
        assertEquals("browse", b.mode);
        assertEquals("example.com", b.arg);
        ScreenIntents.Intent g = ScreenIntents.browser("tap through and click generate");
        assertNotNull(g);
        assertEquals("tap", g.mode);
        assertNull(ScreenIntents.browser("open workspace"));
    }

    @Test public void keyRequests() {
        assertEquals("kalshi", ScreenIntents.keyRequest("get my Kalshi key"));
        assertNotNull(ScreenIntents.keyRequest("get a key"));
        assertEquals("rundown", ScreenIntents.keyRequest("get a BetMGM / TheRundown / Odds API key"));
        assertEquals("Kalshi", ScreenIntents.portal("kalshi")[0]);
        assertEquals("https://kalshi.com/account/profile", ScreenIntents.portal("get my kalshi key")[1]);
        assertNull(ScreenIntents.keyRequest("list my keys"));
    }

    @Test public void brainRulesInPrompt() throws Exception {
        String persona = LiveConversation.personaPrompt("CallVars");
        assertTrue(persona.contains("Terminal, Kernel & Switch Server"));
        assertTrue(persona.contains("Open & Tap-Through Browser"));
        assertTrue(persona.contains("PROACTIVE EXECUTION RULE"));
        assertTrue(persona.contains("What would you like me to do next?"));
        assertTrue(persona.contains("DO IT YOURSELF RULE"));
        assertTrue(persona.contains("click here"));
        assertTrue(persona.contains("end-to-end"));
        assertTrue(persona.contains("NO CALENDAR POSTPONING RULE"));
        assertTrue(persona.contains("DO IT NOW"));
        String tools = read(src("Tools.java"));
        assertTrue(tools.contains("NEVER use this to postpone"));
        File iph = new File("../../iphone/index.html");
        if (!iph.exists()) iph = new File("../iphone/index.html");
        if (!iph.exists()) iph = new File("iphone/index.html");
        String h = read(iph);
        assertTrue(h.contains("NO CALENDAR POSTPONING RULE"));
        assertTrue(h.contains("DO IT YOURSELF RULE"));
        assertTrue(h.contains("Terminal, Kernel &amp; Server"));
        assertTrue(h.contains("Open &amp; Tap-Through Browser"));
        assertTrue(h.contains("4.9.33"));
    }

    @Test public void passiveFillerStripped() {
        assertEquals("Done. I saved the file.", ScreenIntents.stripPassive("Done. I saved the file. Let me know what you want to do next!"));
        assertEquals("Here is the report.", ScreenIntents.stripPassive("Here is the report. What would you like me to do next?"));
        assertEquals("Opened the browser.", ScreenIntents.stripPassive("Opened the browser."));
    }

    @Test public void tapThroughPlanning() {
        assertEquals("sunny day", TapThroughPilot.textToEnter("enter the prompt \"sunny day\" and click generate"));
        assertEquals("example.com", TapThroughPilot.urlIn("go to example.com and click login"));
        String snap = "URL: x\nCheckpoint: NONE\nInteractive Elements:\n[1] textarea: \"Describe your image\"\n[2] button: \"Generate\"\n";
        List<String> done = new ArrayList<>();
        TapThroughPilot.Action a = TapThroughPilot.heuristic("enter the prompt \"a cat\" and click generate", snap, done);
        assertEquals("type", a.kind);
        assertEquals("1", a.target);
        done.add("typed");
        TapThroughPilot.Action b = TapThroughPilot.heuristic("enter the prompt \"a cat\" and click generate", snap, done);
        assertEquals("click", b.kind);
        assertEquals("2", b.target);
        assertEquals("PASSWORD", TapThroughPilot.checkpoint("Checkpoint: PASSWORD\n"));
        java.util.Map<String, String> k = TapThroughPilot.findKeys("kalshi", "Key ID 123e4567-e89b-12d3-a456-426614174000");
        assertEquals("123e4567-e89b-12d3-a456-426614174000", k.get("kalshi_key_id"));
    }

    @Test public void dailyReportSchedule() {
        DailyReport.MemStore s = new DailyReport.MemStore();
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(2026, java.util.Calendar.DECEMBER, 25, 9, 0, 0);
        long nine = c.getTimeInMillis();
        assertFalse(DailyReport.due(s, nine));
        DailyReport.schedule(s, 8, 0);
        assertTrue(s.getBool(DailyReport.K_ENABLED, false));
        assertEquals(8, DailyReport.hour(s));
        assertTrue(DailyReport.due(s, nine));
        DailyReport.markDelivered(s, nine);
        assertFalse(DailyReport.due(s, nine));
        c.set(java.util.Calendar.HOUR_OF_DAY, 7);
        assertFalse(DailyReport.due(s, c.getTimeInMillis()));
        assertTrue(DailyReport.nextTrigger(s, c.getTimeInMillis()) > c.getTimeInMillis());
        assertArrayEquals(new int[]{19, 30}, DailyReport.parseTime("schedule a daily report at 7:30 pm"));
        assertTrue(DailyReport.isRequest("give me a daily report"));
        assertTrue(DailyReport.isRequest("daily briefing"));
        assertTrue(DailyReport.isStop("stop the daily report"));
        String report = "\uD83D\uDCCB Daily Report\nKEYS & HEALTH\n- ok";
        assertFalse(report.trim().isEmpty());
    }

    @Test public void leadContactExtraction() {
        String html = "<a href=\"tel:+1 (512) 555-0147\">Call</a> <a href=\"mailto:Hello@RealBiz.com\">Email</a>"
                + "<img src='logo.png'> pixel@2x.png hannah.h@example.com x@example.com y@wixpress.com z@sentry.io nospam noreply@realbiz.com"
                + "<p>Office: 512.555.0199</p><img src=\"banner.jpg\">";
        List<String> em = LeadEnricher.emails(html);
        assertTrue(em.toString(), em.contains("hello@realbiz.com"));
        for (String e : em) assertFalse(e, e.contains("example.com") || e.contains("wixpress") || e.contains("sentry") || e.endsWith(".png") || e.startsWith("noreply@"));
        List<String> ph = LeadEnricher.phones(html);
        assertTrue(ph.toString(), ph.contains("(512) 555-0147"));
        assertTrue(ph.toString(), ph.contains("(512) 555-0199"));
        assertEquals("", LeadEnricher.cleanPhone("123"));
        List<LeadEnricher.Lead> ls = new ArrayList<>();
        LeadEnricher.Lead a = new LeadEnricher.Lead(); a.name = "none";
        LeadEnricher.Lead b = new LeadEnricher.Lead(); b.name = "contact"; b.phone = "(512) 555-0147";
        ls.add(a); ls.add(b);
        LeadEnricher.sort(ls);
        assertEquals("contact", ls.get(0).name);
        String[] q = LeadEnricher.request("find leads: plumbers in Dallas");
        assertNotNull(q);
        assertEquals("plumbers", q[0]);
        assertEquals("dallas", q[1]);
    }
}
