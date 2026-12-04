package com.snjackson.callvars;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BitmapOverlay;
import androidx.media3.effect.Contrast;
import androidx.media3.effect.HslAdjustment;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.TextureOverlay;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 4.0 Creative Studio: assembles a movie on the phone with Media3 Transformer (Play-safe, hardware encoders): every shot in
 * order (generated videos, pictures with camera moves or depth parallax, and on-device 3D / 4D physics / 5D-7D renders),
 * each with its VFX layers, color grade, title and transition drawn by {@link StudioRenderer}, then music and voiceover mixed
 * underneath. Output: H.264/AAC MP4 at 720p.
 */
@OptIn(markerClass = UnstableApi.class)
final class StudioAssembler {
    interface Done { void done(File out, String error); }
    interface Progress { void progress(int percent); }

    /** Draws a shot's frames as a Media3 overlay (two bitmaps alternate so every frame is re-uploaded). */
    static final class ShotOverlay extends BitmapOverlay {
        private final StudioRenderer r;
        private final Bitmap[] buf = new Bitmap[2];
        private int which;
        private long firstUs = -1;

        ShotOverlay(StudioRenderer r) {
            this.r = r;
            buf[0] = Bitmap.createBitmap(r.w, r.h, Bitmap.Config.ARGB_8888);
            buf[1] = Bitmap.createBitmap(r.w, r.h, Bitmap.Config.ARGB_8888);
        }

        @Override public Bitmap getBitmap(long presentationTimeUs) {
            if (firstUs < 0 || presentationTimeUs < firstUs) firstUs = presentationTimeUs;
            which ^= 1;
            Bitmap b = buf[which];
            r.frameTarget = b;
            r.draw(new Canvas(b), (presentationTimeUs - firstUs) / 1e6);
            return b;
        }
    }

    static int[] size(String aspect) {
        if ("16:9".equals(aspect)) return new int[]{1280, 720};
        if ("1:1".equals(aspect)) return new int[]{960, 960};
        return new int[]{720, 1280};
    }

