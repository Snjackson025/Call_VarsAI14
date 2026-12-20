package com.snjackson.callvars;

import java.util.Locale;

/** v4.9.17: keeps room noise and Whisper's silence hallucinations out of the call, and stops repeated ghost lines. */
final class HearGate {
    private HearGate() {}

    /** End-of-turn silence is never shorter than this, so a breath mid-sentence doesn't split it. */
    static final int MIN_END_OF_TURN_MS = 1600;
    /** Less voiced audio than this is a bump, click or breath, not a sentence. */
    static final int MIN_VOICED_MS = 350;
    static final long DEDUP_MS = 3500;

    static int endOfTurnMs(int settingMs) { return Math.max(MIN_END_OF_TURN_MS, settingMs); }

    /** True when the captured turn has too little real voice to send to a recognizer. */
    static boolean tooLittleSpeech(int voicedMs, double db, double noiseFloorDb) {
        if (voicedMs < MIN_VOICED_MS) return true;
        return db < -60 || db < noiseFloorDb + 6;
    }

    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9' ]", " ").replaceAll("\\s+", " ").trim();
    }

    static boolean isHallucinationPhrase(String text) {
        String n = norm(text);
        if (n.isEmpty()) return true;
        switch (n) {
            case "bye": case "bye bye": case "byebye": case "goodbye": case "thank you": case "thanks":
            case "thank you very much": case "thanks for watching": case "thank you for watching":
            case "thanks for watching everyone": case "please subscribe": case "subscribe": case "you":
            case "mbc": case "the end": case "silence": case "music": case "applause":
                return true;
            default:
                return n.startsWith("subtitles by") || n.startsWith("transcribed by") || n.contains("amara org")
                        || n.startsWith("captions by") || n.contains("thanks for watching") || n.contains("thank you for watching");
        }
    }

    /**
     * Drops a hallucination phrase when the clip was short or quiet. A clearly spoken "bye" at the end of a call is kept
     * when the audio is loud and long enough to be real speech.
     */
    static boolean dropHallucination(String text, long clipMs, double db, double noiseFloorDb) {
        if (text == null || norm(text).isEmpty()) return true;
        if (!isHallucinationPhrase(text)) return false;
        boolean loudAndClear = db > -40 && db > noiseFloorDb + 15 && clipMs >= 1200;
        return !loudAndClear;
    }

    static final String[] EDGE_JUNK = {"thanks for watching everyone", "thank you for watching", "thanks for watching",
            "please subscribe", "like and subscribe", "bye bye", "bye-bye", "subtitles by the amara.org community",
            "subtitles by", "amara.org", "amara.org community", "transcribed by", "mbc 뉴스"};

    /** v4.9.18: removes Whisper's trailing/leading junk phrases from a transcript that also has real words. */
    static String stripEdgeHallucinations(String text) {
        if (text == null) return "";
        String whole = " " + norm(text) + " ";
        for (String j : EDGE_JUNK) if (norm(j).equals(norm(text))) return text.trim();
        String s = text.trim().replaceAll("[\\s,.!?]+$", "");
        boolean changed = true;
        while (changed && !s.isEmpty()) {
            changed = false;
            String low = s.toLowerCase(Locale.ROOT);
            for (String j : EDGE_JUNK) {
                if (low.endsWith(j) && low.length() > j.length()) {
                    String rest = s.substring(0, s.length() - j.length()).replaceAll("[\\s,.!?]+$", "").trim();
                    if (!norm(rest).isEmpty()) { s = rest; changed = true; break; }
                }
                if (low.startsWith(j) && low.length() > j.length()) {
                    String rest = s.substring(j.length()).replaceAll("^[\\s,.!?]+", "").trim();
                    if (!norm(rest).isEmpty()) { s = rest; changed = true; break; }
                }
            }
            if (!changed && low.contains("subtitles by")) {
                int k = low.indexOf("subtitles by");
                String rest = s.substring(0, k).trim();
                if (!norm(rest).isEmpty()) { s = rest; changed = true; }
            }
        }
        return s;
    }

    static final class Dedup {
        private String last = "";
        private long lastAt = 0;

        /** True when this transcript repeats the previous one within 3.5 seconds. */
        synchronized boolean isRepeat(String text, long now) {
            String n = norm(text);
            boolean repeat = !n.isEmpty() && n.equals(last) && now - lastAt <= DEDUP_MS;
            // v4.9.18: near-duplicate within 5 s: one transcript starts with, or contains most of, the other.
            if (!repeat && !n.isEmpty() && !last.isEmpty() && now - lastAt <= 5000) {
                String a = n, b = last;
                if (a.startsWith(b) || b.startsWith(a)) repeat = true;
                else {
                    java.util.Set<String> wa = new java.util.HashSet<>(java.util.Arrays.asList(a.split(" ")));
                    java.util.Set<String> wb = new java.util.HashSet<>(java.util.Arrays.asList(b.split(" ")));
                    java.util.Set<String> small = wa.size() <= wb.size() ? wa : wb, big = small == wa ? wb : wa;
                    int hit = 0;
                    for (String w : small) if (big.contains(w)) hit++;
                    repeat = !small.isEmpty() && hit >= 0.7 * small.size() && small.size() >= 3;
                }
            }
            if (!n.isEmpty() && !repeat) { last = n; lastAt = now; }
            else if (repeat) lastAt = now;
            return repeat;
        }
    }
}
