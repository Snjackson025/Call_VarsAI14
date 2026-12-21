package com.snjackson.callvars;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** v4.9.22: hosting registry, real GitHub Pages deployment, ecosystem registry and knowledge vault storage. */
final class UaiEosHub {
    private UaiEosHub() {}

    static File dir(File workspace) { File d = new File(workspace, "studio/hosting"); d.mkdirs(); return d; }

    static JSONArray readArray(File f) {
        try { return new JSONArray(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8")); } catch (Exception e) { return new JSONArray(); }
    }

    static JSONObject readObject(File f) {
        try { return new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8")); } catch (Exception e) { return new JSONObject(); }
    }

    static void write(File f, Object json) throws Exception {
        f.getParentFile().mkdirs();
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { o.write(json.toString().getBytes("UTF-8")); }
    }

    static String slug(String s) {
        String x = (s == null ? "" : s.trim().toLowerCase(Locale.ROOT)).replaceAll("[^a-z0-9._-]+", "-").replaceAll("^-+|-+$", "");
        return x.isEmpty() ? "site-" + System.currentTimeMillis() : x;
    }

    static String starterHtml(String title, String owner) {
        String t = title == null || title.isEmpty() ? "My Website" : title;
        return "<!doctype html>\n<html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n<title>"
                + t + "</title>\n<style>body{margin:0;font-family:system-ui,sans-serif;background:#0b1020;color:#fff;display:flex;min-height:100vh;align-items:center;justify-content:center;text-align:center}"
                + "h1{font-size:3rem;margin:0 0 1rem}p{font-size:1.3rem;color:#cbd5e1}</style></head>\n<body><main><h1>" + t + "</h1><p>"
                + (owner == null || owner.isEmpty() ? "" : "by " + owner + " &middot; ") + "Hosted free with CallVarsAI</p></main></body></html>\n";
    }

    // ------------------------------------------------------------------ GitHub

    static String ghToken(Context c) { try { return Secrets.get(c, Secrets.GITHUB_TOKEN).trim(); } catch (Exception e) { return ""; } }

    static UaiEosEngines.Resp gh(Context c, String method, String path, JSONObject body) throws Exception {
        String token = ghToken(c);
        if (token.isEmpty()) throw new Exception("No GitHub token saved. Add one in Settings or My Keys (a token with repo permissions).");
        Map<String, String> h = new java.util.LinkedHashMap<>();
        h.put("Authorization", "Bearer " + token);
        h.put("Accept", "application/vnd.github+json");
        h.put("Content-Type", "application/json");
        return UaiEosEngines.http("https://api.github.com" + path, method, h, body == null ? null : body.toString().getBytes(StandardCharsets.UTF_8), 30000);
    }

    static String ghLogin(Context c) throws Exception {
        UaiEosEngines.Resp r = gh(c, "GET", "/user", null);
        if (r.code != 200) throw new Exception("GitHub token check failed: HTTP " + r.code);
        return new JSONObject(r.body).getString("login");
    }

    static void putFile(Context c, String owner, String repo, String path, byte[] data, String message) throws Exception {
        String sha = null;
        UaiEosEngines.Resp cur = gh(c, "GET", "/repos/" + owner + "/" + repo + "/contents/" + path, null);
        if (cur.code == 200) sha = new JSONObject(cur.body).optString("sha", null);
        JSONObject b = new JSONObject().put("message", message).put("content", android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP));
        if (sha != null) b.put("sha", sha);
        UaiEosEngines.Resp r = gh(c, "PUT", "/repos/" + owner + "/" + repo + "/contents/" + path, b);
        if (r.code != 200 && r.code != 201) throw new Exception("Upload of " + path + " failed: HTTP " + r.code + " " + clip(r.body));
    }

    static String clip(String s) { return s == null ? "" : s.length() > 200 ? s.substring(0, 200) : s; }

    static final class DeployResult { String url; String repo; int files; String pagesNote = ""; }

    /** Collects site files from an html file, folder, or zip in the workspace; or writes a starter page. */
    static File prepareSource(File workspace, String sourcePath, String title, String owner) throws Exception {
        if (sourcePath == null || sourcePath.trim().isEmpty()) {
            File d = new File(dir(workspace), "starter-" + System.currentTimeMillis()); d.mkdirs();
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(d, "index.html"))) { o.write(starterHtml(title, owner).getBytes("UTF-8")); }
            return d;
        }
        File f = new File(sourcePath.trim());
        if (!f.isAbsolute()) f = new File(workspace, sourcePath.trim());
        if (!f.exists()) throw new Exception("Not found in Workspace: " + sourcePath);
        if (f.isDirectory()) return f;
        if (f.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            File d = new File(dir(workspace), "unzip-" + System.currentTimeMillis());
            UaiEosEngines.unzip(f, d);
            // if the zip has a single top folder, use it
            File[] kids = d.listFiles();
            if (kids != null && kids.length == 1 && kids[0].isDirectory()) return kids[0];
            return d;
        }
        File d = new File(dir(workspace), "single-" + System.currentTimeMillis()); d.mkdirs();
        UaiEosEngines.copy(f, new File(d, "index.html"));
        return d;
    }

