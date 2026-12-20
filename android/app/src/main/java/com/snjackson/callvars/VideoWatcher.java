package com.snjackson.callvars;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** v4.9.19: watches a shared video file or link with real frames + metadata, then a Vision AI shot-by-shot breakdown. */
final class VideoWatcher {
    private VideoWatcher() {}

    static final String YOUTUBE = "youtube", TIKTOK = "tiktok", INSTAGRAM = "instagram", VIMEO = "vimeo", DIRECT = "direct_mp4", LOCAL = "local", WEB = "web_link";

    static String classify(String input) {
        if (input == null) return WEB;
        String s = input.trim();
        String l = s.toLowerCase(Locale.ROOT);
        if (l.startsWith("content://") || l.startsWith("file://") || (s.startsWith("/") && new File(s).exists())) return LOCAL;
        if (l.contains("youtube.com") || l.contains("youtu.be")) return YOUTUBE;
        if (l.contains("tiktok.com")) return TIKTOK;
        if (l.contains("instagram.com")) return INSTAGRAM;
        if (l.contains("vimeo.com")) return VIMEO;
        if (l.matches("https?://.*\\.(mp4|mov|m4v|webm|3gp)(\\?.*)?(#.*)?")) return DIRECT;
        if (!l.startsWith("http") && !s.contains("://")) return LOCAL;
        return WEB;
    }

    static String firstUrl(String text) {
        if (text == null) return null;
        Matcher m = Pattern.compile("(https?://[^\\s<>\"']+)").matcher(text);
        return m.find() ? m.group(1).replaceAll("[).,]+$", "") : null;
    }

