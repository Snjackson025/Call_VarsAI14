package com.snjackson.callvars;

import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** v4.9.5: picks CallVars's male phone voice for spoken guidance (the default phone voice is often female). */
final class MaleVoice {
    private MaleVoice() {}

    static final String[] MALE_CODES = {"-iol-", "-iom-", "-tpd-", "-gbb-", "-gbd-", "-rjs-", "-aub-", "-aud-", "-ene-", "-end-"};
    static final String[] FEMALE_CODES = {"-sfg-", "-iog-", "-tpc-", "-tpf-", "-gba-", "-gbc-", "-gbg-", "-fis-", "-aua-", "-auc-", "-ena-", "-enc-"};

    static boolean isFemale(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (n.contains("female")) return true;
        for (String c : FEMALE_CODES) if (n.contains(c)) return true;
        return false;
    }

    static boolean isMale(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (isFemale(n)) return false;
        if (n.contains("male")) return true;
        for (String c : MALE_CODES) if (n.contains(c)) return true;
        return false;
    }

    /** Returns the best male voice name, preferring en-US, or null if none is labeled male. */
    static String pickMaleVoiceName(Collection<String> names) {
        if (names == null) return null;
        String fallback = null;
        for (String n : names) {
            if (n == null || !isMale(n)) continue;
            String low = n.toLowerCase(Locale.ROOT);
            if (low.startsWith("en-us") || low.startsWith("en_us")) return n;
            if (fallback == null && low.startsWith("en")) fallback = n;
        }
        return fallback;
    }

    static final float MALE_PITCH = 0.90f;

    /** OpenAI voices that sound female (or neutral-default). */
    static boolean isFemaleAiVoice(String v) {
        String n = v == null ? "" : v.trim().toLowerCase(Locale.ROOT);
        return n.equals("nova") || n.equals("shimmer") || n.equals("coral") || n.equals("sage") || n.equals("alloy");
    }

    static boolean usable(Voice v) {
        try {
            if (v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) return false;
            return !v.isNetworkConnectionRequired();
        } catch (Exception e) { return true; }
    }

    /** Applies a male voice to the engine; lowers pitch when no labeled male voice exists so it never sounds female. */
    static void apply(TextToSpeech tts) {
        if (tts == null) return;
        try {
            List<String> names = new ArrayList<>();
            java.util.Set<Voice> voices = tts.getVoices();
            // v4.9.18: skip voices that aren't installed (or need the network): they report success and move the mouth but play nothing.
            if (voices != null) for (Voice v : voices) if (v.getLocale() != null && "en".equals(v.getLocale().getLanguage()) && usable(v)) names.add(v.getName());
            String pick = pickMaleVoiceName(names);
            boolean set = false;
            if (pick != null && voices != null) {
                for (Voice v : voices) if (pick.equals(v.getName())) { set = tts.setVoice(v) == TextToSpeech.SUCCESS; break; }
            }
            if (!set && voices != null) {
                // Fall back to any installed English male voice, else the engine default.
                for (Voice v : voices) if (usable(v) && v.getLocale() != null && "en".equals(v.getLocale().getLanguage()) && isMale(v.getName())) {
                    if (tts.setVoice(v) == TextToSpeech.SUCCESS) { set = true; break; }
                }
            }
            if (pick != null && set) {
                tts.setPitch(MALE_PITCH);
            } else {
                tts.setPitch(MALE_PITCH);
            }
        } catch (Exception ignored) {
            try { tts.setPitch(MALE_PITCH); } catch (Exception ignored2) { }
        }
    }
}
