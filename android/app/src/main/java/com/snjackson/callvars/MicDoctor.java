package com.snjackson.callvars;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 4.4.1: everything about getting real sound from the microphone on phones that make it hard (Samsung especially).
 *
 * - Source fallback chain: VOICE_RECOGNITION, MIC, VOICE_COMMUNICATION, CAMCORDER, with the source that last worked
 *   tried first. A source that opens but only delivers digital silence for ~2 s is "dead" and the caller moves on.
 * - Who owns the mic: while a call runs, {@link #callActive} tells Live Studio and the conversation tracker to let go
 *   of their own recorders.
 * - A small redacted diagnostics log ("Copy diagnostics"): no keys, no transcript text.
 */
final class MicDoctor {
    static final int RATE = 16000;
    static final int[] SOURCES = {MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.CAMCORDER};
    static final String PREF_SOURCE = "mic_source_ok";

    /** True while a live call owns the microphone; other recorders in the app close themselves. */
    static volatile boolean callActive;

    private MicDoctor() {}

    static String name(int source) {
        switch (source) {
            case MediaRecorder.AudioSource.VOICE_RECOGNITION: return "Voice recognition";
            case MediaRecorder.AudioSource.MIC: return "Main mic";
            case MediaRecorder.AudioSource.VOICE_COMMUNICATION: return "Voice call";
            case MediaRecorder.AudioSource.CAMCORDER: return "Camcorder";
            default: return "Source " + source;
        }
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("callvars", Context.MODE_PRIVATE); }

    static boolean permitted(Context c) {
        return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** The chain to try, the source that worked last time first. */
    static List<Integer> order(Context c) {
        List<Integer> out = new ArrayList<>();
        int saved = prefs(c).getInt(PREF_SOURCE, -1);
        for (int s : SOURCES) if (s == saved) out.add(s);
        for (int s : SOURCES) if (s != saved) out.add(s);
        return out;
    }

    static void remember(Context c, int source) {
        if (prefs(c).getInt(PREF_SOURCE, -1) != source) {
            prefs(c).edit().putInt(PREF_SOURCE, source).apply();
            log("Remembered working mic source: " + name(source));
        }
    }

    /** Opens one source at 16 kHz mono, with the phone's noise suppressor / echo canceler / gain control. Null if it won't open. */
    @SuppressWarnings("MissingPermission")
    static AudioRecord open(int source) {
        AudioRecord rec = null;
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 2, RATE));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) { rec.release(); log("Mic source " + name(source) + " would not open"); return null; }
            if (source == MediaRecorder.AudioSource.VOICE_COMMUNICATION || callActive) VoiceLock.effects(rec.getAudioSessionId());
            rec.startRecording();
            if (rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                rec.release();
                log("Mic source " + name(source) + " opened but would not record (another app may hold the mic)");
                return null;
            }
            return rec;
        } catch (Throwable t) {
            if (rec != null) try { rec.release(); } catch (Throwable ignored) { }
            log("Mic source " + name(source) + " failed: " + t.getClass().getSimpleName());
            return null;
        }
    }

    /** One opened source and which one it is. */
    static final class Opened {
        final AudioRecord rec;
        final int source;
        Opened(AudioRecord rec, int source) { this.rec = rec; this.source = source; }
    }

    /** Opens the first source in the chain that opens, starting after skipCount entries. Retries briefly if all are busy. */
    static Opened openFirst(Context c, int skipCount) {
        List<Integer> order = order(c);
        for (int attempt = 0; attempt < 3; attempt++) {
            for (int i = skipCount; i < order.size(); i++) {
                AudioRecord r = open(order.get(i));
                if (r != null) return new Opened(r, order.get(i));
            }
            if (skipCount > 0) return null;
            try { Thread.sleep(350); } catch (InterruptedException e) { return null; }
        }
        return null;
    }

    static void close(AudioRecord r) {
        if (r == null) return;
        try { r.stop(); } catch (Throwable ignored) { }
        try { r.release(); } catch (Throwable ignored) { }
    }

    /** dBFS of n samples (−120 for digital silence). */
    static double db(short[] s, int n) {
        if (n <= 0) return -120;
        double sum = 0;
        for (int i = 0; i < n; i++) sum += (double) s[i] * s[i];
        double rms = Math.sqrt(sum / n);
        return rms < 0.5 ? -120 : 20 * Math.log10(rms / 32768.0);
    }

    /**
     * Watches a freshly opened source. It counts as alive once any frame rises above −72 dBFS (every real microphone
     * has at least that much hiss); if ~2 s pass without that, it's dead (Samsung hands a blocked capture zeros).
     */
    static final class DeadCheck {
        private final long windowMs;
        private long heardMs;
        private boolean alive;
        private double peak = -120;
        DeadCheck(long windowMs) { this.windowMs = windowMs; }
        /** Returns true when the source should be given up on. */
        boolean feed(double frameDb, int n) {
            if (frameDb > peak) peak = frameDb;
            if (alive) return false;
            if (frameDb > -72) { alive = true; return false; }
            heardMs += n * 1000L / RATE;
            return heardMs >= windowMs;
        }
        boolean alive() { return alive; }
        double peak() { return peak; }
    }

    // ---------- diagnostics log ----------

    private static final ArrayDeque<String> LOG = new ArrayDeque<>();
    private static final int MAX_LOG = 160;

    /** Adds a line to the diagnostics log. Never pass keys or what the user said. Lines are redacted again on copy. */
    static void log(String line) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + redact(line);
        synchronized (LOG) {
            LOG.addLast(t);
            while (LOG.size() > MAX_LOG) LOG.removeFirst();
        }
    }

    private static final Pattern[] SECRET_SHAPES = {
            Pattern.compile("sk-[A-Za-z0-9_\\-]{8,}"), Pattern.compile("AIza[0-9A-Za-z_\\-]{16,}"),
            Pattern.compile("gh[pousr]_[A-Za-z0-9]{12,}"), Pattern.compile("github_pat_[A-Za-z0-9_]{12,}"),
            Pattern.compile("r8_[A-Za-z0-9]{12,}"), Pattern.compile("hf_[A-Za-z0-9]{12,}"),
            Pattern.compile("live_[0-9]+_[A-Za-z0-9]{8,}"), Pattern.compile("(?i)bearer\\s+[A-Za-z0-9._\\-]{8,}"),
            Pattern.compile("[A-Za-z0-9_\\-]{32,}")};

    /** Strips anything shaped like a key or token. */
    static String redact(String s) {
        if (s == null) return "";
        String out = s;
        for (Pattern p : SECRET_SHAPES) out = p.matcher(out).replaceAll("[redacted]");
        return out;
    }

    /** Also strips the exact values of every saved secret on this phone. */
    static String redactSaved(Context c, String s) {
        String out = redact(s);
        try {
            for (String v : KeyVault.secretValues(c)) if (v != null && v.length() >= 6) out = out.replace(v, "[redacted]");
        } catch (Throwable ignored) { }
        return out;
    }

    /** The report "Copy diagnostics" puts on the clipboard. No keys (only set / not set) and no conversation text. */
    static String diagnostics(Context c) {
        StringBuilder b = new StringBuilder();
        SharedPreferences p = prefs(c);
        b.append("Call_VarsAI14 diagnostics\n");
        b.append("App ").append(Updater.version(c)).append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ")
                .append(Build.VERSION.SDK_INT).append(") · ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        b.append("Microphone permission: ").append(permitted(c) ? "allowed" : "NOT allowed").append('\n');
        int src = p.getInt(PREF_SOURCE, -1);
        b.append("Last working mic source: ").append(src < 0 ? "none yet" : name(src)).append('\n');
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            b.append("Audio mode: ").append(am.getMode()).append(" · speaker ").append(am.isSpeakerphoneOn() ? "on" : "off")
                    .append(" · mic muted ").append(am.isMicrophoneMute() ? "YES" : "no")
                    .append(" · call volume ").append(am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)).append('/')
                    .append(am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)).append('\n');
        } catch (Throwable ignored) { }
        b.append("Bluetooth route: ").append(p.getString("bt_route", "speaker/earpiece").isEmpty() ? "speaker/earpiece" : p.getString("bt_route", ""))
                .append(" · glasses calls ").append(Glasses.routeCalls(c) ? "on" : "off").append('\n');
        b.append("Phone speech recognizer: ").append(PhoneStt.available(c) ? "available" : "NOT available")
                .append(" · on-device ").append(PhoneStt.onDeviceAvailable(c) ? "yes" : "no/unknown").append('\n');
        b.append("Offline speech model (Vosk): ").append(VoskModels.haveSpeech(c) ? "installed" : "not installed").append('\n');
        b.append("Always listening: ").append(ListenService.enabled(c) ? "on" : "off")
                .append(" · while app open: ").append(p.getBoolean(ListenService.PREF_IN_APP, true) ? "on" : "off")
                .append(" · service ").append(ListenService.running ? "running" : "stopped")
                .append(" · holds ").append(ListenService.holds).append('\n');
        b.append("Wake phrase: ").append(WakeWord.phrase(p)).append('\n');
        b.append("AI provider: ").append(Provider.gemini(p) ? "Gemini" : "OpenAI-compatible")
                .append(" · OpenAI key ").append(p.getString("key", "").trim().isEmpty() ? "not set" : "set")
                .append(" · Gemini key ").append(p.getString("gemini_key", "").trim().isEmpty() ? "not set" : "set").append('\n');
        b.append("Whisper boost: ").append(Whisper.on(c) ? "on" : "off").append(" · response pause ").append(ResponseSpeed.silenceMs).append(" ms")
                .append(" · interrupting ").append(ResponseSpeed.bargeIn ? "on" : "off").append('\n');
        b.append("Key backup: ").append(KeyVault.statusLine(c)).append('\n');
        b.append("\nRecent events:\n");
        synchronized (LOG) { for (String l : LOG) b.append(l).append('\n'); }
        return redactSaved(c, b.toString());
    }
}
