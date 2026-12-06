package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * 4.4.1 Mic test: records 3 seconds, shows the level while it records, plays it back, writes it down, and says which
 * microphone source and which recognizer worked. On a call it borrows the call's own microphone instead of fighting it.
 */
final class MicTest {
    private MicTest() {}

    static void show(Activity a, AiClient ai, LiveConversation live) {
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 20);
        f.setPadding(pad, Ui.dp(a, 8), pad, 0);
        f.addView(Ui.label(a, "Tap Start, then talk for 3 seconds, for example: \u201CHey Call Vars, can you hear me?\u201D", 14, 0xFF222222));
        ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        f.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(a, 26)));
        TextView now = Ui.label(a, "", 13, 0xFF444444);
        f.addView(now);
        TextView result = Ui.label(a, "", 14, 0xFF111111);
        result.setTextIsSelectable(true);
        f.addView(result);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(f);
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Mic test").setView(sv)
                .setPositiveButton("Start", null)
                .setNeutralButton("Copy diagnostics", null)
                .setNegativeButton("Close", null).create();
        boolean[] open = {true}, busy = {false};
        d.setOnDismissListener(x -> { open[0] = false; ListenService.hold(a, "mictest", false); });
        d.setOnShowListener(x -> {
            Button start = d.getButton(AlertDialog.BUTTON_POSITIVE);
            start.setOnClickListener(v -> {
                if (busy[0]) return;
                if (!MicDoctor.permitted(a)) {
                    result.setText("The microphone permission is off. Open App settings > Permissions > Microphone > Allow, then try again.");
                    return;
                }
                busy[0] = true;
                start.setEnabled(false);
                result.setText("");
                new Thread(() -> run(a, ai, live, bar, now, result, open, () -> { busy[0] = false; start.setEnabled(true); start.setText("Test again"); }), "mic-test").start();
            });
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> copyDiagnostics(a));
        });
        d.show();
    }

    /** Copies the redacted diagnostics report to the clipboard. */
    static void copyDiagnostics(Context c) {
        String report = MicDoctor.diagnostics(c);
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Call_VarsAI14 diagnostics", report));
        Toast.makeText(c, "Diagnostics copied (no keys in it). Paste it wherever you're getting help.", Toast.LENGTH_LONG).show();
    }

    private static int pct(double db) { return (int) Math.max(0, Math.min(100, (db + 70) * 100 / 70)); }

    private static String verdict(double db) {
        return db < -60 ? "silence" : db < -45 ? "very quiet" : db < -30 ? "quiet but usable" : db < -10 ? "good" : "very loud";
    }

    @SuppressWarnings("MissingPermission")
    private static void run(Activity a, AiClient ai, LiveConversation live, ProgressBar bar, TextView now, TextView result,
                            boolean[] open, Runnable done) {
        Handler main = new Handler(Looper.getMainLooper());
        StringBuilder out = new StringBuilder();
        short[] pcm = null;
        String sourceName = null;
        double peak = -120;
        try {
            if (live != null && live.inCall()) {
                // Borrow the call's microphone for 3 seconds.
                short[][] got = {null};
                java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
                if (!live.captureNext(3000, b -> { got[0] = b; latch.countDown(); })) {
                    main.post(() -> result.setText("The call is listening with the phone's speech recognizer right now. End the call, then run Mic test."));
                    return;
                }
                main.post(() -> now.setText("Recording from the call's microphone\u2026 talk now"));
                for (int i = 0; i < 40 && latch.getCount() > 0; i++) {
                    Thread.sleep(100);
                    int p = (int) Math.min(100, (i + 1) * 100 / 30);
                    main.post(() -> bar.setProgress(p));
                }
                latch.await(1500, java.util.concurrent.TimeUnit.MILLISECONDS);
                pcm = got[0];
                sourceName = live.micSource() + " (the call's)";
                if (pcm == null) { main.post(() -> result.setText("The call didn't hand over any audio. End the call and run Mic test again.")); return; }
                peak = Phantom.speechDb(pcm);
            } else {
                ListenService.hold(a, "mictest", true);   // pause the wake word so the test gets the mic
                Thread.sleep(400);
                List<Integer> order = MicDoctor.order(a);
                for (int k = 0; k < order.size() && open[0]; k++) {
                    int src = order.get(k);
                    AudioRecord rec = MicDoctor.open(src);
                    String sn = MicDoctor.name(src);
                    if (rec == null) { out.append(sn).append(": wouldn't open\n"); continue; }
                    main.post(() -> now.setText("Recording with " + sn + "\u2026 talk now"));
                    short[] buf = new short[MicDoctor.RATE * 3];
                    short[] frame = new short[800];
                    int len = 0;
                    MicDoctor.DeadCheck dead = new MicDoctor.DeadCheck(1500);
                    boolean wasDead = false;
                    try {
                        while (len < buf.length && open[0]) {
                            int n = rec.read(frame, 0, Math.min(frame.length, buf.length - len));
                            if (n < 0) { wasDead = true; break; }
                            if (n == 0) continue;
                            System.arraycopy(frame, 0, buf, len, n);
                            len += n;
                            double db = MicDoctor.db(frame, n);
                            if (dead.feed(db, n)) { wasDead = true; break; }
                            int p = pct(db);
                            String t = String.format(Locale.US, "%s: %.0f dBFS (%s)", sn, db, verdict(db));
                            main.post(() -> { bar.setProgress(p); now.setText(t); });
                        }
                    } finally {
                        MicDoctor.close(rec);
                    }
                    if (wasDead) { out.append(sn).append(": silent (no sound at all), trying the next source\n"); MicDoctor.log("Mic test: " + sn + " silent"); continue; }
                    pcm = java.util.Arrays.copyOf(buf, len);
                    sourceName = sn;
                    MicDoctor.remember(a, src);
                    break;
                }
                ListenService.hold(a, "mictest", false);
            }
            if (pcm == null || pcm.length == 0) {
                String msg = out + "\nNo microphone source gave any sound. Check that nothing covers the mic, that Microphone access "
                        + "is on in quick settings, and that no other app is recording. Then tap Copy diagnostics.";
                MicDoctor.log("Mic test: every source silent");
                main.post(() -> result.setText(msg));
                return;
            }
            peak = Phantom.speechDb(pcm);
            double pk = peak;
            out.append("Microphone that worked: ").append(sourceName).append('\n');
            out.append(String.format(Locale.US, "Loudest: %.0f dBFS (%s)\n", pk, verdict(pk)));
            main.post(() -> now.setText("Playing it back\u2026"));
            playBack(pcm);
            main.post(() -> now.setText("Writing it down\u2026"));
            // Recognizers in the order a call uses them.
            byte[] wav = AiClient.wav(pcm, MicDoctor.RATE);
            String text = null, how = null;
            if (ai != null && ai.canTranscribe()) {
                String name = ai.offlineNow() ? "Offline speech (Vosk)" : ai.gemini() ? "Gemini" : "OpenAI";
                try {
                    String t = ai.transcribe(wav);
                    if (t != null && !t.trim().isEmpty()) { text = t.trim(); how = name; }
                    else out.append(name).append(": heard no words\n");
                } catch (Exception e) {
                    out.append(name).append(": failed \u2013 ").append(LiveConversation.whyFailed(e)).append('\n');
                }
            } else out.append("Cloud transcription: no AI key set (Settings > AI service, or Restore my keys)\n");
            if (text == null && ai != null && !ai.offlineNow() && VoskModels.haveSpeech(a)) {
                try {
                    String t = ai.transcribeOffline(wav);
                    if (t != null && !t.trim().isEmpty()) { text = t.trim(); how = "Offline speech (Vosk)"; }
                    else out.append("Offline speech (Vosk): heard no words\n");
                } catch (Exception e) { out.append("Offline speech (Vosk): failed\n"); }
            }
            if (text == null) {
                String t = PhoneStt.transcribePcm(a, pcm, 9000);
                if (t != null && !t.isEmpty()) { text = t; how = "Phone recognizer"; }
                else out.append("Phone recognizer: ").append(t == null ? (PhoneStt.canTakeRecordedAudio(a) ? "couldn't take recorded audio" : "needs Android 13+ for recorded audio (calls still use it live)") : "heard no words").append('\n');
            }
            if (text != null) {
                out.append("Recognizer that worked: ").append(how).append('\n');
                out.append("Heard: \u201C").append(text).append("\u201D\n");
                if (WakeWord.asksCanYouHear(text)) out.append("\nShe'd answer: \u201C").append(LiveConversation.HEAR_YOU).append("\u201D\n");
            } else {
                out.append("\nNo recognizer wrote anything down.").append(pk < -55 ? " The recording is nearly silent: the mic isn't picking you up." : "")
                        .append('\n');
            }
            MicDoctor.log(String.format(Locale.US, "Mic test: %s, loudest %.0f dBFS, recognizer %s%s", sourceName, pk,
                    how == null ? "none" : how, text == null ? "" : ", heard: " + text));
            String msg = out.toString().trim();
            main.post(() -> { result.setText(msg); now.setText(""); bar.setProgress(0); });
        } catch (Exception e) {
            main.post(() -> result.setText("Mic test stopped: " + e.getClass().getSimpleName()));
        } finally {
            if (!(live != null && live.inCall())) ListenService.hold(a, "mictest", false);
            main.post(done);
        }
    }

    private static void playBack(short[] pcm) {
        AudioTrack t = null;
        try {
            int bytes = pcm.length * 2;
            t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(MicDoctor.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(Math.max(bytes, AudioTrack.getMinBufferSize(MicDoctor.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)))
                    .setTransferMode(AudioTrack.MODE_STATIC).build();
            t.write(pcm, 0, pcm.length);
            t.play();
            Thread.sleep(pcm.length * 1000L / MicDoctor.RATE + 250);
        } catch (Exception ignored) {
        } finally {
            if (t != null) try { t.stop(); t.release(); } catch (Exception ignored) { }
        }
    }
}
