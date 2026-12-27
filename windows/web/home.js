// CallVarsAI214 Windows v4.9.34 - Call-Vars Android home screen (face backdrop, top pills, Orchestrator card, 6 bottom buttons).
(function () {
  "use strict";
  var W = window.CV_WINDOWS || (window.CV_WINDOWS = {});

  function $(id) { return document.getElementById(id); }
  function anySheetOpen() {
    return ["chat", "apps", "settings", "pg"].some(function (id) { var s = $(id); return s && s.classList.contains("open"); }) ||
      ($("viewer") && $("viewer").classList.contains("open")) || !!$("cvModal") || !!$("cvHomeMenu");
  }
  function closeSheets() {
    ["chat", "apps", "settings", "pg"].forEach(function (id) { var s = $(id); if (s) s.classList.remove("open"); });
    var v = $("viewer"); if (v) v.classList.remove("open");
    if (W.closeModal) W.closeModal();
    closeMenu();
  }
  function clickMore(re) {
    var more = $("bMore");
    if (more) more.click();
    setTimeout(function () {
      var body = $("pgBody");
      var b = body && Array.from(body.querySelectorAll("button")).find(function (x) { return re.test((x.textContent || "").trim()); });
      if (b) b.click();
    }, 80);
  }
  function openOrchestrator() {
    closeMenu();
    clickMore(/UAI-EOS/);
    setTimeout(function () {
      var t = Array.from(document.querySelectorAll(".v4tabs button")).find(function (x) { return /Orchestrator/.test(x.textContent); });
      if (t) t.click();
    }, 400);
  }

  // ---------------- face backdrop ----------------
  var faceState = { custom: false };
  async function applyFace() {
    var photo = $("facePhoto"), video = $("face"), idle = $("faceIdle");
    var custom = false;
    try {
      if (window.DB && DB.get) {
        var p = await DB.get("face_photo"), l = await DB.get("face_listen");
        custom = !!(p || l);
      }
    } catch (e) {}
    faceState.custom = custom;
    document.body.classList.toggle("cvCustomFace", custom);
    if (!custom && photo) {
      photo.src = "/avatar3d.jpg";
      photo.style.display = "block";
      if (video) video.style.display = "none";
      if (idle) idle.style.display = "none";
    }
  }

  // ---------------- speed pill ----------------
  var ORDER = ["fast", "balanced", "thorough"];
  function speedText() {
    try { var p = cfg.speedPreset || "balanced"; return { fast: "Fast", balanced: "Balanced", thorough: "Thorough" }[p] || "Balanced"; } catch (e) { return "Balanced"; }
  }
  function cycleSpeed() {
    try {
      var p = cfg.speedPreset || "balanced";
      var next = ORDER[(ORDER.indexOf(p) + 1) % ORDER.length];
      if (typeof applyPreset === "function") applyPreset(next); else { cfg.speedPreset = next; }
      $("cvSpeed").innerHTML = "&#9889; " + speedText();
      if (typeof toast === "function") toast("Response speed: " + speedText());
    } catch (e) {}
  }

  // ---------------- menus (dark high-contrast grids) ----------------
  var HUBS = [
    ["\uD83D\uDD11 Import All Keys", function () { W.openImport(); }],
    ["\uD83D\uDCF1 Sync Keys from Phone (Same Wi-Fi)", function () { W.openSync(); }],
    ["\uD83D\uDCAC Chat", function () { $("bChat").click(); }],
    ["\uD83D\uDCDE Call", function () { $("bCall").click(); }],
    ["\uD83E\uDD16 Orchestrator", openOrchestrator],
    ["\uD83C\uDFA8 CREATE Studio", function () { clickMore(/Creative Studio/); }],
    ["\uD83D\uDD11 My Keys & Health", function () { clickMore(/My Keys/); }],
    ["\uD83D\uDCBB Terminal, Kernel & Server", function () { clickMore(/Terminal, Kernel/); }],
    ["\uD83C\uDF10 Open & Tap-Through Browser", function () { clickMore(/Tap-Through Browser/); }],
    ["\uD83D\uDCC8 Trading & Odds (Kalshi + BetMGM)", function () { clickMore(/Trading & Odds/); }],
    ["\uD83D\uDD2C EUV Lithography Hub", function () { clickMore(/EUV Lithography/); }],
    ["\uD83E\uDDF0 Pro Suite", function () { clickMore(/Pro Suite/); }],
    ["\uD83C\uDFAC Media Machine", function () { clickMore(/Media Machine/); }],
    ["\uD83D\uDEE0\uFE0F Skills, n8n & Dev Lab", function () { clickMore(/Skills, n8n/); }],
    ["\uD83C\uDF10 UAI-EOS Hosting & Domains", function () { clickMore(/UAI-EOS/); }],
    ["\uD83C\uDFE2 Business & Leads", function () { clickMore(/Business Automation/); }],
    ["\uD83D\uDCC1 Workspace", function () { clickMore(/Workspace/); }],
    ["\uD83C\uDFA5 Live Studio", function () { clickMore(/Live Studio/); }],
    ["\uD83D\uDCCB Daily Report", function () { clickMore(/Terminal, Kernel/); setTimeout(function () { var d = $("drState"); if (d) d.scrollIntoView({ block: "center" }); }, 600); }],
    ["\uD83E\uDDE9 Apps", function () { $("bApps").click(); }],
    ["\u2699\uFE0F Settings", function () { $("bSet").click(); }],
    ["\u22EF More (glasses, cameras, backup, help)", function () { $("bMore").click(); }],
    ["\u23FB Quit CallVars", function () { if (W.quitCallVars) W.quitCallVars(); }]
  ];
  function closeMenu() { var m = $("cvHomeMenu"); if (m) m.remove(); syncHome(); }
  function openMenu(title, items, intro) {
    closeMenu();
    var m = document.createElement("div");
    m.id = "cvHomeMenu";
    var html = "<div class='cvMenuBar'><button class='cvBack' id='cvMenuBack'>&#8592; Back</button><h2>" + title + "</h2><span></span></div><div class='cvMenuBody'>";
    if (intro) html += "<p class='cvMenuIntro'>" + intro + "</p>";
    html += "<div class='cvMenuGrid' id='cvMenuGrid'></div><div id='cvMenuExtra'></div></div>";
    m.innerHTML = html;
    document.body.appendChild(m);
    var grid = m.querySelector("#cvMenuGrid");
    items.forEach(function (it) {
      var b = document.createElement("button");
      b.type = "button";
      b.className = "cvMenuCard" + (it[2] ? " " + it[2] : "");
      b.textContent = it[0];
      b.onclick = function () { closeMenu(); try { it[1](); } catch (e) { console.warn(e); } };
      grid.appendChild(b);
    });
    m.querySelector("#cvMenuBack").onclick = function () { closeMenu(); };
    syncHome();
    return m;
  }
  function openMoreMenu() { openMenu("More / All Hubs", HUBS); }
  function openBrainMenu() {
    var m = openMenu("\uD83E\uDDE0 Brain", HUBS, "Call-Vars memory, AI models and every hub. Pick one to open it.");
    var extra = m.querySelector("#cvMenuExtra");
    var facts = [];
    try { facts = JSON.parse(localStorage.getItem("cv_facts") || "[]") || []; } catch (e) {}
    extra.innerHTML = "<div class='cvBrainMem'><label for='cvFacts'>What Call-Vars remembers about you (one fact per line)</label><textarea id='cvFacts' rows='6'></textarea><button class='cvMenuCard cvSave' id='cvFactsSave' type='button'>\uD83D\uDCBE Save Memory</button><div class='cvKeyMsg' id='cvFactsMsg'></div></div>";
    extra.querySelector("#cvFacts").value = facts.join("\n");
    extra.querySelector("#cvFactsSave").onclick = function () {
      var lines = extra.querySelector("#cvFacts").value.split("\n").map(function (s) { return s.trim(); }).filter(Boolean);
      localStorage.setItem("cv_facts", JSON.stringify(lines));
      try { if (Array.isArray(window.facts)) { window.facts.length = 0; lines.forEach(function (l) { window.facts.push(l); }); } } catch (e) {}
      extra.querySelector("#cvFactsMsg").textContent = "Saved " + lines.length + " memories.";
    };
  }
  function openPlusMenu() {
    openMenu("+ Quick Actions", [
      ["\uD83D\uDDBC\uFE0F Share a photo or video", function () { if (typeof pickFile === "function") pickFile("image/*,video/*"); }],
      ["\uD83D\uDCC4 Share a file (code, text, notes)", function () { if (typeof pickFile === "function") pickFile("*/*"); }],
      ["\uD83C\uDFAD Photos or videos from smart glasses", function () { if (typeof pickGlasses === "function") pickGlasses(); }],
      ["\uD83C\uDFA8 CREATE Studio / new project", function () { clickMore(/Creative Studio/); }],
      ["\uD83E\uDD16 Orchestrator project", openOrchestrator],
      ["\uD83D\uDD11 Import All Keys", function () { W.openImport(); }, "amber"],
      ["\uD83D\uDCF1 Sync Keys from Phone (Same Wi-Fi)", function () { W.openSync(); }, "blue"]
    ]);
  }
  function pickPhoto() {
    var inp = document.createElement("input");
    inp.type = "file"; inp.accept = "image/*"; inp.style.display = "none";
    document.body.appendChild(inp);
    inp.onchange = async function () {
      var f = inp.files && inp.files[0];
      if (f && window.DB && DB.put) { await DB.put("face_photo", f); }
      inp.remove();
      location.reload();
    };
    inp.click();
  }
  async function clearFace(which) {
    try { if (window.DB && DB.put) { if (which !== "video") await DB.put("face_photo", null); if (which !== "photo") { await DB.put("face_listen", null); await DB.put("face_talk", null); } } } catch (e) {}
    location.reload();
  }
  function openFaceMenu() {
    openMenu("\uD83D\uDC64 Live Face", [
      ["\uD83E\uDDD1 Use the Call-Vars 3D character", function () { clearFace("all"); }],
      ["\uD83D\uDDBC\uFE0F Use a photo instead (upload)", pickPhoto],
      ["\uD83C\uDFA5 Pick a listening video clip", function () { pickVideo("face_listen"); }],
      ["\uD83D\uDDE3\uFE0F Pick a talking video clip", function () { pickVideo("face_talk"); }],
      ["\uD83D\uDDD1\uFE0F Remove video face", function () { clearFace("video"); }]
    ], "Choose the face Call-Vars shows on the home screen.");
  }
  function pickVideo(key) {
    var inp = document.createElement("input");
    inp.type = "file"; inp.accept = "video/*"; inp.style.display = "none";
    document.body.appendChild(inp);
    inp.onchange = async function () {
      var f = inp.files && inp.files[0];
      if (f && window.DB && DB.put) await DB.put(key, f);
      inp.remove();
      location.reload();
    };
    inp.click();
  }
  function openSetMenu() {
    openMenu("\u2699\uFE0F Settings & My Keys", [
      ["\uD83D\uDD11 Import All Keys", function () { W.openImport(); }, "amber"],
      ["\uD83D\uDCF1 Sync Keys from Phone (Same Wi-Fi)", function () { W.openSync(); }, "blue"],
      ["\uD83D\uDD11 My Keys & Health (Get Key + Paste & Save on every key)", function () { clickMore(/My Keys/); }],
      ["\u2699\uFE0F Settings", function () { $("bSet").click(); }],
      ["\u26A1 Response speed", function () { $("bSpeed").click(); }],
      ["\uD83D\uDCBE Backup", function () { clickMore(/Backup/); }],
      ["\uD83E\uDDE9 Apps", function () { $("bApps").click(); }],
      ["⏻ Quit CallVars", function () { if (W.quitCallVars) W.quitCallVars(); }]
    ], "Keys load automatically from your Workspace folder and Windows environment. Use Import All Keys to load them all at once.");
  }

  // ---------------- mic test / heard ----------------
  var lastClip = null;
  function setMicStatus(t) { var s = $("cvMicStatus"); if (s) { s.textContent = t; s.style.display = t ? "block" : "none"; } }
  async function micTest() {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia || !window.MediaRecorder) { setMicStatus("This window cannot record from the microphone."); return; }
    setMicStatus("\uD83C\uDFA4 Mic test: listening for 3 seconds... talk now.");
    try {
      var stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      var ctx = new (window.AudioContext || window.webkitAudioContext)();
      var src = ctx.createMediaStreamSource(stream);
      var an = ctx.createAnalyser(); an.fftSize = 1024; src.connect(an);
      var buf = new Uint8Array(an.fftSize); var peak = 0;
      var meter = setInterval(function () { an.getByteTimeDomainData(buf); for (var i = 0; i < buf.length; i++) peak = Math.max(peak, Math.abs(buf[i] - 128) / 128); }, 80);
      var rec = new MediaRecorder(stream); var chunks = [];
      rec.ondataavailable = function (e) { if (e.data && e.data.size) chunks.push(e.data); };
      rec.start();
      await new Promise(function (r) { setTimeout(r, 3000); });
      await new Promise(function (r) { rec.onstop = r; rec.stop(); });
      clearInterval(meter);
      stream.getTracks().forEach(function (t) { t.stop(); });
      try { ctx.close(); } catch (e) {}
      lastClip = new Blob(chunks, { type: rec.mimeType || "audio/webm" });
      var pct = Math.round(peak * 100);
      setMicStatus(pct < 2 ? "Mic test: no sound detected (level " + pct + "%). Check the microphone and try again." : "Mic test: microphone works. Loudest level " + pct + "%. Tap \u25B6 Heard to play it back.");
      playClip(lastClip);
    } catch (e) {
      setMicStatus("Mic test could not use the microphone: " + (e && e.message ? e.message : e));
    }
  }
  function playClip(b) { try { var a = new Audio(URL.createObjectURL(b)); a.play().catch(function () {}); } catch (e) {} }
  function heard() {
    if (lastClip) { playClip(lastClip); setMicStatus("\u25B6 Playing what the mic heard in the last Mic test."); return; }
    var you = $("you");
    setMicStatus(you && you.textContent ? "Heard: \u201C" + you.textContent + "\u201D" : "Nothing heard yet. Tap \uD83C\uDFA4 Mic test or start a Call first.");
  }

  // ---------------- build home chrome ----------------
  function build() {
    if ($("cvHomeTop")) return;
    document.body.classList.add("cvAndroidHome");
    var top = document.createElement("div");
    top.id = "cvHomeTop";
    top.innerHTML = "<div class='cvTitle'><b>Call-Vars</b><span id='cvSub'>Tap Call to start</span><em>Windows v4.9.34</em></div>" +
      "<div class='cvTopPills'><button id='cvOrch' class='cvPill blue' type='button'>\uD83E\uDD16 Orch</button><button id='cvSpeed' class='cvPill glass' type='button'>&#9889; Balanced</button><button id='cvMoreDots' class='cvPill glass cvDots' type='button' aria-label='More'>\u22EF</button></div>";
    document.body.appendChild(top);
    $("cvOrch").onclick = openOrchestrator;
    $("cvSpeed").onclick = cycleSpeed;
    $("cvMoreDots").onclick = openMoreMenu;
    $("cvSpeed").innerHTML = "&#9889; " + speedText();

    var card = document.createElement("div");
    card.id = "cvOrchCard";
    card.innerHTML = "<div class='cvDragBar' id='cvDragBar'><span>&#8942;&#8942; Drag to move</span><span class='cvDragRight'><button type='button' id='cvOrchMin'>&#8212; Minimize</button><button type='button' id='cvOrchReset'>&#8599; Reset</button></span></div>" +
      "<div class='cvOrchPanel' id='cvOrchPanel'><div class='cvOrchRow'><span class='cvIdle'>&#8226; IDLE</span><span class='cvProj'>No active project</span><button type='button' class='cvOpen' id='cvOrchOpen'>Open</button></div>" +
      "<div class='cvMetrics'>Active: 0 &bull; Bots used: 0 &bull; Done: 0 &bull; Tools: 0 &bull; 0s</div><div class='cvReady'>Ready &mdash; tap Open or give a project goal</div></div>" +
      "<div class='cvMicRow'><button type='button' class='cvMicPill' id='cvMicTest'>\uD83C\uDFA4 Mic test</button><button type='button' class='cvMicPill' id='cvHeard'>&#9654; Heard</button></div>" +
      "<div id='cvMicStatus'></div>";
    document.body.appendChild(card);
    $("cvOrchOpen").onclick = openOrchestrator;
    $("cvOrchMin").onclick = function () { var p = $("cvOrchPanel"); p.style.display = p.style.display === "none" ? "" : "none"; $("cvOrchMin").innerHTML = p.style.display === "none" ? "&#43; Show" : "&#8212; Minimize"; };
    $("cvOrchReset").onclick = function () { card.style.left = ""; card.style.top = ""; card.style.transform = ""; try { localStorage.removeItem("cv_win_orch_pos"); } catch (e) {} };
    $("cvMicTest").onclick = micTest;
    $("cvHeard").onclick = heard;
    try { var pos = JSON.parse(localStorage.getItem("cv_win_orch_pos") || "null"); if (pos) { card.style.left = pos.x + "px"; card.style.top = pos.y + "px"; card.style.transform = "none"; } } catch (e) {}
    makeDraggable(card, $("cvDragBar"));

    var row = document.createElement("div");
    row.id = "cvHomeButtons";
    [["Chat", function () { closeSheets(); $("bChat").click(); }], ["+", function () { openPlusMenu(); }], ["Face", function () { openFaceMenu(); }],
     ["Call", function () { closeSheets(); $("bCall").click(); }, "call"], ["Brain", function () { openBrainMenu(); }], ["Set", function () { openSetMenu(); }]].forEach(function (b) {
      var x = document.createElement("button");
      x.type = "button";
      x.className = "cvRound" + (b[2] ? " " + b[2] : "");
      x.textContent = b[0];
      x.onclick = b[1];
      row.appendChild(x);
    });
    document.body.appendChild(row);

    var vig = document.createElement("div");
    vig.id = "cvVignette";
    document.body.appendChild(vig);

    applyFace();
    setInterval(applyFaceIfIdle, 2000);
    setInterval(syncHome, 300);
    syncHome();
  }
  function applyFaceIfIdle() { if (!faceState.custom) { var p = $("facePhoto"); if (p && p.style.display === "none") applyFace(); } }
  function syncHome() {
    var home = !anySheetOpen();
    document.body.classList.toggle("cvOnHome", home);
  }
  function makeDraggable(card, handle) {
    var sx, sy, ox, oy, drag = false;
    handle.addEventListener("pointerdown", function (e) {
      if (e.target.closest("button")) return;
      drag = true; sx = e.clientX; sy = e.clientY;
      var r = card.getBoundingClientRect(); ox = r.left; oy = r.top;
      handle.setPointerCapture(e.pointerId);
    });
    handle.addEventListener("pointermove", function (e) {
      if (!drag) return;
      var x = Math.max(0, Math.min(window.innerWidth - 120, ox + e.clientX - sx));
      var y = Math.max(0, Math.min(window.innerHeight - 60, oy + e.clientY - sy));
      card.style.left = x + "px"; card.style.top = y + "px"; card.style.transform = "none";
    });
    handle.addEventListener("pointerup", function () {
      if (!drag) return;
      drag = false;
      try { localStorage.setItem("cv_win_orch_pos", JSON.stringify({ x: parseFloat(card.style.left) || 0, y: parseFloat(card.style.top) || 0 })); } catch (e) {}
    });
  }
  W.home = { openMoreMenu: openMoreMenu, openBrainMenu: openBrainMenu, openSetMenu: openSetMenu, openFaceMenu: openFaceMenu, openPlusMenu: openPlusMenu, closeMenu: closeMenu };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", function () { setTimeout(build, 500); });
  else setTimeout(build, 500);
})();
