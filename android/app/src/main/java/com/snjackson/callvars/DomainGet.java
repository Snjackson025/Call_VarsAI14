package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** v4.9.23: Get a Domain (Domain Switchboard). Real RDAP, DNS-over-HTTPS, Porkbun and Cloudflare API calls only. */
final class DomainGet {
    private DomainGet() {}

    static final String[] COMMON_TLDS = {"com", "org", "net", "io", "ai", "co"};
    static final String[] GITHUB_A = {"185.199.108.153", "185.199.109.153", "185.199.110.153", "185.199.111.153"};

    static final String AVAILABLE = "AVAILABLE", TAKEN = "TAKEN", VERIFY = "VERIFY ON REGISTRAR";

    /** Lower-case, strip scheme/path/www and characters not valid in a domain label. */
    static String normalize(String in) {
        String s = UaiEosEngines.cleanDomain(in == null ? "" : in);
        s = s.replaceAll("[^a-z0-9.\\-]", "");
        s = s.replaceAll("\\.{2,}", ".").replaceAll("^[.\\-]+|[.\\-]+$", "");
        return s;
    }

    /** The label without its TLD, used for free subdomain slugs. */
    static String baseLabel(String in) {
        String s = normalize(in);
        int dot = s.indexOf('.');
        String label = dot > 0 ? s.substring(0, dot) : s;
        return UaiEosHub.slug(label);
    }

    /** Domains to check: bare name -> all common TLDs; name.tld -> that exact domain first, then the other common TLDs. */
    static List<String> expand(String in) {
        List<String> out = new ArrayList<>();
        String s = normalize(in);
        if (s.isEmpty()) return out;
        if (s.contains(".")) {
            out.add(s);
            String label = s.substring(0, s.indexOf('.'));
            String tld = s.substring(s.lastIndexOf('.') + 1);
            for (String t : COMMON_TLDS) if (!t.equals(tld)) out.add(label + "." + t);
        } else {
            for (String t : COMMON_TLDS) out.add(s + "." + t);
        }
        return out;
    }

    static String rdapUrl(String domain) {
        String tld = domain.substring(domain.lastIndexOf('.') + 1);
        if (tld.equals("com")) return "https://rdap.verisign.com/com/v1/domain/" + domain;
        if (tld.equals("net")) return "https://rdap.verisign.com/net/v1/domain/" + domain;
        if (tld.equals("org")) return "https://rdap.publicinterestregistry.org/rdap/domain/" + domain;
        return "https://rdap.org/domain/" + domain;
    }

    static final class DnsNs { boolean ok; boolean hasNs; }

    /** DNS-over-HTTPS NS lookup that reports whether the lookup itself succeeded. */
    static DnsNs nsLookup(String domain) {
        DnsNs d = new DnsNs();
        try {
            UaiEosEngines.Resp r = UaiEosEngines.http("https://cloudflare-dns.com/dns-query?name=" + UaiEosEngines.enc(domain) + "&type=NS", "GET",
                    Collections.singletonMap("Accept", "application/dns-json"), null, 12000);
            if (r.code != 200) return d;
            JSONObject o = new JSONObject(r.body);
            int st = o.optInt("Status", -1);
            if (st != 0 && st != 3) return d; // SERVFAIL etc: not conclusive
            d.ok = true;
            JSONArray ans = o.optJSONArray("Answer");
            if (ans != null) for (int i = 0; i < ans.length(); i++) if (ans.getJSONObject(i).optInt("type") == 2) d.hasNs = true;
        } catch (Exception ignored) { }
        return d;
    }

    static final class Result {
        String domain; String status = VERIFY; String detail = "";
        int rdapCode = -1, dnsStatus = -1;
        String porkbun = "";
    }

    /** Decide from RDAP + DNS results. Pure, so it is unit-testable. */
    static String decide(int rdapCode, boolean dnsOk, boolean hasNs) {
        if (rdapCode == 200 || hasNs) return TAKEN;
        if (rdapCode == 404 && dnsOk && !hasNs) return AVAILABLE;
        return VERIFY;
    }

