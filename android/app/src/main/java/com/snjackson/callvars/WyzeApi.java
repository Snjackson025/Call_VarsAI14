package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 3.9 Wyze account access: the same sign-in the open-source docker-wyze-bridge and wyze-sdk use, with the user's own
 * API Key ID and API Key from Wyze's developer console (developer-api-console.wyze.com). Lists the account's cameras and
 * their recent events (thumbnails and clips). Unofficial: Wyze can change it at any time.
 *
 * Everything sensitive (email, the hashed password, the API key, tokens) lives only in {@link SecureStore}
 * (EncryptedSharedPreferences); the plain password is never stored, and nothing here is logged.
 */
final class WyzeApi {
    private static final String AUTH_URL = "https://auth-prod.api.wyze.com/api/user/login";
    private static final String API = "https://api.wyzecam.com/app";
    private static final String APP_VERSION = "3.1.6.1", IOS_VERSION = "17.1.1";
    private static final String SC = "9f275790cab94a72bd206c8876429f3c", SV = "e1fe392906d54888a9b99b88de4162d7",
            SV_EVENTS = "782ced6909a44d92a1f70d582bbe88be";

    /** Sign-in failures, with a plain explanation for the user. */
    static final class WyzeError extends Exception {
        final String kind;   // "mfa", "api_key", "password", "rate", "expired", "network", "other"
        WyzeError(String kind, String msg) { super(msg); this.kind = kind; }
    }

    static final class Camera {
        String name, model, mac, firmware, thumbnail, ip;
        boolean online;

        String modelLabel() { return Wyze.modelName(model); }
    }

    static final class Event {
        String mac, id, image, video;
        long time;
        int value;
        List<Integer> tags = new ArrayList<>();
    }

    private final Context c;

    WyzeApi(Context c) { this.c = c.getApplicationContext(); }

    private SharedPreferences secure() { return SecureStore.get(c); }

    boolean signedIn() { return !secure().getString("wyze_access", "").isEmpty(); }

    String email() { return secure().getString("wyze_email", ""); }

    void signOut() {
        secure().edit().remove("wyze_access").remove("wyze_refresh").remove("wyze_user").remove("wyze_pw_hash")
                .remove("wyze_key_id").remove("wyze_api_key").remove("wyze_email").apply();
    }

    private String phoneId() {
        String id = secure().getString("wyze_phone_id", "");
        if (id.isEmpty()) { id = UUID.randomUUID().toString(); secure().edit().putString("wyze_phone_id", id).apply(); }
        return id;
    }

