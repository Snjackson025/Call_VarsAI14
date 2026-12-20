package com.snjackson.callvars;

import org.junit.Test;
import static org.junit.Assert.*;

/** v4.9.17: end-of-turn silence, speech gate, hallucination filter and duplicate suppression. */
public class SpeechGateTest {
    private static short[] tone(int ms, int amp) {
        short[] s = new short[16000 * ms / 1000];
        for (int i = 0; i < s.length; i++) s[i] = (short) (amp * Math.sin(i * 0.2));
        return s;
    }

    private static short[] noise(int ms) { return tone(ms, 40); }

    @Test public void silenceWindowIsAtLeast1600() {
        assertEquals(1600, HearGate.endOfTurnMs(350));
        assertEquals(1600, HearGate.endOfTurnMs(500));
        assertEquals(1800, HearGate.endOfTurnMs(1800));
    }

    @Test public void midSentencePauseDoesNotSplitButLongSilenceEnds() {
        TurnTaker t = new TurnTaker();
        t.endOfTurnMs = HearGate.endOfTurnMs(500);
        for (int i = 0; i < 50; i++) t.feed(noise(20), 320, false);
        boolean started = false, finishedEarly = false, finished = false;
        for (int i = 0; i < 40; i++) if (t.feed(tone(20, 6000), 320, false) == TurnTaker.USER_STARTED) started = true;
        // 900 ms pause mid-sentence
        for (int i = 0; i < 45; i++) if (t.feed(noise(20), 320, false) == TurnTaker.USER_FINISHED) finishedEarly = true;
        for (int i = 0; i < 40; i++) t.feed(tone(20, 6000), 320, false);
        assertTrue(started);
        assertFalse("900 ms pause split the sentence", finishedEarly);
        int silent = 0;
        for (int i = 0; i < 120 && !finished; i++) { if (t.feed(noise(20), 320, false) == TurnTaker.USER_FINISHED) finished = true; silent += 20; }
        assertTrue(finished);
        assertTrue("ended after " + silent, silent >= 1500 && silent <= 1900);
    }

    @Test public void roomNoiseIsNotSent() {
        assertTrue(HearGate.tooLittleSpeech(100, -30, -60));
        assertTrue(HearGate.tooLittleSpeech(900, -65, -70));
        assertTrue(HearGate.tooLittleSpeech(900, -50, -47));
        assertFalse(HearGate.tooLittleSpeech(900, -30, -60));
    }

    @Test public void hallucinationsDroppedButRealSpeechKept() {
        assertTrue(HearGate.dropHallucination("Bye bye.", 700, -50, -60));
        assertTrue(HearGate.dropHallucination("Thank you for watching.", 1500, -55, -60));
        assertTrue(HearGate.dropHallucination("Subtitles by the Amara.org community", 2000, -50, -60));
        assertTrue(HearGate.dropHallucination("...", 800, -50, -60));
        assertTrue(HearGate.dropHallucination("You", 500, -45, -60));
        assertFalse(HearGate.dropHallucination("What's the weather?", 1500, -30, -60));
        assertFalse(HearGate.dropHallucination("Open my keys", 1200, -30, -60));
        assertFalse(HearGate.dropHallucination("Stop", 600, -30, -60));
        assertFalse("clearly spoken bye stays", HearGate.dropHallucination("Bye.", 1500, -25, -60));
    }

    @Test public void duplicateWithinWindowSuppressed() {
        HearGate.Dedup d = new HearGate.Dedup();
        assertFalse(d.isRepeat("Bye bye.", 1000));
        assertTrue(d.isRepeat("bye bye", 3000));
        assertFalse(d.isRepeat("Bye bye.", 9000));
        assertFalse(d.isRepeat("What's the weather?", 9500));
    }
}
