package com.snjackson.callvars;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** The wake phrase: the grammar the offline recognizer listens for, and a forgiving match on what it heard. */
final class WakeWord {
    static final String DEFAULT = "Hey Call Vars";
    /** Sound-alikes, so a made-up word like "Vars" still has something in the small model's vocabulary. */
    private static final String[] ARS_ALIKES = {"vars", "bars", "cars", "mars", "stars", "cards", "vas"};

    private WakeWord() {}

    static String phrase(SharedPreferences prefs) {
        String p = prefs.getString("wake_phrase", DEFAULT).trim();
        return p.isEmpty() ? DEFAULT : p;
    }

    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Vosk grammar: the phrase, a few sound-alike spellings of it, and [unk] for everything else. */
    static String grammar(String phrase) {
        String p = norm(phrase);
        Set<String> all = new LinkedHashSet<>();
        all.add(p);
        String[] words = p.split(" ");
        for (int i = 0; i < words.length; i++) {
            if (!words[i].endsWith("ars") && !words[i].equals("vas")) continue;
            for (String alt : ARS_ALIKES) {
                String[] w = words.clone();
                w[i] = alt;
                all.add(String.join(" ", w));
            }
        }
        if (words.length > 1 && (words[0].equals("hey") || words[0].equals("hi") || words[0].equals("ok") || words[0].equals("okay"))) {
            for (String g : new String[]{"hey", "hi", "a", "okay"}) {
                String[] w = words.clone();
                w[0] = g;
                all.add(String.join(" ", w));
            }
        }
        JSONArray g = new JSONArray();
        for (String s : all) g.put(s);
        g.put("[unk]");
        return g.toString();
    }

    /** True when what was heard (text, or a Vosk JSON result) contains the wake phrase closely enough. */
    static boolean matches(String heard, String phrase) {
        String text = heard == null ? "" : heard.trim();
        if (text.startsWith("{")) {
            try {
                JSONObject o = new JSONObject(text);
                text = o.optString("text", o.optString("partial", ""));
            } catch (Exception e) {
                return false;
            }
        }
        String h = norm(text).replaceAll("\\bunk\\b", " ").replaceAll("\\s+", " ").trim();
        String p = norm(phrase);
        if (h.isEmpty() || p.isEmpty()) return false;
        if (h.contains(p)) return true;
        String hs = h.replace(" ", ""), ps = p.replace(" ", "");
        // Slide a window the length of the phrase over what was heard and keep the best similarity.
        int len = ps.length();
        double best = 0;
        if (hs.length() <= len) best = similarity(hs, ps);
        else for (int i = 0; i + len <= hs.length(); i++) best = Math.max(best, similarity(hs.substring(i, i + len), ps));
        return best >= 0.78;
    }

    static double similarity(String a, String b) {
        int max = Math.max(a.length(), b.length());
        if (max == 0) return 1;
        return 1.0 - (double) levenshtein(a, b) / max;
    }

    static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }
}
