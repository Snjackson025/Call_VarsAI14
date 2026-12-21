package com.snjackson.callvars;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.VideoView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * AI music and video through the user's own Replicate account: a song (default meta/musicgen), a short video
 * (default minimax/video-01), or a music video that makes both and plays them together. Every generation is
 * approved on screen first because it spends the user's Replicate credits.
 */
final class MediaGen {
    static final String DEFAULT_MUSIC = "meta/musicgen", DEFAULT_VIDEO = "minimax/video-01";
    private static final String API = "https://api.replicate.com/v1";

    private final Activity a;
    private final Features.Host host;
    private final SharedPreferences prefs;

    MediaGen(Activity a, Features.Host host, SharedPreferences prefs) {
        this.a = a;
        this.host = host;
        this.prefs = prefs;
    }

    private String token() { return SecureStore.replicateToken(a); }
    String musicModel() { String m = prefs.getString("replicate_music_model", "").trim(); return m.isEmpty() ? DEFAULT_MUSIC : m; }
    String videoModel() { String m = prefs.getString("replicate_video_model", "").trim(); return m.isEmpty() ? DEFAULT_VIDEO : m; }

    private String notReady() {
        return token().isEmpty() ? "No Replicate token yet. The user can add one in Settings > AI video & music (replicate.com/account/api-tokens)." : null;
    }

    String song(String prompt, int seconds) throws Exception {
        String err = notReady();
        if (err != null) return err;
        int secs = Math.max(4, Math.min(30, seconds <= 0 ? 15 : seconds));
        if (!Approvals.ask(a, "Make a song with Replicate?", "Model: " + musicModel() + "\nLength: " + secs + " s\nPrompt: " + prompt
                + "\n\nThis uses your Replicate credits.", "Generate"))
            return "The user didn't approve it, so nothing was generated or charged.";
        host.status("Composing the song...");
        File f = makeSong(prompt, secs);
        host.status("");
        play(null, f, prompt);
        return "Made the song and it's playing. Saved as media/generated/" + f.getName() + ".";
    }

    String video(String prompt) throws Exception {
        String err = notReady();
        if (err != null) return err;
        String bad = VideoFix.preflightReplicate(token(), videoModel(), prompt);
        if (bad != null) return bad;
        if (!Approvals.ask(a, "Make a video with Replicate?", "Model: " + videoModel() + "\nPrompt: " + prompt
                + "\n\nThis uses your Replicate credits and can take a few minutes.", "Generate"))
            return "The user didn't approve it, so nothing was generated or charged.";
        host.status("Making the video (a few minutes)...");
        File f = makeVideo(prompt);
        host.status("");
        play(f, null, prompt);
        return "Made the video and it's playing. Saved as media/generated/" + f.getName() + ".";
    }

    String musicVideo(String videoPrompt, String songPrompt, int seconds) throws Exception {
        String err = notReady();
        if (err != null) return err;
        int secs = Math.max(4, Math.min(30, seconds <= 0 ? 10 : seconds));
        String sp = songPrompt == null || songPrompt.isEmpty() ? videoPrompt : songPrompt;
        if (!Approvals.ask(a, "Make a music video with Replicate?", "Video model: " + videoModel() + "\nVideo: " + videoPrompt
                + "\n\nMusic model: " + musicModel() + " (" + secs + " s)\nSong: " + sp
                + "\n\nThis runs two generations on your Replicate credits and can take a few minutes.", "Generate both"))
            return "The user didn't approve it, so nothing was generated or charged.";
        host.status("Making the song and the video...");
        ExecutorService ex = Executors.newFixedThreadPool(2);
        try {
            Future<File> song = ex.submit(() -> makeSong(sp, secs));
            Future<File> vid = ex.submit(() -> makeVideo(videoPrompt));
            File s = song.get(), v = vid.get();
            host.status("");
            play(v, s, videoPrompt);
            return "The music video is playing: media/generated/" + v.getName() + " with media/generated/" + s.getName() + ".";
        } finally {
            ex.shutdownNow();
        }
    }

    private File makeSong(String prompt, int secs) throws Exception {
        JSONObject in = new JSONObject().put("prompt", prompt).put("duration", secs).put("output_format", "mp3")
                .put("model_version", "stereo-melody-large");
        return download(run(musicModel(), in, 600), "song", ".mp3");
    }

    private File makeVideo(String prompt) throws Exception {
        String bad = VideoFix.preflightReplicate(token(), videoModel(), prompt);
        if (bad != null) throw new Exception(bad);
        JSONObject in = VideoFix.replicateVideoInput(videoModel(), prompt, null);
        File f = download(run(videoModel(), in, 900), "video", ".mp4");
        String[] note = {""};
        File withSound = VideoFix.addSoundIfSilent(a, f, note);   // v4.9.24: Replicate video models return silent MP4s
        host.status(note[0]);
        return withSound;
    }

    /** Runs a Replicate model and returns the first output URL. */
    String run(String model, JSONObject input, int timeoutSec) throws Exception {
        Object out = runRaw(model, input, timeoutSec);
        if (out instanceof JSONArray) out = ((JSONArray) out).opt(((JSONArray) out).length() - 1);
        if (out instanceof JSONObject) out = ((JSONObject) out).optString("url", ((JSONObject) out).optString("video", ""));
        String url = out == null ? "" : String.valueOf(out);
        if (!url.startsWith("http")) throw new Exception("Replicate returned no file");
        return url;
    }

