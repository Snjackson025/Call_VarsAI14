package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Small HTTPS client for the store APIs: JSON or form bodies, any method (PATCH included), clear errors. */
final class StoreHttp {
    private StoreHttp() {}

    static final class Resp {
        int code;
        String body = "";
        Map<String, java.util.List<String>> headers;

        JSONObject obj() throws Exception { return body.trim().isEmpty() ? new JSONObject() : new JSONObject(body); }
        JSONArray arr() throws Exception { return new JSONArray(body); }
        String header(String name) {
            if (headers == null) return null;
            for (Map.Entry<String, java.util.List<String>> e : headers.entrySet())
                if (e.getKey() != null && e.getKey().equalsIgnoreCase(name) && !e.getValue().isEmpty()) return e.getValue().get(0);
            return null;
        }
    }

    static Map<String, String> h(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    static String form(String... kv) {
        StringBuilder sb = new StringBuilder();
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) {
                if (kv[i + 1] == null) continue;
                if (sb.length() > 0) sb.append('&');
                sb.append(URLEncoder.encode(kv[i], "UTF-8")).append('=').append(URLEncoder.encode(kv[i + 1], "UTF-8"));
            }
        } catch (Exception ignored) { }
        return sb.toString();
    }

    static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    /** Sends a request; throws with the platform's own error text on HTTP 400+. */
    static Resp call(String method, String url, Map<String, String> headers, String body, String contentType) throws Exception {
        Resp r = raw(method, url, headers, body, contentType);
        if (r.code >= 400) throw new Exception("HTTP " + r.code + " from " + host(url) + ": " + Ui.clip(r.body.replaceAll("\\s+", " "), 400));
        return r;
    }

    static Resp json(String method, String url, Map<String, String> headers, Object body) throws Exception {
        return call(method, url, headers, body == null ? null : body.toString(), "application/json");
    }

    static Resp get(String url, Map<String, String> headers) throws Exception { return call("GET", url, headers, null, null); }

    static Resp raw(String method, String url, Map<String, String> headers, String body, String contentType) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(45000);
        setMethod(c, method);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "CallVarsAI14-StoreAgent/4.0 (Android)");
        if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        if (body != null) {
            c.setDoOutput(true);
            if (contentType != null) c.setRequestProperty("Content-Type", contentType);
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        }
        Resp r = new Resp();
        r.code = c.getResponseCode();
        r.headers = c.getHeaderFields();
        InputStream in = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in != null) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            r.body = bo.toString("UTF-8");
        }
        c.disconnect();
        return r;
    }

    /** Android's HttpURLConnection accepts PATCH; fall back to the field plus an override header just in case. */
    private static void setMethod(HttpURLConnection c, String method) throws Exception {
        try {
            c.setRequestMethod(method);
        } catch (java.net.ProtocolException e) {
            try {
                java.lang.reflect.Field f = HttpURLConnection.class.getDeclaredField("method");
                f.setAccessible(true);
                f.set(c, method);
            } catch (Exception ignored) {
                c.setRequestMethod("POST");
                c.setRequestProperty("X-HTTP-Method-Override", method);
            }
        }
    }

    static String host(String url) {
        try { return new URL(url).getHost(); } catch (Exception e) { return url; }
    }

    static String basic(String user, String pass) {
        return "Basic " + android.util.Base64.encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);
    }

    static long time(String iso) {
        if (iso == null || iso.isEmpty() || "null".equals(iso)) return 0;
        try { return java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        try { return java.time.Instant.parse(iso).toEpochMilli(); } catch (Exception ignored) { }
        try { return java.time.LocalDateTime.parse(iso.replace(' ', 'T')).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        try { return java.time.ZonedDateTime.parse(iso, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        return 0;
    }

    static String iso(long ms) { return java.time.Instant.ofEpochMilli(ms).toString(); }

    static String stripHtml(String s) {
        return s == null ? "" : s.replaceAll("(?s)<[^>]*>", " ").replace("&nbsp;", " ").replace("&amp;", "&").replaceAll("[ \\t]+", " ").trim();
    }

    static double num(Object o) {
        if (o == null) return 0;
        if (o instanceof Number) return ((Number) o).doubleValue();
        try { return Double.parseDouble(String.valueOf(o)); } catch (Exception e) { return 0; }
    }
}
