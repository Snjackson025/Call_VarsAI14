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
        // 4.4.1: the ways people actually say (and the small model actually hears) "Hey Call_Vars", plus the demo
        // question, so "Hey Call_Vars, can you hear me?" comes out as words instead of [unk].
        if (isDefaultFamily(p)) for (String alike : NAME_ALIKES) { all.add("hey " + alike); all.add(alike); }
        for (String q : HEAR_ME) { all.add(q); all.add(p + " " + q); }
        JSONArray g = new JSONArray();
        for (String s : all) g.put(s);
        g.put("[unk]");
        return g.toString();
    }

    /** 4.4.1: sound-alikes of "Call Vars" (what people say and what recognizers write). */
    static final String[] NAME_ALIKES = {"call vars", "call bars", "call cars", "carl vars", "carl bars", "cole vars", "coal vars",
            "cold vars", "call mars", "call stars", "call vas", "called vars", "call the vars", "paul vars", "cal vars", "kohl vars",
            "call far", "call vars ai", "call bar", "call var"};
    static final String[] HEAR_ME = {"can you hear me", "do you hear me", "are you hearing me", "can you hear us"};
    private static final String[] GREETINGS = {"hey", "hi", "hay", "he", "a", "okay", "ok", "yo", "hello"};

    /** The phrase is the default wake phrase or a spelling of it ("Hey Call_Vars", "Call Vars"). */
    static boolean isDefaultFamily(String normPhrase) {
        String core = stripGreeting(normPhrase);
        return core.replace(" ", "").equals("callvars");
    }

    static String stripGreeting(String normText) {
        String t = normText.trim();
        for (String g : GREETINGS) if (t.startsWith(g + " ")) return t.substring(g.length() + 1).trim();
        return t;
    }

    private static final java.util.Set<String> CALL_LIKE = new java.util.HashSet<>(java.util.Arrays.asList(
            "call", "carl", "cole", "coal", "cold", "cal", "kohl", "paul", "called", "kyle", "cool", "col", "calls"));
    private static final java.util.Set<String> VARS_LIKE = new java.util.HashSet<>(java.util.Arrays.asList(
            "vars", "bars", "cars", "mars", "stars", "vas", "var", "bar", "far", "cards", "verse", "fars", "bards", "vards", "vers", "varsai14", "varsai"));

    /**
     * 4.4.2: on noisy audio recognizers split or bend the name ("cole bars", "call the vars", "call vars ai fourteen").
     * Matches a call-like word followed (within one word) by a vars-like word.
     */
    static boolean nameNearby(String normText) {
        String[] tk = normText.split(" ");
        for (int i = 0; i + 1 < tk.length; i++) {
            if (!CALL_LIKE.contains(tk[i])) continue;
            if (VARS_LIKE.contains(tk[i + 1]) || (i + 2 < tk.length && VARS_LIKE.contains(tk[i + 2]))) return true;
        }
        for (String t : tk) if (t.startsWith("callvars")) return true;   // "Call_VarsAI14" written as one word
        return false;
    }

    /** 4.4.1: "can you hear me?" and its cousins (the demo question). */
    static boolean asksCanYouHear(String text) {
        String t = norm(text);
        return t.matches(".*\\b(can|could|do|did|are)( you| ya| u)( hear| hearing)( me| us| this| my voice)?\\b.*")
                || t.matches(".*\\byou hear me\\b.*") || t.matches(".*\\bhear me (ok|okay|alright|now)\\b.*");
    }

    /** 4.4.1: the wake phrase followed by "can you hear me" in one breath. */
    static boolean isHearMe(String heard, String phrase) {
        String text = heard == null ? "" : heard.trim();
        if (text.startsWith("{")) {
            try { JSONObject o = new JSONObject(text); text = o.optString("text", o.optString("partial", "")); } catch (Exception e) { return false; }
        }
        return asksCanYouHear(text);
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
        // 4.4.1: the name with or without "hey", and its sound-alikes ("Hey Carl Vars", "hey call bars", "Call Vars").
        String core = stripGreeting(p);
        if (isDefaultFamily(p) && nameNearby(h)) return true;
        if (isDefaultFamily(p)) {
            for (String alike : NAME_ALIKES) {
                if (h.contains("hey " + alike) || h.contains("hi " + alike) || h.contains("okay " + alike)) return true;
                if (h.equals(alike) || h.startsWith(alike + " ") || stripGreeting(h).startsWith(alike)) return true;
            }
        }
        if (!core.equals(p) && core.length() >= 5) {
            String hs0 = stripGreeting(h).replace(" ", ""), cs = core.replace(" ", "");
            String head = hs0.length() > cs.length() + 1 ? hs0.substring(0, cs.length() + 1) : hs0;
            if (similarity(head.length() > cs.length() ? head.substring(0, cs.length()) : head, cs) >= 0.75) return true;
        }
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
