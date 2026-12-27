package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Chat and speech-to-text with any OpenAI-compatible service (OpenAI, Gemini's OpenAI endpoint), or the 4.3 on-device brain. */
final class AiClient {
    String key = "", chatUrl = "https://api.openai.com/v1/chat/completions", model = "gpt-4o-mini",
           sttModel = "whisper-1";
    /** 4.3: "openai" (any OpenAI-compatible service) or "gemini" (Google's OpenAI-compatible endpoint). */
    String provider = Provider.OPENAI;
    /** 4.3: an OpenAI key kept for OpenAI-only extras (pictures, ChatGPT second opinion) while the brain runs on Gemini. */
    String openaiKey = "";
    /** 4.3: Gemini model used to write down what was said on calls. */
    String geminiSttModel = Provider.GEMINI_STT_DEFAULT;
    /** 4.3: the on-device brain for Offline mode (null until Features sets it). */
    volatile Offline offline;
    /** 4.3.1: the current message was typed in the chat screen (links allowed in the reply) rather than spoken. */
    volatile boolean typedTurn;
    private final List<JSONObject> history = new ArrayList<>();
    private String systemPrompt = "";

    boolean gemini() { return Provider.GEMINI.equals(provider); }

    /** 4.3: true while Offline mode is answering instead of the online AI. */
    boolean offlineNow() { Offline o = offline; return o != null && o.active(); }

    /** An online AI key is set. */
    boolean onlineConfigured() { return key != null && !key.trim().isEmpty(); }

    boolean configured() { return offlineNow() || onlineConfigured(); }

    /** 4.3: natural AI voices only on OpenAI and only online; Gemini and Offline mode speak with the phone voice. */
    boolean naturalVoices() { return !gemini() && !offlineNow() && onlineConfigured(); }

    /** 4.3: whether a call can write down speech itself (online AI, or offline with the Vosk speech model). */
    boolean canTranscribe() { Offline o = offline; return offlineNow() ? o != null && o.canTranscribe() : onlineConfigured(); }

    /** An image part for a chat message. Gemini's endpoint gets no "detail" field. */
    JSONObject imagePart(String dataUrl, String detail) throws Exception {
        JSONObject u = new JSONObject().put("url", dataUrl);
        if (!gemini() && detail != null) u.put("detail", detail);
        return new JSONObject().put("type", "image_url").put("image_url", u);
    }

    synchronized void setSystemPrompt(String prompt) {
        systemPrompt = prompt;
    }

    final OrchestratorGuard.ProjectFocus projectFocus = new OrchestratorGuard.ProjectFocus();
    final OrchestratorGuard.AntiLoopGuard antiLoop = new OrchestratorGuard.AntiLoopGuard();

    synchronized void reset() { history.clear(); antiLoop.reset(); }

    /** 4.0 History: puts a past conversation back (text lines only, newest 40) so she remembers it. who, kind, text. */
    synchronized void restore(List<String[]> lines) {
        history.clear();
        int start = Math.max(0, lines.size() - 40);
        for (int i = start; i < lines.size(); i++) {
            String[] l = lines.get(i);
            if (!"text".equals(l[1]) || l[2] == null || l[2].isEmpty()) continue;
            history.add(msg("You".equals(l[0]) ? "user" : "assistant", ("You".equals(l[0]) || "Agent".equals(l[0]) ? "" : "") + l[2]));
        }
    }

    Tools tools;
    Brain brain;

    /** Extracts the first assistant message safely, avoiding JSONException on empty/filtered choices. */
    static JSONObject firstMessage(String response) throws Exception {
        JSONObject root = new JSONObject(response);
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            JSONObject err = root.optJSONObject("error");
            String msg = err != null ? err.optString("message", "") : "";
            throw new Exception(msg.isEmpty() ? "AI service returned no choices." : "AI error: " + msg);
        }
        JSONObject message = choices.getJSONObject(0).optJSONObject("message");
        if (message == null) throw new Exception("AI service returned an empty message.");
        return message;
    }

    /** Trims unbounded session history while preserving alignment to a user turn boundary. */
    private void trimHistory() {
        if (history.size() <= 120) return;
        int keepFrom = Math.max(0, history.size() - 80);
        while (keepFrom < history.size() && !"user".equals(history.get(keepFrom).optString("role"))) keepFrom++;
        if (keepFrom > 0 && keepFrom < history.size()) history.subList(0, keepFrom).clear();
    }

    /** A one-off completion with no history or tools. */
    String complete(String system, String user) throws Exception {
        if (offlineNow()) {
            Offline o = offline;
            if (o != null) return o.ask(system, java.util.Collections.emptyList(), user, 0, null);
        }
        JSONArray messages = new JSONArray().put(msg("system", system)).put(msg("user", user));
        JSONObject body = new JSONObject().put("model", model).put("messages", messages);
        String response = post(chatUrl, "application/json", body.toString().getBytes(StandardCharsets.UTF_8));
        JSONObject m = firstMessage(response);
        return m.isNull("content") ? "" : m.optString("content", "");
    }

    /** Looks at one picture and answers a question about it. */
    String see(String dataUrl, String question) throws Exception {
        JSONArray content = new JSONArray()
                .put(new JSONObject().put("type", "text").put("text", question))
                .put(imagePart(dataUrl, "high"));
        JSONArray messages = new JSONArray()
                .put(msg("system", "Describe what the camera sees plainly and concretely: the place, objects, people (without guessing identity), text you can read, lighting, anything notable. Answer the question if one is asked."))
                .put(new JSONObject().put("role", "user").put("content", content));
        JSONObject body = new JSONObject().put("model", model).put("messages", messages);
        JSONObject m = firstMessage(post(chatUrl, "application/json", body.toString().getBytes(StandardCharsets.UTF_8)));
        return m.isNull("content") ? "" : m.optString("content", "");
    }

    /** Looks at one picture with its own instructions (screen sharing, hazard alerts, game coach). */
    String vision(String system, String dataUrl, String question, String detail) throws Exception {
        JSONArray content = new JSONArray()
                .put(new JSONObject().put("type", "text").put("text", question))
                .put(imagePart(dataUrl, detail));
        JSONArray messages = new JSONArray().put(msg("system", system))
                .put(new JSONObject().put("role", "user").put("content", content));
        JSONObject body = new JSONObject().put("model", model).put("messages", messages);
        JSONObject m = firstMessage(post(chatUrl, "application/json", body.toString().getBytes(StandardCharsets.UTF_8)));
        return m.isNull("content") ? "" : m.optString("content", "");
    }

    /** 4.3 Fix-It: several pictures (label, item, scanned code) with one set of instructions; no history, no tools. */
    String visionMulti(String system, List<String> dataUrls, String question, String detail) throws Exception {
        JSONArray content = new JSONArray().put(new JSONObject().put("type", "text").put("text", question));
        for (String d : dataUrls) content.put(imagePart(d, detail));
        JSONArray messages = new JSONArray().put(msg("system", system))
                .put(new JSONObject().put("role", "user").put("content", content));
        JSONObject body = new JSONObject().put("model", model).put("messages", messages);
        JSONObject m = firstMessage(post(chatUrl, "application/json", body.toString().getBytes(StandardCharsets.UTF_8)));
        return m.isNull("content") ? "" : m.optString("content", "");
    }

    /** Asks ChatGPT (OpenAI) directly, with a stronger model, for a second opinion. */
    String askChatGpt(String question) throws Exception {
        JSONArray messages = new JSONArray().put(msg("user", question));
        JSONObject body = new JSONObject().put("model", "gpt-4o").put("messages", messages);
        String url = !gemini() && chatUrl.contains("openai.com") ? chatUrl : "https://api.openai.com/v1/chat/completions";
        String k = gemini() ? openaiKey : key;
        if (k == null || k.trim().isEmpty()) throw new Exception("No OpenAI key is saved, so I can't reach ChatGPT.");
        JSONObject m = firstMessage(post(url, "application/json", body.toString().getBytes(StandardCharsets.UTF_8), k));
        return m.isNull("content") ? "" : m.optString("content", "");
    }

    private final List<JSONObject> pendingImages = new ArrayList<>();
    private final StringBuilder pendingText = new StringBuilder();

    /** Attaches a picture (data: URL) to the next message. */
    synchronized void attachImage(String dataUrl) {
        try {
            pendingImages.add(imagePart(dataUrl, "low"));
        } catch (Exception ignored) {
        }
    }

    /** Attaches text (a transcript, a file) to the next message. */
    synchronized void attachText(String text) { pendingText.append(text).append("\n\n"); }

    synchronized boolean hasAttachments() { return !pendingImages.isEmpty() || pendingText.length() > 0; }

    interface ToolNotice { void using(String toolName); }
    ToolNotice notice;

    synchronized String ask(String userText) throws Exception { return ask(userText, null); }

    /**
     * One conversation turn. With onText set (3.9 Response speed), the reply is streamed and each piece of text is handed
     * over as it arrives, so she can start speaking at the first sentence. Falls back to a normal request when the service
     * doesn't stream.
     */
    synchronized String ask(String userText, java.util.function.Consumer<String> onText) throws Exception {
        if (offlineNow()) return askOffline(userText, onText);
        int mark = history.size();
        int images = pendingImages.size();
        String fullText = pendingText.length() > 0 ? pendingText + userText : userText;
        if (tools != null) {
            tools.lastUserText = userText == null ? "" : userText;
            tools.drainVisionQueue();
            try {
                String taught = MemoryIndex.taughtFact(userText);
                if (taught != null) MemoryIndex.addNote(tools.notesFile(), taught);
            } catch (Exception ignored) { }
        }
        if (images > 0) {
            JSONArray parts = new JSONArray().put(new JSONObject().put("type", "text").put("text", fullText));
            for (JSONObject img : pendingImages) parts.put(img);
            history.add(new JSONObject().put("role", "user").put("content", parts));
        } else history.add(msg("user", fullText));
        pendingImages.clear();
        pendingText.setLength(0);
        antiLoop.startTurn();
        int duplicateToolHits = 0;
        String lastToolResult = "";
        final long turnDeadlineMs = System.currentTimeMillis() + 90_000L;
        try {
            for (int round = 0; round < 10; round++) {
                if (round > 0 && System.currentTimeMillis() > turnDeadlineMs) {
                    return lastToolResult.isEmpty() ? "Stopped to avoid a timeout loop. Please ask me the next step." : lastToolResult;
                }
                JSONArray messages = new JSONArray();
                String now = new java.text.SimpleDateFormat("EEEE, MMMM d, yyyy, h:mm a z", java.util.Locale.US)
                        .format(new java.util.Date());
                messages.put(msg("system", systemPrompt + " Right now it is " + now + "."
                        + projectFocus.promptSection()
                        + (tools != null ? tools.agencyNote() : "")
                        + (brain != null ? brain.promptSection() : "")
                        + memoryNote()
                        + ResponseSpeed.promptNote()
                        + (typedTurn ? " This message was TYPED in the chat screen: you may include helpful links as [words](https://link); "
                                + "the voice skips them." : " This message was SPOKEN: don't put URLs in your reply; use share_link "
                                + "for a link and say you put it in chat.")));
                int from = round == 0 ? Math.max(0, history.size() - 12) : mark;
                while (round == 0 && from > 0 && from < history.size() && !"user".equals(history.get(from).optString("role"))) from--;
                for (int i = from; i < history.size(); i++) messages.put(history.get(i));
                String useModel = ResponseSpeed.chatModel(this);
                JSONObject body = new JSONObject().put("model", useModel).put("messages", messages);
                if (tools != null) {
                    JSONArray all = tools.schema();
                    String ctxText = "";
                    for (int k = Math.max(0, history.size() - 6); k < history.size(); k++) {
                        JSONObject hm = history.get(k);
                        if (hm != null && "user".equals(hm.optString("role")) && hm.opt("content") instanceof String) ctxText += " " + hm.optString("content");
                    }
                    if (brain != null) brain.fullKnowledge = ToolRouter.asksCapabilities(fullText);
                    JSONArray picked = ToolRouter.selectToolsForMessage(fullText, ctxText, all, !typedTurn);
                    body.put("tools", gemini() ? Provider.geminiSafe(picked) : picked);
                }
                JSONObject message;
                try {
                    message = turn(body, onText);
                } catch (Exception e) {
                    String m = String.valueOf(e.getMessage());
                    if (useModel.equals(model) || !(m.startsWith("HTTP 400") || m.startsWith("HTTP 404"))) throw e;
                    ResponseSpeed.fastModelBroken = true;   // that model name doesn't work here: use the main model
                    body.put("model", model);
                    message = turn(body, onText);
                }
                JSONArray calls = message.optJSONArray("tool_calls");
                if (calls != null && calls.length() > 0 && tools != null) {
                    JSONObject keep = new JSONObject().put("role", "assistant").put("tool_calls", calls);
                    keep.put("content", message.isNull("content") ? JSONObject.NULL : message.optString("content"));
                    history.add(keep);
                    OrchestratorGuard.LiveOrchestratorState orch = OrchestratorGuard.LiveOrchestratorState.get();
                    for (int i = 0; i < calls.length(); i++) {
                        JSONObject call = calls.getJSONObject(i);
                        if (call.optString("id", "").isEmpty()) call.put("id", "call_" + round + "_" + i);   // 4.3: Gemini may leave ids empty
                        JSONObject f = call.getJSONObject("function");
                        String toolName = f.optString("name");
                        String toolArgs = f.optString("arguments", "{}");
                        if (antiLoop.isDuplicateToolCall(toolName, toolArgs)) {
                            duplicateToolHits++;
                            String brake = "Loop guard: '" + toolName + "' already ran with those same arguments. "
                                    + "Do NOT repeat it. Summarize the concrete result already produced and give the user a clear answer.";
                            history.add(new JSONObject().put("role", "tool").put("tool_call_id", call.getString("id")).put("content", brake));
                            orch.stepCompleted("Loop guard", "Stopped duplicate " + toolName + " call", round + 1, round + 1);
                            continue;
                        }
                        if (notice != null) notice.using(toolName);
                        orch.botStarted(projectFocus.hasActiveProject() ? projectFocus.projectName() : "AI Tool Execution",
                                "\uD83D\uDD27 " + toolName, "Executing " + toolName, round, round + 1);
                        String result = tools.run(toolName, toolArgs);
                        lastToolResult = result == null ? "" : result;
                        orch.botCompleted("\uD83D\uDD27 " + toolName, "Finished " + toolName, lastToolResult, round + 1, round + 1);
                        if (!lastToolResult.isEmpty()) projectFocus.recordDeliverable(toolName + ": " + lastToolResult);
                        history.add(new JSONObject().put("role", "tool").put("tool_call_id", call.getString("id")).put("content", lastToolResult));
                    }
                    attachQueuedVision();
                    if (duplicateToolHits >= 2) {
                        String fallback = lastToolResult.isEmpty()
                                ? "I stopped a repeating tool loop. Check the Live Orchestrator panel for the completed steps, or tell me the next specific task."
                                : "Completed result:\n" + (lastToolResult.length() > 600 ? lastToolResult.substring(0, 600) + "\u2026" : lastToolResult);
                        orch.finish("Completed (loop guard stopped repeat)", true);
                        history.add(msg("assistant", fallback));
                        trimHistory();
                        return fallback;
                    }
                    continue;
                }
                String reply = message.isNull("content") ? "" : message.optString("content", "").trim();
                if (reply.isEmpty()) reply = lastToolResult.isEmpty() ? "Done." : lastToolResult;
                if (antiLoop.isRepetitiveReply(reply)) {
                    reply = !lastToolResult.isEmpty()
                            ? "Here is the concrete output from the last step: "
                                + (lastToolResult.length() > 500 ? lastToolResult.substring(0, 500) + "\u2026" : lastToolResult)
                            : "I caught myself repeating the same response, so I stopped the loop. Tap Orchestrator to run a workflow or tell me the next concrete step for your project.";
                }
                if (!lastToolResult.isEmpty()) {
                    OrchestratorGuard.LiveOrchestratorState.get().finish("Tool execution finished", true);
                }
                history.add(msg("assistant", reply));
                // Keep later requests small: the pictures were seen once, a note stays.
                if (images > 0) history.set(mark, msg("user", fullText + " [shared " + images + " picture(s)]"));
                trimHistory();
                return ScreenIntents.stripPassive(reply);
            }
            String reply = "That took more steps than I expected. Want me to try again?";
            history.add(msg("assistant", reply));
            trimHistory();
            return reply;
        } catch (Exception e) {
            while (history.size() > mark) history.remove(history.size() - 1);
            throw e;
        }
    }

    /** v4.9.30: persistent memory block (image index, learned corrections, skills, earlier turns), set by MainActivity. */
    interface MemorySource { String memoryNote(); }
    MemorySource memorySource;
    String memoryNote() { try { return memorySource == null ? "" : memorySource.memoryNote(); } catch (Throwable t) { return ""; } }

    /** v4.9.30: after tools read or show workspace pictures, attach vision copies so the model really sees them. */
    private void attachQueuedVision() {
        if (tools == null) return;
        try {
            java.util.List<File> pics = tools.drainVisionQueue();
            if (pics.isEmpty()) return;
            JSONArray parts = new JSONArray().put(new JSONObject().put("type", "text")
                    .put("text", "[The workspace picture(s) just read or shown are attached here so you can see them: "
                            + names(pics) + ". Describe or use what you actually see.]"));
            int n = 0;
            for (File f : pics) {
                String d = dataUrlOf(f);
                if (d != null) { parts.put(imagePart(d, "high")); n++; }
            }
            if (n > 0) history.add(new JSONObject().put("role", "user").put("content", parts));
        } catch (Exception ignored) { }
    }

    private static String names(java.util.List<File> pics) {
        StringBuilder sb = new StringBuilder();
        for (File f : pics) { if (sb.length() > 0) sb.append(", "); sb.append(f.getName()); }
        return sb.toString();
    }

    private volatile boolean noStreaming;

    /** Resets streaming fallback flag (e.g. after switching AI provider or endpoint). */
    void resetStreaming() { noStreaming = false; }

    /** One request of a turn: streamed when onText is set and the service streams, else a normal request. */
    private JSONObject turn(JSONObject body, java.util.function.Consumer<String> onText) throws Exception {
        if (onText != null && !noStreaming) {
            boolean[] spoke = {false};
            try {
                return postStream(body, t -> { spoke[0] = true; onText.accept(t); });
            } catch (Exception e) {
                if (spoke[0]) throw e;
                String m = String.valueOf(e.getMessage());
                if (m.startsWith("HTTP 400") || m.startsWith("HTTP 404")) {
                    if (m.toLowerCase(java.util.Locale.ROOT).contains("model")) throw e;
                }
                if (m.startsWith("not a stream") || m.startsWith("HTTP 400") || m.startsWith("HTTP 404") || m.startsWith("HTTP 422")) {
                    noStreaming = true;   // this service doesn't stream; use normal requests until provider changes
                }
            }
        }
        String response = post(chatUrl, "application/json", body.toString().getBytes(StandardCharsets.UTF_8));
        JSONObject message = firstMessage(response);
        if (onText != null) {
            JSONArray calls = message.optJSONArray("tool_calls");
            if ((calls == null || calls.length() == 0) && !message.isNull("content")) onText.accept(message.optString("content", ""));
        }
        return message;
    }

    /** Server-sent events (stream: true): passes text deltas on and rebuilds the full message, tool calls included. */
    private JSONObject postStream(JSONObject body, java.util.function.Consumer<String> onText) throws Exception {
        if (offlineNow()) throw new java.io.IOException(Offline.BLOCKED);
        JSONObject req = new JSONObject(body.toString()).put("stream", true);
        HttpURLConnection c = Net.open(chatUrl);
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(120000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "text/event-stream");
            c.setRequestProperty("Authorization", "Bearer " + (key == null ? "" : key.trim()));
            try (OutputStream o = c.getOutputStream()) { o.write(req.toString().getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            if (code >= 400) {
                String text = "";
                try (InputStream es = c.getErrorStream()) {
                    if (es != null) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = es.read(buf)) > 0) out.write(buf, 0, n);
                        text = out.toString("UTF-8");
                    }
                }
                throw new Exception("HTTP " + code + ": " + (text.length() > 200 ? text.substring(0, 200) : text));
            }
            String ctype = String.valueOf(c.getContentType());
            StringBuilder content = new StringBuilder();
            java.util.TreeMap<Integer, JSONObject> calls = new java.util.TreeMap<>();
            boolean sawEvent = false;
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.equals("[DONE]")) break;
                    if (data.isEmpty()) continue;
                    sawEvent = true;
                    JSONArray choices = new JSONObject(data).optJSONArray("choices");
                    if (choices == null || choices.length() == 0) continue;
                    JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                    if (delta == null) continue;
                    if (!delta.isNull("content")) {
                        String t = delta.optString("content", "");
                        if (!t.isEmpty()) { content.append(t); onText.accept(t); }
                    }
                    JSONArray tc = delta.optJSONArray("tool_calls");
                    if (tc != null) for (int i = 0; i < tc.length(); i++) {
                        JSONObject d = tc.getJSONObject(i);
                        int idx = d.optInt("index", i);
                        JSONObject call = calls.get(idx);
                        if (call == null) {
                            call = new JSONObject().put("id", "").put("type", "function")
                                    .put("function", new JSONObject().put("name", "").put("arguments", ""));
                            calls.put(idx, call);
                        }
                        if (d.has("id") && !d.isNull("id")) call.put("id", d.getString("id"));
                        JSONObject f = d.optJSONObject("function");
                        if (f != null) {
                            JSONObject cf = call.getJSONObject("function");
                            if (f.has("name") && !f.isNull("name")) cf.put("name", cf.getString("name") + f.getString("name"));
                            if (f.has("arguments") && !f.isNull("arguments")) cf.put("arguments", cf.getString("arguments") + f.getString("arguments"));
                        }
                    }
                }
            }
            if (!sawEvent) throw new Exception("not a stream (" + ctype + ")");
            JSONObject message = new JSONObject().put("role", "assistant");
            message.put("content", content.length() == 0 ? JSONObject.NULL : content.toString());
            if (!calls.isEmpty()) {
                JSONArray arr = new JSONArray();
                for (java.util.Map.Entry<Integer, JSONObject> en : calls.entrySet()) {
                    JSONObject call = en.getValue();
                    if (call.optString("id", "").isEmpty()) call.put("id", "call_s" + en.getKey());   // 4.3: Gemini
                    arr.put(call);
                }
                message.put("tool_calls", arr);
            }
            return message;
        } finally {
            c.disconnect();
        }
    }

    /** After an interruption, keep only what was actually heard of the last reply. */
    synchronized void markLastReplyCut(String heardPart) {
        if (history.isEmpty()) return;
        JSONObject last = history.get(history.size() - 1);
        if (!"assistant".equals(last.optString("role"))) return;
        history.set(history.size() - 1, msg("assistant", (heardPart.isEmpty() ? "" : heardPart + " ") + "[cut off]"));
    }

    /** 4.3 Offline mode: the on-device model answers; web tasks wait in a queue until the phone is back online. */
    private String askOffline(String userText, java.util.function.Consumer<String> onText) throws Exception {
        Offline o = offline;
        int images = pendingImages.size();
        String fullText = pendingText.length() > 0 ? pendingText + userText : userText;
        pendingImages.clear();
        pendingText.setLength(0);
        List<String[]> past = new ArrayList<>();
        int from = Math.max(0, history.size() - 8);
        for (int i = from; i < history.size(); i++) {
            JSONObject h = history.get(i);
            String role = h.optString("role");
            Object c = h.opt("content");
            if (("user".equals(role) || "assistant".equals(role)) && c instanceof String && !((String) c).isEmpty())
                past.add(new String[]{role, (String) c});
        }
        String reply = o.ask(systemPrompt + projectFocus.promptSection(), past, fullText, images, onText);
        history.add(msg("user", fullText + (images > 0 ? " [shared " + images + " picture(s)]" : "")));
        history.add(msg("assistant", reply));
        return ScreenIntents.stripPassive(reply);
    }

    /** 4.4.1: the Vosk offline speech model as a backup ear, even when Offline mode isn't on. Null if not installed. */
    String transcribeOffline(byte[] wav) throws Exception {
        Offline o = offline;
        return o == null || !o.canTranscribe() ? null : o.transcribe(wav);
    }

    /** 4.4.1: the on-device model is downloaded (it can answer when no online key works). */
    boolean offlineModelReady() { Offline o = offline; return o != null && o.modelReady(); }

    /** 4.4.1: one answer from the on-device model, used when the online AI refuses the key or there's no internet. */
    String askOfflineAnyway(String userText) throws Exception {
        if (!offlineModelReady()) throw new Exception("No offline model");
        return askOffline(userText, null);
    }

    /** Kept empty for OpenAI Whisper prompt so silence/noise never hallucinates "Call_VarsAI14" over and over. */
    static final String STT_HINT = "";
    static final String STT_INSTRUCTION = "Transcribe only clear human speech in this audio verbatim, in English. "
            + "Write exactly the words spoken, with no quotes, labels, timestamps, translation, or commentary. "
            + "If there is only silence, background noise, or speaker echo, return an empty response.";
    /** 4.4.2: which model wrote down the last call turn ("gpt-4o-mini-transcribe", "whisper-1", "gemini-2.5-flash"). */
    volatile String lastSttModel = "";

    /** For Copy diagnostics: what an OpenAI-compatible setup uses to write down speech. */
    static String sttLabel(String chatUrl) {
        return chatUrl != null && chatUrl.contains("api.openai.com")
                ? "OpenAI gpt-4o-mini-transcribe (whisper-1 as backup), language en, name hint"
                : "OpenAI-compatible service, whisper-1, language en, name hint";
    }

    /**
     * Writes down one spoken turn (16 kHz mono 16-bit WAV) in English. Calls, Mic test and the tracker use this; shared
     * audio files use {@link #transcribeFile}, which doesn't force English.
     */
    String transcribe(byte[] wav) throws Exception {
        if (offlineNow()) { lastSttModel = "Vosk"; return offline.transcribe(wav); }
        if (gemini()) return transcribeGeminiSpeech(wav);
        return transcribeOpenAiSpeech(wav);
    }

    /**
     * 4.4.2 OpenAI: gpt-4o-mini-transcribe on api.openai.com (better than whisper-1 on quiet, noisy phone audio and far
     * less prone to inventing words), with language=en and the name hint. If it errors (other than a key / network
     * problem) or writes nothing, whisper-1 gets the same audio. Other OpenAI-compatible services keep their model.
     */
    String transcribeOpenAiSpeech(byte[] wav) throws Exception {
        boolean official = chatUrl != null && chatUrl.contains("api.openai.com");
        String first = official && "whisper-1".equals(sttModel) ? "gpt-4o-mini-transcribe" : sttModel;
        if (!"whisper-1".equals(first)) {
            try {
                String t = openAiTranscription(wav, "turn.wav", "audio/wav", first, true);
                lastSttModel = first;
                if (!t.isEmpty()) return t;
                MicDoctor.log("Speech-to-text: " + first + " wrote nothing; asking whisper-1 too");
            } catch (Exception e) {
                if (LiveConversation.keyOrNetworkProblem(e)) throw e;
                MicDoctor.sttError(first, e);
            }
        }
        String t = openAiTranscription(wav, "turn.wav", "audio/wav", "whisper-1", true);
        lastSttModel = "whisper-1";
        return t;
    }

    private String openAiTranscription(byte[] data, String filename, String mime, String modelName, boolean english) throws Exception {
        String url = chatUrl.contains("/chat/completions")
                ? chatUrl.replace("/chat/completions", "/audio/transcriptions")
                : chatUrl;
        String boundary = "----callvars" + System.nanoTime();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        StringBuilder head = new StringBuilder();
        java.util.function.BiConsumer<String, String> field = (k, v) -> head.append("--").append(boundary)
                .append("\r\nContent-Disposition: form-data; name=\"").append(k).append("\"\r\n\r\n").append(v).append("\r\n");
        field.accept("model", modelName);
        field.accept("response_format", "json");
        field.accept("temperature", "0");
        if (english) { field.accept("language", "en"); if (!STT_HINT.isEmpty()) field.accept("prompt", STT_HINT); }
        head.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"file\"; filename=\"").append(filename)
                .append("\"\r\nContent-Type: ").append(mime).append("\r\n\r\n");
        b.write(head.toString().getBytes(StandardCharsets.UTF_8));
        b.write(data);
        b.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        String response = post(url, "multipart/form-data; boundary=" + boundary, b.toByteArray());
        return new JSONObject(response).optString("text", "").trim();
    }

    /**
     * 4.4.2 Gemini: the audio goes inline as audio/wav to Gemini's own generateContent API with a verbatim-English
     * instruction (and thinking off on Flash, so it's quick). If that call fails for a reason other than the key or the
     * network, the OpenAI-compatible endpoint gets the same audio.
     */
    String transcribeGeminiSpeech(byte[] wav) throws Exception {
        String m = geminiSttModel == null || geminiSttModel.trim().isEmpty() ? model : geminiSttModel.trim();
        try {
            String t = geminiNative(wav, "audio/wav", m);
            lastSttModel = m;
            return t;
        } catch (Exception e) {
            if (LiveConversation.keyOrNetworkProblem(e)) throw e;
            MicDoctor.sttError("Gemini " + m, e);
        }
        lastSttModel = m + " (OpenAI-compatible)";
        return transcribeGemini(wav, "wav", true);
    }

    private String geminiNative(byte[] audio, String mime, String modelName) throws Exception {
        String name = modelName.startsWith("models/") ? modelName.substring(7) : modelName;
        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + java.net.URLEncoder.encode(name, "UTF-8") + ":generateContent";
        JSONArray parts = new JSONArray()
                .put(new JSONObject().put("text", STT_INSTRUCTION))
                .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", mime)
                        .put("data", android.util.Base64.encodeToString(audio, android.util.Base64.NO_WRAP))));
        JSONObject gen = new JSONObject().put("temperature", 0);
        String low = name.toLowerCase(java.util.Locale.ROOT);
        if (low.contains("flash") && (low.contains("2.5") || low.contains("2.0"))) gen.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
        JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", gen);
        HttpURLConnection c = Net.open(url);
        String text;
        int code;
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(60000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("x-goog-api-key", key == null ? "" : key.trim());
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            code = c.getResponseCode();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (in != null) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
            text = out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
        if (code >= 400) throw new Exception("HTTP " + code + ": " + (text.length() > 200 ? text.substring(0, 200) : text));
        JSONArray cands = new JSONObject(text).optJSONArray("candidates");
        if (cands == null || cands.length() == 0) return "";
        JSONObject content = cands.getJSONObject(0).optJSONObject("content");
        JSONArray ps = content == null ? null : content.optJSONArray("parts");
        StringBuilder sb = new StringBuilder();
        if (ps != null) for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.getJSONObject(i);
            if (p.optBoolean("thought", false)) continue;
            sb.append(p.optString("text", ""));
        }
        return cleanTranscript(sb.toString());
    }

    /** Strips what chat models wrap around a transcript ("Transcript:", quotes, "(no speech)"). */
    static String cleanTranscript(String raw) {
        String t = raw == null ? "" : raw.trim();
        t = t.replaceFirst("(?is)^(here(?: is|'s) (?:the |a )?(?:verbatim )?transcri(?:pt|ption)(?: of the audio)?\\s*[:.]|transcri(?:pt|ption)\\s*:)\\s*", "");
        t = t.trim();
        if (t.length() >= 2 && (t.startsWith("\"") && t.endsWith("\"") || t.startsWith("\u201C") && t.endsWith("\u201D")))
            t = t.substring(1, t.length() - 1).trim();
        String low = t.toLowerCase(java.util.Locale.ROOT);
        if (low.matches("^[\\[(]?(no speech|silence|empty|inaudible|no audio|blank)[^a-z]*[\\])]?\\.?$") || low.equals("[no speech]")) return "";
        return t;
    }

    /**
     * 4.3 Gemini: there is no /audio/transcriptions on Gemini's OpenAI endpoint, so the turn's audio goes to chat as
     * input_audio with a strict "write down exactly what was said" instruction. 4.4.2: the backup for Gemini's own API.
     */
    String transcribeGemini(byte[] audio, String format) throws Exception { return transcribeGemini(audio, format, false); }

    String transcribeGemini(byte[] audio, String format, boolean english) throws Exception {
        JSONArray content = new JSONArray()
                .put(new JSONObject().put("type", "text").put("text", english ? STT_INSTRUCTION :
                        "Transcribe this audio exactly as spoken, in the language spoken. Return only the words, with no "
                        + "quotes, labels, timestamps or commentary. If there is no speech, return an empty response."))
                .put(new JSONObject().put("type", "input_audio").put("input_audio", new JSONObject()
                        .put("data", android.util.Base64.encodeToString(audio, android.util.Base64.NO_WRAP)).put("format", format)));
        JSONArray messages = new JSONArray().put(new JSONObject().put("role", "user").put("content", content));
        JSONObject body = new JSONObject().put("model", geminiSttModel == null || geminiSttModel.trim().isEmpty() ? model : geminiSttModel.trim())
                .put("messages", messages).put("temperature", 0);
        JSONObject m = new JSONObject(post(chatUrl, "application/json", body.toString().getBytes(StandardCharsets.UTF_8)))
                .getJSONArray("choices").getJSONObject(0).getJSONObject("message");
        Object c = m.opt("content");
        String t;
        if (c instanceof JSONArray) {   // some compatible servers answer with content parts
            StringBuilder sb = new StringBuilder();
            JSONArray arr = (JSONArray) c;
            for (int i = 0; i < arr.length(); i++) { JSONObject p = arr.optJSONObject(i); if (p != null) sb.append(p.optString("text", "")); }
            t = sb.toString();
        } else t = m.isNull("content") ? "" : m.optString("content", "");
        return cleanTranscript(t);
    }

    String transcribeFile(byte[] data, String filename, String mime) throws Exception {
        if (offlineNow()) throw new Exception("Offline mode is on; shared audio is transcribed when you're back online.");
        if (gemini()) {
            String m = mime == null ? "" : mime.toLowerCase(java.util.Locale.ROOT);
            if (m.startsWith("video/")) throw new Exception("Video audio isn't transcribed on Gemini.");
            String fmt = m.contains("wav") ? "wav" : m.contains("mpeg") || m.contains("mp3") ? "mp3"
                    : m.contains("/") ? m.substring(m.indexOf('/') + 1) : "mp3";
            return transcribeGemini(data, fmt);
        }
        return openAiTranscription(data, filename, mime, sttModel, false);
    }

    static String[] imageModels(String url) {
        String u = url == null ? "" : url.toLowerCase(java.util.Locale.ROOT);
        if (u.contains("x.ai")) return new String[]{"grok-2-image"};
        return VideoFix.imageModels(url);
    }

    static String dalleSize(String model, String size) {
        if (!"dall-e-2".equals(model)) return size == null || size.isEmpty() ? "1024x1024" : size;
        return "1024x1024";
    }

    private static final class ImageRoute {
        final String id, name, url, key;
        ImageRoute(String id, String name, String url, String key) {
            this.id = id; this.name = name; this.url = url; this.key = key;
        }
    }

    /** Builds the ordered list of real, connected image providers, each using ONLY its own key. */
    private java.util.List<ImageRoute> imageRoutes() {
        java.util.List<ImageRoute> routes = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        android.content.Context ctx = Secrets.app;

        String activeId = gemini() ? "gemini" : KeyGuard.providerIdForUrl(chatUrl);
        if ("openai".equals(activeId) || "xai".equals(activeId) || "together".equals(activeId)) {
            String ak = key == null ? "" : key.trim();
            if (!ak.isEmpty() && KeyGuard.mismatch(activeId, ak) == null) {
                String u = chatUrl != null && chatUrl.contains("/chat/completions")
                        ? chatUrl.replace("/chat/completions", "/images/generations")
                        : "openai".equals(activeId) ? "https://api.openai.com/v1/images/generations"
                        : "xai".equals(activeId) ? "https://api.x.ai/v1/images/generations"
                        : "https://api.together.xyz/v1/images/generations";
                routes.add(new ImageRoute(activeId, KeyGuard.displayName(activeId), u, ak));
                seen.add(activeId);
            }
        }
        String oai = (openaiKey != null && !openaiKey.trim().isEmpty()) ? openaiKey.trim()
                : (ctx != null ? KeyGuard.readProviderKey(ctx, "openai") : "");
        if (!seen.contains("openai") && !oai.isEmpty() && KeyGuard.mismatch("openai", oai) == null) {
            routes.add(new ImageRoute("openai", "OpenAI", "https://api.openai.com/v1/images/generations", oai));
            seen.add("openai");
        }
        if (ctx != null) {
            String xai = KeyGuard.readProviderKey(ctx, "xai");
            if (!seen.contains("xai") && !xai.isEmpty() && KeyGuard.mismatch("xai", xai) == null) {
                routes.add(new ImageRoute("xai", "xAI (Grok)", "https://api.x.ai/v1/images/generations", xai));
                seen.add("xai");
            }
            String tog = KeyGuard.readProviderKey(ctx, "together");
            if (!seen.contains("together") && !tog.isEmpty() && KeyGuard.mismatch("together", tog) == null) {
                routes.add(new ImageRoute("together", "Together AI", "https://api.together.xyz/v1/images/generations", tog));
                seen.add("together");
            }
            String rep = KeyGuard.readProviderKey(ctx, "replicate");
            if (!seen.contains("replicate") && !rep.isEmpty() && KeyGuard.mismatch("replicate", rep) == null) {
                routes.add(new ImageRoute("replicate", "Replicate", "https://api.replicate.com/v1/models/black-forest-labs/flux-schnell/predictions", rep));
                seen.add("replicate");
            }
        }
        return routes;
    }

    /** Draws an image using the first working connected provider (OpenAI -> xAI Grok -> Together -> Replicate). */
    byte[] image(String prompt, String size) throws Exception {
        java.util.List<ImageRoute> routes = imageRoutes();
        if (routes.isEmpty()) {
            throw new Exception("No image provider key is connected (OpenAI, xAI Grok, Together AI, or Replicate). Add a working key in My Keys & Health.");
        }
        StringBuilder failures = new StringBuilder();
        for (ImageRoute route : routes) {
            try {
                if ("replicate".equals(route.id)) return imageFromReplicate(route.url, route.key, prompt, size);
                return imageFromOpenAiCompat(route.id, route.url, route.key, prompt, size);
            } catch (Exception e) {
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                if (msg.length() > 140) msg = msg.substring(0, 140) + "...";
                if (failures.length() > 0) failures.append("; ");
                failures.append(route.name).append(" (").append(msg).append(")");
            }
        }
        throw new Exception("Image generation failed across connected providers — " + failures);
    }

    private byte[] imageFromOpenAiCompat(String id, String url, String k, String prompt, String size) throws Exception {
        Exception last = null;
        JSONObject r = null;
        String sentPrompt = prompt;   // v4.9.30: the full prompt, no local character cap
        boolean condensedOnce = false;
        String[] modelsToTry = "together".equals(id)
                ? new String[]{"black-forest-labs/FLUX.1-schnell-Free", "black-forest-labs/FLUX.1-schnell"}
                : imageModels(url);
        for (int mi = 0; mi < modelsToTry.length; mi++) {
            String model = modelsToTry[mi];
            try {
                JSONObject body = new JSONObject().put("model", model).put("prompt", sentPrompt).put("n", 1);
                if (!model.startsWith("grok") && !"together".equals(id)) body.put("size", dalleSize(model, size));
                if (model.startsWith("dall-e")) body.put("response_format", "b64_json");
                r = new JSONObject(post(url, "application/json", body.toString().getBytes(StandardCharsets.UTF_8), k));
                last = null;
                break;
            } catch (Exception e) {
                last = e;
                String m = String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
                boolean modelProblem = m.contains("does not exist") || m.contains("model_not_found") || m.contains("invalid_request_error")
                        || m.contains("not found") || m.contains("http 400") || m.contains("http 404");
                if (!modelProblem) throw e;
                int hc = VideoFix.httpCode(e.getMessage());
                if (VideoFix.isClientError(hc) && !VideoFix.modelUnavailable(e.getMessage())) {
                    if (!condensedOnce && isPromptLengthError(e.getMessage())) {
                        condensedOnce = true;
                        sentPrompt = condensePrompt(prompt);
                        mi--;
                        continue;
                    }
                    throw new Exception(VideoFix.explain(KeyGuard.displayName(id), hc, e.getMessage()));
                }
            }
        }
        if (r == null) throw last != null ? last : new Exception("Image generation failed");
        JSONObject d = r.getJSONArray("data").getJSONObject(0);
        if (d.has("b64_json")) return android.util.Base64.decode(d.getString("b64_json"), android.util.Base64.DEFAULT);
        return downloadBytes(d.getString("url"));
    }

    private byte[] imageFromReplicate(String url, String token, String prompt, String size) throws Exception {
        String aspect = "1024x1536".equals(size) ? "9:16" : "1536x1024".equals(size) ? "16:9" : "1:1";
        JSONObject input = new JSONObject().put("prompt", prompt).put("aspect_ratio", aspect).put("output_format", "png");
        JSONObject body = new JSONObject().put("input", input);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(70000);
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Prefer", "wait=60");
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = c.getOutputStream()) { os.write(bytes); }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String resp = "";
        if (in != null) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            resp = bo.toString("UTF-8");
        }
        if (code >= 400) throw new Exception("HTTP " + code + ": " + (resp.length() > 120 ? resp.substring(0, 120) : resp));
        JSONObject j = new JSONObject(resp);
        Object out = j.opt("output");
        String imgUrl = out instanceof JSONArray && ((JSONArray) out).length() > 0 ? ((JSONArray) out).optString(0, "")
                : out instanceof String ? (String) out : "";
        if (imgUrl.isEmpty()) throw new Exception("Replicate returned no image output (status " + j.optString("status") + ")");
        return downloadBytes(imgUrl);
    }

    private byte[] downloadBytes(String url) throws Exception {
        try (InputStream in = new URL(url).openStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    /** v4.9.30: true image-to-image edit. Sends the REAL source photo to /images/edits (multipart) with identity-preserving instructions. Never text-to-image. */
    byte[] editImage(File source, String prompt) throws Exception {
        String url = chatUrl.contains("/chat/completions") ? chatUrl.replace("/chat/completions", "/images/edits") : "https://api.openai.com/v1/images/edits";
        String k = key;
        if (gemini() || !(url.contains("openai.com") || url.contains("x.ai"))) {
            if (openaiKey == null || openaiKey.trim().isEmpty()) throw new Exception("AI photo editing needs a saved OpenAI key");
            url = "https://api.openai.com/v1/images/edits";
            k = openaiKey;
        }
        byte[] png = visionJpeg(source, 1536, 92);
        if (png == null) throw new Exception("couldn't open the source photo");
        Exception last = null;
        for (String model : imageModels(url)) {
            if (model.startsWith("dall-e")) continue;
            try {
                String boundary = "----CallVars" + System.currentTimeMillis();
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                field(body, boundary, "model", model);
                field(body, boundary, "prompt", prompt);
                field(body, boundary, "n", "1");
                body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"image\"; filename=\"source.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                body.write(png);
                body.write("\r\n".getBytes(StandardCharsets.UTF_8));
                body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                JSONObject r = new JSONObject(post(url, "multipart/form-data; boundary=" + boundary, body.toByteArray(), k));
                JSONObject d = r.getJSONArray("data").getJSONObject(0);
                if (d.has("b64_json")) return android.util.Base64.decode(d.getString("b64_json"), android.util.Base64.DEFAULT);
                try (InputStream in = new URL(d.getString("url")).openStream()) { return WorkspaceReader.readAll(in); }
            } catch (Exception e) {
                last = e;
                String m = String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
                if (!(m.contains("model") || m.contains("http 404"))) break;
            }
        }
        throw last != null ? last : new Exception("AI photo edit failed");
    }

    private static void field(ByteArrayOutputStream body, String boundary, String name, String value) throws Exception {
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    /** v4.9.30: a vision-ready JPEG copy of any photo, however large (downscaled in memory, never refused). */
    static byte[] visionJpeg(File f, int maxSide, int quality) {
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (o.outWidth <= 0) return null;
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2;
            android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
            o2.inSampleSize = s;
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
            if (b == null) return null;
            int m = Math.max(b.getWidth(), b.getHeight());
            if (m > maxSide) {
                float sc = (float) maxSide / m;
                b = android.graphics.Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * sc), Math.round(b.getHeight() * sc), true);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            b.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, out);
            return out.toByteArray();
        } catch (Throwable t) { return null; }
    }

    static String dataUrlOf(File f) {
        byte[] j = visionJpeg(f, 1280, 82);
        return j == null ? null : "data:image/jpeg;base64," + android.util.Base64.encodeToString(j, android.util.Base64.NO_WRAP);
    }

    static boolean isPromptLengthError(String m) {
        if (m == null) return false;
        String t = m.toLowerCase(java.util.Locale.ROOT);
        return (t.contains("prompt") || t.contains("string")) && (t.contains("too long") || t.contains("maximum length") || t.contains("max length")
                || t.contains("at most") || t.contains("length") || t.contains("characters"));
    }

    /** Keeps the start and the end of a very long prompt (scene setting and final details) within a large budget. */
    static String condensePrompt(String p) {
        if (p == null) return "";
        int budget = 30000;
        if (p.length() <= budget) budget = Math.max(1000, p.length() * 3 / 4);
        if (p.length() <= budget) return p;
        int head = budget * 2 / 3, tail = budget - head;
        return p.substring(0, head) + " ... " + p.substring(p.length() - tail);
    }

    /** v4.9.19: studio voiceover with tts-1-hd, onyx (male). Returns mp3 bytes. */
    byte[] speechHd(String text, String voice) throws Exception {
        String k = key;
        String url = chatUrl.contains("/chat/completions") ? chatUrl.replace("/chat/completions", "/audio/speech") : chatUrl;
        if (gemini()) {
            if (openaiKey == null || openaiKey.trim().isEmpty()) throw new Exception("HD voiceovers need a saved OpenAI key.");
            url = "https://api.openai.com/v1/audio/speech";
            k = openaiKey;
        } else if (!naturalVoices()) throw new Exception("No online OpenAI-compatible voice available.");
        else if (!url.contains("openai.com")) throw new Exception("This AI provider has no OpenAI tts-1-hd voice.");
        JSONObject body = new JSONObject().put("model", "tts-1-hd").put("voice", voice == null || voice.isEmpty() ? "onyx" : voice)
                .put("input", text).put("response_format", "mp3");
        HttpURLConnection c = Net.open(url);
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(90000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + (k == null ? "" : k.trim()));
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            if (code >= 400) throw new Exception("Voice HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toByteArray();
            }
        } finally { c.disconnect(); }
    }

    /** Natural AI speech (OpenAI-compatible /audio/speech). Returns mp3 bytes. */
    byte[] speech(String text, String voice) throws Exception {
        if (!naturalVoices()) throw new Exception("Natural AI voices need OpenAI and internet; using the phone voice.");
        String url = chatUrl.contains("/chat/completions") ? chatUrl.replace("/chat/completions", "/audio/speech") : chatUrl;
        JSONObject body = new JSONObject().put("model", "gpt-4o-mini-tts").put("voice", voice == null || voice.trim().isEmpty() || MaleVoice.isFemaleAiVoice(voice) ? "onyx" : voice)
                .put("input", text).put("response_format", "mp3")
                .put("instructions", "Speak casually and warmly, like a friend on a video call.");
        HttpURLConnection c = Net.open(url);
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(60000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + (key == null ? "" : key.trim()));
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (in != null) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
            if (code >= 400) throw new Exception("HTTP " + code);
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    private String post(String url, String contentType, byte[] body) throws Exception { return post(url, contentType, body, key); }

    private String post(String url, String contentType, byte[] body, String authKey) throws Exception {
        if (offlineNow()) throw new java.io.IOException(Offline.BLOCKED);
        HttpURLConnection c = Net.open(url);
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(120000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", contentType);
            c.setRequestProperty("Authorization", "Bearer " + (authKey == null ? "" : authKey.trim()));
            try (OutputStream o = c.getOutputStream()) { o.write(body); }
            int code = c.getResponseCode();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (in != null) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
            String text = out.toString("UTF-8");
            if (code >= 400) throw new Exception("HTTP " + code + ": " + (text.length() > 200 ? text.substring(0, 200) : text));
            return text;
        } finally {
            c.disconnect();
        }
    }

    private static JSONObject msg(String role, String content) {
        try {
            return new JSONObject().put("role", role).put("content", content);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** 16 kHz-style mono WAV; 4.4.2: built by SttAudio from the real rate (callers pass what they recorded at). */
    static byte[] wav(short[] pcm, int rate) { return SttAudio.wav(pcm, rate, 1); }
}
