package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** v4.9.22: UAI-EOS Build 001 engine logic (pure helpers + real network checks). Nothing here is simulated. */
final class UaiEosEngines {
    private UaiEosEngines() {}

    // ------------------------------------------------------------------ HTTP

    static final class Resp { int code; String body = ""; Map<String, String> headers = new LinkedHashMap<>(); long ms; }

    static Resp http(String url, String method, Map<String, String> headers, byte[] body, int timeout) throws Exception {
        long t0 = System.currentTimeMillis();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout);
        c.setRequestMethod(method);
        c.setRequestProperty("User-Agent", "CallVarsAI14-UAI-EOS");
        if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
        if (body != null) { c.setDoOutput(true); try (java.io.OutputStream o = c.getOutputStream()) { o.write(body); } }
        Resp r = new Resp();
        try {
            r.code = c.getResponseCode();
        } catch (java.io.IOException e) {
            r.code = -1; r.body = String.valueOf(e.getMessage()); r.ms = System.currentTimeMillis() - t0; return r;
        }
        for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet())
            if (h.getKey() != null && h.getValue() != null && !h.getValue().isEmpty()) r.headers.put(h.getKey().toLowerCase(Locale.ROOT), h.getValue().get(0));
        try (InputStream in = r.code >= 400 ? c.getErrorStream() : c.getInputStream()) {
            if (in != null) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[16384]; int n;
                while ((n = in.read(b)) > 0 && o.size() < 2_000_000) o.write(b, 0, n);
                r.body = o.toString("UTF-8");
            }
        } catch (Exception ignored) { }
        r.ms = System.currentTimeMillis() - t0;
        c.disconnect();
        return r;
    }

    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }

    static String cleanDomain(String d) {
        String s = d == null ? "" : d.trim().toLowerCase(Locale.ROOT);
        s = s.replaceFirst("^https?://", "").replaceFirst("/.*$", "").replaceFirst("^www\\.", "");
        return s;
    }

    // ------------------------------------------------------------------ DNS / RDAP / SSL

    /** DNS-over-HTTPS via Cloudflare. Returns list of record data strings. */
    static List<String> dns(String name, String type) {
        List<String> out = new ArrayList<>();
        try {
            Resp r = http("https://cloudflare-dns.com/dns-query?name=" + enc(name) + "&type=" + type, "GET",
                    java.util.Collections.singletonMap("Accept", "application/dns-json"), null, 12000);
            JSONObject o = new JSONObject(r.body);
            JSONArray ans = o.optJSONArray("Answer");
            if (ans != null) for (int i = 0; i < ans.length(); i++) out.add(ans.getJSONObject(i).optString("data"));
        } catch (Exception ignored) { }
        return out;
    }

    static String rdapRegistrar(String domain) {
        try {
            Resp r = http("https://rdap.org/domain/" + enc(domain), "GET", null, null, 15000);
            if (r.code != 200) return "RDAP lookup returned HTTP " + r.code;
            JSONObject o = new JSONObject(r.body);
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
                            if ("fn".equals(p.optString(0))) return p.optString(3);
                        }
                    }
                    if (e.has("handle")) return e.optString("handle");
                }
            }
            return "Registrar not listed in RDAP";
        } catch (Exception e) { return "RDAP lookup failed: " + e.getMessage(); }
    }

    static final class SiteCheck {
        int httpsCode = -1, httpCode = -1; long ms; String error = "";
        String tlsIssuer = "", tlsExpiry = ""; long tlsDaysLeft = -1;
        Map<String, String> headers = new LinkedHashMap<>();
        String summary() {
            StringBuilder sb = new StringBuilder();
            sb.append("HTTPS: ").append(httpsCode > 0 ? "HTTP " + httpsCode : "no response" + (error.isEmpty() ? "" : " (" + error + ")"));
            if (httpsCode > 0) sb.append(" in ").append(ms).append(" ms");
            sb.append("\nHTTP: ").append(httpCode > 0 ? "HTTP " + httpCode : "no response");
            if (!tlsExpiry.isEmpty()) sb.append("\nSSL certificate: ").append(tlsIssuer).append(", expires ").append(tlsExpiry).append(" (").append(tlsDaysLeft).append(" days)");
            else sb.append("\nSSL certificate: none readable");
            return sb.toString();
        }
    }

    static SiteCheck checkSite(String domain) {
        SiteCheck s = new SiteCheck();
        try {
            long t0 = System.currentTimeMillis();
            javax.net.ssl.HttpsURLConnection c = (javax.net.ssl.HttpsURLConnection) new URL("https://" + domain + "/").openConnection();
            c.setConnectTimeout(12000); c.setReadTimeout(12000);
            c.setRequestProperty("User-Agent", "CallVarsAI14-UAI-EOS");
            s.httpsCode = c.getResponseCode();
            s.ms = System.currentTimeMillis() - t0;
            for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet())
                if (h.getKey() != null && !h.getValue().isEmpty()) s.headers.put(h.getKey().toLowerCase(Locale.ROOT), h.getValue().get(0));
            try {
                java.security.cert.Certificate[] cs = c.getServerCertificates();
                if (cs.length > 0 && cs[0] instanceof java.security.cert.X509Certificate) {
                    java.security.cert.X509Certificate x = (java.security.cert.X509Certificate) cs[0];
                    s.tlsIssuer = x.getIssuerX500Principal().getName().replaceAll(".*CN=([^,]+).*", "$1");
                    s.tlsExpiry = new java.text.SimpleDateFormat("MMM d, yyyy", Locale.US).format(x.getNotAfter());
                    s.tlsDaysLeft = (x.getNotAfter().getTime() - System.currentTimeMillis()) / 86400000L;
                }
            } catch (Exception ignored) { }
            c.disconnect();
        } catch (Exception e) { s.error = e.getClass().getSimpleName() + ": " + e.getMessage(); }
        try {
            Resp r = http("http://" + domain + "/", "GET", null, null, 10000);
            s.httpCode = r.code;
        } catch (Exception ignored) { }
        return s;
    }

    // ------------------------------------------------------------------ fingerprinting

    static String fingerprint(List<String> ns, List<String> a, List<String> cname, Map<String, String> headers) {
        StringBuilder all = new StringBuilder();
        for (String s : ns) all.append(s).append(' ');
        for (String s : cname) all.append(s).append(' ');
        if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) all.append(h.getKey()).append(':').append(h.getValue()).append(' ');
        String t = all.toString().toLowerCase(Locale.ROOT);
        String ips = String.join(" ", a);
        if (t.contains("github.io") || ips.contains("185.199.10")) return "GitHub Pages";
        if (t.contains("netlify")) return "Netlify";
        if (t.contains("vercel")) return "Vercel";
        if (t.contains("cloudflare") || t.contains("cf-ray")) return "Cloudflare";
        if (t.contains("hostinger") || t.contains("dns-parking")) return "Hostinger";
        if (t.contains("bluehost")) return "Bluehost";
        if (t.contains("domaincontrol.com") || t.contains("godaddy") || t.contains("secureserver")) return "GoDaddy";
        if (t.contains("digitalocean")) return "DigitalOcean";
        if (t.contains("awsdns") || t.contains("amazonaws") || t.contains("cloudfront") || t.contains("x-amz")) return "AWS";
        if (t.contains("wix")) return "Wix";
        if (t.contains("squarespace")) return "Squarespace";
        if (t.contains("shopify")) return "Shopify";
        return "Unknown provider";
    }

    static String wayback(String domain) {
        try {
            Resp r = http("https://archive.org/wayback/available?url=" + enc(domain), "GET", null, null, 15000);
            JSONObject o = new JSONObject(r.body).optJSONObject("archived_snapshots");
            JSONObject c = o == null ? null : o.optJSONObject("closest");
            if (c != null && c.optBoolean("available")) return c.optString("url") + " (saved " + c.optString("timestamp") + ")";
            return "No archived copy found.";
        } catch (Exception e) { return "Wayback check failed: " + e.getMessage(); }
    }

    // ------------------------------------------------------------------ Domain Switchboard

    static final class Layers {
        String registrar, dnsNs, web, email;
        boolean hasMx;
        List<String> mx = new ArrayList<>(), txt = new ArrayList<>(), dmarc = new ArrayList<>();
    }

    static Layers layers(String domain) {
        Layers l = new Layers();
        l.registrar = rdapRegistrar(domain);
        List<String> ns = dns(domain, "NS"), a = dns(domain, "A"), cn = dns(domain, "CNAME");
        l.dnsNs = ns.isEmpty() ? "No NS records found" : String.join(", ", ns);
        l.web = (a.isEmpty() ? "" : "A: " + String.join(", ", a)) + (cn.isEmpty() ? "" : "  CNAME: " + String.join(", ", cn));
        if (l.web.trim().isEmpty()) l.web = "No A/CNAME records found";
        l.mx = dns(domain, "MX");
        l.txt = dns(domain, "TXT");
        l.dmarc = dns("_dmarc." + domain, "TXT");
        l.hasMx = !l.mx.isEmpty();
        StringBuilder e = new StringBuilder(l.mx.isEmpty() ? "No MX records (no email hosting found)" : "MX: " + String.join(", ", l.mx));
        for (String t : l.txt) if (t.toLowerCase(Locale.ROOT).contains("v=spf1")) e.append("\nSPF: ").append(t);
        if (!l.dmarc.isEmpty()) e.append("\nDMARC: ").append(String.join(", ", l.dmarc));
        l.email = e.toString();
        return l;
    }

    static String emailWarning(Layers l) {
        return l.hasMx ? "\u26A0\uFE0F EMAIL SAFETY: this domain has MX records (" + String.join(", ", l.mx)
                + "). When moving the website, change ONLY the A / CNAME records for the website. Do NOT change nameservers without copying the MX, SPF and DMARC records first, or the customer's email will stop working."
                : "No MX records found, so no email hosting was detected on this domain.";
    }

    /** Copy-ready DNS records for the website at a destination provider. */
    static String destinationRecords(String provider, String domain, String ownerOrSite) {
        String p = provider.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder("Website DNS records for " + domain + " at " + provider + ":\n");
        if (p.contains("github")) {
            for (String ip : new String[]{"185.199.108.153", "185.199.109.153", "185.199.110.153", "185.199.111.153"}) sb.append("A     @    ").append(ip).append('\n');
            sb.append("CNAME www  ").append(ownerOrSite).append(".github.io\n");
        } else if (p.contains("netlify")) {
            sb.append("A     @    75.2.60.5\nCNAME www  ").append(ownerOrSite).append(".netlify.app\n");
        } else if (p.contains("vercel")) {
            sb.append("A     @    10.0.1.2\nCNAME www  cname.vercel-dns.com\n");
        } else if (p.contains("cloudflare")) {
            sb.append("CNAME @    ").append(ownerOrSite).append(".pages.dev (Cloudflare flattens it)\nCNAME www  ").append(ownerOrSite).append(".pages.dev\n");
        } else if (p.contains("digitalocean")) {
            sb.append("Use DigitalOcean DNS nameservers ns1/ns2/ns3.digitalocean.com, then A @ -> your droplet IP\n");
        } else {
            sb.append("Enter the A record / CNAME shown in your ").append(provider).append(" hosting dashboard.\n");
        }
        sb.append("Leave MX, SPF and DMARC records unchanged.");
        return sb.toString();
    }

    // ------------------------------------------------------------------ Universal Data Architect

    static String classify(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        String ext = dot < 0 ? "" : n.substring(dot + 1);
        switch (ext) {
            case "fountain": case "fdx": case "screenplay": return "Scripts";
            case "png": case "jpg": case "jpeg": case "gif": case "webp": case "mp4": case "mov": case "mp3": case "wav": case "m4a": case "webm": return "Media";
            case "html": case "htm": case "css": return "Web/HTML";
            case "java": case "kt": case "py": case "js": case "ts": case "cpp": case "c": case "h": case "cs": case "sql": case "sh": return "Code";
            case "json": case "csv": case "xml": case "yaml": case "yml": return "Data/JSON";
            case "txt": case "md": case "pdf": case "doc": case "docx": return "Docs";
            default: return "Other";
        }
    }

    static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[65536]; int n;
            while ((n = in.read(b)) > 0) md.update(b, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest()) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    static void walk(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) { if (f.isDirectory()) walk(f, out); else out.add(f); }
    }

    static final class Scan {
        List<File> files = new ArrayList<>();
        Map<String, Integer> byType = new LinkedHashMap<>();
        Map<String, List<File>> duplicates = new LinkedHashMap<>();
        Map<String, String> hashes = new LinkedHashMap<>();
    }

    static Scan scan(File root) throws Exception {
        Scan s = new Scan();
        walk(root, s.files);
        Map<String, List<File>> byHash = new LinkedHashMap<>();
        for (File f : s.files) {
            String t = classify(f.getName());
            s.byType.put(t, s.byType.containsKey(t) ? s.byType.get(t) + 1 : 1);
            if (f.length() > 200_000_000) continue;
            String h = sha256(f);
            s.hashes.put(f.getPath(), h);
            if (!byHash.containsKey(h)) byHash.put(h, new ArrayList<>());
            byHash.get(h).add(f);
        }
        for (Map.Entry<String, List<File>> e : byHash.entrySet()) if (e.getValue().size() > 1) s.duplicates.put(e.getKey(), e.getValue());
        return s;
    }

    /** Blueprint preview: where each file would go under Organized/<Type>/. Does not touch files. */
    static String blueprint(File root, Scan s) {
        StringBuilder sb = new StringBuilder("Blueprint preview (nothing has been moved):\n");
        sb.append(s.files.size()).append(" files. ");
        for (Map.Entry<String, Integer> e : s.byType.entrySet()) sb.append(e.getKey()).append(": ").append(e.getValue()).append("  ");
        sb.append("\nDuplicate groups: ").append(s.duplicates.size()).append('\n');
        int shown = 0;
        for (File f : s.files) {
            if (shown++ >= 60) { sb.append("... (").append(s.files.size() - 60).append(" more)\n"); break; }
            sb.append("- ").append(root.toURI().relativize(f.toURI()).getPath()).append("  ->  Organized/").append(classify(f.getName())).append('/').append(f.getName()).append('\n');
        }
        return sb.toString();
    }

    /** Non-destructive: copies files into Organized/<Type>/ and writes a manifest for recovery. Originals stay. */
    static String organize(File root, Scan s) throws Exception {
        File out = new File(root, "Organized");
        JSONArray manifest = new JSONArray();
        int copied = 0;
        for (File f : s.files) {
            if (f.getPath().startsWith(out.getPath())) continue;
            File d = new File(out, classify(f.getName())); d.mkdirs();
            File t = new File(d, f.getName());
            int k = 1;
            while (t.exists()) { String n = f.getName(); int dot = n.lastIndexOf('.'); t = new File(d, (dot < 0 ? n : n.substring(0, dot)) + "-" + (k++) + (dot < 0 ? "" : n.substring(dot))); }
            copy(f, t);
            manifest.put(new JSONObject().put("from", f.getPath()).put("to", t.getPath()).put("sha256", s.hashes.get(f.getPath())));
            copied++;
        }
        File m = new File(out, "backup-manifest.json");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(m)) { o.write(new JSONObject().put("created", System.currentTimeMillis()).put("copies", manifest).toString(2).getBytes("UTF-8")); }
        return "Copied " + copied + " files into " + out.getPath() + " (originals untouched). Recovery manifest: " + m.getPath();
    }

    static void copy(File a, File b) throws Exception {
        b.getParentFile().mkdirs();
        try (InputStream in = new java.io.FileInputStream(a); java.io.OutputStream o = new java.io.FileOutputStream(b)) {
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
    }

    // ------------------------------------------------------------------ Nson

    static String detectLanguage(String name, String code) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".java")) return "Java";
        if (n.endsWith(".kt")) return "Kotlin";
        if (n.endsWith(".py")) return "Python";
        if (n.endsWith(".ts") || n.endsWith(".tsx")) return "TypeScript";
        if (n.endsWith(".js")) return "JavaScript";
        if (n.endsWith(".cpp") || n.endsWith(".cc") || n.endsWith(".hpp")) return "C++";
        if (n.endsWith(".cs")) return "C#";
        if (n.endsWith(".html") || n.endsWith(".htm")) return "HTML/CSS";
        if (n.endsWith(".sql")) return "SQL";
        if (n.endsWith(".json")) return "JSON";
        String c = code == null ? "" : code;
        String t = c.trim();
        if (t.startsWith("{") || t.startsWith("[")) { try { new JSONObject(t); return "JSON"; } catch (Exception e) { try { new JSONArray(t); return "JSON"; } catch (Exception ignored) { } } }
        if (c.contains("#include") && (c.contains("std::") || c.contains("<iostream>") || c.contains("cout"))) return "C++";
        if (c.matches("(?s).*\\busing\\s+System\\b.*") || c.contains("Console.WriteLine")) return "C#";
        if (c.matches("(?s).*\\b(public|private)\\s+(static\\s+)?(class|interface)\\b.*") || c.contains("System.out.print")) return "Java";
        if (c.matches("(?s).*\\bfun\\s+\\w+\\s*\\(.*") && c.contains("val ")) return "Kotlin";
        if (c.matches("(?s).*(^|\\n)\\s*(def|from|import)\\s+\\w+.*") && (c.contains("def ") || c.contains("print(")) && !c.contains(";")) return "Python";
        if (c.matches("(?s).*(interface|type)\\s+\\w+\\s*(=|\\{).*") && c.contains(": ") && !c.contains("def ")) return "TypeScript";
        if (c.contains("function ") || c.contains("=>") || c.contains("console.log") || c.matches("(?s).*(const|let|var)\\s+\\w+\\s*=.*")) return "JavaScript";
        if (c.toLowerCase(Locale.ROOT).contains("<html") || c.toLowerCase(Locale.ROOT).contains("<div") || c.toLowerCase(Locale.ROOT).contains("<!doctype")) return "HTML/CSS";
        if (c.matches("(?is).*\\bselect\\b.*\\bfrom\\b.*") || c.matches("(?is).*\\bcreate\\s+table\\b.*")) return "SQL";
        return "Unknown";
    }

    static List<String> dependencies(String lang, String code) {
        List<String> out = new ArrayList<>();
        if (code == null) return out;
        String[] patterns = {"(?m)^\\s*import\\s+(?:static\\s+)?([\\w.*]+)", "(?m)^\\s*from\\s+([\\w.]+)\\s+import", "(?m)^\\s*#include\\s*[<\"]([^>\"]+)",
                "(?m)require\\(\\s*['\"]([^'\"]+)", "(?m)import\\s+.*?from\\s+['\"]([^'\"]+)", "(?m)^\\s*using\\s+([\\w.]+)\\s*;"};
        for (String p : patterns) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(p).matcher(code);
            while (m.find()) { String d = m.group(1); if (!out.contains(d)) out.add(d); }
        }
        return out;
    }

    static String extensionFor(String lang) {
        switch (lang) {
            case "Java": return "java"; case "Kotlin": return "kt"; case "Python": return "py"; case "JavaScript": return "js";
            case "TypeScript": return "ts"; case "C++": return "cpp"; case "C#": return "cs"; case "HTML/CSS": return "html";
            case "SQL": return "sql"; case "JSON": return "json"; default: return "txt";
        }
    }

    // ------------------------------------------------------------------ zip

    static int unzip(File zip, File dest) throws Exception {
        int n = 0;
        dest.mkdirs();
        String base = dest.getCanonicalPath() + File.separator;
        try (ZipInputStream z = new ZipInputStream(new java.io.FileInputStream(zip))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                File f = new File(dest, e.getName());
                if (!f.getCanonicalPath().startsWith(base)) throw new Exception("Unsafe path in zip: " + e.getName());
                if (e.isDirectory()) { f.mkdirs(); continue; }
                f.getParentFile().mkdirs();
                try (java.io.OutputStream o = new java.io.FileOutputStream(f)) { byte[] b = new byte[65536]; int k; while ((k = z.read(b)) > 0) o.write(b, 0, k); }
                n++;
            }
        }
        return n;
    }

    static long folderSize(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long s = 0; File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) s += folderSize(c);
        return s;
    }
}
