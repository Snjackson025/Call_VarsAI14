// CallVarsAI214 Windows v4.9.34 - use any saved chat key, through the local proxy.
(function () {
  "use strict";
  function store() {
    try { return JSON.parse(localStorage.getItem("cv_v424_keys") || "{}") || {}; } catch (e) { return {}; }
  }
  function val(ids) {
    var k = store();
    for (var i = 0; i < ids.length; i++) {
      var v = k[ids[i]];
      if (v && String(v).trim()) return String(v).trim();
    }
    return "";
  }
  function openaiKey() {
    try { if (typeof cfg !== "undefined" && cfg.key) return String(cfg.key).trim(); } catch (e) {}
    return val(["openai", "openai_key"]);
  }
  var PROVIDERS = [
    { id: "openai", name: "OpenAI", ids: ["openai", "openai_key"], url: "https://api.openai.com/v1/chat/completions", model: "gpt-4o-mini", kind: "openai" },
    { id: "xai", name: "xAI Grok", ids: ["xai", "xai_key", "grok_key"], url: "https://api.x.ai/v1/chat/completions", model: "grok-3-mini", kind: "openai" },
    { id: "groq", name: "Groq", ids: ["groq", "groq_key"], url: "https://api.groq.com/openai/v1/chat/completions", model: "llama-3.3-70b-versatile", kind: "openai" },
    { id: "openrouter", name: "OpenRouter", ids: ["openrouter", "openrouter_key"], url: "https://openrouter.ai/api/v1/chat/completions", model: "openai/gpt-4o-mini", kind: "openai" },
    { id: "deepseek", name: "DeepSeek", ids: ["deepseek", "deepseek_key"], url: "https://api.deepseek.com/v1/chat/completions", model: "deepseek-chat", kind: "openai" },
    { id: "mistral", name: "Mistral", ids: ["mistral", "mistral_key"], url: "https://api.mistral.ai/v1/chat/completions", model: "mistral-small-latest", kind: "openai" },
    { id: "perplexity", name: "Perplexity", ids: ["perplexity", "perplexity_key"], url: "https://api.perplexity.ai/chat/completions", model: "sonar", kind: "openai" },
    { id: "together", name: "Together", ids: ["together", "together_key"], url: "https://api.together.xyz/v1/chat/completions", model: "meta-llama/Llama-3.3-70B-Instruct-Turbo", kind: "openai" },
    { id: "fireworks", name: "Fireworks", ids: ["fireworks", "fireworks_key"], url: "https://api.fireworks.ai/inference/v1/chat/completions", model: "accounts/fireworks/models/llama-v3p3-70b-instruct", kind: "openai" },
    { id: "gemini", name: "Google Gemini", ids: ["gemini", "gemini_key"], url: "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", model: "gemini-2.5-flash", kind: "openai" },
    { id: "anthropic", name: "Anthropic Claude", ids: ["anthropic", "anthropic_key"], url: "https://api.anthropic.com/v1/messages", model: "claude-3-5-haiku-latest", kind: "anthropic" }
  ];
  function keyFor(p) {
    var raw = "";
    if (p.id === "openai") raw = openaiKey();
    else if (p.id === "gemini") {
      raw = val(p.ids);
      if (!raw) { try { if (typeof cfg !== "undefined" && cfg.gemini) raw = String(cfg.gemini).trim(); } catch (e) {} }
    } else {
      raw = val(p.ids);
    }
    if (!raw) return "";
    try {
      if (typeof V424 !== "undefined" && V424.keyMismatch && V424.keyMismatch(p.id, raw)) return "";
    } catch (e) {}
    return raw;
  }
  function available() {
    return PROVIDERS.filter(function (p) { return !!keyFor(p); });
  }
  window.cvHasChatKey = function () { return available().length > 0; };

  function providerError(name, status, detail) {
    var msg = name + " returned " + status;
    if (status === 401 || status === 403) msg += " — check your " + name + " key in My Keys & Health";
    else if (status === 429) msg += " — quota or rate limit exceeded";
    else if (status === 404) msg += " — model not found";
    if (detail) msg += ". " + String(detail).slice(0, 220);
    var e = new Error(msg);
    e.status = status;
    return e;
  }
  function detailOf(j) {
    if (!j) return "";
    if (j.error && j.error.message) return j.error.message;
    if (typeof j.error === "string") return j.error;
    if (j.message) return j.message;
    return "";
  }
  function toAnthropic(messages) {
    var system = [];
    var out = [];
    (messages || []).forEach(function (m) {
      if (!m) return;
      if (m.role === "system") { system.push(typeof m.content === "string" ? m.content : JSON.stringify(m.content)); return; }
      if (m.role === "tool") {
        out.push({ role: "user", content: [{ type: "tool_result", tool_use_id: m.tool_call_id || "tool", content: String(m.content || "") }] });
        return;
      }
      if (m.role === "assistant" && m.tool_calls && m.tool_calls.length) {
        var content = [];
        if (m.content) content.push({ type: "text", text: String(m.content) });
        m.tool_calls.forEach(function (tc) {
          var args = {};
          try { args = JSON.parse((tc.function && tc.function.arguments) || "{}"); } catch (e) {}
          content.push({ type: "tool_use", id: tc.id || "tool", name: tc.function && tc.function.name, input: args });
        });
        out.push({ role: "assistant", content: content });
        return;
      }
      var role = m.role === "assistant" ? "assistant" : "user";
      var text = typeof m.content === "string" ? m.content : JSON.stringify(m.content || "");
      out.push({ role: role, content: text });
    });
    return { system: system.join("\n"), messages: out };
  }
  function fromAnthropic(j) {
    var content = "";
    var calls = [];
    (j.content || []).forEach(function (part) {
      if (part.type === "text") content += part.text || "";
      if (part.type === "tool_use") calls.push({ id: part.id, type: "function", function: { name: part.name, arguments: JSON.stringify(part.input || {}) } });
    });
    var msg = { role: "assistant", content: content || null };
    if (calls.length) msg.tool_calls = calls;
    return msg;
  }
  function anthropicTools(tools) {
    if (!tools) return undefined;
    return tools.map(function (t) {
      var f = t.function || t;
      return { name: f.name, description: f.description || "", input_schema: f.parameters || { type: "object", properties: {} } };
    });
  }
  async function callProvider(p, messages, tools, model, stream, onText) {
    var key = keyFor(p);
    var url = p.url;
    try {
      var testUrl = localStorage.getItem("cv_test_chat_url") || "";
      if (/^http:\/\/127\.0\.0\.1[:/]/.test(testUrl)) url = testUrl;
    } catch (e) {}
    var headers = { "Content-Type": "application/json" };
    var body;
    if (p.kind === "anthropic") {
      headers["x-api-key"] = key;
      headers["anthropic-version"] = "2023-06-01";
      var conv = toAnthropic(messages);
      body = { model: p.model, max_tokens: 2048, messages: conv.messages };
      if (conv.system) body.system = conv.system;
      var at = anthropicTools(tools);
      if (at) body.tools = at;
    } else {
      headers["Authorization"] = "Bearer " + key;
      var useModel = p.id === "openai" ? (model || (typeof cfg !== "undefined" && cfg.model) || p.model) : p.model;
      body = { model: useModel, messages: messages };
      if (tools) body.tools = tools;
      if (stream && p.id === "openai") body.stream = true;
    }
    var r = await fetch(url, { method: "POST", headers: headers, body: JSON.stringify(body) });
    var j = await r.json().catch(function () { return {}; });
    if (!r.ok) throw providerError(p.name, r.status, detailOf(j));
    if (p.kind === "anthropic") return fromAnthropic(j);
    if (!j.choices || !j.choices[0] || !j.choices[0].message) throw new Error(p.name + " sent an empty reply");
    var msg = j.choices[0].message;
    if (onText && msg.content) onText(msg.content);
    return msg;
  }
  async function routedChat(messages, tools, model, onText) {
    var list = available();
    if (!list.length) throw new Error("Add an AI key in My Keys & Health first.");
    var last = null;
    for (var i = 0; i < list.length; i++) {
      try { return await callProvider(list[i], messages, tools, model, false, onText); }
      catch (e) {
        last = e;
        var retry = e && (e.status === 401 || e.status === 403 || e.status === 404 || e.status === 429);
        if (!retry || i === list.length - 1) throw e;
      }
    }
    throw last || new Error("No AI provider answered");
  }
  if (typeof chat === "function") {
    chat = async function (messages, tools, model) { return routedChat(messages, tools, model, null); };
  }
  if (typeof chatStream === "function") {
    chatStream = async function (messages, tools, model, onText) { return routedChat(messages, tools, model, onText); };
  }
  if (typeof ask === "function") {
    ask = async function (messages, tools, onText) { return routedChat(messages, tools, null, onText); };
  }
})();
