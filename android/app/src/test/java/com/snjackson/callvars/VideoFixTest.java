package com.snjackson.callvars;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class VideoFixTest {
    @Test public void currentImageModels() {
        String[] m = VideoFix.imageModels("https://api.openai.com/v1/images/generations");
        assertEquals("gpt-image-2.5-flare", m[0]);
        for (String x : m) { assertNotEquals("gpt-image-1", x); assertFalse(x.startsWith("dall-e")); }
        assertArrayEquals(new String[]{"grok-2-image"}, VideoFix.imageModels("https://api.x.ai/v1/images/generations"));
    }

    @Test public void replicateVideoPayloads() throws Exception {
        JSONObject mm = VideoFix.replicateVideoInput("minimax/video-01", "a desert at dawn", "https://x/img.png");
        assertEquals("a desert at dawn", mm.getString("prompt"));
        assertTrue(mm.getBoolean("prompt_optimizer"));
        assertEquals("https://x/img.png", mm.getString("first_frame_image"));
        assertFalse(mm.has("audio"));
        assertFalse(mm.has("generate_audio"));
        JSONObject noFrame = VideoFix.replicateVideoInput("minimax/video-01", "x", "");
        assertFalse(noFrame.has("first_frame_image"));
        JSONObject other = VideoFix.replicateVideoInput("some/other-model", "x", "https://x/i.png");
        assertEquals(1, other.length());
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 1500; i++) big.append('a');
        assertEquals(1500, VideoFix.replicateVideoInput("runwayml/gen4", big.toString(), null).getString("prompt").length());
    }

    @Test public void preflight() {
        assertNotNull(VideoFix.preflightReplicate("", "minimax/video-01", "x"));
        assertNotNull(VideoFix.preflightReplicate("tok", "minimax/video-01", "  "));
        assertNotNull(VideoFix.preflightReplicate("tok", "bad model name", "x"));
        assertNull(VideoFix.preflightReplicate("tok", "minimax/video-01", "a cat"));
    }

    @Test public void errorsAndNoRetry() {
        assertEquals(400, VideoFix.httpCode("HTTP 400: {\"error\":{\"message\":\"bad\"}}"));
        assertTrue(VideoFix.isClientError(400));
        assertTrue(VideoFix.isClientError(422));
        assertFalse(VideoFix.isClientError(500));
        assertTrue(VideoFix.modelUnavailable("HTTP 400: The model gpt-image-1 does not exist."));
        assertFalse(VideoFix.modelUnavailable("HTTP 400: size is invalid"));
        assertEquals("size is invalid", VideoFix.providerMessage("{\"error\":{\"message\":\"size is invalid\",\"type\":\"invalid_request_error\"}}"));
        assertEquals("Invalid token", VideoFix.providerMessage("{\"detail\":\"Invalid token\"}"));
        assertEquals("prompt: field required", VideoFix.providerMessage("{\"detail\":[{\"loc\":[\"body\",\"input\",\"prompt\"],\"msg\":\"field required\"}]}"));
        String e = VideoFix.explain("Replicate", 422, "{\"detail\":\"bad input\"}");
        assertTrue(e.contains("bad input"));
        assertTrue(e.contains("not retried"));
    }

    @Test public void singleFlight() {
        VideoFix.end();
        assertTrue(VideoFix.begin());
        assertFalse(VideoFix.begin());
        VideoFix.end();
        assertTrue(VideoFix.begin());
        VideoFix.end();
    }

    @Test public void ambientWavAndTrackCheck() throws Exception {
        short[] pcm = VideoFix.ambientPcm(3, 44100);
        assertEquals(3 * 44100, pcm.length);
        int peak = 0;
        for (short s : pcm) peak = Math.max(peak, Math.abs(s));
        assertTrue(peak > 1000);
        File dir = Files.createTempDirectory("vf").toFile();
        File wav = VideoFix.writeWav(new File(dir, "a.wav"), pcm, 44100);
        byte[] h = Files.readAllBytes(wav.toPath());
        assertEquals("RIFF", new String(h, 0, 4));
        assertEquals("WAVE", new String(h, 8, 4));
        assertEquals(44 + pcm.length * 2, h.length);

        File withAudio = new File(dir, "a.mp4");
        Files.write(withAudio.toPath(), mp4(true));
        assertTrue(VideoFix.hasAudioTrack(withAudio));
        File silent = new File(dir, "s.mp4");
        Files.write(silent.toPath(), mp4(false));
        assertFalse(VideoFix.hasAudioTrack(silent));
    }

    static byte[] mp4(boolean audio) throws Exception {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        box(o, "ftyp", "isom".getBytes());
        java.io.ByteArrayOutputStream hdlr = new java.io.ByteArrayOutputStream();
        hdlr.write(new byte[8]); hdlr.write((audio ? "soun" : "vide").getBytes()); hdlr.write(new byte[12]);
        java.io.ByteArrayOutputStream mdia = new java.io.ByteArrayOutputStream();
        box(mdia, "hdlr", hdlr.toByteArray());
        java.io.ByteArrayOutputStream trak = new java.io.ByteArrayOutputStream();
        box(trak, "mdia", mdia.toByteArray());
        java.io.ByteArrayOutputStream moov = new java.io.ByteArrayOutputStream();
        box(moov, "trak", trak.toByteArray());
        box(o, "moov", moov.toByteArray());
        return o.toByteArray();
    }

    static void box(java.io.ByteArrayOutputStream o, String type, byte[] body) throws Exception {
        int n = body.length + 8;
        o.write((n >> 24) & 0xff); o.write((n >> 16) & 0xff); o.write((n >> 8) & 0xff); o.write(n & 0xff);
        o.write(type.getBytes());
        o.write(body);
    }
}