    boolean ready() { return !token().isEmpty(); }

    /** 4.0: runs a Replicate model and returns its raw output (a URL, a list of URLs, or an object of named URLs). */
    Object runRaw(String model, JSONObject input, int timeoutSec) throws Exception {
        String[] mv = model.split(":", 2);
        JSONObject pred;
        if (mv.length == 2) {
            pred = new JSONObject(http("POST", API + "/predictions", new JSONObject().put("version", mv[1]).put("input", input)));
        } else {
            try {
                pred = new JSONObject(http("POST", API + "/models/" + model + "/predictions", new JSONObject().put("input", input)));
            } catch (Exception e) {
                // v4.9.24: never resend after a 4xx (bad request, key, credit) - only when the model needs a version id.
                int hc = VideoFix.httpCode(e.getMessage());
                if (VideoFix.isClientError(hc) && hc != 404) throw e;
                // Community models need a version id.
                JSONObject m = new JSONObject(http("GET", API + "/models/" + model, null));
                JSONObject latest = m.optJSONObject("latest_version");
                if (latest == null) throw e;
                pred = new JSONObject(http("POST", API + "/predictions", new JSONObject().put("version", latest.getString("id")).put("input", input)));
            }
        }
        String get = pred.getJSONObject("urls").getString("get");
        long end = System.currentTimeMillis() + timeoutSec * 1000L;
        while (true) {
            String st = pred.optString("status");
            if ("succeeded".equals(st)) break;
            if ("failed".equals(st) || "canceled".equals(st))
                throw new Exception("Replicate " + st + ": " + pred.optString("error", ""));
            if (System.currentTimeMillis() > end) throw new Exception("Replicate took too long");
            Thread.sleep(3000);
            pred = new JSONObject(http("GET", get, null));
        }
        return pred.opt("output");
    }

    /** 4.0: downloads a file into a given place. */
    static File downloadTo(String url, File f) throws Exception {
        f.getParentFile().mkdirs();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(120000);
        try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
        return f;
    }

    private File download(String url, String kind, String ext) throws Exception {
        File dir = new File(host.tools().workspace(), "media/generated");
        dir.mkdirs();
        File f = new File(dir, kind + "-" + System.currentTimeMillis() + ext);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(120000);
        try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
        return f;
    }

    private String http(String method, String url, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(90000);
        c.setRequestProperty("Authorization", "Bearer " + token());
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Prefer", "wait=50");
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
        }
        String text = out.toString("UTF-8");
        if (code >= 400) throw new Exception(VideoFix.explain("Replicate", code, text));
        return text;
    }

    /** Plays a video (looping, muted when a song plays with it) and/or a song, with Share buttons. */
    void play(File video, File song, String title) {
        a.runOnUiThread(() -> {
            Dialog dlg = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            FrameLayout box = new FrameLayout(a);
            MediaPlayer[] music = new MediaPlayer[1];
            if (video != null) {
                VideoView vv = new VideoView(a);
                vv.setVideoURI(Uri.fromFile(video));
                vv.setOnPreparedListener(mp -> {
                    mp.setLooping(true);
                    if (song != null) mp.setVolume(0f, 0f);
                    vv.start();
                });
                box.addView(vv, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
            } else {
                box.addView(Ui.label(a, "♪ " + title, 22, 0xFFFFFFFF), new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            }
            if (song != null) {
                try {
                    MediaPlayer mp = new MediaPlayer();
                    mp.setDataSource(song.getAbsolutePath());
                    mp.setLooping(video != null);
                    mp.prepare();
                    mp.start();
                    music[0] = mp;
                } catch (Exception e) {
                    host.status("Couldn't play the song: " + e.getMessage());
                }
            }
            LinearLayout btns = new LinearLayout(a);
            btns.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
            if (video != null) btns.addView(Ui.pill(a, "Share video", 0xCC34C759, v -> Backup.shareFile(a, video, "video/mp4", "Share video")));
            if (song != null) btns.addView(Ui.pill(a, "Share song", 0xCC34C759, v -> Backup.shareFile(a, song, "audio/mpeg", "Share song")));
            // 4.4.3: report AI-generated video / music (Google Play AI-content policy).
            btns.addView(Ui.pill(a, "Report", 0xCCFF3B30, v -> AiReport.show(a, video != null ? "Generated video" : "Generated music",
                    (title == null ? "" : title + "\n") + "[" + (video != null ? "video " + video.getName() : "") + (song != null ? " song " + song.getName() : "") + "]",
                    () -> {
                        if (video != null) AiReport.markHidden(a, video.getAbsolutePath());
                        if (song != null) AiReport.markHidden(a, song.getAbsolutePath());
                        dlg.dismiss();
                    })));
            Button close = Ui.pill(a, "Close", 0xCC000000, v -> dlg.dismiss());
            btns.addView(close);
            box.addView(btns, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            dlg.setOnDismissListener(d -> {
                if (music[0] != null) try { music[0].release(); } catch (Exception ignored) {}
            });
            dlg.setContentView(Ui.safe(box));
            dlg.show();
        });
    }
}
