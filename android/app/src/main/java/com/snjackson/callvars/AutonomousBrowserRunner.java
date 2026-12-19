package com.snjackson.callvars;

import android.app.Activity;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v4.9.3 "You Do It" autonomous browser autopilot.
 * Drives the visible AgentBrowser step by step: inspect DOM, auto-capture keys/URLs, pause at
 * password/2FA/CAPTCHA, ask the configured LLM for the next action, execute it, and repeat.
 * Passwords and verification codes are never sent to the LLM.
 */
final class AutonomousBrowserRunner {
    static final int MAX_STEPS = 18;
    static final String FENCE = new String(new char[]{96, 96, 96});

    static final class Action {
        String action = "wait", text = "", url = "", reason = "";
        int index = -1;
        String signature() { return action + "|" + index + "|" + text + "|" + url; }
    }

    interface Llm { String complete(String system, String user) throws Exception; boolean configured(); }

    private final Activity a;
    private final AgentBrowser browser;
    private final ConnectionAutoFetch autoFetch;
    private final Llm llm;
    private volatile boolean running;
    private volatile boolean stopRequested;
    private volatile boolean waitingForInfo;
    private volatile String pendingInfo = "";
    private final Object infoLock = new Object();

    AutonomousBrowserRunner(Activity a, AgentBrowser browser, ConnectionAutoFetch autoFetch, Llm llm) {
        this.a = a;
        this.browser = browser;
        this.autoFetch = autoFetch;
        this.llm = llm;
        browser.runner = this;
    }

    boolean isRunning() { return running; }

    void stop(String why) {
        stopRequested = true;
        synchronized (infoLock) { infoLock.notifyAll(); }
        browser.setAutopilotRunning(false);
        browser.setPilotBanner("\u23F9 Auto-Pilot stopped. " + (why == null ? "" : why), 0xFFF59E0B);
    }

    /** User supplied info from the Give Info dialog. Non-secret info is used on the next AI step. */
    void giveInfo(String text) {
        synchronized (infoLock) {
            pendingInfo = text == null ? "" : text.trim();
            waitingForInfo = false;
            infoLock.notifyAll();
        }
    }

    // ---------- Pure helpers (JVM testable) ----------

    static String stripFences(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        int f = s.indexOf(FENCE);
        if (f >= 0) {
            s = s.substring(f + 3);
            int nl = s.indexOf('\n');
            if (nl >= 0 && nl < 12) s = s.substring(nl + 1);
            int end = s.indexOf(FENCE);
            if (end >= 0) s = s.substring(0, end);
        }
        int a = s.indexOf('{');
        int b = s.lastIndexOf('}');
        if (a >= 0 && b > a) s = s.substring(a, b + 1);
        return s.trim();
    }

    static Action parseAction(String raw) {
        Action act = new Action();
        try {
            JSONObject o = new JSONObject(stripFences(raw));
            String name = o.optString("action", "").trim().toLowerCase(Locale.ROOT);
            switch (name) {
                case "click": case "type": case "scroll": case "navigate": case "wait": case "ask_user": case "done":
                    act.action = name; break;
                default:
                    act.action = "wait";
                    act.reason = "Could not understand the AI step; re-checking the page.";
                    return act;
            }
            act.index = o.optInt("index", -1);
            act.text = o.optString("text", "");
            act.url = o.optString("url", "");
            act.reason = o.optString("reason", "");
        } catch (Exception e) {
            act.action = "wait";
            act.reason = "The AI reply was not valid JSON; re-checking the page.";
        }
        return act;
    }

    /** True when the last two actions are identical. */
    static boolean isLoop(List<String> history) {
        int n = history.size();
        return n >= 2 && history.get(n - 1).equals(history.get(n - 2));
    }

