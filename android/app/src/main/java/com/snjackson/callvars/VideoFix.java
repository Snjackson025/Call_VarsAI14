package com.snjackson.callvars;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * v4.9.24: guards for paid video/image generation (preflight, no retry on 4xx, readable provider errors,
 * single-flight lock) and on-device sound for silent videos (procedural ambient music bed + audio track check).
 */
final class VideoFix {
    private VideoFix() {}

    // ------------------------------------------------------------ image models (OpenAI retired gpt-image-1 on 2026-10-23 and DALL-E on 2026-05-12)

    static String[] imageModels(String url) {
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        if (u.contains("x.ai")) return new String[]{"grok-2-image"};
        if (u.contains("openai.com") || u.isEmpty()) return new String[]{"gpt-image-2.5-flare", "gpt-image-2"};
        // Other OpenAI-compatible gateways: try current models, then the older names in case the gateway still serves them.
        return new String[]{"gpt-image-2.5-flare", "gpt-image-2", "gpt-image-1"};
    }

    // ------------------------------------------------------------ preflight

    static final int RUNWAY_PROMPT_MAX = 1000;

    /** Returns null when OK, otherwise a human-readable reason. No network. */
    static String preflightPrompt(String prompt, int maxLen) {
        if (prompt == null || prompt.trim().isEmpty()) return "Describe the video first. Nothing was sent or charged.";
        return null;
    }

    static String preflightReplicate(String token, String model, String prompt) {
        if (token == null || token.trim().isEmpty()) return "No Replicate token saved. Add one in Settings > AI video & music. Nothing was sent or charged.";
        String p = preflightPrompt(prompt, 0);
        if (p != null) return p;
        if (model == null || !model.trim().matches("[A-Za-z0-9_.\\-]+/[A-Za-z0-9_.\\-]+(:[A-Fa-f0-9]+)?|[A-Fa-f0-9]{64}"))
            return "The video model name \"" + model + "\" is not valid. Use owner/model, for example minimax/video-01. Nothing was sent or charged.";
        return null;
    }

