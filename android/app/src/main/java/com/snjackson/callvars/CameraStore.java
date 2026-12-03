package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 3.8: the user's security cameras. Names, stream addresses (without credentials) and watch settings live in the
 * app's normal settings; each camera's user name and password live only in {@link SecureStore} (Android Keystore,
 * never in backups or the export .zip).
 */
final class CameraStore {
    static final String KIND_RTSP = "rtsp", KIND_ONVIF = "onvif", KIND_WYZE = "wyze", KIND_WYZE_BRIDGE = "wyze_bridge";
    private static final String KEY = "cameras_v1";

    static final class Cam {
        String id = UUID.randomUUID().toString().substring(0, 8);
        String name = "Camera";
        /** rtsp:// or rtsps:// address with no user name or password in it. */
        String url = "";
        String kind = KIND_RTSP;
        /** Force RTP over TCP (helps when the picture stays black or freezes, or through some routers and bridges). */
        boolean tcp;
        /** What AI watch looks for; empty means people, packages, fire or smoke, and vehicles. */
        String watchFor = "";
        int intervalSec = 10;
        boolean changesOnly = true;

        JSONObject json() throws Exception {
            return new JSONObject().put("id", id).put("name", name).put("url", url).put("kind", kind).put("tcp", tcp)
                    .put("watchFor", watchFor).put("intervalSec", intervalSec).put("changesOnly", changesOnly);
        }

        static Cam of(JSONObject o) {
            Cam c = new Cam();
            c.id = o.optString("id", c.id);
            c.name = o.optString("name", c.name);
            c.url = o.optString("url", "");
            c.kind = o.optString("kind", KIND_RTSP);
            c.tcp = o.optBoolean("tcp", false);
            c.watchFor = o.optString("watchFor", "");
            c.intervalSec = Math.max(3, o.optInt("intervalSec", 10));
            c.changesOnly = o.optBoolean("changesOnly", true);
            return c;
        }

        String kindLabel() {
            switch (kind) {
                case KIND_ONVIF: return "ONVIF";
                case KIND_WYZE: return "Wyze (camera RTSP)";
                case KIND_WYZE_BRIDGE: return "Wyze (bridge)";
                default: return "RTSP";
            }
        }
    }

    private final Context c;
    private final SharedPreferences prefs;

    CameraStore(Context c, SharedPreferences prefs) {
        this.c = c.getApplicationContext();
        this.prefs = prefs;
    }

