package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * v4.9.14: Key Inventory & Health Tracker. An ordered catalog of every key / credential CallVars stores, with what each one
 * provides, honest health from the last REAL live check, renewal advice, and safe masking (last 4 characters only).
 * Raw secrets never leave this class: everything shown, exported, spoken or sent to the AI is masked.
 */
final class KeyInventory {
    static final String C1 = "1. AI Brain & Voice";
    static final String C2 = "2. Business, CRM & Phones";
    static final String C3 = "3. Email & Media";
    static final String C4 = "4. Banks & Payments";
    static final String C5 = "5. Live Streaming (RTMP)";
    static final String C6 = "6. Stores, Search, Cameras & Other";
    static final String[] CATEGORIES = {C1, C2, C3, C4, C5, C6};

    static final String WORKING = "WORKING", BROKEN = "BROKEN", RENEW = "RENEW", UNTESTED = "UNTESTED", NOT_SET = "NOT_SET";
    /** v4.9.37: OpenAI key is real but its account has $0 credit. */
    static final String NO_CREDIT = "NO_CREDIT";
    static final long DAY = 86400000L;

    static final class Entry {
        final String id, label, category, provides, renewalPolicy, renewUrl, test;
        final String[] storage;   // "s:key" encrypted SecureStore, "p:key" plain settings
        final String[] caps;
        final boolean secret;     // false for public handles / IDs (still shown short)
        final boolean perSession;
        final int defaultRenewDays;

        Entry(String id, String label, String category, String[] storage, String provides, String[] caps,
              String renewalPolicy, String renewUrl, String test, boolean secret, boolean perSession, int renewDays) {
            this.id = id; this.label = label; this.category = category; this.storage = storage; this.provides = provides;
            this.caps = caps; this.renewalPolicy = renewalPolicy; this.renewUrl = renewUrl; this.test = test;
            this.secret = secret; this.perSession = perSession; this.defaultRenewDays = renewDays;
        }
    }

    private static Entry e(String id, String label, String cat, String storage, String provides, String caps,
                           String renew, String url, String test) {
        return new Entry(id, label, cat, storage.split(","), provides, caps.split(","), renew, url, test, true, false, 90);
    }

    private static final String ROTATE = "Rotate every 90 days, or right away if it stops working or may have been exposed.";
    private static final String SESSION = "Per-session key: copy a fresh key from the platform each time you go live.";
    private static final String OAUTH = "Auto-refreshes with its client credentials; make a new secret only if it was rotated or revoked.";