    static String clamp(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    /** Builds the Replicate input for a video model, sending only fields that model accepts. */
    static JSONObject replicateVideoInput(String model, String prompt, String firstFrameUrl) throws Exception {
        String m = model == null ? "" : model.toLowerCase(Locale.ROOT);
        JSONObject in = new JSONObject().put("prompt", (prompt == null ? "" : prompt.trim()) /* v4.9.30: no local prompt cap */);
        boolean frame = firstFrameUrl != null && (firstFrameUrl.startsWith("http") || firstFrameUrl.startsWith("data:image/"));
        if (m.contains("minimax") || m.contains("hailuo")) {
            in.put("prompt_optimizer", true);
            if (frame) in.put("first_frame_image", firstFrameUrl);
        } else if (frame && (m.contains("wan") || m.contains("kling") || m.contains("luma") || m.contains("hunyuan"))) {
            in.put(m.contains("wan") ? "image" : "start_image", firstFrameUrl);
        }
        return in;
    }

    // ------------------------------------------------------------ errors

    static int httpCode(String message) {
        if (message == null) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("HTTP (\\d{3})").matcher(message);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    /** 4xx must never be retried or sent on to another paid model, except "model not found / retired" which is a different model. */
    static boolean isClientError(int code) { return code >= 400 && code < 500; }

    static boolean modelUnavailable(String message) {
        if (message == null) return false;
        String m = message.toLowerCase(Locale.ROOT);
        return m.contains("does not exist") || m.contains("model_not_found") || m.contains("not found") || m.contains("deprecated")
                || m.contains("shut down") || m.contains("has been removed") || m.contains("no longer available") || m.contains("retired");
    }

    /** Pulls the provider's own message out of an error body. */
    static String providerMessage(String body) {
        if (body == null) return "";
        String b = body.trim();
        try {
            JSONObject o = new JSONObject(b);
            Object e = o.opt("error");
            if (e instanceof JSONObject) { String s = ((JSONObject) e).optString("message"); if (!s.isEmpty()) return s; }
            if (e instanceof String && !((String) e).isEmpty()) return (String) e;
            Object d = o.opt("detail");
            if (d instanceof String && !((String) d).isEmpty()) return (String) d;
            if (d instanceof JSONArray) {
                StringBuilder sb = new StringBuilder();
                JSONArray arr = (JSONArray) d;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject x = arr.optJSONObject(i);
                    if (x == null) continue;
                    if (sb.length() > 0) sb.append("; ");
                    JSONArray loc = x.optJSONArray("loc");
                    if (loc != null && loc.length() > 0) sb.append(loc.optString(loc.length() - 1)).append(": ");
                    sb.append(x.optString("msg"));
                }
                if (sb.length() > 0) return sb.toString();
            }
            String msg = o.optString("message");
            if (!msg.isEmpty()) return msg;
            String t = o.optString("title");
            if (!t.isEmpty()) return t;
        } catch (Exception ignored) { }
        return b.length() > 300 ? b.substring(0, 300) : b;
    }

    static String explain(String provider, int code, String body) {
        String msg = providerMessage(body);
        String hint = code == 400 || code == 422 ? " The request was rejected, so it was not retried and nothing more was charged."
                : code == 401 || code == 403 ? " Check the saved " + provider + " key."
                : code == 402 ? " The " + provider + " account has no credit or the key is not allowed to do this." : "";
        return provider + " HTTP " + code + (msg.isEmpty() ? "" : ": " + msg) + hint;
    }

    // ------------------------------------------------------------ single flight

    static final AtomicBoolean BUSY = new AtomicBoolean(false);
    static boolean begin() { return BUSY.compareAndSet(false, true); }
    static void end() { BUSY.set(false); }

    // ------------------------------------------------------------ ambient music bed

    /** Warm ambient pad (a few soft chords) as 16-bit mono 44.1 kHz PCM. */
    static short[] ambientPcm(double seconds, int rate) {
        int n = (int) Math.max(1, Math.round(seconds * rate));
        short[] out = new short[n];
        double[][] chords = {{110.00, 164.81, 220.00, 261.63}, {87.31, 130.81, 174.61, 220.00}, {130.81, 196.00, 261.63, 329.63}, {98.00, 146.83, 196.00, 246.94}};
        double chordLen = 6.0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) rate;
            double pos = t / chordLen;
            int ci = (int) pos % chords.length;
            int ni = (ci + 1) % chords.length;
            double frac = pos - Math.floor(pos);
            double blend = frac > 0.85 ? (frac - 0.85) / 0.15 : 0; // crossfade in the last 15%
            double v = 0;
            for (int k = 0; k < 4; k++) {
                double amp = k == 0 ? 0.5 : 0.28;
                double f1 = chords[ci][k], f2 = chords[ni][k];
                double s1 = Math.sin(2 * Math.PI * f1 * t) + 0.25 * Math.sin(2 * Math.PI * f1 * 2 * t);
                double s2 = Math.sin(2 * Math.PI * f2 * t) + 0.25 * Math.sin(2 * Math.PI * f2 * 2 * t);
                double shimmer = 0.85 + 0.15 * Math.sin(2 * Math.PI * 0.08 * t + k);
                v += amp * shimmer * ((1 - blend) * s1 + blend * s2);
            }
            double fadeIn = Math.min(1, t / 2.0);
            double fadeOut = Math.min(1, (seconds - t) / 2.5);
            v *= 0.22 * fadeIn * Math.max(0, fadeOut);
            out[i] = (short) Math.max(-32767, Math.min(32767, Math.round(v * 32767)));
        }
        return out;
    }

    static File writeWav(File f, short[] pcm, int rate) throws Exception {
        f.getParentFile().mkdirs();
        int data = pcm.length * 2;
        try (FileOutputStream o = new FileOutputStream(f)) {
            java.io.ByteArrayOutputStream h = new java.io.ByteArrayOutputStream();
            h.write("RIFF".getBytes(StandardCharsets.US_ASCII)); le32(h, 36 + data); h.write("WAVE".getBytes(StandardCharsets.US_ASCII));
            h.write("fmt ".getBytes(StandardCharsets.US_ASCII)); le32(h, 16); le16(h, 1); le16(h, 1); le32(h, rate); le32(h, rate * 2); le16(h, 2); le16(h, 16);
            h.write("data".getBytes(StandardCharsets.US_ASCII)); le32(h, data);
            o.write(h.toByteArray());
            byte[] b = new byte[data];
            for (int i = 0; i < pcm.length; i++) { b[2 * i] = (byte) (pcm[i] & 0xff); b[2 * i + 1] = (byte) ((pcm[i] >> 8) & 0xff); }
            o.write(b);
        }
        return f;
    }

    static void le32(java.io.OutputStream o, int v) throws Exception { o.write(v & 0xff); o.write((v >> 8) & 0xff); o.write((v >> 16) & 0xff); o.write((v >> 24) & 0xff); }
    static void le16(java.io.OutputStream o, int v) throws Exception { o.write(v & 0xff); o.write((v >> 8) & 0xff); }

    static File ambientWav(File f, double seconds) throws Exception {
        return writeWav(f, ambientPcm(seconds, 44100), 44100);
    }

    /** True when the MP4 has a track whose handler is 'soun'. Parses top-level boxes and moov/trak/mdia/hdlr. */
    static boolean hasAudioTrack(File mp4) {
        try (RandomAccessFile r = new RandomAccessFile(mp4, "r")) {
            long len = r.length();
            long pos = 0;
            while (pos + 8 <= len) {
                r.seek(pos);
                long size = r.readInt() & 0xffffffffL;
                byte[] t = new byte[4]; r.readFully(t);
                int hdr = 8;
                if (size == 1) { size = r.readLong(); hdr = 16; }
                if (size < hdr) return false;
                if (new String(t, StandardCharsets.US_ASCII).equals("moov")) {
                    byte[] moov = new byte[(int) (size - hdr)];
                    r.readFully(moov);
                    return scanSoun(moov, 0, moov.length);
                }
                pos += size;
            }
        } catch (Exception ignored) { }
        return false;
    }

    static boolean scanSoun(byte[] b, int from, int to) {
        int p = from;
        while (p + 8 <= to) {
            long size = ((b[p] & 0xffL) << 24) | ((b[p + 1] & 0xffL) << 16) | ((b[p + 2] & 0xffL) << 8) | (b[p + 3] & 0xffL);
            String type = new String(b, p + 4, 4, StandardCharsets.US_ASCII);
            if (size < 8 || p + size > to) return false;
            if (type.equals("hdlr") && p + 20 <= to) {
                if (new String(b, p + 16, 4, StandardCharsets.US_ASCII).equals("soun")) return true;
            } else if (type.equals("trak") || type.equals("mdia") || type.equals("moov")) {
                if (scanSoun(b, p + 8, (int) (p + size))) return true;
            }
            p += (int) size;
        }
        return false;
    }

    /**
     * Adds the ambient music bed to a silent MP4 (keeps existing audio if the file already has an audio track).
     * Returns the file to use and sets note[0] to what happened.
     */
    static File addSoundIfSilent(Context c, File video, String[] note) {
        try {
            if (hasAudioTrack(video)) { note[0] = "Video already has sound."; return video; }
            long ms = StudioAssembler.mediaDurationMs(video.getPath());
            double secs = Math.max(2, ms / 1000.0 + 0.2);
            File wav = ambientWav(new File(video.getParentFile(), video.getName().replace(".mp4", "") + "-music.wav"), secs);
            File out = new File(video.getParentFile(), video.getName().replace(".mp4", "") + "-sound.mp4");
            JSONObject project = new JSONObject().put("aspect", "16:9").put("shots", new JSONArray().put(
                    new JSONObject().put("kind", "my_clip").put("file", video.getPath()).put("duration", secs)))
                    .put("music", new JSONObject().put("file", wav.getPath())).put("music_volume", 0.8);
            String err = muxBlocking(c, project, out);
            if (err == null && out.isFile() && hasAudioTrack(out)) { note[0] = "Added a gentle music bed."; return out; }
            note[0] = "Could not add sound: " + (err == null ? "the exported file has no audio track" : err);
            return video;
        } catch (Exception e) { note[0] = "Could not add sound: " + e.getMessage(); return video; }
    }

    /** Runs StudioAssembler on the main thread and waits. Returns null on success, else the error. */
    static String muxBlocking(Context c, JSONObject project, File out) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        String[] err = new String[1];
        new Handler(Looper.getMainLooper()).post(() -> StudioAssembler.assemble(c, project, out, null, (f, e) -> { err[0] = e; done.countDown(); }));
        if (!done.await(10, TimeUnit.MINUTES)) return "mixing sound took too long";
        return err[0];
    }

    /** Before assembly: give the project a free on-device music bed when it has no music and the user didn't mute. */
    static void ensureMusicBed(JSONObject project, File dir) {
        try {
            if (project.optBoolean("mute")) return;
            JSONObject music = project.optJSONObject("music");
            if (music != null && new File(music.optString("file")).isFile()) return;
            double total = 0;
            JSONArray shots = project.optJSONArray("shots");
            if (shots != null) for (int i = 0; i < shots.length(); i++) if (!shots.getJSONObject(i).optBoolean("skip")) total += shots.getJSONObject(i).optDouble("duration", 4);
            File wav = ambientWav(new File(dir, "media/ambient-bed.wav"), Math.max(2, total + 0.5));
            boolean hasVo = project.optJSONArray("voiceover_files") != null && project.optJSONArray("voiceover_files").length() > 0;
            if (music == null) music = new JSONObject();
            music.put("file", wav.getPath());
            project.put("music", music);
            project.put("music_volume", hasVo ? 0.126 : 0.6); // about -18 dB under the voice
            project.put("music_bed", "ambient");
        } catch (Exception ignored) { }
    }
}
