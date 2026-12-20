package com.snjackson.callvars;

import org.junit.Test;
import static org.junit.Assert.*;

public class SoloAndLinksTest {
    @Test public void openingGreetingIsImmediateAndNonEmpty() {
        String o = SoloHost.opening("small business tips");
        assertTrue(o.contains("welcome to the live"));
        assertTrue(o.contains("small business tips"));
        assertFalse(SoloHost.opening("").isEmpty());
    }

    @Test public void fallbackWhenAiMissingAndNotRepeating() {
        String a = SoloHost.choose("", 0, null);
        assertFalse(a.isEmpty());
        String b = SoloHost.choose(null, 0, a);
        assertNotEquals(a, b);
        assertEquals("A real host line from the AI.", SoloHost.choose("A real host line from the AI.", 1, a));
    }

    @Test public void stopsAfterSoloEnds() {
        assertTrue(SoloHost.shouldContinue(true, false));
        assertFalse(SoloHost.shouldContinue(false, false));
        assertFalse(SoloHost.shouldContinue(true, true));
    }

    @Test public void statusBadges() {
        StudioDestinations.Preset p = StudioDestinations.preset("youtube");
        StudioDestinations.Dest d = new StudioDestinations.Dest(p);
        d.url = "";
        d.key = "";
        assertEquals("NEEDS URL", LiveStudio.statusBadge(d));
        d.url = "rtmp://a.rtmp.youtube.com/live2";
        assertEquals("NEEDS KEY", LiveStudio.statusBadge(d));
        d.key = "abcd";
        assertEquals("OFF", LiveStudio.statusBadge(d));
        d.enabled = true;
        assertEquals("READY", LiveStudio.statusBadge(d));
    }

    @Test public void layoutKeepsMenuReachable() throws Exception {
        String s = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/com/snjackson/callvars/LiveStudio.java")));
        assertTrue(s.contains("Live Links & Status"));
        assertTrue(s.contains("Solo Live / AI Host"));
        assertTrue(s.contains("Speak Now"));
        assertTrue(s.contains("How RTMP Live works (tap to read)"));
        assertTrue(s.contains("buildLiveTop(form)"));
        assertFalse(s.contains("root.addView(liveServerView)"));
    }
}
