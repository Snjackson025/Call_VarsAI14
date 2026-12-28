#!/usr/bin/env python3
"""Builds the CallVarsAI214 Windows v4.9.35 desktop UI from ../iphone/index.html
plus the Windows bridge, then compiles the Go launcher."""
import os, re, shutil, subprocess, sys, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SRC = os.path.join(ROOT, "iphone", "index.html")
WEB = os.path.join(HERE, "web")
DIST = os.path.join(HERE, "dist")
VERSION = "4.9.35"

def must_replace(s, old, new, count=1):
    n = s.count(old)
    if n != count:
        raise SystemExit("patch point %r found %d times (expected %d)" % (old[:60], n, count))
    return s.replace(old, new)

def build_ui():
    s = open(SRC, encoding="utf-8").read()
    s = must_replace(s, "<title>CallVarsAI214 iPhone v4.9.34</title>", "<title>CallVarsAI214 Windows v4.9.35</title>")
    s = must_replace(s, "<title>CallVarsAI214 Windows v4.9.35</title>", "<title>CallVarsAI214 Windows v4.9.35</title>\n<link rel=\"icon\" type=\"image/x-icon\" href=\"/favicon.ico\">\n<link rel=\"icon\" type=\"image/png\" href=\"/avatar3d.jpg\">\n<link rel=\"manifest\" href=\"/manifest.json\">\n<meta name=\"theme-color\" content=\"#0B1020\">")
    css = open(os.path.join(WEB, "desktop.css"), encoding="utf-8").read()
    head = open(os.path.join(WEB, "head.js"), encoding="utf-8").read()
    bridge = open(os.path.join(WEB, "bridge.js"), encoding="utf-8").read()
    inject_head = ('<style id="cvDesktopCss">\n' + css + '\n</style>\n<script>window.__CV_WIN_TOKEN__="CVWIN_TOKEN_PLACEHOLDER";</script>\n<script>\n' + head + '\n</script>\n</head>')
    s = must_replace(s, "</head>", inject_head, s.count("</head>"))
    s = s.replace(inject_head, "</head>", s.count(inject_head) - 1) if False else s
    # only the document head (first occurrence) gets the bridge
    first = s.find(inject_head)
    s = s[:first + len(inject_head)] + s[first + len(inject_head):].replace(inject_head, "</head>")
    # Real Windows shell for commands the browser-sandbox terminal does not handle itself.
    s = must_replace(s,
        ': "Safari cannot run a local iOS shell. Built-in commands: type help. Switch to a CallVars server for remote health/metrics/jobs.";',
        ': (window.CV_WINDOWS && window.CV_WINDOWS.runWindowsCommand ? await window.CV_WINDOWS.runWindowsCommand(cmd) : "Safari cannot run a local iOS shell. Built-in commands: type help. Switch to a CallVars server for remote health/metrics/jobs.");')
    s = must_replace(s,
        'return "Kernel: Browser sandbox (Safari cannot spawn a local iOS kernel shell; remote server commands work live)\\n"',
        'return (window.CV_WINDOWS && window.CV_WINDOWS.kernelCache ? window.CV_WINDOWS.kernelCache + "\\n" : "Kernel: Browser sandbox (Safari cannot spawn a local iOS kernel shell; remote server commands work live)\\n")')
    s = s.replace('["local", "Local Browser Sandbox"]', '["local", "Local Windows Kernel (cmd / PowerShell)"]')
    s = s.replace('print("Local Browser Sandbox has no URL.")', 'print("Local Windows Kernel runs right here; no URL needed.")')
    s = s.replace('"pong (browser sandbox)', '"pong (Windows kernel)')
    s = must_replace(s, 'say("Hmm, I hit a snag: " + e.message);', 'var snagMsg = String((e && e.message) || e || ""); if (/failed to fetch|networkerror|load failed/i.test(snagMsg)) { var engineUp = false; try { var ping = await fetch("/api/win/ping"); engineUp = ping.ok; } catch (pingErr) {} if (!engineUp) say("Hmm, I hit a snag: CallVars could not reach its own engine. Close CallVarsAI214 and open it again."); else say("Hmm, I hit a snag: " + snagMsg); } else { say("Hmm, I hit a snag: " + snagMsg); }')
    s = must_replace(s, 'async function userSaid(text) {\n  logEntry({ who: "You", kind: "text", text });\n  $("you").textContent = text; setTimeout(() => { if ($("you").textContent === text) $("you").textContent = ""; }, 5000);\n  if (!cfg.key) { toast("Add your AI key in Settings"); return; }', 'async function userSaid(text) {\n  logEntry({ who: "You", kind: "text", text });\n  $("you").textContent = text; setTimeout(() => { if ($("you").textContent === text) $("you").textContent = ""; }, 5000);\n  if (!cfg.key && !(window.cvHasChatKey && window.cvHasChatKey())) { toast("Add your AI key in Settings"); return; }')
    idx = s.rfind("</body>")
    desktop = open(os.path.join(WEB, "desktop.js"), encoding="utf-8").read()
    providers = open(os.path.join(WEB, "providers.js"), encoding="utf-8").read()
    home = open(os.path.join(WEB, "home.js"), encoding="utf-8").read()
    s = s[:idx] + "<script>\n" + bridge + "\n</script>\n<script>\n" + desktop + "\n</script>\n<script>\n" + providers + "\n</script>\n<script>\n" + home + "\n</script>\n" + s[idx:]
    out = os.path.join(WEB, "index.html")
    open(out, "w", encoding="utf-8").write(s)
    print("UI built:", out, len(s), "bytes")

