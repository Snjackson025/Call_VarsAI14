package com.snjackson.callvars;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * v4.9.26: CallVars Interview Mode logic, ported from Saul's InterviewMode.cpp.
 * Pure Java (no Android classes) so it is fully unit-testable.
 * Saul's rules: prepare before the call, stay narrow during it; only the last 3 exchanges ride along;
 * every answer saved the second it is spoken, local first; crash = resume from the last saved line;
 * offline-safe; watch latency/freezes/repeats; nothing sends until the human says yes.
 * Save file: interview-<slug>.save, same tab-delimited format as the C++ core.
 */
final class InterviewMode {
    static final long SLOW_MS = 15000;
    static final String[] DEFAULT_SCRIPT = {
            "What is your name, and what do you need help with?",
            "When did this start?",
            "What have you tried so far?",
            "What does a good outcome look like for you?",
            "Is there anything else I should know?",
    };

    static final class Exchange { String question, answer, at; Exchange(String q, String a, String at) { question = q; answer = a; this.at = at; } }
    static final class WatchLog { String event, at; WatchLog(String event, String at) { this.event = event; this.at = at; } }

    String client = "Client", purpose = "intake interview";
    final List<String> script = new ArrayList<>();
    final List<Exchange> done = new ArrayList<>();
    final List<WatchLog> watch = new ArrayList<>();
    int next = 0;
    boolean started = false, finished = false;
    File file;

    InterviewMode() { for (String q : DEFAULT_SCRIPT) script.add(q); }

