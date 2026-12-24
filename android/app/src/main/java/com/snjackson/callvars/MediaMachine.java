package com.snjackson.callvars;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** v4.9.28 Pack 2: Media Machine shelf indexing, GitHub Pages showcase HTML, and real Cloudinary uploads. */
final class MediaMachine {
    static final String[] SHELF_DIRS = {"media", "memes", "studio", "interviews", "images"};

    static final class Item {
        final File file; final String rel, kind; final long modified, size;
        Item(File file, String rel, String kind, long modified, long size) { this.file = file; this.rel = rel; this.kind = kind; this.modified = modified; this.size = size; }
    }

    static String kindOf(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".mp4") || n.endsWith(".webm") || n.endsWith(".mov") || n.endsWith(".m4v")) return "video";
        if (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp") || n.endsWith(".gif")) return "image";
        if (n.endsWith(".wav") || n.endsWith(".mp3") || n.endsWith(".m4a") || n.endsWith(".aac") || n.endsWith(".ogg")) return "audio";
        return "";
    }

    static String mimeOf(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".mp4") || n.endsWith(".m4v")) return "video/mp4";
        if (n.endsWith(".webm")) return "video/webm";
        if (n.endsWith(".mov")) return "video/quicktime";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".wav")) return "audio/wav";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".m4a") || n.endsWith(".aac")) return "audio/mp4";
        if (n.endsWith(".ogg")) return "audio/ogg";
        return "application/octet-stream";
    }

    /** Lists media on the shelf, newest first. Skips temp files and generated music beds. */
    static List<Item> index(File workspace) {
        List<Item> out = new ArrayList<>();
        for (String d : SHELF_DIRS) walk(workspace, new File(workspace, d), out, 0);
        Collections.sort(out, (a, b) -> Long.compare(b.modified, a.modified));
        return out;
    }

    static void walk(File root, File dir, List<Item> out, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null || depth > 4) return;
        Arrays.sort(kids);
        for (File f : kids) {
            if (f.isDirectory()) { if (!f.getName().startsWith(".")) walk(root, f, out, depth + 1); continue; }
            String kind = kindOf(f.getName());
            if (kind.isEmpty() || f.getName().contains(".tmp") || f.length() == 0) continue;
            String rel = root.toURI().relativize(f.toURI()).getPath();
            out.add(new Item(f, rel, kind, f.lastModified(), f.length()));
        }
    }

    static String esc(String s) {
        return (s == null ? "" : s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    /** Safe file name for publishing: keeps letters, digits, dot, dash, underscore. */
    static String safeName(String name) {
        String s = name.replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("-+(?=\\.)", "").replaceAll("^-|-$|^-\\.|\\.-$", "");
        return s.isEmpty() ? "media" : s;
    }

    static String slug(String s) {
        String x = (s == null ? "" : s).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return x.isEmpty() ? "callvars-media" : x;
    }

    /** Responsive HTML5 showcase page for published media. names are the published file names, kinds video/image/audio. */
    static String showcaseHtml(String title, List<String> names, List<String> kinds) {
        String t = title == null || title.trim().isEmpty() ? "CallVars Media Showcase" : title.trim();
        StringBuilder b = new StringBuilder();
        b.append("<!doctype html>\n<html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n");
        b.append("<title>").append(esc(t)).append("</title>\n<style>\n");
        b.append("body{margin:0;background:#000;color:#fff;font-family:system-ui,-apple-system,sans-serif}\n");
        b.append("header{padding:28px 18px;text-align:center;border-bottom:2px solid #22d3ee}h1{margin:0;font-size:2.2rem;color:#67e8f9}\n");
        b.append("main{display:grid;grid-template-columns:repeat(auto-fit,minmax(300px,1fr));gap:18px;padding:18px;max-width:1400px;margin:auto}\n");
        b.append("figure{margin:0;background:#0f172a;border:2px solid #22d3ee;border-radius:16px;padding:12px}\n");
        b.append("video,img,audio{width:100%;border-radius:10px;display:block;background:#000}figcaption{margin-top:8px;font-size:1.05rem;word-break:break-all;color:#e0f2fe}\n");
        b.append("a{color:#67e8f9}footer{text-align:center;padding:20px;color:#94a3b8}\n</style></head>\n<body>\n<header><h1>").append(esc(t)).append("</h1></header>\n<main>\n");
        for (int i = 0; i < names.size(); i++) {
            String n = names.get(i), k = kinds.get(i), e = esc(n), u = esc(n).replace(" ", "%20");
            b.append("<figure>");
            if ("video".equals(k)) b.append("<video controls playsinline preload=\"metadata\" src=\"").append(u).append("\"></video>");
            else if ("audio".equals(k)) b.append("<audio controls preload=\"metadata\" src=\"").append(u).append("\"></audio>");
            else b.append("<a href=\"").append(u).append("\"><img loading=\"lazy\" alt=\"").append(e).append("\" src=\"").append(u).append("\"></a>");
            b.append("<figcaption>").append(e).append(" &middot; <a href=\"").append(u).append("\" download>Download</a></figcaption></figure>\n");
        }
        b.append("</main>\n<footer>Made with CallVarsAI214 Media Machine</footer>\n</body></html>\n");
        return b.toString();
    }

    /** Copies the selected media plus a showcase index.html into a site folder ready for GitHub Pages. Returns the folder. */
    static File buildShowcaseSite(File workspace, List<File> files, String title) throws Exception {
        if (files == null || files.isEmpty()) throw new Exception("Select at least one media item.");
        File dir = new File(new File(workspace, "media-deploy"), "site-" + System.currentTimeMillis());
        dir.mkdirs();
        List<String> names = new ArrayList<>(), kinds = new ArrayList<>();
        for (File f : files) {
            if (!f.isFile()) throw new Exception("Missing file: " + f.getName());
            String n = safeName(f.getName());
            int k = 2;
            while (new File(dir, n).exists()) { int dot = n.lastIndexOf('.'); n = dot > 0 ? n.substring(0, dot) + "-" + k + n.substring(dot) : n + "-" + k; k++; }
            Files.copy(f.toPath(), new File(dir, n).toPath());
            names.add(n); kinds.add(kindOf(f.getName()));
        }
        Files.write(new File(dir, "index.html").toPath(), showcaseHtml(title, names, kinds).getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir, ".nojekyll").toPath(), new byte[0]);
        return dir;
    }

    static UaiEosHub.DeployResult deployShowcase(Context c, File siteDir, String repoSlug) throws Exception {
        return UaiEosHub.deployGitHubPages(c, siteDir, slug(repoSlug), null);
    }

    // ------------------------------------------------------------ Cloudinary

    static String cloudinaryEndpoint(String cloud) throws Exception {
        String cl = cloud == null ? "" : cloud.trim();
        if (cl.isEmpty()) throw new Exception("Add your Cloudinary cloud name in My Keys & Health first.");
        if (!cl.matches("[A-Za-z0-9_-]+")) throw new Exception("The Cloudinary cloud name has unexpected characters.");
        return "https://api.cloudinary.com/v1_1/" + cl + "/auto/upload";
    }

    static void validateCloudinary(String cloud, String preset) throws Exception {
        cloudinaryEndpoint(cloud);
        if (preset == null || preset.trim().isEmpty()) throw new Exception("Add your Cloudinary unsigned upload preset in My Keys & Health first.");
    }

    static String cloudName(Context c) {
        String v = SecureStore.get(c).getString("biz_cloudinary_cloud_name", "");
        if (v == null || v.trim().isEmpty()) v = SecureStore.get(c).getString("cloudinary_cloud", "");
        return v == null ? "" : v.trim();
    }
    static String uploadPreset(Context c) {
        String v = SecureStore.get(c).getString("biz_cloudinary_upload_preset", "");
        if (v == null || v.trim().isEmpty()) v = SecureStore.get(c).getString("cloudinary_preset", "");
        return v == null ? "" : v.trim();
    }

    /** Real unsigned upload to Cloudinary. Returns the live secure_url. */
    static String uploadCloudinary(String cloud, String preset, File file) throws Exception {
        validateCloudinary(cloud, preset);
        if (file == null || !file.isFile()) throw new Exception("The media file is missing.");
        if (file.length() > 100L * 1024 * 1024) throw new Exception("Cloudinary unsigned uploads are limited; this file is over 100 MB.");
        String boundary = "----CallVarsMedia" + System.nanoTime();
        HttpURLConnection con = (HttpURLConnection) new URL(cloudinaryEndpoint(cloud)).openConnection();
        con.setConnectTimeout(20000);
        con.setReadTimeout(300000);
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        try (OutputStream o = con.getOutputStream()) {
            o.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"upload_preset\"\r\n\r\n" + preset.trim() + "\r\n").getBytes(StandardCharsets.UTF_8));
            o.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + safeName(file.getName()) + "\"\r\nContent-Type: " + mimeOf(file.getName()) + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            Files.copy(file.toPath(), o);
            o.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }
        int code = con.getResponseCode();
        InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in != null) { byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close(); }
        String body = bo.toString("UTF-8");
        con.disconnect();
        if (code < 200 || code >= 300) {
            String msg = body;
            try { msg = new JSONObject(body).getJSONObject("error").optString("message", body); } catch (Exception ignored) { }
            throw new Exception("Cloudinary answered HTTP " + code + ": " + msg);
        }
        String url = new JSONObject(body).optString("secure_url", "");
        if (url.isEmpty()) throw new Exception("Cloudinary did not return a URL.");
        return url;
    }
}