def run(cmd, env=None):
    print("+", " ".join(cmd))
    subprocess.check_call(cmd, cwd=HERE, env=env)

def main():
    build_ui()
    os.makedirs(DIST, exist_ok=True)
    run(["go", "vet", "./..."])
    run(["go", "test", "./..."])
    exe = os.path.join(DIST, "CallVarsAI214-Windows-v%s.exe" % VERSION)
    env = dict(os.environ, GOOS="windows", GOARCH="amd64", CGO_ENABLED="0")
    run(["go", "build", "-trimpath", "-ldflags", "-s -w -H=windowsgui", "-o", exe, "."], env=env)
    linux = os.path.join(DIST, "callvarsai214-linux-dev")
    run(["go", "build", "-trimpath", "-o", linux, "."])
    stage = os.path.join(DIST, "stage")
    shutil.rmtree(stage, ignore_errors=True)
    os.makedirs(stage)
    shutil.copy(exe, os.path.join(stage, "CallVarsAI214.exe"))
    open(os.path.join(stage, "Start-CallVarsAI214.bat"), "w", newline="\r\n").write(
        "@echo off\r\ntitle CallVarsAI214 Windows v%s\r\ncd /d \"%%~dp0\"\r\nstart \"CallVarsAI214 Windows v%s\" \"%%~dp0CallVarsAI214.exe\"\r\n" % (VERSION, VERSION))
    readme = """CallVarsAI214 Windows v%s
================================

HOW TO RUN
1. Unzip this folder anywhere (for example your Desktop).
2. Double-click CallVarsAI214.exe (or Start-CallVarsAI214.bat).
3. CallVarsAI214 opens as a real Windows program in its own native window.
   There is no black console window. The app opens in its own window with no address bar and no tabs.
   The window, the CallVars icon and the background engine are one program: closing the
   CallVarsAI214 window closes the program. Opening it a second time brings the
   already-open window to the front.

WINDOWS SMARTSCREEN NOTE
This is an independent (indie) build that is not code-signed, so Windows may show
"Windows protected your PC". Click "More info", then "Run anyway".

WHAT IS INCLUDED
- Every CallVarsAI214 v%s hub: Chat & Call, My Keys & Health, Creative & Screenplay Studio,
  UAI-EOS engines, Business Automation with lead phone/email enrichment, Live Studio, Workspace,
  Skills/n8n/Dev Lab, Media Machine, Pro Suite (Docs/Paystubs, Grants, Astrology, SpaceX, Public Cams,
  Protocols, Drone Link), Trading & Odds Hub (Kalshi + BetMGM odds), Terminal/Kernel/Switch Server,
  Open & Tap-Through Browser, Daily Reports, and the EUV Lithography Hub + Machine Console.
- Real Windows terminal: the Terminal screen runs real cmd.exe and PowerShell commands
  (type: powershell Get-Date) inside your Workspace folder, with real Windows system info.
- Real Workspace folder: %%USERPROFILE%%\\CallVarsAI214-Workspace - files of any size.
- CORS-free local proxy so live arXiv, odds, Kalshi, lead pages and web pages load inline.
- The same Call-Vars home screen as the Android app: the 3D face, Call-Vars / Orch / Balanced,
  the Orchestrator card, and the six bottom buttons Chat, +, Face, Call, Brain, Set.
- Zero-hassle keys: auto-loads keys from Workspace keys-backup.json, Workspace .env and Windows
  environment variables on launch; 1-click Import All Keys (drop/pick a file or paste all keys);
  Sync Keys from Phone (Same Wi-Fi) with a one-time PIN; Get Key + Paste & Save on every key line.
  Get Key opens the key page in your normal default browser, so it is not blocked inside the app.
- Your keys, settings and campaigns are backed up to the Workspace folder, so future
  Windows upgrades of CallVarsAI214 keep them.

PRIVACY
The local server listens only on 127.0.0.1 and requires a random per-launch token.
No Node, Python or installer is required.
""" % (VERSION, VERSION)
    open(os.path.join(stage, "README-WINDOWS.txt"), "w", newline="\r\n").write(readme.replace("\n", "\r\n"))
    zpath = os.path.join(DIST, "CallVarsAI214-Windows-v%s.zip" % VERSION)
    with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED) as z:
        for n in ["CallVarsAI214.exe", "Start-CallVarsAI214.bat", "README-WINDOWS.txt"]:
            z.write(os.path.join(stage, n), n)
    print("built", exe, zpath)

if __name__ == "__main__":
    main()