    static List<Entry> catalog() {
        List<Entry> c = new ArrayList<>();
        // 1. AI Brain & Voice
        c.add(e("openai", "OpenAI (main AI Brain)", C1, "s:key", "Powers CallVars AI chat, reasoning, hearing, and image creation.", "ai_chat,images,speech_to_text", ROTATE, "https://platform.openai.com/api-keys", "ai:openai"));
        c.add(e("gemini", "Google Gemini", C1, "s:gemini_key", "A second AI brain for chat, vision, and hearing calls.", "ai_chat,vision,speech_to_text", ROTATE, "https://aistudio.google.com/app/apikey", "ai:gemini"));
        c.add(e("anthropic", "Anthropic Claude", C1, "s:api_anthropic_key", "Claude AI chat and coding help.", "ai_chat,code", ROTATE, "https://console.anthropic.com/settings/keys", "ai:anthropic"));
        c.add(e("xai", "xAI Grok", C1, "s:api_xai_key", "Grok AI chat and reasoning.", "ai_chat", ROTATE, "https://console.x.ai/", "ai:xai"));
        c.add(e("openrouter", "OpenRouter (unified AI gateway)", C1, "s:api_openrouter_key", "One key that reaches 200+ AI models (OpenAI, Claude, Gemini, Grok, Llama, DeepSeek).", "ai_chat", ROTATE, "https://openrouter.ai/keys", "ai:openrouter"));
        c.add(e("groq", "Groq", C1, "s:api_groq_key", "Very fast AI chat with open models.", "ai_chat", ROTATE, "https://console.groq.com/keys", "ai:groq"));
        c.add(e("together", "Together AI", C1, "s:api_together_key", "AI chat with open models.", "ai_chat", ROTATE, "https://api.together.xyz/settings/api-keys", "ai:together"));
        c.add(e("fireworks", "Fireworks AI", C1, "s:api_fireworks_key", "AI chat with open models.", "ai_chat", ROTATE, "https://fireworks.ai/account/api-keys", "ai:fireworks"));
        c.add(e("deepseek", "DeepSeek", C1, "s:api_deepseek_key", "DeepSeek AI chat and reasoning.", "ai_chat", ROTATE, "https://platform.deepseek.com/api_keys", "ai:deepseek"));
        c.add(e("mistral", "Mistral AI", C1, "s:api_mistral_key", "Mistral AI chat.", "ai_chat", ROTATE, "https://console.mistral.ai/api-keys/", "ai:mistral"));
        c.add(e("perplexity", "Perplexity Sonar", C1, "s:api_perplexity_key", "AI answers that search the live web.", "ai_chat,web_search", ROTATE, "https://www.perplexity.ai/settings/api", "ai:perplexity"));
        c.add(e("huggingface", "Hugging Face", C1, "s:api_hf_key,s:hf_token", "Hugging Face models, and downloads of gated offline models.", "ai_chat,offline_models", ROTATE, "https://huggingface.co/settings/tokens", "ai:huggingface"));
        c.add(e("litellm", "LiteLLM / custom gateway", C1, "s:api_litellm_key,s:api_litellm_base_url", "Connects your own LiteLLM or OpenAI-compatible AI gateway.", "ai_chat", ROTATE, "https://docs.litellm.ai/docs/proxy/quick_start", "ai:litellm"));
        c.add(e("apimart", "API Mart / custom gateway", C1, "s:api_apimart_key,s:api_apimart_base_url", "Connects the API Mart or another custom AI gateway.", "ai_chat", ROTATE, "https://apimart.ai/", "ai:apimart"));
        c.add(e("custom_ai", "Custom AI base URL", C1, "s:api_custom_base_url", "Points CallVars at your own OpenAI-compatible AI server.", "ai_chat", "Change it if you move or replace your AI server.", "", "none"));
        c.add(e("replicate", "Replicate", C1, "s:replicate_token,s:replicate_key", "Makes AI videos, music and songs, and runs AI models.", "video_generation,music_generation,images", ROTATE, "https://replicate.com/account/api-tokens", "ai:replicate"));
        c.add(e("fal", "Fal.ai", C1, "s:api_fal_key", "AI video (Kling, Veo) and image (Flux) generation.", "video_generation,images", ROTATE, "https://fal.ai/dashboard/keys", "ai:fal"));
        c.add(e("runway", "Runway", C1, "s:api_runway_key", "Runway AI video generation.", "video_generation", ROTATE, "https://dev.runwayml.com/", "ai:runway"));
        c.add(e("luma", "Luma Dream Machine", C1, "s:api_luma_key", "Luma AI video generation.", "video_generation", ROTATE, "https://lumalabs.ai/dream-machine/api/keys", "ai:luma"));
        c.add(e("heygen", "HeyGen", C1, "s:api_heygen_key", "AI avatar videos with a talking presenter.", "video_generation,avatar", ROTATE, "https://app.heygen.com/settings?nav=API", "ai:heygen"));
        c.add(e("elevenlabs", "ElevenLabs voice", C1, "s:api_elevenlabs_key", "Natural AI voices and text to speech.", "voice,tts", ROTATE, "https://elevenlabs.io/app/settings/api-keys", "ai:elevenlabs"));
        c.add(e("rapidapi", "RapidAPI marketplace", C1, "s:api_rapidapi_key", "Access to APIs sold on the RapidAPI marketplace.", "api_marketplace", ROTATE, "https://rapidapi.com/developer/apps", "none"));
        // 2. Business, CRM & Phones
        c.add(e("salesforce", "Salesforce CRM", C2, "s:biz_salesforce_domain_url,s:biz_salesforce_consumer_key,s:biz_salesforce_consumer_secret", "Syncs leads, contacts, and deals with your Salesforce CRM.", "crm", OAUTH, "https://login.salesforce.com/", "biz:salesforce"));
        c.add(e("hubspot", "HubSpot CRM", C2, "s:biz_hubspot_access_token", "Reads and syncs contacts with your HubSpot CRM.", "crm", ROTATE, "https://app.hubspot.com/", "biz:hubspot"));
        c.add(e("twilio", "Twilio phone & SMS", C2, "s:biz_twilio_account_sid,s:biz_twilio_auth_token,s:biz_twilio_from_number,s:biz_twilio_twiml_url", "Sends text messages (SMS) and makes phone calls from your Twilio number.", "sms,phone_calls", "Rotate the Auth Token in Twilio if calls or texts start failing; rotate every 90 days as a habit.", "https://console.twilio.com/", "biz:twilio"));
        c.add(e("vapi", "Vapi AI phone answering", C2, "s:biz_vapi_api_key,s:biz_vapi_assistant_id,s:biz_vapi_phone_number_id", "Lets an AI assistant answer and place phone calls.", "phone_calls,ai_answering", ROTATE, "https://dashboard.vapi.ai/api-keys", "biz:vapi"));
        c.add(e("github", "GitHub", C2, "s:github_token", "Lists repos, files issues, and commits files to your GitHub.", "code_repo", "GitHub tokens expire on the date you chose (or never). Make a new one if GitHub says it expired.", "https://github.com/settings/tokens", "biz:github"));
        c.add(e("porkbun", "Porkbun domain registrar", C2, "s:porkbun_api_key,s:porkbun_secret_key", "Shows live domain prices and auto-wires DNS to GitHub Pages in UAI-EOS Get a Domain.", "domains,dns", "Make new API keys in Porkbun if they stop working. Turn on API access for each domain.", "https://porkbun.com/account/api", "porkbun"));
        c.add(e("webhook", "Business webhook", C2, "s:biz_webhook_url,s:biz_webhook_auth_header", "Sends events to your own automation (Zapier, Make, your server).", "automation,webhook", "Change it if the webhook URL or its secret changes.", "", "biz:webhook"));
        c.add(e("n8n_url", "n8n URL", C2, "s:n8n_url", "Address of your n8n instance. Used by Skills, n8n & Dev Lab to test and list workflows.", "automation,n8n", "Change it if you move n8n to a new address.", "https://docs.n8n.io/api/", ""));
        c.add(e("windy_api_key", "Windy Webcams API key", C2, "s:windy_api_key", "Searches real live public webcams by city in Pro Suite > Public Live Cams.", "webcams,public_cams", "Make a new Webcams API key at api.windy.com if it stops working.", "https://api.windy.com/webcams", ""));
        c.add(e("n8n_api_key", "n8n API key", C2, "s:n8n_api_key", "Lets CallVars list your n8n workflows (n8n > Settings > n8n API).", "automation,n8n", "Create a new n8n API key if it leaks or expires.", "https://docs.n8n.io/api/authentication/", ""));
        c.add(e("callvars_backend_url", "CallVars Backend URL (Load Balancer / CDN)", C2, "s:callvars_backend_url", "Address of your own CallVars Cloud Stack (infra/). Used by the Compute & Infrastructure Control Plane in UAI-EOS 001.", "backend,hosting", "Change it if you move the stack to a new server or domain.", "https://github.com/Snjackson025/Call_VarsAI14/blob/master/infra/README.md", "backend"));
        c.add(e("callvars_backend_token", "CallVars Backend Bearer Token", C2, "s:callvars_backend_token", "Lets the app run compute jobs on your CallVars Cloud Stack (/api/jobs).", "backend", "Generate a new CALLVARS_BACKEND_TOKEN in infra/.env and restart the stack if it leaks.", "https://github.com/Snjackson025/Call_VarsAI14/blob/master/infra/README.md", "backend"));
        // 3. Email & Media
        c.add(e("gmail", "Gmail / IMAP email", C3, "p:mail_user,s:mail_pass,p:mail_host", "Reads your inbox and sends email from your account.", "email_read,email_send", "Re-verify if your password or 2-step verification changes, or if Google revokes the app password.", "https://myaccount.google.com/apppasswords", "mail"));
        c.add(e("resend", "Resend email", C3, "s:biz_resend_api_key,s:biz_resend_from", "Sends business email through Resend.", "email_send", ROTATE, "https://resend.com/api-keys", "biz:resend"));
        c.add(e("sendgrid", "SendGrid email", C3, "s:biz_sendgrid_api_key,s:biz_sendgrid_from", "Sends business email through SendGrid.", "email_send", ROTATE, "https://app.sendgrid.com/settings/api_keys", "biz:sendgrid"));
        c.add(e("cloudinary", "Cloudinary media", C3, "s:biz_cloudinary_cloud_name,s:biz_cloudinary_upload_preset,s:biz_cloudinary_url", "Uploads images and videos to the web for sharing and campaigns.", "media_upload", "Change it if you change the cloud name or upload preset.", "https://console.cloudinary.com/settings/api-keys", "cloudinary"));
        c.add(e("upload", "Custom upload endpoint", C3, "s:biz_upload_endpoint_url,s:biz_upload_auth_header", "Uploads files to your own web server.", "media_upload", "Change it if your server address or its secret changes.", "", "none"));
        // 4. Banks & Payments
        c.add(e("stripe", "Stripe payments", C4, "s:biz_stripe_secret_key", "Checks your Stripe balance and takes card payments.", "payments", ROTATE, "https://dashboard.stripe.com/apikeys", "biz:stripe"));
        c.add(e("square", "Square payments", C4, "s:biz_square_access_token,s:biz_square_location_id,s:biz_square_env,s:biz_square_pay_url", "Takes payments with Square and shares your Square payment link.", "payments", ROTATE, "https://developer.squareup.com/apps", "biz:square"));
        c.add(e("paypal", "PayPal payments", C4, "s:biz_paypal_client_id,s:biz_paypal_client_secret,s:biz_paypal_env,s:biz_paypal_me_handle,s:biz_paypal_qr_url", "Takes payments with PayPal and shares your PayPal.Me link or QR.", "payments", OAUTH, "https://developer.paypal.com/dashboard/applications", "biz:paypal"));
        c.add(e("cashapp", "Cash App", C4, "s:biz_cashapp_cashtag,s:biz_cashapp_note,s:biz_cashapp_qr_url", "Shares your Cash App $cashtag payment link or QR so people can pay you.", "payments", "Update it if you change your $cashtag.", "https://cash.app/", "biz:cashapp"));
        c.add(e("venmo", "Venmo", C4, "s:biz_venmo_handle,s:biz_venmo_note,s:biz_venmo_qr_url", "Shares your Venmo payment link or QR so people can pay you.", "payments", "Update it if you change your Venmo username.", "https://venmo.com/", "biz:venmo"));
        c.add(e("chime", "Chime", C4, "s:biz_chime_pay_tag,s:biz_chime_routing,s:biz_chime_account_last4,s:biz_chime_account,s:biz_chime_qr_url", "Shares your Chime Pay Anyone tag, bank details, or QR so people can pay you.", "payments,banking", "Update it if your Chime details change.", "https://www.chime.com/", "biz:chime"));
        c.add(e("plaid", "Plaid bank connection", C4, "s:biz_plaid_client_id,s:biz_plaid_secret,s:biz_plaid_access_token,s:biz_plaid_env", "Reads checking and savings balances and transactions through Plaid.", "banking", "Re-link the bank if Plaid says the item needs login again.", "https://dashboard.plaid.com/developers/keys", "biz:plaid"));
        c.add(e("mercury", "Mercury business checking", C4, "s:biz_mercury_api_token", "Reads your Mercury business accounts and balances.", "banking", ROTATE, "https://app.mercury.com/settings/tokens", "biz:mercury"));
        // 5. Live streaming
        c.add(rtmp("tiktok", "TikTok LIVE stream key", true, "https://livecenter.tiktok.com/producer"));
        c.add(rtmp("instagram", "Instagram Live stream key", true, "https://www.instagram.com/"));
        c.add(rtmp("facebook", "Facebook Live stream key", true, "https://www.facebook.com/live/producer"));
        c.add(rtmp("x", "X (Twitter) Live stream key", true, "https://x.com/i/live-studio"));
        c.add(rtmp("youtube", "YouTube Live stream key", false, "https://studio.youtube.com/"));
        c.add(rtmp("twitch", "Twitch stream key", false, "https://dashboard.twitch.tv/settings/stream"));
        c.add(rtmp("kick", "Kick stream key", false, "https://kick.com/dashboard/settings/stream"));
        c.add(rtmp("tagged", "Tagged Live stream key", true, "https://www.tagged.com/"));
        c.add(rtmp("custom", "Restream bridge / Custom RTMP stream key", false, "https://restream.io/"));
        c.add(e("youtube_data", "YouTube Data API key", C5, "s:live_yt_key", "Reads your YouTube live chat so CallVars can answer viewers.", "live_chat", ROTATE, "https://console.cloud.google.com/apis/credentials", "ai:youtube_data"));
        // 6. Stores, search, cameras & other (also real credentials stored by CallVars)
        String[][] stores = {
                {"shopify", "Shopify store", "https://shopify.dev/docs/apps/build/dev-dashboard/create-apps-using-dev-dashboard", "shop,token,client_id,client_secret"},
                {"amazon", "Amazon Seller", "https://developer-docs.amazon.com/sp-api/docs/registering-your-application", "client_id,client_secret,refresh_token"},
                {"ebay", "eBay store", "https://developer.ebay.com/my/keys", "client_id,client_secret,refresh_token"},
                {"etsy", "Etsy shop", "https://www.etsy.com/developers/your-apps", "keystring,shared_secret,refresh_token"},
                {"woocommerce", "WooCommerce store", "https://woocommerce.com/document/woocommerce-rest-api/", "key,secret"},
                {"square", "Square Online store", "https://developer.squareup.com/apps", "token"},
                {"bigcommerce", "BigCommerce store", "https://support.bigcommerce.com/s/article/Store-API-Accounts", "token"},
                {"wix", "Wix store", "https://manage.wix.com/account/api-keys", "api_key"},
                {"walmart", "Walmart Marketplace", "https://developer.walmart.com/", "client_id,client_secret"}};
        for (String[] s : stores) {
            StringBuilder sk = new StringBuilder();
            for (String f : s[3].split(",")) sk.append(sk.length() > 0 ? "," : "").append("s:store_").append(s[0]).append("_").append(f);
            c.add(e("store_" + s[0], s[1], C6, sk.toString(), "Lets the store agent read and manage products, orders and inventory on " + s[1] + ".", "store,ecommerce", ROTATE, s[2], "none"));
        }
        // v4.9.31: Trading & Odds Hub (Kalshi + BetMGM)
        c.add(e("kalshi_key_id", "Kalshi Key ID", C6, "s:kalshi_key_id", "Identifies your Kalshi API key for the Kalshi Trading Bot (Trading & Odds Hub).", "trading,kalshi", ROTATE, "https://kalshi.com/account/profile", "kalshi"));
        c.add(e("kalshi_private_key", "Kalshi Private Key (PEM)", C6, "s:kalshi_private_key_pem", "Signs Kalshi Trading Bot requests (RSA-PSS or Ed25519). Demo keys work on Demo; kalshi.com keys work on Production.", "trading,kalshi", ROTATE, "https://kalshi.com/account/profile", "kalshi"));
        c.add(e("odds_api_key", "TheRundown / Odds API Key", C6, "s:odds_api_key", "Reads live BetMGM odds for the BetMGM Odds & Line Scanner (The Odds API or TheRundown free tiers).", "odds,betmgm", ROTATE, "https://the-odds-api.com/", "odds"));
        c.add(e("brave", "Brave Search", C6, "p:brave_key", "Lets CallVars search the web with Brave Search.", "web_search", ROTATE, "https://api-dashboard.search.brave.com/app/keys", "ai:brave"));
        c.add(e("google_cse", "Google Programmable Search", C6, "p:google_cse_key,p:google_cse_cx", "Lets CallVars search the web with Google.", "web_search", ROTATE, "https://programmablesearchengine.google.com/", "none"));
        return c;
    }