    static String rdapDetails(String body) {
        StringBuilder sb = new StringBuilder();
        try {
            JSONObject o = new JSONObject(body);
            JSONArray ents = o.optJSONArray("entities");
            if (ents != null) for (int i = 0; i < ents.length(); i++) {
                JSONObject e = ents.getJSONObject(i);
                JSONArray roles = e.optJSONArray("roles");
                if (roles != null && roles.toString().contains("registrar")) {
                    JSONArray v = e.optJSONArray("vcardArray");
                    if (v != null && v.length() > 1) {
                        JSONArray props = v.getJSONArray(1);
                        for (int j = 0; j < props.length(); j++) {
                            JSONArray p = props.getJSONArray(j);
                            if ("fn".equals(p.optString(0))) { sb.append("Registrar: ").append(p.optString(3)); break; }
                        }
                    }
                    break;
                }
            }
            JSONArray ev = o.optJSONArray("events");
            if (ev != null) for (int i = 0; i < ev.length(); i++) {
                JSONObject e = ev.getJSONObject(i);
                if ("expiration".equals(e.optString("eventAction"))) {
                    if (sb.length() > 0) sb.append(" \u00B7 ");
                    String d = e.optString("eventDate");
                    sb.append("Expires: ").append(d.length() >= 10 ? d.substring(0, 10) : d);
                }
            }
        } catch (Exception ignored) { }
        return sb.toString();
    }

    static Result check(String domain) {
        Result r = new Result();
        r.domain = domain;
        int code = -1; String body = "";
        try {
            UaiEosEngines.Resp rr = UaiEosEngines.http(rdapUrl(domain), "GET", Collections.singletonMap("Accept", "application/rdap+json"), null, 15000);
            code = rr.code; body = rr.body;
        } catch (Exception ignored) { }
        DnsNs ns = nsLookup(domain);
        r.rdapCode = code;
        r.status = decide(code, ns.ok, ns.hasNs);
        StringBuilder d = new StringBuilder("RDAP HTTP " + (code < 0 ? "no answer" : code) + " \u00B7 DNS NS: " + (!ns.ok ? "lookup failed" : ns.hasNs ? "found" : "none"));
        if (TAKEN.equals(r.status) && code == 200) { String det = rdapDetails(body); if (!det.isEmpty()) d.append("\n").append(det); }
        r.detail = d.toString();
        return r;
    }

    // ------------------------------------------------------------------ Porkbun

    static String porkbunKey(Context c) { try { return SecureStore.get(c).getString("porkbun_api_key", "").trim(); } catch (Exception e) { return ""; } }
    static String porkbunSecret(Context c) { try { return SecureStore.get(c).getString("porkbun_secret_key", "").trim(); } catch (Exception e) { return ""; } }
    static boolean porkbunReady(Context c) { return !porkbunKey(c).isEmpty() && !porkbunSecret(c).isEmpty(); }

    static JSONObject porkbunAuth(Context c) throws Exception {
        return new JSONObject().put("apikey", porkbunKey(c)).put("secretapikey", porkbunSecret(c));
    }

    /** Human line from a Porkbun checkDomain response. Pure. */
    static String parsePorkbunCheck(String body) {
        try {
            JSONObject o = new JSONObject(body);
            if (!"SUCCESS".equalsIgnoreCase(o.optString("status")))
                return "Porkbun: " + o.optString("message", "request failed");
            JSONObject resp = o.optJSONObject("response");
            if (resp == null) return "Porkbun: no price data";
            String avail = resp.optString("avail");
            StringBuilder sb = new StringBuilder("Porkbun: ").append("yes".equalsIgnoreCase(avail) ? "available" : "not available");
            String price = resp.optString("price");
            if (!price.isEmpty()) sb.append(" \u00B7 register $").append(price);
            JSONObject add = resp.optJSONObject("additional");
            if (add != null && add.optJSONObject("renewal") != null) sb.append(" \u00B7 renew $").append(add.optJSONObject("renewal").optString("price"));
            if ("yes".equalsIgnoreCase(resp.optString("premium"))) sb.append(" \u00B7 premium name");
            return sb.toString();
        } catch (Exception e) { return "Porkbun: could not read response"; }
    }

