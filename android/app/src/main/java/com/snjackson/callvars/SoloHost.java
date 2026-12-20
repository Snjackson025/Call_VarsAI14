package com.snjackson.callvars;

/** v4.9.12: Solo Live host lines that never leave the stream silent, even when the AI is unavailable. */
final class SoloHost {
    private SoloHost() {}

    static final String[] FALLBACK = {
            "Let's keep going. If you just joined, welcome in. Tell me in the chat what you want to hear about next.",
            "Here's something to think about while you're here. What's one thing you want to get done today? Drop it in the chat.",
            "Thanks for hanging out on this live. I'm reading the chat, so send your questions and I'll get to them.",
            "Quick check-in with everybody watching. Where are you tuning in from? Say hi in the chat.",
            "If this is useful, stick around. I'll keep talking through the topic and take your questions as they come in.",
            "Alright, next point. The best way to get better at anything is to show up and keep going, one step at a time.",
    };

    static String opening(String topic) {
        String t = topic == null ? "" : topic.trim();
        return "What's good everybody, welcome to the live. CallVars is live right now"
                + (t.isEmpty() ? "." : ", and today we're talking about " + t + ".")
                + " Drop your questions in the chat and I'll get to them.";
    }

    /** Uses the AI line when it has real words; otherwise a fallback line that differs from the last one. */
    static String choose(String aiLine, int index, String lastSaid) {
        if (aiLine != null && aiLine.trim().length() >= 8) return aiLine.trim();
        for (int i = 0; i < FALLBACK.length; i++) {
            String line = FALLBACK[Math.floorMod(index + i, FALLBACK.length)];
            if (!line.equals(lastSaid)) return line;
        }
        return FALLBACK[0];
    }

    static boolean shouldContinue(boolean soloMode, boolean stopped) {
        return soloMode && !stopped;
    }
}