    private static Entry rtmp(String id, String label, boolean perSession, String url) {
        String name = label.replace(" stream key", "");
        String policy = perSession ? SESSION : "Stays the same until you reset it on the platform; reset it if the platform rejects it. " + (id.equals("custom") ? "Restream relay keys last until you reset them." : "");
        return new Entry("live_" + id, label, C5, new String[]{"s:live_key_" + id, "s:live_url_" + id},
                "Broadcasts live video from Live Studio to " + name + ".", new String[]{"live_stream", "live_" + id},
                policy.trim(), url, "rtmp:" + id, true, perSession, 0);
    }

    // ------------------------------------------------------------------ reading values

    private static String read(Context c, String ref) {
        int i = ref.indexOf(':');
        String where = ref.substring(0, i), k = ref.substring(i + 1);
        String v = "s".equals(where) ? SecureStore.get(c).getString(k, "")
                : c.getSharedPreferences("callvars", Context.MODE_PRIVATE).getString(k, "");
        return v == null ? "" : v.trim();
    }

    private static boolean isMeta(String k) {
        return k.startsWith("live_url_");
    }

    /** The main secret value of an entry (first non-empty storage key that isn't just a server URL). */
    static String secretValue(Context c, Entry en) {
        String first = "";
        for (String ref : en.storage) {
            String v = read(c, ref);
            if (v.isEmpty()) continue;
            if (isMeta(ref.substring(2))) { if (first.isEmpty()) first = v; continue; }
            return v;
        }
        return first;
    }