    static String porkbunCheck(Context c, String domain) {
        try {
            Map<String, String> h = new LinkedHashMap<>();
            h.put("Content-Type", "application/json");
            UaiEosEngines.Resp r = UaiEosEngines.http("https://api.porkbun.com/api/json/v3/domain/checkDomain/" + domain, "POST", h,
                    porkbunAuth(c).toString().getBytes("UTF-8"), 20000);
            if (r.code == 429) return "Porkbun: rate limited, try again in a moment";
            return parsePorkbunCheck(r.body) + (r.code != 200 && r.code != 429 ? " (HTTP " + r.code + ")" : "");
        } catch (Exception e) { return "Porkbun: " + e.getMessage(); }
    }

    static String porkbunPing(Context c) {
        try {
            UaiEosEngines.Resp r = UaiEosEngines.http("https://api.porkbun.com/api/json/v3/ping", "POST",
                    Collections.singletonMap("Content-Type", "application/json"), porkbunAuth(c).toString().getBytes("UTF-8"), 15000);
            JSONObject o = new JSONObject(r.body);
            return "SUCCESS".equalsIgnoreCase(o.optString("status")) ? "Porkbun connected." : "Porkbun: " + o.optString("message", "HTTP " + r.code);
        } catch (Exception e) { return "Porkbun check failed: " + e.getMessage(); }
    }

    // ------------------------------------------------------------------ auto-wire DNS to GitHub Pages

    /** Records to create: apex A records + www CNAME. Never MX. Each item: {type, name (relative), content}. */
    static JSONArray wireRecords(String githubUser) throws Exception {
        JSONArray a = new JSONArray();
        for (String ip : GITHUB_A) a.put(new JSONObject().put("type", "A").put("name", "").put("content", ip));
        a.put(new JSONObject().put("type", "CNAME").put("name", "www").put("content", githubUser.toLowerCase(Locale.ROOT) + ".github.io"));
        return a;
    }

    static JSONObject porkbunDnsPayload(String apiKey, String secret, JSONObject rec) throws Exception {
        JSONObject o = new JSONObject().put("type", rec.getString("type")).put("content", rec.getString("content")).put("ttl", "600");
        if (!rec.optString("name").isEmpty()) o.put("name", rec.optString("name"));
        o.put("apikey", apiKey).put("secretapikey", secret);
        return o;
    }

    static JSONObject cloudflareDnsPayload(String domain, JSONObject rec) throws Exception {
        String n = rec.optString("name");
        return new JSONObject().put("type", rec.getString("type")).put("name", n.isEmpty() ? domain : n + "." + domain)
                .put("content", rec.getString("content")).put("ttl", 1).put("proxied", false);
    }

    static String cloudflareToken(Context c) {
        for (String k : new String[]{"api_cloudflare_key", "api_cloudflare_token", "cloudflare_token", "cloudflare_api_token"}) {
            try { String v = SecureStore.get(c).getString(k, "").trim(); if (!v.isEmpty()) return v; } catch (Exception ignored) { }
        }
        return "";
    }

