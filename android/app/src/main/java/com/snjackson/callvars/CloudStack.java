package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.InetAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v4.9.25: pure logic for the Compute & Infrastructure Control Plane and the Autonomous General Orchestrator.
 * No simulated values: every status shown in the Control Plane is parsed from a real HTTP response.
 */
final class CloudStack {
    static final String NOT_CONNECTED = "Not Connected \u2014 deploy infra/ stack on your host and paste your Load Balancer / CDN URL";
    static final String INFRA_README = "https://github.com/Snjackson025/Call_VarsAI14/blob/master/infra/README.md";

    private CloudStack() { }

    /** Normalizes the backend URL; returns null when it is not a usable http(s) URL or points at nothing reachable by design. */
    static String normalizeBase(String in) {
        if (in == null) return null;
        String s = in.trim();
        if (s.isEmpty()) return null;
        if (!s.matches("(?i)^https?://.*")) s = "https://" + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        try {
            URI u = new URI(s);
            if (u.getHost() == null || u.getHost().isEmpty()) return null;
            if (u.getUserInfo() != null) return null;
            return s;
        } catch (Exception e) { return null; }
    }

    static boolean isHttps(String base) { return base != null && base.toLowerCase(Locale.ROOT).startsWith("https://"); }

    /** True for loopback, private, link-local and other non-public addresses (SSRF guard for proxy targets). */
    static boolean isPrivateAddress(InetAddress a) {
        if (a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return true;
        byte[] b = a.getAddress();
        if (b.length == 4) {
            int x = b[0] & 0xff, y = b[1] & 0xff;
            if (x == 100 && y >= 64 && y <= 127) return true; // carrier-grade NAT
            if (x == 0 || x >= 224) return true;
        } else if (b.length == 16) {
            int x = b[0] & 0xff;
            if ((x & 0xfe) == 0xfc) return true; // fc00::/7
        }
        return false;
    }

    /** Validates a URL the backend CORS proxy could be asked to call. Returns null when OK, otherwise the reason. */
    static String proxyTargetProblem(String url, List<InetAddress> resolved) {
        try {
            URI u = new URI(url == null ? "" : url.trim());
            if (u.getScheme() == null || !u.getScheme().equalsIgnoreCase("https")) return "only https:// targets are allowed";
            String h = u.getHost();
            if (h == null) return "invalid url";
            h = h.toLowerCase(Locale.ROOT);
            if (h.equals("localhost") || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal")) return "blocked: local host";
            if (resolved != null) for (InetAddress a : resolved) if (isPrivateAddress(a)) return "blocked: private or loopback IP";
            return null;
        } catch (Exception e) { return "invalid url"; }
    }

    static String header(UaiEosEngines.Resp r, String name) {
        if (r == null || r.headers == null) return "";
        String v = r.headers.get(name.toLowerCase(Locale.ROOT));
        return v == null ? "" : v;
    }

    static String fmtBytes(long b) {
        if (b >= 1073741824L) return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
        return String.format(Locale.US, "%.0f MB", b / 1048576.0);
    }

    static String uptime(long s) {
        long d = s / 86400, h = (s % 86400) / 3600, m = (s % 3600) / 60;
        return (d > 0 ? d + "d " : "") + h + "h " + m + "m " + (s % 60) + "s";
    }

    /** Card 1: Load Balancer & CDN, from the real response headers. */
    static String lbCard(String base, UaiEosEngines.Resp health) {
        StringBuilder sb = new StringBuilder();
        sb.append("URL: ").append(base).append("\nHTTP ").append(health.code).append(" in ").append(health.ms).append(" ms");
        String lb = header(health, "x-load-balancer"), up = header(health, "x-upstream-server"), served = header(health, "x-served-by");
        sb.append("\nLoad balancer: ").append(lb.isEmpty() ? "no X-Load-Balancer header (not behind the infra/ NGINX load balancer, or headers stripped)" : lb);
        sb.append("\nUpstream server: ").append(up.isEmpty() ? (served.isEmpty() ? "not reported" : served + " (direct, no load balancer header)") : up);
        String ray = header(health, "cf-ray"), cache = header(health, "cf-cache-status"), server = header(health, "server");
        if (!ray.isEmpty() || !cache.isEmpty() || server.equalsIgnoreCase("cloudflare"))
            sb.append("\nCDN: Cloudflare").append(ray.isEmpty() ? "" : " \u00B7 CF-Ray " + ray).append(cache.isEmpty() ? "" : " \u00B7 CF-Cache-Status " + cache);
        else sb.append("\nCDN: no Cloudflare headers (not behind the CDN)");
        if (!isHttps(base)) sb.append("\nWarning: this URL is http, not https. Put Cloudflare (SSL Full strict) in front for HTTPS.");
        return sb.toString();
    }

    /** Card 2: one server's real CPU / RAM from /health JSON. */
    static String serverCard(JSONObject h) {
        if (h == null) return "No data";
        JSONObject cpu = h.optJSONObject("cpu"), mem = h.optJSONObject("memory");
        StringBuilder sb = new StringBuilder();
        sb.append(h.optString("serverId", "?")).append(" \u00B7 host ").append(h.optString("hostname", "?")).append(" \u00B7 v").append(h.optString("version", "?"));
        if (cpu != null) {
            JSONArray la = cpu.optJSONArray("loadavg");
            sb.append("\nCPU: ").append(cpu.optInt("cores")).append(" cores \u00B7 ").append(cpu.optString("model", ""));
            if (la != null) { sb.append("\nLoad average:"); for (int i = 0; i < la.length(); i++) sb.append(i == 0 ? " " : ", ").append(la.optDouble(i)); }
        }
        if (mem != null) sb.append("\nRAM free: ").append(fmtBytes(mem.optLong("freeBytes"))).append(" of ").append(fmtBytes(mem.optLong("totalBytes")));
        sb.append("\nUptime: ").append(uptime(h.optLong("uptimeSec")));
        return sb.toString();
    }

    /** Card 3: database topology from /health plus a real shard route answer. */
    static String dbCard(JSONObject health, JSONObject writeRoute, JSONObject readRoute) {
        StringBuilder sb = new StringBuilder();
        JSONObject t = health == null ? null : health.optJSONObject("dbTopology");
        if (t == null) sb.append("No dbTopology in /health.");
        else {
            sb.append("Primary: ").append(t.optString("primary", "?")).append("\nRead replica: ").append(t.optString("replica", "?"));
            JSONArray sh = t.optJSONArray("shards");
            if (sh != null) for (int i = 0; i < sh.length(); i++) {
                JSONObject s = sh.optJSONObject(i);
                if (s != null) sb.append("\n").append(s.optString("name")).append(" on ").append(s.optString("host"));
            }
        }
        if (writeRoute != null) sb.append("\nRoute test 'test' write -> ").append(writeRoute.optString("target")).append(" (").append(writeRoute.optString("shard")).append(")");
        if (readRoute != null) sb.append("\nRoute test 'test' read -> ").append(readRoute.optString("target")).append(" (").append(readRoute.optString("targetRole")).append(", fallback ").append(readRoute.optString("fallback")).append(")");
        return sb.toString();
    }

    // ---------------- Autonomous General Orchestrator ----------------

    static final class Step {
        String title, tool, instruction;
        String status = "pending"; // pending, running, done, failed, skipped
        String output = "", verify = "";
        int attempts = 0;
    }

    static String planSystem() {
        return "You are the planner of the CallVars Autonomous General Orchestrator, a multi-model planning and verification orchestrator that uses connected AI models and tools. It is not sentient AGI. "
                + "Break the user's goal into 2 to 6 ordered steps. For each step pick the best tool: reasoning (think, write, research with the chat model), code (write or transform code/JSON), "
                + "image (create a picture), voice (write a script to be spoken), hosting (website hosting or domain steps, described as instructions), backend (compute on the user's CallVars backend server: hashing, JSON/code transforms, domain checks"
                + ("; backend " ) + "AVAILABLE_FLAG). Reply ONLY with JSON: {\"steps\":[{\"title\":\"...\",\"tool\":\"reasoning|code|image|voice|hosting|backend\",\"instruction\":\"...\"}]}";
    }

    static List<Step> parsePlan(String raw, boolean backendConnected) throws Exception {
        String s = raw == null ? "" : raw.trim();
        int a = s.indexOf('{'), b = s.lastIndexOf('}');
        if (a < 0 || b <= a) throw new Exception("The planner did not return a plan.");
        JSONObject o = new JSONObject(s.substring(a, b + 1));
        JSONArray arr = o.optJSONArray("steps");
        if (arr == null || arr.length() == 0) throw new Exception("The plan has no steps.");
        List<Step> out = new ArrayList<>();
        for (int i = 0; i < arr.length() && i < 8; i++) {
            JSONObject x = arr.optJSONObject(i);
            if (x == null) continue;
            Step st = new Step();
            st.title = x.optString("title", "Step " + (i + 1)).trim();
            st.instruction = x.optString("instruction", "").trim();
            String tool = x.optString("tool", "reasoning").trim().toLowerCase(Locale.ROOT);
            if (!tool.matches("reasoning|code|image|voice|hosting|backend")) tool = "reasoning";
            if (tool.equals("backend") && !backendConnected) tool = "code"; // no backend connected: do it with the code model
            st.tool = tool;
            if (!st.instruction.isEmpty()) out.add(st);
        }
        if (out.isEmpty()) throw new Exception("The plan has no usable steps.");
        return out;
    }

    static String execSystem(Step s) {
        switch (s.tool) {
            case "code": return "You are the code engine of an orchestrator. Produce the code or structured data the step asks for. Be correct and complete.";
            case "voice": return "You are the script writer of an orchestrator. Write the spoken script the step asks for, natural and concise.";
            case "hosting": return "You are the hosting and domain helper of an orchestrator. Give exact, real steps and records. Never invent prices or availability.";
            default: return "You are the reasoning engine of an orchestrator. Complete the step carefully and concretely. Never invent facts; say when something is unknown.";
        }
    }

    static String verifySystem() {
        return "You verify one step of an orchestrated goal. Decide if the step output really accomplishes the step and moves toward the goal. Be strict but fair. "
                + "Reply ONLY with JSON: {\"ok\":true|false,\"reason\":\"short reason\",\"fix\":\"what to change if not ok\"}";
    }

    static String verifyUser(String goal, Step s, String output) {
        return "Goal: " + goal + "\n\nStep: " + s.title + "\nInstruction: " + s.instruction + "\n\nStep output:\n" + (output.length() > 6000 ? output.substring(0, 6000) : output);
    }

    /** Parses the verifier reply. Returns true when ok. Sets step.verify to the reason. */
    static boolean parseVerify(String raw, Step s) {
        String t = raw == null ? "" : raw.trim();
        try {
            int a = t.indexOf('{'), b = t.lastIndexOf('}');
            JSONObject o = new JSONObject(t.substring(a, b + 1));
            boolean ok = o.optBoolean("ok", false);
            s.verify = (ok ? "Verified: " : "Not verified: ") + o.optString("reason", "") + (!ok && !o.optString("fix", "").isEmpty() ? " Fix: " + o.optString("fix") : "");
            return ok;
        } catch (Exception e) {
            boolean ok = t.toLowerCase(Locale.ROOT).matches("(?s)^\\W*(yes|ok|pass|verified)\\b.*");
            s.verify = (ok ? "Verified" : "Not verified") + " (verifier replied: " + (t.length() > 160 ? t.substring(0, 160) : t) + ")";
            return ok;
        }
    }

    /** State machine: after a failed verification retry once, then mark failed and stop. Returns next state. */
    static String nextState(Step s, boolean verified) {
        if (verified) { s.status = "done"; return "next"; }
        if (s.attempts < 2) { s.status = "running"; return "retry"; }
        s.status = "failed"; return "stop";
    }

    static String summary(String goal, List<Step> steps) {
        int done = 0;
        StringBuilder sb = new StringBuilder("Goal: " + goal + "\n");
        for (int i = 0; i < steps.size(); i++) {
            Step s = steps.get(i);
            if (s.status.equals("done")) done++;
            sb.append(i + 1).append(". [").append(s.status).append("] ").append(s.title).append(" (").append(s.tool).append(")\n");
        }
        sb.insert(0, "Orchestrator finished " + done + " of " + steps.size() + " steps.\n");
        return sb.toString().trim();
    }

    static String whatsNext(List<Step> steps) {
        for (Step s : steps) if (!s.status.equals("done")) return "What's next: step \"" + s.title + "\" did not pass verification. Read its output, adjust the goal, and run the orchestrator again.";
        return "What's next: review the results below, then save or share what you want to keep. You can run another goal any time.";
    }
}