    static boolean configured(Context c, Entry en) {
        if (en.id.startsWith("live_") && !en.id.equals("youtube_data")) return !read(c, "s:live_key_" + en.id.substring(5)).isEmpty();
        if (en.id.equals("gmail")) return !read(c, "p:mail_user").isEmpty() && !read(c, "s:mail_pass").isEmpty();
        if (en.id.equals("salesforce")) return !read(c, "s:biz_salesforce_consumer_key").isEmpty() && !read(c, "s:biz_salesforce_consumer_secret").isEmpty();
        if (en.id.equals("twilio")) return !read(c, "s:biz_twilio_account_sid").isEmpty() && !read(c, "s:biz_twilio_auth_token").isEmpty();
        for (String ref : en.storage) if (!read(c, ref).isEmpty()) return true;
        return false;
    }

    /** Masks to the last 4 characters; values shorter than 8 characters show only dots. */
    static String mask(String v) {
        if (v == null) return "";
        String s = v.trim();
        if (s.isEmpty()) return "";
        if (s.length() < 8) return "\u2022\u2022\u2022\u2022";
        return "\u2022\u2022\u2022\u2022" + s.substring(s.length() - 4);
    }

    // ------------------------------------------------------------------ metadata

    private static SharedPreferences meta(Context c) { return SecureStore.get(c); }

    static long savedAt(Context c, Entry en) {
        long t = meta(c).getLong("keymeta_saved_at_" + en.id, 0);
        if (t == 0 && configured(c, en)) {
            // Saved before tracking existed: start counting from the first time the inventory sees it.
            t = System.currentTimeMillis();
            meta(c).edit().putLong("keymeta_saved_at_" + en.id, t).apply();
        }
        return t;
    }

    /** Called from SecureStore whenever a stored value changes: stamps the saved date and clears the old health result. */
    static void onSecureWrite(Context c, Set<String> keys) {
        if (c == null || keys == null) return;
        try {
            SharedPreferences.Editor ed = null;
            for (Entry en : catalog()) {
                for (String ref : en.storage) {
                    if (!ref.startsWith("s:")) continue;
                    if (keys.contains(ref.substring(2))) {
                        if (ed == null) ed = meta(c).edit();
                        ed.putLong("keymeta_saved_at_" + en.id, System.currentTimeMillis());
                        ed.remove("keymeta_last_checked_" + en.id).remove("keymeta_last_ok_" + en.id).remove("keymeta_last_msg_" + en.id);
                        break;
                    }
                }
            }
            if (ed != null) ed.apply();
        } catch (Throwable ignored) { }
    }

    static String customLabel(Context c, Entry en) { return meta(c).getString("keymeta_custom_label_" + en.id, ""); }

    static int renewDays(Context c, Entry en) { return meta(c).getInt("keymeta_renew_days_" + en.id, en.defaultRenewDays); }

    static void setLabelAndRenew(Context c, Entry en, String label, int days) {
        SharedPreferences.Editor ed = meta(c).edit();
        if (label == null || label.trim().isEmpty()) ed.remove("keymeta_custom_label_" + en.id); else ed.putString("keymeta_custom_label_" + en.id, label.trim());
        if (days > 0) ed.putInt("keymeta_renew_days_" + en.id, days); else ed.remove("keymeta_renew_days_" + en.id);
        ed.apply();
    }

    static void recordCheck(Context c, Entry en, boolean ok, String msg) {
        meta(c).edit().putLong("keymeta_last_checked_" + en.id, System.currentTimeMillis())
                .putBoolean("keymeta_last_ok_" + en.id, ok)
                .putString("keymeta_last_msg_" + en.id, msg == null ? "" : clip(msg, 600)).apply();
    }

    // ------------------------------------------------------------------ status

    static final class Row {
        Entry e;
        boolean configured;
        String status, masked = "", label, lastMsg = "";
        long savedAt, lastChecked;
        int renewDays;
    }

    /** Pure status rule, also used by tests. */
    static String statusOf(boolean configured, boolean checked, boolean ok, boolean perSession, long savedAt, int renewDays, long now) {
        if (!configured) return NOT_SET;
        if (checked && !ok) return BROKEN;
        if (perSession) return RENEW;
        if (renewDays > 0 && savedAt > 0 && now - savedAt > renewDays * DAY) return RENEW;
        return checked ? WORKING : UNTESTED;
    }

