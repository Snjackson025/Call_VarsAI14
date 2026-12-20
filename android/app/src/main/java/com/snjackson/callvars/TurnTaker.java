package com.snjackson.callvars;

import java.util.Arrays;

/**
 * Turn-taking for a live conversation: voice activity, backchannel moments,
 * end of turn, and barge-in. Same logic as TurnTaker in VoiceAgent.h.
 */
final class TurnTaker {
    static final int NONE = 0, USER_STARTED = 1, BACKCHANNEL = 2, USER_FINISHED = 3, BARGE_IN = 4;
    static final int SAMPLE_RATE = 16000;

    int endOfTurnMs = 650, backchannelGapMs = 240, backchannelMinTalkMs = 1600,
        backchannelCooldownMs = 4500, bargeInMs = 220, minUtteranceMs = 250,
        maxUtteranceMs = 20000;
    // 4.4.1: loosened so normal and quiet voices pass. 4.2.2's 450 ms minimum dropped short answers ("yes", "okay"),
    // and 12 dB over the floor with a -55 dBFS floor missed quiet voices on Samsung's processed mic. Bumps and clicks are
    // caught later instead: an empty transcript or a hallucination phrase on near-silent audio is dropped (Phantom).
    double speechAboveNoiseDb = 9, bargeInExtraDb = 10, minSpeechDb = -62.0;
    /** The floor used for decisions never goes below this, so a mic that hands digital silence between words doesn't make every tick "speech". */
    double floorMinDb = -72;
    /** 4.4.2: audio kept from before speech starts, so recognizers get the whole first word. */
    int preRollMs = 400;

    private double level = -90, noise = -60, echo = -60;
    private final double[] minWin = new double[150];   // 4.4.1: ~3 s of frame levels (20 ms frames)
    private int minPos, minFill;
    private boolean talking, gapUsed;
    private int onsetMs, talkMs, silentMs, agentMs, sinceBackchannel = 1 << 20;
    private short[] preRoll = new short[0];
    private short[] utt = new short[SAMPLE_RATE * 4];
    private int uttLen;

    int feed(short[] s, int n, boolean agentSpeaking) {
        if (n <= 0) return NONE;
        double sum = 0;
        for (int i = 0; i < n; i++) sum += (double) s[i] * s[i];
        double rms = Math.sqrt(sum / n) / 32768.0;
        level = 20.0 * Math.log10(rms + 1e-9);
        int ms = n * 1000 / SAMPLE_RATE;

        // 4.4.1: frames the call zeroed (her own voice, echo guard) say nothing about the room, so they don't move the
        // noise floor. Before, they dragged it to -90, and then ordinary room noise counted as "talking" forever and the
        // turn never ended, so she never answered. The floor also creeps up slowly while "talking", so a turn can't stick.
        boolean gatedFrame = level < -150;
        if (!gatedFrame) {
            if (level < noise) noise = noise * 0.7 + level * 0.3;
            else if (!talking) noise += 0.02 * ms / 20.0;
            // Minimum statistics: the quietest frame of the last ~3 s is the room (speech always dips between words), so the
            // floor catches up with a louder room within seconds even mid-"turn", and a turn can't stick open.
            minWin[minPos] = level;
            minPos = (minPos + 1) % minWin.length;
            if (minFill < minWin.length) minFill++;
            if (minFill == minWin.length) {
                double m = 0;
                for (double v : minWin) m = Math.min(m, v);
                if (m > noise) noise = m;
            }
        }
        if (noise < -90) noise = -90;
        double floor = Math.max(noise, floorMinDb);

        boolean loud = !gatedFrame && level > floor + speechAboveNoiseDb && level > minSpeechDb;
        if (agentSpeaking) {
            if (agentMs < 400) echo = agentMs == 0 ? level : Math.max(echo, level);
            else if (level < echo) echo = echo * 0.95 + level * 0.05;
            else if (onsetMs == 0) echo += 0.05;
            agentMs += ms;
        } else {
            agentMs = 0;
            echo = noise;
        }
        boolean veryLoud = loud && agentMs >= 400 && level > Math.max(echo, floor) + bargeInExtraDb;

        int keep = SAMPLE_RATE * preRollMs / 1000;   // 4.4.2: 400 ms (was 300) so the first syllable is never clipped
        int newLen = Math.min(keep, preRoll.length + n);
        short[] pr = new short[newLen];
        int fromS = Math.min(n, newLen), fromOld = newLen - fromS;
        System.arraycopy(preRoll, preRoll.length - fromOld, pr, 0, fromOld);
        System.arraycopy(s, n - fromS, pr, fromOld, fromS);
        preRoll = pr;

        if (sinceBackchannel < 1000000) sinceBackchannel += ms;

        if (!talking) {
            if (agentSpeaking) {
                onsetMs = veryLoud ? onsetMs + ms : 0;
                if (onsetMs >= bargeInMs) { begin(); return BARGE_IN; }
                return NONE;
            }
            onsetMs = loud ? onsetMs + ms : 0;
            if (onsetMs >= 60) { begin(); return USER_STARTED; }
            return NONE;
        }

        append(s, n);
        if (loud) {
            talkMs += silentMs + ms;
            silentMs = 0;
            gapUsed = false;
            if (uttLen * 1000L / SAMPLE_RATE >= maxUtteranceMs) { talking = false; onsetMs = 0; return USER_FINISHED; }   // 4.4.1: never stuck
            return NONE;
        }
        silentMs += ms;
        if (silentMs >= endOfTurnMs) {
            talking = false;
            onsetMs = 0;
            if (talkMs >= minUtteranceMs) return USER_FINISHED;
            uttLen = 0;
            return NONE;
        }
        if (!gapUsed && silentMs >= backchannelGapMs && talkMs >= backchannelMinTalkMs
                && sinceBackchannel >= backchannelCooldownMs && !agentSpeaking) {
            gapUsed = true;
            sinceBackchannel = 0;
            return BACKCHANNEL;
        }
        return NONE;
    }

    boolean userTalking() { return talking; }
    /** v4.9.17: voiced milliseconds in the current/last turn. */
    int voicedMs() { return talkMs; }
    double levelDb() { return level; }
    /** 4.4.1: the room's noise floor right now, in dBFS (for the meter and the phantom check). */
    double noiseDb() { return Math.max(noise, floorMinDb); }

    short[] takeUtterance() {
        short[] out = Arrays.copyOf(utt, uttLen);
        uttLen = 0;
        return out;
    }

    private void begin() {
        talking = true;
        gapUsed = false;
        talkMs = onsetMs;
        silentMs = 0;
        uttLen = 0;
        append(preRoll, preRoll.length);
    }

    private void append(short[] s, int n) {
        if (uttLen + n > utt.length) utt = Arrays.copyOf(utt, Math.max(utt.length * 2, uttLen + n));
        System.arraycopy(s, 0, utt, uttLen, n);
        uttLen += n;
    }
}
