package com.snjackson.callvars;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v4.9.28 Pack 2: Creditless Local Video Maker. Real MP4s made on the phone with zero API credits:
 * photos or styled text scene cards, Ken Burns zoom/pan, wrapped cinema titles, drawn with Canvas/Bitmap,
 * encoded to H.264 with MediaCodec and written with MediaMuxer, plus an AAC track (ambient music bed and/or
 * on-device male TTS narration) encoded with MediaCodec and muxed into the same MP4.
 */
final class CreditlessVideo {
    static final int FPS = 24;
    static final int RATE = 44100;

    static final class Scene {
        String text = "";
        String image = "";      // absolute path of a photo, or empty for a text card
        double seconds = 4;
        Scene() {}
        Scene(String text, String image, double seconds) { this.text = text == null ? "" : text; this.image = image == null ? "" : image; this.seconds = seconds; }
    }

    static final class Theme {
        final String id, label; final int top, bottom, accent, text;
        Theme(String id, String label, int top, int bottom, int accent, int text) { this.id = id; this.label = label; this.top = top; this.bottom = bottom; this.accent = accent; this.text = text; }
    }

    static final Theme[] THEMES = {
            new Theme("obsidian_gold", "Obsidian Gold", 0xFF050505, 0xFF1C1608, 0xFFD4AF37, 0xFFFFF7E0),
            new Theme("neon_cyan", "Neon Cyan", 0xFF020617, 0xFF06283D, 0xFF22D3EE, 0xFFFFFFFF),
            new Theme("cinematic_noir", "Cinematic Noir", 0xFF000000, 0xFF2A2A2A, 0xFFE5E7EB, 0xFFFFFFFF),
            new Theme("warm_sunset", "Warm Sunset", 0xFF3B0A2A, 0xFFB4451B, 0xFFFBBF24, 0xFFFFFBEB),
    };

    static Theme theme(String id) {
        String k = id == null ? "" : id.toLowerCase(Locale.ROOT).replace(' ', '_');
        for (Theme t : THEMES) if (t.id.equals(k) || t.label.toLowerCase(Locale.ROOT).equals(id == null ? "" : id.toLowerCase(Locale.ROOT))) return t;
        return THEMES[0];
    }

    static int[] size(String aspect) {
        if ("9:16".equals(aspect)) return new int[]{720, 1280};
        if ("1:1".equals(aspect)) return new int[]{1080, 1080};
        return new int[]{1280, 720};
    }

    static double clampSeconds(double s) { if (Double.isNaN(s) || s <= 0) return 4; return Math.max(1, Math.min(30, s)); }

    /**
     * Splits a scene script into scenes. Scenes are separated by blank lines; when the script has no blank
     * line, every non-empty line is its own scene. Leading numbering ("1." / "2)") is removed.
     */
    static List<String> splitScript(String script) {
        List<String> out = new ArrayList<>();
        String s = script == null ? "" : script.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (s.isEmpty()) return out;
        String[] parts = s.matches("(?s).*\\n\\s*\\n.*") ? s.split("\\n\\s*\\n+") : s.split("\\n");
        for (String p : parts) {
            StringBuilder b = new StringBuilder();
            for (String line : p.split("\\n")) {
                String x = line.replaceFirst("^\\s*(\\d+[.):]|[-*])\\s*", "").trim();
                if (x.isEmpty()) continue;
                if (b.length() > 0) b.append(' ');
                b.append(x);
            }
            if (b.length() > 0) out.add(b.toString());
        }
        return out;
    }

    /** Builds the scene list: photos first (in order, each with its caption line if given), then text scenes. */
    static List<Scene> buildScenes(String script, List<String> photos, double secondsEach) {
        double secs = clampSeconds(secondsEach);
        List<Scene> out = new ArrayList<>();
        List<String> texts = splitScript(script);
        int n = photos == null ? 0 : photos.size();
        for (int i = 0; i < n; i++) out.add(new Scene(i < texts.size() ? texts.get(i) : "", photos.get(i), secs));
        for (int i = n; i < texts.size(); i++) out.add(new Scene(texts.get(i), "", secs));
        return out;
    }