    static String nowStamp() { return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()); }

    static String slug(String client) {
        String s = client == null ? "" : client.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.isEmpty() ? "client" : s;
    }
    static File saveFile(File dir, String client) { return new File(dir, "interview-" + slug(client) + ".save"); }

    /** Before the call only: replace the ordered script. During the call the script is fixed (narrow mode). */
    boolean setScriptBeforeCall(List<String> questions) {
        if (started) return false;
        List<String> clean = new ArrayList<>();
        if (questions != null) for (String q : questions) if (q != null && !q.trim().isEmpty()) clean.add(q.trim());
        if (clean.isEmpty()) return false;
        script.clear(); script.addAll(clean);
        return true;
    }

    // ---- escaping: one exchange stays one line ----
    static String esc(String s) {
        if (s == null) return "";
        StringBuilder o = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') o.append("\\\\");
            else if (c == '\t') o.append("\\t");
            else if (c == '\n') o.append("\\n");
            else if (c == '\r') o.append("\\r");
            else o.append(c);
        }
        return o.toString();
    }
    static String unesc(String s) {
        StringBuilder o = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                o.append(n == 't' ? '\t' : n == 'n' ? '\n' : n == 'r' ? '\r' : n);
            } else o.append(c);
        }
        return o.toString();
    }

    /** Context that rides along: last 3 exchanges only. No looping library. */
    String context() {
        StringBuilder c = new StringBuilder();
        int start = done.size() > 3 ? done.size() - 3 : 0;
        for (int i = start; i < done.size(); i++) c.append("Q: ").append(done.get(i).question).append("\nA: ").append(done.get(i).answer).append("\n");
        return c.toString();
    }
    int contextSize() { return Math.min(3, done.size()); }

    String serialize() {
        StringBuilder f = new StringBuilder();
        f.append(esc(client)).append("\n").append(esc(purpose)).append("\n").append(next).append("\n");
        for (Exchange e : done) f.append(e.at).append("\t").append(esc(e.question)).append("\t").append(esc(e.answer)).append("\n");
        f.append("--watch--\n");
        for (WatchLog w : watch) f.append(w.at).append("\t").append(esc(w.event)).append("\n");
        // script + state, kept after the C++ sections so the C++ core can still read the file
        f.append("--script--\n");
        for (String q : script) f.append(esc(q)).append("\n");
        return f.toString();
    }

    /** Atomic write: .tmp then rename, so a crash mid-write never corrupts the saved session. */
    void save() throws IOException {
        if (file == null) return;
        File dir = file.getParentFile();
        if (dir != null) dir.mkdirs();
        File tmp = new File(file.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(serialize().getBytes(StandardCharsets.UTF_8));
            o.getFD().sync();
        }
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    void parse(String text) {
        done.clear(); watch.clear();
        List<String> loadedScript = new ArrayList<>();
        String[] lines = text.replace("\r\n", "\n").split("\n", -1);
        client = lines.length > 0 ? unesc(lines[0]) : client;
        purpose = lines.length > 1 ? unesc(lines[1]) : purpose;
        try { next = lines.length > 2 ? Integer.parseInt(lines[2].trim()) : 0; } catch (Exception e) { next = 0; }
        int section = 0; // 0 exchanges, 1 watch, 2 script
        for (int i = 3; i < lines.length; i++) {
            String line = lines[i];
            if (line.equals("--watch--")) { section = 1; continue; }
            if (line.equals("--script--")) { section = 2; continue; }
            if (line.isEmpty()) continue;
            if (section == 2) { loadedScript.add(unesc(line)); continue; }
            int a = line.indexOf('\t');
            if (a < 0) continue;
            if (section == 1) watch.add(new WatchLog(unesc(line.substring(a + 1)), line.substring(0, a)));
            else {
                int b = line.indexOf('\t', a + 1);
                if (b < 0) continue;
                done.add(new Exchange(unesc(line.substring(a + 1, b)), unesc(line.substring(b + 1)), line.substring(0, a)));
            }
        }
        if (!loadedScript.isEmpty()) { script.clear(); script.addAll(loadedScript); }
        if (next < done.size()) next = done.size();
    }

    /** Crash? pick up where it froze. */
    boolean resume() throws IOException {
        if (file == null || !file.isFile()) return false;
        parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        boolean ok = !done.isEmpty() || next > 0;
        if (ok) { started = true; finished = next >= script.size(); }
        return ok;
    }

    String welcomeBack() { return "Welcome back. We left off at question " + (next + 1) + ". Nothing was lost."; }

    void note(String event) throws IOException { watch.add(new WatchLog(event, nowStamp())); save(); }

    String currentQuestion() { return next < script.size() ? script.get(next) : null; }

    /**
     * Save an answer immediately. latencyMs = time from asking the question to receiving the answer.
     * Returns watch events logged for this answer.
     */
    List<String> answer(String text, long latencyMs) throws IOException {
        List<String> events = new ArrayList<>();
        if (finished || next >= script.size()) return events;
        String a = text == null ? "" : text.trim();
        String prev = done.isEmpty() ? null : done.get(done.size() - 1).answer;
        done.add(new Exchange(script.get(next), a, nowStamp()));
        next++;
        save();                                   // saved the second it is spoken
        String lat = "answer latency " + latencyMs + " ms" + (latencyMs > SLOW_MS ? " - slow response / freeze" : "");
        watch.add(new WatchLog(lat, nowStamp())); events.add(lat);
        if (prev != null && !a.isEmpty() && prev.trim().equalsIgnoreCase(a)) { watch.add(new WatchLog("repeated answer: \"" + a + "\"", nowStamp())); events.add("repeated answer"); }
        save();
        if (next >= script.size()) finished = true;
        return events;
    }

    /** Log when a question is asked again. */
    void questionRepeated() throws IOException { note("repeated question: " + currentQuestion()); }

    /** Report writes itself, timestamped (same layout as the C++ core). */
    String report() {
        StringBuilder r = new StringBuilder("Interview report - " + client + " - " + purpose + "\n");
        for (Exchange e : done) r.append("[").append(e.at).append("] Q: ").append(e.question).append("\n           A: ").append(e.answer).append("\n");
        if (!watch.isEmpty()) {
            r.append("System watch:\n");
            for (WatchLog w : watch) r.append("[").append(w.at).append("] ").append(w.event).append("\n");
        }
        return r.toString();
    }
}
