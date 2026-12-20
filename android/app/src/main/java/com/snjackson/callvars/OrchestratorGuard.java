package com.snjackson.callvars;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Runtime reliability guards and live orchestrator state shared across Voice, AI, and Swarm:
 * 1. EchoFilter: suppresses speaker self-echo and Whisper "CallVarsAI14" prompt hallucinations.
 * 2. ProjectFocus: pins the active project goal and recent concrete deliverables into every AI turn.
 * 3. AntiLoopGuard: breaks duplicate tool-call loops and repeated identical/stall assistant replies.
 * 4. LiveOrchestratorState: real-time observable orchestrator status, progress, and step log for the main screen.
 */
final class OrchestratorGuard {
    private OrchestratorGuard() {}

    static String normalize(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    // ---------- 1. Self-Echo & "CallVarsAI14" Hallucination Filter ----------

    static final class EchoFilter {
        private static final long WINDOW_MS = 18_000L;
        private static final int MAX_RECENT = 6;
        private static final Set<String> CHANT_TOKENS = new HashSet<>(Arrays.asList(
                "call", "vars", "callvars", "callvarsai", "callvarsai14", "callvarsai214",
                "varsai", "varsai14", "varsai214", "ai", "ai14", "ai214", "14", "214",
                "hey", "ok", "okay", "hi", "hello", "um", "uh"
        ));

        private static final class Utterance {
            final String normalized;
            final Set<String> words;
            final long atMs;

            Utterance(String normalized, long atMs) {
                this.normalized = normalized;
                this.words = wordSet(normalized);
                this.atMs = atMs;
            }
        }

        private final Deque<Utterance> recentSpoken = new ArrayDeque<>();

        synchronized void recordAssistantSpoken(String text) {
            recordAssistantSpoken(text, System.currentTimeMillis());
        }

        synchronized void recordAssistantSpoken(String text, long nowMs) {
            String norm = normalize(text);
            if (norm.isEmpty()) return;
            recentSpoken.addLast(new Utterance(norm, nowMs));
            while (recentSpoken.size() > MAX_RECENT) recentSpoken.removeFirst();
            prune(nowMs);
        }

        synchronized void clear() {
            recentSpoken.clear();
        }

        /**
         * Strips Whisper prompt-hint prefixes ("Call Vars, Call_VarsAI14.") and returns null if the
         * transcript is a bare chant hallucination or speaker self-echo of a recent assistant utterance.
         */
        synchronized String cleanAndFilter(String rawHeard) {
            return cleanAndFilter(rawHeard, System.currentTimeMillis());
        }

        synchronized String cleanAndFilter(String rawHeard, long nowMs) {
            if (rawHeard == null) return null;
            String cleaned = rawHeard.trim();
            if (cleaned.isEmpty()) return null;

            // Strip any leading repeated "Call Vars / Call_VarsAI14" prefix if real words follow.
            cleaned = cleaned.replaceFirst(
                    "(?i)^\\s*(?:(?:hey\\s+)?call[\\s_\\-]*vars(?:[\\s_\\-]*ai(?:\\s*(?:14|214))?)?[\\s,.:;!?\\-]*)+",
                    ""
            ).trim();
            if (cleaned.isEmpty()) return null;

            String norm = normalize(cleaned);
            if (norm.isEmpty()) return null;

            // Reject transcripts made purely of "Call Vars / AI14" chant tokens.
            if (isChantHallucination(norm)) return null;

            prune(nowMs);
            Set<String> heardWords = wordSet(norm);
            if (heardWords.isEmpty()) return null;

            for (Utterance u : recentSpoken) {
                if (u.normalized.equals(norm)) return null;
                // v4.9.16: a real question or request is never treated as echo just because its words appeared in a reply
                // (for example the user asking "what's the weather" after the assistant mentioned the weather).
                boolean asks = isQuestionOrRequest(cleaned, norm);
                if (!asks && norm.length() >= 8 && u.normalized.contains(norm)) return null;
                if (!asks && u.normalized.length() >= 8 && norm.contains(u.normalized)) return null;

                // Containment overlap: if >= 60% of the heard words appear in a recent spoken reply, it is speaker echo.
                int overlap = 0;
                for (String w : heardWords) {
                    if (u.words.contains(w)) overlap++;
                }
                double containment = (double) overlap / heardWords.size();
                if (!asks && heardWords.size() >= 3 && containment >= 0.60) return null;
                if (heardWords.size() <= 2 && overlap == heardWords.size() && u.normalized.contains(norm)) return null;
            }
            return cleaned;
        }

        /** Questions and requests ("what's the weather", "tell me...", "can you...") are real user turns. */
        static boolean isQuestionOrRequest(String cleaned, String norm) {
            if (cleaned != null && cleaned.trim().endsWith("?")) return true;
            String first = norm.split("\\s+")[0];
            for (String q : new String[]{"what", "whats", "who", "where", "when", "why", "how", "which", "can", "could", "will",
                    "would", "do", "does", "did", "is", "are", "tell", "show", "give", "please", "find", "search", "check"})
                if (first.equals(q)) return true;
            return false;
        }

        static boolean isChantHallucination(String normalized) {
            if (normalized == null || normalized.isEmpty()) return true;
            String[] parts = normalized.split("\\s+");
            int nonChant = 0;
            int callVarsCount = 0;
            for (String p : parts) {
                if (p.contains("callvars") || p.equals("vars") || p.equals("varsai14") || p.equals("ai14") || p.equals("ai214")) {
                    callVarsCount++;
                }
                if (!CHANT_TOKENS.contains(p)) nonChant++;
            }
            // All tokens are wake/chant tokens, OR repeated callvars chant with almost no real content.
            if (nonChant == 0) return true;
            return callVarsCount >= 2 && nonChant <= 1;
        }

        private void prune(long nowMs) {
            while (!recentSpoken.isEmpty() && nowMs - recentSpoken.peekFirst().atMs > WINDOW_MS) {
                recentSpoken.removeFirst();
            }
        }

        private static Set<String> wordSet(String normalized) {
            Set<String> s = new HashSet<>();
            for (String p : normalized.split("\\s+")) {
                if (p.length() >= 2) s.add(p);
            }
            return s;
        }
    }

    // ---------- 2. Pinned Active Project Focus ----------

    static final class ProjectFocus {
        private static final int MAX_DELIVERABLES = 8;
        private String projectName = "";
        private String projectGoal = "";
        private final List<String> deliverables = new ArrayList<>();

        synchronized void setProject(String name, String goal) {
            this.projectName = name == null ? "" : name.trim();
            this.projectGoal = goal == null ? "" : goal.trim();
        }

        synchronized void recordDeliverable(String summary) {
            if (summary == null || summary.trim().isEmpty()) return;
            String s = summary.trim();
            if (s.length() > 180) s = s.substring(0, 180) + "\u2026";
            deliverables.add(s);
            while (deliverables.size() > MAX_DELIVERABLES) deliverables.remove(0);
        }

        synchronized void clear() {
            projectName = "";
            projectGoal = "";
            deliverables.clear();
        }

        synchronized String projectName() { return projectName; }
        synchronized String projectGoal() { return projectGoal; }
        synchronized boolean hasActiveProject() { return !projectGoal.isEmpty() || !projectName.isEmpty(); }
        synchronized List<String> deliverables() { return new ArrayList<>(deliverables); }

        synchronized String promptSection() {
            StringBuilder sb = new StringBuilder();
            sb.append("\n\nExecution & Focus Rules (strict):\n");
            sb.append("- STAY FOCUSED on the user's project and produce real, concrete results right now.\n");
            sb.append("- ACT, DON'T JUST TALK: when asked to work on a project, business automation, or multi-step task, "
                    + "immediately execute the real tool (such as run_business_swarm, write_file, run_code, or web_search) "
                    + "and report the concrete output produced.\n");
            sb.append("- NEVER repeat the same reply twice, NEVER chant your own name, and NEVER claim 'I am working on it' "
                    + "without actually running a tool or delivering a concrete result.\n");
            if (hasActiveProject()) {
                sb.append("\nPinned Active Project:\n");
                if (!projectName.isEmpty()) sb.append("- Project: ").append(projectName).append('\n');
                if (!projectGoal.isEmpty()) sb.append("- Goal: ").append(projectGoal).append('\n');
                if (!deliverables.isEmpty()) {
                    sb.append("- Recent Concrete Deliverables:\n");
                    for (String d : deliverables) sb.append("  * ").append(d).append('\n');
                }
            }
            return sb.toString();
        }
    }

    // ---------- 3. Anti-Loop Guard (Tool-Call & Reply Repetition) ----------

    static final class AntiLoopGuard {
        private final Map<String, Integer> toolCallCounts = new HashMap<>();
        private String lastReplyNorm = "";
        private int consecutiveRepeatReplies = 0;

        /** Call at the start of each user turn to reset per-turn tool-call loop counters. */
        synchronized void startTurn() {
            toolCallCounts.clear();
        }

        /**
         * Records a tool call signature (name + normalized args). Returns true if this exact call
         * has already been executed in this turn and is looping.
         */
        synchronized boolean isDuplicateToolCall(String toolName, String argsJson) {
            String sig = (toolName == null ? "" : toolName.trim()) + "|" + normalize(argsJson);
            int count = toolCallCounts.getOrDefault(sig, 0) + 1;
            toolCallCounts.put(sig, count);
            return count >= 2;
        }

        /**
         * Checks whether a proposed assistant reply is repeating the previous reply or stalling
         * in a loop. Returns true if it should be replaced with a concrete loop-breaker response.
         */
        synchronized boolean isRepetitiveReply(String reply) {
            String norm = normalize(reply);
            if (norm.isEmpty()) return false;
            if (EchoFilter.isChantHallucination(norm)) return true;

            boolean similar = !lastReplyNorm.isEmpty() && (norm.equals(lastReplyNorm) || wordJaccard(norm, lastReplyNorm) >= 0.82);
            if (similar) {
                consecutiveRepeatReplies++;
                return consecutiveRepeatReplies >= 1;
            }
            lastReplyNorm = norm;
            consecutiveRepeatReplies = 0;
            return false;
        }

        synchronized void reset() {
            toolCallCounts.clear();
            lastReplyNorm = "";
            consecutiveRepeatReplies = 0;
        }

        private static double wordJaccard(String a, String b) {
            Set<String> sa = new HashSet<>(Arrays.asList(a.split("\\s+")));
            Set<String> sb = new HashSet<>(Arrays.asList(b.split("\\s+")));
            if (sa.isEmpty() || sb.isEmpty()) return 0.0;
            int inter = 0;
            for (String w : sa) if (sb.contains(w)) inter++;
            int union = sa.size() + sb.size() - inter;
            return union == 0 ? 0.0 : (double) inter / union;
        }
    }

    // ---------- 4. Live Orchestrator State (Main Screen Visibility & Bot Telemetry) ----------

    static final class LiveOrchestratorState {
        enum Status { IDLE, RUNNING, DONE, ERROR, STOPPED }

        static final class BotActivity {
            final String botName;
            final String status; // RUNNING, DONE, FAILED, STOPPED
            final String action;
            final String outputPreview;
            final long updatedAtMs;

            BotActivity(String botName, String status, String action, String outputPreview, long updatedAtMs) {
                this.botName = botName;
                this.status = status;
                this.action = action;
                this.outputPreview = outputPreview;
                this.updatedAtMs = updatedAtMs;
            }
        }

        static final class Snapshot {
            final Status status;
            final String activeProject;
            final String currentStep;
            final int activeBots;
            final int totalBotsUsed;
            final int completedSteps;
            final int totalSteps;
            final int toolCallsExecuted;
            final long elapsedMs;
            final List<BotActivity> bots;
            final List<String> logs;

            Snapshot(Status status, String activeProject, String currentStep,
                     int activeBots, int totalBotsUsed, int completedSteps, int totalSteps,
                     int toolCallsExecuted, long elapsedMs,
                     List<BotActivity> bots, List<String> logs) {
                this.status = status;
                this.activeProject = activeProject;
                this.currentStep = currentStep;
                this.activeBots = activeBots;
                this.totalBotsUsed = totalBotsUsed;
                this.completedSteps = completedSteps;
                this.totalSteps = totalSteps;
                this.toolCallsExecuted = toolCallsExecuted;
                this.elapsedMs = elapsedMs;
                this.bots = bots;
                this.logs = logs;
            }

            /** Compact telemetry strip: "Active: 2 | Bots used: 4 | Done: 2/5 | Tools: 3 | 12s" */
            String countersSummary() {
                long sec = Math.max(0L, elapsedMs / 1000L);
                String done = totalSteps > 0 ? (completedSteps + "/" + totalSteps) : String.valueOf(completedSteps);
                return "Active: " + activeBots
                        + "  \u2022  Bots used: " + totalBotsUsed
                        + "  \u2022  Done: " + done
                        + "  \u2022  Tools: " + toolCallsExecuted
                        + "  \u2022  " + sec + "s";
            }
        }

        interface Listener {
            void onOrchestratorState(Snapshot snapshot);
        }

        private static final LiveOrchestratorState INSTANCE = new LiveOrchestratorState();
        static LiveOrchestratorState get() { return INSTANCE; }

        private Status status = Status.IDLE;
        private String activeProject = "No active project";
        private String currentStep = "Ready — tap Open or give a project goal";
        private int completedSteps = 0;
        private int totalSteps = 0;
        private int toolCallsExecuted = 0;
        private long runStartedAtMs = 0L;
        private long runFinishedAtMs = 0L;
        private final java.util.LinkedHashMap<String, BotActivity> bots = new java.util.LinkedHashMap<>();
        private final List<String> logs = new ArrayList<>();
        private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

        void addListener(Listener l) {
            if (l != null) {
                listeners.addIfAbsent(l);
                l.onOrchestratorState(snapshot());
            }
        }

        void removeListener(Listener l) {
            if (l != null) listeners.remove(l);
        }

        synchronized Snapshot snapshot() {
            int active = 0;
            for (BotActivity b : bots.values()) {
                if ("RUNNING".equals(b.status)) active++;
            }
            long elapsed = 0L;
            if (runStartedAtMs > 0L) {
                long end = (status == Status.RUNNING || runFinishedAtMs <= 0L)
                        ? System.currentTimeMillis() : runFinishedAtMs;
                elapsed = Math.max(0L, end - runStartedAtMs);
            }
            return new Snapshot(
                    status, activeProject, currentStep,
                    active, bots.size(), completedSteps, totalSteps,
                    toolCallsExecuted, elapsed,
                    new ArrayList<>(bots.values()), new ArrayList<>(logs)
            );
        }

        /** Starts a fresh multi-bot run (resets per-run bot map and timer). */
        void startRun(String project, int total) {
            Snapshot snap;
            synchronized (this) {
                this.status = Status.RUNNING;
                if (project != null && !project.trim().isEmpty()) this.activeProject = project.trim();
                this.currentStep = "Coordinator planning & dispatching bots\u2026";
                this.completedSteps = 0;
                this.totalSteps = Math.max(0, total);
                this.runStartedAtMs = System.currentTimeMillis();
                this.runFinishedAtMs = 0L;
                this.bots.clear();
                appendLog("\u25B6 Started run: " + this.activeProject);
                snap = snapshot();
            }
            emit(snap);
        }

        /** Records a specific bot starting a concrete action. */
        void botStarted(String project, String botName, String action, int completed, int total) {
            Snapshot snap;
            synchronized (this) {
                if (this.runStartedAtMs == 0L || this.status != Status.RUNNING) {
                    this.runStartedAtMs = System.currentTimeMillis();
                    this.runFinishedAtMs = 0L;
                }
                this.status = Status.RUNNING;
                if (project != null && !project.trim().isEmpty()) this.activeProject = project.trim();
                String bName = botName == null || botName.trim().isEmpty() ? "Bot" : botName.trim();
                String act = action == null ? "Working\u2026" : action.trim();
                this.currentStep = bName + ": " + act;
                this.completedSteps = Math.max(0, completed);
                this.totalSteps = Math.max(this.totalSteps, Math.max(0, total));
                this.toolCallsExecuted++;
                this.bots.put(bName, new BotActivity(bName, "RUNNING", act, "", System.currentTimeMillis()));
                appendLog("\u25B6 " + bName + " \u2014 " + act);
                snap = snapshot();
            }
            emit(snap);
        }

        /** Records a specific bot finishing with a concrete output preview. */
        void botCompleted(String botName, String action, String resultPreview, int completed, int total) {
            Snapshot snap;
            synchronized (this) {
                String bName = botName == null || botName.trim().isEmpty() ? "Bot" : botName.trim();
                String act = action == null ? "" : action.trim();
                String preview = resultPreview == null ? "" : resultPreview.replaceAll("\\s+", " ").trim();
                if (preview.length() > 95) preview = preview.substring(0, 95) + "\u2026";
                this.completedSteps = Math.max(this.completedSteps, Math.max(0, completed));
                this.totalSteps = Math.max(this.totalSteps, Math.max(0, total));
                this.bots.put(bName, new BotActivity(bName, "DONE", act, preview, System.currentTimeMillis()));
                appendLog("\u2713 " + bName + (preview.isEmpty() ? "" : " \u2192 " + preview));
                snap = snapshot();
            }
            emit(snap);
        }

        /** Records a bot error cleanly. */
        void botFailed(String botName, String error, int completed, int total) {
            Snapshot snap;
            synchronized (this) {
                String bName = botName == null || botName.trim().isEmpty() ? "Bot" : botName.trim();
                String err = error == null ? "Error" : error.trim();
                this.completedSteps = Math.max(0, completed);
                this.totalSteps = Math.max(this.totalSteps, Math.max(0, total));
                this.bots.put(bName, new BotActivity(bName, "FAILED", err, "", System.currentTimeMillis()));
                appendLog("\u26A0\uFE0F " + bName + " failed: " + err);
                snap = snapshot();
            }
            emit(snap);
        }

        void startTask(String project, String step, int completed, int total) {
            botStarted(project, "AI Tool Bot", step, completed, total);
        }

        void stepCompleted(String step, String resultPreview, int completed, int total) {
            botCompleted("AI Tool Bot", step, resultPreview, completed, total);
        }

        void finish(String summary, boolean ok) {
            Snapshot snap;
            synchronized (this) {
                this.status = ok ? Status.DONE : Status.ERROR;
                this.runFinishedAtMs = System.currentTimeMillis();
                this.currentStep = summary == null || summary.trim().isEmpty()
                        ? (ok ? "Completed" : "Finished with errors")
                        : summary.trim();
                if (this.currentStep.length() > 110) this.currentStep = this.currentStep.substring(0, 110) + "\u2026";
                // Mark any lingering RUNNING bot as DONE/FAILED when run finishes.
                for (Map.Entry<String, BotActivity> e : new ArrayList<>(bots.entrySet())) {
                    if ("RUNNING".equals(e.getValue().status)) {
                        BotActivity b = e.getValue();
                        bots.put(e.getKey(), new BotActivity(b.botName, ok ? "DONE" : "FAILED", b.action, b.outputPreview, System.currentTimeMillis()));
                    }
                }
                appendLog((ok ? "\u2705 " : "\u26A0\uFE0F ") + this.currentStep);
                snap = snapshot();
            }
            emit(snap);
        }

        void stop(String reason) {
            Snapshot snap;
            synchronized (this) {
                this.status = Status.STOPPED;
                this.runFinishedAtMs = System.currentTimeMillis();
                this.currentStep = reason == null || reason.trim().isEmpty() ? "Stopped by user" : reason.trim();
                for (Map.Entry<String, BotActivity> e : new ArrayList<>(bots.entrySet())) {
                    if ("RUNNING".equals(e.getValue().status)) {
                        BotActivity b = e.getValue();
                        bots.put(e.getKey(), new BotActivity(b.botName, "STOPPED", b.action, b.outputPreview, System.currentTimeMillis()));
                    }
                }
                appendLog("\u23F9 " + this.currentStep);
                snap = snapshot();
            }
            emit(snap);
        }

        synchronized void resetForTest() {
            status = Status.IDLE;
            activeProject = "No active project";
            currentStep = "Ready";
            completedSteps = 0;
            totalSteps = 0;
            toolCallsExecuted = 0;
            runStartedAtMs = 0L;
            runFinishedAtMs = 0L;
            bots.clear();
            logs.clear();
        }

        private void appendLog(String line) {
            String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
            logs.add("[" + ts + "] " + line);
            while (logs.size() > 25) logs.remove(0);
        }

        private void emit(Snapshot snap) {
            for (Listener l : listeners) {
                try { l.onOrchestratorState(snap); } catch (Exception ignored) { }
            }
        }
    }
}
