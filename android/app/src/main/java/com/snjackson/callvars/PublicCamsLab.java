package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v4.9.29 Pack 3: Public Live Cams. Legal public webcams (Windy Webcams API, optional key) and user-added legal public
 * camera URLs (.m3u8 / MJPEG / JPEG snapshots). Public feeds only, never private or unauthorized CCTV.
 */
final class PublicCamsLab {
    private PublicCamsLab() {}

    static final String NOTE = "Legal public feeds only: public webcams and public DOT traffic cameras. Never private or unauthorized CCTV.";

    static final class Cam {
        String title = "", place = "", image = "", page = "", player = "", status = "";
    }

    static String readAll(InputStream in, int max) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384]; int n;
        while (in != null && (n = in.read(buf)) > 0 && b.size() < max) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }

    static String getText(String url, String windyKey) throws Exception {
        HttpURLConnection c = Net.open(url);
        c.setConnectTimeout(15000); c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent", "CallVarsAI214 (public webcam viewer)");
        if (windyKey != null && !windyKey.isEmpty()) c.setRequestProperty("x-windy-api-key", windyKey);
        int code = c.getResponseCode();
        String body = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream(), 3_000_000);
        c.disconnect();
        if (code != 200) throw new Exception("HTTP " + code + (code == 401 || code == 403 ? " (check the Windy Webcams API key)" : "") + (body.isEmpty() ? "" : ": " + body.substring(0, Math.min(160, body.length()))));
        return body;
    }

    /** Geocode a city with OpenStreetMap Nominatim. Returns {lat, lon, display}. */
    static String[] geocode(String place) throws Exception {
        String json = getText("https://nominatim.openstreetmap.org/search?format=json&limit=1&q=" + URLEncoder.encode(place, "UTF-8"), null);
        JSONArray a = new JSONArray(json);
        if (a.length() == 0) throw new Exception("Could not find \"" + place + "\" on the map.");
        JSONObject o = a.getJSONObject(0);
        return new String[]{o.getString("lat"), o.getString("lon"), o.optString("display_name", place)};
    }

    static String windyUrl(double lat, double lon, int radiusKm) {
        return String.format(Locale.US, "https://api.windy.com/webcams/api/v3/webcams?nearby=%.4f,%.4f,%d&limit=12&include=images,location,urls,player", lat, lon, radiusKm);
    }

    static List<Cam> parseWindy(String json) throws Exception {
        List<Cam> out = new ArrayList<>();
        JSONObject root = new JSONObject(json);
        JSONArray arr = root.optJSONArray("webcams");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Cam c = new Cam();
            c.title = o.optString("title", "Webcam");
            c.status = o.optString("status", "");
            JSONObject loc = o.optJSONObject("location");
            if (loc != null) c.place = (loc.optString("city", "") + (loc.optString("city", "").isEmpty() ? "" : ", ") + loc.optString("country", "")).trim();
            JSONObject img = o.optJSONObject("images");
            if (img != null) {
                JSONObject cur = img.optJSONObject("current");
                if (cur != null) c.image = cur.optString("preview", cur.optString("thumbnail", ""));
            }
            JSONObject urls = o.optJSONObject("urls");
            if (urls != null) c.page = urls.optString("detail", "");
            JSONObject pl = o.optJSONObject("player");
            if (pl != null) c.player = pl.optString("live", pl.optString("day", ""));
            out.add(c);
        }
        return out;
    }

    static List<Cam> searchWindy(String key, String place, String[] resolved) throws Exception {
        if (key == null || key.trim().isEmpty()) throw new Exception("Add your Windy Webcams API key (free at api.windy.com) in My Keys & Health, or in the box above.");
        String[] g = geocode(place);
        if (resolved != null) { resolved[0] = g[2]; }
        return parseWindy(getText(windyUrl(Double.parseDouble(g[0]), Double.parseDouble(g[1]), 50), key.trim()));
    }

    // ---------------- user-added public cams ----------------

    static File file(File ws) { File d = new File(ws, "cams"); d.mkdirs(); return new File(d, "public-cams.json"); }

    static JSONArray load(File ws) {
        try { File f = file(ws); if (f.exists()) return new JSONArray(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); } catch (Exception ignored) { }
        return new JSONArray();
    }

    static void save(File ws, JSONArray a) throws Exception {
        Files.write(file(ws).toPath(), a.toString(1).getBytes(StandardCharsets.UTF_8));
    }

    static String validateUrl(String url) {
        String u = url == null ? "" : url.trim();
        if (!(u.startsWith("https://") || u.startsWith("http://"))) throw new IllegalArgumentException("Camera URL must start with https:// or http://");
        if (u.length() < 12 || u.contains(" ")) throw new IllegalArgumentException("That camera URL is not valid.");
        return u;
    }

    static String kindOfUrl(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        if (u.contains(".m3u8")) return "HLS video";
        if (u.contains("mjpeg") || u.contains("mjpg") || u.contains("multipart")) return "MJPEG stream";
        return "JPEG snapshot / page";
    }

    static void add(File ws, String name, String url) throws Exception {
        String u = validateUrl(url);
        JSONArray a = load(ws);
        a.put(new JSONObject().put("name", name == null || name.trim().isEmpty() ? u : name.trim()).put("url", u).put("kind", kindOfUrl(u)));
        save(ws, a);
    }

    static void remove(File ws, int index) throws Exception {
        JSONArray a = load(ws);
        JSONArray b = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (i != index) b.put(a.get(i));
        save(ws, b);
    }

    /** Downloads a snapshot (JPEG/PNG) and returns bytes. */
    static byte[] snapshot(String url) throws Exception {
        String u = validateUrl(url);
        String sep = u.contains("?") ? "&" : "?";
        HttpURLConnection c = Net.open(u + sep + "_cv=" + System.currentTimeMillis());
        c.setConnectTimeout(12000); c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "CallVarsAI214 (public webcam viewer)");
        int code = c.getResponseCode();
        if (code != 200) { c.disconnect(); throw new Exception("HTTP " + code); }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0 && b.size() < 8_000_000) b.write(buf, 0, n);
        }
        c.disconnect();
        return b.toByteArray();
    }
}