    /**
     * Points the domain at GitHub Pages. Only CREATES A (apex) and CNAME (www) records; never deletes or edits anything,
     * and never touches MX / email records. Existing apex A records are reported instead of adding conflicting ones.
     */
    static String autoWire(Context c, String domainRaw) {
        String domain = normalize(domainRaw);
        if (!domain.contains(".")) return "Enter a full domain like mybrand.com.";
        StringBuilder sb = new StringBuilder();
        List<String> mx = UaiEosEngines.dns(domain, "MX");
        sb.append(mx.isEmpty() ? "No MX records found.\n" : "Email protection: " + mx.size() + " MX record(s) exist and were NOT touched.\n");
        String user;
        try { user = UaiEosHub.ghLogin(c); } catch (Exception e) { return "Save your GitHub token first so the GitHub Pages address is known. (" + e.getMessage() + ")"; }
        try {
            JSONArray recs = wireRecords(user);
            List<String> existingA = UaiEosEngines.dns(domain, "A");
            if (porkbunReady(c)) {
                sb.append("Using Porkbun DNS API.\n");
                Map<String, String> h = Collections.singletonMap("Content-Type", "application/json");
                for (int i = 0; i < recs.length(); i++) {
                    JSONObject rec = recs.getJSONObject(i);
                    if (rec.getString("type").equals("A") && !existingA.isEmpty()) { if (i == 0) sb.append("Apex already has A records ").append(existingA).append("; not adding more.\n"); continue; }
                    UaiEosEngines.Resp r = UaiEosEngines.http("https://api.porkbun.com/api/json/v3/dns/create/" + domain, "POST", h,
                            porkbunDnsPayload(porkbunKey(c), porkbunSecret(c), rec).toString().getBytes("UTF-8"), 20000);
                    String st = ""; try { st = new JSONObject(r.body).optString("status") + " " + new JSONObject(r.body).optString("message"); } catch (Exception ignored) { }
                    sb.append(rec.getString("type")).append(" ").append(rec.optString("name").isEmpty() ? "@" : rec.optString("name")).append(" -> ").append(rec.getString("content"))
                            .append(": HTTP ").append(r.code).append(" ").append(st.trim()).append('\n');
                }
                return sb.toString();
            }
            String tok = cloudflareToken(c);
            if (!tok.isEmpty()) {
                sb.append("Using Cloudflare DNS API.\n");
                Map<String, String> h = new LinkedHashMap<>();
                h.put("Authorization", "Bearer " + tok); h.put("Content-Type", "application/json");
                UaiEosEngines.Resp z = UaiEosEngines.http("https://api.cloudflare.com/client/v4/zones?name=" + UaiEosEngines.enc(domain), "GET", h, null, 20000);
                JSONArray zones = new JSONObject(z.body).optJSONArray("result");
                if (zones == null || zones.length() == 0) return sb + "Cloudflare has no zone for " + domain + " (HTTP " + z.code + "). Add the domain to Cloudflare first.";
                String zone = zones.getJSONObject(0).getString("id");
                for (int i = 0; i < recs.length(); i++) {
                    JSONObject rec = recs.getJSONObject(i);
                    if (rec.getString("type").equals("A") && !existingA.isEmpty()) { if (i == 0) sb.append("Apex already has A records ").append(existingA).append("; not adding more.\n"); continue; }
                    UaiEosEngines.Resp r = UaiEosEngines.http("https://api.cloudflare.com/client/v4/zones/" + zone + "/dns_records", "POST", h,
                            cloudflareDnsPayload(domain, rec).toString().getBytes("UTF-8"), 20000);
                    sb.append(rec.getString("type")).append(" ").append(rec.optString("name").isEmpty() ? "@" : rec.optString("name")).append(" -> ").append(rec.getString("content"))
                            .append(": HTTP ").append(r.code).append(r.code == 200 ? " created" : "").append('\n');
                }
                return sb.toString();
            }
            return sb + "No Porkbun or Cloudflare API keys saved. Add the records by hand:\n" + manualRecords(user);
        } catch (Exception e) { return sb + "Auto-wire failed: " + e.getMessage(); }
    }

    static String manualRecords(String user) {
        StringBuilder sb = new StringBuilder();
        for (String ip : GITHUB_A) sb.append("A    @    ").append(ip).append('\n');
        sb.append("CNAME  www  ").append(user).append(".github.io\n");
        return sb.toString();
    }

    static String registerLinks(String domain) {
        return "https://porkbun.com/checkout/search?q=" + UaiEosEngines.enc(domain);
    }
}
