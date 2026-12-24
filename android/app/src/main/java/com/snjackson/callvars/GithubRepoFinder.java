package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** v4.9.27 Pack 1: GitHub Repo Recommender & Downloader. Live GitHub REST API only; pure parsing/scoring is unit-testable. */
final class GithubRepoFinder {
    private GithubRepoFinder() {}

    static final class Repo {
        String fullName = "", htmlUrl = "", description = "", language = "", license = "", updatedAt = "", defaultBranch = "main";
        int stars, forks, openIssues;
        boolean archived;
        double score;
        String zipUrl() { return "https://github.com/" + fullName + "/archive/refs/heads/" + defaultBranch + ".zip"; }
        String folder() { return fullName.replace('/', '-'); }
    }

    static final class Reply { int status; String body = ""; String error = ""; byte[] bytes; String remaining = ""; }

    static Reply get(String url, String token, boolean raw) {
        Reply r = new Reply();
        HttpURLConnection c = null;
        try {
            c = Net.open(url);
            c.setConnectTimeout(15000); c.setReadTimeout(60000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept", raw ? "application/vnd.github.raw" : "application/vnd.github+json");
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            c.setRequestProperty("User-Agent", "CallVarsAI214");
            if (token != null && !token.trim().isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token.trim());
            r.status = c.getResponseCode();
            String rem = c.getHeaderField("X-RateLimit-Remaining");
            r.remaining = rem == null ? "" : rem;
            InputStream in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
            r.body = N8nLab.readAll(in, 8_000_000);
        } catch (Exception e) { r.status = 0; r.error = e.getClass().getSimpleName() + ": " + e.getMessage(); }
        finally { if (c != null) c.disconnect(); }
        return r;
    }

    static String searchUrl(String query) throws Exception {
        return "https://api.github.com/search/repositories?q=" + URLEncoder.encode(query.trim(), "UTF-8") + "&sort=stars&order=desc&per_page=8";
    }

    static Reply search(String query, String token) {
        try { return get(searchUrl(query), token, false); }
        catch (Exception e) { Reply r = new Reply(); r.error = e.toString(); return r; }
    }

    static List<Repo> parseSearch(String json) throws Exception {
        List<Repo> out = new ArrayList<>();
        JSONArray items = new JSONObject(json).optJSONArray("items");
        if (items == null) return out;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            Repo r = new Repo();
            r.fullName = o.optString("full_name", "");
            r.htmlUrl = o.optString("html_url", "https://github.com/" + r.fullName);
            r.description = o.isNull("description") ? "" : o.optString("description", "");
            r.language = o.isNull("language") ? "" : o.optString("language", "");
            JSONObject lic = o.optJSONObject("license");
            r.license = lic == null ? "" : lic.optString("spdx_id", lic.optString("name", ""));
            if ("NOASSERTION".equals(r.license)) r.license = "other license";
            r.updatedAt = o.optString("pushed_at", o.optString("updated_at", ""));
            r.defaultBranch = o.optString("default_branch", "main");
            r.stars = o.optInt("stargazers_count", 0);
            r.forks = o.optInt("forks_count", 0);
            r.openIssues = o.optInt("open_issues_count", 0);
            r.archived = o.optBoolean("archived", false);
            out.add(r);
        }
        return out;
    }

    static List<String> terms(String q) {
        List<String> t = new ArrayList<>();
        for (String w : (q == null ? "" : q).toLowerCase(Locale.ROOT).split("[^a-z0-9+#.]+")) if (w.length() >= 2) t.add(w);
        return t;
    }

    /**
     * Quality score 0-100: popularity (stars, up to 45), recent activity (up to 25), open-source license (10),
     * query match in name/description (up to 15), minus archived (30).
     */
    static double score(Repo r, String query, long nowMs) {
        double s = Math.min(45, Math.log10(r.stars + 1) * 9);
        try {
            long upd = Instant.parse(r.updatedAt).toEpochMilli();
            double days = (nowMs - upd) / 86400000.0;
            s += days <= 30 ? 25 : days <= 180 ? 20 : days <= 365 ? 14 : days <= 730 ? 8 : 2;
        } catch (Exception e) { s += 2; }
        if (!r.license.isEmpty()) s += 10;
        List<String> ts = terms(query);
        if (!ts.isEmpty()) {
            String hay = (r.fullName + " " + r.description).toLowerCase(Locale.ROOT);
            int hit = 0;
            for (String t : ts) if (hay.contains(t)) hit++;
            s += 15.0 * hit / ts.size();
        }
        if (r.archived) s -= 30;
        return Math.max(0, Math.min(100, Math.round(s * 10) / 10.0));
    }

