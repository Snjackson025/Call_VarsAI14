package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v4.9.29 Pack 3: Grant Finder & Application Writer. Live Grants.gov public search (no key needed) and a structured
 * grant application package saved as real .docx + .txt. Government portals need the human to sign in and submit.
 */
final class GrantLab {
    private GrantLab() {}

    static final String SEARCH_URL = "https://api.grants.gov/v1/api/search2";
    static final String PORTAL = "https://www.grants.gov/";

    static final class Grant {
        String id = "", number = "", title = "", agency = "", openDate = "", closeDate = "", status = "";
        String link() { return "https://www.grants.gov/search-results-detail/" + id; }
    }

    static String searchBody(String keyword, int rows) throws Exception {
        return new JSONObject().put("keyword", keyword == null ? "" : keyword.trim())
                .put("oppStatuses", "forecasted|posted").put("rows", Math.max(1, Math.min(50, rows))).toString();
    }

    static List<Grant> parseSearch(String json) throws Exception {
        List<Grant> out = new ArrayList<>();
        JSONObject root = new JSONObject(json);
        if (root.optInt("errorcode", 0) != 0) throw new Exception("Grants.gov error: " + root.optString("msg", "unknown"));
        JSONObject data = root.optJSONObject("data");
        JSONArray hits = data == null ? null : data.optJSONArray("oppHits");
        if (hits == null) return out;
        for (int i = 0; i < hits.length(); i++) {
            JSONObject o = hits.getJSONObject(i);
            Grant g = new Grant();
            g.id = o.optString("id");
            g.number = o.optString("number");
            g.title = o.optString("title");
            g.agency = o.optString("agency", o.optString("agencyCode"));
            g.openDate = o.optString("openDate");
            g.closeDate = o.optString("closeDate");
            g.status = o.optString("oppStatus");
            out.add(g);
        }
        return out;
    }

    static int hitCount(String json) {
        try { JSONObject d = new JSONObject(json).optJSONObject("data"); return d == null ? 0 : d.optInt("hitCount", 0); } catch (Exception e) { return 0; }
    }

    static String describe(List<Grant> list, int total) {
        if (list.isEmpty()) return "No open or forecasted grants matched. Try a broader keyword.";
        StringBuilder b = new StringBuilder(list.size() + " shown of " + total + " matching grants on Grants.gov:\n");
        int n = 1;
        for (Grant g : list) {
            b.append("\n").append(n++).append(". ").append(g.title).append("\n   Agency: ").append(g.agency)
             .append("\n   Opportunity #: ").append(g.number).append("   Status: ").append(g.status)
             .append("\n   Opens: ").append(g.openDate.isEmpty() ? "-" : g.openDate).append("   Closes: ").append(g.closeDate.isEmpty() ? "-" : g.closeDate)
             .append("\n   ").append(g.link()).append("\n");
        }
        return b.toString().trim();
    }

    static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384]; int n;
        while (in != null && (n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }

    static String search(String keyword) throws Exception {
        HttpURLConnection c = Net.open(SEARCH_URL);
        c.setConnectTimeout(20000); c.setReadTimeout(30000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        try (OutputStream o = c.getOutputStream()) { o.write(searchBody(keyword, 10).getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        String body = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
        c.disconnect();
        if (code != 200) throw new Exception("Grants.gov returned HTTP " + code + (body.isEmpty() ? "" : ": " + body.substring(0, Math.min(200, body.length()))));
        return body;
    }

    // ---------------- application package ----------------

    static String draftSystem() {
        return "You are an expert grant writer. Write a complete, well-structured grant application narrative in plain text. "
                + "Use these section headings, each on its own line in capitals: EXECUTIVE SUMMARY, STATEMENT OF NEED, PROJECT PLAN, "
                + "BUDGET BREAKDOWN, EVALUATION PLAN, ORGANIZATIONAL CAPACITY, SUSTAINABILITY. Use only the facts given; do not invent "
                + "statistics, partners, or results. Where a fact is missing, put a clear placeholder like [add local data]. "
                + "Budget lines must add up to the requested amount when one is given.";
    }

    static String draftPrompt(String org, String grantTitle, String agency, String summary, String budget) {
        return "Organization: " + org + "\nGrant opportunity: " + (grantTitle == null || grantTitle.isEmpty() ? "(general grant)" : grantTitle)
                + (agency == null || agency.isEmpty() ? "" : " (" + agency + ")")
                + "\nProject summary: " + summary + "\nRequested budget: " + (budget == null || budget.isEmpty() ? "(not given)" : budget);
    }

    static String offlineTemplate(String org, String grantTitle, String agency, String summary, String budget) {
        String o = org == null || org.trim().isEmpty() ? "[Organization name]" : org.trim();
        String g = grantTitle == null || grantTitle.trim().isEmpty() ? "[Grant opportunity]" : grantTitle.trim();
        String s = summary == null || summary.trim().isEmpty() ? "[Describe the project in 2-4 sentences]" : summary.trim();
        String bud = budget == null || budget.trim().isEmpty() ? "[Requested amount]" : budget.trim();
        return "GRANT APPLICATION\n\nApplicant: " + o + "\nOpportunity: " + g + (agency == null || agency.isEmpty() ? "" : "\nAgency: " + agency) + "\nRequested budget: " + bud
                + "\n\nEXECUTIVE SUMMARY\n" + o + " requests " + bud + " to carry out the following project: " + s
                + "\n[Add one sentence on who benefits and the main measurable result.]\n"
                + "\nSTATEMENT OF NEED\n[Describe the community or problem, with local data and sources.]\nHow this project responds: " + s + "\n"
                + "\nPROJECT PLAN\nGoal: [main goal]\nObjective 1: [specific, measurable objective]\nObjective 2: [specific, measurable objective]\n"
                + "Activities and timeline:\n- Months 1-3: [planning, hiring, setup]\n- Months 4-9: [delivery]\n- Months 10-12: [evaluation and reporting]\n"
                + "\nBUDGET BREAKDOWN\nRequested amount: " + bud + "\n- Personnel: [amount]\n- Supplies and materials: [amount]\n- Services / contractors: [amount]\n- Other direct costs: [amount]\n- Indirect costs (if allowed): [amount]\nTotal: " + bud + "\n"
                + "\nEVALUATION PLAN\n[List the measures, how data will be collected, how often, and who reviews it.]\n"
                + "\nORGANIZATIONAL CAPACITY\n[Describe " + o + "'s experience, staff, and past results.]\n"
                + "\nSUSTAINABILITY\n[Explain how the work continues after the grant ends.]\n";
    }

    static File[] saveDraft(File ws, String org, String grantTitle, String text) throws Exception {
        File dir = new File(ws, "grants"); dir.mkdirs();
        String base = "grant-" + ProDocs.slug((org == null ? "" : org) + "-" + (grantTitle == null ? "" : grantTitle));
        File docx = ProDocs.unique(dir, base, ".docx");
        File txt = new File(dir, docx.getName().replace(".docx", ".txt"));
        ProDocs.writeBytes(docx, ProDocs.docxBytes(ProDocs.parseDocText("Grant Application", text)));
        Files.write(txt.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return new File[]{docx, txt};
    }

    static String clean(String s) { return s == null ? "" : s.trim(); }
    static String lower(String s) { return clean(s).toLowerCase(Locale.ROOT); }
}
