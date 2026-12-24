package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.Locale;

/**
 * v4.9.29 Pack 3: SpaceX Public Data Hub. Live calls to the free SpaceX public data API (no API key exists or is needed).
 * If that API is down, falls back to live SpaceX launches from The Space Devs Launch Library 2, clearly labeled.
 */
final class SpaceXLab {
    private SpaceXLab() {}

    static final String LATEST = "https://api.spacexdata.com/v5/launches/latest";
    static final String UPCOMING = "https://api.spacexdata.com/v5/launches/upcoming";
    static final String ROCKETS = "https://api.spacexdata.com/v4/rockets";
    static final String LL_UPCOMING = "https://ll.thespacedevs.com/2.2.0/launch/upcoming/?limit=8&lsp__name=SpaceX&mode=list";
    static final String LL_PREVIOUS = "https://ll.thespacedevs.com/2.2.0/launch/previous/?limit=1&lsp__name=SpaceX&mode=list";
    static final String NOTE = "SpaceX's public data API (api.spacexdata.com) is free and needs NO API key. SpaceX does not issue private developer keys to the public.";

    static final class Resp { int code; String body; }

    static Resp get(String url) throws Exception {
        HttpURLConnection c = Net.open(url);
        c.setConnectTimeout(15000); c.setReadTimeout(25000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "CallVarsAI214");
        Resp r = new Resp();
        r.code = c.getResponseCode();
        InputStream in = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384]; int n;
        while (in != null && (n = in.read(buf)) > 0 && b.size() < 4_000_000) b.write(buf, 0, n);
        r.body = b.toString("UTF-8");
        c.disconnect();
        return r;
    }

    static String okFail(JSONObject o) {
        if (!o.has("success") || o.isNull("success")) return "outcome not listed";
        return o.optBoolean("success") ? "success" : "failure";
    }

    static String launchLine(JSONObject o) {
        StringBuilder b = new StringBuilder();
        b.append(o.optString("name", "(unnamed)"));
        String date = o.optString("date_utc", "");
        if (!date.isEmpty()) b.append("\n   Date (UTC): ").append(date.replace('T', ' ').replace(".000Z", " UTC"));
        if (o.has("flight_number")) b.append("\n   Flight #").append(o.optInt("flight_number"));
        b.append("\n   Result: ").append(o.optBoolean("upcoming", false) ? "upcoming" : okFail(o));
        String details = o.optString("details", "");
        if (!details.isEmpty() && !"null".equals(details)) b.append("\n   ").append(details);
        JSONObject links = o.optJSONObject("links");
        if (links != null) {
            String w = links.optString("webcast", ""), a = links.optString("article", ""), wk = links.optString("wikipedia", "");
            if (!w.isEmpty() && !"null".equals(w)) b.append("\n   Webcast: ").append(w);
            if (!a.isEmpty() && !"null".equals(a)) b.append("\n   Article: ").append(a);
            if (!wk.isEmpty() && !"null".equals(wk)) b.append("\n   Wikipedia: ").append(wk);
        }
        return b.toString();
    }

    static String parseLatest(String json) throws Exception {
        return "LATEST SPACEX LAUNCH (api.spacexdata.com)\n" + launchLine(new JSONObject(json));
    }

    static String parseUpcoming(String json, int max) throws Exception {
        JSONArray arr = new JSONArray(json);
        // sort by date_unix ascending
        java.util.List<JSONObject> list = new java.util.ArrayList<>();
        for (int i = 0; i < arr.length(); i++) list.add(arr.getJSONObject(i));
        list.sort((x, y) -> Long.compare(x.optLong("date_unix", Long.MAX_VALUE), y.optLong("date_unix", Long.MAX_VALUE)));
        StringBuilder b = new StringBuilder("UPCOMING SPACEX LAUNCHES (api.spacexdata.com): " + arr.length() + " listed\n");
        for (int i = 0; i < Math.min(max, list.size()); i++) b.append("\n").append(i + 1).append(". ").append(launchLine(list.get(i))).append("\n");
        return b.toString().trim();
    }

    static String parseRockets(String json) throws Exception {
        JSONArray arr = new JSONArray(json);
        StringBuilder b = new StringBuilder("SPACEX ROCKETS (api.spacexdata.com): " + arr.length() + "\n");
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            b.append("\n").append(o.optString("name")).append(o.optBoolean("active") ? " (active)" : " (retired)");
            b.append("\n   First flight: ").append(o.optString("first_flight", "-"));
            b.append(String.format(Locale.US, "\n   Height: %.1f m   Mass: %,d kg   Stages: %d", o.optDouble("height", new JSONObject().optDouble("meters")), o.optJSONObject("mass") == null ? 0 : o.optJSONObject("mass").optLong("kg"), o.optInt("stages")));
            if (o.has("success_rate_pct")) b.append("   Success rate: ").append(o.optInt("success_rate_pct")).append("%");
            String d = o.optString("description", "");
            if (!d.isEmpty()) b.append("\n   ").append(d);
            b.append("\n");
        }
        return b.toString().trim();
    }

    static String llLine(JSONObject o) {
        StringBuilder b = new StringBuilder(o.optString("name", "(unnamed)"));
        String net = o.optString("net", "");
        if (!net.isEmpty()) b.append("\n   NET (UTC): ").append(net.replace('T', ' ').replace("Z", " UTC"));
        JSONObject st = o.optJSONObject("status");
        if (st != null) b.append("\n   Status: ").append(st.optString("name"));
        String rocket = o.optString("rocket__configuration__full_name", "");
        if (rocket.isEmpty()) {
            JSONObject r = o.optJSONObject("rocket");
            if (r != null && r.optJSONObject("configuration") != null) rocket = r.optJSONObject("configuration").optString("full_name");
        }
        if (!rocket.isEmpty()) b.append("\n   Rocket: ").append(rocket);
        String pad = o.optString("location", "");
        if (pad.isEmpty() && o.optJSONObject("pad") != null) pad = o.optJSONObject("pad").optString("name");
        if (!pad.isEmpty()) b.append("\n   Pad: ").append(pad);
        return b.toString();
    }

    static String parseLaunchLibrary(String json, String heading) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONArray res = root.optJSONArray("results");
        StringBuilder b = new StringBuilder(heading).append(" (The Space Devs Launch Library 2, live)\n");
        if (res == null || res.length() == 0) return b.append("No launches listed.").toString();
        for (int i = 0; i < res.length(); i++) b.append("\n").append(i + 1).append(". ").append(llLine(res.getJSONObject(i))).append("\n");
        return b.toString().trim();
    }

    /** kind: latest, upcoming, rockets. Tries SpaceX's API first, then Launch Library 2 for launches. */
    static String load(String kind) {
        String url = "rockets".equals(kind) ? ROCKETS : "upcoming".equals(kind) ? UPCOMING : LATEST;
        String problem;
        try {
            Resp r = get(url);
            if (r.code == 200) {
                if ("rockets".equals(kind)) return parseRockets(r.body);
                if ("upcoming".equals(kind)) return parseUpcoming(r.body, 8);
                return parseLatest(r.body);
            }
            problem = "HTTP " + r.code;
        } catch (Exception e) { problem = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }
        String head = "api.spacexdata.com did not answer (" + problem + "). ";
        if ("rockets".equals(kind)) return head + "Rocket list is only on that API. Try again later.\n\n" + NOTE;
        try {
            Resp r = get("upcoming".equals(kind) ? LL_UPCOMING : LL_PREVIOUS);
            if (r.code != 200) return head + "Fallback Launch Library 2 returned HTTP " + r.code + ".\n\n" + NOTE;
            return head + "Showing live SpaceX launch data from the fallback source instead.\n\n"
                    + parseLaunchLibrary(r.body, "upcoming".equals(kind) ? "UPCOMING SPACEX LAUNCHES" : "MOST RECENT SPACEX LAUNCH") + "\n\n" + NOTE;
        } catch (Exception e) { return head + "Fallback Launch Library 2 failed: " + e.getMessage() + "\n\n" + NOTE; }
    }
}
