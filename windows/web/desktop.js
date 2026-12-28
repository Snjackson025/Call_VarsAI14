// CallVarsAI214 Windows v4.9.35 - dark desktop shell, docked sidebar, zero-hassle key loading.
(function () {
  "use strict";
  var W = window.CV_WINDOWS || (window.CV_WINDOWS = {});
  var TOKEN = W.token || window.__CV_WIN_TOKEN__;
  var api = W.api || function (p, o) { o = o || {}; o.headers = Object.assign({}, o.headers || {}, { "X-CV-Token": TOKEN }); return fetch(p, o); };


  // Native Windows helpers: default browser via ShellExecute, clipboard via Win32.
  async function openExternal(url) {
    if (!url) return false;
    try {
      var r = await api("/api/win/open-external", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ url: url }) });
      var j = await r.json().catch(function () { return {}; });
      return !!(r.ok && j.ok);
    } catch (e) { return false; }
  }
  W.openExternal = openExternal;
  async function readClipboardText() {
    try {
      var r = await api("/api/win/clipboard");
      var j = await r.json();
      if (j && typeof j.text === "string" && j.text.trim()) return j.text;
    } catch (e) {}
    try { return await navigator.clipboard.readText(); } catch (e) { return ""; }
  }
  W.readClipboardText = readClipboardText;
  function friendlyNetError(e) {
    var m = String((e && e.message) || e || "");
    if (/failed to fetch|networkerror|load failed/i.test(m)) return "CallVars could not reach its own engine. Close CallVarsAI214 and open it again.";
    return m;
  }


  // External links and "Open in new tab" go to the real default Windows browser (no pop-up blocks).
  document.addEventListener("click", function (e) {
    var a = e.target && e.target.closest ? e.target.closest("a[href]") : null;
    if (a && /^https?:/i.test(a.getAttribute("href") || "") && a.target === "_blank") {
      e.preventDefault();
      openExternal(a.href).then(function (ok) { if (!ok) window.open(a.href, "_blank", "noopener"); });
      return;
    }
    var nb = e.target && e.target.closest ? e.target.closest("#bNewTab") : null;
    if (nb) {
      var u = (document.getElementById("bUrl") || {}).value || "";
      if (/^https?:/i.test(u)) { e.preventDefault(); e.stopImmediatePropagation(); openExternal(u).then(function (ok) { if (!ok) window.open(u, "_blank"); }); }
    }
  }, true);

  // ---------------- key store helpers ----------------
  var ALIASES = {
    openai: ["openai_key"], elevenlabs: ["elevenlabs_key"], github: ["github_token"], gemini: ["gemini_key"],
    anthropic: ["anthropic_key"], cloudflare: ["cloudflare_token"], replicate: ["replicate_token"],
    groq: ["groq_key"], openrouter: ["openrouter_key"]
  };
  var LABELS = {
    openai: "OpenAI", anthropic: "Anthropic Claude", gemini: "Google Gemini", xai: "xAI Grok", groq: "Groq",
    elevenlabs: "ElevenLabs", replicate: "Replicate", openrouter: "OpenRouter", deepseek: "DeepSeek", perplexity: "Perplexity",
    github: "GitHub", cloudflare: "Cloudflare", cloudflare_account: "Cloudflare Account ID", porkbun_key: "Porkbun API key",
    porkbun_secret: "Porkbun secret", cloudinary_cloud: "Cloudinary cloud name", cloudinary_preset: "Cloudinary preset",
    stripe: "Stripe", resend: "Resend", sendgrid: "SendGrid", hubspot: "HubSpot", salesforce_url: "Salesforce URL",
    salesforce_token: "Salesforce token", twilio_sid: "Twilio SID", twilio_token: "Twilio token", twilio_from: "Twilio number",
    vapi: "Vapi", vapi_phone: "Vapi phone ID", vapi_assistant: "Vapi assistant ID", mercury: "Mercury",
    plaid_client: "Plaid client ID", plaid_secret: "Plaid secret", plaid_token: "Plaid token", n8n_url: "n8n URL",
    n8n_api_key: "n8n API key", windy_api_key: "Windy", callvars_backend_url: "CallVars Backend URL",
    callvars_backend_token: "CallVars Backend token", kalshi_key_id: "Kalshi Key ID", kalshi_private_key_pem: "Kalshi Private Key",
    odds_api_key: "TheRundown / Odds API"
  };
  function label(id) { return LABELS[id] || id.replace(/_/g, " "); }
  function mask(v) {
    v = String(v || "");
    if (v.indexOf("-----BEGIN") === 0) return "PEM private key (" + v.length + " chars)";
    if (v.length <= 6) return "\u2022\u2022\u2022\u2022";
    return v.slice(0, 3) + "\u2022\u2022\u2022\u2022" + v.slice(-4);
  }
  function readStore() { try { return JSON.parse(localStorage.getItem("cv_v424_keys") || "{}") || {}; } catch (e) { return {}; } }
  function currentValue(id) {
    try { if (window.V424 && V424.keyGet) { var v = V424.keyGet(id); if (v) return v; } } catch (e) {}
    var k = readStore();
    if (k[id]) return k[id];
    var al = ALIASES[id] || [];
    for (var i = 0; i < al.length; i++) if (k[al[i]]) return k[al[i]];
    return "";
  }
  function saveKey(id, v) {
    v = String(v || "").trim();
    if (!v) return;
    try {
      if (window.V424 && V424.keySet) V424.keySet(id, v);
      else { var k = readStore(); k[id] = v; localStorage.setItem("cv_v424_keys", JSON.stringify(k)); }
    } catch (e) {}
    var al = ALIASES[id] || [];
    if (al.length) { var k2 = readStore(); al.forEach(function (a) { k2[a] = v; }); localStorage.setItem("cv_v424_keys", JSON.stringify(k2)); }
    try {
      var cfg = JSON.parse(localStorage.getItem("cv_cfg") || "{}") || {};
      var changed = false;
      if (id === "openai") { cfg.key = v; changed = true; }
      if (id === "gemini") { cfg.gemini = v; changed = true; }
      if (id === "github") { cfg.gh = v; changed = true; }
      if (changed) localStorage.setItem("cv_cfg", JSON.stringify(cfg));
      if (typeof window.cfg === "object" && window.cfg) {
        if (id === "openai") window.cfg.key = v;
        if (id === "gemini") window.cfg.gemini = v;
        if (id === "github") window.cfg.gh = v;
      }
    } catch (e) {}
  }
  // Apply parsed keys. fillOnly: never replace a key that is already saved.
  function applyKeys(keys, fillOnly) {
    var added = [], kept = [];
    Object.keys(keys || {}).forEach(function (id) {
      var v = String(keys[id] || "").trim();
      if (!v) return;
      if (fillOnly && currentValue(id)) { kept.push(id); return; }
      saveKey(id, v);
      added.push(id);
    });
    if (added.length) persistBackup();
    return { added: added, kept: kept };
  }
  function persistBackup() {
    try {
      var k = readStore();
      try { var cfg = JSON.parse(localStorage.getItem("cv_cfg") || "{}") || {}; if (cfg.key && !k.openai) k.openai = cfg.key; if (cfg.gemini && !k.gemini) k.gemini = cfg.gemini; if (cfg.gh && !k.github) k.github = cfg.gh; } catch (e) {}
      api("/api/win/keys-backup", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ keys: k }) }).catch(function () {});
    } catch (e) {}
  }
  W.applyKeys = applyKeys;
  W.persistKeysBackup = persistBackup;

  function banner(text, ms) {
    var side = document.getElementById("cvDeskSide");
    var b = document.getElementById("cvKeyBanner");
    if (b && side && b.parentNode !== side) b.remove(), b = null;
    if (!b) { b = document.createElement("div"); b.id = "cvKeyBanner"; if (side) side.insertBefore(b, side.querySelector("#cvDeskNav")); else document.body.appendChild(b); }
    b.textContent = text;
    var x = document.createElement("button"); x.textContent = "\u2715"; x.setAttribute("aria-label", "Dismiss"); x.onclick = function () { b.remove(); };
    b.appendChild(x);
    clearTimeout(banner.t);
    banner.t = setTimeout(function () { if (b.parentNode) b.remove(); }, ms || 12000);
  }
  W.banner = banner;

  // ---------------- startup auto-discovery ----------------
  async function autoLoad() {
    try {
      var r = await api("/api/win/auto-keys");
      if (!r.ok) return;
      var data = await r.json();
      var keys = data.keys || {};
      var n = Object.keys(keys).length;
      W.autoDiscovered = n;
      if (!n) { W.autoLoaded = 0; return; }
      var res = applyKeys(keys, true);
      W.autoLoaded = res.added.length;
      if (res.added.length) {
        var srcs = {};
        res.added.forEach(function (id) { var s = (data.sources || {})[id] || ""; if (s) srcs[s] = 1; });
        var where = Object.keys(srcs).map(function (s) { return s.replace("Workspace ", "Workspace ").replace("Windows environment", "Windows environment"); });
        var from = where.length ? where.join(" / ").replace(/Workspace keys-backup\.json/, "Workspace backup").replace(/Workspace \.env/, "Workspace .env") : "Workspace / Windows environment";
        banner("\uD83D\uDD11 Auto-loaded " + res.added.length + " key" + (res.added.length === 1 ? "" : "s") + " from " + from + ": " + res.added.map(label).join(", "));
      }
    } catch (e) { console.warn("auto keys", e); }
  }

  // ---------------- sidebar navigation ----------------
  function clickMore(re) {
    var more = document.getElementById("bMore");
    if (more) more.click();
    setTimeout(function () {
      var body = document.getElementById("pgBody");
      var b = body && Array.from(body.querySelectorAll("button")).find(function (x) { return re.test(x.textContent || ""); });
      if (b) b.click();
    }, 60);
  }
  function closeAll() {
    ["chat", "apps", "settings", "pg"].forEach(function (id) { var s = document.getElementById(id); if (s) s.classList.remove("open"); });
    var v = document.getElementById("viewer"); if (v) v.classList.remove("open");
  }
  var NAV = [
    ["import", "\uD83D\uDD11 Import All Keys", function () { openImport(); }, "cvImport"],
    ["sync", "\uD83D\uDCF1 Sync Keys from Phone (Same Wi-Fi)", function () { openSync(); }, "cvSync"],
    ["chat", "\uD83D\uDCAC Chat", function () { closeAll(); document.getElementById("bChat").click(); }],
    ["call", "\uD83D\uDCDE Call", function () { closeAll(); }],
    ["orch", "\uD83E\uDD16 Orchestrator", function () { clickMore(/UAI-EOS/); setTimeout(function () { var t = Array.from(document.querySelectorAll(".v4tabs button")).find(function (x) { return /Orchestrator/.test(x.textContent); }); if (t) t.click(); }, 350); }],
    ["create", "\uD83C\uDFA8 CREATE Studio", function () { clickMore(/Creative Studio/); }],
    ["keys", "\uD83D\uDD11 My Keys & Health", function () { clickMore(/My Keys/); }],
    ["term", "\uD83D\uDCBB Terminal, Kernel & Server", function () { clickMore(/Terminal, Kernel/); }],
    ["browser", "\uD83C\uDF10 Open & Tap-Through Browser", function () { clickMore(/Tap-Through Browser/); }],
    ["trade", "\uD83D\uDCC8 Trading & Odds (Kalshi + BetMGM)", function () { clickMore(/Trading & Odds/); }],
    ["euv", "\uD83D\uDD2C EUV Lithography Hub", function () { clickMore(/EUV Lithography/); }],
    ["pro", "\uD83E\uDDF0 Pro Suite", function () { clickMore(/Pro Suite/); }],
    ["media", "\uD83C\uDFAC Media Machine", function () { clickMore(/Media Machine/); }],
    ["skills", "\uD83D\uDEE0\uFE0F Skills, n8n & Dev Lab", function () { clickMore(/Skills, n8n/); }],
    ["uai", "\uD83C\uDF10 UAI-EOS Hosting & Domains", function () { clickMore(/UAI-EOS/); }],
    ["biz", "\uD83C\uDFE2 Business & Leads", function () { clickMore(/Business Automation/); }],
    ["ws", "\uD83D\uDCC1 Workspace", function () { clickMore(/^\s*\S*\s*Workspace\s*$/); }],
    ["live", "\uD83C\uDFA5 Live Studio", function () { clickMore(/Live Studio/); }],
    ["daily", "\uD83D\uDCCB Daily Report", function () { clickMore(/Terminal, Kernel/); setTimeout(function () { var d = document.getElementById("drState"); if (d) d.scrollIntoView({ block: "center" }); }, 500); }],
    ["apps", "\uD83E\uDDE9 Apps", function () { closeAll(); document.getElementById("bApps").click(); }],
    ["settings", "\u2699\uFE0F Settings", function () { closeAll(); document.getElementById("bSet").click(); }],
    ["more", "\u22EF More", function () { closeAll(); document.getElementById("bMore").click(); }]
  ];
  function setActive(id) {
    document.querySelectorAll("#cvDeskNav button").forEach(function (b) { b.classList.toggle("on", b.dataset.nav === id); });
  }
  function buildSidebar() {
    if (document.getElementById("cvDeskSide")) return;
    var side = document.createElement("nav");
    side.id = "cvDeskSide";
    side.setAttribute("aria-label", "CallVarsAI214 sections");
    side.innerHTML = "<div class='cvBrand'><b>CallVarsAI214</b><span>Windows v4.9.35 \u00b7 Desktop</span></div><div id='cvDeskNav'></div><div class='cvFoot'>Keys stay on this PC in your Workspace folder.</div>";
    var nav = side.querySelector("#cvDeskNav");
    NAV.forEach(function (n) {
      var b = document.createElement("button");
      b.type = "button";
      b.dataset.nav = n[0];
      b.textContent = n[1];
      if (n[3]) b.className = n[3];
      b.onclick = function () { setActive(n[0]); try { n[2](); } catch (e) { console.warn(e); } };
      nav.appendChild(b);
    });
    document.body.appendChild(side);
    var badge = document.getElementById("cvWinBadge");
    if (badge) badge.remove();
  }

  // ---------------- modal helpers ----------------
  function modal(title, html) {
    closeModal();
    var m = document.createElement("div");
    m.className = "cvModal"; m.id = "cvModal";
    m.innerHTML = "<div class='cvModalBox' role='dialog' aria-label='" + title + "'><h2>" + title + "</h2>" + html + "<div><button class='cvBigBtn gray' id='cvModalClose'>Close</button></div></div>";
    m.addEventListener("click", function (e) { if (e.target === m) closeModal(); });
    document.body.appendChild(m);
    m.querySelector("#cvModalClose").onclick = closeModal;
    return m;
  }
  function closeModal() { var m = document.getElementById("cvModal"); if (m) m.remove(); stopSyncPoll(); }
  W.closeModal = closeModal;

  async function parseOnServer(body) {
    var r = await api("/api/win/parse-keys", { method: "POST", body: body });
    var j = await r.json().catch(function () { return {}; });
    return j.keys || {};
  }
  function describe(keys, res) {
    var ids = Object.keys(keys);
    if (!ids.length) return "No keys recognized. Use lines like OPENAI_API_KEY=... or \"OpenAI: sk-...\", or drop a CallVars backup / .env file.";
    var lines = ["Recognized " + ids.length + " key" + (ids.length === 1 ? "" : "s") + ". Saved " + res.added.length + " to My Keys & Health and to Workspace keys-backup.json."];
    ids.forEach(function (id) { lines.push("\u2705 " + label(id) + ": " + mask(keys[id])); });
    return lines.join("\n");
  }
  async function importBody(body, out) {
    out.textContent = "Reading keys...";
    try {
      var keys = await parseOnServer(body);
      var res = applyKeys(keys, false);
      out.textContent = describe(keys, res);
      W.lastImport = { recognized: Object.keys(keys).length, saved: res.added.length };
      refreshKeysPage();
    } catch (e) { out.textContent = "Import failed: " + e.message; }
  }

  function openImport() {
    var m = modal("\uD83D\uDD11 Import All Keys",
      "<p>Drop or pick <b>one file</b> (Android / iPhone CallVars backup JSON or ZIP, a <b>.env</b> file, or a text file with KEY=VALUE or Service: key lines), or paste all your keys at once below. Every recognized key is saved in one click.</p>" +
      "<div class='cvDrop' id='cvDrop'>\uD83D\uDCC2 Drop your keys file here<br><button class='cvBigBtn blue' id='cvPickFile' type='button'>Choose a file</button><input type='file' id='cvFile' hidden></div>" +
      "<label for='cvPasteAll' style='display:block;font-weight:700;color:#38BDF8;margin:8px 0 4px'>Or paste all keys here</label>" +
      "<textarea id='cvPasteAll' placeholder='OPENAI_API_KEY=...\nELEVENLABS_API_KEY=...\nKalshi Key ID: ...\n...' spellcheck='false' autocapitalize='off'></textarea>" +
      "<div><button class='cvBigBtn' id='cvImportPaste' type='button'>\uD83D\uDD11 Import Pasted Keys</button><button class='cvBigBtn blue' id='cvPasteClip' type='button'>\uD83D\uDCCB Paste from Clipboard</button><button class='cvBigBtn amber' id='cvAutoNow' type='button'>\uD83D\uDD04 Auto-Detect Keys on this PC</button></div>" +
      "<div class='cvResult' id='cvImportOut'></div>");
    var out = m.querySelector("#cvImportOut");
    var drop = m.querySelector("#cvDrop");
    var file = m.querySelector("#cvFile");
    m.querySelector("#cvPickFile").onclick = function () { file.click(); };
    file.onchange = function () { if (file.files[0]) importBody(file.files[0], out); };
    ["dragenter", "dragover"].forEach(function (ev) { drop.addEventListener(ev, function (e) { e.preventDefault(); drop.classList.add("over"); }); });
    ["dragleave", "drop"].forEach(function (ev) { drop.addEventListener(ev, function (e) { e.preventDefault(); drop.classList.remove("over"); }); });
    drop.addEventListener("drop", function (e) { var f = e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0]; if (f) importBody(f, out); });
    m.querySelector("#cvImportPaste").onclick = function () { var t = m.querySelector("#cvPasteAll").value; if (!t.trim()) { out.textContent = "Paste your keys into the box first."; return; } importBody(t, out); };
    m.querySelector("#cvPasteClip").onclick = async function () {
      var t = await readClipboardText(); if (!t) { out.textContent = "Clipboard is empty."; return; } m.querySelector("#cvPasteAll").value = t; importBody(t, out); }
    m.querySelector("#cvAutoNow").onclick = async function () {
      var r = await api("/api/win/auto-keys"); var data = await r.json();
      var keys = data.keys || {};
      var res = applyKeys(keys, true);
      var ids = Object.keys(keys);
      out.textContent = ids.length ? ("Found " + ids.length + " key" + (ids.length === 1 ? "" : "s") + " on this PC (Workspace backup, Workspace .env, Windows environment). Loaded " + res.added.length + " new; " + res.kept.length + " already saved.\n" + ids.map(function (id) { return "\u2705 " + label(id) + ": " + mask(keys[id]); }).join("\n")) : "No keys found in Workspace keys-backup.json, Workspace .env, or Windows environment variables. Drop a file or paste your keys above.";
      refreshKeysPage();
    };
  }
  W.openImport = openImport;

  // ---------------- phone sync ----------------
  var syncTimer = null;
  function stopSyncPoll() { if (syncTimer) { clearInterval(syncTimer); syncTimer = null; } }
  async function openSync() {
    var m = modal("\uD83D\uDCF1 Sync Keys from Phone (Same Wi-Fi)", "<p>Starting a temporary receive page on this PC...</p><div class='cvResult' id='cvSyncOut'></div>");
    try {
      var r = await api("/api/win/lan-sync/start", { method: "POST" });
      var j = await r.json();
      var box = m.querySelector(".cvModalBox");
      box.querySelector("p").innerHTML = "On your phone (connected to the <b>same Wi-Fi</b>), open this address in the browser:";
      box.querySelector("p").insertAdjacentHTML("afterend", "<div class='cvUrl' id='cvSyncUrl'></div><p>Then type this one-time PIN, paste your keys or pick your keys file, and tap <b>Send Keys to Windows</b>. The page closes itself after one upload or after 10 minutes.</p><div class='cvPin' id='cvSyncPin'></div><div class='cvResult' id='cvSyncState'>Waiting for your phone...</div>");
      box.querySelector("#cvSyncUrl").textContent = j.url;
      box.querySelector("#cvSyncPin").textContent = j.pin;
      var state = box.querySelector("#cvSyncState");
      stopSyncPoll();
      syncTimer = setInterval(async function () {
        try {
          var s = await (await api("/api/win/lan-sync/status")).json();
          if (s.keys) {
            var res = applyKeys(s.keys, false);
            state.textContent = "Received from phone. " + describe(s.keys, res);
            stopSyncPoll();
            refreshKeysPage();
          } else if (!s.active && !s.done) {
            state.textContent = "The receive page closed (timed out or stopped). Click Sync Keys from Phone again to restart.";
            stopSyncPoll();
          }
        } catch (e) {}
      }, 1500);
      var closeBtn = box.querySelector("#cvModalClose");
      closeBtn.addEventListener("click", function () { api("/api/win/lan-sync/stop", { method: "POST" }).catch(function () {}); });
    } catch (e) {
      m.querySelector("#cvSyncOut").textContent = "Could not start phone sync: " + friendlyNetError(e);
    }
  }
  W.openSync = openSync;

  // ---------------- My Keys & Health: Get Key + Paste & Save on every entry ----------------
  var PORTALS = [
    [/kalshi/i, "https://kalshi.com/account/profile", "Kalshi"],
    [/rundown|odds/i, "https://the-odds-api.com/", "The Odds API"],
    [/openai/i, "https://platform.openai.com/api-keys", "OpenAI"],
    [/eleven/i, "https://elevenlabs.io/app/settings/api-keys", "ElevenLabs"],
    [/gemini/i, "https://aistudio.google.com/app/apikey", "Google Gemini"],
    [/grok|xai/i, "https://console.x.ai/", "xAI Grok"],
    [/anthropic|claude/i, "https://console.anthropic.com/settings/keys", "Anthropic"],
    [/github/i, "https://github.com/settings/tokens", "GitHub"],
    [/cloudflare/i, "https://dash.cloudflare.com/profile/api-tokens", "Cloudflare"],
    [/porkbun/i, "https://porkbun.com/account/api", "Porkbun"],
    [/cloudinary/i, "https://console.cloudinary.com/", "Cloudinary"],
    [/stripe/i, "https://dashboard.stripe.com/apikeys", "Stripe"],
    [/resend/i, "https://resend.com/api-keys", "Resend"],
    [/sendgrid/i, "https://app.sendgrid.com/settings/api_keys", "SendGrid"],
    [/hubspot/i, "https://app.hubspot.com/", "HubSpot"],
    [/salesforce/i, "https://login.salesforce.com/", "Salesforce"],
    [/twilio/i, "https://console.twilio.com/", "Twilio"],
    [/vapi/i, "https://dashboard.vapi.ai/", "Vapi"],
    [/mercury/i, "https://mercury.com/", "Mercury"],
    [/plaid/i, "https://dashboard.plaid.com/", "Plaid"],
    [/n8n/i, "https://docs.n8n.io/api/authentication/", "n8n"],
    [/windy/i, "https://api.windy.com/webcams", "Windy"],
    [/replicate/i, "https://replicate.com/account/api-tokens", "Replicate"],
    [/groq/i, "https://console.groq.com/keys", "Groq"],
    [/openrouter/i, "https://openrouter.ai/settings/keys", "OpenRouter"],
    [/backend/i, "https://github.com/Snjackson025/Call_VarsAI14/blob/master/infra/README.md", "CallVars Backend"]
  ];
  function portalFor(text, fallbackUrl) {
    for (var i = 0; i < PORTALS.length; i++) if (PORTALS[i][0].test(text)) return { url: PORTALS[i][1], name: PORTALS[i][2] };
    return { url: fallbackUrl || "", name: text };
  }
  function openPortal(url, service) {
    closeModal();
    try {
      if (window.CV432 && CV432.openBrowser) { CV432.openBrowser(url || null, "", service || ""); highlightCapture(); return; }
    } catch (e) {}
    if (url) window.open(url, "_blank");
  }
  function highlightCapture() {
    var tries = 0;
    var t = setInterval(function () {
      tries++;
      var b = document.getElementById("bKey");
      if (b) { b.classList.add("cvPulse"); b.scrollIntoView({ block: "nearest" }); clearInterval(t); }
      if (tries > 20) clearInterval(t);
    }, 150);
  }
  W.openPortal = openPortal;

  function keyIdForCard(card) {
    var save = card.querySelector("[id^='ks_']");
    if (save) return save.id.slice(3);
    var d = card.matches("[data-k]") ? card : card.querySelector("[data-k]");
    if (d) return d.dataset.k;
    return "";
  }
  function cardLabel(card) {
    var l = card.querySelector(".v4lab, label, b");
    return ((l && l.textContent) || card.textContent || "").replace(/^\s*\d+\.\s*/, "").trim().slice(0, 80);
  }
  async function pasteAndSave(card, id, msg) {
    var input = card.querySelector("input, textarea");
    var text = "";
    text = await readClipboardText();
    text = (text || "").trim();
    if (!text && input && input.value.trim()) text = input.value.trim();
    if (!text) {
      msg.className = "cvKeyMsg bad";
      msg.textContent = "Clipboard is empty or blocked. Copy the key first, or paste it into the line and click Save.";
      if (input) input.focus();
      return;
    }
    var value = text;
    // If the clipboard holds "NAME=value" or several lines, pick this entry's key.
    if (/[=:]/.test(text) || text.indexOf("\n") >= 0) {
      try {
        var keys = await parseOnServer(text);
        if (id && keys[id]) value = keys[id];
        else if (Object.keys(keys).length > 1 || (Object.keys(keys).length === 1 && !keys[id] && id)) {
          var res = applyKeys(keys, false);
          msg.className = "cvKeyMsg";
          msg.textContent = "Saved " + res.added.length + " key(s) from the clipboard: " + res.added.map(label).join(", ");
          refreshKeysPage();
          return;
        }
      } catch (e) {}
    }
    if (/^(bearer\s+)/i.test(value)) value = value.replace(/^bearer\s+/i, "");
    if (!id) { msg.className = "cvKeyMsg bad"; msg.textContent = "Could not tell which key this line is."; return; }
    saveKey(id, value.replace(/\\n/g, "\n"));
    if (input) { input.value = ""; input.placeholder = "saved (paste to replace)"; }
    var badge = card.querySelector("#kb_" + id) || card.querySelector(".v4badge");
    if (badge) badge.textContent = "SAVED";
    card.querySelectorAll("div[style]").forEach(function (d) { if (/^Status:/.test(d.textContent)) { d.textContent = "Status: SAVED"; d.style.color = "#86efac"; } });
    msg.className = "cvKeyMsg";
    msg.textContent = "\u2705 Saved " + label(id) + " (" + mask(value) + ") to My Keys & Health.";
    persistBackup();
  }
  function enhanceCard(card) {
    if (card.dataset.cvKeys === "1") return;
    var id = keyIdForCard(card);
    if (!id && !card.querySelector("[id^='ks_']")) return;
    card.dataset.cvKeys = "1";
    var name = cardLabel(card);
    var linkEl = card.querySelector("a[href]");
    var p = portalFor(name + " " + id, linkEl ? linkEl.href : "");
    var acts = document.createElement("div");
    acts.className = "cvKeyActs";
    var g = document.createElement("button");
    g.type = "button"; g.className = "cvGetKey"; g.textContent = "\uD83D\uDD17 Get Key";
    g.title = "Open the " + p.name + " API key page";
    g.onclick = async function () { if (p.url && await openExternal(p.url)) { if (typeof toast === "function") toast("Opened the " + p.name + " key page in your browser. Copy the key, come back, and click Paste & Save."); return; } openPortal(p.url, p.name); };
    var s = document.createElement("button");
    s.type = "button"; s.className = "cvPasteSave"; s.textContent = "\uD83D\uDCCB Paste & Save";
    var msg = document.createElement("div");
    msg.className = "cvKeyMsg";
    s.onclick = function () { pasteAndSave(card, id, msg); };
    acts.appendChild(g); acts.appendChild(s);
    card.appendChild(acts);
    card.appendChild(msg);
  }
  // v4.9.35: key tests report the provider's real answer; if the request itself fails,
  // show the specific reason recorded by the Windows bridge instead of "browser blocked".
  function wrapProbe() {
    try {
      if (typeof V424 === "undefined" || !V424.ui || typeof V424.ui.probe !== "function" || V424.ui.probe.cvWin) return;
      var orig = V424.ui.probe;
      var wrapped = async function (id) {
        W.lastProviderError = "";
        var res = await orig.apply(this, arguments);
        if (typeof res === "string" && /^COULD NOT REACH/.test(res)) {
          var why = W.lastProviderError || "";
          if (!why) {
            var up = false;
            try { var pr = await api("/api/win/ping"); up = pr.ok; } catch (e) { up = false; }
            why = up ? "The test request failed before the provider answered. Try Test again." : "CallVars could not reach its own engine on this PC. Close CallVarsAI214 and open it again.";
          }
          return "TEST FAILED: " + why;
        }
        return res;
      };
      wrapped.cvWin = true;
      V424.ui.probe = wrapped;
    } catch (e) {}
  }
  wrapProbe();
  setTimeout(wrapProbe, 1500);

  // The Test buttons call the page's own probe(), so also rewrite the generic badge text
  // wherever it appears on the keys screen.
  var GENERIC = "COULD NOT REACH (browser blocked or offline)";
  function rewriteGenericBadge(el) {
    if (!el) return;
    var t = (el.textContent || "").trim();
    if (t.indexOf(GENERIC) !== 0) return;
    var why = W.lastProviderError || "The test request failed before the provider answered. Try Test again.";
    el.textContent = "TEST FAILED: " + why + t.slice(GENERIC.length);
  }
  function scanBadges(root) {
    if (!root || !root.querySelectorAll) return;
    if (root.id && /^kb_/.test(root.id)) rewriteGenericBadge(root);
    root.querySelectorAll("[id^='kb_'], .v4badge").forEach(rewriteGenericBadge);
  }
  var badgeMo = new MutationObserver(function (list) {
    list.forEach(function (m) {
      var el = m.target.nodeType === 1 ? m.target : m.target.parentNode;
      if (!el) return;
      rewriteGenericBadge(el);
      if (el.parentNode && el.parentNode.nodeType === 1) rewriteGenericBadge(el.parentNode);
      scanBadges(el);
    });
  });
  badgeMo.observe(document.documentElement, { childList: true, subtree: true, characterData: true });

  function fixWording() {
    var root = document.getElementById("pgBody");
    if (!root) return;
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    var n;
    while ((n = walker.nextNode())) {
      if (/iPhone|Safari/.test(n.nodeValue)) n.nodeValue = n.nodeValue.replace(/Keys stay on this iPhone only and are never put in backups\./g, "Keys stay on this PC, in your Workspace folder.").replace(/this iPhone only/g, "this PC only").replace(/iPhone/g, "Windows PC").replace(/Safari/g, "Windows");
    }
  }
  function keysPageVisible() {
    var t = document.getElementById("pgTitle");
    return t && /My Keys/.test(t.textContent || "") && document.getElementById("pg").classList.contains("open");
  }
  function enhanceKeysPage() {
    if (!keysPageVisible()) return;
    fixWording();
    var hub = document.querySelector("#pgBody .v4hub");
    if (!hub) return;
    if (!hub.querySelector("#cvKeysTop")) {
      var top = document.createElement("div");
      top.id = "cvKeysTop"; top.className = "cvKeysTop";
      top.innerHTML = "<div class='t'>\uD83D\uDD11 No typing needed: load all your keys at once</div><div class='cvKeyActs'><button type='button' class='cvPasteSave' id='cvTopImport'>\uD83D\uDD11 Import All Keys</button><button type='button' class='cvGetKey' id='cvTopSync'>\uD83D\uDCF1 Sync Keys from Phone (Same Wi-Fi)</button><button type='button' class='cvGetKey' id='cvTopAuto'>\uD83D\uDD04 Auto-Detect Keys on this PC</button></div><div class='cvKeyMsg' id='cvTopMsg'></div>";
      hub.insertBefore(top, hub.firstChild);
      top.querySelector("#cvTopImport").onclick = openImport;
      top.querySelector("#cvTopSync").onclick = openSync;
      top.querySelector("#cvTopAuto").onclick = async function () {
        var data = await (await api("/api/win/auto-keys")).json();
        var keys = data.keys || {};
        var res = applyKeys(keys, true);
        var n = Object.keys(keys).length;
        top.querySelector("#cvTopMsg").textContent = n ? ("Found " + n + " on this PC. Loaded " + res.added.length + " new; " + res.kept.length + " already saved.") : "No keys found in Workspace keys-backup.json, Workspace .env, or Windows environment variables. Use Import All Keys.";
        setTimeout(refreshKeysPage, 50);
      };
    }
    // v4.9.35: the Trading & Odds card holds three key lines; give each line its own
    // Get Key / Paste & Save, and do not add a second pair to the card itself.
    hub.querySelectorAll(".v4card").forEach(enhanceCard);
    hub.querySelectorAll(".cv431card").forEach(function (card) {
      if (card.querySelector("[data-k]")) {
        card.querySelectorAll(".cvKeyActs, .cvKeyMsg").forEach(function (x) { if (x.parentNode === card) x.remove(); });
        delete card.dataset.cvKeys;
      } else enhanceCard(card);
    });
    hub.querySelectorAll("[data-k]").forEach(enhanceCard);
  }
  function refreshKeysPage() {
    if (!keysPageVisible()) return;
    // re-open to refresh SAVED badges
    try { clickMore(/My Keys/); } catch (e) {}
    setTimeout(enhanceKeysPage, 250);
  }
  var mo = new MutationObserver(function () { decodeTitle(); enhanceKeysPage(); });
  function decodeTitle() {
    var t = document.getElementById("pgTitle");
    if (t && /&#\d+;|&amp;/.test(t.textContent)) {
      var d = document.createElement("textarea");
      d.innerHTML = t.textContent.replace(/</g, "&lt;");
      t.textContent = d.value;
    }
  }
  function watch() {
    var body = document.getElementById("pgBody");
    if (body) mo.observe(body, { childList: true, subtree: true });
    var pt = document.getElementById("pgTitle");
    if (pt) mo.observe(pt, { childList: true, characterData: true, subtree: true });
    var pg = document.getElementById("pg");
    if (pg) mo.observe(pg, { attributes: true, attributeFilter: ["class"] });
  }

  // ---------------- "get my <service> key" shows the capture bar ----------------
  function isGetKeyPhrase(text) {
    var h = String(text || "").toLowerCase();
    return /\b(get|fetch|grab|make|create|generate|find|set up|setup|retrieve)\b.*\b(api keys?|keys?|tokens?)\b/.test(h) && !/\b(list|what|which|show) (my |your |the )?keys\b/.test(h) && !/keyboard/.test(h);
  }
  function hookChat() {
    var box = document.getElementById("cBox");
    var send = document.getElementById("cSend");
    if (!box || !send || send.dataset.cvHook) return;
    send.dataset.cvHook = "1";
    var check = function () { if (isGetKeyPhrase(box.value)) setTimeout(highlightCapture, 300); };
    send.addEventListener("click", check, true);
    box.addEventListener("keydown", function (e) { if (e.key === "Enter" && !e.shiftKey) check(); }, true);
  }

  function start() {
    // Android-match home screen: no permanent sidebar (hubs live under ... / Brain / Set).
    watch();
    hookChat();
    // Desktop home = the Call-Vars face screen, exactly like Android.
    autoLoad();
    setInterval(function () { enhanceKeysPage(); }, 1500);
    // keep keys-backup.json current with whatever the user saves by hand
    setInterval(persistBackup, 15000);
  }
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", function () { setTimeout(start, 300); });
  else setTimeout(start, 300);
  W.quitCallVars = async function () {
    try { await api("/api/win/quit", { method: "POST" }); } catch (e) {}
    try { window.close(); } catch (e) {}
  };

  W.desktopReady = true;
})();