    /** Wyze's password hash: MD5 three times (hex). */
    static String tripleMd5(String password) throws Exception {
        String s = password;
        for (int i = 0; i < 3; i++) {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes(StandardCharsets.US_ASCII.newEncoder().canEncode(s) ? StandardCharsets.US_ASCII : StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b));
            s = sb.toString();
        }
        return s;
    }

    /** Signs in and keeps the tokens. Call off the main thread. */
    void signIn(String email, String password, String keyId, String apiKey) throws Exception {
        String hash = tripleMd5(password);
        login(email.trim(), hash, keyId.trim(), apiKey.trim());
        secure().edit().putString("wyze_email", email.trim()).putString("wyze_pw_hash", hash)
                .putString("wyze_key_id", keyId.trim()).putString("wyze_api_key", apiKey.trim()).apply();
    }

    private void login(String email, String hash, String keyId, String apiKey) throws Exception {
        if (keyId.isEmpty() || apiKey.isEmpty()) throw new WyzeError("api_key", "The API Key ID and API Key are both needed.");
        JSONObject body = new JSONObject().put("email", email).put("password", hash);
        HttpURLConnection h = open(AUTH_URL);
        h.setRequestProperty("apikey", apiKey);
        h.setRequestProperty("keyid", keyId);
        h.setRequestProperty("user-agent", "CallVarsAI14/3.9");
        JSONObject r = send(h, body);
        String access = r.optString("access_token", "");
        if (access.isEmpty()) {
            JSONArray mfa = r.optJSONArray("mfa_options");
            if (mfa != null && mfa.length() > 0)
                throw new WyzeError("mfa", "Wyze asked for a two-step verification code (" + mfa.join(", ").replace("\"", "") + ").");
            throw new WyzeError("other", "Wyze didn't return a sign-in token" + describe(r));
        }
        secure().edit().putString("wyze_access", access).putString("wyze_refresh", r.optString("refresh_token", ""))
                .putString("wyze_user", r.optString("user_id", "")).apply();
    }

    private void refresh() throws Exception {
        String rt = secure().getString("wyze_refresh", "");
        if (!rt.isEmpty()) {
            try {
                JSONObject p = payload(SV).put("refresh_token", rt);
                JSONObject r = data(send(appHeaders(open(API + "/user/refresh_token")), p));
                String access = r.optString("access_token", "");
                if (!access.isEmpty()) {
                    secure().edit().putString("wyze_access", access).putString("wyze_refresh", r.optString("refresh_token", rt)).apply();
                    return;
                }
            } catch (WyzeError e) {
                if ("rate".equals(e.kind) || "network".equals(e.kind)) throw e;
            }
        }
        String hash = secure().getString("wyze_pw_hash", "");
        if (hash.isEmpty()) throw new WyzeError("expired", "The Wyze sign-in expired. Sign in again.");
        login(email(), hash, secure().getString("wyze_key_id", ""), secure().getString("wyze_api_key", ""));
    }

    /** Calls an app API, refreshing the token once if it expired. */
    private JSONObject call(String path, JSONObject extra, String sv) throws Exception {
        if (!signedIn()) throw new WyzeError("expired", "Not signed in to Wyze.");
        for (int attempt = 0; attempt < 2; attempt++) {
            JSONObject p = payload(sv);
            if (extra != null) for (java.util.Iterator<String> it = extra.keys(); it.hasNext(); ) { String k = it.next(); p.put(k, extra.get(k)); }
            try {
                return data(send(appHeaders(open(API + path)), p));
            } catch (WyzeError e) {
                if (!"expired".equals(e.kind) || attempt > 0) throw e;
                refresh();
            }
        }
        throw new WyzeError("other", "Wyze didn't answer.");
    }

    List<Camera> cameras() throws Exception {
        JSONObject d = call("/v2/home_page/get_object_list", null, SV);
        List<Camera> out = new ArrayList<>();
        JSONArray list = d.optJSONArray("device_list");
        if (list == null) return out;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.getJSONObject(i);
            if (!"Camera".equals(o.optString("product_type"))) continue;
            JSONObject params = o.optJSONObject("device_params");
            Camera cam = new Camera();
            cam.name = o.optString("nickname", "Wyze camera");
            cam.model = o.optString("product_model", "");
            cam.mac = o.optString("mac", "");
            cam.firmware = o.optString("firmware_ver", "");
            int conn = o.has("conn_state") ? o.optInt("conn_state", 0) : params != null ? params.optInt("conn_state", 0) : 0;
            cam.online = conn == 1;
            if (params != null) {
                JSONObject th = params.optJSONObject("camera_thumbnails");
                if (th != null) cam.thumbnail = th.optString("thumbnails_url", "");
                cam.ip = params.optString("ip", "");
            }
            if (!cam.mac.isEmpty()) out.add(cam);
        }
        return out;
    }

    /** Recent events (motion, person and the rest) for the given cameras, newest first. */
    List<Event> events(List<String> macs, int hours, int count) throws Exception {
        long end = System.currentTimeMillis(), begin = end - hours * 3600_000L;
        JSONObject extra = new JSONObject()
                .put("device_mac_list", new JSONArray(macs))
                .put("event_value_list", new JSONArray())
                .put("event_tag_list", new JSONArray())
                .put("event_type", "1")
                .put("begin_time", begin).put("end_time", end)
                .put("count", Math.max(1, Math.min(20, count))).put("order_by", 2);
        JSONObject d = call("/v2/device/get_event_list", extra, SV_EVENTS);
        List<Event> out = new ArrayList<>();
        JSONArray list = d.optJSONArray("event_list");
        if (list == null) return out;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.getJSONObject(i);
            Event e = new Event();
            e.mac = o.optString("device_mac", "");
            e.id = o.optString("event_id", "");
            e.time = o.optLong("event_ts", 0);
            e.value = o.optInt("event_value", 0);
            JSONArray tags = o.optJSONArray("tag_list");
            if (tags != null) for (int k = 0; k < tags.length(); k++) e.tags.add(tags.optInt(k));
            JSONArray files = o.optJSONArray("file_list");
            if (files != null) for (int k = 0; k < files.length(); k++) {
                JSONObject f = files.getJSONObject(k);
                String url = f.optString("url", "");
                if (url.isEmpty()) continue;
                if (f.optInt("type", 0) == 2) { if (e.video == null) e.video = url; }
                else if (e.image == null) e.image = url;
            }
            out.add(e);
        }
        return out;
    }

    // ---------- HTTP ----------

    private JSONObject payload(String sv) throws Exception {
        return new JSONObject().put("sc", SC).put("sv", sv)
                .put("app_ver", "com.hualai.WyzeCam___" + APP_VERSION).put("app_version", APP_VERSION)
                .put("app_name", "com.hualai.WyzeCam").put("phone_system_type", 1)
                .put("ts", System.currentTimeMillis())
                .put("access_token", secure().getString("wyze_access", ""))
                .put("phone_id", phoneId());
    }

    private static HttpURLConnection appHeaders(HttpURLConnection h) {
        h.setRequestProperty("user-agent", "Wyze/" + APP_VERSION + " (iPhone; iOS " + IOS_VERSION + "; Scale/3.00)");
        h.setRequestProperty("appversion", APP_VERSION);
        h.setRequestProperty("env", "prod");
        return h;
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "application/json");
        return h;
    }

    private static JSONObject send(HttpURLConnection h, JSONObject body) throws Exception {
        int code;
        String text;
        try {
            try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
            }
            text = out.toString("UTF-8");
        } catch (java.io.IOException e) {
            throw new WyzeError("network", "Couldn't reach Wyze (" + e.getClass().getSimpleName() + ").");
        }
        if (code == 429 || "0".equals(h.getHeaderField("X-RateLimit-Remaining")))
            throw new WyzeError("rate", "Wyze is limiting requests right now. Try again in a few minutes.");
        JSONObject r;
        try { r = new JSONObject(text); } catch (Exception e) { throw new WyzeError("other", "Wyze answered HTTP " + code + "."); }
        String rc = r.has("code") ? r.optString("code") : r.has("errorCode") ? r.optString("errorCode") : "0";
        String desc = (r.optString("msg", "") + " " + r.optString("description", "")).trim();
        String low = desc.toLowerCase(Locale.ROOT);
        if ("2001".equals(rc) || low.contains("accesstokenerror") || low.contains("access token")) throw new WyzeError("expired", "The Wyze sign-in expired.");
        if (low.contains("apikey") || low.contains("api key") || low.contains("keyid") || low.contains("key id"))
            throw new WyzeError("api_key", "Wyze didn't accept the API Key ID / API Key" + (desc.isEmpty() ? "." : ": " + desc));
        if (low.contains("password") || low.contains("username") || "1000".equals(rc))
            throw new WyzeError("password", "Wyze didn't accept the email or password" + (desc.isEmpty() ? "." : ": " + desc));
        if (!"0".equals(rc) && !"1".equals(rc) && !rc.isEmpty())
            throw new WyzeError("other", "Wyze error " + rc + (desc.isEmpty() ? "." : ": " + desc));
        if (code >= 400) throw new WyzeError(code == 401 || code == 403 ? "api_key" : "other", "Wyze answered HTTP " + code + (desc.isEmpty() ? "." : ": " + desc));
        return r;
    }

    private static JSONObject data(JSONObject r) {
        JSONObject d = r.optJSONObject("data");
        return d != null ? d : r;
    }

    private static String describe(JSONObject r) {
        String d = (r.optString("msg", "") + " " + r.optString("description", "")).trim();
        return d.isEmpty() ? "." : ": " + d;
    }

    /** Downloads a thumbnail or picture (signed Wyze URL). */
    static byte[] download(String url, int max) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); if (out.size() > max) break; }
            return out.toByteArray();
        }
    }
}