    static DeployResult deployGitHubPages(Context c, File siteDir, String repoSlug, String customDomain) throws Exception {
        DeployResult out = new DeployResult();
        String owner = ghLogin(c);
        String repo = slug(repoSlug);
        UaiEosEngines.Resp exists = gh(c, "GET", "/repos/" + owner + "/" + repo, null);
        if (exists.code == 404) {
            UaiEosEngines.Resp cr = gh(c, "POST", "/user/repos", new JSONObject().put("name", repo).put("auto_init", true).put("description", "Hosted with CallVarsAI UAI-EOS"));
            if (cr.code != 201) throw new Exception("Creating the repository failed: HTTP " + cr.code + " " + clip(cr.body));
            Thread.sleep(2500);
        } else if (exists.code != 200) throw new Exception("GitHub answered HTTP " + exists.code);
        if (!new File(siteDir, "index.html").isFile()) throw new Exception("The site has no index.html.");
        List<File> files = new ArrayList<>();
        UaiEosEngines.walk(siteDir, files);
        int n = 0;
        for (File f : files) {
            if (f.length() > 20_000_000) continue;
            String rel = siteDir.toURI().relativize(f.toURI()).getPath();
            putFile(c, owner, repo, rel, java.nio.file.Files.readAllBytes(f.toPath()), "Deploy with CallVarsAI");
            n++;
        }
        if (customDomain != null && !customDomain.trim().isEmpty())
            putFile(c, owner, repo, "CNAME", (UaiEosEngines.cleanDomain(customDomain) + "\n").getBytes("UTF-8"), "Custom domain");
        out.files = n;
        JSONObject pages = new JSONObject().put("source", new JSONObject().put("branch", "main").put("path", "/"));
        UaiEosEngines.Resp p = gh(c, "POST", "/repos/" + owner + "/" + repo + "/pages", pages);
        if (p.code == 201) out.pagesNote = "GitHub Pages enabled.";
        else if (p.code == 409) out.pagesNote = "GitHub Pages was already enabled.";
        else out.pagesNote = "Enabling Pages answered HTTP " + p.code + " " + clip(p.body) + " (a new site can take a minute to go live).";
        UaiEosEngines.Resp info = gh(c, "GET", "/repos/" + owner + "/" + repo + "/pages", null);
        String url = "https://" + owner.toLowerCase(Locale.ROOT) + ".github.io/" + repo + "/";
        if (info.code == 200) { String u = new JSONObject(info.body).optString("html_url", ""); if (!u.isEmpty()) url = u; }
        out.url = url;
        out.repo = owner + "/" + repo;
        return out;
    }

    static Bitmap qr(String text, int size) throws Exception {
        com.google.zxing.common.BitMatrix m = new com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, size, size);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) b.setPixel(x, y, m.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
        return b;
    }

    // ------------------------------------------------------------------ provider checks

    static String providerStatus(Context c, String provider) {
        try {
            String p = provider.toLowerCase(Locale.ROOT);
            if (p.contains("github")) {
                if (ghToken(c).isEmpty()) return "GitHub: no token saved.";
                return "GitHub: token works, signed in as " + ghLogin(c) + ".";
            }
            String keyName = p.contains("cloudflare") ? "cloudflare" : p.contains("netlify") ? "netlify" : "vercel";
            String key = "";
            for (String k : new String[]{"api_" + keyName + "_key", "api_" + keyName + "_token", keyName + "_token", keyName + "_api_token"}) {
                String v = SecureStore.get(c).getString(k, "").trim();
                if (!v.isEmpty()) { key = v; break; }
            }
            if (key.isEmpty()) return provider + ": no API token saved in CallVars. Use the dashboard link to deploy there.";
            String url = keyName.equals("cloudflare") ? "https://api.cloudflare.com/client/v4/user/tokens/verify"
                    : keyName.equals("netlify") ? "https://api.netlify.com/api/v1/user" : "https://api.vercel.com/v2/user";
            UaiEosEngines.Resp r = UaiEosEngines.http(url, "GET", Collections.singletonMap("Authorization", "Bearer " + key), null, 15000);
            return provider + ": token check answered HTTP " + r.code + (r.code == 200 ? " (connected)." : ".");
        } catch (Exception e) { return provider + ": check failed: " + e.getMessage(); }
    }
}
