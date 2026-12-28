// CallVarsAI214 Windows v4.9.36 - desktop bridge (runs after all app scripts).
(function () {
  "use strict";
  var W = window.CV_WINDOWS || {};
  var TOKEN = W.token;
  var api = W.api || function (p, o) { o = o || {}; o.headers = Object.assign({}, o.headers || {}, { "X-CV-Token": TOKEN }); return fetch(p, o); };
  var LABEL = "CallVarsAI214 Windows v4.9.36";
  document.title = LABEL;
  W.label = LABEL;

  // ---------- badge ----------
  function badge() {
    if (document.getElementById("cvWinBadge")) return;
    var b = document.createElement("div");
    b.id = "cvWinBadge";
    b.textContent = "\uD83E\uDE9F " + LABEL;
    b.style.cssText = "position:fixed;top:0;left:50%;transform:translateX(-50%);z-index:99999;background:#0B1220;color:#FDE047;border:2px solid #FDE047;border-top:0;border-radius:0 0 10px 10px;padding:2px 12px;font:bold 14px 'Segoe UI',sans-serif;pointer-events:none;opacity:.95";
    document.body.appendChild(b);
  }
  if (document.body) badge(); else document.addEventListener("DOMContentLoaded", badge);

  // ---------- CORS-free proxy for cross-site requests ----------
  var nativeFetch = window.fetch.bind(window);
  W._nativeFetch = nativeFetch;
  function isLocal(u) {
    try { var x = new URL(u, location.href); return x.origin === location.origin || x.protocol === "blob:" || x.protocol === "data:" || x.protocol === "file:"; } catch (e) { return true; }
  }
  async function bodyToB64(body) {
    var buf;
    if (typeof body === "string") buf = new TextEncoder().encode(body);
    else if (body instanceof Blob) buf = new Uint8Array(await body.arrayBuffer());
    else if (body instanceof ArrayBuffer) buf = new Uint8Array(body);
    else if (ArrayBuffer.isView(body)) buf = new Uint8Array(body.buffer, body.byteOffset, body.byteLength);
    else if (body instanceof URLSearchParams) buf = new TextEncoder().encode(body.toString());
    else if (body instanceof FormData) {
      var resp = new Response(body); var ct = resp.headers.get("content-type");
      buf = new Uint8Array(await resp.arrayBuffer());
      return { b64: b64(buf), ct: ct };
    } else return { b64: "" };
    return { b64: b64(buf) };
  }
  function b64(u8) { var s = ""; for (var i = 0; i < u8.length; i += 0x8000) s += String.fromCharCode.apply(null, u8.subarray(i, i + 0x8000)); return btoa(s); }
  async function proxyFetch(url, init, reqObj) {
    init = init || {};
    var method = (init.method || (reqObj && reqObj.method) || "GET").toUpperCase();
    var headers = {};
    var hsrc = init.headers || (reqObj && reqObj.headers);
    if (hsrc) { new Headers(cleanRequestHeaders(hsrc)).forEach(function (v, k) { headers[k] = v; }); }
    var body = init.body;
    if (body == null && reqObj && method !== "GET" && method !== "HEAD") { try { body = await reqObj.clone().arrayBuffer(); } catch (e) {} }
    var payload = { url: url, method: method, headers: headers };
    if (body != null && method !== "GET" && method !== "HEAD") {
      var bb = await bodyToB64(body);
      payload.bodyBase64 = bb.b64;
      if (bb.ct && !headers["content-type"]) headers["Content-Type"] = bb.ct;
    }
    var r = await api("/api/win/proxy", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(payload), signal: init.signal });
    if (!r.headers.get("X-CV-Proxy-Status")) {
      // Proxy refused (e.g. blocked address) - surface as a network error like fetch would.
      var t = await r.text();
      throw new TypeError("CallVars Windows proxy: " + t);
    }
    var status = parseInt(r.headers.get("X-CV-Proxy-Status"), 10) || r.status;
    var buf = await r.arrayBuffer();
    var rh = new Headers();
    r.headers.forEach(function (v, k) { if (k.indexOf("x-cv-") !== 0) { try { rh.append(k, v); } catch (e) {} } });
    var nullBody = status === 204 || status === 205 || status === 304 || method === "HEAD";
    var resp = new Response(nullBody ? null : buf, { status: status, statusText: "", headers: rh });
    try { Object.defineProperty(resp, "url", { value: r.headers.get("X-CV-Proxy-Url") || url }); } catch (e) {}
    return resp;
  }
  W.proxyFetch = proxyFetch;

  // v4.9.36: copied keys often carry invisible characters (zero-width spaces, BOM),
  // line breaks, wrapping quotes or a pasted "Bearer " prefix. Browsers refuse to put
  // those in a request header ("Invalid value" / "non ISO-8859-1"), which showed up as
  // "COULD NOT REACH". Clean credential headers before they are sent.
  var CREDENTIAL_HEADERS = { "authorization": 1, "x-api-key": 1, "xi-api-key": 1, "x-goog-api-key": 1, "api-key": 1, "apikey": 1, "x-auth-token": 1 };
  function cleanCredential(v) {
    v = String(v == null ? "" : v);
    v = v.replace(/[\u200B-\u200F\u2028-\u202F\u2060-\u2064\uFEFF\u00AD]/g, "");
    v = v.replace(/[\r\n\t\v\f]/g, "");
    v = v.replace(/[\u00A0\u1680\u2000-\u200A\u202F\u205F\u3000]/g, " ");
    v = v.trim();
    var m = v.match(/^(bearer\s+)?["'\u201C\u201D\u2018\u2019\`](.+)["'\u201C\u201D\u2018\u2019\`]$/i);
    if (m) v = (m[1] || "") + m[2].trim();
    v = v.replace(/^(bearer\s+)+/i, function (x) { return "Bearer "; });
    return v;
  }
  function cleanRequestHeaders(hsrc) {
    var out = {};
    new Headers(typeof hsrc === "object" && !(hsrc instanceof Headers) && !Array.isArray(hsrc) ? sanitizeObject(hsrc) : hsrc).forEach(function (v, k) { out[k] = v; });
    Object.keys(out).forEach(function (k) {
      if (CREDENTIAL_HEADERS[k.toLowerCase()]) {
        out[k] = cleanCredential(out[k]);
        if (k.toLowerCase() !== "authorization") out[k] = out[k].replace(/^bearer\s+/i, "");
      }
      else out[k] = String(out[k]).replace(/[\r\n]+/g, " ").replace(/[\u200B-\u200F\uFEFF]/g, "");
    });
    return out;
  }
  function sanitizeObject(o) {
    // Header values that cannot even be put into a Headers object are cleaned first.
    var out = {};
    Object.keys(o).forEach(function (k) {
      var v = o[k];
      if (Array.isArray(v)) v = v.join(", ");
      out[k] = String(v == null ? "" : v).replace(/[\r\n]+/g, " ").replace(/[^\x09\x20-\x7E\x80-\xFF]/g, "");
    });
    return out;
  }
  W.cleanCredential = cleanCredential;

  // Specific reason for a failed provider request (never the generic "browser blocked" text).
  function describeNetError(e, url) {
    var m = String((e && e.message) || e || "");
    var host = "";
    try { host = new URL(url).host; } catch (x) {}
    if (/^CallVars Windows proxy:/i.test(m)) {
      var detail = m.replace(/^CallVars Windows proxy:\s*/i, "");
      try { var j = JSON.parse(detail); if (j && j.error) detail = j.error; } catch (x) {}
      if (/unauthorized/i.test(detail)) return "CallVars' own engine refused the request (session expired). Close CallVarsAI214 and open it again.";
      return "CallVars' own engine could not reach " + (host || "the provider") + ": " + detail.slice(0, 200);
    }
    if (/failed to fetch|networkerror|load failed/i.test(m)) return "CallVars could not reach its own engine on this PC. Close CallVarsAI214 and open it again.";
    if (/ISO-8859-1|Invalid value|invalid header/i.test(m)) return "The saved key contains characters that cannot be sent (hidden symbols or line breaks). Copy the key again and use Paste & Save.";
    if (e && e.name === "AbortError") return "The request to " + (host || "the provider") + " was stopped before it finished.";
    return "Request to " + (host || "the provider") + " failed: " + m.slice(0, 200);
  }
  W.describeNetError = describeNetError;
  W.lastProviderError = "";

  window.fetch = function (input, init) {
    var reqObj = (typeof Request !== "undefined" && input instanceof Request) ? input : null;
    var url = reqObj ? reqObj.url : String(input);
    var abs;
    try { abs = new URL(url, location.href); } catch (e) { return nativeFetch(input, init); }
    if (/^https?:/i.test(abs.protocol) && !isLocal(url)) {
      return proxyFetch(abs.href, init, reqObj).catch(function (e) {
        var why = describeNetError(e, abs.href);
        W.lastProviderError = why;
        var err = new TypeError(why);
        err.cvReason = why;
        throw err;
      });
    }
    return nativeFetch(input, init);
  };

  // ---------- real Windows terminal ----------
  var sysCache = null;
  async function sysinfo() {
    if (sysCache) return sysCache;
    try { var r = await api("/api/win/sysinfo"); sysCache = await r.json(); } catch (e) { sysCache = null; }
    return sysCache;
  }
  function gb(n) { return n ? (n / 1073741824).toFixed(1) + " GB" : "?"; }
  async function winExec(command, shell) {
    var r = await api("/api/win/exec", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ command: command, shell: shell || "cmd" }) });
    if (!r.ok) return { exitCode: -1, stdout: "", stderr: "exec failed: HTTP " + r.status };
    return r.json();
  }
  W.exec = winExec;
  function fmtExec(res) {
    var s = (res.stdout || "") + (res.stderr ? ((res.stdout && !/\n$/.test(res.stdout)) ? "\n" : "") + res.stderr : "");
    s = s.replace(/\r\n/g, "\n").replace(/\s+$/, "");
    if (res.timedOut) s += (s ? "\n" : "") + "[stopped after 30 second timeout]";
    if (res.exitCode && res.exitCode !== 0) s += (s ? "\n" : "") + "[exit code " + res.exitCode + "]";
    return s || "(no output)";
  }
  W.fmtExec = fmtExec;

  async function kernelText() {
    var s = await sysinfo();
    if (!s) return null;
    return "Kernel: " + s.os + " - real Windows shell via CallVarsAI214.exe (" + s.shell + ")\n"
      + "CPU: " + s.arch + ", " + s.cpuCores + " cores \u00b7 Host: " + s.hostname + "\n"
      + "Memory: " + gb(s.memAvailBytes) + " free of " + gb(s.memTotalBytes) + " \u00b7 Disk: " + gb(s.diskFreeBytes) + " free of " + gb(s.diskTotalBytes) + "\n"
      + "Workspace: " + s.workspace + "\n"
      + "Screen: " + screen.width + "x" + screen.height;
  }
  W.kernelText = kernelText;
  sysinfo().then(function () { kernelText().then(function (t) { if (t) W.kernelCache = t; }); });

  var BUILTIN = /^(help|clear|switch|servers|uname|kernel|daily report|ls|cat |js |health|ping|status|metrics|jobs|curl |get )/i;
  async function runWindowsCommand(cmd) {
    var shell = "cmd";
    var c = cmd;
    var m = c.match(/^(powershell|pwsh)(\s+-noprofile)?(\s+-command)?\s+(.*)$/i);
    if (m && m[4]) { shell = "powershell"; c = m[4].replace(/^["']|["']$/g, ""); }
    else if (/^cmd(\.exe)?\s+\/c\s+/i.test(c)) { c = c.replace(/^cmd(\.exe)?\s+\/c\s+/i, ""); }
    return fmtExec(await winExec(c, shell));
  }
  W.runWindowsCommand = runWindowsCommand;

  if (window.CV432 && typeof CV432.runTerm === "function") {
    var origRun = CV432.runTerm;
    var wrapped = async function (cmd) {
      var c = String(cmd || "").trim();
      var low = c.toLowerCase();
      if (low === "help") {
        var h = await origRun(c);
        return String(h).replace("Built-in:", "Windows commands run for real (cmd.exe; prefix 'powershell' for PowerShell). Built-in:") + "\nWindows files: dir, type <file>, cd, echo, ver, systeminfo, ipconfig, whoami ...";
      }
      if (low === "uname" || low.indexOf("uname") === 0 || low === "kernel" || low === "sysinfo" || low === "systeminfo" && false) {
        var k = await kernelText(); if (k) return k;
      }
      var res = await origRun(c);
      var rs = String(res == null ? "" : res);
      var active = "local";
      try { active = S.get("term_active_server", "local"); } catch (e) {}
      if (active === "local" && c && (!BUILTIN.test(c) || /Safari cannot run a local iOS shell/.test(rs))) {
        return runWindowsCommand(c);
      }
      if (active === "local" && /^Safari cannot run/.test(rs)) return runWindowsCommand(c);
      return res;
    };
    CV432.runTerm = wrapped;
    CV432.winWrapped = true;
  }

  // Patch the terminal screen after it renders: real kernel bar, real command runner, Windows labels.
  async function patchTerminalDom() {
    var out = document.getElementById("tOut");
    if (!out || out.dataset.cvWin) return;
    out.dataset.cvWin = "1";
    var k = document.getElementById("tKernel");
    var kt = await kernelText();
    if (k && kt) { k.textContent = kt; k.dataset.cvWin = "1"; }
    var servers = document.getElementById("tServers");
    if (servers) Array.from(servers.querySelectorAll("button")).forEach(function (b) { b.textContent = b.textContent.replace("Local Browser Sandbox", "Local Windows Kernel (cmd / PowerShell)"); });
    var act = document.getElementById("tActive");
    if (act) act.textContent = act.textContent.replace("Local Browser Sandbox", "Local Windows Kernel (cmd / PowerShell)");
    if (/CallVars Terminal ready/.test(out.textContent)) out.textContent = "CallVarsAI214 Windows Terminal ready - real cmd.exe / PowerShell in your Workspace. Type 'help' for commands.\n";
    var input = document.getElementById("tCmd");
    var runBtn = document.getElementById("tRun");
    if (input) input.placeholder = "type a Windows command (cmd or: powershell ...)";
    var busy = false;
    async function runWin() {
      if (busy) return;
      var c = input.value.trim(); if (!c) return;
      busy = true;
      try {
        input.value = "";
        out.textContent += ((sysCache && sysCache.workspace) || "Workspace") + "> " + c + "\n";
        var r = await CV432.runTerm(c);
        if (r === "\u0000clear") out.textContent = ""; else out.textContent += r + "\n";
        out.scrollTop = out.scrollHeight;
        var kt2 = await kernelText(); if (k && kt2 && document.getElementById("tActive") && /Local Windows|Local Browser/.test(document.getElementById("tActive").textContent)) k.textContent = kt2;
        if (servers) Array.from(servers.querySelectorAll("button")).forEach(function (b) { b.textContent = b.textContent.replace("Local Browser Sandbox", "Local Windows Kernel (cmd / PowerShell)"); });
        if (act) act.textContent = act.textContent.replace("Local Browser Sandbox", "Local Windows Kernel (cmd / PowerShell)");
      } finally { busy = false; }
    }
    if (input && runBtn) {
      // Capture-phase handlers run before the app's own handlers and replace them.
      runBtn.addEventListener("click", function (e) { e.stopImmediatePropagation(); e.preventDefault(); runWin(); }, true);
      input.addEventListener("keydown", function (e) { if (e.key === "Enter") { e.stopImmediatePropagation(); e.preventDefault(); runWin(); } }, true);
      var chips = document.getElementById("tChips");
      if (chips) {
        Array.from(chips.querySelectorAll("button")).forEach(function (b) {
          b.addEventListener("click", function (e) { e.stopImmediatePropagation(); e.preventDefault(); input.value = b.textContent; runWin(); }, true);
        });
        ["dir", "ver", "whoami", "powershell Get-Date"].forEach(function (c) {
          var x = document.createElement("button"); x.className = "big"; x.textContent = c;
          x.onclick = function () { input.value = c; runWin(); };
          chips.appendChild(x);
        });
      }
    }
  }
  var mo = new MutationObserver(function () { patchTerminalDom().catch(function (e) { console.warn(e); }); relabel(); });
  mo.observe(document.documentElement, { childList: true, subtree: true });

  function relabel() {
    Array.from(document.querySelectorAll("button, .v4menu")).forEach(function (b) {
      if (b.childNodes.length === 1 && /Local Browser Sandbox/.test(b.textContent)) b.textContent = b.textContent.replace("Local Browser Sandbox", "Local Windows Kernel");
    });
  }

  // ---------- Workspace files mirrored to the real Windows Workspace folder (any size) ----------
  var WS_PREFIX = "workspace/";
  function safeName(n) { return String(n || "file").replace(/[\\/:*?"<>|]+/g, "_"); }
  async function diskWrite(path, blob) {
    var CH = 4 * 1024 * 1024;
    var size = blob.size;
    if (size <= CH) {
      await api("/api/win/files?op=write&path=" + encodeURIComponent(path), { method: "POST", body: blob });
      return;
    }
    for (var off = 0; off < size; off += CH) {
      await api("/api/win/files?op=write&offset=" + off + "&path=" + encodeURIComponent(path), { method: "POST", body: blob.slice(off, Math.min(size, off + CH)) });
    }
  }
  async function diskRead(path) {
    var CH = 4 * 1024 * 1024;
    var parts = [];
    var off = 0, total = Infinity;
    while (off < total) {
      var r = await api("/api/win/files?op=read&offset=" + off + "&limit=" + CH + "&path=" + encodeURIComponent(path));
      if (!r.ok) return null;
      total = parseInt(r.headers.get("X-CV-Size") || "0", 10);
      var b = await r.blob();
      if (b.size === 0) break;
      parts.push(b);
      off += b.size;
    }
    return new Blob(parts);
  }
  W.diskWrite = diskWrite; W.diskRead = diskRead;

  function wsNameFor(id) {
    try {
      var idx = S.get("v424_ws", []);
      var it = idx.find(function (x) { return x.id === id; });
      if (it) return WS_PREFIX + safeName(it.name);
    } catch (e) {}
    return null;
  }

  var idbReady = Promise.resolve();
  try {
    if (typeof DB !== "undefined" && DB && DB.put) {
      var origPut = DB.put.bind(DB), origGet = DB.get.bind(DB), origDel = DB.del ? DB.del.bind(DB) : null;
      // Restore IndexedDB (Workspace files, app HTML, face clips) from the disk backup if missing.
      idbReady = (async function () {
        try {
          var r = await api("/api/win/blob?op=list");
          var keys = (await r.json()).keys || [];
          for (var i = 0; i < keys.length; i++) {
            var have = await origGet(keys[i]);
            if (have) continue;
            var br = await api("/api/win/blob?key=" + encodeURIComponent(keys[i]));
            if (!br.ok) continue;
            var type = br.headers.get("X-CV-Type") || "";
            var blob = await br.blob();
            await origPut(keys[i], type && type !== "string" ? new Blob([blob], { type: type }) : (type === "string" ? await blob.text() : blob));
          }
          W.idbRestored = keys.length;
        } catch (e) { console.warn("idb restore", e); }
      })();
      DB.put = async function (k, v) {
        await idbReady;
        var res = await origPut(k, v);
        try {
          var blob = v instanceof Blob ? v : new Blob([typeof v === "string" ? v : String(v)], { type: typeof v === "string" ? "string" : "" });
          var type = v instanceof Blob ? (v.type || "") : (typeof v === "string" ? "string" : "");
          api("/api/win/blob?key=" + encodeURIComponent(k), { method: "POST", headers: { "X-CV-Type": type }, body: blob }).catch(function () {});
          if (/^ws_/.test(k)) {
            setTimeout(function () { var n = wsNameFor(k); if (n) diskWrite(n, blob).catch(function () {}); }, 0);
          }
        } catch (e) {}
        return res;
      };
      DB.get = async function (k) {
        await idbReady;
        var v = await origGet(k);
        if ((v == null) && /^ws_/.test(k)) {
          var n = wsNameFor(k);
          if (n) { var b = await diskRead(n); if (b) return b; }
        }
        return v;
      };
      if (origDel) DB.del = async function (k) {
        var n = /^ws_/.test(k) ? wsNameFor(k) : null;
        var res = await origDel(k);
        api("/api/win/blob?key=" + encodeURIComponent(k), { method: "DELETE" }).catch(function () {});
        if (n) api("/api/win/files?op=delete&path=" + encodeURIComponent(n), { method: "POST" }).catch(function () {});
        return res;
      };
    }
  } catch (e) { console.warn("DB bridge", e); }

  // Import files that exist in the Windows Workspace folder but not in the app index
  // (e.g. dropped there by the user or written by terminal commands).
  async function importDiskWorkspace() {
    try {
      await idbReady;
      var r = await api("/api/win/files?op=list&path=workspace");
      var files = (await r.json()).files || [];
      var idx = S.get("v424_ws", []);
      var added = 0;
      for (var i = 0; i < files.length; i++) {
        var f = files[i];
        if (f.dir) continue;
        if (idx.some(function (x) { return safeName(x.name) === f.name; })) continue;
        var blob = await diskRead(f.path);
        if (!blob) continue;
        var id = "ws_" + Date.now() + "_" + Math.random().toString(36).slice(2, 7);
        await DB.put(id, blob);
        idx = S.get("v424_ws", []);
        idx.unshift({ id: id, name: f.name, kind: (window.V424 && V424.classifyFile) ? V424.classifyFile(f.name) : "file", type: blob.type || "", size: blob.size, date: f.mtime || Date.now() });
        S.set("v424_ws", idx);
        added++;
      }
      W.imported = added;
    } catch (e) { console.warn("import", e); }
  }
  W.importDiskWorkspace = importDiskWorkspace;
  setTimeout(importDiskWorkspace, 800);

  // ---------- persistent settings/keys backup ----------
  var lastSnap = "";
  async function backupState() {
    try {
      var ls = {};
      for (var i = 0; i < localStorage.length; i++) { var k = localStorage.key(i); ls[k] = localStorage.getItem(k); }
      var snap = JSON.stringify({ localStorage: ls, savedAt: 0, app: LABEL });
      if (snap === lastSnap) return;
      lastSnap = snap;
      await api("/api/win/state", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ localStorage: ls, savedAt: Date.now(), app: LABEL }) });
      W.lastBackup = Date.now();
    } catch (e) {}
  }
  W.backupState = backupState;
  setInterval(backupState, 4000);
  window.addEventListener("beforeunload", function () { try { backupState(); } catch (e) {} });
  setTimeout(backupState, 1500);
  W.ready = true;
})();
