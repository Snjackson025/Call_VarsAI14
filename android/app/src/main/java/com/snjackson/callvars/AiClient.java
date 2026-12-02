package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Chat and speech-to-text with any OpenAI-compatible service. */
final class AiClient {
    String key = "", chatUrl = "https://api.openai.com/v1/chat/completions", model = "gpt-4o-mini",
           sttModel = "whisper-1";
    private final List<JSONObject> history = new ArrayList<>();
    private String systemPrompt = "";

    boolean configured() { return key != null && !key.trim().isEmpty(); }

    synchronized void setSystemPrompt(String prompt) {
        systemPrompt = prompt;
    }

    synchronized void reset() { history.clear(); }

    synchronized String ask(String userText) throws Exception {
        history.add(msg("user", userText));
        JSONArray messages = new JSONArray();
        messages.put(msg("system", systemPrompt));
        int from = Math.max(0, history.size() - 30);
        for (int i = from; i < history.size(); i++) messages.put(history.get(i));
        JSONObject body = new JSONObject().put("model", model).put("messages", messages);
        try {
            String response = post(chatUrl, "application/json", body.toString().getBytes(StandardCharsets.UTF_8));
            String reply = new JSONObject(response).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").getString("content").trim();
            history.add(msg("assistant", reply));
            return reply;
        } catch (Exception e) {
            history.remove(history.size() - 1);
            throw e;
        }
    }

    /** After an interruption, keep only what was actually heard of the last reply. */
    synchronized void markLastReplyCut(String heardPart) {
        if (history.isEmpty()) return;
        JSONObject last = history.get(history.size() - 1);
        if (!"assistant".equals(last.optString("role"))) return;
        history.set(history.size() - 1, msg("assistant", (heardPart.isEmpty() ? "" : heardPart + " ") + "[cut off]"));
    }

    String transcribe(byte[] wav) throws Exception {
        String url = chatUrl.contains("/chat/completions")
                ? chatUrl.replace("/chat/completions", "/audio/transcriptions")
                : chatUrl;
        String boundary = "----callvars" + System.nanoTime();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\n" + sttModel + "\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"turn.wav\"\r\n"
                + "Content-Type: audio/wav\r\n\r\n";
        b.write(head.getBytes(StandardCharsets.UTF_8));
        b.write(wav);
        b.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        String response = post(url, "multipart/form-data; boundary=" + boundary, b.toByteArray());
        return new JSONObject(response).optString("text", "").trim();
    }

    private String post(String url, String contentType, byte[] body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", contentType);
        c.setRequestProperty("Authorization", "Bearer " + key.trim());
        try (OutputStream o = c.getOutputStream()) { o.write(body); }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
        }
        String text = out.toString("UTF-8");
        if (code >= 400) throw new Exception("HTTP " + code + ": " + (text.length() > 200 ? text.substring(0, 200) : text));
        return text;
    }

    private static JSONObject msg(String role, String content) {
        try {
            return new JSONObject().put("role", role).put("content", content);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static byte[] wav(short[] pcm, int rate) {
        int bytes = pcm.length * 2;
        byte[] out = new byte[44 + bytes];
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(out).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        bb.put("RIFF".getBytes()).putInt(36 + bytes).put("WAVE".getBytes())
          .put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate)
          .putInt(rate * 2).putShort((short) 2).putShort((short) 16)
          .put("data".getBytes()).putInt(bytes);
        for (short s : pcm) bb.putShort(s);
        return out;
    }
}
