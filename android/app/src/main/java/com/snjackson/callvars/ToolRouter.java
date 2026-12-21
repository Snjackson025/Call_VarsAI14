package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * v4.9.16: sends only the tools a turn needs. A simple question like "What's the weather?" gets a small core set instead
 * of all ~123 tool definitions; domain packs are added only when the message (or recent conversation) mentions them.
 * The 128-tool safety cap still applies afterwards.
 */
final class ToolRouter {
    private ToolRouter() {}

    static final String[] CORE = {
            "web_search", "get_weather", "read_page", "remember", "forget", "manage_keys", "navigate_app", "uai_eos_hub", "list_files",
            "read_file", "share_link", "app_help", "where_am_i", "look_around", "inspect_app_state", "list_calendar_events",
            "create_calendar_event", "ask_ai", "open_page"};

    static final String[] LIVE = {"live_studio", "check_livestream_readiness", "setup_livestream", "start_mode"};
    static final String[] BUSINESS = {"list_real_connections", "check_bank_balance", "stripe_payment_link", "crm_list_customers",
            "crm_add_customer", "crm_sync_customers", "place_real_call", "send_real_sms", "list_real_calls", "send_real_email",
            "run_real_webhook", "upload_real_file", "download_real_file", "list_emails", "send_email", "discover_apis",
            "setup_api_provider", "auto_fetch_connection_keys"};
    static final String[] MEDIA = {"make_media", "create_image", "show_image", "show_code", "post_video", "studio_open",
            "studio_new_movie", "studio_render_dimension", "write_file", "preview_html"};
    static final String[] BROWSER = {"browser_open", "browser_inspect", "browser_pause_for_user", "you_do_it_browser",
            "browser_read", "browser_click", "browser_type", "browser_scroll", "browser_back", "investigate", "case_files"};
    static final String[] SWARM = {"command_swarm", "run_business_swarm", "swarm_status", "start_mode"};
    static final String[] CAMERA = {"glasses", "open_aixcore", "list_cameras", "show_camera", "look_at_camera", "watch_camera",
            "stop_camera_watch", "open_ring", "show_wyze_cameras", "wyze_latest_event", "open_wyze_app", "camera_control",
            "look_at_screen", "glasses_look"};
    static final String[] STORE_DEV = {"store_status", "store_open_page", "store_products", "store_update_product", "store_orders",
            "store_messages", "store_reply", "store_research", "store_margin", "store_marketing", "store_finances", "store_inventory",
            "store_request_approval", "store_approvals", "store_decide", "store_run_daily_check", "store_key_help", "store_send_ad",
            "store_open_app", "github", "write_file", "run_javascript", "show_code", "preview_html", "delete_file"};

    static boolean has(String text, String... words) {
        String t = " " + (text == null ? "" : text.toLowerCase(Locale.ROOT)).replaceAll("[^a-z0-9]+", " ") + " ";
        for (String w : words) if (t.contains(" " + w)) return true;
        return false;
    }

    static boolean asksCapabilities(String text) {
        String t = (text == null ? "" : text.toLowerCase(Locale.ROOT));
        return t.contains("what can you do") || t.contains("what do you do") || t.contains("your features") || t.contains("all tools")
                || t.contains("what are you able") || t.matches(".*\\bhelp\\b.*") && t.split("\\s+").length <= 4;
    }

    /** Names of the tools to offer for this message. context = recent conversation text (may be empty). */
    static Set<String> namesFor(String message, String context) {
        Set<String> out = new HashSet<>(Arrays.asList(CORE));
        String all = (message == null ? "" : message) + " " + (context == null ? "" : context);
        if (asksCapabilities(message)) return null; // everything
        if (has(all, "live", "rtmp", "tiktok", "youtube", "twitch", "facebook", "instagram", "kick", "restream", "solo", "stream", "broadcast", "go live"))
            out.addAll(Arrays.asList(LIVE));
        if (has(all, "business", "crm", "salesforce", "hubspot", "stripe", "square", "paypal", "cash app", "cashapp", "venmo", "chime",
                "plaid", "mercury", "email", "gmail", "sms", "text message", "twilio", "vapi", "invoice", "bank", "payment", "pay",
                "customer", "lead", "contact", "balance", "webhook", "upload", "download"))
            out.addAll(Arrays.asList(BUSINESS));
        if (has(all, "video", "song", "music", "image", "picture", "movie", "studio", "create", "edit", "media", "cloudinary", "draw",
                "photo", "post", "animation", "animate", "donghua", "character", "template", "voiceover", "voice over", "remake", "watch this"))
            out.addAll(Arrays.asList(MEDIA));
        if (has(all, "browser", "website", "web site", "click", "fill", "auto pilot", "autopilot", "you do it", "log in", "login", "sign in", "investigate"))
            out.addAll(Arrays.asList(BROWSER));
        if (has(all, "swarm", "orchestrat", "agent", "campaign", "automat"))
            out.addAll(Arrays.asList(SWARM));
        if (has(all, "glass", "camera", "look", "photo", "see", "ring", "wyze", "watch", "screen"))
            out.addAll(Arrays.asList(CAMERA));
        if (has(all, "store", "shopify", "amazon", "ebay", "etsy", "github", "code", "product", "order", "inventory", "shop", "file", "html", "javascript"))
            out.addAll(Arrays.asList(STORE_DEV));
        if (has(all, "machine", "ssh", "remote")) out.addAll(Arrays.asList("list_remote_machines", "remote_run", "machine"));
        if (has(all, "history", "idea", "conversation", "remember when")) out.addAll(Arrays.asList("history_search", "history_read", "save_idea", "history_organize", "history_open", "history_resume"));
        if (has(all, "bluetooth", "headphone", "speaker", "app", "play store", "install")) out.addAll(Arrays.asList("bluetooth_audio", "list_apps", "open_app", "send_to_app", "play_store_page"));
        return out;
    }

    static String nameOf(JSONObject tool) {
        JSONObject f = tool == null ? null : tool.optJSONObject("function");
        return f == null ? "" : f.optString("name", "");
    }

    static JSONArray selectToolsForMessage(String userMessage, JSONArray allTools, boolean isVoiceCall) throws Exception {
        return selectToolsForMessage(userMessage, "", allTools, isVoiceCall);
    }

    static JSONArray selectToolsForMessage(String userMessage, String context, JSONArray allTools, boolean isVoiceCall) throws Exception {
        if (allTools == null) return new JSONArray();
        Set<String> want = namesFor(userMessage, context);
        JSONArray out = new JSONArray();
        for (int i = 0; i < allTools.length(); i++) {
            JSONObject t = allTools.optJSONObject(i);
            if (t == null) continue;
            if (want == null || want.contains(nameOf(t))) out.put(t);
        }
        // Never send an empty list when tools exist (e.g. renamed core tools): fall back to the full capped list.
        if (out.length() == 0) return Tools.capTools(allTools);
        return Tools.capTools(out);
    }
}