    static List<Repo> rank(List<Repo> repos, String query, long nowMs) {
        for (Repo r : repos) r.score = score(r, query, nowMs);
        List<Repo> out = new ArrayList<>(repos);
        Collections.sort(out, (a, b) -> Double.compare(b.score, a.score) != 0 ? Double.compare(b.score, a.score) : Integer.compare(b.stars, a.stars));
        return out;
    }

    static String date(String iso) { return iso == null ? "" : iso.length() >= 10 ? iso.substring(0, 10) : iso; }

    static String stars(int n) { return n >= 1000 ? String.format(Locale.US, "%.1fk", n / 1000.0) : String.valueOf(n); }

    /** Live README + recursive file tree saved into Workspace repos/<owner>-<repo>/. Returns a summary. */
    static String downloadSnapshot(Repo r, String token, File workspace) {
        File d = new File(new File(workspace, "repos"), r.folder());
        d.mkdirs();
        StringBuilder sum = new StringBuilder();
        String[] parts = r.fullName.split("/");
        if (parts.length != 2) return "Bad repository name.";
        Reply readme = get("https://api.github.com/repos/" + parts[0] + "/" + parts[1] + "/readme", token, true);
        try {
            if (readme.status == 200) {
                SkillsEngine.writeAtomic(new File(d, "README.md"), readme.body);
                sum.append("README.md saved (").append(readme.body.length()).append(" characters).\n");
            } else sum.append("README: HTTP ").append(readme.status).append(readme.status == 0 ? " " + readme.error : "").append("\n");
            Reply tree = get("https://api.github.com/repos/" + parts[0] + "/" + parts[1] + "/git/trees/" + URLEncoder.encode(r.defaultBranch, "UTF-8") + "?recursive=1", token, false);
            JSONObject meta = new JSONObject();
            meta.put("full_name", r.fullName); meta.put("html_url", r.htmlUrl); meta.put("description", r.description);
            meta.put("stars", r.stars); meta.put("language", r.language); meta.put("license", r.license);
            meta.put("last_push", r.updatedAt); meta.put("default_branch", r.defaultBranch); meta.put("zip", r.zipUrl());
            meta.put("saved_at", SkillsEngine.now());
            int files = 0;
            StringBuilder listing = new StringBuilder();
            if (tree.status == 200) {
                JSONObject t = new JSONObject(tree.body);
                JSONArray arr = t.optJSONArray("tree");
                if (arr != null) for (int i = 0; i < arr.length(); i++) {
                    JSONObject e = arr.getJSONObject(i);
                    if ("blob".equals(e.optString("type"))) files++;
                    listing.append("tree".equals(e.optString("type")) ? "[dir]  " : "       ").append(e.optString("path")).append(e.has("size") ? "  (" + e.optLong("size") + " bytes)" : "").append("\n");
                }
                meta.put("tree_truncated", t.optBoolean("truncated", false));
                meta.put("file_count", files);
                SkillsEngine.writeAtomic(new File(d, "tree.txt"), listing.toString());
                sum.append("tree.txt saved (").append(files).append(" files).\n");
            } else sum.append("File tree: HTTP ").append(tree.status).append(tree.status == 0 ? " " + tree.error : "").append("\n");
            SkillsEngine.writeAtomic(new File(d, "repo.json"), meta.toString(2));
            sum.append("repo.json saved.\nFolder: Workspace/repos/").append(r.folder()).append("/\nZIP: ").append(r.zipUrl());
        } catch (Exception e) { sum.append("Save failed: ").append(e.getMessage()); }
        return sum.toString();
    }

    /** Downloads the real .zip archive of the default branch into Workspace repos/<owner>-<repo>/. */
    static String downloadZip(Repo r, File workspace) {
        HttpURLConnection c = null;
        try {
            File d = new File(new File(workspace, "repos"), r.folder());
            d.mkdirs();
            c = Net.open(r.zipUrl());
            c.setConnectTimeout(15000); c.setReadTimeout(120000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "CallVarsAI214");
            int st = c.getResponseCode();
            if (st != 200) return "ZIP download failed: HTTP " + st;
            File out = new File(d, r.folder() + "-" + r.defaultBranch + ".zip");
            File tmp = new File(out.getPath() + ".tmp");
            long total = 0;
            try (InputStream in = c.getInputStream(); FileOutputStream fo = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384]; int n;
                while ((n = in.read(buf)) > 0) { fo.write(buf, 0, n); total += n; }
            }
            if (!tmp.renameTo(out)) { java.nio.file.Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            return "ZIP saved: Workspace/repos/" + r.folder() + "/" + out.getName() + " (" + (total / 1024) + " KB).";
        } catch (Exception e) { return "ZIP download failed: " + e.getMessage(); }
        finally { if (c != null) c.disconnect(); }
    }
}
