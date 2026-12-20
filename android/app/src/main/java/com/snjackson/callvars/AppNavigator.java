package com.snjackson.callvars;

import android.app.Activity;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Central programmatic in-app navigation router & live state inspector.
 * Allows CallVars AI (and voice/chat commands) to open ANY screen, tab, or tool directly
 * on the phone instead of instructing the user to go look for menus or tap buttons.
 */
final class AppNavigator {
    static final List<String> ALL_ROUTES = Collections.unmodifiableList(Arrays.asList(
            "home",
            "settings",
            "key_vault",
            "key_inventory",
            "orch_connections",
            "api_hub",
            "orch_crm",
            "orch_dialer",
            "orch_flows",
            "orch_swarm",
            "bidirectional_camera",
            "live_studio",
            "stream_wizard",
            "social_videos",
            "browser",
            "investigate",
            "store",
            "app_links",
            "history",
            "studio",
            "fixit",
            "machines",
            "offline",
            "tracker",
            "cameras",
            "wyze",
            "glasses",
            "permissions",
            "backup",
            "screen_share",
            "game_coach",
            "hazard_watch",
            "vr",
            "tv_cast",
            "bluetooth",
            "response_speed",
            "ai_provider",
            "help"
    ));

    private final Activity a;
    private final Features f;
    private final Features.Host host;
    private volatile String currentScreen = "home";
    private volatile long lastNavMs = 0L;

    AppNavigator(Activity a, Features f, Features.Host host) {
        this.a = a;
        this.f = f;
        this.host = host;
    }

    String currentScreen() { return currentScreen; }

    /** Pure JVM-testable route normalizer mapping natural names & aliases to canonical route IDs. */
    static String normalizeRoute(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "home";
        String s = raw.trim().toLowerCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_')
                .replaceAll("[^a-z0-9_]", "");
        switch (s) {
            case "home": case "main": case "chat": case "call":
                return "home";
            case "settings": case "prefs": case "preferences": case "config":
                return "settings";
            case "key_inventory": case "my_keys": case "keys_health": case "key_health": case "my_keys_health":
                return "key_inventory";
            case "key_vault": case "keys": case "vault": case "api_keys": case "secrets": case "credentials":
                return "key_vault";
            case "orch_connections": case "connections": case "connectors": case "bank": case "banking":
            case "checking": case "plaid": case "mercury": case "stripe": case "email": case "email_setup":
                return "orch_connections";
            case "api_hub": case "apis": case "llm_gateway": case "openrouter": case "litellm": case "apimart":
                return "api_hub";
            case "stream_wizard": case "setup_livestream": case "livestream_setup":
                return "stream_wizard";
            case "orch_crm": case "crm": case "customers": case "contacts": case "leads":
                return "orch_crm";
            case "orch_dialer": case "dialer": case "answering": case "ai_answering": case "voip":
            case "phone": case "twilio": case "vapi": case "call_logs":
                return "orch_dialer";
            case "orch_flows": case "flows": case "webhooks": case "upload": case "uploads":
            case "download": case "downloads": case "files":
                return "orch_flows";
            case "orch_swarm": case "swarm": case "orchestrator": case "orch": case "agents": case "campaigns":
                return "orch_swarm";
            case "bidirectional_camera": case "dual_camera": case "bidir_camera": case "camera":
            case "front_back_camera": case "both_cameras":
                return "bidirectional_camera";
            case "live_studio": case "livestream": case "stream": case "broadcast":
                return "live_studio";
            case "social_videos": case "social": case "tiktok": case "reels": case "shorts":
                return "social_videos";
            case "browser": case "web": case "in_app_browser":
                return "browser";
            case "investigate": case "research":
                return "investigate";
            case "store": case "store_agent": case "ecommerce": case "shop":
                return "store";
            case "app_links": case "links":
                return "app_links";
            case "history": case "ideas": case "notebooks": case "transcripts":
                return "history";
            case "studio": case "creative_studio": case "vfx": case "movies":
                return "studio";
            case "fixit": case "fix_it": case "repair":
                return "fixit";
            case "machines": case "obd": case "modbus": case "hmi":
                return "machines";
            case "offline": case "offline_mode":
                return "offline";
            case "tracker": case "conversation_tracker": case "sit_in":
                return "tracker";
            case "cameras": case "security_cameras": case "rtsp": case "onvif":
                return "cameras";
            case "wyze": case "wyze_cameras":
                return "wyze";
            case "glasses": case "smart_glasses":
                return "glasses";
            case "permissions": case "permission_center":
                return "permissions";
            case "backup": case "restore":
                return "backup";
            case "screen_share": case "share_screen":
                return "screen_share";
            case "game_coach": case "coach":
                return "game_coach";
            case "hazard_watch": case "hazard": case "surroundings":
                return "hazard_watch";
            case "vr": case "vr_mode":
                return "vr";
            case "tv_cast": case "cast": case "tv": case "projection":
                return "tv_cast";
            case "bluetooth": case "headset":
                return "bluetooth";
            case "response_speed": case "speed":
                return "response_speed";
            case "ai_provider": case "provider": case "openai": case "gemini":
                return "ai_provider";
            case "help":
                return "help";
            default:
                return ALL_ROUTES.contains(s) ? s : "unknown:" + s;
        }
    }