    static Row row(Context c, Entry en) {
        Row r = new Row();
        r.e = en;
        r.configured = configured(c, en);
        r.savedAt = savedAt(c, en);
        r.lastChecked = meta(c).getLong("keymeta_last_checked_" + en.id, 0);
        r.lastMsg = meta(c).getString("keymeta_last_msg_" + en.id, "");
        boolean ok = meta(c).getBoolean("keymeta_last_ok_" + en.id, false);
        r.renewDays = renewDays(c, en);
        String rawVal = r.configured ? secretValue(c, en) : "";
        KeyGuard.Mismatch mm = r.configured ? KeyGuard.mismatch(en.id, rawVal) : null;
        if (mm != null) {
            r.status = BROKEN;
            r.lastMsg = mm.message;
        } else {
            r.status = statusOf(r.configured, r.lastChecked > 0, ok, en.perSession, r.savedAt, r.renewDays, System.currentTimeMillis());
            // v4.9.37: never show WORKING for an OpenAI key whose paid request failed for no credit.
            if (r.configured && r.lastChecked > 0 && !ok && isNoCreditMsg(r.lastMsg)) r.status = NO_CREDIT;
        }
        r.masked = r.configured ? mask(rawVal) : "";
        String cl = customLabel(c, en);
        r.label = cl == null || cl.trim().isEmpty() ? en.label : en.label + " (" + cl.trim() + ")";
        return r;
    }

    static List<Row> rows(Context c) {
        List<Row> out = new ArrayList<>();
        for (Entry en : catalog()) out.add(row(c, en));
        return out;
    }

    static boolean isNoCreditMsg(String msg) {
        return msg != null && msg.startsWith(OpenAiBilling.NO_CREDIT_TEXT);
    }

    static String pill(String status) {
        switch (status) {
            case WORKING: return "\u2705 WORKING";
            case NO_CREDIT: return "\uD83D\uDCB8 NO CREDIT ON THIS ACCOUNT";
            case BROKEN: return "\u274C BROKEN / EXPIRED";
            case RENEW: return "\u26A0\uFE0F RENEW SOON";
            case UNTESTED: return "\uD83D\uDFE1 SAVED (NOT TESTED YET)";
            default: return "\u26AA NOT SET";
        }
    }

    static String summary(List<Row> rows) {
        int saved = 0, working = 0, broken = 0, renew = 0, untested = 0, missing = 0, nocredit = 0;
        for (Row r : rows) {
            if (r.configured) saved++;
            switch (r.status) {
                case WORKING: working++; break;
                case BROKEN: broken++; break;
                case NO_CREDIT: nocredit++; break;
                case RENEW: renew++; break;
                case UNTESTED: untested++; break;
                default: missing++;
            }
        }
        return saved + " Saved \u00B7 " + working + " Working \u00B7 " + (nocredit > 0 ? nocredit + " No Credit \u00B7 " : "") + broken + " Broken \u00B7 " + renew + " Need Renewal \u00B7 "
                + untested + " Not Tested \u00B7 " + missing + " Not Set";
    }

    static boolean matchesFilter(Row r, String filter) {
        String f = filter == null ? "all" : filter.trim().toLowerCase(Locale.ROOT);
        switch (f) {
            case "saved": return r.configured;
            case "broken": case "attention": case "needs_attention": return r.status.equals(BROKEN) || r.status.equals(RENEW) || r.status.equals(NO_CREDIT);
            case "missing": return !r.configured;
            default: return true;
        }
    }

    // ------------------------------------------------------------------ live checks (real requests only)

    static final class Check { boolean ok; boolean ran; String msg; }

    static Check check(Context c, Entry en) {
        Check k = new Check();
        if (!configured(c, en)) { k.msg = "Not set."; return k; }
        try {
            String t = en.test;
            if (t.startsWith("biz:")) {
                String id = t.substring(4);
                RealBusinessConnectors.Result r = new RealBusinessConnectors(c).testConnection(id);
                k.ran = true;
                k.ok = r.ok;
                k.msg = (r.httpCode > 0 ? "HTTP " + r.httpCode + " \u2014 " : "") + r.summary;
                if (id.equals("cloudinary")) { k = cloudinary(c); }
            } else if (t.equals("backend")) {
                String base = CloudStack.normalizeBase(SecureStore.get(c).getString("callvars_backend_url", ""));
                k.ran = true;
                if (base == null) { k.ok = false; k.msg = CloudStack.NOT_CONNECTED; }
                else {
                    UaiEosEngines.Resp r = UaiEosEngines.http(base + "/health", "GET", null, null, 12000);
                    k.ok = r.code == 200 && r.body.contains("serverId");
                    String tok = SecureStore.get(c).getString("callvars_backend_token", "").trim();
                    k.msg = "GET /health HTTP " + r.code + (k.ok ? " - backend reachable" + (tok.isEmpty() ? " (no backend token saved; jobs need one)" : "") : "") + ". " + CloudStack.lbCard(base, r).replace('\n', ' ');
                    if (en.id.equals("callvars_backend_token") && !tok.isEmpty()) k.msg += " Token is checked when a job runs (a wrong token gets HTTP 401).";
                }
            } else if (t.equals("porkbun")) {
                String r = DomainGet.porkbunPing(c);
                k.ran = true;
                k.ok = r.startsWith("Porkbun connected");
                k.msg = r;
            } else if (t.equals("mail")) {
                String r = Tools.testSavedEmail(c);
                k.ran = true;
                k.ok = r != null && r.startsWith("CONNECTED");
                k.msg = r;
            } else if (t.startsWith("rtmp:")) {
                StudioDestinations sd = new StudioDestinations(c, c.getSharedPreferences("callvars", Context.MODE_PRIVATE));
                StudioDestinations.Dest d = null;
                for (StudioDestinations.Dest x : sd.all()) if (x.preset.id.equals(t.substring(5))) d = x;
                String url = d == null ? "" : (d.url == null ? "" : d.url.trim());
                if (url.isEmpty()) { k.msg = "Stream key saved, but no server URL is saved, so nothing could be tested."; k.ran = false; }
                else {
                    LiveIngest.Probe p = LiveIngest.probe(LiveIngest.publishUrl(url), d.key, 8000);
                    k.ran = true;
                    k.ok = p.ok;
                    k.msg = p.ok ? "Server reachable (RTMP handshake OK). The stream key itself is only checked when you Go Live." : p.message;
                }
            } else if (t.equals("cloudinary")) {
                k = cloudinary(c);
            } else if (t.equals("kalshi")) {
                k.ran = true;
                String pem = SecureStore.get(c).getString("kalshi_private_key_pem", "");
                if (!pem.trim().isEmpty()) {
                    try { KalshiSigner.load(pem); } catch (Exception ex) { k.ok = false; k.msg = "The Kalshi private key could not be read: " + ex.getMessage(); return k; }
                }
                if (KalshiClient.keyId(c).isEmpty() || pem.trim().isEmpty()) { k.ok = false; k.msg = "Saved, but both the Kalshi Key ID and the Kalshi Private Key (PEM) are needed."; return k; }
                KalshiClient.Resp r = KalshiClient.call(c, "GET", "/portfolio/balance", null, true);
                k.ok = r.ok();
                k.msg = KalshiClient.envName(KalshiClient.isProd(c)) + " - " + (r.ok() ? "Kalshi accepted the signed request (" + KalshiSigner.keyTypeName(pem) + ")." : KalshiClient.describe(r));
            } else if (t.equals("odds")) {
                k.ran = true;
                String key = BetMgmOdds.key(c);
                BetMgmOdds.Resp r = BetMgmOdds.get("https://api.the-odds-api.com/v4/sports/?apiKey=" + BetMgmOdds.enc(key), null);
                if (r.code == 200) { k.ok = true; k.msg = "The Odds API accepted the key."; }
                else {
                    // sports list is public, so confirm the key with an events request instead
                    java.util.Map<String, String> h3 = new java.util.HashMap<>(); h3.put("X-TheRundown-Key", key);
                    String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
                    BetMgmOdds.Resp r3 = BetMgmOdds.get("https://therundown.io/api/v2/sports/4/events/" + today + "?market_ids=1", h3);
                    if (r3.code == 200) { k.ok = true; k.msg = "TheRundown accepted the key."; }
                    else { k.ok = false; k.msg = "Neither The Odds API (HTTP " + r.code + ") nor TheRundown (HTTP " + r3.code + ") accepted this key."; }
                }
            } else if (t.startsWith("ai:")) {
                k = aiCheck(c, en, t.substring(3));
            } else {
                k.msg = "No automatic live check for this one yet; it stays Not Tested.";
            }
        } catch (Exception ex) {
            k.ran = true;
            k.ok = false;
            k.msg = "Check failed: " + ex.getClass().getSimpleName() + " " + ex.getMessage();
        }
        k.msg = redact(c, k.msg);
        if (k.ran) recordCheck(c, en, k.ok, k.msg);
        return k;
    }

