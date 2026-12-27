package com.snjackson.callvars;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v4.9.32: autonomous multi-step Tap-Through loop for the Open & Tap-Through Browser.
 * inspect elements -> choose next action (AI planner when configured, otherwise keyword matching) -> type / click / scroll
 * -> wait for the page -> continue until the goal is reached. Stops only at login/password/2FA/CAPTCHA, payment,
 * deleting, or sending external messages, and asks the user before those.
 */
final class TapThroughPilot {
    interface Driver {
        String inspect();
        String click(String target);
        String type(String target, String text, boolean submit);
        String scroll(String dir);
        String open(String url);
        String pageText();
        String currentUrl();
        boolean isOpen();
        void log(String line);
        void highlight(String target);
    }
    interface Planner { String complete(String system, String user) throws Exception; boolean configured(); }

    static final int MAX_STEPS = 12;
    static final Pattern RISKY = Pattern.compile("(?i)\\b(buy|pay|payment|checkout|check out|place (your )?order|purchase|delete|remove|erase|send|post|publish|transfer|withdraw|donate|confirm order|submit order|subscribe)\\b");
    static final Pattern LOGIN = Pattern.compile("(?i)(log ?in|sign ?in|password|checkpoint: (password|captcha|verification_code))");

    final Driver d;
    final Planner planner;
    volatile boolean stop;

    TapThroughPilot(Driver d, Planner planner) { this.d = d; this.planner = planner; }

    static final class Action {
        String kind = "", target = "", text = "", note = "";
        boolean submit;
    }

    static Action parse(String json) {
        Action a = new Action();
        if (json == null) return a;
        int s = json.indexOf('{'), e = json.lastIndexOf('}');
        if (s < 0 || e <= s) return a;
        try {
            JSONObject o = new JSONObject(json.substring(s, e + 1));
            a.kind = o.optString("action", "").toLowerCase(Locale.ROOT).trim();
            a.target = o.optString("target", "").trim();
            a.text = o.optString("text", "");
            a.note = o.optString("note", "");
            a.submit = o.optBoolean("submit", false);
        } catch (Exception ignored) { }
        return a;
    }

    /** Pulls text the user wants typed: quoted text, or words after "enter/type/search for/prompt". */
    static String textToEnter(String goal) {
        if (goal == null) return "";
        Matcher q = Pattern.compile("[\"\u201c']([^\"\u201d']{1,4000})[\"\u201d']").matcher(goal);
        if (q.find()) return q.group(1);
        Matcher m = Pattern.compile("(?i)\\b(?:enter|type|write|input|put|search for|search|prompt(?: is|:)?|ask for)\\s+(?:in\\s+)?(?:the\\s+)?(?:prompt\\s+)?(?:box\\s+)?(.+?)(?:\\s+(?:and|then)\\s+(?:click|tap|press|hit|generate|submit|go)\\b.*)?$").matcher(goal.trim());
        if (m.find()) {
            String t = m.group(1).trim();
            if (t.matches("(?i)(the |my |a )?(prompt|text|query|search)")) return "";
            return t;
        }
        return "";
    }

    static String urlIn(String goal) {
        if (goal == null) return "";
        Matcher m = Pattern.compile("(?i)\\b(?:go to|open|visit|navigate to|browse)\\s+(?:the\\s+)?((?:https?://)?[a-z0-9-]+(?:\\.[a-z0-9-]+)+(?:/[^\\s,]*)?)").matcher(goal);
        if (m.find()) return m.group(1);
        m = Pattern.compile("(?i)\\b(https?://[^\\s,]+)").matcher(goal);
        return m.find() ? m.group(1) : "";
    }

    /** Words in the goal that name a button to click. */
    static List<String> clickWords(String goal) {
        List<String> out = new ArrayList<>();
        if (goal == null) return out;
        Matcher m = Pattern.compile("(?i)\\b(?:click|tap|press|hit)\\s+(?:on\\s+)?(?:the\\s+)?[\"']?([a-z0-9][a-z0-9 ]{0,40}?)[\"']?(?:\\s+(?:button|link|tab))?(?:\\s*(?:,|\\.|;|$|\\band\\b|\\bthen\\b))").matcher(goal + ".");
        while (m.find()) out.add(m.group(1).trim());
        String g = goal.toLowerCase(Locale.ROOT);
        for (String k : new String[]{"generate", "api keys", "api key", "create key", "create new key", "search", "continue", "next", "go"})
            if (g.contains(k) && !out.contains(k)) out.add(k);
        return out;
    }

