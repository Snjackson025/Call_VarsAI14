package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * 4.4 Live Studio destinations: one preset per platform with its usual RTMP(S) server, where to get the stream key, and
 * an honest note about who can get one. Server URLs and stream keys are stored only in the encrypted SecureStore
 * (Android Keystore AES-256) and are never logged or shown in full.
 */
final class StudioDestinations {
    static final class Preset {
        final String id, name, defaultUrl, help, link, note;
        Preset(String id, String name, String defaultUrl, String help, String link, String note) {
            this.id = id; this.name = name; this.defaultUrl = defaultUrl; this.help = help; this.link = link; this.note = note;
        }
    }

    static final class Dest {
        final Preset preset;
        String url, key;
        boolean enabled;
        Dest(Preset p) { preset = p; }
        /** The full address the encoder connects to: server URL + "/" + stream key. */
        String target() {
            String u = url == null ? "" : url.trim();
            String k = key == null ? "" : key.trim();
            if (u.isEmpty()) return "";
            if (k.isEmpty()) return u;
            return join(u, k);
        }

        /** Server URL + stream key with exactly one slash between them, and no slash in front of the key. */
        static String join(String url, String key) {
            String u = url == null ? "" : url.trim();
            String k = key == null ? "" : key.trim();
            while (k.startsWith("/")) k = k.substring(1);
            while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
            if (u.isEmpty()) return "";
            return k.isEmpty() ? u : u + "/" + k;
        }
        boolean ready() {
            String u = url == null ? "" : url.trim().toLowerCase(java.util.Locale.ROOT);
            return (u.startsWith("rtmp://") || u.startsWith("rtmps://")) && key != null && !key.trim().isEmpty();
        }
        String maskedKey() {
            String k = key == null ? "" : key.trim();
            if (k.isEmpty()) return "no key yet";
            return k.length() <= 4 ? "\u2022\u2022\u2022\u2022" : "\u2022\u2022\u2022\u2022" + k.substring(k.length() - 4);
        }
    }

    static final Preset[] PRESETS = {
            new Preset("tiktok", "TikTok LIVE", "",
                    "On a computer, open TikTok LIVE Producer (livecenter.tiktok.com/producer), set a title, tap Save & Go LIVE, then copy the Server URL and Stream Key at the bottom.",
                    "https://livecenter.tiktok.com/producer",
                    "Only accounts TikTok gives stream-key access (LIVE access, usually 18+ with 1,000+ followers, plus RTMP access) see these fields. TikTok makes a new key for each LIVE, and keys expire after a few hours."),
            new Preset("instagram", "Instagram Live", "rtmps://live-upload.instagram.com:443/rtmp/",
                    "On instagram.com in a computer browser: Create > Live video, pick a title and audience, then copy the Stream URL and Stream key (Live Producer).",
                    "https://www.instagram.com/",
                    "Professional (creator or business) accounts only, and the key is shown on the web. Paste the exact Stream URL Instagram shows you; it can change."),
            new Preset("facebook", "Facebook Live", "rtmps://live-api-s.facebook.com:443/rtmp/",
                    "Open Facebook Live Producer, choose Streaming software, and copy the Stream key (the server is filled in).",
                    "https://www.facebook.com/live/producer",
                    "Works for profiles and Pages that can go live. Use a persistent key if you go live often."),
            new Preset("x", "X (Twitter)", "",
                    "Open X Live Studio (x.com/i/live-studio) or Media Studio Producer (studio.x.com/producer), create an RTMP source, copy the RTMP (or RTMPS) URL and Stream key, then create the livestream there.",
                    "https://x.com/i/live-studio",
                    "Needs an eligible account (X Premium or Premium+ for streaming software). Free/Basic accounts can only go live from the X app."),
            new Preset("youtube", "YouTube", "rtmp://a.rtmp.youtube.com/live2",
                    "YouTube Studio > Create > Go live > Stream, then copy the Stream key (the Stream URL is filled in).",
                    "https://studio.youtube.com/",
                    "Your channel must have live streaming enabled (the first time can take up to 24 hours)."),
            new Preset("twitch", "Twitch", "rtmp://live.twitch.tv/app",
                    "Twitch Creator Dashboard > Settings > Stream, copy your Primary Stream key.",
                    "https://dashboard.twitch.tv/settings/stream",
                    "Any Twitch account can stream. Never show your key on screen."),
            new Preset("kick", "Kick", "rtmps://fa723fc1b171.global-contribute.live-video.net/app/",
                    "Kick dashboard > Settings > Stream: copy the Stream URL (RTMPS) and Stream key.",
                    "https://kick.com/dashboard/settings/stream",
                    "Kick shows its own RTMPS server URL in the dashboard; paste it exactly."),
            new Preset("tagged", "Tagged (custom)", "",
                    "Tagged Live normally streams only from the Tagged app. If Tagged gives you an RTMP server and key, paste them here.",
                    "https://www.tagged.com/",
                    "If Tagged doesn't give your account a stream key, a third-party app can't stream to it."),
            new Preset("custom", "Custom RTMP / Restream", "rtmp://live.restream.io/live",
                    "Any service that gives you an RTMP or RTMPS server URL and stream key (Restream, Vimeo, Rumble, Trovo, your own server...).",
                    "https://restream.io/",
                    "Tip: to reach more than 3 places, stream once to Restream.io (rtmp://live.restream.io/live + your Restream key) and let it relay."),
    };

