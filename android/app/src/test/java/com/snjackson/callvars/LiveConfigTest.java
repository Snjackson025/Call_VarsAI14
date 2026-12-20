package com.snjackson.callvars;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;

/** v4.9.9 Live stream configuration audit. Synthetic values only. */
public class LiveConfigTest {

    @Test public void everyPlatformHasDefaultsKeysAndDashboard() {
        Set<String> ids = new HashSet<>();
        Set<String> keys = new HashSet<>();
        for (StudioDestinations.Preset p : StudioDestinations.PRESETS) {
            assertTrue("dup id " + p.id, ids.add(p.id));
            assertTrue(p.name, p.link.startsWith("https://"));
            assertTrue(keys.add(StudioDestinations.urlKey(p.id)));
            assertTrue(keys.add(StudioDestinations.keyKey(p.id)));
            assertEquals("live_url_" + p.id, StudioDestinations.urlKey(p.id));
            assertEquals("live_key_" + p.id, StudioDestinations.keyKey(p.id));
            if (!p.defaultUrl.isEmpty()) {
                LiveIngest.Parsed parsed = LiveIngest.parse(p.defaultUrl);
                assertTrue(p.id + " " + p.defaultUrl + " " + parsed.error, parsed.valid);
                assertEquals(p.defaultUrl, LiveStreamWizard.defaultRtmpUrl(p.id));
            }
        }
        assertEquals("rtmp://a.rtmp.youtube.com/live2", StudioDestinations.preset("youtube").defaultUrl);
        assertEquals("rtmp://live.twitch.tv/app", StudioDestinations.preset("twitch").defaultUrl);
        assertEquals("rtmps://live-api-s.facebook.com:443/rtmp/", StudioDestinations.preset("facebook").defaultUrl);
        assertEquals("rtmps://live-upload.instagram.com:443/rtmp/", StudioDestinations.preset("instagram").defaultUrl);
        assertEquals("rtmps://fa723fc1b171.global-contribute.live-video.net/app/", StudioDestinations.preset("kick").defaultUrl);
        assertEquals("rtmp://live.restream.io/live", StudioDestinations.preset("custom").defaultUrl);
    }

    @Test public void parsesRtmpUrlsAndMasksKeys() {
        LiveIngest.Parsed yt = LiveIngest.parse("rtmp://a.rtmp.youtube.com/live2");
        assertTrue(yt.valid);
        assertEquals("a.rtmp.youtube.com", yt.host);
        assertEquals(1935, yt.port);
        assertEquals("/live2", yt.app);
        assertFalse(yt.tls);

        LiveIngest.Parsed fb = LiveIngest.parse("rtmps://live-api-s.facebook.com:443/rtmp/");
        assertTrue(fb.valid);
        assertEquals(443, fb.port);
        assertTrue(fb.tls);
        assertEquals("/rtmp/", fb.app);

        LiveIngest.Parsed ig = LiveIngest.parse("rtmps://live-upload.instagram.com/rtmp/");
        assertEquals(443, ig.port);

        assertFalse(LiveIngest.parse("https://example.com").valid);
        assertFalse(LiveIngest.parse("").valid);
        assertFalse(LiveIngest.parse("rtmp://").valid);

        assertEquals("rtmp://a.rtmp.youtube.com/live2", LiveIngest.stripTrailingKey("rtmp://a.rtmp.youtube.com/live2/abcd-secret-key", "abcd-secret-key"));
        String masked = LiveIngest.maskKey("abcd-secret-key");
        assertFalse(masked.contains("abcd-secret"));
        assertTrue(masked.endsWith("-key"));
        assertFalse(LiveIngest.redact("failed for abcd-secret-key", "abcd-secret-key").contains("abcd-secret-key"));
    }

    @Test public void corruptSavedUrlFallsBackWithoutChangingKeys() {
        assertEquals("rtmp://live.twitch.tv/app", StudioDestinations.cleanUrl("https://broken", "rtmp://live.twitch.tv/app"));
        assertEquals("rtmp://live.twitch.tv/app", StudioDestinations.cleanUrl("", "rtmp://live.twitch.tv/app"));
        assertEquals("rtmps://custom.example/app", StudioDestinations.cleanUrl("rtmps://custom.example/app", "rtmp://live.twitch.tv/app"));
    }

    @Test public void resetTouchesOnlyLiveServerSettings() throws Exception {
        String src = new String(Files.readAllBytes(Paths.get("src/main/java/com/snjackson/callvars/StudioDestinations.java")), StandardCharsets.UTF_8);
        int i = src.indexOf("static int resetDefaults");
        int j = src.indexOf("static void resetOne");
        String body = src.substring(i, j);
        assertFalse(body.contains("live_key_"));
        assertFalse(body.contains("biz_"));
        assertFalse(body.contains("mail_"));
        assertTrue(body.contains("live_quality"));
        assertTrue(body.contains("live_orient"));
    }

    @Test public void uiPlatformsAreHandledAndStacked() throws Exception {
        String studio = new String(Files.readAllBytes(Paths.get("src/main/java/com/snjackson/callvars/LiveStudio.java")), StandardCharsets.UTF_8);
        String wizard = new String(Files.readAllBytes(Paths.get("src/main/java/com/snjackson/callvars/LiveStreamWizard.java")), StandardCharsets.UTF_8);
        assertTrue(studio.contains("Test Live Ingest"));
        assertTrue(studio.contains("Reset All Live Defaults"));
        assertTrue(studio.contains("Reset to Official Defaults"));
        assertTrue(wizard.contains("Test Live Ingest"));
        assertTrue(wizard.contains("Auto-Fetch Stream Key / URL"));
        assertTrue(wizard.contains("Reset All Live Defaults"));
        assertFalse(wizard.contains("live_portrait"));
        assertTrue(wizard.contains("live_orient"));
        for (StudioDestinations.Preset p : StudioDestinations.PRESETS) {
            assertEquals(p.id, LiveStreamWizard.normalizePlatformId(p.id));
            assertNotNull(StudioDestinations.preset(p.id));
        }
        assertEquals("kick", ConnectionAutoFetch.streamPlatformFor("rtmps://fa723fc1b171.global-contribute.live-video.net/app/"));
        assertEquals("youtube", ConnectionAutoFetch.streamPlatformFor("rtmp://a.rtmp.youtube.com/live2"));
    }

    @Test public void qualityPresetsAreValid() {
        boolean sixty = false;
        for (String[] q : LiveStudio.QUALITY) {
            assertTrue(Integer.parseInt(q[2]) > 0);
            assertTrue(Integer.parseInt(q[3]) > 0);
            assertTrue(Integer.parseInt(q[4]) > 0);
            if (q.length > 5) { assertEquals("60", q[5]); sixty = true; }
        }
        assertTrue(sixty);
    }

    @Test public void realHandshakeAgainstYouTubeWhenOnline() {
        LiveIngest.Probe p = LiveIngest.probe("rtmp://a.rtmp.youtube.com/live2", "synthetic-key-not-sent", 8000);
        // Network may be unavailable in the build environment; only assert the result is honest and never leaks the key.
        assertNotNull(p.message);
        assertFalse(p.message.contains("synthetic-key-not-sent"));
        if (!p.ok) assertTrue(p.message.length() > 0);
        System.out.println("youtube probe ok=" + p.ok + " " + p.message);
    }
}
