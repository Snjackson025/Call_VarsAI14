package com.snjackson.callvars;

import org.junit.Test;
import static org.junit.Assert.*;

/** v4.9.13: publish URL joining and honest broadcast status. Synthetic values only. */
public class PublisherAuditTest {
    @Test public void facebookTrailingSlashDoesNotDouble() {
        assertEquals("rtmps://live-api-s.facebook.com:443/rtmp/FB-1234-0-abc",
                StudioDestinations.Dest.join("rtmps://live-api-s.facebook.com:443/rtmp/", "FB-1234-0-abc"));
    }
    @Test public void instagramTrailingSlashDoesNotDouble() {
        assertEquals("rtmps://live-upload.instagram.com:443/rtmp/12345?s_x=1",
                StudioDestinations.Dest.join("rtmps://live-upload.instagram.com:443/rtmp/", "12345?s_x=1"));
    }
    @Test public void youtubeWithoutTrailingSlashGetsOne() {
        assertEquals("rtmp://a.rtmp.youtube.com/live2/abcd-efgh",
                StudioDestinations.Dest.join("rtmp://a.rtmp.youtube.com/live2", " abcd-efgh "));
    }
    @Test public void leadingSlashOnKeyAndExtraSlashesOnServer() {
        assertEquals("rtmps://live-api-s.facebook.com:443/rtmp/FB-1",
                StudioDestinations.Dest.join("rtmps://live-api-s.facebook.com:443/rtmp//", "/FB-1"));
    }
    @Test public void schemeSlashesAreKept() {
        assertTrue(StudioDestinations.Dest.join("rtmps://h/app/", "k").startsWith("rtmps://h/"));
    }
    @Test public void connectedIsNotLiveUntilVideoIsSent() {
        assertEquals("connected, waiting for video", LiveStudio.broadcastLabel("connected, waiting for video", 0, 2000));
        assertTrue(LiveStudio.broadcastLabel("connected, waiting for video", 0, 15000).startsWith("CONNECTED BUT NO VIDEO SENT"));
        assertEquals("BROADCASTING LIVE", LiveStudio.broadcastLabel("connected, waiting for video", 42, 15000));
    }
    @Test public void failuresAreNotRelabeled() {
        assertEquals("failed: timeout", LiveStudio.broadcastLabel("failed: timeout", 0, 20000));
        assertEquals("rejected the stream key", LiveStudio.broadcastLabel("rejected the stream key", 5, 20000));
    }
}
