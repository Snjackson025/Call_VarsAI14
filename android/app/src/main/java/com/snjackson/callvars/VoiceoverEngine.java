package com.snjackson.callvars;

import android.app.Activity;
import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** v4.9.19: studio voiceovers. Real ElevenLabs when the user's ElevenLabs key is saved, else OpenAI tts-1-hd onyx, else the phone's male TTS. */
final class VoiceoverEngine {
    private VoiceoverEngine() {}

    static final class Preset {
        final String name, elevenId, hint;
        final double stability, similarity, style;
        Preset(String name, String elevenId, String hint, double st, double sim, double sy) { this.name = name; this.elevenId = elevenId; this.hint = hint; stability = st; similarity = sim; style = sy; }
    }

    static final Preset[] PRESETS = {
        new Preset("Deep Cinema Narrator", "pNInz6obpgDQGcFmaJgB", "deep|cinema|narrator|movie", 0.55, 0.80, 0.35),
        new Preset("Bold Commercial Host", "TxGEqnHWrfWFTfGW9XjX", "bold|commercial|host|ad|announcer", 0.45, 0.75, 0.45),
        new Preset("Smooth Radio / Podcast", "onwK4e9ZLuTAKqWW03F9", "smooth|radio|podcast", 0.60, 0.75, 0.20),
        new Preset("Epic Trailer Voice", "2EiwWnXFnvU5JabPnv8n", "epic|trailer", 0.40, 0.80, 0.60),
        new Preset("Energetic Viral Creator", "TX3LPaxmHKxFdv7VOQHJ", "energetic|viral|creator|hype", 0.35, 0.75, 0.55),
        new Preset("Calm Documentary", "JBFqnCBsd6RMkjVDRZzb", "calm|documentary|doc", 0.70, 0.80, 0.10),
    };

    static String[] names() { String[] n = new String[PRESETS.length]; for (int i = 0; i < n.length; i++) n[i] = PRESETS[i].name; return n; }

    static Preset preset(String nameOrDescription) {
        if (nameOrDescription == null) return PRESETS[0];
        String t = nameOrDescription.toLowerCase(Locale.ROOT);
        for (Preset p : PRESETS) if (p.name.equalsIgnoreCase(nameOrDescription.trim())) return p;
        for (Preset p : PRESETS) for (String h : p.hint.split("\\|")) if (t.contains(h)) return p;
        return PRESETS[0];
    }

    static String elevenKey(Context c) {
        try { return SecureStore.get(c).getString("api_elevenlabs_key", "").trim(); } catch (Exception e) { return ""; }
    }

    static final String ELEVENLABS = "ElevenLabs", OPENAI = "OpenAI tts-1-hd (onyx)", PHONE = "Phone male voice";

    /** Which engine will render, decided from the saved keys (reported honestly to the user). */
    static String route(String elevenKey, boolean openAiReady) {
        if (elevenKey != null && !elevenKey.trim().isEmpty()) return ELEVENLABS;
        return openAiReady ? OPENAI : PHONE;
    }

    static final class Result { final File file; final String engine; final String note; Result(File f, String e, String n) { file = f; engine = e; note = n; } }