    static byte[] get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
        int code = c.getResponseCode();
        if (code >= 400) throw new Exception("HTTP " + code + " from " + new URL(url).getHost());
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) { o.write(b, 0, n); if (o.size() > 200_000_000) break; }
            return o.toByteArray();
        } finally { c.disconnect(); }
    }

    static String dataUrl(Bitmap b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int w = b.getWidth(), h = b.getHeight();
        if (Math.max(w, h) > 768) { float k = 768f / Math.max(w, h); b = Bitmap.createScaledBitmap(b, Math.round(w * k), Math.round(h * k), true); }
        b.compress(Bitmap.CompressFormat.JPEG, 75, o);
        return "data:image/jpeg;base64," + android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP);
    }

    static final class Watched {
        String kind, source, meta = "", notes = "", breakdown = "";
        long durationMs;
        int width, height;
        final List<String> frames = new ArrayList<>();
        final List<File> frameFiles = new ArrayList<>();
    }

    static File copyIn(Context c, Uri uri, File dir) throws Exception {
        dir.mkdirs();
        File f = new File(dir, "source-" + System.currentTimeMillis() + ".mp4");
        try (InputStream in = "file".equals(uri.getScheme()) || uri.getScheme() == null ? new java.io.FileInputStream(uri.getPath()) : c.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(f)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        }
        return f;
    }

    /** Extracts up to 8 real keyframes evenly across a local video, plus duration and size. */
    static void framesFromFile(File video, File dir, Watched w) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(video.getPath());
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            w.durationMs = d == null ? 0 : Long.parseLong(d);
            String ww = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH), hh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            w.width = ww == null ? 0 : Integer.parseInt(ww);
            w.height = hh == null ? 0 : Integer.parseInt(hh);
            String rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if ("90".equals(rot) || "270".equals(rot)) { int t = w.width; w.width = w.height; w.height = t; }
            int count = 8;
            dir.mkdirs();
            for (int i = 0; i < count; i++) {
                long tUs = w.durationMs <= 0 ? 0 : (long) ((i + 0.5) * w.durationMs * 1000.0 / count);
                Bitmap b = r.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (b == null) continue;
                File f = new File(dir, "frame-" + i + ".jpg");
                try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 85, o); }
                w.frameFiles.add(f);
                w.frames.add(dataUrl(b));
            }
        } finally { try { r.release(); } catch (Exception ignored) { } }
        if (w.frames.isEmpty()) throw new Exception("No frames could be read from that video.");
    }

    static String meta(String html, String prop) {
        Matcher m = Pattern.compile("<meta[^>]+(?:property|name)=[\"']" + Pattern.quote(prop) + "[\"'][^>]+content=[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        if (m.find()) return android.text.Html.fromHtml(m.group(1)).toString();
        m = Pattern.compile("<meta[^>]+content=[\"']([^\"']*)[\"'][^>]+(?:property|name)=[\"']" + Pattern.quote(prop) + "[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        return m.find() ? android.text.Html.fromHtml(m.group(1)).toString() : "";
    }

    static String youtubeId(String url) {
        Matcher m = Pattern.compile("(?:v=|youtu\\.be/|shorts/|embed/)([A-Za-z0-9_-]{11})").matcher(url);
        return m.find() ? m.group(1) : null;
    }

    /** Strips caption XML/VTT down to plain words. */
    static String captionText(String raw) {
        String s = raw.replaceAll("<[^>]+>", " ").replaceAll("(?m)^\\d+$", " ").replaceAll("\\d\\d:\\d\\d[:.\\d]*\\s*-->[^\\n]*", " ");
        s = android.text.Html.fromHtml(s).toString();
        return s.replaceAll("\\s+", " ").trim();
    }

    static Bitmap decode(byte[] b) { return android.graphics.BitmapFactory.decodeByteArray(b, 0, b.length); }

    /** Collects what the source really exposes. Never invents frames. */
    static Watched collect(Context c, String input, Uri localUri, File workDir) throws Exception {
        Watched w = new Watched();
        w.source = input == null ? String.valueOf(localUri) : input;
        w.kind = localUri != null ? LOCAL : classify(input);
        workDir.mkdirs();
        if (LOCAL.equals(w.kind) || DIRECT.equals(w.kind)) {
            File f;
            if (localUri != null) f = copyIn(c, localUri, workDir);
            else if (DIRECT.equals(w.kind)) {
                f = new File(workDir, "remote-" + System.currentTimeMillis() + ".mp4");
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(get(input.trim())); }
            } else f = new File(input.replace("file://", ""));
            framesFromFile(f, workDir, w);
            w.meta = "Video file, " + String.format(Locale.US, "%.1f s", w.durationMs / 1000.0) + ", " + w.width + "x" + w.height + ", " + w.frames.size() + " keyframes extracted.";
            return w;
        }
        String url = input.trim();
        StringBuilder meta = new StringBuilder();
        String thumb = null;
        if (YOUTUBE.equals(w.kind) || TIKTOK.equals(w.kind) || VIMEO.equals(w.kind)) {
            String oe = YOUTUBE.equals(w.kind) ? "https://www.youtube.com/oembed?format=json&url=" : TIKTOK.equals(w.kind) ? "https://www.tiktok.com/oembed?url=" : "https://vimeo.com/api/oembed.json?url=";
            try {
                JSONObject o = new JSONObject(new String(get(oe + URLEncoder.encode(url, "UTF-8")), "UTF-8"));
                meta.append("Title: ").append(o.optString("title")).append("\nAuthor: ").append(o.optString("author_name")).append("\n");
                thumb = o.optString("thumbnail_url", null);
            } catch (Exception e) { w.notes += "oEmbed unavailable (" + e.getMessage() + "). "; }
        }
        try {
            String html = new String(get(url), "UTF-8");
            String t = meta(html, "og:title"), d = meta(html, "og:description"), im = meta(html, "og:image"), vid = meta(html, "og:video");
            if (t.isEmpty()) { Matcher m = Pattern.compile("<title[^>]*>([^<]*)</title>", Pattern.CASE_INSENSITIVE).matcher(html); if (m.find()) t = m.group(1).trim(); }
            if (!t.isEmpty()) meta.append("Page title: ").append(t).append("\n");
            if (!d.isEmpty()) meta.append("Description: ").append(d).append("\n");
            if ((thumb == null || thumb.isEmpty()) && !im.isEmpty()) thumb = im;
            if (vid.startsWith("http") && vid.toLowerCase(Locale.ROOT).contains(".mp4")) {
                try {
                    File f = new File(workDir, "og.mp4");
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(get(vid)); }
                    framesFromFile(f, workDir, w);
                } catch (Exception ignored) { }
            }
        } catch (Exception e) { w.notes += "Page couldn't be read (" + e.getMessage() + "). "; }
        if (YOUTUBE.equals(w.kind)) {
            String id = youtubeId(url);
            if (id != null) {
                if (thumb == null || thumb.isEmpty()) thumb = "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg";
                try {
                    String list = new String(get("https://www.youtube.com/api/timedtext?type=list&v=" + id), "UTF-8");
                    Matcher lm = Pattern.compile("lang_code=\"([^\"]+)\"").matcher(list);
                    String lang = lm.find() ? lm.group(1) : "en";
                    String caps = captionText(new String(get("https://www.youtube.com/api/timedtext?v=" + id + "&lang=" + lang), "UTF-8"));
                    if (caps.length() > 20) meta.append("Captions: ").append(caps.length() > 3000 ? caps.substring(0, 3000) : caps).append("\n");
                    else w.notes += "No captions available. ";
                } catch (Exception e) { w.notes += "Captions unavailable. "; }
                // Storyboard-like stills YouTube publishes for every video.
                for (String s : new String[]{"1", "2", "3"}) {
                    try { Bitmap b = decode(get("https://i.ytimg.com/vi/" + id + "/" + s + ".jpg")); if (b != null && b.getWidth() > 120) w.frames.add(dataUrl(b)); } catch (Exception ignored) { }
                }
            }
        }
        if (thumb != null && thumb.startsWith("http")) {
            try { Bitmap b = decode(get(thumb)); if (b != null) { w.frames.add(0, dataUrl(b)); File f = new File(workDir, "thumb.jpg"); try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 85, o); } w.frameFiles.add(f); } } catch (Exception ignored) { }
        }
        w.meta = meta.toString().trim();
        if (w.frames.isEmpty() && w.meta.isEmpty()) throw new Exception("That link didn't expose any frames, thumbnail or description. Download the video and share the file instead.");
        if (w.frames.size() <= 1 && !LOCAL.equals(w.kind)) w.notes += "Only the thumbnail/preview images were available from this " + w.kind + " link, not the full video frames. ";
        return w;
    }

    static final String SYS = "You are a film director and animation analyst. Study the frames and metadata of a video and write a shot-by-shot breakdown "
            + "for remaking a very similar video with text-to-image stills, camera moves and a voiceover. Return ONLY JSON: {\"title\",\"style\" (short description of the visual/animation style), "
            + "\"palette\",\"pacing\",\"aspect\" (9:16|16:9|1:1), \"narration\" (full voiceover script), \"shots\":[{\"prompt\" (detailed image prompt recreating that shot: subject, framing, camera, lighting, colors), "
            + "\"camera\" (push_in|pan|ken_burns|static), \"duration\" (seconds 2-6), \"vo\" (voiceover line for this shot), \"title\" (on-screen text or empty)}]}. Use 4 to 8 shots. "
            + "Describe only what the frames and metadata show; say in \"style\" if only limited frames were available.";

    static String analyze(AiClient ai, Watched w) throws Exception {
        String q = "Source type: " + w.kind + "\n" + w.meta + (w.notes.isEmpty() ? "" : "\nNotes: " + w.notes) + "\nFrames attached in time order: " + w.frames.size();
        String r = w.frames.isEmpty() ? ai.complete(SYS, q) : ai.visionMulti(SYS, w.frames, q, "low");
        w.breakdown = r == null ? "" : r;
        return w.breakdown;
    }

    static JSONObject parseBreakdown(String text) throws Exception {
        JSONObject o = new JSONObject(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1));
        if (o.optJSONArray("shots") == null || o.optJSONArray("shots").length() == 0) throw new Exception("The breakdown has no shots.");
        return o;
    }

    /** Converts a breakdown into Creative Studio shots (ai_image with camera moves). */
    static JSONArray toStudioShots(JSONObject breakdown, String styleSuffixPromptPrefix) throws Exception {
        JSONArray out = new JSONArray();
        JSONArray sh = breakdown.getJSONArray("shots");
        for (int i = 0; i < sh.length(); i++) {
            JSONObject s = sh.getJSONObject(i);
            JSONObject o = new JSONObject().put("kind", "ai_image").put("prompt", s.optString("prompt"))
                    .put("duration", Math.max(2, Math.min(6, s.optDouble("duration", 4)))).put("move", s.optString("camera", "ken_burns"))
                    .put("vo", s.optString("vo")).put("transition", "fade");
            String t = s.optString("title");
            if (!t.isEmpty()) o.put("title", new JSONObject().put("text", t).put("style", "cinematic"));
            out.put(o);
        }
        return out;
    }
}
