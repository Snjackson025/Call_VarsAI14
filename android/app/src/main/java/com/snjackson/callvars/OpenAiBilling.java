package com.snjackson.callvars;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * v4.9.37: real OpenAI billing test. GET /v1/models succeeds even when the account has $0,
 * so the key test also sends a tiny billable chat request and reads the organization /
 * project headers OpenAI returns. Pure classification is unit tested; the key itself is
 * never logged or put in any message (only its last 4 characters).
 */
final class OpenAiBilling {
    private OpenAiBilling() {}

    static final String MODELS_URL = "https://api.openai.com/v1/models";
    static final String CHAT_URL = "https://api.openai.com/v1/chat/completions";
    static final String TEST_MODEL = "gpt-4o-mini";
    static final String TEST_BODY = "{\"model\":\"" + TEST_MODEL + "\",\"messages\":[{\"role\":\"user\",\"content\":\"Hi\"}],\"max_tokens\":1}";

    static final String WORKING = "WORKING";
    static final String NO_CREDIT = "NO_CREDIT";
    static final String RATE_LIMITED = "RATE_LIMITED";
    static final String KEY_REJECTED = "KEY_REJECTED";
    static final String OTHER = "OTHER";

    static final String NO_CREDIT_TEXT = "NO CREDIT ON THIS ACCOUNT";
    static final String RATE_LIMITED_TEXT = "RATE LIMITED, try again in a minute";
    static final String KEY_REJECTED_TEXT = "KEY REJECTED";
    static final String NO_CREDIT_EXPLAIN = "This key belongs to an OpenAI account with $0. Add credit to THAT account, or paste a key from the account you funded.";
    static final String HINT = "Each device keeps its own key. Test on every device; the one that says NO CREDIT needs a key from the account you funded.";

    static final class Result {
        String state = OTHER;
        int code;
        String headline = "";
        String explain = "";
        String org = "";
        String project = "";
        String last4 = "";
        boolean ok() { return WORKING.equals(state); }

        /** Full plain-English report shown on the key screens. */
        String report() {
            StringBuilder b = new StringBuilder(headline);
            if (!explain.isEmpty()) b.append("\n").append(explain);
            if (!last4.isEmpty()) b.append("\nKey ending \u2026").append(last4);
            if (!org.isEmpty()) b.append("\nBills to organization: ").append(org);
            if (!project.isEmpty()) b.append("\nProject: ").append(project);
            b.append("\n\n").append(HINT);
            return b.toString();
        }

        /** Short one-line form stored as the inventory "last result". */
        String shortLine() {
            StringBuilder b = new StringBuilder(headline);
            if (!last4.isEmpty()) b.append(" \u00B7 Key ending \u2026").append(last4);
            if (!org.isEmpty()) b.append(" \u00B7 Bills to organization: ").append(org);
            if (!project.isEmpty()) b.append(" \u00B7 Project: ").append(project);
            return b.toString();
        }
    }

    static String last4(String key) {
        String k = key == null ? "" : key.trim();
        return k.length() >= 4 ? k.substring(k.length() - 4) : "";
    }

