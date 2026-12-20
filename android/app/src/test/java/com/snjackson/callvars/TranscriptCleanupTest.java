package com.snjackson.callvars;

import org.junit.Test;
import static org.junit.Assert.*;

/** v4.9.18: edge hallucination stripping, near-duplicate suppression, male voice install check, weather tool routing. */
public class TranscriptCleanupTest {
    @Test public void stripsTrailingAndLeadingJunk() {
        assertEquals("good what is the weather", HearGate.stripEdgeHallucinations("good what is the weather Thanks for watching!"));
        assertEquals("what time is it", HearGate.stripEdgeHallucinations("Subtitles by Amara.org what time is it"));
        assertEquals("good what is the weather", HearGate.stripEdgeHallucinations("good what is the weather. Bye bye."));
        assertEquals("Thanks for watching!", HearGate.stripEdgeHallucinations("Thanks for watching!"));
    }

    @Test public void nearDuplicatePostedOnce() {
        HearGate.Dedup d = new HearGate.Dedup();
        assertFalse(d.isRepeat("good what is the weather", 1000));
        assertTrue(d.isRepeat("good what is the weather Thanks for watching!", 3000));
        assertFalse(d.isRepeat("what is the weather tomorrow in Miami", 20000));
    }

    @Test public void maleVoiceChecksInstalled() throws Exception {
        java.io.File f = new java.io.File("src/main/java/com/snjackson/callvars/MaleVoice.java");
        if (!f.exists()) f = new java.io.File("app/src/main/java/com/snjackson/callvars/MaleVoice.java");
        String s = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        assertTrue(s.contains("KEY_FEATURE_NOT_INSTALLED"));
        assertTrue(s.contains("isNetworkConnectionRequired"));
        assertTrue(s.contains("tts.setVoice(v) == TextToSpeech.SUCCESS"));
    }

    @Test public void weatherToolSelected() {
        java.util.Set<String> n = ToolRouter.namesFor("good what is the weather", "");
        assertNotNull(n);
        assertTrue(n.contains("get_weather"));
    }
}