    static final int MAX_AT_ONCE = 3;

    private final Context c;
    private final SharedPreferences prefs;

    StudioDestinations(Context c, SharedPreferences prefs) { this.c = c; this.prefs = prefs; }

    static Preset preset(String id) {
        for (Preset p : PRESETS) if (p.id.equals(id)) return p;
        return null;
    }

    Dest load(Preset p) {
        Dest d = new Dest(p);
        SharedPreferences s = SecureStore.get(c);
        d.url = cleanUrl(s.getString("live_url_" + p.id, p.defaultUrl), p.defaultUrl);
        d.key = s.getString("live_key_" + p.id, "");
        d.enabled = prefs.getBoolean("live_on_" + p.id, false);
        return d;
    }

    /** v4.9.9: a blank or non-RTMP saved server falls back to the official default (the stream key is untouched). */
    static String cleanUrl(String saved, String fallback) {
        String u = saved == null ? "" : saved.trim();
        String low = u.toLowerCase(java.util.Locale.ROOT);
        if (u.isEmpty() || !(low.startsWith("rtmp://") || low.startsWith("rtmps://"))) return fallback == null ? "" : fallback;
        return u;
    }

    static String urlKey(String id) { return "live_url_" + id; }
    static String keyKey(String id) { return "live_key_" + id; }

    /** Restores official server URLs, quality and orientation. Keeps every stream key and every non-live setting. */
    static int resetDefaults(Context c, SharedPreferences prefs) {
        SharedPreferences.Editor sec = SecureStore.get(c).edit();
        int n = 0;
        for (Preset p : PRESETS) {
            if (p.defaultUrl.isEmpty()) sec.remove(urlKey(p.id));
            else sec.putString(urlKey(p.id), p.defaultUrl);
            n++;
        }
        sec.apply();
        prefs.edit().putString("live_quality", "720p30").putString("live_orient", "portrait").remove("live_portrait").apply();
        return n;
    }

    /** Restores one platform's official server URL. Keeps its stream key and on/off state. */
    static void resetOne(Context c, Preset p) {
        SharedPreferences.Editor sec = SecureStore.get(c).edit();
        if (p.defaultUrl.isEmpty()) sec.remove(urlKey(p.id));
        else sec.putString(urlKey(p.id), p.defaultUrl);
        sec.apply();
    }

    void save(Dest d) {
        SecureStore.get(c).edit().putString("live_url_" + d.preset.id, d.url == null ? "" : d.url.trim())
                .putString("live_key_" + d.preset.id, d.key == null ? "" : d.key.trim()).apply();
        prefs.edit().putBoolean("live_on_" + d.preset.id, d.enabled).apply();
    }

    void forget(Preset p) {
        SecureStore.get(c).edit().remove("live_url_" + p.id).remove("live_key_" + p.id).apply();
        prefs.edit().putBoolean("live_on_" + p.id, false).apply();
    }

    List<Dest> all() {
        List<Dest> out = new ArrayList<>();
        for (Preset p : PRESETS) out.add(load(p));
        return out;
    }

    /** Destinations turned on with a usable server and key, at most three. */
    List<Dest> active() {
        List<Dest> out = new ArrayList<>();
        for (Dest d : all()) if (d.enabled && d.ready() && out.size() < MAX_AT_ONCE) out.add(d);
        return out;
    }
}
