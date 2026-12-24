package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** v4.9.27 Pack 1: n8n Workflow Connector & Builder. Pure logic + plain HTTP (works in unit tests against a local server). */
final class N8nLab {
    private N8nLab() {}

    static final class Reply {
        int status; String body = ""; String error = "";
        boolean ok() { return status >= 200 && status < 300; }
    }

    static String normalizeUrl(String u) {
        String s = u == null ? "" : u.trim();
        if (s.isEmpty()) return "";
        if (!s.matches("(?i)^https?://.*")) s = "https://" + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    static String readAll(InputStream in, int max) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > max) break; }
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    static Reply request(String method, String url, String apiKey, String jsonBody) {
        Reply r = new Reply();
        HttpURLConnection c = null;
        try {
            c = Net.open(url);
            c.setRequestMethod(method);
            c.setConnectTimeout(15000); c.setReadTimeout(30000);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "CallVarsAI214");
            if (apiKey != null && !apiKey.isEmpty()) c.setRequestProperty("X-N8N-API-KEY", apiKey);
            if (jsonBody != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = c.getOutputStream()) { o.write(jsonBody.getBytes(StandardCharsets.UTF_8)); }
            }
            r.status = c.getResponseCode();
            InputStream in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
            r.body = readAll(in, 2_000_000);
        } catch (Exception e) {
            r.status = 0; r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally { if (c != null) c.disconnect(); }
        return r;
    }

    /** GET <n8n_url>/api/v1/workflows with X-N8N-API-KEY. */
    static Reply listWorkflows(String n8nUrl, String apiKey) {
        String base = normalizeUrl(n8nUrl);
        if (base.isEmpty()) { Reply r = new Reply(); r.error = "Add your n8n URL first."; return r; }
        return request("GET", base + "/api/v1/workflows", apiKey, null);
    }

    static final class Workflow { String id, name; boolean active; String updatedAt; int nodes; }

    static List<Workflow> parseWorkflows(String json) throws Exception {
        List<Workflow> out = new ArrayList<>();
        JSONObject o = new JSONObject(json);
        JSONArray a = o.optJSONArray("data");
        if (a == null) a = new JSONArray(json.startsWith("[") ? json : "[]");
        for (int i = 0; i < a.length(); i++) {
            JSONObject w = a.optJSONObject(i);
            if (w == null) continue;
            Workflow x = new Workflow();
            x.id = w.optString("id", ""); x.name = w.optString("name", "(unnamed)");
            x.active = w.optBoolean("active", false); x.updatedAt = w.optString("updatedAt", "");
            JSONArray n = w.optJSONArray("nodes"); x.nodes = n == null ? 0 : n.length();
            out.add(x);
        }
        return out;
    }

    static String describeWorkflows(Reply r) {
        if (r.status == 0) return "Could not reach n8n: " + r.error;
        if (r.status == 401 || r.status == 403) return "n8n said HTTP " + r.status + ": the n8n API key is missing or wrong.";
        if (!r.ok()) return "n8n said HTTP " + r.status + ": " + r.body.substring(0, Math.min(300, r.body.length()));
        try {
            List<Workflow> ws = parseWorkflows(r.body);
            StringBuilder b = new StringBuilder("Connected to n8n (HTTP " + r.status + "). " + ws.size() + " workflow(s):\n");
            for (Workflow w : ws) b.append("\n\u2022 ").append(w.name).append("  [").append(w.active ? "ACTIVE" : "inactive").append("]  id ").append(w.id)
                    .append(w.nodes > 0 ? "  " + w.nodes + " nodes" : "").append(w.updatedAt.isEmpty() ? "" : "  updated " + w.updatedAt.replace('T', ' ').replaceAll("\\.\\d+Z$", ""));
            return b.toString();
        } catch (Exception e) { return "n8n answered HTTP " + r.status + " but the reply was not the expected workflow list."; }
    }

    /** POST a real JSON payload to an n8n webhook URL. */
    static Reply triggerWebhook(String webhookUrl, String payload) {
        String u = webhookUrl == null ? "" : webhookUrl.trim();
        Reply r = new Reply();
        if (!u.matches("(?i)^https?://.*")) { r.error = "Enter the full webhook URL starting with http:// or https://."; return r; }
        String body = payload == null || payload.trim().isEmpty() ? "{}" : payload.trim();
        try { new JSONObject(body); } catch (Exception e1) {
            try { new JSONArray(body); } catch (Exception e2) { r.error = "The payload must be valid JSON, for example {\"name\":\"Saul\"}."; return r; }
        }
        return request("POST", u, null, body);
    }

    static String describeWebhook(Reply r) {
        if (r.status == 0) return "Webhook not sent: " + r.error;
        String b = r.body == null ? "" : r.body;
        return "Webhook HTTP " + r.status + (r.ok() ? " (accepted)" : "") + "\n\n" + (b.length() > 4000 ? b.substring(0, 4000) + "\n...(cut)" : b);
    }

    // ---------------- importable workflow JSON ----------------

    static JSONObject node(String name, String type, int typeVersion, int x, JSONObject params) throws Exception {
        JSONObject n = new JSONObject();
        n.put("parameters", params);
        n.put("id", UUID.randomUUID().toString());
        n.put("name", name);
        n.put("type", type);
        n.put("typeVersion", typeVersion);
        n.put("position", new JSONArray().put(x).put(300));
        if (type.equals("n8n-nodes-base.webhook")) n.put("webhookId", UUID.randomUUID().toString());
        return n;
    }

    static void connect(JSONObject connections, String from, String to) throws Exception {
        JSONObject c = new JSONObject();
        c.put("node", to); c.put("type", "main"); c.put("index", 0);
        connections.put(from, new JSONObject().put("main", new JSONArray().put(new JSONArray().put(c))));
    }

    /**
     * Builds a real n8n workflow: Webhook or Schedule trigger -> HTTP Request or AI node -> Respond to Webhook (webhook only).
     * trigger: "webhook" | "schedule"; action: "http" | "ai".
     */
    static String buildWorkflow(String name, String trigger, String action, String targetUrl, String aiPrompt) throws Exception {
        String nm = name == null || name.trim().isEmpty() ? "CallVars Workflow" : name.trim();
        boolean schedule = "schedule".equalsIgnoreCase(trigger);
        boolean ai = "ai".equalsIgnoreCase(action);
        JSONArray nodes = new JSONArray();
        JSONObject conns = new JSONObject();
        String triggerName;
        if (schedule) {
            triggerName = "Schedule Trigger";
            JSONObject p = new JSONObject().put("rule", new JSONObject().put("interval", new JSONArray().put(new JSONObject().put("field", "hours").put("hoursInterval", 1))));
            nodes.put(node(triggerName, "n8n-nodes-base.scheduleTrigger", 1, 0, p));
        } else {
            triggerName = "Webhook";
            JSONObject p = new JSONObject().put("httpMethod", "POST").put("path", SkillsEngine.slug(nm)).put("responseMode", "responseNode").put("options", new JSONObject());
            nodes.put(node(triggerName, "n8n-nodes-base.webhook", 2, 0, p));
        }
        String actionName;
        if (ai) {
            actionName = "AI Request";
            String prompt = aiPrompt == null || aiPrompt.trim().isEmpty() ? "Summarize the incoming data." : aiPrompt.trim();
            JSONObject p = new JSONObject();
            p.put("method", "POST");
            p.put("url", "https://api.openai.com/v1/chat/completions");
            p.put("authentication", "genericCredentialType");
            p.put("genericAuthType", "httpHeaderAuth");
            p.put("sendHeaders", true);
            p.put("headerParameters", new JSONObject().put("parameters", new JSONArray().put(new JSONObject().put("name", "Content-Type").put("value", "application/json"))));
            p.put("sendBody", true);
            p.put("specifyBody", "json");
            String content = schedule ? JSONObject.quote(prompt) : JSONObject.quote(prompt + "\n\nInput: ") + " + JSON.stringify($json.body || $json)";
            p.put("jsonBody", "={{ JSON.stringify({ model: \"gpt-4o-mini\", messages: [{ role: \"user\", content: " + content + " }] }) }}");
            p.put("options", new JSONObject());
            JSONObject n = node(actionName, "n8n-nodes-base.httpRequest", 4, 260, p);
            n.put("notes", "Add an n8n Header Auth credential named with your OpenAI key (Authorization: Bearer <your key>). No key is stored in this file.");
            nodes.put(n);
        } else {
            actionName = "HTTP Request";
            String url = targetUrl == null || targetUrl.trim().isEmpty() ? "https://httpbin.org/anything" : targetUrl.trim();
            JSONObject p = new JSONObject().put("method", schedule ? "GET" : "POST").put("url", url).put("options", new JSONObject());
            if (!schedule) { p.put("sendBody", true); p.put("specifyBody", "json"); p.put("jsonBody", "={{ JSON.stringify($json.body || $json) }}"); }
            nodes.put(node(actionName, "n8n-nodes-base.httpRequest", 4, 260, p));
        }
        connect(conns, triggerName, actionName);
        if (!schedule) {
            JSONObject p = new JSONObject().put("respondWith", "firstIncomingItem").put("options", new JSONObject());
            nodes.put(node("Respond to Webhook", "n8n-nodes-base.respondToWebhook", 1, 520, p));
            connect(conns, actionName, "Respond to Webhook");
        }
        JSONObject wf = new JSONObject();
        wf.put("name", nm);
        wf.put("nodes", nodes);
        wf.put("connections", conns);
        wf.put("settings", new JSONObject().put("executionOrder", "v1"));
        wf.put("pinData", new JSONObject());
        return wf.toString(2);
    }

    /** Checks the generated workflow has nodes, a trigger, and connections that point at real nodes. */
    static boolean validate(String json) {
        try {
            JSONObject wf = new JSONObject(json);
            JSONArray nodes = wf.getJSONArray("nodes");
            if (nodes.length() < 2 || wf.getString("name").isEmpty()) return false;
            List<String> names = new ArrayList<>();
            boolean trigger = false;
            for (int i = 0; i < nodes.length(); i++) {
                JSONObject n = nodes.getJSONObject(i);
                for (String k : new String[]{"parameters", "id", "name", "type", "typeVersion", "position"}) if (!n.has(k)) return false;
                names.add(n.getString("name"));
                if (n.getString("type").endsWith("webhook") || n.getString("type").endsWith("scheduleTrigger")) trigger = true;
            }
            if (!trigger) return false;
            JSONObject c = wf.getJSONObject("connections");
            java.util.Iterator<String> it = c.keys();
            int links = 0;
            while (it.hasNext()) {
                String from = it.next();
                if (!names.contains(from)) return false;
                JSONArray main = c.getJSONObject(from).getJSONArray("main").getJSONArray(0);
                for (int j = 0; j < main.length(); j++) { if (!names.contains(main.getJSONObject(j).getString("node"))) return false; links++; }
            }
            return links >= 1;
        } catch (Exception e) { return false; }
    }

    static File saveWorkflow(File workspace, String name, String json) throws Exception {
        File d = new File(workspace, "n8n");
        File f = new File(d, SkillsEngine.slug(name) + ".n8n.json");
        SkillsEngine.writeAtomic(f, json);
        return f;
    }
}