    static double totalSeconds(List<Scene> scenes) { double t = 0; for (Scene s : scenes) t += clampSeconds(s.seconds); return t; }

    /** Start time of each scene in seconds. */
    static double[] starts(List<Scene> scenes) {
        double[] st = new double[scenes.size()];
        double t = 0;
        for (int i = 0; i < scenes.size(); i++) { st[i] = t; t += clampSeconds(scenes.get(i).seconds); }
        return st;
    }

    static int framesFor(double seconds) { return Math.max(1, (int) Math.round(clampSeconds(seconds) * FPS)); }

    /** Ken Burns transform for scene index at progress u (0..1): {scale, panX fraction, panY fraction}. */
    static double[] kenBurns(int index, double u) {
        u = Math.max(0, Math.min(1, u));
        double e = u * u * (3 - 2 * u);
        boolean zoomIn = index % 2 == 0;
        double scale = zoomIn ? 1.0 + 0.14 * e : 1.14 - 0.14 * e;
        double dir = (index % 4 < 2) ? 1 : -1;
        return new double[]{scale, dir * (e - 0.5) * 0.06, (zoomIn ? -1 : 1) * (e - 0.5) * 0.04};
    }

    /** Greedy word wrap using a width function (pure, testable). Long words are split by characters. */
    interface Measure { float width(String s); }
    static List<String> wrap(String text, float maxWidth, Measure m) {
        List<String> lines = new ArrayList<>();
        if (text == null) return lines;
        for (String para : text.split("\\n")) {
            String cur = "";
            for (String w : para.trim().split("\\s+")) {
                if (w.isEmpty()) continue;
                String cand = cur.isEmpty() ? w : cur + " " + w;
                if (m.width(cand) <= maxWidth) { cur = cand; continue; }
                if (!cur.isEmpty()) { lines.add(cur); cur = ""; }
                while (m.width(w) > maxWidth && w.length() > 1) {
                    int k = w.length() - 1;
                    while (k > 1 && m.width(w.substring(0, k)) > maxWidth) k--;
                    lines.add(w.substring(0, k));
                    w = w.substring(k);
                }
                cur = w;
            }
            if (!cur.isEmpty()) lines.add(cur);
        }
        return lines;
    }

    // ------------------------------------------------------------ drawing

