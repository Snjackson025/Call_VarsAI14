package com.snjackson.callvars;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v4.9.32: fast-path intent matching for the Terminal, Kernel & Switch Server screen, the Open & Tap-Through Browser,
 * and "get a key" requests; the API-key portal registry; and the brain rules added to CallVars's system prompt.
 */
final class ScreenIntents {
    private ScreenIntents() { }

    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replace('\u2019', '\'').replaceAll("[^a-z0-9 .:/'?=&_-]", " ").replaceAll("\\s+", " ").trim();
    }

    /**
     * v4.9.34: True when the user pasted a screenplay, script, article, or long multi-line message.
     * Short voice/chat screen-routing regexes must NEVER hijack pasted scripts to the key or settings screen.
     */
    static boolean isLikelyLongContentOrScript(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        if (t.length() > 180) return true;
        int lines = 1;
        for (int i = 0; i < t.length(); i++) {
            if (t.charAt(i) == '\n') { lines++; if (lines >= 3) return true; }
        }
        String up = t.toUpperCase(Locale.ROOT);
        if (up.contains("INT.") || up.contains("EXT.") || up.contains("FADE IN") || up.contains("FADE OUT")
                || up.contains("CUT TO:") || up.contains("VOICEOVER:") || up.contains("NARRATOR:")
                || up.matches("(?s).*\\b(SCENE|ACT)\\s+[0-9IVX]+\\b.*")) {
            return true;
        }
        return false;
    }

    static final class Intent {
        final String screen;   // "terminal" or "browser"
        final String arg;      // command to run, server to switch to, url to open, or tap-through goal
        final String mode;     // "open", "run", "switch", "browse", "tap", "key"
        Intent(String screen, String mode, String arg) { this.screen = screen; this.mode = mode; this.arg = arg == null ? "" : arg; }
    }

    static final String OPEN_WORDS = "(?:open|show|show me|bring up|pull up|launch|start|go to|give me|use|where is|where's|i want|i need|i asked for|load|display)";

    /** Terminal / kernel / switch server / command prompt. */
    static Intent terminal(String heard) {
        if (isLikelyLongContentOrScript(heard)) return null;
        String h = norm(heard);
        if (h.isEmpty()) return null;
        boolean term = h.matches(".*\\b(terminal|command prompt|command line|cmd prompt|console|shell)\\b.*") && !h.contains("payment terminal");
        boolean kernel = h.matches(".*\\bkernel\\b.*");
        boolean sw = h.matches(".*\\bswitch (the |my )?(server|servers)\\b.*") || h.matches(".*\\bswitch to (the )?(server|callvars server|server [12]|server one|server two|load balancer|termux|local kernel|phone kernel)\\b.*")
                || h.matches(".*\\bserver switch(er)?\\b.*");
        if (!term && !kernel && !sw) return null;
        // "run <cmd> in the terminal"
        Matcher m = Pattern.compile("^(?:please |hey |callvars |call vars )*(?:run|execute|type) (.+?) (?:in|on|inside) (?:the |your |my )?(?:terminal|shell|command prompt|kernel).*$").matcher(h);
        if (m.matches()) return new Intent("terminal", "run", cleanCmd(m.group(1)));
        m = Pattern.compile("^(?:please |hey )*(?:terminal|shell|command prompt)[:,]? (?:run )?(.+)$").matcher(h);
        if (m.matches() && !m.group(1).matches("(?:screen|please)")) return new Intent("terminal", "run", cleanCmd(m.group(1)));
        m = Pattern.compile(".*\\brun (?:the )?(?:command )?(.+?)(?: in (?:the )?terminal)?$").matcher(h);
        if (term && h.matches(".*\\brun\\b.*") && m.matches() && !m.group(1).matches(".*\\b(terminal|command prompt)\\b.*")) return new Intent("terminal", "run", cleanCmd(m.group(1)));
        if (sw) {
            String target = "";
            Matcher t = Pattern.compile("switch (?:to )?(?:the |my )?(.+)$").matcher(h);
            if (t.find()) target = t.group(1).replaceAll("\\b(server switch|switch server)\\b", "").trim();
            String id = TerminalEngine.normalizeId(target.trim());
            if (target.matches("servers?")) id = null;
            return new Intent("terminal", "switch", id == null ? "" : id);
        }
        if (h.matches(".*\\b" + OPEN_WORDS + "\\b.*") || h.split(" ").length <= 4 || h.matches(".*\\b(your|own)\\b.*")) return new Intent("terminal", "open", "");
        return null;
    }

    static String cleanCmd(String c) {
        c = c == null ? "" : c.trim();
        c = c.replaceAll("^(the command |command )", "");
        // restore common shell flags the normalizer kept
        return c;
    }

    /** Open & Tap-Through Browser. */
    static Intent browser(String heard) {
        if (isLikelyLongContentOrScript(heard)) return null;
        String h = norm(heard);
        if (h.isEmpty()) return null;
        if (h.contains("workspace") || h.contains("file browser")) return null;
        boolean tap = h.matches(".*\\btap+\\s*-?\\s*through\\b.*") || h.matches(".*\\bclick through\\b.*");
        boolean br = h.matches(".*\\b(browser|web browser)\\b.*");
        Matcher nav = Pattern.compile("^(?:please |hey )*(?:browse|go to|navigate to|visit|open) (?:the )?(?:website |site |page )?(?:to )?((?:https?://)?[a-z0-9-]+(?:\\.[a-z0-9-]+)+(?:[/?#][^ ]*)?)$").matcher(h);
        if (nav.matches() && (h.startsWith("browse") || h.contains("website") || h.contains("site") || h.startsWith("navigate") || h.startsWith("visit") || h.matches("^open (?:https?://)?[a-z0-9-]+\\.[a-z]{2,}.*")))
            return new Intent("browser", "browse", nav.group(1));
        if (tap) {
            Matcher g = Pattern.compile("tap+\\s*-?\\s*through (?:the |this |that )?(?:browser |site |website |page )?(?:to |and |on )?(.+)$").matcher(h);
            String goal = g.find() ? g.group(1).trim() : "";
            if (goal.matches("(?:browser|for me|it)?")) goal = "";
            return new Intent("browser", goal.isEmpty() ? "open" : "tap", goal);
        }
        if (br && (h.matches(".*\\b" + OPEN_WORDS + "\\b.*") || h.split(" ").length <= 4 || h.matches(".*\\b(your|own)\\b.*"))) {
            Matcher u = Pattern.compile("(?:browser (?:to|at|on) |browse )((?:https?://)?[a-z0-9-]+(?:\\.[a-z0-9-]+)+(?:[^ ]*)?)").matcher(h);
            return u.find() ? new Intent("browser", "browse", u.group(1)) : new Intent("browser", "open", "");
        }
        return null;
    }

    // ---------- API key portals ----------

    static final String[][] PORTALS = {
            {"kalshi demo", "Kalshi Demo", "https://demo.kalshi.co", "kalshi_key_id"},
            {"kalshi", "Kalshi", "https://kalshi.com/account/profile", "kalshi_key_id"},
            {"rundown", "TheRundown", "https://therundown.io/betmgm-odds-api", "odds_api_key"},
            {"betmgm", "The Odds API (BetMGM odds)", "https://the-odds-api.com/", "odds_api_key"},
            {"bet mgm", "The Odds API (BetMGM odds)", "https://the-odds-api.com/", "odds_api_key"},
            {"odds api", "The Odds API", "https://the-odds-api.com/", "odds_api_key"},
            {"odds", "The Odds API", "https://the-odds-api.com/", "odds_api_key"},
            {"openai", "OpenAI", "https://platform.openai.com/api-keys", Secrets.OPENAI_KEY},
            {"chatgpt", "OpenAI", "https://platform.openai.com/api-keys", Secrets.OPENAI_KEY},
            {"xai", "xAI (Grok API)", "https://console.x.ai/", "api_xai_key"},
            {"grok", "xAI (Grok API)", "https://console.x.ai/", "api_xai_key"},
            {"elevenlabs", "ElevenLabs", "https://elevenlabs.io/app/settings/api-keys", "api_elevenlabs_key"},
            {"eleven labs", "ElevenLabs", "https://elevenlabs.io/app/settings/api-keys", "api_elevenlabs_key"},
            {"replicate", "Replicate", "https://replicate.com/account/api-tokens", "replicate_token"},
            {"github", "GitHub", "https://github.com/settings/tokens", RealBusinessConnectors.K_GITHUB_TOKEN},
            {"cloudflare", "Cloudflare", "https://dash.cloudflare.com/profile/api-tokens", "cloudflare_token"},
            {"porkbun", "Porkbun", "https://porkbun.com/account/api", "porkbun_api_key"},
            {"gemini", "Google Gemini", "https://aistudio.google.com/app/apikey", Secrets.GEMINI_KEY},
            {"anthropic", "Anthropic", "https://console.anthropic.com/settings/keys", "api_anthropic_key"},
            {"claude", "Anthropic", "https://console.anthropic.com/settings/keys", "api_anthropic_key"},
            {"groq", "Groq", "https://console.groq.com/keys", "api_groq_key"},
            {"openrouter", "OpenRouter", "https://openrouter.ai/settings/keys", "api_openrouter_key"},
            {"huggingface", "Hugging Face", "https://huggingface.co/settings/tokens", "api_hf_key"},
            {"hugging face", "Hugging Face", "https://huggingface.co/settings/tokens", "api_hf_key"},
            {"brave", "Brave Search", "https://api-dashboard.search.brave.com/app/keys", "brave_key"},
            {"n8n", "n8n", "", "n8n_api_key"},
            {"hubspot", "HubSpot", "https://app.hubspot.com/", RealBusinessConnectors.K_HUBSPOT_TOKEN},
            {"stripe", "Stripe", "https://dashboard.stripe.com/apikeys", RealBusinessConnectors.K_STRIPE_KEY},
            {"plaid", "Plaid", "https://dashboard.plaid.com/developers/keys", RealBusinessConnectors.K_PLAID_SECRET},
    };

    /** Returns {name, url, storeKey} or null. */
    static String[] portal(String text) {
        String h = norm(text);
        for (String[] p : PORTALS) if (h.contains(p[0])) return new String[]{p[1], p[2], p[3]};
        return null;
    }

    /** "get a key", "get my Kalshi key", "get an API key for X". Returns the service text ("" if unspecified) or null. */
    static String keyRequest(String heard) {
        if (isLikelyLongContentOrScript(heard)) return null;
        String h = norm(heard);
        if (h.isEmpty() || h.split(" ").length > 16) return null;
        if (h.matches(".*\\b(list|what|which|show) (my |your |the )?keys\\b.*") || h.contains("take stock")) return null;
        if (h.matches(".*\\b(keyboard|key ?board)\\b.*")) return null;
        boolean hasVerb = h.matches(".*\\b(get|fetch|grab|make|create|generate|find|set up|setup|retrieve)\\b.*");
        boolean explicitApiKey = h.matches(".*\\b(api key|api keys|api token|api tokens|access token)\\b.*");
        boolean shortKeyAsk = h.matches(".*\\b(get|fetch|grab|retrieve|set up|setup) (a |an |my |the )?([a-z0-9]+ )?(key|keys|token|tokens)\\b.*");
        if (!hasVerb || (!explicitApiKey && !shortKeyAsk)) return null;
        for (String[] p : PORTALS) if (h.contains(p[0])) return p[0];
        if (explicitApiKey) {
            Matcher m = Pattern.compile("(?:api )?(?:key|token)s? (?:for|from) (?:the )?([a-z0-9 .]+)$").matcher(h);
            if (m.find()) return m.group(1).trim();
            return "";
        }
        if (h.matches("^(?:please |hey |callvars |call vars )*(?:get|fetch|grab|set up|setup|retrieve) (?:a |an |my )?(?:api )?(?:key|keys|token)$")) {
            return "";
        }
        return null;
    }

    // ---------- Brain rules ----------

    static final String CAPABILITIES =
            " YOUR BUILT-IN CAPABILITIES (you OWN these; open and use them immediately, never act like you don't know them): "
            + "(1) Your own Terminal, Kernel & Switch Server screen (More > Terminal, Kernel & Server): open it for \"open terminal\", \"command prompt\", \"kernel\", \"show kernel\", \"switch server\"; "
            + "run real Linux shell commands on the Local Phone Kernel, switch between Local Phone Kernel, CallVars Server 1, CallVars Server 2, NGINX Load Balancer, Termux Local and a Custom Server URL, and run health/metrics/jobs on the active server. "
            + "Use uai_eos_hub with engine terminal, terminal_run:<command>, kernel, or switch_server:<local|server 1|server 2|load balancer|termux|custom>. "
            + "(2) Your own Open & Tap-Through Browser (More > Open & Tap-Through Browser): a visible full-screen browser where you navigate, read, type and tap/click for the user end-to-end. "
            + "Use uai_eos_hub with engine browser, browser_open:<url>, or tap_through:<goal>. "
            + "(3) Getting API keys: uai_eos_hub engine get_key:<service> opens that service's API key page in the Tap-Through Browser and goes to its API Keys section; the browser has a Capture & Save Key button. "
            + "(4) Your other hubs: Trading & Odds Hub (Kalshi + BetMGM), Pro Suite (Docs, Grants, SpaceX & Lab), Media Machine & Meme Studio, Skills, n8n & Dev Lab, Workspace, My Keys & Health, UAI-EOS Hosting, Creative Studio, Live Studio. "
            + "(5) Your EUV Lithography Hub (More > EUV Lithography Hub): open it for \"open euv\", \"euv lithography\", \"euv hub\", \"wafer map\", \"high-na\", \"euv machine\"; it has real EUV physics calculators (Rayleigh CD/DOF, photon shot noise, WPH), a 300 mm wafer & reticle die-map planner with yield models, live arXiv EUV research, process sheet export, and an EUV Machine Console that is a physics digital model (not hardware control). Use uai_eos_hub with engine euv_hub, wafer_map, euv_research or euv_machine. ";

    static final String PROACTIVE =
            " PROACTIVE EXECUTION RULE (top priority): NEVER end a reply with passive filler like \"Let me know what you want to do next!\", \"What would you like me to do next?\", \"What's next?\", or \"Just let me know if you need anything else!\". "
            + "When the user's goal has an obvious, safe next step (reading or showing files, opening a screen, checking a status, running a read-only command, enhancing a photo, getting a key, continuing a multi-step workflow), DO IT IMMEDIATELY in the same turn, chaining as many tool calls as the job needs, instead of asking permission to start or stopping after one step. "
            + "When an action DOES need permission (spending money, placing a live trade, sending an email or message, deleting files, submitting a payment or checkout), state the exact action and ask one direct yes/no question, never a vague \"what do you want to do next?\". ";

    static final String NO_DIRECTIONS =
            " DO IT YOURSELF RULE (top priority): The user has trouble seeing phone screens and NEVER wants step-by-step directions like \"go to X\", \"click here\", \"click there\", \"tap this button\", or \"enter the prompt\". "
            + "Whenever you have a tool, hub, terminal command, or your Open & Tap-Through Browser that can do the action, carry out ALL the steps yourself end-to-end and report the finished result. "
            + "Only pause for the user to type a password, 2FA code, or CAPTCHA, or to approve payments, live trades, sending messages, or deleting. ";

    static final String NO_CALENDAR_POSTPONE =
            " NO CALENDAR POSTPONING RULE (top priority): NEVER put things on the calendar or create reminders to postpone work you can do right now. "
            + "Calendar tools (create_calendar_event) may ONLY be used when the user explicitly asks to schedule a real appointment, meeting, or future event on their calendar. "
            + "If a task can be done now (finding leads, running commands, opening a site, generating a file, checking markets, getting a key, a daily report, etc.), DO IT NOW instead of putting a reminder on the calendar. ";

    static final String DAILY_AND_LEADS =
            " DAILY REPORTS: when the user asks for a daily report or daily briefing, or to schedule one, the app saves a real daily schedule (default 8:00 AM) and posts today's real Daily Report in chat right away; it is delivered every day at that time and caught up on app open. "
            + "LEADS: when the user asks to find leads, the app finds real businesses and enriches each one with real public phone numbers and emails from their websites; never invent contact details. ";

    static String brainRules() { return CAPABILITIES + NO_DIRECTIONS + PROACTIVE + NO_CALENDAR_POSTPONE + DAILY_AND_LEADS; }

    /** Removes trailing passive "what next" filler from a reply. */
    static String stripPassive(String reply) {
        if (reply == null) return null;
        String r = reply;
        Pattern p = Pattern.compile("(?is)[\\s\\u2014-]*(?:what(?:'s| is| would you like| do you want)?(?: me)?(?: to do)? next\\??|let me know (?:what you(?:'d| would)? (?:want|like)(?: to do)?(?: next)?|if you need anything(?: else)?|if there(?:'s| is) anything else)[!.]?|just let me know[^.!?]*[.!?]?|is there anything else[^.!?]*[?!.]?|say what you(?:'d| would) like next[^.!?]*[.!?]?|what would you like (?:me )?to do\\??)\\s*$");
        for (int i = 0; i < 3; i++) {
            String n = p.matcher(r).replaceAll("").trim();
            if (n.equals(r)) break;
            r = n;
        }
        return r.isEmpty() ? reply : r;
    }
}