    private static Check cloudinary(Context c) throws Exception {
        Check k = new Check();
        String cloud = read(c, "s:biz_cloudinary_cloud_name");
        if (cloud.isEmpty()) {
            String u = read(c, "s:biz_cloudinary_url");
            int at = u.lastIndexOf('@');
            if (at >= 0) cloud = u.substring(at + 1);
        }
        if (cloud.isEmpty()) { k.msg = "No Cloudinary cloud name saved."; return k; }
        int[] r = http("https://res.cloudinary.com/" + cloud + "/image/upload/sample.jpg", null, null);
        k.ran = true;
        // A real cloud answers 200 (sample image) ; an unknown cloud name answers 404.
        k.ok = r[0] == 200;
        k.msg = k.ok ? "Cloudinary cloud '" + cloud + "' answered (HTTP 200)." : "HTTP " + r[0] + " \u2014 Cloudinary did not find cloud '" + cloud + "'.";
        return k;
    }

    private static Check aiCheck(Context c, Entry en, String id) throws Exception {
        Check k = new Check();
        String key = secretValue(c, en);
        KeyGuard.Mismatch mm = KeyGuard.mismatch(en.id, key);
        if (mm != null) {
            k.ran = true;
            k.ok = false;
            k.msg = mm.message;
            return k;
        }
        String url, header = "Authorization", prefix = "Bearer ";
        switch (id) {
            case "openai": url = "https://api.openai.com/v1/models"; break;
            case "gemini": url = "https://generativelanguage.googleapis.com/v1beta/models"; header = "x-goog-api-key"; prefix = ""; break;
            case "anthropic": url = "https://api.anthropic.com/v1/models"; header = "x-api-key"; prefix = ""; break;
            case "xai": url = "https://api.x.ai/v1/models"; break;
            case "openrouter": url = "https://openrouter.ai/api/v1/key"; break;
            case "groq": url = "https://api.groq.com/openai/v1/models"; break;
            case "together": url = "https://api.together.xyz/v1/models"; break;
            case "fireworks": url = "https://api.fireworks.ai/inference/v1/models"; break;
            case "deepseek": url = "https://api.deepseek.com/models"; break;
            case "mistral": url = "https://api.mistral.ai/v1/models"; break;
            case "perplexity": url = "https://api.perplexity.ai/models"; break;
            case "huggingface": url = "https://huggingface.co/api/whoami-v2"; break;
            case "replicate": url = "https://api.replicate.com/v1/account"; break;
            case "elevenlabs": url = "https://api.elevenlabs.io/v1/user"; header = "xi-api-key"; prefix = ""; break;
            case "fal": url = "https://api.fal.ai/v1/models"; header = "Authorization"; prefix = "Key "; break;
            case "heygen": url = "https://api.heygen.com/v2/user/remaining_quota"; header = "X-Api-Key"; prefix = ""; break;
            case "runway": url = "https://api.dev.runwayml.com/v1/organization"; break;
            case "luma": url = "https://api.lumalabs.ai/dream-machine/v1/credits"; break;
            case "brave": url = "https://api.search.brave.com/res/v1/web/search?q=callvars&count=1"; header = "X-Subscription-Token"; prefix = ""; break;
            case "youtube_data": url = "https://www.googleapis.com/youtube/v3/videoCategories?part=snippet&regionCode=US&key=" + java.net.URLEncoder.encode(key, "UTF-8"); header = null; break;
            case "litellm": case "apimart": {
                String base = read(c, "s:api_" + id + "_base_url");
                if (base.isEmpty()) { k.msg = "Key saved, but no base URL is saved for this gateway, so it can't be tested."; return k; }
                base = base.replaceAll("/+$", "");
                url = base.endsWith("/models") ? base : (base.endsWith("/v1") ? base + "/models" : base + "/v1/models");
                break;
            }
            default: k.msg = "No automatic live check for this one yet."; return k;
        }
        key = key == null ? "" : key.trim();   // v4.9.20
        if (id.equals("elevenlabs")) return elevenLabsCheck(key);
        if (id.equals("openai")) {
            // v4.9.37: real billing test (tiny paid request) + organization / project headers.
            OpenAiBilling.Result br = OpenAiBilling.live(key);
            k.ran = true;
            k.ok = br.ok();
            k.msg = br.report();
            return k;
        }
        int[] r = http(url, header, header == null ? null : prefix + key, id.equals("anthropic") || id.equals("runway"));
        k.ran = true;
        int code = r[0];
        if (id.equals("perplexity") && code == 404) { k.ok = true; }
        else k.ok = code >= 200 && code < 300;
        if (k.ok) k.msg = "Verified live (HTTP " + code + ").";
        else if (code == 401 || code == 403) k.msg = "HTTP " + code + " Unauthorized \u2014 key expired, revoked, or wrong.";
        else if (code == 429) k.msg = "HTTP 429 \u2014 key accepted but out of credit or rate limited.";
        else k.msg = "HTTP " + code + " \u2014 the provider did not accept this check.";
        return k;
    }

