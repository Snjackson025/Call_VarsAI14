package com.snjackson.callvars;

import org.junit.Test;
import java.util.Map;
import static org.junit.Assert.*;

public class ScreenplayStudioTest {
    static final String SCRIPT = "\u201CAwakening of the Firstborn\u201D\n"
        + "INT. DESERT NIGHT \u2013 UNDER A BLOOD MOON\n"
        + "A vast silence covers the sands. Ancient tombs quake beneath the dunes.\n"
        + "NARRATOR (V.O.)\n"
        + "In the beginning, the Lord claimed the firstborn.\n"
        + "EXT. PYRAMID OF LIGHT \u2013 CONTINUOUS\n"
        + "Golden light pierces the heavens.\n"
        + "PHARAOH NARMER\n"
        + "(solemnly)\n"
        + "We were gods once... or so we thought.\n"
        + "CLEOPATRA\n"
        + "(whispers)\n"
        + "Our crowns were dust.\n"
        + "A VOICE FROM HEAVEN (V.O.)\n"
        + "\u201CIsrael is My firstborn.\u201D\n"
        + "AKHENATEN\n"
        + "(staring at the light)\n"
        + "The hidden One.\n"
        + "EXT. THE GREAT RIVER \u2013 NIGHT\n"
        + "The Nile reverses its flow.\n"
        + "RAMSES II\n"
        + "(weeping)\n"
        + "The price of power was our lineage.\n"
        + "FADE OUT.\n"
        + "Title card: \u201CThe Awakening of the Firstborn \u2014 The Reign of the I AM\u201D\n";

    @Test public void parsesStructure() {
        ScreenplayStudio.Script s = ScreenplayStudio.parseScreenplay(SCRIPT);
        assertEquals("Awakening of the Firstborn", s.title);
        assertTrue(s.screenplayFormat);
        assertEquals(3, s.scenes.size());
        assertTrue(s.scenes.get(0).heading.startsWith("INT. DESERT"));
        assertEquals(6, s.allLines().size());
        assertEquals("NARRATOR", s.allLines().get(0).speaker);
        assertEquals("", s.allLines().get(0).delivery);
        assertEquals("PHARAOH NARMER", s.allLines().get(1).speaker);
        assertEquals("solemnly", s.allLines().get(1).delivery);
        assertEquals("whispers", s.allLines().get(2).delivery);
        assertEquals("A VOICE FROM HEAVEN", s.allLines().get(3).speaker);
        assertEquals("weeping", s.allLines().get(5).delivery);
        assertTrue(s.titleCard.startsWith("The Awakening of the Firstborn"));
        assertEquals(1, s.scenes.get(0).action.size());
    }

    @Test public void plainScriptStillParses() {
        ScreenplayStudio.Script s = ScreenplayStudio.parseScreenplay("The desert is quiet.\nThe sun rises.");
        assertFalse(s.screenplayFormat);
        assertEquals(1, s.scenes.size());
        assertEquals(2, s.scenes.get(0).action.size());
    }

    @Test public void multiVoiceCasting() {
        ScreenplayStudio.Script s = ScreenplayStudio.parseScreenplay(SCRIPT);
        Map<String, ScreenplayStudio.Cast> c = ScreenplayStudio.cast(s.characters);
        assertTrue(c.get("CLEOPATRA").female);
        assertEquals(ScreenplayStudio.NARRATOR.voiceId, c.get("NARRATOR").voiceId);
        assertEquals(ScreenplayStudio.HEAVEN.voiceId, c.get("A VOICE FROM HEAVEN").voiceId);
        java.util.Set<String> males = new java.util.HashSet<>();
        males.add(c.get("PHARAOH NARMER").voiceId);
        males.add(c.get("AKHENATEN").voiceId);
        males.add(c.get("RAMSES II").voiceId);
        assertEquals(3, males.size());
        assertFalse(c.get("PHARAOH NARMER").female);
        assertEquals(0.75, ScreenplayStudio.deliverySettings("whispers", 0.5, 0.3)[0], 0.001);
    }

    @Test public void scopedKeyDetection() {
        assertTrue(ScreenplayStudio.scopedPermissionDenied(401, "{\"detail\":{\"status\":\"missing_permissions\",\"message\":\"The API key you used is missing the permission user_read\"}}"));
        assertTrue(ScreenplayStudio.scopedPermissionDenied(401, "missing permission voices_read"));
        assertFalse(ScreenplayStudio.scopedPermissionDenied(401, "{\"detail\":{\"status\":\"invalid_api_key\"}}"));
        assertFalse(ScreenplayStudio.scopedPermissionDenied(200, "missing_permissions"));
        String fake32 = "0123456789abcdef0123456789abcdef";
        assertNotNull(ScreenplayStudio.invalidKeyHint(fake32, "invalid_api_key"));
        assertNull(ScreenplayStudio.invalidKeyHint("sk_example", "missing_permissions"));
    }
}
