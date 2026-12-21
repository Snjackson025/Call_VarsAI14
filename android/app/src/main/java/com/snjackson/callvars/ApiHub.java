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
                    "replicate_key", "", false,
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

    boolean isConnected(ApiProvider p) {
        if (p == null) return false;
        if ("openai".equals(p.id)) return !Secrets.read(host.prefs(), Secrets.OPENAI_KEY).isEmpty();
        if ("gemini".equals(p.id)) return !Secrets.read(host.prefs(), Secrets.GEMINI_KEY).isEmpty();
        return !biz.creds().get(p.storeKey).isEmpty();
    }

    String discoverFormatted(String need) {
        List<ApiProvider> list = match(need);
        StringBuilder sb = new StringBuilder("API HUB RECOMMENDATIONS (" + list.size() + " of " + CATALOG.size() + " providers):\n");
        int max = Math.min(list.size(), 12);
        for (int i = 0; i < max; i++) {
            ApiProvider p = list.get(i);
            boolean conn = isConnected(p);
            sb.append("- ").append(p.name).append(" ('").append(p.id).append("') [")
                    .append(conn ? "CONNECTED" : "NOT_CONNECTED").append("] — ")
                    .append(p.description).append(" ")
                    .append("[Get API Key](").append(p.keyUrl).append(")\n");
        }
        sb.append("\nTap any [Get API Key] link above or ask me to open the key generator directly in the Agent Browser!");
        return sb.toString().trim();
    }

    String setupProvider(String rawId, String apiKey, String customBaseUrl,
                         boolean setActiveLlm, boolean openKeyPage, AgentBrowser browser) {
        ApiProvider p = find(rawId);
        if (p == null) {
            return "Unknown API provider '" + rawId + "'. Call discover_apis('') to browse all " + CATALOG.size() + " supported providers.";
        }
        String key = apiKey == null ? "" : apiKey.trim();
        String base = customBaseUrl == null ? "" : customBaseUrl.trim();
        if (!key.isEmpty()) {
            if ("openai".equals(p.id)) Secrets.put(a, Secrets.OPENAI_KEY, key);
            else if ("gemini".equals(p.id)) Secrets.put(a, Secrets.GEMINI_KEY, key);
            else biz.creds().put(p.storeKey, key);
        }
        if (!base.isEmpty() && !p.baseUrlStoreKey.isEmpty()) {
            biz.creds().put(p.baseUrlStoreKey, base);
        }
        if (setActiveLlm && p.openAiCompatibleLlm) {
            String activeKey = !key.isEmpty() ? key : ("openai".equals(p.id) ? Secrets.read(host.prefs(), Secrets.OPENAI_KEY)
                    : "gemini".equals(p.id) ? Secrets.read(host.prefs(), Secrets.GEMINI_KEY) : biz.creds().get(p.storeKey));
            if (activeKey.isEmpty()) {
                return "NOT_CONNECTED: Save a key for " + p.name + " first at [Get API Key](" + p.keyUrl + "), then activate it as your LLM gateway.";
            }
            String url = !base.isEmpty() ? base : (!p.baseUrlStoreKey.isEmpty() && !biz.creds().get(p.baseUrlStoreKey).isEmpty()
                    ? biz.creds().get(p.baseUrlStoreKey) : p.baseUrl);
            if (!url.endsWith("/chat/completions") && !url.contains("/messages")) {
                url = url.endsWith("/") ? url + "chat/completions" : url + "/chat/completions";
            }
            SharedPreferences prefs = host.prefs();
            if ("gemini".equals(p.id)) {
                prefs.edit().putString("provider", Provider.GEMINI).putString("gemini_model", p.defaultModel).apply();
                Secrets.put(a, Secrets.GEMINI_KEY, activeKey);
            } else {
                prefs.edit().putString("provider", Provider.OPENAI).putString("url", url).putString("model", p.defaultModel).apply();
                Secrets.put(a, Secrets.OPENAI_KEY, activeKey);
            }
            Provider.apply(host.ai(), prefs);
            return "\u2705 Activated " + p.name + " as your live LLM Gateway (" + p.defaultModel + " @ " + url + ")!";
        }
        if (openKeyPage && browser != null) {
            browser.setApiKeyCaptureContext(p.id, p.name, p.storeKey);
            String snap = browser.open(p.keyUrl);
            return "Opened " + p.name + " key generator at [Get API Key](" + p.keyUrl + "). Once you copy your key, tap the top 'Save API Key' bar!\n\n" + snap;
        }
        if (!key.isEmpty()) {
            return "\u2705 Saved encrypted API key for " + p.name + ". " + testLiveKey(p);
        }
        return p.name + " (" + (isConnected(p) ? "CONNECTED" : "NOT_CONNECTED") + ") — [Get API Key](" + p.keyUrl + ").";
    }

    String testLiveKey(ApiProvider p) {
        if (p == null) return "Unknown provider.";
        String key = "openai".equals(p.id) ? Secrets.read(host.prefs(), Secrets.OPENAI_KEY)
                : "gemini".equals(p.id) ? Secrets.read(host.prefs(), Secrets.GEMINI_KEY)
                : biz.creds().get(p.storeKey);
        if (key.isEmpty()) return "NOT_CONNECTED: Add a key for " + p.name + " first (" + p.keyUrl + ").";
        String pingUrl = p.baseUrl;
        if (pingUrl.endsWith("/chat/completions")) {
            pingUrl = pingUrl.substring(0, pingUrl.length() - "/chat/completions".length()) + "/models";
        }
        long t0 = System.currentTimeMillis();
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(pingUrl).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            key = key.trim();   // v4.9.20
            if ("elevenlabs".equals(p.id)) {
                // Scoped ElevenLabs keys speak but can't list voices: test the real text-to-speech endpoint.
                c.disconnect();
                try {
                    VoiceoverEngine.elevenLabsVoice(key, "pNInz6obpgDQGcFmaJgB", "Ok.", 0.5, 0.75, 0.0);
                    return "LIVE OK (ElevenLabs text-to-speech answered with audio, " + (System.currentTimeMillis() - t0) + "ms)";
                } catch (Exception e) {
                    String hint = ScreenplayStudio.invalidKeyHint(key, String.valueOf(e.getMessage()));
                    return hint != null ? hint : "ElevenLabs text-to-speech failed: " + e.getMessage();
                }
            }
            c.setRequestProperty("Authorization", "Bearer " + key);
            if ("anthropic".equals(p.id)) {
                c.setRequestProperty("x-api-key", key);
                c.setRequestProperty("anthropic-version", "2023-06-01");
            }
            int code = c.getResponseCode();
            long ms = System.currentTimeMillis() - t0;
            return (code >= 200 && code < 300)
                    ? "LIVE OK (HTTP " + code + ", " + ms + "ms)"
                    : "HTTP " + code + " (" + ms + "ms) — key saved; verify scopes/endpoint if needed.";
        } catch (Exception e) {
            return "Network check failed: " + e.getMessage();
        }
    }

    void renderApiHubTab(LinearLayout root, AgentBrowser browser, Runnable onRefresh) {
        Ui.note(root, "34 Real APIs & Hassle-Free LLM/Video Gateways. Tap any 'Get API Key' link to open the official key generator in the Agent Browser with a 1-tap Save Key bar, or tap 'Use as LLM' on any OpenAI-compatible gateway.");
        root.addView(KeyInventoryUi.big(a, "\uD83D\uDD11 My Keys & Health", 0xFF0F766E, v -> KeyInventoryUi.show(a)));

        String lastCat = "";
        for (ApiProvider p : CATALOG) {
            if (!p.category.equals(lastCat)) {
                lastCat = p.category;
                Ui.header(root, lastCat);
            }
            boolean conn = isConnected(p);
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.WHITE);
            bg.setCornerRadius(Ui.dp(a, 10));
            bg.setStroke(Ui.dp(a, 1), 0xFFE5E7EB);
            card.setBackground(bg);

            LinearLayout top = new LinearLayout(a);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView tv = Ui.label(a, p.name, 14, 0xFF111111);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView badge = new TextView(a);
            badge.setText(conn ? "CONNECTED" : "ADD KEY");
            badge.setTextSize(10);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setTextColor(Color.WHITE);
            badge.setPadding(Ui.dp(a, 8), Ui.dp(a, 3), Ui.dp(a, 8), Ui.dp(a, 3));
            GradientDrawable bbg = new GradientDrawable();
            bbg.setColor(conn ? 0xFF34C759 : 0xFF6B7280);
            bbg.setCornerRadius(Ui.dp(a, 8));
            badge.setBackground(bbg);
            top.addView(badge);
            card.addView(top);

            TextView desc = Ui.label(a, "", 12, 0xFF4B5563);
            desc.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 6));
            ChatLinks.applyClickableLinks(desc, p.description + "  [Get API Key](" + p.keyUrl + ")",
                    url -> new Thread(() -> setupProvider(p.id, null, null, false, true, browser)).start());
            card.addView(desc);

            List<Button> btns = new ArrayList<>();
            btns.add(Ui.pill(a, "\uD83D\uDD11 Get Key", 0xFF2D7FF9,
                    v -> new Thread(() -> setupProvider(p.id, null, null, false, true, browser)).start()));
            btns.add(Ui.pill(a, "Save Key", 0xFF34C759, v -> openKeyDialog(p, onRefresh)));
            if (p.openAiCompatibleLlm) {
                btns.add(Ui.pill(a, "\u26A1 Use as LLM", 0xFF5856D6, v -> {
                    String res = setupProvider(p.id, null, null, true, false, browser);
                    Toast.makeText(a, res, Toast.LENGTH_LONG).show();
                    if (onRefresh != null) onRefresh.run();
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
        String curKey = "openai".equals(p.id) ? Secrets.read(host.prefs(), Secrets.OPENAI_KEY)
                : "gemini".equals(p.id) ? Secrets.read(host.prefs(), Secrets.GEMINI_KEY)
                : biz.creds().get(p.storeKey);
        EditText keyEd;
        if ("elevenlabs".equals(p.id)) {
            // v4.9.21: big bordered key line with a bright underline, plus Paste.
            form.addView(ElevenKeyUi.label(a, "\uD83D\uDD11 ELEVENLABS API KEY", 16, 0xFF111111, true));
            form.addView(ElevenKeyUi.label(a, "Paste your sk_... key on the line below:", 13, 0xFF444444, false));
            keyEd = ElevenKeyUi.keyField(a);
            form.addView(keyEd, new LinearLayout.LayoutParams(-1, -2));
            final EditText kf = keyEd;
            form.addView(ElevenKeyUi.bigButton(a, "\uD83D\uDCCB Paste Key", 0xFF2563EB, v -> {
                String k = ElevenKeyUi.clipboard(a);
                if (!k.isEmpty()) { kf.setText(k); kf.setSelection(k.length()); }
            }), new LinearLayout.LayoutParams(-1, -2));
        } else keyEd = Ui.field(form, p.name + " API Key", curKey, true);
        EditText baseEd = p.baseUrlStoreKey.isEmpty() ? null
                : Ui.field(form, "Custom Base URL (optional)", biz.creds().get(p.baseUrlStoreKey).isEmpty() ? p.baseUrl : biz.creds().get(p.baseUrlStoreKey), false);
        new AlertDialog.Builder(a)
                .setTitle(p.name)
                .setView(form)
                .setPositiveButton("Save & Test Live", (d, w) -> new Thread(() -> {
                    String res = setupProvider(p.id, keyEd.getText().toString(), baseEd == null ? "" : baseEd.getText().toString(), false, false, null);
                    a.runOnUiThread(() -> {
                        if (onRefresh != null) onRefresh.run();
                        new AlertDialog.Builder(a).setTitle(p.name).setMessage(res).setPositiveButton("OK", null).show();
                    });
                }).start())
                .setNegativeButton("Cancel", null)
                .show();
    }
}