    /** v4.9.20: scoped sk_ keys can speak (text_to_speech) but get 401 missing_permissions on /v1/user. Probe real TTS before calling a key broken. */
    private static Check elevenLabsCheck(String key) throws Exception {
        Check k = new Check();
        k.ran = true;
        String[] u = getWithBody("https://api.elevenlabs.io/v1/user", key);
        int code = Integer.parseInt(u[0]);
        if (code >= 200 && code < 300) { k.ok = true; k.msg = "Verified live (HTTP " + code + ")."; return k; }
        if (ScreenplayStudio.scopedPermissionDenied(code, u[1]) || code == 401) {
            int tts = ttsProbe(key);
            if (tts >= 200 && tts < 300) {
                k.ok = true;
                k.msg = ScreenplayStudio.scopedPermissionDenied(code, u[1])
                        ? "WORKING (Scoped TTS key): text-to-speech answered HTTP " + tts + ". The key isn't allowed to read the account or voice list, which voiceovers don't need."
                        : "WORKING: text-to-speech answered HTTP " + tts + ".";
                return k;
            }
            k.ok = false;
            String hint = ScreenplayStudio.invalidKeyHint(key, u[1]);
            k.msg = hint != null ? hint : "HTTP " + code + " and the text-to-speech probe answered HTTP " + tts + " - key expired, revoked, or wrong.";
            if (tts == 429) { k.ok = true; k.msg = "Key accepted but out of credit or rate limited (HTTP 429)."; }
            return k;
        }
        k.ok = false;
        k.msg = code == 429 ? "HTTP 429 - key accepted but out of credit or rate limited." : "HTTP " + code + " - the provider did not accept this check.";
        return k;
    }