    /** Parses the inspect() listing into [id, label] pairs. */
    static List<String[]> elements(String inspect) {
        List<String[]> out = new ArrayList<>();
        if (inspect == null) return out;
        Matcher m = Pattern.compile("(?m)^\\[(\\d+)\\]\\s*([a-z]+)(?:\\(([^)]*)\\))?:\\s*\"(.*)\"\\s*$").matcher(inspect);
        while (m.find()) out.add(new String[]{m.group(1), m.group(4), m.group(2) + (m.group(3) == null ? "" : ":" + m.group(3))});
        return out;
    }

    static String checkpoint(String inspect) {
        if (inspect == null) return "NONE";
        Matcher m = Pattern.compile("(?m)^Checkpoint:\\s*(\\S+)").matcher(inspect);
        return m.find() ? m.group(1) : "NONE";
    }

    /** Heuristic next action without AI. */
    static Action heuristic(String goal, String inspect, List<String> done) {
        Action a = new Action();
        List<String[]> els = elements(inspect);
        String text = textToEnter(goal);
        if (!text.isEmpty() && !done.contains("typed")) {
            for (String[] e : els) {
                String kind = e[2].toLowerCase(Locale.ROOT), lbl = e[1].toLowerCase(Locale.ROOT);
                if (kind.startsWith("textarea") || kind.contains("text") || kind.contains("search") || lbl.contains("prompt") || lbl.contains("search") || lbl.contains("describe") || lbl.contains("message")) {
                    a.kind = "type"; a.target = e[0]; a.text = text; return a;
                }
            }
            for (String[] e : els) if (e[2].startsWith("input") && !e[2].contains("submit") && !e[2].contains("button")) { a.kind = "type"; a.target = e[0]; a.text = text; return a; }
        }
        for (String w : clickWords(goal)) {
            if (done.contains("click:" + w)) continue;
            String wl = w.toLowerCase(Locale.ROOT);
            for (String[] e : els) {
                String lbl = e[1].toLowerCase(Locale.ROOT);
                if (!lbl.isEmpty() && (lbl.equals(wl) || lbl.contains(wl))) { a.kind = "click"; a.target = e[0]; a.note = w; return a; }
            }
        }
        a.kind = "done";
        a.note = "No more matching steps on this page.";
        return a;
    }

    static final String SYS = "You drive a visible phone browser for a user with low vision. You get the user's GOAL and the current page (URL, numbered interactive elements, visible text). "
            + "Reply with ONE JSON object only: {\"action\":\"click|type|scroll|open|done|pause\",\"target\":\"element number or visible text or URL\",\"text\":\"text to type\",\"submit\":false,\"note\":\"short reason\"}. "
            + "Do the goal step by step: type the requested text into the matching input, click the matching button, open links/menus that lead to the goal (for API keys: 'API Keys', 'API', 'Developers', 'Tokens', 'Create key'). "
            + "Use done when the goal is reached or nothing more can be done. Use pause ONLY for password, 2FA, CAPTCHA, payment/checkout, deleting, or sending a message. Never type passwords or card numbers.";

