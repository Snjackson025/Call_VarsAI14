package com.snjackson.callvars;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import static org.junit.Assert.*;

/** v4.9.26: Interview Mode - context window, save/resume, escaping, watch log, report, narrow mode. */
public class InterviewModeTest {
    static File tmpDir() throws Exception { File d = Files.createTempDirectory("iv").toFile(); d.deleteOnExit(); return d; }

    @Test public void contextKeepsOnlyLastThreeExchanges() throws Exception {
        InterviewMode iv = new InterviewMode();
        for (int i = 1; i <= 5; i++) iv.answer("answer " + i, 100);
        String c = iv.context();
        assertFalse(c.contains("answer 1"));
        assertFalse(c.contains("answer 2"));
        assertTrue(c.contains("answer 3"));
        assertTrue(c.contains("answer 4"));
        assertTrue(c.contains("answer 5"));
        assertEquals(3, iv.contextSize());
        assertEquals(3, c.split("Q: ").length - 1);
    }

    @Test public void saveAndResumeAfterCrashAtQuestionTwo() throws Exception {
        File dir = tmpDir();
        InterviewMode iv = new InterviewMode();
        iv.client = "Saul";
        iv.file = InterviewMode.saveFile(dir, "Saul");
        assertEquals("interview-saul.save", iv.file.getName());
        iv.answer("Saul needs help", 500);
        iv.answer("Today", 700);
        iv.note("system freeze simulated - session saved");
        assertTrue(iv.file.isFile());
        assertFalse(new File(iv.file.getPath() + ".tmp").exists());

        InterviewMode r = new InterviewMode();
        r.file = InterviewMode.saveFile(dir, "saul");
        assertTrue(r.resume());
        assertEquals(2, r.next);
        assertEquals(2, r.done.size());
        assertEquals("Saul", r.client);
        assertEquals("Today", r.done.get(1).answer);
        assertEquals("Welcome back. We left off at question 3. Nothing was lost.", r.welcomeBack());
        assertEquals("What have you tried so far?", r.currentQuestion());
        assertEquals(3, r.watch.size());
        // a C++ style file without the script section also loads
        File cpp = new File(dir, "interview-cpp.save");
        Files.write(cpp.toPath(), "Ann\nintake interview\n1\n2026-12-22 10:00:00\tWhat is your name, and what do you need help with?\tAnn here\n--watch--\n".getBytes(StandardCharsets.UTF_8));
        InterviewMode c = new InterviewMode(); c.file = cpp;
        assertTrue(c.resume());
        assertEquals(1, c.next);
        assertEquals("Ann here", c.done.get(0).answer);
    }

    @Test public void tabAndNewlineEscapingRoundTrip() throws Exception {
        File dir = tmpDir();
        InterviewMode iv = new InterviewMode();
        iv.client = "Tab\tClient";
        iv.file = new File(dir, "interview-x.save");
        iv.answer("line one\nline two\twith tab \\ slash", 10);
        String raw = new String(Files.readAllBytes(iv.file.toPath()), StandardCharsets.UTF_8);
        String[] lines = raw.split("\n");
        assertEquals("Tab\\tClient", lines[0]);
        InterviewMode r = new InterviewMode(); r.file = iv.file;
        assertTrue(r.resume());
        assertEquals("Tab\tClient", r.client);
        assertEquals("line one\nline two\twith tab \\ slash", r.done.get(0).answer);
        assertEquals(1, r.done.size());
    }

    @Test public void watchLogAndReport() throws Exception {
        InterviewMode iv = new InterviewMode();
        iv.client = "Saul";
        iv.answer("same", 100);
        java.util.List<String> ev = iv.answer("Same", 20000);
        assertTrue(ev.contains("repeated answer"));
        assertTrue(iv.watch.get(iv.watch.size() - 2).event.contains("slow response / freeze"));
        iv.note("freeze / line drop logged by interviewer");
        String rep = iv.report();
        assertTrue(rep.startsWith("Interview report - Saul - intake interview\n"));
        assertTrue(rep.matches("(?s).*\\[\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\] Q: What is your name, and what do you need help with\\?\\n           A: same\\n.*"));
        assertTrue(rep.contains("System watch:\n"));
        assertTrue(rep.contains("repeated answer"));
        assertTrue(rep.contains("freeze / line drop logged by interviewer"));
    }

    @Test public void narrowModeKeepsScriptFixedDuringCall() {
        InterviewMode iv = new InterviewMode();
        assertTrue(iv.setScriptBeforeCall(Arrays.asList("Q one?", "Q two?")));
        assertEquals(2, iv.script.size());
        iv.started = true;
        assertFalse(iv.setScriptBeforeCall(Arrays.asList("Something else?")));
        assertEquals("Q one?", iv.script.get(0));
        assertEquals(5, InterviewMode.DEFAULT_SCRIPT.length);
    }
}