    synchronized List<Cam> all() {
        List<Cam> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) out.add(Cam.of(arr.getJSONObject(i)));
        } catch (Exception ignored) {
        }
        return out;
    }

    private void write(List<Cam> cams) {
        JSONArray arr = new JSONArray();
        try {
            for (Cam x : cams) arr.put(x.json());
        } catch (Exception ignored) {
        }
        prefs.edit().putString(KEY, arr.toString()).apply();
    }

    /** Adds or replaces a camera. A user name or password typed inside the URL is moved to secure storage. */
    synchronized void put(Cam cam, String user, String pass) {
        String[] split = splitCredentials(cam.url);
        cam.url = split[0];
        if ((user == null || user.isEmpty()) && !split[1].isEmpty()) user = split[1];
        if ((pass == null || pass.isEmpty()) && !split[2].isEmpty()) pass = split[2];
        SecureStore.get(c).edit().putString("cam_user_" + cam.id, user == null ? "" : user.trim())
                .putString("cam_pass_" + cam.id, pass == null ? "" : pass).apply();
        List<Cam> cams = all();
        boolean replaced = false;
        for (int i = 0; i < cams.size(); i++) if (cams.get(i).id.equals(cam.id)) { cams.set(i, cam); replaced = true; }
        if (!replaced) cams.add(cam);
        write(cams);
    }

    /** Saves watch settings only (credentials untouched). */
    synchronized void update(Cam cam) {
        List<Cam> cams = all();
        for (int i = 0; i < cams.size(); i++) if (cams.get(i).id.equals(cam.id)) cams.set(i, cam);
        write(cams);
    }

    synchronized void remove(Cam cam) {
        List<Cam> cams = all();
        for (int i = cams.size() - 1; i >= 0; i--) if (cams.get(i).id.equals(cam.id)) cams.remove(i);
        write(cams);
        SecureStore.get(c).edit().remove("cam_user_" + cam.id).remove("cam_pass_" + cam.id).apply();
    }

    String user(Cam cam) { return SecureStore.get(c).getString("cam_user_" + cam.id, ""); }

    String pass(Cam cam) { return SecureStore.get(c).getString("cam_pass_" + cam.id, ""); }

    /** The address the player opens: the stored URL with the credentials put back in (never saved like this). */
    String playUri(Cam cam) {
        String u = user(cam), p = pass(cam);
        if (u.isEmpty() && p.isEmpty()) return cam.url;
        int s = cam.url.indexOf("://");
        if (s < 0) return cam.url;
        return cam.url.substring(0, s + 3) + Uri.encode(u) + (p.isEmpty() ? "" : ":" + Uri.encode(p)) + "@" + cam.url.substring(s + 3);
    }

    /** Finds a camera by what the user called it ("the front door", "garage cam"); null when none matches. */
    Cam find(String spoken) {
        List<Cam> cams = all();
        if (cams.isEmpty()) return null;
        String q = norm(spoken);
        if (q.isEmpty()) return cams.size() == 1 ? cams.get(0) : null;
        for (Cam x : cams) if (norm(x.name).equals(q)) return x;
        for (Cam x : cams) if (norm(x.name).contains(q) || q.contains(norm(x.name))) return x;
        // Word overlap: "back yard" vs "Backyard camera".
        Cam best = null;
        int bestScore = 0;
        for (Cam x : cams) {
            int score = 0;
            String n = norm(x.name).replace(" ", "");
            for (String w : q.split(" ")) if (w.length() > 2 && n.contains(w)) score += w.length();
            if (score > bestScore) { bestScore = score; best = x; }
        }
        return best;
    }

    static String norm(String s) {
        if (s == null) return "";
        String t = " " + s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ") + " ";
        t = t.replaceAll(" (the|my|cam|camera|cameras|security|feed) ", " ").replaceAll(" (the|my|cam|camera|cameras|security|feed) ", " ");
        return t.trim().replaceAll("\\s+", " ");
    }

    /** {clean url, user, password} from a URL that may contain user:password@. */
    static String[] splitCredentials(String url) {
        String u = url == null ? "" : url.trim();
        int s = u.indexOf("://");
        if (s < 0) return new String[]{u, "", ""};
        int slash = u.indexOf('/', s + 3);
        String authority = slash < 0 ? u.substring(s + 3) : u.substring(s + 3, slash);
        int at = authority.lastIndexOf('@');
        if (at < 0) return new String[]{u, "", ""};
        String info = authority.substring(0, at);
        String rest = authority.substring(at + 1) + (slash < 0 ? "" : u.substring(slash));
        int colon = info.indexOf(':');
        String user = Uri.decode(colon < 0 ? info : info.substring(0, colon));
        String pass = colon < 0 ? "" : Uri.decode(info.substring(colon + 1));
        return new String[]{u.substring(0, s + 3) + rest, user, pass};
    }

    /** docker-wyze-bridge serves each camera at rtsp://host:8554/camera-name (lowercase, spaces become "-"). */
    static String wyzeBridgeUrl(String bridge, String cameraName) {
        String host = bridge == null ? "" : bridge.trim().replaceFirst("^[a-zA-Z]+://", "");
        int slash = host.indexOf('/');
        if (slash >= 0) host = host.substring(0, slash);
        if (!host.matches(".*:\\d+$")) host = host + ":8554";
        String path = cameraName == null ? "" : cameraName.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "-");
        return "rtsp://" + host + "/" + Uri.encode(path, "-_.");
    }

    static boolean validUrl(String url) {
        String u = url == null ? "" : url.trim().toLowerCase(Locale.ROOT);
        return (u.startsWith("rtsp://") || u.startsWith("rtsps://")) && u.length() > 10;
    }
}