    String run(String goal) {
        stop = false;
        StringBuilder log = new StringBuilder();
        if (goal == null) goal = "";
        goal = goal.trim();
        if (goal.isEmpty()) return "Tell me what to do on the page, for example: search for weather, or enter a prompt and click generate.";
        String url = urlIn(goal);
        if (!url.isEmpty()) { d.log("Opening " + url); d.open(url); log.append("Opened ").append(url).append('\n'); }
        else if (!d.isOpen()) { d.open("https://duckduckgo.com/"); }
        List<String> done = new ArrayList<>();
        String last = "";
        int same = 0;
        for (int step = 1; step <= MAX_STEPS && !stop; step++) {
            String snap = d.inspect();
            String cp = checkpoint(snap);
            if (!"NONE".equals(cp)) {
                String msg = "Paused at a " + cp.replace('_', ' ').toLowerCase(Locale.ROOT) + " step on " + d.currentUrl() + ". Sign in or complete it right here in the browser, then tap Tap Through again and I'll keep going.";
                d.log(msg); log.append(msg);
                return log.toString().trim();
            }
            Action act;
            boolean ai = planner != null && planner.configured();
            if (ai) {
                try {
                    String u = "GOAL: " + goal + "\nSTEPS ALREADY DONE: " + done + "\n\nPAGE:\n" + (snap.length() > 6000 ? snap.substring(0, 6000) : snap);
                    act = parse(planner.complete(SYS, u));
                    if (act.kind.isEmpty()) act = heuristic(goal, snap, done);
                } catch (Exception e) { act = heuristic(goal, snap, done); }
            } else act = heuristic(goal, snap, done);

            if ("done".equals(act.kind)) {
                String msg = "Finished on " + d.currentUrl() + (act.note.isEmpty() ? "." : ". " + act.note);
                d.log(msg); log.append(msg);
                return log.toString().trim();
            }
            if ("pause".equals(act.kind)) {
                String msg = "Paused before: " + (act.note.isEmpty() ? act.target : act.note) + ". This needs you (sign-in, payment, sending or deleting).";
                d.log(msg); log.append(msg);
                return log.toString().trim();
            }
            String sig = act.kind + "|" + act.target + "|" + act.text;
            same = sig.equals(last) ? same + 1 : 0;
            last = sig;
            if (same >= 2) { String msg = "Stopped: the page did not change after repeating the same step."; d.log(msg); log.append(msg); return log.toString().trim(); }

            String label = labelOf(snap, act.target);
            if (("click".equals(act.kind) && RISKY.matcher(label.isEmpty() ? act.target : label).find())) {
                String msg = "Paused before tapping \"" + (label.isEmpty() ? act.target : label) + "\" because it may buy, pay, send, post or delete. Say yes if you want me to tap it.";
                d.log(msg); log.append(msg);
                return log.toString().trim();
            }
            String res;
            switch (act.kind) {
                case "type":
                    if (LOGIN.matcher(label).find() && label.toLowerCase(Locale.ROOT).contains("password")) {
                        String msg = "Paused at a password field. Type your password yourself, then tap Tap Through again.";
                        d.log(msg); log.append(msg); return log.toString().trim();
                    }
                    d.highlight(act.target);
                    res = d.type(act.target, act.text, act.submit);
                    d.log("Typed \"" + act.text + "\" into " + (label.isEmpty() ? "#" + act.target : label));
                    log.append("Typed into ").append(label.isEmpty() ? "#" + act.target : label).append('\n');
                    done.add("typed");
                    break;
                case "click":
                    d.highlight(act.target);
                    res = d.click(act.target);
                    d.log("Tapped " + (label.isEmpty() ? act.target : "\"" + label + "\""));
                    log.append("Tapped ").append(label.isEmpty() ? act.target : label).append('\n');
                    if (!act.note.isEmpty()) done.add("click:" + act.note);
                    done.add("click:" + (label.isEmpty() ? act.target : label).toLowerCase(Locale.ROOT));
                    break;
                case "scroll":
                    res = d.scroll(act.text.isEmpty() ? (act.target.isEmpty() ? "down" : act.target) : act.text);
                    d.log("Scrolled");
                    break;
                case "open":
                    res = d.open(act.target);
                    d.log("Opened " + act.target);
                    log.append("Opened ").append(act.target).append('\n');
                    break;
                default:
                    res = "";
                    String msg = "Stopped: could not decide the next step.";
                    d.log(msg); log.append(msg);
                    return log.toString().trim();
            }
            if (res != null && (res.startsWith("Click failed") || res.startsWith("Type stopped"))) {
                done.add("failed:" + act.target);
                if (!ai) { log.append(res.split("\n")[0]).append('\n'); break; }
            }
        }
        if (stop) log.append("Stopped.");
        return log.toString().trim();
    }

    static String labelOf(String snap, String target) {
        if (target == null) return "";
        String t = target.replace("#", "").trim();
        for (String[] e : elements(snap)) {
            if (e[0].equals(t)) return e[1];
            if (!e[1].isEmpty() && e[1].equalsIgnoreCase(target.trim())) return e[1];
        }
        return "";
    }

