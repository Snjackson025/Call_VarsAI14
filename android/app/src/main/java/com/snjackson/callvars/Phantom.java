package com.snjackson.callvars;

import java.util.Locale;

/**
 * 4.2.2: catches "phantom" transcripts. Speech-to-text models, Whisper especially, write out words that were
 * never said when they're handed noise or near-silence ("Thank you.", "Thanks for watching!", "you").
 * Before 4.2.2 she answered those as if you'd spoken. Now a turn is dropped when the audio was quiet and the
 * text is one of the model's known noise phrases, or when the text is only filler.
 */
final class Phantom {
    private static final String[] NOISE = {
            "thank you", "thank you.", "thanks for watching", "thank you for watching", "thanks for watching!",
            "please subscribe", "subscribe", "like and subscribe", "you", "bye", "bye.", "bye-bye", "okay", "ok",
            "so", "uh", "um", "hmm", "mm", "mhm", "oh", "ah", "huh", ".", "..", "...", "the", "i", "yeah",
            "subtitles by the amara.org community", "transcribed by", "music", "[music]", "(music)", "[silence]",
            "[blank_audio]", "(silence)", "applause", "[applause]", "laughter", "*music*", "♪"
    };

    static boolean isPhantom(String text, short[] pcm) {
        String t = text.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s]+", " ");
        String bare = t.replaceAll("[^a-z' ]", "").trim();
        if (bare.isEmpty()) return true;                       // only punctuation, music notes, brackets
        if (t.startsWith("[") || t.startsWith("(") || t.startsWith("*")) return true;
        if (t.contains("amara.org") || t.contains("subtitles by") || t.contains("thanks for watching")
                || t.contains("thank you for watching")) return true;
        boolean noisePhrase = false;
        for (String n : NOISE) if (t.equals(n) || bare.equals(n.replaceAll("[^a-z' ]", "").trim())) { noisePhrase = true; break; }
        if (!noisePhrase) return false;
        // A real short "thank you" or "okay" is loud and clear; a phantom one comes from quiet audio.
        return speechDb(pcm) < -38;
    }

    /** Loudness of the loudest half-second stretch, in dBFS. */
    static double speechDb(short[] pcm) {
        if (pcm == null || pcm.length == 0) return -90;
        int win = TurnTaker.SAMPLE_RATE / 2;
        double best = 0;
        for (int start = 0; start < pcm.length; start += win / 2) {
            int end = Math.min(pcm.length, start + win);
            if (end - start < win / 4) break;
            double sum = 0;
            for (int i = start; i < end; i++) sum += (double) pcm[i] * pcm[i];
            best = Math.max(best, sum / (end - start));
        }
        return 20 * Math.log10(Math.sqrt(best) / 32768.0 + 1e-9);
    }
}