    /** Programmatically opens the requested screen directly on the UI thread. */
    String navigate(String rawRoute, String arg) {
        String route = normalizeRoute(rawRoute);
        if (route.startsWith("unknown:")) {
            return "Unknown screen '" + rawRoute + "'. Valid screens: " + String.join(", ", ALL_ROUTES);
        }
        currentScreen = route;
        lastNavMs = System.currentTimeMillis();
        final String extra = arg == null ? "" : arg.trim();

        a.runOnUiThread(() -> {
            switch (route) {
                case "home":
                    f.bidirCamera.stop();
                    break;
                case "settings":
                    host.openSettings();
                    break;
                case "key_inventory":
                    KeyInventoryUi.show(a);
                    break;
                case "key_vault":
                    KeyVault.showKeys(a);
                    break;
                case "orch_connections":
                    f.swarm.page(0);
                    break;
                case "api_hub":
                    f.swarm.page(1);
                    break;
                case "orch_crm":
                    f.swarm.page(2);
                    break;
                case "orch_dialer":
                    f.swarm.page(3);
                    break;
                case "orch_flows":
                    f.swarm.page(4);
                    break;
                case "orch_swarm":
                    f.swarm.page(5);
                    break;
                case "stream_wizard":
                    f.streamWizard.showWizardDialog();
                    break;
                case "bidirectional_camera":
                    f.bidirCamera.open(BidirectionalCamera.parseMode(extra.isEmpty() ? "bidirectional" : extra));
                    break;
                case "live_studio":
                    f.liveStudio.page();
                    break;
                case "social_videos":
                    f.social.page();
                    break;
                case "browser":
                    f.web.browser.open(extra.isEmpty() ? null : extra);
                    break;
                case "investigate":
                    f.web.investigate.page();
                    break;
                case "store":
                    f.store.page();
                    break;
                case "app_links":
                    f.store.links.page();
                    break;
                case "history":
                    f.history.page();
                    break;
                case "studio":
                    f.studio.page();
                    break;
                case "fixit":
                    f.fixIt.page();
                    break;
                case "machines":
                    f.machines.page();
                    break;
                case "offline":
                    f.offline.page();
                    break;
                case "tracker":
                    if (f.tracker.running()) f.tracker.page(); else f.tracker.start();
                    break;
                case "cameras":
                    f.cameras.page();
                    break;
                case "wyze":
                    f.cameras.wyze.page();
                    break;
                case "glasses":
                    f.glasses.page();
                    break;
                case "permissions":
                    PermissionCenter.review(a);
                    break;
                case "backup":
                    f.backup.export(true);
                    break;
                case "screen_share":
                    f.screen.start("Sharing your screen with her", null, null);
                    break;
                case "game_coach":
                    f.coach.menu();
                    break;
                case "hazard_watch":
                    f.hazard.toggle();
                    break;
                case "vr":
                    f.vr.start();
                    break;
                case "tv_cast":
                    f.projection.menu();
                    break;
                case "bluetooth":
                    BluetoothAudio.manage(a, host.prefs());
                    break;
                case "response_speed":
                    ResponseSpeed.quickDialog(a, host.prefs(), null);
                    break;
                case "ai_provider":
                    host.openSettings();
                    break;
                case "help":
                    f.guide.speakHelp(VoiceGuide.HELP_OVERVIEW);
                    break;
            }
        });
        return "Navigated directly to " + route + (extra.isEmpty() ? "" : " (" + extra + ")") + ".";
    }

