package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class CreateStudioTest {
    @Test public void stylesCatalog() {
        assertTrue(AnimationStyles.ALL.length >= 14);
        for (AnimationStyles.Style s : AnimationStyles.ALL) assertTrue(s.name, s.suffix.length() > 40);
        assertEquals("donghua", AnimationStyles.match("Make a Chinese donghua yin-yang video").id);
        assertEquals("blackcomics", AnimationStyles.match("a black comics hero").id);
        assertEquals("yinyang", AnimationStyles.match("yin yang ink martial arts").id);
        assertEquals("anime", AnimationStyles.match("anime scene").id);
        assertEquals("stylized3d", AnimationStyles.match("3d streetwear character").id);
        assertNull(AnimationStyles.match("hello there"));
        assertTrue(AnimationStyles.apply("a warrior", AnimationStyles.byId("donghua")).contains("donghua"));
    }

    @Test public void urlClassification() {
        assertEquals(VideoWatcher.YOUTUBE, VideoWatcher.classify("https://youtu.be/dQw4w9WgXcQ"));
        assertEquals(VideoWatcher.TIKTOK, VideoWatcher.classify("https://www.tiktok.com/@x/video/1"));
        assertEquals(VideoWatcher.INSTAGRAM, VideoWatcher.classify("https://www.instagram.com/reel/abc/"));
        assertEquals(VideoWatcher.DIRECT, VideoWatcher.classify("https://cdn.example.com/v/clip.mp4?x=1"));
        assertEquals(VideoWatcher.LOCAL, VideoWatcher.classify("/sdcard/Movies/a.mp4"));
        assertEquals("https://youtu.be/abc", VideoWatcher.firstUrl("look https://youtu.be/abc."));
    }

    @Test public void shotParsing() throws Exception {
        JSONObject b = VideoWatcher.parseBreakdown("Here: {\"title\":\"t\",\"shots\":[{\"prompt\":\"a city\",\"duration\":9,\"vo\":\"hi\"},{\"prompt\":\"a hero\"}]}");
        JSONArray s = VideoWatcher.toStudioShots(b, "");
        assertEquals(2, s.length());
        assertEquals("ai_image", s.getJSONObject(0).getString("kind"));
        assertEquals(6.0, s.getJSONObject(0).getDouble("duration"), 0.01);
        assertEquals("hi", s.getJSONObject(0).getString("vo"));
    }

    @Test public void voiceoverRouting() {
        assertEquals("Epic Trailer Voice", VoiceoverEngine.preset("epic trailer").name);
        assertEquals("Calm Documentary", VoiceoverEngine.preset("Calm Documentary").name);
        assertEquals(6, VoiceoverEngine.PRESETS.length);
        assertEquals(VoiceoverEngine.ELEVENLABS, VoiceoverEngine.route("k", false));
        assertEquals(VoiceoverEngine.OPENAI, VoiceoverEngine.route("", true));
        assertEquals(VoiceoverEngine.PHONE, VoiceoverEngine.route("", false));
    }

    @Test public void dragClamping() {
        assertEquals(0f, PanelDrag.clamp(-50, 100, 500), 0f);
        assertEquals(400f, PanelDrag.clamp(900, 100, 500), 0f);
        assertEquals(120f, PanelDrag.clamp(120, 100, 500), 0f);
        assertEquals(0f, PanelDrag.clamp(30, 600, 500), 0f);
    }
}