    static byte[] elevenLabs(String key, Preset p, String text) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.elevenlabs.io/v1/text-to-speech/" + p.elevenId + "?output_format=mp3_44100_128").openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(120000);
        c.setRequestProperty("xi-api-key", key == null ? "" : key.trim());
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "audio/mpeg");
        JSONObject body = new JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2")
                .put("voice_settings", new JSONObject().put("stability", p.stability).put("similarity_boost", p.similarity).put("style", p.style).put("use_speaker_boost", true));
        try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        if (code >= 400) {
            String err = "";
            try (InputStream e = c.getErrorStream()) { if (e != null) err = new String(read(e), StandardCharsets.UTF_8); } catch (Exception ignored) { }
            throw new Exception("ElevenLabs HTTP " + code + (err.isEmpty() ? "" : ": " + err.substring(0, Math.min(160, err.length()))));
        }
        try (InputStream in = c.getInputStream()) { return read(in); } finally { c.disconnect(); }
    }

    private static byte[] read(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        return o.toByteArray();
    }

    static final String ELEVEN_MODEL = "eleven_multilingual_v2";

    /** v4.9.20: speaks one screenplay line in a cast voice, directly by built-in voice ID (never needs voices_read). */
    static byte[] elevenLabsVoice(String key, String voiceId, String text, double stability, double similarity, double style) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.elevenlabs.io/v1/text-to-speech/" + voiceId + "?output_format=mp3_44100_128").openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(120000);
        c.setRequestProperty("xi-api-key", key == null ? "" : key.trim());
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "audio/mpeg");
        JSONObject body = new JSONObject().put("text", text).put("model_id", ELEVEN_MODEL)
                .put("voice_settings", new JSONObject().put("stability", stability).put("similarity_boost", similarity).put("style", style).put("use_speaker_boost", true));
        try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        if (code >= 400) {
            String err = "";
            try (InputStream e = c.getErrorStream()) { if (e != null) err = new String(read(e), StandardCharsets.UTF_8); } catch (Exception ignored) { }
            throw new Exception("ElevenLabs HTTP " + code + (err.isEmpty() ? "" : ": " + err.substring(0, Math.min(160, err.length()))));
        }
        try (InputStream in = c.getInputStream()) { return read(in); } finally { c.disconnect(); }
    }

    /** One dialogue line: ElevenLabs in the cast voice, else OpenAI tts-1-hd onyx, else phone TTS. Reports the engine honestly. */
    static Result renderLine(Activity a, AiClient ai, String text, ScreenplayStudio.Cast cast, String delivery, File outBase) throws Exception {
        outBase.getParentFile().mkdirs();
        StringBuilder notes = new StringBuilder();
        String key = elevenKey(a);
        if (!key.isEmpty()) {
            try {
                double[] ds = ScreenplayStudio.deliverySettings(delivery, 0.5, 0.35);
                byte[] b = elevenLabsVoice(key, cast.voiceId, text, ds[0], 0.8, ds[1]);
                if (b.length > 500) {
                    File f = new File(outBase.getPath() + ".mp3");
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
                    return new Result(f, "ElevenLabs eleven_multilingual_v2 \u00B7 " + cast.label, "");
                }
            } catch (Exception e) { notes.append("ElevenLabs failed (").append(e.getMessage()).append("). "); }
        } else notes.append("No ElevenLabs key saved. ");
        try {
            byte[] mp3 = ai.speechHd(text, cast.female ? "nova" : "onyx");
            if (mp3 != null && mp3.length > 500) {
                File f = new File(outBase.getPath() + ".mp3");
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(mp3); }
                return new Result(f, OPENAI, notes.toString());
            }
        } catch (Exception e) { notes.append("OpenAI voice unavailable. "); }
        File f = StudioGen.speakToFile(a, text, new File(outBase.getPath() + ".wav"));
        return new Result(f, PHONE, notes.toString());
    }

    static Result render(Activity a, AiClient ai, String text, Preset p, File outBase) throws Exception {
        outBase.getParentFile().mkdirs();
        StringBuilder notes = new StringBuilder();
        String key = elevenKey(a);
        if (!key.isEmpty()) {
            try {
                File f = new File(outBase.getPath() + ".mp3");
                byte[] b = elevenLabs(key, p, text);
                if (b.length > 500) { try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); } return new Result(f, ELEVENLABS, "ElevenLabs voice " + p.name); }
            } catch (Exception e) { notes.append("ElevenLabs failed (").append(e.getMessage()).append("). "); }
        } else notes.append("No ElevenLabs key saved, so this is not an ElevenLabs voice. ");
        try {
            byte[] mp3 = ai.speechHd(text, "onyx");
            if (mp3 != null && mp3.length > 500) {
                File f = new File(outBase.getPath() + ".mp3");
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(mp3); }
                return new Result(f, OPENAI, notes + "Rendered with OpenAI tts-1-hd, onyx male voice.");
            }
        } catch (Exception e) { notes.append("OpenAI voice unavailable (").append(e.getMessage()).append("). "); }
        File f = StudioGen.speakToFile(a, text, new File(outBase.getPath() + ".wav"));
        return new Result(f, PHONE, notes + "Rendered with the phone's male text-to-speech.");
    }
}