    /** Returns a live structured snapshot of what is active and visible in CallVars right now. */
    String inspectState() {
        StringBuilder sb = new StringBuilder();
        sb.append("LIVE APP STATE SNAPSHOT:\n");
        sb.append("- Current Screen: ").append(currentScreen).append('\n');
        sb.append("- AI Provider: ").append(host.ai().configured() ? Provider.label(host.ai()) : "Offline / Not configured").append('\n');
        String proj = host.ai().projectFocus.promptSection();
        if (proj != null && !proj.trim().isEmpty()) sb.append("- Active Project: ").append(proj.trim()).append('\n');
        sb.append("- Bidirectional Camera: ").append(f.bidirCamera.mode().name())
                .append(" (hardware concurrent front+back=").append(f.bidirCamera.concurrentSupported()).append(")\n");
        sb.append("- Live Studio: ").append(f.liveStudio.isLive() ? "LIVE" : "idle").append('\n');
        sb.append("- Conversation Tracker: ").append(f.tracker.running() ? "listening" : "idle").append('\n');
        sb.append("- Screen Share: ").append(f.screen.running() ? "active" : "off")
                .append(" | Game Coach: ").append(f.coach.running() ? "on" : "off")
                .append(" | Hazard Watch: ").append(f.hazard.running() ? "on" : "off").append('\n');
        sb.append("- Real CRM Customers: ").append(f.swarm.biz().crm().loadAll().size()).append('\n');
        sb.append("- Agent Browser: ").append(f.agentBrowser.isOpen() ? ("OPEN at " + f.agentBrowser.currentUrl() + (f.agentBrowser.isUserPaused() ? " [PAUSED FOR USER]" : " [ACTIVE]")) : "closed").append('\n');
        sb.append("- Connections:\n").append(f.swarm.biz().listConnectionsSummary()).append('\n');
        sb.append("- SELF-CAPABILITY INVENTORY (what you CAN execute directly):\n");
        sb.append("  * Autonomous Browser Agent: browser_open, browser_inspect, browser_click (by #id/text/CSS), browser_type (React/SPA native setter), browser_scroll, browser_back, browser_pause_for_user\n");
        sb.append("  * Swarm Commander: command_swarm (leads Browser Agent, CRM Bot, Finance Bot, Dialer/Voice Bot, Ops Bot; includes HubSpot Developer Account setup)\n");
        sb.append("  * Permission Gate: request_permission (1-tap Allow / Allow for this session / Deny dialog)\n");
        sb.append("  * Direct Navigation: navigate_app across ").append(ALL_ROUTES.size()).append(" screens/tabs\n");
        sb.append("  * 34-Provider API Hub & LLM/Video Gateways: discover_apis, setup_api_provider (OpenRouter, LiteLLM, OpenAI, Anthropic, Gemini, xAI, Groq, Together, Fireworks, DeepSeek, Mistral, Perplexity, HuggingFace, Replicate, Fal.ai, Runway, Luma, HeyGen, ElevenLabs, RapidAPI, API Mart, Cloudinary, Stripe, Plaid, Mercury, HubSpot, Twilio, Vapi, Resend, SendGrid, GitHub, Zapier, Make, n8n)\n");
        sb.append("  * Live Stream Auto-Setup & Preflight Wizard: check_livestream_readiness, setup_livestream (all 9 platforms)\n");
        sb.append("  * Real Business APIs: Plaid, Mercury, Stripe, HubSpot CRM, Twilio VoIP/SMS, Vapi AI Answering, Resend/SendGrid Email, Multi-Step Webhooks, GitHub/Cloudinary/Multipart Upload, GitHub-auth Streaming Download\n");
        sb.append("  * Bidirectional Camera: camera_control (bidirectional front+back concurrent or alternating dual capture, front, back, flip, capture_both, stop)");
        return sb.toString();
    }
}