    static String cleanHeader(String v) {
        if (v == null) return "";
        String s = v.trim().replaceAll("[\\r\\n\\t]", " ");
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    static boolean isNoCredit(int code, String body) {
        String b = body == null ? "" : body.toLowerCase(Locale.ROOT);
        if (b.contains("insufficient_quota") || b.contains("no credits remaining") || b.contains("exceeded your current quota")
                || b.contains("billing_hard_limit_reached") || b.contains("billing_not_active")) return code == 429 || code == 402 || code == 400;
        return false;
    }

    static String errorField(String body, String field) {
        if (body == null) return "";
        try {
            org.json.JSONObject j = new org.json.JSONObject(body);
            org.json.JSONObject e = j.optJSONObject("error");
            if (e == null) return "";
            Object v = e.opt(field);
            return v == null || v == org.json.JSONObject.NULL ? "" : String.valueOf(v);
        } catch (Exception ex) { return ""; }
    }

    /** Classifies the billable chat response (falls back to the models response when chat was not sent). */
    static Result classify(int code, String body, String org, String project, String key) {
        Result r = new Result();
        r.code = code;
        r.org = cleanHeader(org);
        r.project = cleanHeader(project);
        r.last4 = last4(key);
        String msg = errorField(body, "message");
        if (code >= 200 && code < 300) {
            r.state = WORKING;
            r.headline = "WORKING";
            r.explain = "This key bills correctly. OpenAI answered a real (tiny) paid request.";
        } else if (isNoCredit(code, body)) {
            r.state = NO_CREDIT;
            r.headline = NO_CREDIT_TEXT;
            r.explain = NO_CREDIT_EXPLAIN;
        } else if (code == 429) {
            r.state = RATE_LIMITED;
            r.headline = RATE_LIMITED_TEXT;
            r.explain = "OpenAI accepted the key but asked to slow down. This is not a credit problem.";
        } else if (code == 401) {
            r.state = KEY_REJECTED;
            r.headline = KEY_REJECTED_TEXT;
            r.explain = "OpenAI says this key is wrong, revoked or expired (HTTP 401). Make a new key and paste it.";
        } else if (code == 0) {
            r.state = OTHER;
            r.headline = "COULD NOT REACH OPENAI";
            r.explain = msg.isEmpty() ? "Check the internet connection and test again." : msg;
        } else {
            r.state = OTHER;
            String reason = msg.isEmpty() ? "" : ": " + msg.replace('\n', ' ');
            if (reason.length() > 200) reason = reason.substring(0, 200) + "\u2026";
            r.headline = "NOT WORKING (HTTP " + code + ")";
            if (code == 403) r.explain = "OpenAI refused this request (HTTP 403)" + reason + ".";
            else if (code == 404) r.explain = "OpenAI could not find the test model or address (HTTP 404)" + reason + ".";
            else if (code >= 500) r.explain = "OpenAI had a server problem (HTTP " + code + ")" + reason + ". Try again in a minute.";
            else r.explain = "OpenAI answered HTTP " + code + reason + ".";
        }
        return r;
    }

    static final class Resp {
        int code;
        String body = "";
        String org = "";
        String project = "";
        String error = "";
    }

    static Resp call(String url, String key, String postBody) {
        Resp out = new Resp();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(12000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Authorization", "Bearer " + (key == null ? "" : key.trim()));
            if (postBody != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                byte[] b = postBody.getBytes("UTF-8");
                try (OutputStream o = c.getOutputStream()) { o.write(b); }
            } else {
                c.setRequestMethod("GET");
            }
            out.code = c.getResponseCode();
            out.org = cleanHeader(c.getHeaderField("openai-organization"));
            out.project = cleanHeader(c.getHeaderField("openai-project"));
            InputStream in = out.code >= 400 ? c.getErrorStream() : c.getInputStream();
            out.body = read(in);
        } catch (Exception e) {
            out.code = 0;
            out.error = "Could not reach OpenAI: " + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " " + e.getMessage());
        } finally {
            if (c != null) c.disconnect();
        }
        return out;
    }

    private static String read(InputStream in) {
        if (in == null) return "";
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[4096]; int n;
            while ((n = i.read(b)) > 0 && o.size() < 40000) o.write(b, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    /** Real live billing test: free models check (headers + 401), then a tiny paid chat request. */
    static Result live(String key) {
        String k = key == null ? "" : key.trim();
        Resp models = call(MODELS_URL, k, null);
        if (models.code == 401) return classify(401, models.body, models.org, models.project, k);
        Resp chat = call(CHAT_URL, k, TEST_BODY);
        String org = !chat.org.isEmpty() ? chat.org : models.org;
        String project = !chat.project.isEmpty() ? chat.project : models.project;
        if (chat.code == 0) {
            Result r = classify(0, "", org, project, k);
            r.explain = chat.error.isEmpty() ? r.explain : chat.error;
            return r;
        }
        // A restricted project key may not be allowed to list models but can still chat; the paid request decides.
        return classify(chat.code, chat.body, org, project, k);
    }
}
