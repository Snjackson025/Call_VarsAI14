// CallVarsAI214 Windows v4.9.34 - runs in <head> BEFORE the app scripts.
// Restores saved keys/settings/campaigns from the Workspace backup when this
// origin's localStorage is empty (e.g. the app had to fall back to another port).
(function () {
  "use strict";
  var TOKEN = window.__CV_WIN_TOKEN__;
  window.CV_WINDOWS = { version: "4.9.34", token: TOKEN };
  function api(path, opts) {
    opts = opts || {};
    opts.headers = Object.assign({}, opts.headers || {}, { "X-CV-Token": TOKEN });
    return fetch(path, opts);
  }
  window.CV_WINDOWS.api = api;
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
