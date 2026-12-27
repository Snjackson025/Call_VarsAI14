package com.snjackson.callvars;

import org.junit.Test;
import java.util.Map;
import static org.junit.Assert.*;

/**
 * v4.9.34 unit tests for API key provider isolation, prefix/mismatch detection,
 * canonical store keys, TapThroughPilot key extraction, and script-safe chat routing.
 */
public class KeyConflictAndChatRoutingTest {

    @Test
    public void detectsProviderPrefixesAccurately() {
        assertEquals("xai", KeyGuard.detectProvider("grok_1234567890abcdefaf91"));
        assertEquals("xai", KeyGuard.detectProvider("xai-1234567890abcdefghij"));
        assertEquals("openai", KeyGuard.detectProvider("sk-proj-1234567890abcdefghijklmnop"));
        assertEquals("openai", KeyGuard.detectProvider("sk-1234567890abcdefghijklmnop"));
        assertEquals("anthropic", KeyGuard.detectProvider("sk-ant-api03-1234567890abcdefghij"));
        assertEquals("openrouter", KeyGuard.detectProvider("sk-or-v1-1234567890abcdefghij"));
        assertEquals("groq", KeyGuard.detectProvider("gsk_1234567890abcdefghij"));
        assertEquals("replicate", KeyGuard.detectProvider("r8_1234567890abcdefghij"));
        assertEquals("gemini", KeyGuard.detectProvider("AIzaSyD1234567890abcdefghijklmno"));
        assertEquals("elevenlabs", KeyGuard.detectProvider("sk_1234567890abcdefghij1234567890"));
        assertEquals("stripe", KeyGuard.detectProvider("sk_live_1234567890abcdefghij"));
        assertEquals("github", KeyGuard.detectProvider("ghp_1234567890abcdefghij123456"));
        assertEquals("huggingface", KeyGuard.detectProvider("hf_1234567890abcdefghij"));
    }

    @Test
    public void flagsMismatchedProviderKeysAndAllowsCustomGateways() {
        // Exact bug from screenshot #2: grok_ key in OpenAI slot
        KeyGuard.Mismatch m = KeyGuard.mismatch("openai", "grok_1234567890abcdefaf91");
        assertNotNull(m);
        assertEquals("xai", m.detectedId);
        assertTrue(m.message.contains("xAI"));
        assertTrue(m.message.contains("...af91"));

        // Replicate key in OpenAI slot
        KeyGuard.Mismatch m2 = KeyGuard.mismatch("openai", "r8_1234567890abcdefghij");
        assertNotNull(m2);
        assertEquals("replicate", m2.detectedId);

        // Correct key in its own slot -> null (no mismatch)
        assertNull(KeyGuard.mismatch("openai", "sk-proj-1234567890abcdefghij"));
        assertNull(KeyGuard.mismatch("xai", "grok_1234567890abcdefaf91"));
        assertNull(KeyGuard.mismatch("replicate", "r8_1234567890abcdefghij"));

        // LiteLLM / custom proxy accepts arbitrary keys
        assertNull(KeyGuard.mismatch("litellm", "grok_1234567890abcdefaf91"));
        assertNull(KeyGuard.mismatch("apimart", "sk-proj-1234567890abcdefghij"));
    }

    @Test
    public void canonicalStoreKeysUnifyReplicateAndPortals() {
        assertEquals("replicate_token", KeyGuard.canonicalStoreKey("replicate"));
        assertEquals("replicate_token", KeyGuard.canonicalStoreKey("replicate_key"));
        assertEquals(Secrets.OPENAI_KEY, KeyGuard.canonicalStoreKey("openai"));
        assertEquals(Secrets.OPENAI_KEY, KeyGuard.canonicalStoreKey("openai_key"));
        assertEquals("api_elevenlabs_key", KeyGuard.canonicalStoreKey("elevenlabs"));
        assertEquals("api_elevenlabs_key", KeyGuard.canonicalStoreKey("elevenlabs_key"));
        assertEquals("api_xai_key", KeyGuard.canonicalStoreKey("xai"));

        // ApiHub Replicate provider uses canonical replicate_token
        ApiHub.ApiProvider rep = ApiHub.find("replicate");
        assertNotNull(rep);
        assertEquals("replicate_token", rep.storeKey);

        // ScreenIntents portals use canonical store keys
        assertEquals(Secrets.OPENAI_KEY, ScreenIntents.portal("openai")[2]);
        assertEquals("api_elevenlabs_key", ScreenIntents.portal("elevenlabs")[2]);
        assertEquals("replicate_token", ScreenIntents.portal("replicate")[2]);
        assertEquals("api_xai_key", ScreenIntents.portal("grok")[2]);
    }

    @Test
    public void tapThroughPilotExtractsKeysToRightCanonicalSlot() {
        Map<String, String> x = TapThroughPilot.findKeys("xai", "Your key: grok_1234567890abcdefaf91");
        assertEquals("grok_1234567890abcdefaf91", x.get("api_xai_key"));
        assertFalse(x.containsKey(Secrets.OPENAI_KEY));

        Map<String, String> ant = TapThroughPilot.findKeys("openai", "Key sk-ant-api03-1234567890abcdefghij");
        assertEquals("sk-ant-api03-1234567890abcdefghij", ant.get("api_anthropic_key"));
        assertFalse(ant.containsKey(Secrets.OPENAI_KEY));

        Map<String, String> el = TapThroughPilot.findKeys("elevenlabs", "sk_1234567890abcdefghij1234567890");
        assertEquals("sk_1234567890abcdefghij1234567890", el.get("api_elevenlabs_key"));

        Map<String, String> rep = TapThroughPilot.findKeys("replicate", "r8_1234567890abcdefghij1234");
        assertEquals("r8_1234567890abcdefghij1234", rep.get("replicate_token"));
    }

    @Test
    public void pastedScriptsNeverTriggerKeyOrScreenHijack() {
        String screenplay = "FADE IN:\n\nINT. LAB - NIGHT\n"
                + "MAYA tries to find the key to open the vault door before the terminal locks.\n"
                + "She must create a key moment and go to the store with the team lineup.\n";
        assertTrue(ScreenIntents.isLikelyLongContentOrScript(screenplay));
        assertNull(ScreenIntents.keyRequest(screenplay));
        assertNull(ScreenIntents.terminal(screenplay));
        assertNull(ScreenIntents.browser(screenplay));

        // Ordinary prose mentioning "find the key" should NOT hijack to API key browser
        assertNull(ScreenIntents.keyRequest("help me find the key theme in my story"));
        assertNull(ScreenIntents.keyRequest("create a key character for my film"));

        // Explicit API key requests still work cleanly
        assertEquals("openai", ScreenIntents.keyRequest("get my openai api key"));
        assertEquals("replicate", ScreenIntents.keyRequest("get replicate key"));
        assertEquals("kalshi", ScreenIntents.keyRequest("set up kalshi api key"));
    }

    @Test
    public void providerIdForUrlMapsGatewaysCorrectly() {
        assertEquals("openai", KeyGuard.providerIdForUrl("https://api.openai.com/v1/chat/completions"));
        assertEquals("xai", KeyGuard.providerIdForUrl("https://api.x.ai/v1/chat/completions"));
        assertEquals("openrouter", KeyGuard.providerIdForUrl("https://openrouter.ai/api/v1/chat/completions"));
        assertEquals("groq", KeyGuard.providerIdForUrl("https://api.groq.com/openai/v1/chat/completions"));
        assertEquals("gemini", KeyGuard.providerIdForUrl(Provider.GEMINI_URL));
    }
}
