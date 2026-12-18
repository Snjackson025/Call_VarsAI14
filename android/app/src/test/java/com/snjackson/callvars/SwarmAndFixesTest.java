package com.snjackson.callvars;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class SwarmAndFixesTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    // ---------- Glitch Fix Tests ----------

    @Test
    public void aiClientFirstMessageExtractsValidChoice() throws Exception {
        String json = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"Hello!\"}}]}";
        JSONObject msg = AiClient.firstMessage(json);
        assertEquals("Hello!", msg.optString("content"));
    }

    @Test
    public void aiClientFirstMessageRejectsEmptyChoicesGracefully() {
        String json = "{\"choices\":[],\"error\":{\"message\":\"Safety filter triggered\"}}";
        try {
            AiClient.firstMessage(json);
            fail("Expected exception on empty choices");
        } catch (Exception e) {
            assertTrue(e.getMessage().contains("Safety filter triggered"));
        }
    }

    @Test
    public void aiClientFirstMessageRejectsMissingMessageGracefully() {
        String json = "{\"choices\":[{}]}";
        try {
            AiClient.firstMessage(json);
            fail("Expected exception on missing message");
        } catch (Exception e) {
            assertTrue(e.getMessage().contains("empty message"));
        }
    }

    // ---------- SwarmModels Tests ----------

    @Test
    public void templatesBuildValidDagsAndRoundTripJson() throws Exception {
        assertEquals(4, SwarmModels.templates().size());
        for (SwarmModels.WorkflowTemplate tpl : SwarmModels.templates()) {
            SwarmModels.SwarmRun run = SwarmModels.createRun(tpl.id, "");
            assertFalse("Template " + tpl.id + " must have tasks", run.tasks.isEmpty());
            JSONObject serialized = run.toJson();
            SwarmModels.SwarmRun restored = SwarmModels.SwarmRun.fromJson(serialized);
            assertEquals(run.id, restored.id);
            assertEquals(run.title, restored.title);
            assertEquals(run.tasks.size(), restored.tasks.size());
        }
    }

    @Test
    public void roleParsingHandlesSynonyms() {
        assertEquals(SwarmModels.AgentRole.SALES, SwarmModels.AgentRole.parse("CRM Outreach"));
        assertEquals(SwarmModels.AgentRole.FINANCE, SwarmModels.AgentRole.parse("invoicing"));
        assertEquals(SwarmModels.AgentRole.SUPPORT, SwarmModels.AgentRole.parse("inbox triage"));
        assertEquals(SwarmModels.AgentRole.MARKETING, SwarmModels.AgentRole.parse("campaign"));
        assertEquals(SwarmModels.AgentRole.RESEARCH, SwarmModels.AgentRole.parse("competitor intel"));
        assertEquals(SwarmModels.AgentRole.OPERATIONS, SwarmModels.AgentRole.parse("unknown_role"));
    }

    @Test
    public void deterministicDecompositionMatchesKeywordsAndEndsWithOps() {
        List<SwarmModels.SwarmTask> tasks = SwarmModels.decomposeDeterministically(
                "Automate overdue invoice reminders and customer support ticket triage");
        assertTrue(tasks.size() >= 4);
        assertEquals(SwarmModels.AgentRole.RESEARCH, tasks.get(0).role);
        assertEquals(SwarmModels.AgentRole.OPERATIONS, tasks.get(tasks.size() - 1).role);
        boolean hasFinance = false, hasSupport = false;
        for (SwarmModels.SwarmTask t : tasks) {
            if (t.role == SwarmModels.AgentRole.FINANCE) hasFinance = true;
            if (t.role == SwarmModels.AgentRole.SUPPORT) hasSupport = true;
        }
        assertTrue(hasFinance);
        assertTrue(hasSupport);
    }

    @Test
    public void parseDecomposedTasksStripsInvalidAndCyclicDependencies() {
        String raw = "Here is the plan: ["
                + "{\"id\":\"t1\",\"title\":\"Research\",\"description\":\"Do research\",\"role\":\"RESEARCH\",\"depends_on\":[\"t2\",\"missing\"]},"
                + "{\"id\":\"t2\",\"title\":\"Sales\",\"description\":\"Do sales\",\"role\":\"SALES\",\"depends_on\":[\"t1\",\"t2\"]}"
                + "]";
        List<SwarmModels.SwarmTask> parsed = SwarmEngine.parseDecomposedTasks(raw);
        assertEquals(2, parsed.size());
        assertTrue(parsed.get(0).dependsOn.isEmpty());
        assertEquals(Collections.singletonList("t1"), parsed.get(1).dependsOn);
    }

    // ---------- SwarmEngine Tests ----------

    @Test
    public void offlineFallbackExecutesFullTemplateWithoutApiKey() {
        SwarmEngine engine = new SwarmEngine(new SwarmEngine.LlmBridge() {
            @Override public boolean isAvailable() { return false; }
            @Override public String complete(String s, String u) { throw new AssertionError("Should not call LLM"); }
        }, null, 3);
        try {
            SwarmModels.SwarmRun run = SwarmModels.createRun(SwarmModels.TEMPLATE_LEAD_PIPELINE, "Grow SaaS leads");
            engine.executeSync(run);
            assertEquals(SwarmModels.RunStatus.COMPLETED, run.status);
            assertFalse(run.usedAi);
            assertEquals(4, run.completedCount());
            assertFalse(run.executiveSummary.isEmpty());
            String md = run.toMarkdownReport();
            assertTrue(md.contains("## Executive Summary"));
            assertTrue(md.contains("Sales & Outreach"));
        } finally {
            engine.shutdown();
        }
    }

    @Test
    public void parallelExecutionAndUpstreamContextPropagationWithAiBridge() {
        AtomicInteger active = new AtomicInteger(0);
        AtomicInteger maxConcurrent = new AtomicInteger(0);
        List<String> opsPrompts = Collections.synchronizedList(new ArrayList<>());

        SwarmEngine engine = new SwarmEngine(new SwarmEngine.LlmBridge() {
            @Override public boolean isAvailable() { return true; }
            @Override public String complete(String sys, String user) throws Exception {
                int now = active.incrementAndGet();
                maxConcurrent.accumulateAndGet(now, Math::max);
                try {
                    Thread.sleep(60);
                    if (sys.contains("Operations & Project Management")) opsPrompts.add(user);
                    return "Deliverable from " + sys.substring(0, Math.min(35, sys.length()));
                } finally {
                    active.decrementAndGet();
                }
            }
        }, null, 3);

        try {
            SwarmModels.SwarmRun run = SwarmModels.createRun(SwarmModels.TEMPLATE_WEEKLY_OPS, "Weekly review");
            engine.executeSync(run);
            assertEquals(SwarmModels.RunStatus.COMPLETED, run.status);
            assertTrue(run.usedAi);
            assertEquals(4, run.completedCount());
            assertTrue("Expected wave 1 agents to run concurrently, max=" + maxConcurrent.get(), maxConcurrent.get() >= 2);
            assertEquals(1, opsPrompts.size());
            assertTrue("Operations agent should receive upstream deliverables", opsPrompts.get(0).contains("Upstream Agent Outputs:"));
        } finally {
            engine.shutdown();
        }
    }

    @Test
    public void failurePropagatesToDependentsAndRetryRecovers() throws Exception {
        AtomicBoolean shouldFail = new AtomicBoolean(true);
        SwarmEngine engine = new SwarmEngine(new SwarmEngine.LlmBridge() {
            @Override public boolean isAvailable() { return true; }
            @Override public String complete(String sys, String user) throws Exception {
                if (shouldFail.get() && sys.contains("Research")) {
                    throw new RuntimeException("Temporary 503");
                }
                return "OK output";
            }
        }, null, 2);

        try {
            SwarmModels.SwarmRun run = SwarmModels.createRun(SwarmModels.TEMPLATE_LEAD_PIPELINE, "Test retry");
            engine.executeSync(run);
            assertEquals(SwarmModels.RunStatus.FAILED, run.status);
            assertEquals(SwarmModels.TaskStatus.FAILED, run.tasks.get(0).status);
            assertEquals(SwarmModels.TaskStatus.FAILED, run.tasks.get(1).status);
            assertTrue(run.tasks.get(1).error.contains("Upstream dependency"));

            shouldFail.set(false);
            CountDownLatch done = new CountDownLatch(1);
            SwarmEngine engine2 = new SwarmEngine(new SwarmEngine.LlmBridge() {
                @Override public boolean isAvailable() { return true; }
                @Override public String complete(String sys, String user) { return "Recovered output"; }
            }, r -> {
                if (r.status == SwarmModels.RunStatus.COMPLETED) done.countDown();
            }, 2);
            try {
                engine2.retryFailed(run);
                assertTrue("Retry should complete", done.await(5, TimeUnit.SECONDS));
                assertEquals(SwarmModels.RunStatus.COMPLETED, run.status);
                assertEquals(4, run.completedCount());
            } finally {
                engine2.shutdown();
            }
        } finally {
            engine.shutdown();
        }
    }

    @Test
    public void cancellationStopsRunCleanly() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        SwarmEngine engine = new SwarmEngine(new SwarmEngine.LlmBridge() {
            @Override public boolean isAvailable() { return true; }
            @Override public String complete(String sys, String user) throws Exception {
                started.countDown();
                Thread.sleep(2000);
                return "Late";
            }
        }, null, 2);

        try {
            SwarmModels.SwarmRun run = SwarmModels.createRun(SwarmModels.TEMPLATE_LEAD_PIPELINE, "Cancel test");
            engine.startAsync(run);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            engine.cancel(run.id);
            long deadline = System.currentTimeMillis() + 2000;
            while (run.status != SwarmModels.RunStatus.CANCELED && System.currentTimeMillis() < deadline) {
                Thread.sleep(25);
            }
            assertEquals(SwarmModels.RunStatus.CANCELED, run.status);
        } finally {
            engine.shutdown();
        }
    }

    // ---------- SwarmStore Tests ----------

    @Test
    public void storePersistsUpdatesDeletesAndExportsMarkdown() throws Exception {
        File dbFile = new File(tmp.getRoot(), "swarm_runs.json");
        SwarmStore store = new SwarmStore(dbFile);

        SwarmModels.SwarmRun r1 = SwarmModels.createRun(SwarmModels.TEMPLATE_WEEKLY_OPS, "Week 1");
        r1.status = SwarmModels.RunStatus.COMPLETED;
        r1.executiveSummary = "All KPIs green.";
        store.save(r1);

        List<SwarmModels.SwarmRun> loaded = store.loadAll();
        assertEquals(1, loaded.size());
        assertEquals(r1.id, loaded.get(0).id);
        assertEquals("All KPIs green.", loaded.get(0).executiveSummary);

        r1.executiveSummary = "Updated KPIs.";
        store.save(r1);
        assertEquals(1, store.loadAll().size());
        assertEquals("Updated KPIs.", store.findById(r1.id).executiveSummary);

        File exportDir = new File(tmp.getRoot(), "exports");
        File md = store.exportMarkdown(exportDir, r1);
        assertTrue(md.exists());
        String content = new String(Files.readAllBytes(md.toPath()), StandardCharsets.UTF_8);
        assertTrue(content.contains("Updated KPIs."));

        store.delete(r1.id);
        assertTrue(store.loadAll().isEmpty());
    }

    // ---------- EchoFilter, AntiLoopGuard, ProjectFocus & LiveOrchestratorState Tests ----------

    @Test
    public void echoFilterBlocksCallVarsChantsAndSelfEchoes() {
        OrchestratorGuard.EchoFilter f = new OrchestratorGuard.EchoFilter();
        long t = 1_000_000L;

        // Bare Whisper STT_HINT / chant hallucinations must be dropped.
        assertNull(f.cleanAndFilter("Call Vars, Call_VarsAI14.", t));
        assertNull(f.cleanAndFilter("CallVarsAI14 CallVarsAI14 CallVarsAI14", t));
        assertNull(f.cleanAndFilter("Hey Call Vars", t));

        // Leading wake/hint prefix before real speech should be stripped cleanly.
        assertEquals("build the lead pipeline", f.cleanAndFilter("Call Vars, Call_VarsAI14. build the lead pipeline", t));

        // Assistant speaks; speaker echo picking up the assistant's own words must be dropped.
        f.recordAssistantSpoken("I started the Business Agent Swarm for your weekly operations brief.", t);
        assertNull(f.cleanAndFilter("started the Business Agent Swarm for your weekly operations", t + 1500));
        assertNull(f.cleanAndFilter("I started the Business Agent Swarm for your weekly operations brief.", t + 2000));

        // Real distinct user speech must pass through.
        assertEquals("Now generate the invoice reminders", f.cleanAndFilter("Now generate the invoice reminders", t + 2500));
    }

    @Test
    public void antiLoopGuardStopsDuplicateToolCallsAndRepeatedReplies() {
        OrchestratorGuard.AntiLoopGuard guard = new OrchestratorGuard.AntiLoopGuard();
        guard.startTurn();

        assertFalse(guard.isDuplicateToolCall("run_business_swarm", "{\"goal\":\"Launch campaign\"}"));
        assertTrue(guard.isDuplicateToolCall("run_business_swarm", "{ \"goal\" : \"Launch campaign\" }"));
        assertFalse(guard.isDuplicateToolCall("swarm_status", "{}"));

        assertFalse(guard.isRepetitiveReply("Created the 5-step outreach cadence and saved it."));
        assertTrue(guard.isRepetitiveReply("Created the 5-step outreach cadence and saved it."));
        assertTrue(guard.isRepetitiveReply("CallVarsAI14 CallVarsAI14"));
        assertFalse(guard.isRepetitiveReply("Exported the Markdown report to your exports folder."));
    }

    @Test
    public void projectFocusPinsGoalAndDeliverablesInPrompt() {
        OrchestratorGuard.ProjectFocus pf = new OrchestratorGuard.ProjectFocus();
        pf.setProject("Q1 Lead Engine", "Automate inbound lead qualification and 5-touch outreach");
        pf.recordDeliverable("Sales agent drafted 5-step email sequence");
        String section = pf.promptSection();
        assertTrue(section.contains("Pinned Active Project:"));
        assertTrue(section.contains("Q1 Lead Engine"));
        assertTrue(section.contains("Automate inbound lead qualification"));
        assertTrue(section.contains("Sales agent drafted 5-step email sequence"));
        assertTrue(section.contains("ACT, DON'T JUST TALK"));
    }

    @Test
    public void liveOrchestratorStateTracksPerBotActivityAndCountersDuringSwarmRun() {
        OrchestratorGuard.LiveOrchestratorState state = OrchestratorGuard.LiveOrchestratorState.get();
        state.resetForTest();
        List<OrchestratorGuard.LiveOrchestratorState.Status> seen = Collections.synchronizedList(new ArrayList<>());
        OrchestratorGuard.LiveOrchestratorState.Listener l = snap -> seen.add(snap.status);
        state.addListener(l);
        SwarmEngine engine = new SwarmEngine(new SwarmEngine.LlmBridge() {
            @Override public boolean isAvailable() { return false; }
            @Override public String complete(String s, String u) { return ""; }
        }, null, 2);
        try {
            SwarmModels.SwarmRun run = SwarmModels.createRun(SwarmModels.TEMPLATE_WEEKLY_OPS, "Live UI test");
            engine.executeSync(run);
            OrchestratorGuard.LiveOrchestratorState.Snapshot snap = state.snapshot();
            assertTrue(seen.contains(OrchestratorGuard.LiveOrchestratorState.Status.RUNNING));
            assertEquals(OrchestratorGuard.LiveOrchestratorState.Status.DONE, snap.status);
            assertEquals(0, snap.activeBots);
            assertEquals(4, snap.totalBotsUsed);
            assertEquals(4, snap.completedSteps);
            assertEquals(4, snap.totalSteps);
            assertTrue(snap.toolCallsExecuted >= 4);
            assertEquals(4, snap.bots.size());
            assertTrue(snap.countersSummary().contains("Bots used: 4"));
            assertFalse(snap.logs.isEmpty());
        } finally {
            engine.shutdown();
            state.removeListener(l);
        }
    }
}
