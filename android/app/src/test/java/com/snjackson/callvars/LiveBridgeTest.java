package com.snjackson.callvars;

import org.junit.Test;
import static org.junit.Assert.*;

/** v4.9.10 stream capture, desktop dashboards, YouTube RTMPS host. Synthetic values only. */
public class LiveBridgeTest {
    @Test public void tiktokDashboardIsLiveProducer() {
        assertEquals("tiktok", StreamCapture.platformForDashboard("https://www.tiktok.com/"));
        assertEquals("https://livecenter.tiktok.com/producer", StudioDestinations.preset("tiktok").link);
        assertEquals("custom", StreamCapture.platformForDashboard("https://app.restream.io/channel"));
        assertEquals("youtube", StreamCapture.platformForDashboard("https://studio.youtube.com/"));
        assertEquals("", StreamCapture.platformForDashboard("https://example.com/"));
    }

    @Test public void parsesServerAndKeyFromPageAndClipboard() {
        StreamCapture.Found f = StreamCapture.parse("Server URL rtmp://live.restream.io/live Stream Key abcd-1234-efgh");
        assertEquals("rtmp://live.restream.io/live", f.url);
        assertEquals("abcd-1234-efgh", f.key);

        StreamCapture.Found joined = StreamCapture.parse("rtmp://a.rtmp.youtube.com/live2/aaaa-bbbb-cccc-dddd");
        assertEquals("rtmp://a.rtmp.youtube.com/live2", joined.url);
        assertEquals("aaaa-bbbb-cccc-dddd", joined.key);

        StreamCapture.Found clip = StreamCapture.parse("live_123456_secretkey");
        assertEquals("live_123456_secretkey", clip.key);
        assertEquals("", clip.url);
    }

    @Test public void youtubeRtmpsUsesCertificateHost() {
        assertEquals("rtmps://a.rtmps.youtube.com/live2", LiveIngest.publishUrl("rtmps://a.rtmp.youtube.com/live2"));
        assertEquals("rtmp://a.rtmp.youtube.com/live2", LiveIngest.publishUrl("rtmp://a.rtmp.youtube.com/live2"));
        assertEquals("rtmps://a.rtmps.youtube.com/live2", LiveIngest.tlsFallback("rtmp://a.rtmp.youtube.com/live2"));
        assertEquals("rtmps://ingest.global-contribute.live-video.net/app", LiveIngest.tlsFallback("rtmp://live.twitch.tv/app"));
        assertEquals("rtmp://live.restream.io/live", StudioDestinations.preset("custom").defaultUrl);
    }

    @Test public void desktopCaptureIsWired() throws Exception {
        String b = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/com/snjackson/callvars/AgentBrowser.java")));
        assertTrue(b.contains("useDesktopForLive"));
        assertTrue(b.contains("scanStreamCapture"));
        assertTrue(b.contains("Save & Test Live Ingest"));
        assertTrue(b.contains("livecenter.tiktok.com/producer"));
        String s = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/com/snjackson/callvars/LiveStudio.java")));
        assertTrue(s.contains("Server URLs CallVars will stream to"));
        assertTrue(s.contains("RTMP Bridge (Restream"));
        assertTrue(s.contains("publishTarget"));
    }
}