    static String goalForProvider(String provider) {
        ConnectionAutoFetch.ProviderFetchSpec s = ConnectionAutoFetch.find(provider);
        String id = s == null ? "" : s.id;
        String base = "Navigate to the API keys / developer section, create or generate a new key named CallVarsAI if needed, and reveal or copy it so CallVars can save it. ";
        switch (id) {
            case "plaid": return "Plaid: stay strictly on https://dashboard.plaid.com/developers/keys. If you are on any other Plaid page (especially Webhooks), navigate back to https://dashboard.plaid.com/developers/keys. If the Sandbox or Production secret is masked, click the Show / eye icon next to it. Never open Webhooks or fill an Endpoint URL. Read the Client ID and secret so CallVars can save them.";
            case "mercury": return "Mercury: open Settings > API tokens and create a read-only token if needed. " + base;
            case "stripe": return "Stripe: open Developers > API keys and reveal the secret key or create a restricted key. " + base;
            case "hubspot": return "HubSpot: open Development / Private Apps, create a private app named CallVarsAI with CRM contacts scopes if none exists, and reveal its access token. " + base;
            case "twilio": return "Twilio: open the Console dashboard Account Info and reveal the Account SID, Auth Token and phone number. " + base;
            case "vapi": return "Vapi: open Org Settings > API Keys and reveal/copy the Private API Key. " + base;
            case "email_api": return "Resend or SendGrid: open API Keys, create a key named CallVarsAI if needed, and reveal it. " + base;
            case "github": return "GitHub: open Settings > Developer settings > Personal access tokens, generate a token named CallVarsAI if needed, and reveal it. " + base;
            case "cloudinary": return "Cloudinary: open Settings > API Keys and reveal the cloud name, API key and API secret or CLOUDINARY_URL. " + base;
            case "gmail": return "Google App Passwords: if asked, name the app CallVarsAI, click Create, and reveal the 16-letter app password. " + base;
            case "salesforce": return "Salesforce: open Setup > App Manager / External Client Apps, and reveal the Consumer Key and Secret and the My Domain URL. " + base;
            case "webhook": return "Find the webhook / HTTP endpoint URL on this page and reveal or copy it so CallVars can save it.";
            default: return "Help the user finish what this page is for: navigate menus, click the right buttons, and fill in forms using the info the user gave.";
        }
    }

    /** Removes password-like values from text before it is sent to the LLM. */
    static String redactSecrets(String s) {
        if (s == null) return "";
        return s.replaceAll("(?i)(password|passwd|passcode|pwd)\\s*(is|[:=])\\s*\\S+", "$1 [hidden]");
    }

    static int heuristicTarget(JSONArray elements) {
        String[] wanted = {"create secret key", "create api key", "create new key", "generate token", "generate new token",
                "new token", "create token", "generate", "create", "reveal", "copy", "continue", "next"};
        if (elements == null) return -1;
        for (String w : wanted) {
            for (int i = 0; i < elements.length(); i++) {
                JSONObject e = elements.optJSONObject(i);
                if (e == null || e.optBoolean("disabled", false)) continue;
                String label = e.optString("label", "").toLowerCase(Locale.ROOT);
                if (label.equals(w) || (w.length() > 4 && label.contains(w))) return e.optInt("i", i);
            }
        }
        return -1;
    }

    // ---------- Run loop ----------

    String start(String goal, String provider, String startUrl, String userInfo) {
        if (running) return "Auto-Pilot is already running.";
        running = true;
        stopRequested = false;
        browser.setAutopilotRunning(true);
        try {
            if (startUrl != null && !startUrl.trim().isEmpty()) browser.autopilotNavigate(startUrl);
            else if (!browser.isOpen()) browser.autopilotNavigate("https://duckduckgo.com/");
            return loop(goal == null || goal.trim().isEmpty() ? goalForProvider(provider) : goal.trim(),
                    provider == null ? "" : provider, userInfo == null ? "" : userInfo);
        } catch (Exception e) {
            browser.setPilotBanner("Auto-Pilot error: " + e.getMessage(), 0xFFDC2626);
            return "AUTOPILOT_ERROR: " + e.getMessage();
        } finally {
            running = false;
            browser.setAutopilotRunning(false);
        }
    }

