// CallVarsAI214 Windows v4.9.36 - runs in <head> BEFORE the app scripts.
// Restores saved keys/settings/campaigns from the Workspace backup when this
// origin's localStorage is empty (e.g. the app had to fall back to another port).
(function () {
  "use strict";
  var TOKEN = window.__CV_WIN_TOKEN__;
  window.CV_WINDOWS = { version: "4.9.36", token: TOKEN };

  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }

  async function refreshSessionToken(nativeFetch) {
    try {
      var r = await nativeFetch("/api/win/session", { credentials: "same-origin", cache: "no-store" });
      if (!r.ok) return false;
      var j = await r.json();
      if (j && j.ok && j.token) {
        TOKEN = j.token;
        window.__CV_WIN_TOKEN__ = TOKEN;
        window.CV_WINDOWS.token = TOKEN;
        return true;
      }
    } catch (e) {}
    return false;
  }

  async function api(path, opts) {
    var nativeFetch = window.CV_WINDOWS._nativeFetch || window.fetch.bind(window);
    opts = opts || {};
    var delays = [0, 250, 600];
    var refreshed = false;
    var lastErr = null;
    for (var attempt = 0; attempt < delays.length; attempt++) {
      if (delays[attempt] > 0) {
        await sleep(delays[attempt]);
        try { await nativeFetch("/api/win/ping", { cache: "no-store" }); } catch (e) {}
      }
      var curToken = (window.CV_WINDOWS && window.CV_WINDOWS.token) || TOKEN;
      var reqOpts = Object.assign({}, opts);
      reqOpts.headers = Object.assign({}, opts.headers || {}, { "X-CV-Token": curToken });
      reqOpts.credentials = "same-origin";
      try {
        var resp = await nativeFetch(path, reqOpts);
        if (resp.status === 401 && !refreshed) {
          refreshed = true;
          if (await refreshSessionToken(nativeFetch)) {
            reqOpts.headers = Object.assign({}, opts.headers || {}, { "X-CV-Token": window.CV_WINDOWS.token });
            return await nativeFetch(path, reqOpts);
          }
        }
        return resp;
      } catch (e) {
        if (e && e.name === "AbortError") throw e;
        lastErr = e;
      }
    }
    throw lastErr || new TypeError("Failed to fetch");
  }
  window.CV_WINDOWS.api = api;
  window.CV_WINDOWS.refreshSessionToken = function () {
    return refreshSessionToken(window.CV_WINDOWS._nativeFetch || window.fetch.bind(window));
  };

  try {
    var hasAppData = false;
    for (var i = 0; i < localStorage.length; i++) {
      var k = localStorage.key(i);
      if (k && (k.indexOf("cv_") === 0 || k.indexOf("cv4") === 0)) { hasAppData = true; break; }
    }
    if (!hasAppData) {
      var x = new XMLHttpRequest();
      x.open("GET", "/api/win/state", false);
      x.setRequestHeader("X-CV-Token", TOKEN);
      x.send(null);
      if (x.status === 200 && x.responseText) {
        var data = JSON.parse(x.responseText);
        var ls = data && data.localStorage ? data.localStorage : null;
        if (ls) {
          Object.keys(ls).forEach(function (key) { try { localStorage.setItem(key, ls[key]); } catch (e) {} });
          window.CV_WINDOWS.restored = Object.keys(ls).length;
        }
      }
    }
  } catch (e) { console.warn("CallVars Windows restore:", e); }
})();
