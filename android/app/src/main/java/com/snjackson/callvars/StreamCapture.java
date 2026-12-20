package com.snjackson.callvars;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** v4.9.10: finds an RTMP(S) server URL and stream key in dashboard page text, input values, or clipboard text. */
final class StreamCapture {
    private StreamCapture() {}

    static final class Found {
        String url = "";
        String key = "";
    }

    static String platformForDashboard(String url) {
        if (url == null) return "";
        String u = url.toLowerCase(Locale.ROOT);
        if (u.contains("studio.youtube.com") || u.contains("youtube.com/livestreaming")) return "youtube";
        if (u.contains("facebook.com") && (u.contains("live") || u.contains("producer"))) return "facebook";
        if (u.contains("instagram.com")) return "instagram";
        if (u.contains("tiktok.com")) return "tiktok";
        if (u.contains("twitch.tv")) return "twitch";
        if (u.contains("kick.com")) return "kick";
        if (u.contains("studio.x.com") || u.contains("x.com/i/live") || u.contains("twitter.com")) return "x";
        if (u.contains("restream.io")) return "custom";
        if (u.contains("tagged.com")) return "tagged";
        return "";
    }

    static Found parse(String text) {
        Found f = new Found();
        if (text == null || text.trim().isEmpty()) return f;
        Matcher m = Pattern.compile("(rtmps?://[^\\s<>]+)").matcher(text);
        String full = "";
        if (m.find()) {
            full = m.group(1);
            while (full.endsWith(".") || full.endsWith(",") || full.endsWith(")") || full.endsWith(";")) full = full.substring(0, full.length() - 1);
        }
        Matcher k = Pattern.compile("(?i)stream\\s*key\\s*[:=]?\\s*([A-Za-z0-9_\\-]{8,})").matcher(text);
        if (k.find()) f.key = k.group(1);
        if (!full.isEmpty()) {
            String[] parts = full.split("/");
            if (f.key.isEmpty() && parts.length >= 5) {
                String tail = parts[parts.length - 1];
                String app = parts[parts.length - 2];
                boolean tailIsKey = tail.length() >= 8 && (tail.contains("-") || tail.matches(".*\\d.*")) && !tail.equalsIgnoreCase("live2");
                if (tailIsKey && !app.isEmpty()) {
                    f.key = tail;
                    full = full.substring(0, full.length() - tail.length() - 1);
                }
            }
            f.url = full;
        }
        if (f.url.isEmpty() && f.key.isEmpty()) {
            String t = text.trim();
            if (t.length() >= 8 && t.length() <= 200 && t.indexOf(' ') < 0 && t.indexOf((char) 10) < 0 && !t.contains("://")
                    && t.matches("[A-Za-z0-9_\\-?=&%.]+") && (t.contains("-") || t.matches(".*\\d.*"))) {
                f.key = t;
            }
        }
        return f;
    }
}