    private static String[] getWithBody(String url, String key) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000); h.setReadTimeout(10000);
        h.setRequestProperty("xi-api-key", key);
        int code = h.getResponseCode();
        String body = readBody(code >= 400 ? h.getErrorStream() : h.getInputStream());
        h.disconnect();
        return new String[]{String.valueOf(code), body};
    }

    private static int ttsProbe(String key) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL("https://api.elevenlabs.io/v1/text-to-speech/pNInz6obpgDQGcFmaJgB").openConnection();
        h.setRequestMethod("POST"); h.setDoOutput(true);
        h.setConnectTimeout(15000); h.setReadTimeout(30000);
        h.setRequestProperty("xi-api-key", key);
        h.setRequestProperty("Content-Type", "application/json");
        h.setRequestProperty("Accept", "audio/mpeg");
        try (java.io.OutputStream o = h.getOutputStream()) { o.write("{\"text\":\"Ok.\",\"model_id\":\"eleven_multilingual_v2\"}".getBytes("UTF-8")); }
        int code = h.getResponseCode();
        h.disconnect();
        return code;
    }

    private static String readBody(java.io.InputStream in) {
        if (in == null) return "";
        try (java.io.InputStream i = in) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096]; int n;
            while ((n = i.read(b)) > 0 && o.size() < 20000) o.write(b, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    private static int[] http(String url, String header, String value) throws Exception { return http(url, header, value, false); }

    private static int[] http(String url, String header, String value, boolean anthropicVersion) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setRequestMethod("GET");
        h.setConnectTimeout(10000);
        h.setReadTimeout(10000);
        h.setInstanceFollowRedirects(true);
        if (header != null && value != null) h.setRequestProperty(header, value);
        if (anthropicVersion) {
            h.setRequestProperty("anthropic-version", "2023-06-01");
            h.setRequestProperty("X-Runway-Version", "2024-11-06");
        }
        int code = h.getResponseCode();
        h.disconnect();
        return new int[]{code};
    }

    /** Removes any stored secret that might appear in an error message. */
    static String redact(Context c, String msg) {
        if (msg == null) return "";
        String out = msg;
        try {
            for (Entry en : catalog()) for (String ref : en.storage) {
                String v = read(c, ref);
                if (v.length() >= 6 && out.contains(v)) out = out.replace(v, mask(v));
            }
        } catch (Throwable ignored) { }
        return clip(out, 600);
    }

    static String clip(String s, int n) { return s == null ? "" : s.length() <= n ? s : s.substring(0, n) + "\u2026"; }

    static String when(long t) {
        return t <= 0 ? "never" : new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US).format(new Date(t));
    }

    static String day(long t) {
        return t <= 0 ? "unknown" : new SimpleDateFormat("MMM d, yyyy", Locale.US).format(new Date(t));
    }

    // ------------------------------------------------------------------ export, digest, task matching

    static String renewalLine(Row r) {
        String s = r.e.renewalPolicy;
        if (r.e.perSession && r.configured) s = "Per-session key \u2014 refresh before going live. " + s;
        else if (r.status.equals(RENEW)) s = "Saved " + day(r.savedAt) + ", older than " + r.renewDays + " days. " + s;
        if (r.status.equals(BROKEN) && !r.lastMsg.isEmpty()) s = "Last check failed: " + r.lastMsg + " Renew it. " + s;
        if (!r.e.renewUrl.isEmpty()) s += " Renew at: " + r.e.renewUrl;
        return s;
    }

    static String exportText(List<Row> rows, String filter) {
        StringBuilder b = new StringBuilder("CallVars Key Inventory (keys are masked; only the last 4 characters are shown)\n");
        b.append("Made ").append(when(System.currentTimeMillis())).append("\n").append(summary(rows)).append("\n");
        int n = 0;
        for (String cat : CATEGORIES) {
            boolean head = false;
            for (Row r : rows) {
                if (!r.e.category.equals(cat) || !matchesFilter(r, filter)) continue;
                if (!head) { b.append("\n").append(cat).append("\n"); head = true; }
                n++;
                b.append(n).append(". ").append(r.label).append(" \u2014 ").append(pill(r.status)).append("\n");
                if (r.configured) b.append("   Key: ").append(r.masked).append(" \u00B7 saved ").append(day(r.savedAt))
                        .append(" \u00B7 last checked ").append(when(r.lastChecked)).append("\n");
                if (!r.lastMsg.isEmpty() && r.configured) b.append("   Last result: ").append(r.lastMsg).append("\n");
                b.append("   Provides: ").append(r.e.provides).append("\n");
                b.append("   Renewal: ").append(renewalLine(r)).append("\n");
            }
        }
        if (n == 0) b.append("\nNothing matches this filter.\n");
        return b.toString();
    }

    /** v4.9.16: ultra-compact masked digest for the AI system prompt (a couple of short lines, never full keys). */
    static String digest(Context c) {
        List<Row> rows = rows(c);
        StringBuilder saved = new StringBuilder(), bad = new StringBuilder();
        int missing = 0;
        for (Row r : rows) {
            if (!r.configured) { missing++; continue; }
            String item = r.e.label + " " + r.masked;
            if (r.status.equals(BROKEN) || r.status.equals(RENEW)) bad.append(bad.length() > 0 ? ", " : "").append(item).append(r.status.equals(BROKEN) ? " (broken)" : " (renew)");
            else saved.append(saved.length() > 0 ? ", " : "").append(item);
        }
        StringBuilder b = new StringBuilder("\n\nKeys: ");
        b.append(saved.length() == 0 ? "none saved" : "saved: " + clip(saved.toString(), 400));
        if (bad.length() > 0) b.append(". Broken/renew: ").append(clip(bad.toString(), 250));
        b.append(". Not set: ").append(missing).append(". Call manage_keys for full details. Never reveal full keys.");
        return b.toString();
    }

    static File saveExport(Context c, File workspace, String text) throws Exception {
        File f = new File(workspace, "key_inventory.txt");
        WorkspaceFiles.writeText(f, text);
        return f;
    }

    static final String[][] TASKS = {
            {"sms", "sms,text message,texting,send text,send sms"},
            {"phone_calls", "phone call,call someone,dial,voice call,make calls"},
            {"ai_answering", "answer calls,answering service,receptionist"},
            {"crm", "crm,salesforce,hubspot,leads,contacts,customers,deals,sync crm"},
            {"email_send", "email,send email,mail"},
            {"media_upload", "upload video,upload image,upload media,host video,share video link,cdn,upload file"},
            {"images", "generate image,generate images,make picture,draw,image generation,create image"},
            {"video_generation", "generate video,make video,ai video,make a movie,video generation"},
            {"music_generation", "music,song,make a song"},
            {"voice", "voice,text to speech,tts,realistic voice"},
            {"payments", "payment,payments,take payments,get paid,charge,checkout,pay link,payment qr"},
            {"banking", "bank,banking,balance,checking,transactions"},
            {"live_stream", "live stream,livestream,go live,stream,broadcast,rtmp"},
            {"live_chat", "live chat,youtube chat,read chat"},
            {"code_repo", "github,repo,repository,commit,code"},
            {"web_search", "web search,search the web,google search,brave"},
            {"ai_chat", "ai chat,ai brain,chat,reasoning,another ai"},
            {"store", "store,shop,shopify,etsy,ebay,amazon,products,orders,inventory"},
            {"automation", "webhook,zapier,automation"},
            {"offline_models", "offline model,gated model"},
    };

    static String capabilityFor(String task) {
        String t = task == null ? "" : task.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return "";
        String best = "";
        int bestLen = 0;
        for (String[] row : TASKS) {
            if (t.equals(row[0])) return row[0];
            for (String w : row[1].split(",")) {
                if (t.contains(w) && w.length() > bestLen) { best = row[0]; bestLen = w.length(); }
            }
        }
        return best;
    }

    static boolean hasCap(Entry en, String cap) {
        for (String x : en.caps) if (x.equals(cap)) return true;
        return false;
    }

    /** Answers "do I need a key for X?" from the live inventory. */
    static String checkTask(Context c, String task) {
        String cap = capabilityFor(task);
        if (cap.isEmpty()) return "I couldn't match \"" + task + "\" to a key type. Try words like send sms, upload video, take payments, stream to youtube, sync crm, or generate images.";
        List<Row> rows = rows(c);
        String want = null;
        String tl = task.toLowerCase(Locale.ROOT);
        if (cap.equals("live_stream")) {
            for (String p : new String[]{"youtube", "facebook", "instagram", "tiktok", "twitch", "kick", "restream"})
                if (tl.contains(p)) want = "live_" + (p.equals("restream") ? "custom" : p);
        }
        StringBuilder have = new StringBuilder(), bad = new StringBuilder(), missing = new StringBuilder();
        for (Row r : rows) {
            if (!hasCap(r.e, cap) && !(want != null && r.e.id.equals(want))) continue;
            if (want != null && !r.e.id.equals(want) && !r.e.id.equals("live_custom")) continue;
            String line = r.label + (r.configured ? " " + r.masked : "") + " \u2014 " + pill(r.status) + ". Provides: " + r.e.provides
                    + (r.configured ? "" : " Get it at: " + r.e.renewUrl) + "\n";
            if (!r.configured) missing.append("- ").append(line);
            else if (r.status.equals(BROKEN) || r.status.equals(RENEW)) bad.append("- ").append(line).append("  ").append(renewalLine(r)).append("\n");
            else have.append("- ").append(line);
        }
        StringBuilder b = new StringBuilder("Key check for \"" + task + "\" (" + cap.replace('_', ' ') + "):\n");
        if (have.length() > 0) b.append("Saved keys that cover this:\n").append(have);
        if (bad.length() > 0) b.append("Saved but broken or due for renewal:\n").append(bad);
        if (have.length() == 0 && bad.length() == 0) b.append("You don't have a key for this yet. ");
        if (missing.length() > 0) b.append(have.length() == 0 && bad.length() == 0 ? "You would need one of these:\n" : "Other keys that could also do this (not set):\n").append(missing);
        return b.toString().trim();
    }

    /** Entries whose storage names are known, for tests. */
    static Set<String> ids() {
        Set<String> s = new LinkedHashSet<>();
        for (Entry e : catalog()) s.add(e.id);
        return s;
    }

    static List<String> categoriesOf() { return Arrays.asList(CATEGORIES); }
}