    /** Finds likely API keys / tokens / PEM blocks in text. Returns canonical store-key -> value. Never logs values. */
    static java.util.Map<String, String> findKeys(String service, String text) {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        if (text == null) return out;
        String s = service == null ? "" : service.toLowerCase(Locale.ROOT);
        Matcher pem = Pattern.compile("-----BEGIN ([A-Z ]*PRIVATE KEY)-----[\\s\\S]+?-----END \\1-----").matcher(text);
        if (pem.find()) out.put(s.contains("kalshi") || s.isEmpty() ? "kalshi_private_key_pem" : "private_key_pem", pem.group().replace("\r", ""));
        if (s.contains("kalshi")) {
            Matcher id = Pattern.compile("\\b([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\\b").matcher(text);
            if (id.find()) out.put("kalshi_key_id", id.group(1));
            return out;
        }
        // Check unambiguous provider prefixes FIRST so keys never land in the wrong slot.
        Matcher xai = Pattern.compile("\\b((?:xai-|grok_)[A-Za-z0-9_-]{16,})\\b").matcher(text);
        if (xai.find()) { out.put("api_xai_key", xai.group(1)); return out; }
        Matcher ant = Pattern.compile("\\b(sk-ant-[A-Za-z0-9_-]{20,})\\b").matcher(text);
        if (ant.find()) { out.put("api_anthropic_key", ant.group(1)); return out; }
        Matcher orKey = Pattern.compile("\\b(sk-or-[A-Za-z0-9_-]{20,})\\b").matcher(text);
        if (orKey.find()) { out.put("api_openrouter_key", orKey.group(1)); return out; }
        Matcher groq = Pattern.compile("\\b(gsk_[A-Za-z0-9_-]{20,})\\b").matcher(text);
        if (groq.find()) { out.put("api_groq_key", groq.group(1)); return out; }
        Matcher r8 = Pattern.compile("\\b(r8_[A-Za-z0-9]{20,})\\b").matcher(text);
        if (r8.find()) { out.put("replicate_token", r8.group(1)); return out; }
        Matcher gem = Pattern.compile("\\b(AIza[A-Za-z0-9_-]{25,})\\b").matcher(text);
        if (gem.find()) { out.put(Secrets.GEMINI_KEY, gem.group(1)); return out; }
        Matcher gh = Pattern.compile("\\b((?:ghp|github_pat|gho)_[A-Za-z0-9_]{20,})\\b").matcher(text);
        if (gh.find()) { out.put(RealBusinessConnectors.K_GITHUB_TOKEN, gh.group(1)); return out; }
        Matcher hf = Pattern.compile("\\b(hf_[A-Za-z0-9]{20,})\\b").matcher(text);
        if (hf.find()) { out.put("api_hf_key", hf.group(1)); return out; }
        Matcher pplx = Pattern.compile("\\b(pplx-[A-Za-z0-9_-]{20,})\\b").matcher(text);
        if (pplx.find()) { out.put("api_perplexity_key", pplx.group(1)); return out; }
        Matcher stripe = Pattern.compile("\\b((?:sk|rk)_(?:live|test)_[A-Za-z0-9]{16,})\\b").matcher(text);
        if (stripe.find()) { out.put(RealBusinessConnectors.K_STRIPE_KEY, stripe.group(1)); return out; }
        Matcher eleven = Pattern.compile("\\b(sk_[A-Za-z0-9]{20,})\\b").matcher(text);
        if (eleven.find()) { out.put("api_elevenlabs_key", eleven.group(1)); return out; }
        Matcher sk = Pattern.compile("\\b(sk-[A-Za-z0-9_-]{20,})\\b").matcher(text);
        if (sk.find()) { out.put(Secrets.OPENAI_KEY, sk.group(1)); return out; }
        if (s.contains("odds") || s.contains("rundown") || s.contains("betmgm") || s.contains("bet mgm")) {
            Matcher k = Pattern.compile("\\b([a-f0-9]{32}|[A-Za-z0-9]{30,64})\\b").matcher(text);
            if (k.find()) out.put("odds_api_key", k.group(1));
            return out;
        }
        String[] p = ScreenIntents.portal(s);
        Matcher any = Pattern.compile("\\b([A-Za-z0-9_-]{24,80})\\b").matcher(text);
        while (any.find()) {
            String v = any.group(1);
            if (v.matches(".*[0-9].*") && v.matches(".*[A-Za-z].*")) {
                String store = p != null ? KeyGuard.canonicalStoreKey(p[2]) : "captured_api_key";
                out.put(store, v);
                break;
            }
        }
        return out;
    }

    static String mask(String v) { return v == null || v.length() < 4 ? "****" : "..." + v.substring(v.length() - 4); }
}
