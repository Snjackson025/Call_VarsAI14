package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 34-Provider API Hub & Hassle-Free LLM / Video Gateway.
 */
final class ApiHub {
    static final String CAT_LLM = "LLM & Unified Gateways";
    static final String CAT_VIDEO = "AI Video, Voice & API Marketplaces";
    static final String CAT_BIZ = "Business, Banking, CRM, VoIP & Flows";

    static final class ApiProvider {
        final String id;
        final String name;
        final String category;
        final String keyUrl;
        final String baseUrl;
        final String defaultModel;
        final String storeKey;
        final String baseUrlStoreKey;
        final boolean openAiCompatibleLlm;
        final String keywords;
        final String description;

        ApiProvider(String id, String name, String category, String keyUrl, String baseUrl,
                    String defaultModel, String storeKey, String baseUrlStoreKey,
                    boolean openAiCompatibleLlm, String keywords, String description) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.keyUrl = keyUrl;
            this.baseUrl = baseUrl;
            this.defaultModel = defaultModel;
            this.storeKey = storeKey;
            this.baseUrlStoreKey = baseUrlStoreKey;
            this.openAiCompatibleLlm = openAiCompatibleLlm;
            this.keywords = keywords;
            this.description = description;
        }
    }

    static final List<ApiProvider> CATALOG = Collections.unmodifiableList(Arrays.asList(
            new ApiProvider("openrouter", "OpenRouter (Unified LLM Gateway)", CAT_LLM,
                    "https://openrouter.ai/keys", "https://openrouter.ai/api/v1/chat/completions", "openai/gpt-4o-mini",
                    "api_openrouter_key", "", true,
                    "llm gateway router unified openrouter claude gpt gemini llama deepseek prompt dev",
                    "1 API key unlocks 200+ models (OpenAI, Claude, Gemini, Grok, Llama, DeepSeek) via OpenAI-compatible gateway."),
            new ApiProvider("litellm", "LiteLLM / Dev Prompting Lite Gateway", CAT_LLM,
                    "https://docs.litellm.ai/docs/proxy/quick_start", "https://api.openai.com/v1/chat/completions", "gpt-4o-mini",
                    "api_litellm_key", "api_litellm_base_url", true,
                    "litellm lite dev prompting gateway proxy custom openai compatible",
                    "Connect any LiteLLM proxy or OpenAI-compatible dev prompting gateway with custom Base URL + key."),
            new ApiProvider("openai", "OpenAI (GPT-4o / Realtime / Images)", CAT_LLM,
                    "https://platform.openai.com/api-keys", "https://api.openai.com/v1/chat/completions", "gpt-4o-mini",
                    Secrets.OPENAI_KEY, "", true,
                    "openai chatgpt gpt4 gpt-4o whisper dalle llm",
                    "Direct OpenAI API for GPT-4o, vision, Whisper speech, and image generation."),
            new ApiProvider("anthropic", "Anthropic Claude", CAT_LLM,
                    "https://console.anthropic.com/settings/keys", "https://api.anthropic.com/v1/messages", "claude-3-5-sonnet-latest",
                    "api_anthropic_key", "", false,
                    "anthropic claude sonnet opus llm coding",
                    "Anthropic Claude API keys (or route Claude seamlessly through OpenRouter/LiteLLM)."),
            new ApiProvider("gemini", "Google Gemini (AI Studio)", CAT_LLM,
                    "https://aistudio.google.com/app/apikey", Provider.GEMINI_URL, Provider.GEMINI_MODEL_DEFAULT,
                    Secrets.GEMINI_KEY, "", true,
                    "google gemini flash pro aistudio llm free tier",
                    "Google Gemini 2.5 Flash/Pro with free tier and native OpenAI-compatible endpoint."),
            new ApiProvider("xai", "xAI (Grok API)", CAT_LLM,
                    "https://console.x.ai/", "https://api.x.ai/v1/chat/completions", "grok-3-mini",
                    "api_xai_key", "", true,
                    "xai grok llm realtime search",
                    "xAI Grok API — OpenAI-compatible endpoint with fast reasoning."),
            new ApiProvider("groq", "Groq (Ultra-Fast Inference)", CAT_LLM,
                    "https://console.groq.com/keys", "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile",
                    "api_groq_key", "", true,
                    "groq fast inference llama whisper low latency llm",
                    "Sub-second Llama & Whisper inference via OpenAI-compatible endpoint."),
            new ApiProvider("together", "Together AI", CAT_LLM,
                    "https://api.together.xyz/settings/api-keys", "https://api.together.xyz/v1/chat/completions", "meta-llama/Llama-3.3-70B-Instruct-Turbo",
                    "api_together_key", "", true,
                    "together open source llama flux qwen llm",
                    "Fast open-source LLMs, vision, and image models via OpenAI-compatible API."),
            new ApiProvider("fireworks", "Fireworks AI", CAT_LLM,
                    "https://fireworks.ai/account/api-keys", "https://api.fireworks.ai/inference/v1/chat/completions", "accounts/fireworks/models/llama-v3p3-70b-instruct",
                    "api_fireworks_key", "", true,
                    "fireworks fast llm inference function calling",
                    "High-speed function-calling and open-weight LLM inference."),
            new ApiProvider("deepseek", "DeepSeek API", CAT_LLM,
                    "https://platform.deepseek.com/api_keys", "https://api.deepseek.com/v1/chat/completions", "deepseek-chat",
                    "api_deepseek_key", "", true,
                    "deepseek r1 reasoning cheap llm coding",
                    "Low-cost reasoning and coding LLM via OpenAI-compatible endpoint."),
            new ApiProvider("mistral", "Mistral AI", CAT_LLM,
                    "https://console.mistral.ai/api-keys/", "https://api.mistral.ai/v1/chat/completions", "mistral-large-latest",
                    "api_mistral_key", "", true,
                    "mistral codestral pixtral llm",
                    "Mistral Large & Codestral models via OpenAI-compatible endpoint."),
            new ApiProvider("perplexity", "Perplexity Sonar (Live Search LLM)", CAT_LLM,
                    "https://www.perplexity.ai/settings/api", "https://api.perplexity.ai/chat/completions", "sonar",
                    "api_perplexity_key", "", true,
                    "perplexity sonar live web search citations llm",
                    "Live web-grounded answers with citations via OpenAI-compatible endpoint."),
            new ApiProvider("huggingface", "Hugging Face Inference Router", CAT_LLM,
                    "https://huggingface.co/settings/tokens", "https://router.huggingface.co/v1/chat/completions", "meta-llama/Llama-3.3-70B-Instruct",
                    "api_hf_key", "", true,
                    "huggingface hf open models router llm",
                    "Unified Hugging Face Inference Providers router."),
            new ApiProvider("replicate", "Replicate (AI Video, Music & Models)", CAT_VIDEO,
                    "https://replicate.com/account/api-tokens", "https://api.replicate.com/v1/models", "",
                    "replicate_token", "", false,
                    "replicate ai video music image minimax wan kling",
                    "Run AI video, music, and image models directly from Creative Studio & MediaGen."),
            new ApiProvider("fal", "Fal.ai (Kling / Veo / Flux Video API)", CAT_VIDEO,
                    "https://fal.ai/dashboard/keys", "https://fal.run/", "",
                    "api_fal_key", "", false,
                    "fal ai video kling veo flux fast media generation",
                    "Fast serverless AI video & image API (Kling, Veo, Flux, MiniMax)."),
            new ApiProvider("runway", "Runway Gen-3 / Gen-4 Video API", CAT_VIDEO,
                    "https://dev.runwayml.com/", "https://api.dev.runwayml.com/v1/", "",
                    "api_runway_key", "", false,
                    "runway gen3 gen4 cinema ai video api",
                    "Commercial text-to-video and image-to-video API."),
            new ApiProvider("luma", "Luma Dream Machine Video API", CAT_VIDEO,
                    "https://lumalabs.ai/dream-machine/api/keys", "https://api.lumalabs.ai/dream-machine/v1/", "",
                    "api_luma_key", "", false,
                    "luma dream machine ray2 ai video api",
                    "High-motion Dream Machine / Ray2 AI video generation API."),
            new ApiProvider("heygen", "HeyGen AI Avatar Video API", CAT_VIDEO,
                    "https://app.heygen.com/settings?nav=API", "https://api.heygen.com/v2/", "",
                    "api_heygen_key", "", false,
                    "heygen avatar spokesperson ai video talking head",
                    "Generate talking-head AI spokesperson and avatar videos."),
            new ApiProvider("elevenlabs", "ElevenLabs Voice & TTS API", CAT_VIDEO,
                    "https://elevenlabs.io/app/settings/api-keys", "https://api.elevenlabs.io/v1/voices", "",
                    "api_elevenlabs_key", "", false,
                    "elevenlabs voice cloning tts audio narration",
                    "Ultra-realistic AI voice synthesis and voice cloning."),
            new ApiProvider("rapidapi", "RapidAPI (API Marketplace)", CAT_VIDEO,
                    "https://rapidapi.com/developer/apps", "https://rapidapi.com/", "",
                    "api_rapidapi_key", "", false,
                    "rapidapi marketplace api hub thousands apis",
                    "1 key for thousands of third-party APIs on RapidAPI Hub."),
            new ApiProvider("apimart", "API Mart / Custom API Gateway", CAT_VIDEO,
                    "https://apimart.ai/", "https://api.apimart.ai/v1/chat/completions", "gpt-4o-mini",
                    "api_apimart_key", "api_apimart_base_url", true,
                    "apimart api mart gateway video llm marketplace custom",
                    "API Mart unified gateway for AI Video & LLM endpoints (custom Base URL supported)."),
            new ApiProvider("cloudinary", "Cloudinary Media Upload & CDN", CAT_VIDEO,
                    "https://console.cloudinary.com/settings/api-keys", "https://api.cloudinary.com/v1_1/", "",
                    RealBusinessConnectors.K_CLOUDINARY_CLOUD, "", false,
                    "cloudinary media upload video image cdn",
                    "Upload and transform video/image assets to live HTTPS URLs."),
            new ApiProvider("stripe", "Stripe Payments & Customers", CAT_BIZ,
                    "https://dashboard.stripe.com/apikeys", "https://api.stripe.com/v1/balance", "",
                    RealBusinessConnectors.K_STRIPE_KEY, "", false,
                    "stripe payments billing checkout payment links customers",
                    "Real balances, payment links, and paying customer sync."),
            new ApiProvider("plaid", "Plaid Checking & Banking", CAT_BIZ,
                    "https://dashboard.plaid.com/developers/keys", "https://production.plaid.com/", "",
                    RealBusinessConnectors.K_PLAID_CLIENT_ID, "", false,
                    "plaid bank checking savings transactions balance",
                    "Live checking/savings account balances and transactions."),
            new ApiProvider("mercury", "Mercury Business Checking", CAT_BIZ,
                    "https://app.mercury.com/settings/tokens", "https://api.mercury.com/api/v1/accounts", "",
                    RealBusinessConnectors.K_MERCURY_TOKEN, "", false,
                    "mercury business checking bank account balance",
                    "Live Mercury business checking balances and treasury."),
            new ApiProvider("hubspot", "HubSpot CRM & Developer Portal", CAT_BIZ,
                    "https://developers.hubspot.com/get-started", "https://api.hubapi.com/crm/v3/objects/contacts", "",
                    RealBusinessConnectors.K_HUBSPOT_TOKEN, "", false,
                    "hubspot crm contacts leads sales developer account",
                    "Real CRM contact sync, deal pipeline, and Private App tokens."),
            new ApiProvider("twilio", "Twilio VoIP Dialer & SMS", CAT_BIZ,
                    "https://console.twilio.com/", "https://api.twilio.com/2010-04-01/", "",
                    RealBusinessConnectors.K_TWILIO_SID, "", false,
                    "twilio voip phone dialer sms calls voice",
                    "Real outbound/inbound VoIP calls, SMS, and call logs."),
            new ApiProvider("vapi", "Vapi AI Answering Service", CAT_BIZ,
                    "https://dashboard.vapi.ai/api-keys", "https://api.vapi.ai/assistant", "",
                    RealBusinessConnectors.K_VAPI_KEY, "", false,
                    "vapi ai answering service voice phone receptionist transcripts",
                    "Real AI-voiced phone answering, outbound AI calls, and live transcripts."),
            new ApiProvider("resend", "Resend Transactional Email", CAT_BIZ,
                    "https://resend.com/api-keys", "https://api.resend.com/emails", "",
                    RealBusinessConnectors.K_RESEND_KEY, "", false,
                    "resend email smtp outreach transactional",
                    "Modern developer email API for real outbound emails."),
            new ApiProvider("sendgrid", "SendGrid Email API", CAT_BIZ,
                    "https://app.sendgrid.com/settings/api_keys", "https://api.sendgrid.com/v3/mail/send", "",
                    RealBusinessConnectors.K_SENDGRID_KEY, "", false,
                    "sendgrid email campaigns outreach",
                    "High-volume transactional and campaign email API."),
            new ApiProvider("github", "GitHub Repos, Uploads & Releases", CAT_BIZ,
                    "https://github.com/settings/tokens", "https://api.github.com/user", "",
                    RealBusinessConnectors.K_GITHUB_TOKEN, "", false,
                    "github repos uploads downloads releases code",
                    "Upload files, download private releases, and manage repos."),
            new ApiProvider("porkbun", "Porkbun Domains & DNS", CAT_BIZ,
                    "https://porkbun.com/account/api", "https://api.porkbun.com/api/json/v3/ping", "",
                    "porkbun_api_key", "", false,
                    "porkbun domain registrar dns domains",
                    "Live domain prices and DNS auto-wire to GitHub Pages. Put the API key in the key field and the secret key in the second field."),
            new ApiProvider("zapier", "Zapier Webhooks & Automation", CAT_BIZ,
                    "https://zapier.com/app/zaps", "https://hooks.zapier.com/", "",
                    RealBusinessConnectors.K_WEBHOOK_URL, "", false,
                    "zapier webhook automation flows connect apps",
                    "Trigger live multi-step Zapier workflows via webhook."),
            new ApiProvider("make", "Make.com Scenarios & Webhooks", CAT_BIZ,
                    "https://www.make.com/en/login", "https://hook.us1.make.com/", "",
                    RealBusinessConnectors.K_WEBHOOK_URL, "", false,
                    "make integromat webhook automation flows",
                    "Trigger live Make.com automation scenarios via webhook."),
            new ApiProvider("n8n", "n8n Self-Hosted & Cloud Flows", CAT_BIZ,
                    "https://n8n.io/", "https://n8n.io/", "",
                    RealBusinessConnectors.K_WEBHOOK_URL, "", false,
                    "n8n webhook self hosted workflow automation",
                    "Trigger live n8n agent & business workflows via webhook.")
    ));

    private final Activity a;
    private final Features.Host host;
    private final RealBusinessConnectors biz;

    ApiHub(Activity a, Features.Host host, RealBusinessConnectors biz) {
        this.a = a;
        this.host = host;
        this.biz = biz;
    }

    static List<ApiProvider> all() { return CATALOG; }

    static ApiProvider find(String rawId) {
        if (rawId == null) return null;
        String q = rawId.trim().toLowerCase(Locale.ROOT);
        for (ApiProvider p : CATALOG) {
            if (p.id.equals(q) || p.name.toLowerCase(Locale.ROOT).contains(q)) return p;
        }
        return null;
    }

    static List<ApiProvider> match(String need) {
        if (need == null || need.trim().isEmpty()) return CATALOG;
        String[] terms = need.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        List<ApiProvider> scored = new ArrayList<>();
        for (ApiProvider p : CATALOG) {
            String hay = (p.id + " " + p.name + " " + p.category + " " + p.keywords + " " + p.description).toLowerCase(Locale.ROOT);
            boolean hit = false;
            for (String t : terms) {
                if (t.length() >= 2 && hay.contains(t)) { hit = true; break; }
            }
            if (hit) scored.add(p);
        }
        return scored.isEmpty() ? CATALOG.subList(0, Math.min(8, CATALOG.size())) : scored;
    }

    private String readKey(ApiProvider p) {
        if (p == null) return "";
        String v = KeyGuard.readProviderKey(a, p.id);
        if (!v.isEmpty()) return v;
        if ("openai".equals(p.id)) return Secrets.read(host.prefs(), Secrets.OPENAI_KEY).trim();
        if ("gemini".equals(p.id)) return Secrets.read(host.prefs(), Secrets.GEMINI_KEY).trim();
        return biz.creds().get(p.storeKey).trim();
    }

    private void writeKey(ApiProvider p, String key) {
        if (p == null) return;
        String k = key == null ? "" : key.trim();
        if ("openai".equals(p.id)) Secrets.put(a, Secrets.OPENAI_KEY, k);
        else if ("gemini".equals(p.id)) Secrets.put(a, Secrets.GEMINI_KEY, k);
        else {
            String canon = KeyGuard.canonicalStoreKey(p.id);
            if (!canon.isEmpty() && !canon.equals(p.id)) biz.creds().put(canon, k);
            else biz.creds().put(p.storeKey, k);
        }
    }

    /** Returns "CONNECTED", "ERROR", or "NOT_SET" using real format & last-check health. */
    String healthState(ApiProvider p) {
        if (p == null) return "NOT_SET";
        String k = readKey(p);
        if (k.isEmpty()) return "NOT_SET";
        if (KeyGuard.mismatch(p.id, k) != null) return "ERROR";
        try {
            for (KeyInventory.Row r : KeyInventory.rows(a)) {
                if (r.e.id.equals(p.id)) {
                    if (KeyInventory.BROKEN.equals(r.status)) return "ERROR";
                    // v4.9.37: an OpenAI key whose account has $0 is never shown as CONNECTED.
                    if (KeyInventory.NO_CREDIT.equals(r.status)) return "NO_CREDIT";
                    break;
                }
            }
        } catch (Throwable ignored) { }
        return "CONNECTED";
    }

    boolean isConnected(ApiProvider p) {
        return "CONNECTED".equals(healthState(p));
    }

    String discoverFormatted(String need) {
        List<ApiProvider> list = match(need);
        StringBuilder sb = new StringBuilder("API HUB RECOMMENDATIONS (" + list.size() + " of " + CATALOG.size() + " providers):\n");
        int max = Math.min(list.size(), 12);
        for (int i = 0; i < max; i++) {
            ApiProvider p = list.get(i);
            String st = healthState(p);
            String tag = "CONNECTED".equals(st) ? "CONNECTED" : "NO_CREDIT".equals(st) ? "NO_CREDIT" : "ERROR".equals(st) ? "KEY_ERROR" : "NOT_CONNECTED";
            sb.append("- ").append(p.name).append(" ('").append(p.id).append("') [")
                    .append(tag).append("] — ")
                    .append(p.description).append(" ")
                    .append("[Get API Key](").append(p.keyUrl).append(")\n");
        }
        sb.append("\nTap any [Get API Key] link above or ask me to open the key generator directly in the Agent Browser!");
        return sb.toString().trim();
    }

    private static final class ProbeResult {
        final boolean ok;
        final boolean rejectedAuth;
        final int code;
        final long ms;
        final String message;
        ProbeResult(boolean ok, boolean rejectedAuth, int code, long ms, String message) {
            this.ok = ok; this.rejectedAuth = rejectedAuth; this.code = code; this.ms = ms; this.message = message;
        }
    }

    /** v4.9.37: last OpenAI billing result, so the API Hub badge can show NO CREDIT right away. */
    private volatile OpenAiBilling.Result lastOpenAiBilling;

    private ProbeResult probeOpenAiBilling(String rawKey) {
        OpenAiBilling.Result br = OpenAiBilling.live(rawKey);
        lastOpenAiBilling = br;
        boolean rejected = OpenAiBilling.KEY_REJECTED.equals(br.state);
        return new ProbeResult(br.ok(), rejected, br.code, 0, br.report());
    }

    private ProbeResult probeCandidateKey(ApiProvider p, String rawKey) {
        String k0 = rawKey == null ? "" : rawKey.trim();
        if ("openai".equals(p.id) && !k0.isEmpty() && KeyGuard.mismatch(p.id, k0) == null) return probeOpenAiBilling(k0);
        String key = rawKey == null ? "" : rawKey.trim();
        if (key.isEmpty()) return new ProbeResult(false, false, 0, 0, "NOT_CONNECTED: Add a key for " + p.name + " first (" + p.keyUrl + ").");
        KeyGuard.Mismatch mm = KeyGuard.mismatch(p.id, key);
        if (mm != null) return new ProbeResult(false, true, 401, 0, mm.message);

        String pingUrl = p.baseUrl;
        if ("gemini".equals(p.id)) {
            pingUrl = "https://generativelanguage.googleapis.com/v1beta/models";
        } else if ("replicate".equals(p.id)) {
            pingUrl = "https://api.replicate.com/v1/account";
        } else if (pingUrl.endsWith("/chat/completions")) {
            pingUrl = pingUrl.substring(0, pingUrl.length() - "/chat/completions".length()) + "/models";
        }
        long t0 = System.currentTimeMillis();
        try {
            if ("elevenlabs".equals(p.id)) {
                try {
                    VoiceoverEngine.elevenLabsVoice(key, "pNInz6obpgDQGcFmaJgB", "Ok.", 0.5, 0.75, 0.0);
                    long ms = System.currentTimeMillis() - t0;
                    return new ProbeResult(true, false, 200, ms, "LIVE OK (ElevenLabs text-to-speech answered with audio, " + ms + "ms)");
                } catch (Exception e) {
                    long ms = System.currentTimeMillis() - t0;
                    String m = String.valueOf(e.getMessage());
                    boolean auth = m.contains("401") || m.contains("403") || m.toLowerCase(Locale.ROOT).contains("invalid_api_key");
                    String hint = ScreenplayStudio.invalidKeyHint(key, m);
                    return new ProbeResult(false, auth, auth ? 401 : 0, ms, hint != null ? hint : "ElevenLabs text-to-speech failed: " + m);
                }
            }
            HttpURLConnection c = (HttpURLConnection) new URL(pingUrl).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            if ("gemini".equals(p.id)) {
                c.setRequestProperty("x-goog-api-key", key);
            } else if ("anthropic".equals(p.id)) {
                c.setRequestProperty("x-api-key", key);
                c.setRequestProperty("anthropic-version", "2023-06-01");
            } else {
                c.setRequestProperty("Authorization", "Bearer " + key);
            }
            int code = c.getResponseCode();
            long ms = System.currentTimeMillis() - t0;
            if (code >= 200 && code < 300) {
                return new ProbeResult(true, false, code, ms, "LIVE OK (HTTP " + code + ", " + ms + "ms)");
            }
            if (code == 401 || code == 403) {
                return new ProbeResult(false, true, code, ms,
                        p.name + " rejected this key (HTTP " + code + ", " + ms + "ms). Key was NOT saved as connected.");
            }
            return new ProbeResult(false, false, code, ms,
                    "HTTP " + code + " (" + ms + "ms) from " + p.name + " check endpoint.");
        } catch (Exception e) {
            return new ProbeResult(false, false, 0, System.currentTimeMillis() - t0, "Network check failed: " + e.getMessage());
        }
    }

    private void recordInventoryHealth(String providerId, boolean ok, String msg) {
        try {
            for (KeyInventory.Entry en : KeyInventory.catalog()) {
                if (en.id.equals(providerId)) {
                    KeyInventory.recordCheck(a, en, ok, msg);
                    break;
                }
            }
        } catch (Throwable ignored) { }
    }

    String setupProvider(String rawId, String apiKey, String customBaseUrl,
                         boolean setActiveLlm, boolean openKeyPage, AgentBrowser browser) {
        ApiProvider p = find(rawId);
        if (p == null) {
            return "Unknown API provider '" + rawId + "'. Call discover_apis('') to browse all " + CATALOG.size() + " supported providers.";
        }
        String key = apiKey == null ? "" : apiKey.trim();
        String base = customBaseUrl == null ? "" : customBaseUrl.trim();
        if (!base.isEmpty() && !p.baseUrlStoreKey.isEmpty()) {
            biz.creds().put(p.baseUrlStoreKey, base);
        }
        if (!key.isEmpty()) {
            KeyGuard.Mismatch mm = KeyGuard.mismatch(p.id, key);
            if (mm != null) {
                return "❌ " + mm.message;
            }
            ProbeResult pr = probeCandidateKey(p, key);
            if (pr.rejectedAuth) {
                String existing = readKey(p);
                return "❌ " + pr.message + (existing.isEmpty() ? "" : " Your previous " + p.name + " key was kept.");
            }
            writeKey(p, key);
            if (pr.ok || "openai".equals(p.id)) recordInventoryHealth(p.id, pr.ok, pr.message);
            if (!setActiveLlm) {
                if ("openai".equals(p.id)) {
                    return (pr.ok ? "✅ Saved encrypted API key for " + p.name + ".\n" : "Saved encrypted API key for " + p.name + ".\n") + pr.message;
                }
                return pr.ok
                        ? "✅ Verified & saved encrypted API key for " + p.name + ". " + pr.message
                        : "⚠️ Saved encrypted API key for " + p.name + " (not yet verified live: " + pr.message + ")";
            }
        }
        if (setActiveLlm && p.openAiCompatibleLlm) {
            String activeKey = !key.isEmpty() ? key : readKey(p);
            if (activeKey.isEmpty()) {
                return "NOT_CONNECTED: Save a key for " + p.name + " first at [Get API Key](" + p.keyUrl + "), then activate it as your LLM gateway.";
            }
            KeyGuard.Mismatch mm = KeyGuard.mismatch(p.id, activeKey);
            if (mm != null) {
                return "❌ Cannot activate " + p.name + ": " + mm.message;
            }
            String url = !base.isEmpty() ? base : (!p.baseUrlStoreKey.isEmpty() && !biz.creds().get(p.baseUrlStoreKey).isEmpty()
                    ? biz.creds().get(p.baseUrlStoreKey) : p.baseUrl);
            if (!url.endsWith("/chat/completions") && !url.contains("/messages")) {
                url = url.endsWith("/") ? url + "chat/completions" : url + "/chat/completions";
            }
            SharedPreferences prefs = host.prefs();
            // v4.9.34: NEVER overwrite Secrets.OPENAI_KEY when activating another provider (xAI, OpenRouter, Groq, etc.)!
            if ("gemini".equals(p.id)) {
                prefs.edit()
                        .putString("provider", Provider.GEMINI)
                        .putString(KeyGuard.PREF_ACTIVE_LLM, "gemini")
                        .putString("gemini_model", p.defaultModel)
                        .apply();
            } else {
                prefs.edit()
                        .putString("provider", Provider.OPENAI)
                        .putString(KeyGuard.PREF_ACTIVE_LLM, p.id)
                        .putString("url", url)
                        .putString("model", p.defaultModel)
                        .apply();
            }
            Provider.apply(host.ai(), prefs);
            return "✅ Activated " + p.name + " as your live LLM Gateway (" + p.defaultModel + " @ " + url + ") using its own key!";
        }
        if (openKeyPage && browser != null) {
            browser.setApiKeyCaptureContext(p.id, p.name, KeyGuard.canonicalStoreKey(p.id));
            String snap = browser.open(p.keyUrl);
            return "Opened " + p.name + " key generator at [Get API Key](" + p.keyUrl + "). Once you copy your key, tap the top 'Save API Key' bar!\n\n" + snap;
        }
        String st = healthState(p);
        return p.name + " (" + ("CONNECTED".equals(st) ? "CONNECTED" : "NO_CREDIT".equals(st) ? "NO CREDIT ON THIS ACCOUNT" : "ERROR".equals(st) ? "KEY ERROR" : "NOT_CONNECTED") + ") — [Get API Key](" + p.keyUrl + ").";
    }

    String testLiveKey(ApiProvider p) {
        if (p == null) return "Unknown provider.";
        String key = readKey(p);
        if (key.isEmpty()) return "NOT_CONNECTED: Add a key for " + p.name + " first (" + p.keyUrl + ").";
        ProbeResult pr = probeCandidateKey(p, key);
        if (pr.ok || pr.rejectedAuth || "openai".equals(p.id)) recordInventoryHealth(p.id, pr.ok, pr.message);
        return pr.message;
    }

    void renderApiHubTab(LinearLayout root, AgentBrowser browser, Runnable onRefresh) {
        Ui.note(root, "34 Real APIs & Hassle-Free LLM/Video Gateways. Each provider keeps its own encrypted key — activating xAI, OpenRouter, or Groq as your LLM never overwrites OpenAI.");
        root.addView(KeyInventoryUi.big(a, "🔑 My Keys & Health", 0xFF0F766E, v -> KeyInventoryUi.show(a)));

        String lastCat = "";
        for (ApiProvider p : CATALOG) {
            if (!p.category.equals(lastCat)) {
                lastCat = p.category;
                Ui.header(root, lastCat);
            }
            String st = healthState(p);
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.WHITE);
            bg.setCornerRadius(Ui.dp(a, 10));
            bg.setStroke(Ui.dp(a, 1), "NO_CREDIT".equals(st) ? 0xFFB45309 : "ERROR".equals(st) ? 0xFFDC2626 : 0xFFE5E7EB);
            card.setBackground(bg);

            LinearLayout top = new LinearLayout(a);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView tv = Ui.label(a, p.name, 14, 0xFF111111);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView badge = new TextView(a);
            badge.setText("CONNECTED".equals(st) ? "CONNECTED" : "NO_CREDIT".equals(st) ? "NO CREDIT" : "ERROR".equals(st) ? "KEY ERROR" : "ADD KEY");
            badge.setTextSize("NO_CREDIT".equals(st) ? 14 : 10);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setTextColor(Color.WHITE);
            badge.setPadding(Ui.dp(a, 8), Ui.dp(a, 3), Ui.dp(a, 8), Ui.dp(a, 3));
            GradientDrawable bbg = new GradientDrawable();
            bbg.setColor("CONNECTED".equals(st) ? 0xFF34C759 : "NO_CREDIT".equals(st) ? 0xFFB45309 : "ERROR".equals(st) ? 0xFFDC2626 : 0xFF6B7280);
            bbg.setCornerRadius(Ui.dp(a, 8));
            badge.setBackground(bbg);
            top.addView(badge);
            card.addView(top);

            TextView desc = Ui.label(a, "", 12, 0xFF4B5563);
            desc.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 6));
            ChatLinks.applyClickableLinks(desc, p.description + "  [Get API Key](" + p.keyUrl + ")",
                    url -> new Thread(() -> setupProvider(p.id, null, null, false, true, browser)).start());
            card.addView(desc);
            if ("openai".equals(p.id) && !"NOT_SET".equals(st)) {
                // v4.9.37: show which OpenAI account this device's key bills to, in big text.
                OpenAiBilling.Result lb = lastOpenAiBilling;
                String saved = readKey(p);
                String line = "Key ending \u2026" + OpenAiBilling.last4(saved);
                if (lb != null && lb.last4.equals(OpenAiBilling.last4(saved))) {
                    line = lb.headline + "\n" + line;
                    if (!lb.org.isEmpty()) line += "\nBills to organization: " + lb.org;
                    if (!lb.project.isEmpty()) line += "\nProject: " + lb.project;
                } else if ("NO_CREDIT".equals(st)) {
                    line = OpenAiBilling.NO_CREDIT_TEXT + "\n" + line;
                }
                TextView bill = Ui.label(a, line + "\n" + OpenAiBilling.HINT, 17, "NO_CREDIT".equals(st) ? 0xFFB45309 : 0xFF111111);
                bill.setTypeface(Typeface.DEFAULT_BOLD);
                bill.setPadding(0, 0, 0, Ui.dp(a, 6));
                card.addView(bill);
            }

            List<Button> btns = new ArrayList<>();
            btns.add(Ui.pill(a, "🔑 Get Key", 0xFF2D7FF9,
                    v -> new Thread(() -> setupProvider(p.id, null, null, false, true, browser)).start()));
            btns.add(Ui.pill(a, "Save Key", 0xFF34C759, v -> openKeyDialog(p, onRefresh)));
            if (p.openAiCompatibleLlm) {
                btns.add(Ui.pill(a, "⚡ Use as LLM", 0xFF5856D6, v -> {
                    String res = setupProvider(p.id, null, null, true, false, browser);
                    Toast.makeText(a, res, Toast.LENGTH_LONG).show();
                    if (onRefresh != null) onRefresh.run();
                }));
            }
            if ("openai".equals(p.id) && !readKey(p).isEmpty()) {
                btns.add(Ui.pill(a, "🧪 Test Billing", 0xFF0F766E, v -> {
                    Toast.makeText(a, "Testing the OpenAI key with a tiny paid request...", Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        String res = testLiveKey(p);
                        OpenAiBilling.Result lb = lastOpenAiBilling;
                        a.runOnUiThread(() -> {
                            if (onRefresh != null) onRefresh.run();
                            KeyInventoryUi.showBigResult(a, "OpenAI key test", res, lb != null && lb.ok());
                        });
                    }, "openai-billing-test").start();
                }));
            }
            card.addView(Ui.buttonRow(a, btns.toArray(new Button[0])));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 0, 0, Ui.dp(a, 8));
            root.addView(card, lp);
        }
    }

    private void openKeyDialog(ApiProvider p, Runnable onRefresh) {
        LinearLayout form = new LinearLayout(a);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 8));
        String curKey = readKey(p);
        EditText keyEd;
        if ("elevenlabs".equals(p.id)) {
            form.addView(ElevenKeyUi.label(a, "🔑 ELEVENLABS API KEY", 16, 0xFF111111, true));
            form.addView(ElevenKeyUi.label(a, "Paste your sk_... key on the line below:", 13, 0xFF444444, false));
            keyEd = ElevenKeyUi.keyField(a);
            form.addView(keyEd, new LinearLayout.LayoutParams(-1, -2));
            final EditText kf = keyEd;
            form.addView(ElevenKeyUi.bigButton(a, "📋 Paste Key", 0xFF2563EB, v -> {
                String k = ElevenKeyUi.clipboard(a);
                if (!k.isEmpty()) { kf.setText(k); kf.setSelection(k.length()); }
            }), new LinearLayout.LayoutParams(-1, -2));
        } else keyEd = Ui.field(form, p.name + " API Key", curKey, true);
        EditText baseEd = p.baseUrlStoreKey.isEmpty() ? null
                : Ui.field(form, "Custom Base URL (optional)", biz.creds().get(p.baseUrlStoreKey).isEmpty() ? p.baseUrl : biz.creds().get(p.baseUrlStoreKey), false);
        new AlertDialog.Builder(a)
                .setTitle(p.name)
                .setView(form)
                .setPositiveButton("Save & Test Live", (d, w) -> {
                    String entered = keyEd.getText().toString().trim();
                    String baseUrl = baseEd == null ? "" : baseEd.getText().toString().trim();
                    KeyGuard.Mismatch mm = KeyGuard.mismatch(p.id, entered);
                    if (mm != null) {
                        new AlertDialog.Builder(a)
                                .setTitle("Wrong Provider Key")
                                .setMessage(mm.message + "\n\nDo you want to save and test this key under " + mm.detectedName + " instead?")
                                .setPositiveButton("Save to " + mm.detectedName, (d2, w2) -> new Thread(() -> {
                                    String res = setupProvider(mm.detectedId, entered, "", false, false, null);
                                    a.runOnUiThread(() -> {
                                        if (onRefresh != null) onRefresh.run();
                                        new AlertDialog.Builder(a).setTitle(mm.detectedName).setMessage(res).setPositiveButton("OK", null).show();
                                    });
                                }).start())
                                .setNegativeButton("Cancel", null)
                                .show();
                        return;
                    }
                    new Thread(() -> {
                        String res = setupProvider(p.id, entered, baseUrl, false, false, null);
                        a.runOnUiThread(() -> {
                            if (onRefresh != null) onRefresh.run();
                            OpenAiBilling.Result lb = lastOpenAiBilling;
                            if ("openai".equals(p.id) && !entered.isEmpty() && lb != null) KeyInventoryUi.showBigResult(a, p.name, res, lb.ok());
                            else new AlertDialog.Builder(a).setTitle(p.name).setMessage(res).setPositiveButton("OK", null).show();
                        });
                    }).start();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