    static Bitmap loadPhoto(String path, int maxSide) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / s > maxSide * 2) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeFile(path, o2);
        } catch (Throwable t) { return null; }
    }

    static void drawFrame(Canvas c, int w, int h, Scene sc, Bitmap photo, int index, double u, Theme th) {
        double[] kb = kenBurns(index, u);
        c.drawColor(Color.BLACK);
        if (photo != null) {
            float cover = Math.max(w / (float) photo.getWidth(), h / (float) photo.getHeight()) * (float) kb[0];
            float dw = photo.getWidth() * cover, dh = photo.getHeight() * cover;
            float left = (w - dw) / 2f + (float) kb[1] * w, top = (h - dh) / 2f + (float) kb[2] * h;
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            c.drawBitmap(photo, null, new RectF(left, top, left + dw, top + dh), p);
            // subtle dark gradient at the bottom so subtitles stay readable
            if (!sc.text.isEmpty()) {
                Paint g = new Paint();
                g.setShader(new LinearGradient(0, h * 0.55f, 0, h, 0x00000000, 0xCC000000, Shader.TileMode.CLAMP));
                c.drawRect(0, h * 0.55f, w, h, g);
            }
        } else {
            Paint bg = new Paint();
            bg.setShader(new LinearGradient(0, 0, w, h, th.top, th.bottom, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, bg);
            // slow moving accent glow
            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
            glow.setColor(th.accent); glow.setAlpha(38);
            float gx = (float) (w * (0.2 + 0.6 * u)), gy = (float) (h * (index % 2 == 0 ? 0.25 : 0.75));
            c.drawCircle(gx, gy, Math.min(w, h) * (float) (0.35 * kb[0]), glow);
            Paint bar = new Paint(); bar.setColor(th.accent);
            c.drawRect(0, 0, w, Math.max(6, h / 120f), bar);
            c.drawRect(0, h - Math.max(6, h / 120f), w, h, bar);
        }
        if (sc.text.isEmpty()) return;
        boolean card = photo == null;
        float base = Math.min(w, h);
        float ts = card ? base * 0.075f : base * 0.052f;
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create(card ? Typeface.SERIF : Typeface.SANS_SERIF, Typeface.BOLD));
        tp.setTextSize(ts);
        List<String> lines = wrap(sc.text, w * 0.86f, tp::measureText);
        while (lines.size() > (card ? 8 : 4) && ts > base * 0.03f) { ts *= 0.9f; tp.setTextSize(ts); lines = wrap(sc.text, w * 0.86f, tp::measureText); }
        float lh = ts * 1.25f;
        float total = lh * lines.size();
        float y = card ? (h - total) / 2f + ts : h - h * 0.08f - total + ts;
        float alpha = (float) Math.min(1, u / 0.15);   // gentle fade-in of the title
        for (String line : lines) {
            float x = (w - tp.measureText(line)) / 2f;
            Paint stroke = new Paint(tp);
            stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeWidth(ts * 0.14f); stroke.setColor(Color.BLACK);
            stroke.setAlpha((int) (230 * alpha));
            c.drawText(line, x, y, stroke);
            tp.setColor(card ? th.text : Color.WHITE); tp.setAlpha((int) (255 * alpha));
            c.drawText(line, x, y, tp);
            y += lh;
        }
        if (card) {
            Paint acc = new Paint(); acc.setColor(th.accent); acc.setAlpha((int) (255 * alpha));
            float lw = w * 0.18f, ly = (h - total) / 2f - ts * 0.9f;
            c.drawRect((w - lw) / 2f, ly, (w + lw) / 2f, ly + Math.max(4, ts * 0.08f), acc);
        }
    }

    // ------------------------------------------------------------ audio

    /** Mixes the ambient music bed and per-scene narration into one mono 44.1 kHz PCM track. */
    static short[] mixAudio(double totalSec, boolean music, List<short[]> narration, double[] narrationAt) {
        int n = (int) Math.ceil(totalSec * RATE);
        float[] mix = new float[n];
        boolean hasVoice = narration != null && !narration.isEmpty();
        if (music) {
            short[] bed = VideoFix.ambientPcm(totalSec + 0.1, RATE);
            float g = hasVoice ? 0.126f : 0.6f;
            for (int i = 0; i < n && i < bed.length; i++) mix[i] += bed[i] * g;
        }
        if (hasVoice) for (int k = 0; k < narration.size(); k++) {
            short[] v = narration.get(k);
            if (v == null) continue;
            int off = (int) Math.round(narrationAt[k] * RATE);
            for (int i = 0; i < v.length && off + i < n; i++) if (off + i >= 0) mix[off + i] += v[i] * 0.95f;
        }
        short[] out = new short[n];
        for (int i = 0; i < n; i++) out[i] = (short) Math.max(-32767, Math.min(32767, Math.round(mix[i])));
        return out;
    }

    interface Progress { void progress(int percent, String stage); }

    /**
     * Renders the scenes to a real H.264 MP4 at out. audio may be null for a silent video.
     * Returns out. Throws with a readable message on failure.
     */
    static File render(Context c, List<Scene> scenes, String aspect, String themeId, short[] audio, File out, Progress progress) throws Exception {
        if (scenes == null || scenes.isEmpty()) throw new Exception("Add at least one photo or one scene line.");
        int[] wh = size(aspect);
        int w = wh[0], h = wh[1];
        Theme th = theme(themeId);
        File dir = out.getParentFile(); dir.mkdirs();
        File vTmp = new File(dir, out.getName() + ".video.tmp.mp4");
        File aTmp = new File(dir, out.getName() + ".audio.tmp.mp4");
        try {
            encodeVideo(scenes, w, h, th, vTmp, progress);
            boolean withAudio = audio != null && audio.length > 0;
            if (withAudio) { if (progress != null) progress.progress(90, "Encoding sound"); encodeAudio(audio, aTmp); }
            if (progress != null) progress.progress(95, "Writing MP4");
            remux(vTmp, withAudio ? aTmp : null, out);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            vTmp.delete();
            //noinspection ResultOfMethodCallIgnored
            aTmp.delete();
        }
        if (!out.isFile() || out.length() < 1000) throw new Exception("The video file was not written.");
        if (progress != null) progress.progress(100, "Done");
        return out;
    }

    static void encodeVideo(List<Scene> scenes, int w, int h, Theme th, File out, Progress progress) throws Exception {
        MediaFormat fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, Math.max(2_500_000, w * h * 4));
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        MediaMuxer muxer = null;
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int[] track = {-1};
            boolean[] started = {false};
            Bitmap frame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            int[] px = new int[w * h];
            int totalFrames = 0;
            for (Scene s : scenes) totalFrames += framesFor(s.seconds);
            long frameIndex = 0;
            for (int si = 0; si < scenes.size(); si++) {
                Scene s = scenes.get(si);
                Bitmap photo = s.image.isEmpty() ? null : loadPhoto(s.image, Math.max(w, h));
                int nf = framesFor(s.seconds);
                for (int f = 0; f < nf; f++) {
                    double u = nf <= 1 ? 0 : f / (double) (nf - 1);
                    drawFrame(canvas, w, h, s, photo, si, u, th);
                    frame.getPixels(px, 0, w, 0, 0, w, h);
                    long pts = frameIndex * 1_000_000L / FPS;
                    queueFrame(codec, muxer, track, started, px, w, h, pts, false);
                    frameIndex++;
                    if (progress != null && frameIndex % 6 == 0) progress.progress((int) (85 * frameIndex / Math.max(1, totalFrames)), "Rendering frame " + frameIndex + " of " + totalFrames);
                }
                if (photo != null) photo.recycle();
            }
            queueFrame(codec, muxer, track, started, null, w, h, frameIndex * 1_000_000L / FPS, true);
            frame.recycle();
            if (started[0]) muxer.stop();
            else throw new Exception("The video encoder produced no frames.");
        } finally {
            try { codec.stop(); } catch (Exception ignored) { }
            try { codec.release(); } catch (Exception ignored) { }
            if (muxer != null) try { muxer.release(); } catch (Exception ignored) { }
        }
    }

    static void queueFrame(MediaCodec codec, MediaMuxer muxer, int[] track, boolean[] started, int[] px, int w, int h, long pts, boolean eos) throws Exception {
        boolean queued = false;
        while (!queued) {
            int in = codec.dequeueInputBuffer(10_000);
            if (in >= 0) {
                if (eos) {
                    codec.queueInputBuffer(in, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                } else {
                    android.media.Image img = codec.getInputImage(in);
                    int bytes;
                    if (img != null) { fillYuv(img, px, w, h); bytes = w * h * 3 / 2; }
                    else {
                        ByteBuffer bb = codec.getInputBuffer(in);
                        bb.clear();
                        bytes = w * h * 3 / 2;
                        fillYuvBuffer(bb, px, w, h);
                    }
                    codec.queueInputBuffer(in, 0, bytes, pts, 0);
                }
                queued = true;
            }
            drain(codec, muxer, track, started, eos, false);
        }
        if (eos) {
            long t0 = System.currentTimeMillis();
            while (!drain(codec, muxer, track, started, true, true) && System.currentTimeMillis() - t0 < 60_000) { }
        }
    }

    /** Drains encoder output. Returns true when end-of-stream was seen. */
    static boolean drain(MediaCodec codec, MediaMuxer muxer, int[] track, boolean[] started, boolean waitEos, boolean block) throws Exception {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int o = codec.dequeueOutputBuffer(info, block ? 10_000 : 0);
            if (o == MediaCodec.INFO_TRY_AGAIN_LATER) return false;   // caller retries with its own timeout
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (started[0]) throw new Exception("Encoder format changed twice.");
                track[0] = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
                started[0] = true;
                continue;
            }
            if (o < 0) continue;
            ByteBuffer buf = codec.getOutputBuffer(o);
            if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
            if (info.size > 0 && started[0]) {
                buf.position(info.offset);
                buf.limit(info.offset + info.size);
                muxer.writeSampleData(track[0], buf, info);
            }
            boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            codec.releaseOutputBuffer(o, false);
            if (eos) return true;
        }
    }

    static void fillYuv(android.media.Image img, int[] px, int w, int h) {
        android.media.Image.Plane[] pl = img.getPlanes();
        ByteBuffer y = pl[0].getBuffer(), u = pl[1].getBuffer(), v = pl[2].getBuffer();
        int yStride = pl[0].getRowStride(), yPix = pl[0].getPixelStride();
        int uStride = pl[1].getRowStride(), uPix = pl[1].getPixelStride();
        int vStride = pl[2].getRowStride(), vPix = pl[2].getPixelStride();
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            int p = px[j * w + i];
            int r = (p >> 16) & 0xff, g = (p >> 8) & 0xff, b = p & 0xff;
            int yy = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
            y.put(j * yStride + i * yPix, (byte) Math.min(255, yy));
            if ((j & 1) == 0 && (i & 1) == 0) {
                int uu = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                int vv = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                u.put((j / 2) * uStride + (i / 2) * uPix, (byte) Math.max(0, Math.min(255, uu)));
                v.put((j / 2) * vStride + (i / 2) * vPix, (byte) Math.max(0, Math.min(255, vv)));
            }
        }
    }

    /** Fallback: NV12 (Y plane then interleaved UV). */
    static void fillYuvBuffer(ByteBuffer bb, int[] px, int w, int h) {
        int fs = w * h;
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            int p = px[j * w + i];
            int r = (p >> 16) & 0xff, g = (p >> 8) & 0xff, b = p & 0xff;
            bb.put(j * w + i, (byte) Math.min(255, ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16));
            if ((j & 1) == 0 && (i & 1) == 0) {
                int uu = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                int vv = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                int pos = fs + (j / 2) * w + i;
                bb.put(pos, (byte) Math.max(0, Math.min(255, uu)));
                bb.put(pos + 1, (byte) Math.max(0, Math.min(255, vv)));
            }
        }
    }

    static void encodeAudio(short[] pcm, File out) throws Exception {
        MediaFormat fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1);
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
        fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
        MediaCodec codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        MediaMuxer muxer = null;
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int[] track = {-1};
            boolean[] started = {false};
            int pos = 0;
            final int chunk = 1024; // samples per AAC-sized input
            boolean eosSent = false;
            long t0 = System.currentTimeMillis();
            while (!eosSent) {
                int in = codec.dequeueInputBuffer(10_000);
                if (in >= 0) {
                    ByteBuffer bb = codec.getInputBuffer(in);
                    bb.clear();
                    if (pos >= pcm.length) {
                        codec.queueInputBuffer(in, 0, 0, pos * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        eosSent = true;
                    } else {
                        int n = Math.min(chunk, pcm.length - pos);
                        n = Math.min(n, bb.remaining() / 2);
                        for (int i = 0; i < n; i++) bb.putShort(pcm[pos + i]);
                        codec.queueInputBuffer(in, 0, n * 2, pos * 1_000_000L / RATE, 0);
                        pos += n;
                    }
                }
                if (!eosSent) drain(codec, muxer, track, started, false, false);
                if (System.currentTimeMillis() - t0 > 300_000) throw new Exception("Sound encoding took too long.");
            }
            t0 = System.currentTimeMillis();
            while (!drain(codec, muxer, track, started, true, true) && System.currentTimeMillis() - t0 < 60_000) { }
            if (started[0]) muxer.stop(); else throw new Exception("The sound encoder produced no output.");
        } finally {
            try { codec.stop(); } catch (Exception ignored) { }
            try { codec.release(); } catch (Exception ignored) { }
            if (muxer != null) try { muxer.release(); } catch (Exception ignored) { }
        }
    }

    /** Copies the video track (and audio track if present) into one MP4 with MediaMuxer. */
    static void remux(File video, File audio, File out) throws Exception {
        MediaExtractor ve = new MediaExtractor(), ae = audio == null ? null : new MediaExtractor();
        MediaMuxer mux = null;
        try {
            ve.setDataSource(video.getAbsolutePath());
            int vt = -1;
            for (int i = 0; i < ve.getTrackCount(); i++) if (ve.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("video/")) { vt = i; break; }
            if (vt < 0) throw new Exception("No video track was encoded.");
            ve.selectTrack(vt);
            mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int mv = mux.addTrack(ve.getTrackFormat(vt));
            int ma = -1, at = -1;
            if (ae != null) {
                ae.setDataSource(audio.getAbsolutePath());
                for (int i = 0; i < ae.getTrackCount(); i++) if (ae.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("audio/")) { at = i; break; }
                if (at >= 0) { ae.selectTrack(at); ma = mux.addTrack(ae.getTrackFormat(at)); }
            }
            mux.start();
            copyTrack(ve, mux, mv);
            if (ma >= 0) copyTrack(ae, mux, ma);
            mux.stop();
        } finally {
            try { ve.release(); } catch (Exception ignored) { }
            if (ae != null) try { ae.release(); } catch (Exception ignored) { }
            if (mux != null) try { mux.release(); } catch (Exception ignored) { }
        }
    }

    static void copyTrack(MediaExtractor ex, MediaMuxer mux, int track) {
        ByteBuffer buf = ByteBuffer.allocate(4 * 1024 * 1024);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int n = ex.readSampleData(buf, 0);
            if (n < 0) break;
            info.offset = 0;
            info.size = n;
            info.presentationTimeUs = ex.getSampleTime();
            info.flags = (ex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
            mux.writeSampleData(track, buf, info);
            ex.advance();
        }
    }

    /** Narration: speaks each scene's text with the phone's male voice into a WAV. Returns mono 44.1k PCM per scene (null when empty). */
    static List<short[]> narrate(android.app.Activity a, List<Scene> scenes, File tmpDir) throws Exception {
        List<short[]> out = new ArrayList<>();
        tmpDir.mkdirs();
        for (int i = 0; i < scenes.size(); i++) {
            String t = scenes.get(i).text.trim();
            if (t.isEmpty()) { out.add(null); continue; }
            File wav = speakMale(a, t, new File(tmpDir, "narration-" + i + ".wav"));
            Object[] r = StudioAudio.readWav(wav);
            short[] pcm = (short[]) r[0];
            int rate = (Integer) r[1];
            out.add(rate == RATE ? pcm : StudioAudio.resample(pcm, rate, RATE));
            //noinspection ResultOfMethodCallIgnored
            wav.delete();
        }
        return out;
    }

    static File speakMale(android.app.Activity a, String text, File out) throws Exception {
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1), done = new java.util.concurrent.CountDownLatch(1);
        android.speech.tts.TextToSpeech[] t = new android.speech.tts.TextToSpeech[1];
        boolean[] ok = {false};
        t[0] = new android.speech.tts.TextToSpeech(a.getApplicationContext(), s -> { ok[0] = s == android.speech.tts.TextToSpeech.SUCCESS; ready.countDown(); });
        if (!ready.await(10, java.util.concurrent.TimeUnit.SECONDS) || !ok[0]) throw new Exception("Text-to-speech isn't available on this phone.");
        try {
            MaleVoice.apply(t[0]);
            t[0].setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { done.countDown(); }
                @Override public void onError(String id) { done.countDown(); }
            });
            out.getParentFile().mkdirs();
            t[0].synthesizeToFile(text, null, out, "cv-narration");
            done.await(90, java.util.concurrent.TimeUnit.SECONDS);
        } finally { t[0].shutdown(); }
        if (!out.isFile() || out.length() < 100) throw new Exception("The phone voice could not record the narration.");
        return out;
    }
}