    /** A plain black still that on-device renders (and title cards) are drawn over. */
    static File blackFrame(Context c, int w, int h) throws Exception {
        File f = new File(c.getCacheDir(), "studio-black-" + w + "x" + h + ".png");
        if (f.isFile()) return f;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.BLACK);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        return f;
    }

    static long mediaDurationMs(String path) {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(path);
            String d = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d == null ? 0 : Long.parseLong(d);
        } catch (Exception e) { return 0; }
        finally { try { m.release(); } catch (Exception ignored) { } }
    }

    private static List<Effect> gradeEffects(String g) {
        List<Effect> out = new ArrayList<>();
        switch (g == null ? "" : g) {
            case "teal_orange": out.add(new Contrast(0.15f)); out.add(new HslAdjustment.Builder().adjustSaturation(12).adjustHue(-4).build()); break;
            case "warm": out.add(new HslAdjustment.Builder().adjustHue(-6).adjustSaturation(8).adjustLightness(2).build()); break;
            case "cool": out.add(new HslAdjustment.Builder().adjustHue(8).adjustSaturation(-4).build()); break;
            case "noir": out.add(new HslAdjustment.Builder().adjustSaturation(-100).build()); out.add(new Contrast(0.3f)); break;
            case "vivid": out.add(new HslAdjustment.Builder().adjustSaturation(30).build()); out.add(new Contrast(0.08f)); break;
            default: break;
        }
        return out;
    }

    private static EditedMediaItem item(Context c, JSONObject shot, int w, int h) throws Exception {
        String kind = shot.optString("kind", "scene3d");
        long durMs = Math.round(shot.optDouble("duration", 4) * 1000);
        String file = shot.optString("file", "");
        boolean isVideo = ("ai_video".equals(kind) || "my_clip".equals(kind) || "ai_3d".equals(kind)) && new File(file).isFile();
        MediaItem mi;
        JSONObject renderSpec = new JSONObject(shot.toString());
        if (isVideo) {
            long clip = mediaDurationMs(file);
            if (clip > 0 && clip < durMs) durMs = clip;
            mi = new MediaItem.Builder().setUri(Uri.fromFile(new File(file)))
                    .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setEndPositionMs(durMs).build()).build();
            renderSpec.put("kind", "video");
        } else {
            // Pictures move in the renderer (so they get camera moves and parallax); renders and title cards draw over black.
            File still = blackFrame(c, w, h);
            mi = new MediaItem.Builder().setUri(Uri.fromFile(still)).setImageDurationMs(durMs).build();
            if (("ai_image".equals(kind) || "my_photo".equals(kind)) && new File(file).isFile()) renderSpec.put("kind", "image");
            else if ("ai_image".equals(kind) || "my_photo".equals(kind)) renderSpec.put("kind", "title_card");
        }
        renderSpec.put("duration", durMs / 1000.0);
        List<Effect> fx = new ArrayList<>();
        fx.add(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP));
        if (isVideo) fx.addAll(gradeEffects(shot.optString("grade")));
        List<TextureOverlay> layers = new ArrayList<>();
        layers.add(new ShotOverlay(new StudioRenderer(renderSpec, w, h)));
        fx.add(new OverlayEffect(layers));
        EditedMediaItem.Builder b = new EditedMediaItem.Builder(mi).setEffects(new Effects(Collections.emptyList(), fx)).setRemoveAudio(true);
        if (!isVideo) b.setFrameRate(30);
        return b.build();
    }

    private static AudioProcessor gain(float g) {
        ChannelMixingAudioProcessor p = new ChannelMixingAudioProcessor();
        for (int in = 1; in <= 2; in++) for (int out = 1; out <= 2; out++) p.putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(in, out).scaleBy(g));
        return p;
    }

    /**
     * Builds and exports the movie. Must be called on the main thread (Transformer runs on its looper); progress and the
     * result come back on the main thread.
     */
    static Transformer assemble(Context c, JSONObject project, File out, Progress progress, Done done) {
        try {
            int[] wh = size(project.optString("aspect", "9:16"));
            JSONArray shots = project.optJSONArray("shots");
            if (shots == null || shots.length() == 0) throw new Exception("No shots yet.");
            List<EditedMediaItem> video = new ArrayList<>();
            long totalMs = 0;
            for (int i = 0; i < shots.length(); i++) {
                JSONObject s = shots.getJSONObject(i);
                if (s.optBoolean("skip")) continue;
                video.add(item(c, s, wh[0], wh[1]));
                totalMs += Math.round(s.optDouble("duration", 4) * 1000);
            }
            List<EditedMediaItemSequence> seqs = new ArrayList<>();
            seqs.add(EditedMediaItemSequence.withVideoFrom(video));
            String music = project.optJSONObject("music") == null ? "" : project.optJSONObject("music").optString("file", "");
            if (!music.isEmpty() && new File(music).isFile()) {
                EditedMediaItem m = new EditedMediaItem.Builder(new MediaItem.Builder().setUri(Uri.fromFile(new File(music)))
                        .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setEndPositionMs(totalMs).build()).build())
                        .setRemoveVideo(true).setEffects(new Effects(Collections.singletonList(gain((float) project.optDouble("music_volume", 0.35))), Collections.emptyList())).build();
                seqs.add(new EditedMediaItemSequence.Builder(Collections.singleton(C.TRACK_TYPE_AUDIO)).addItem(m).build());
            }
            JSONArray vo = project.optJSONArray("voiceover_files");
            if (vo != null && vo.length() > 0) {
                EditedMediaItemSequence.Builder vb = new EditedMediaItemSequence.Builder(Collections.singleton(C.TRACK_TYPE_AUDIO));
                long cursor = 0;
                int added = 0;
                for (int i = 0; i < vo.length(); i++) {
                    JSONObject v = vo.getJSONObject(i);
                    File f = new File(v.optString("file"));
                    if (!f.isFile()) continue;
                    long at = v.optLong("at_ms");
                    if (at > cursor) { vb.addGap((at - cursor) * 1000); cursor = at; }
                    long len = mediaDurationMs(f.getPath());
                    vb.addItem(new EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(f))).setRemoveVideo(true).build());
                    cursor += len;
                    added++;
                }
                if (added > 0) seqs.add(vb.build());
            }
            Composition comp = new Composition.Builder(seqs).build();
            Handler main = new Handler(Looper.getMainLooper());
            Transformer t = new Transformer.Builder(c).setVideoMimeType("video/avc").setAudioMimeType("audio/mp4a-latm")
                    .addListener(new Transformer.Listener() {
                        @Override public void onCompleted(Composition composition, ExportResult r) { done.done(out, null); }
                        @Override public void onError(Composition composition, ExportResult r, ExportException e) { done.done(null, e.getMessage() + " (" + e.getErrorCodeName() + ")"); }
                    }).build();
            out.getParentFile().mkdirs();
            t.start(comp, out.getAbsolutePath());
            ProgressHolder ph = new ProgressHolder();
            main.post(new Runnable() {
                @Override public void run() {
                    int st = t.getProgress(ph);
                    if (st == Transformer.PROGRESS_STATE_NOT_STARTED) return;   // finished or canceled
                    if (progress != null && st == Transformer.PROGRESS_STATE_AVAILABLE) progress.progress(ph.progress);
                    main.postDelayed(this, 500);
                }
            });
            return t;
        } catch (Exception e) {
            done.done(null, e.getMessage());
            return null;
        }
    }

    /** One free on-device render (3D, 4D physics, 5D-7D) as its own clip: assembles a one-shot project. */
    static Transformer renderShot(Context c, JSONObject shot, String aspect, File out, Progress p, Done d) {
        try {
            JSONObject proj = new JSONObject().put("aspect", aspect).put("shots", new JSONArray().put(shot));
            return assemble(c, proj, out, p, d);
        } catch (Exception e) { d.done(null, e.getMessage()); return null; }
    }

    /** A still preview of a shot (for the storyboard), drawn on the phone at time t. */
    static Bitmap preview(JSONObject shot, String aspect, double t, int maxW) {
        int[] wh = size(aspect);
        int w = Math.min(maxW, wh[0]), h = (int) ((long) w * wh[1] / wh[0]);
        try {
            JSONObject spec = new JSONObject(shot.toString());
            String kind = spec.optString("kind");
            if (("ai_image".equals(kind) || "my_photo".equals(kind)) && new File(spec.optString("file")).isFile()) spec.put("kind", "image");
            else if (!"scene3d".equals(kind) && !"physics".equals(kind) && !"ndim".equals(kind)) spec.put("kind", "title_card");
            StudioRenderer r = new StudioRenderer(spec, w, h);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            r.frameTarget = b;
            Canvas cv = new Canvas(b);
            for (double s = 0; s <= t; s += 1.0 / 15) r.draw(cv, s);   // step up to t so the physics has moved
            return b;
        } catch (Exception e) { return null; }
    }
}