    private String loop(String goal, String provider, String userInfo) throws Exception {
        List<String> history = new ArrayList<>();
        String info = userInfo;
        boolean llmOk = llm != null && llm.configured();
        if (!llmOk) {
            browser.setPilotBanner("Auto-Pilot has no AI brain yet: add an AI key in API Hub (OpenAI, Gemini, OpenRouter...). I'll still try the common buttons like Create / Generate / Reveal.", 0xFFF59E0B);
        }
        ConnectionAutoFetch.ProviderFetchSpec spec = provider.isEmpty() ? null : ConnectionAutoFetch.find(provider);
        String startProvider = provider;
        for (int step = 1; step <= MAX_STEPS && !stopRequested; step++) {
            JSONObject page;
            try { page = new JSONObject(browser.inspectPageForAutopilot()); } catch (Exception e) { page = new JSONObject(); }
            String url = page.optString("url", browser.currentUrl());
            // v4.9.4: follow the website actually open (e.g. Plaid dashboard opened from the Webhook card).
            String detected = ConnectionAutoFetch.detectProviderFromUrl(browser.currentUrl(), startProvider);
            if (detected != null && !detected.isEmpty() && (spec == null || !detected.equals(spec.id))) {
                ConnectionAutoFetch.ProviderFetchSpec ds = ConnectionAutoFetch.find(detected);
                if (ds != null) {
                    spec = ds;
                    goal = goalForProvider(ds.id);
                    if (!browser.autoFetchProviderId().isEmpty()) browser.updateAutoFetchProvider(ds.id, ds.name);
                }
            }
            String title = page.optString("title", "");
            String text = page.optString("text", "");
            JSONArray elements = page.optJSONArray("elements");

            if (spec != null && autoFetch.captureIfFound(spec.id, browser.currentUrl() + "\n" + browser.pageTextForCapture())) {
                String done = "\u2705 Done! Saved & verified " + spec.name + " keys/URLs.";
                browser.setPilotBanner(done, 0xFF34C759);
                speak(done);
                return done;
            }

            String cp = AgentBrowser.detectCheckpoint(url, title, text, page.optBoolean("hasPwd", false),
                    page.optBoolean("hasCaptcha", false), page.optBoolean("hasOtp", false));
            if (!"NONE".equals(cp)) {
                String msg = "Paused: Please enter your password or 2FA code, then tap YOU DO IT \u2014 I'll finish generating the keys! (" + cp + ")";
                browser.setPilotBanner(msg, 0xFFF59E0B);
                speak("Paused. Please enter your password or verification code on the page. I'll continue automatically when the dashboard loads.");
                boolean cleared = false;
                for (int w = 0; w < 150 && !stopRequested; w++) {
                    Thread.sleep(2000);
                    JSONObject p2;
                    try { p2 = new JSONObject(browser.inspectPageForAutopilot()); } catch (Exception e) { continue; }
                    String cp2 = AgentBrowser.detectCheckpoint(p2.optString("url"), p2.optString("title"), p2.optString("text"),
                            p2.optBoolean("hasPwd", false), p2.optBoolean("hasCaptcha", false), p2.optBoolean("hasOtp", false));
                    if ("NONE".equals(cp2)) { cleared = true; break; }
                }
                if (!cleared) return "Paused at " + cp;
                browser.setPilotBanner("Thanks! Auto-Pilot continuing\u2026", 0xFF2D7FF9);
                continue;
            }

            Action act;
            if (llmOk) {
                String reply;
                try { reply = llm.complete(SYSTEM, buildPrompt(goal, info, history, url, title, elements, text, spec == null ? provider : spec.id)); }
                catch (Exception e) { reply = ""; }
                act = parseAction(reply);
            } else {
                act = new Action();
                int t = heuristicTarget(elements);
                if (t >= 0) { act.action = "click"; act.index = t; act.reason = "Trying the key button on this page"; }
                else { act.action = "scroll"; act.text = "down"; act.reason = "Looking for the keys section"; }
            }

            history.add(act.signature());
            if (isLoop(history)) {
                browser.setPilotBanner("Step " + step + ": same step repeated, trying a different way (scrolling)", 0xFFF59E0B);
                browser.autopilotScroll("down");
                history.add("scroll-break|" + step);
                continue;
            }

            String reason = act.reason == null || act.reason.isEmpty() ? act.action : act.reason;
            browser.setPilotBanner("Step " + step + ": " + reason, 0xFF2D7FF9);

            switch (act.action) {
                case "click":
                    if (act.index >= 0) browser.autopilotClick(act.index);
                    break;
                case "type":
                    if (act.index >= 0) browser.autopilotType(act.index, act.text);
                    break;
                case "scroll":
                    browser.autopilotScroll(act.text);
                    break;
                case "navigate":
                    if (act.url.startsWith("http")) browser.autopilotNavigate(act.url);
                    break;
                case "ask_user": {
                    browser.setPilotBanner("\uD83D\uDCAC " + reason + " (tap Give Info)", 0xFFF59E0B);
                    speak(reason);
                    waitingForInfo = true;
                    browser.showGiveInfoDialog(reason);
                    String got = waitForInfo();
                    if (stopRequested) return "Stopped";
                    if (!got.isEmpty()) info = (info + "\n" + got).trim();
                    break;
                }
                case "done": {
                    boolean saved = spec != null && autoFetch.captureIfFound(spec.id, browser.currentUrl() + "\n" + browser.pageTextForCapture());
                    String msg = saved ? "\u2705 Done! Saved & verified " + spec.name + "." : "\u2705 Auto-Pilot finished: " + reason;
                    browser.setPilotBanner(msg, 0xFF34C759);
                    speak(msg);
                    return msg;
                }
                default:
                    Thread.sleep(1800);
            }
        }
        String end = stopRequested ? "Auto-Pilot stopped." : "Auto-Pilot reached its step limit. Tap Scan Page Now & Save Keys if the key is visible, or tap YOU DO IT to continue.";
        browser.setPilotBanner(end, 0xFFF59E0B);
        return end;
    }

