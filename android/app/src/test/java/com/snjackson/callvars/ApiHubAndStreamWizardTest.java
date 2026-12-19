package com.snjackson.callvars;

import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class ApiHubAndStreamWizardTest {

    @Test
    public void apiHubHas34UniqueHttpsProvidersAndSmartDiscovery() {
        List<ApiHub.ApiProvider> all = ApiHub.all();
        assertTrue("Expected at least 34 API providers, got " + all.size(), all.size() >= 34);

        Set<String> ids = new HashSet<>();
        for (ApiHub.ApiProvider p : all) {
            assertTrue("Duplicate provider id: " + p.id, ids.add(p.id));
            assertTrue("Key URL must be HTTPS for " + p.id, p.keyUrl != null && p.keyUrl.startsWith("https://"));
            assertNotNull(ApiHub.find(p.id));
        }

        assertTrue(ApiHub.match("ai video").stream().anyMatch(p -> "fal".equals(p.id) || "runway".equals(p.id) || "replicate".equals(p.id)));
        assertTrue(ApiHub.match("llm gateway").stream().anyMatch(p -> "openrouter".equals(p.id) && p.openAiCompatibleLlm));
        assertTrue(ApiHub.match("dev prompting lite").stream().anyMatch(p -> "litellm".equals(p.id)));
        assertTrue(ApiHub.match("api mart").stream().anyMatch(p -> "apimart".equals(p.id)));
        assertTrue(ApiHub.match("checking").stream().anyMatch(p -> "plaid".equals(p.id) || "mercury".equals(p.id)));
    }

    @Test
    public void liveStreamWizardPreflightAndDefaultsWork() {
        assertEquals("tiktok", LiveStreamWizard.normalizePlatformId("TikTok LIVE"));
        assertEquals("youtube", LiveStreamWizard.normalizePlatformId("YouTube"));
        assertEquals("custom", LiveStreamWizard.normalizePlatformId("Restream"));

        assertTrue(LiveStreamWizard.isVerticalPlatform("tiktok"));
        assertTrue(LiveStreamWizard.isVerticalPlatform("instagram"));
        assertFalse(LiveStreamWizard.isVerticalPlatform("youtube"));
        assertFalse(LiveStreamWizard.isVerticalPlatform("twitch"));

        assertTrue(LiveStreamWizard.isValidRtmpUrl(LiveStreamWizard.defaultRtmpUrl("facebook")));
        assertTrue(LiveStreamWizard.isValidRtmpUrl(LiveStreamWizard.defaultRtmpUrl("youtube")));
        assertTrue(LiveStreamWizard.isValidRtmpUrl(LiveStreamWizard.defaultRtmpUrl("twitch")));
        assertFalse(LiveStreamWizard.isValidRtmpUrl("https://not-rtmp.com"));

        LiveStreamWizard.CheckReport ready = LiveStreamWizard.evaluateReadiness(
                "youtube", "YouTube Live", "", "abcd-1234-stream-key", true, true, true, "https://studio.youtube.com");
        assertTrue(ready.ready);
        assertTrue(ready.missing.isEmpty());
        assertTrue(ready.summary().contains("READY"));

        LiveStreamWizard.CheckReport missingKey = LiveStreamWizard.evaluateReadiness(
                "tiktok", "TikTok LIVE", "", "", false, true, false, "https://livecenter.tiktok.com/producer");
        assertFalse(missingKey.ready);
        assertTrue(missingKey.summary().contains("NEEDS SETUP"));
        assertTrue(missingKey.summary().contains("Stream Key"));
        assertTrue(missingKey.summary().contains("[Open TikTok LIVE Producer](https://livecenter.tiktok.com/producer)"));
    }

    @Test
    public void chatLinksParsesMarkdownAndBareUrls() {
        String sample = "Get your key at [OpenRouter Keys](https://openrouter.ai/keys) or visit https://apimart.ai/";
        assertTrue(ChatLinks.hasLinks(sample));
        List<String[]> parsed = ChatLinks.links(sample);
        assertEquals(2, parsed.size());
        assertTrue("Contains OpenRouter URL", parsed.stream().anyMatch(p -> "https://openrouter.ai/keys".equals(p[0]) || "https://openrouter.ai/keys".equals(p[1])));
        assertTrue("Contains OpenRouter Label", parsed.stream().anyMatch(p -> "OpenRouter Keys".equals(p[0]) || "OpenRouter Keys".equals(p[1])));
        assertTrue("Contains API Mart URL", parsed.stream().anyMatch(p -> "https://apimart.ai/".equals(p[0]) || "https://apimart.ai/".equals(p[1])));
    }
}
