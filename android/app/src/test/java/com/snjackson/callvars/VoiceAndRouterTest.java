package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

/** v4.9.16: tool slimming, one male voice, compact key digest, and call questions not dropped as echo. */
public class VoiceAndRouterTest {
    private static File src(String name) {
        File d = new File("src/main/java/com/snjackson/callvars");
        if (!d.isDirectory()) d = new File("app/src/main/java/com/snjackson/callvars");
        return new File(d, name);
    }

    private static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), "UTF-8"); }

    private static JSONArray allTools() throws Exception {
        JSONArray a = new JSONArray();
        Pattern p = Pattern.compile("fn\\(\\s*\"([a-z_0-9]+)\"");
        Set<String> seen = new HashSet<>();
        for (File f : src("").listFiles((dir, n) -> n.endsWith(".java"))) {
            Matcher m = p.matcher(read(f));
            while (m.find()) if (seen.add(m.group(1))) a.put(Tools.fn(m.group(1), "description of " + m.group(1), new JSONObject(), (String[]) null));
        }
        return a;
    }

    private static Set<String> names(JSONArray a) {
        Set<String> s = new HashSet<>();
        for (int i = 0; i < a.length(); i++) s.add(ToolRouter.nameOf(a.optJSONObject(i)));
        return s;
    }

    @Test public void weatherGetsSmallCoreSet() throws Exception {
        JSONArray all = allTools();
        assertTrue(all.length() > 100);
        JSONArray w = ToolRouter.selectToolsForMessage("What's the weather?", all, true);
        System.out.println("all=" + all.length() + " weather=" + w.length() + " allChars=" + all.toString().length() + " weatherChars=" + w.toString().length());
        assertTrue("weather tools " + w.length(), w.length() <= 20);
        Set<String> n = names(w);
        assertTrue(n.contains("get_weather"));
        assertTrue(n.contains("web_search"));
        assertTrue(n.contains("manage_keys"));
        assertTrue(w.length() <= 128);
    }

    @Test public void businessAndLivePacksAreAddedWhenMentioned() throws Exception {
        JSONArray all = allTools();
        Set<String> biz = names(ToolRouter.selectToolsForMessage("Check my Salesforce leads and Stripe balance", all, false));
        assertTrue(biz.contains("crm_list_customers"));
        assertTrue(biz.contains("check_bank_balance"));
        Set<String> live = names(ToolRouter.selectToolsForMessage("Go live on YouTube", all, true));
        assertTrue(live.contains("live_studio"));
        assertTrue(live.size() <= 128);
        JSONArray help = ToolRouter.selectToolsForMessage("what can you do", all, false);
        assertEquals(all.length(), help.length());
    }

    @Test public void oneMaleVoiceDefaults() throws Exception {
        assertTrue(MaleVoice.isFemaleAiVoice("nova"));
        assertTrue(MaleVoice.isFemaleAiVoice("shimmer"));
        assertTrue(MaleVoice.isFemaleAiVoice("alloy"));
        assertFalse(MaleVoice.isFemaleAiVoice("onyx"));
        assertEquals(0.90f, MaleVoice.MALE_PITCH, 0.001f);
        String ai = read(src("AiClient.java"));
        assertTrue(ai.contains("MaleVoice.isFemaleAiVoice(voice) ? \"onyx\" : voice"));
        String live = read(src("LiveConversation.java"));
        assertTrue(live.contains("MaleVoice.apply(tts);   // v4.9.16"));
        assertTrue(live.contains("aiVoice = \"onyx\""));
        for (String f : new String[]{"VoiceGuide.java", "Glasses.java", "SpokenGuide.java"})
            assertTrue(f, read(src(f)).contains("MaleVoice.apply"));
    }

    @Test public void promptRuleAndCompactDigestCode() throws Exception {
        String live = read(src("LiveConversation.java"));
        assertTrue(live.contains("NEVER recite a list of your features"));
        String ki = read(src("KeyInventory.java"));
        assertTrue(ki.contains("Call manage_keys for full details"));
        assertTrue(ki.contains("Not set: \").append(missing)"));
        String brain = read(src("Brain.java"));
        assertTrue(brain.contains("shortKnowledge"));
    }

    @Test public void callQuestionsAreNotDroppedAsEcho() {
        OrchestratorGuard.EchoFilter f = new OrchestratorGuard.EchoFilter();
        long now = 1_000_000L;
        f.recordAssistantSpoken("I can check the weather, read your email, and tell you what's the weather like anywhere.", now);
        assertEquals("What's the weather?", f.cleanAndFilter("What's the weather?", now + 2000));
        assertEquals("whats the weather", f.cleanAndFilter("whats the weather", now + 2000));
        // Plain echo of the assistant's own words is still dropped.
        f.recordAssistantSpoken("Sure, the forecast says sunny skies all afternoon today.", now + 3000);
        assertNull(f.cleanAndFilter("sunny skies all afternoon today", now + 4000));
    }
}