    private String waitForInfo() throws InterruptedException {
        synchronized (infoLock) {
            long end = System.currentTimeMillis() + 5 * 60_000;
            while (waitingForInfo && !stopRequested && System.currentTimeMillis() < end) infoLock.wait(2000);
            String got = pendingInfo;
            pendingInfo = "";
            waitingForInfo = false;
            return got;
        }
    }

    private void speak(String s) {
        try { SpokenGuide.say(a, s); } catch (Throwable ignored) { }
    }

    static final String SYSTEM = "You are CallVars Auto-Pilot driving a phone browser for a user with low vision. "
            + "Choose ONE next action to reach the goal. Reply with strict JSON only: "
            + "{\"action\":\"click\"|\"type\"|\"scroll\"|\"navigate\"|\"wait\"|\"ask_user\"|\"done\",\"index\":N,\"text\":\"...\",\"url\":\"...\",\"reason\":\"short status\"}. "
            + "index refers to the numbered elements list. Never ask for or type passwords or 2FA codes; if a login, password, code or CAPTCHA is needed, reply ask_user telling the user to enter it themselves. "
            + "Use ask_user when required information is missing (for example a business name). Reply done when the goal is complete.";

    private String buildPrompt(String goal, String info, List<String> history, String url, String title,
                               JSONArray elements, String text, String provider) {
        SharedPreferences prefs = a.getSharedPreferences("callvars", Activity.MODE_PRIVATE);
        String email = prefs.getString("mail_user", "");
        StringBuilder sb = new StringBuilder();
        sb.append("GOAL: ").append(goal).append('\n');
        sb.append("PROVIDER: ").append(provider).append('\n');
        sb.append("USER INFO (non-secret): default app name \"CallVarsAI\"");
        if (!email.isEmpty()) sb.append("; user email ").append(email);
        if (info != null && !info.isEmpty()) sb.append("; ").append(redactSecrets(info));
        sb.append('\n');
        sb.append("RECENT ACTIONS: ");
        for (int i = Math.max(0, history.size() - 5); i < history.size(); i++) sb.append(history.get(i)).append(" ; ");
        sb.append('\n');
        sb.append("URL: ").append(url).append('\n').append("TITLE: ").append(title).append('\n');
        sb.append("ELEMENTS:\n");
        if (elements != null) {
            for (int i = 0; i < elements.length(); i++) {
                JSONObject e = elements.optJSONObject(i);
                if (e == null) continue;
                sb.append('[').append(e.optInt("i")).append("] ").append(e.optString("tag"));
                if (!e.optString("type").isEmpty()) sb.append('(').append(e.optString("type")).append(')');
                sb.append(": \"").append(e.optString("label")).append('"');
                if (e.optBoolean("disabled")) sb.append(" disabled");
                if (e.optBoolean("password")) sb.append(" PASSWORD_FIELD");
                sb.append('\n');
            }
        }
        sb.append("VISIBLE TEXT:\n").append(text);
        return sb.toString();
    }
}
