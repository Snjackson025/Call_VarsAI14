package main

// CallVarsAI214 Windows v4.9.37 desktop launcher.
// Serves the full v4.9.37 UI (built from iphone/index.html + the Windows bridge)
// on 127.0.0.1 only, protected by a per-launch random token, and opens it in a
// standalone Edge/Chrome app window.

import (
	"crypto/rand"
	"crypto/subtle"
	"embed"
	"encoding/hex"
	"flag"
	"fmt"
	"io/fs"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"runtime/debug"
	"strings"
	"time"
)

const (
	appVersion  = "4.9.37"
	defaultPort = 21400
)

//go:embed web/index.html web/bridge.js web/head.js web/desktop.js web/desktop.css web/home.js web/providers.js web/avatar3d.jpg web/favicon.ico web/icon-192.png web/icon-512.png
var webFS embed.FS

func newToken() string {
	b := make([]byte, 24)
	if _, err := rand.Read(b); err != nil {
		panic(err)
	}
	return hex.EncodeToString(b)
}

func workspaceDir() string {
	if v := os.Getenv("CALLVARS_WORKSPACE"); v != "" {
		return v
	}
	home, err := os.UserHomeDir()
	if err != nil || home == "" {
		home = "."
	}
	return filepath.Join(home, "CallVarsAI214-Workspace")
}

// listenPref tries the preferred port, then any free port.
func listenPref(port int) (net.Listener, error) {
	ln, err := net.Listen("tcp", fmt.Sprintf("127.0.0.1:%d", port))
	if err == nil {
		return ln, nil
	}
	return net.Listen("tcp", "127.0.0.1:0")
}

func main() {
	defer recoverStartup()
	startupLog("main start")
	port := flag.Int("port", defaultPort, "preferred local port")
	noOpen := flag.Bool("no-open", false, "do not open the desktop app window")
	flag.Parse()
	if os.Getenv("CALLVARS_NO_OPEN") == "1" {
		*noOpen = true
	}

	if runtime.GOOS == "windows" && os.Getenv("CALLVARS_NO_OPEN") != "1" {
		// A newly launched copy replaces any older CallVarsAI214 that is still running,
		// so an update is not stuck behind the previous server.
		replacePreviousInstance()
		_ = claimSingleInstance()
	}
	startupLog("single-instance check passed")
	ws := workspaceDir()
	if err := os.MkdirAll(ws, 0o755); err != nil {
		fmt.Println("Could not create workspace:", err)
		os.Exit(1)
	}
	token := newToken()
	ln, err := listenPref(*port)
	if err != nil {
		fmt.Println("Could not start local server:", err)
		os.Exit(1)
	}
	actual := ln.Addr().(*net.TCPAddr).Port
	srv := newServer(token, ws, actual)
	writeServerState(actual, token)
	url := fmt.Sprintf("http://127.0.0.1:%d/?t=%s", actual, token)

	fmt.Println("==========================================================")
	fmt.Printf(" CallVarsAI214 Windows v%s running at http://127.0.0.1:%d\n", appVersion, actual)
	fmt.Println(" close this window to stop")
	fmt.Println("==========================================================")
	fmt.Println("Workspace:", ws)
	if runtime.GOOS == "windows" && !*noOpen {
		go func() {
			if err := http.Serve(ln, srv); err != nil {
				logLine(ws, "server stopped: "+err.Error())
			}
		}()
	}
	if runtime.GOOS == "windows" && !*noOpen {
		startupLog("server listening at " + url)
		waited, handedOff, err := launchAppWindow(url)
		if err != nil {
			startupLog("app window failed: " + err.Error())
			messageBox("CallVarsAI214 could not open its window.\n\n" + err.Error() + "\n\nDetails were saved to:\n" + startupLogPath())
			os.Exit(1)
		}
		startupLog(fmt.Sprintf("app window process ended after %s; server stays up until Quit", waited))
		_ = handedOff
		<-quitCh
		startupLog("quit requested; stopping server")
		removeServerState()
		os.Exit(0)
	}
	if !*noOpen {
		go openAppWindow(url, ws)
	} else {
		fmt.Println("Open:", url)
	}
	if err := http.Serve(ln, srv); err != nil {
		fmt.Println("Server stopped:", err)
	}
}

func openAppWindow(url, ws string) {
	time.Sleep(300 * time.Millisecond)
	profile := filepath.Join(ws, ".app-window-profile")
	if runtime.GOOS == "windows" {
		pf := os.Getenv("ProgramFiles")
		pfx86 := os.Getenv("ProgramFiles(x86)")
		local := os.Getenv("LOCALAPPDATA")
		candidates := []string{
			filepath.Join(pfx86, "Microsoft", "Edge", "Application", "msedge.exe"),
			filepath.Join(pf, "Microsoft", "Edge", "Application", "msedge.exe"),
			filepath.Join(local, "Microsoft", "Edge", "Application", "msedge.exe"),
			filepath.Join(pf, "Google", "Chrome", "Application", "chrome.exe"),
			filepath.Join(pfx86, "Google", "Chrome", "Application", "chrome.exe"),
			filepath.Join(local, "Google", "Chrome", "Application", "chrome.exe"),
		}
		for _, c := range candidates {
			if c == "" {
				continue
			}
			if st, err := os.Stat(c); err == nil && !st.IsDir() {
				cmd := exec.Command(c, "--app="+url, "--user-data-dir="+profile, "--no-first-run", "--window-size=1280,900")
				if err := cmd.Start(); err == nil {
					return
				}
			}
		}
		// Edge is part of Windows; try by name, then the default browser.
		if err := exec.Command("cmd", "/c", "start", "", "msedge", "--app="+url).Start(); err == nil {
			return
		}
		_ = exec.Command("rundll32", "url.dll,FileProtocolHandler", url).Start()
		return
	}
	for _, c := range []string{"google-chrome", "chromium", "microsoft-edge", "xdg-open"} {
		if p, err := exec.LookPath(c); err == nil {
			_ = exec.Command(p, "--app="+url).Start()
			return
		}
	}
}

type server struct {
	token  string
	ws     string
	port   int
	mux    *http.ServeMux
	client *http.Client
	lan    lanSync
}

func newServer(token, ws string, port int) *server {
	s := &server{token: token, ws: ws, port: port, mux: http.NewServeMux()}
	s.client = newProxyClient()
	s.mux.HandleFunc("/", s.handleIndex)
	s.mux.HandleFunc("/api/win/exec", s.auth(s.handleExec))
	s.mux.HandleFunc("/api/win/sysinfo", s.auth(s.handleSysinfo))
	s.mux.HandleFunc("/api/win/files", s.auth(s.handleFiles))
	s.mux.HandleFunc("/api/win/proxy", s.auth(s.handleProxy))
	s.mux.HandleFunc("/api/win/state", s.auth(s.handleState))
	s.mux.HandleFunc("/api/win/blob", s.auth(s.handleBlob))
	s.mux.HandleFunc("/api/win/auto-keys", s.auth(s.handleAutoKeys))
	s.mux.HandleFunc("/api/win/parse-keys", s.auth(s.handleParseKeys))
	s.mux.HandleFunc("/api/win/keys-backup", s.auth(s.handleKeysBackup))
	s.mux.HandleFunc("/api/win/lan-sync/start", s.auth(s.handleLanStart))
	s.mux.HandleFunc("/api/win/lan-sync/status", s.auth(s.handleLanStatus))
	s.mux.HandleFunc("/api/win/lan-sync/stop", s.auth(s.handleLanStop))
	s.mux.HandleFunc("/api/phone-sync/start", s.auth(s.handleLanStart))
	s.mux.HandleFunc("/api/phone-sync/status", s.auth(s.handleLanStatus))
	s.mux.HandleFunc("/api/open-external", s.auth(s.handleOpenExternal))
	s.mux.HandleFunc("/api/clipboard", s.auth(s.handleClipboard))
	s.mux.HandleFunc("/api/win/open-external", s.auth(s.handleOpenExternal))
	s.mux.HandleFunc("/api/win/clipboard", s.auth(s.handleClipboard))
	s.mux.HandleFunc("/api/win/heartbeat", s.authCookieOrHeader(s.handleHeartbeat))
	s.mux.HandleFunc("/api/win/closing", s.authCookieOrHeader(s.handleClosing))
	s.mux.HandleFunc("/api/win/ping", s.handlePing)
	s.mux.HandleFunc("/api/win/session", s.authCookieOrHeader(s.handleSession))
	s.mux.HandleFunc("/api/win/quit", s.authCookieOrHeader(s.handleQuit))
	return s
}

func (s *server) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	// Only answer requests addressed to our own loopback origin (blocks DNS rebinding).
	host := r.Host
	okHost := host == fmt.Sprintf("127.0.0.1:%d", s.port) || host == fmt.Sprintf("localhost:%d", s.port)
	if !okHost {
		http.Error(w, "bad host", http.StatusForbidden)
		return
	}
	if o := r.Header.Get("Origin"); o != "" && o != fmt.Sprintf("http://127.0.0.1:%d", s.port) && o != fmt.Sprintf("http://localhost:%d", s.port) {
		http.Error(w, "bad origin", http.StatusForbidden)
		return
	}
	w.Header().Set("X-Content-Type-Options", "nosniff")
	w.Header().Set("Referrer-Policy", "no-referrer")
	defer func() {
		if rec := recover(); rec != nil {
			msg := fmt.Sprintf("handler panic on %s %s: %v", r.Method, r.URL.Path, rec)
			startupLog(msg + "\n" + string(debug.Stack()))
			logLine(s.ws, msg)
			writeJSON(w, http.StatusInternalServerError, map[string]any{"ok": false, "error": "internal engine error"})
		}
	}()
	s.mux.ServeHTTP(w, r)
}

func (s *server) tokenOK(got string) bool {
	return got != "" && subtle.ConstantTimeCompare([]byte(got), []byte(s.token)) == 1
}

func (s *server) auth(h http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if !s.tokenOK(r.Header.Get("X-CV-Token")) {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}
		h(w, r)
	}
}

func (s *server) handleIndex(w http.ResponseWriter, r *http.Request) {
	if r.URL.Path == "/favicon.ico" || r.URL.Path == "/icon-192.png" || r.URL.Path == "/icon-512.png" || r.URL.Path == "/manifest.json" {
		s.serveAppIcon(w, r)
		return
	}
	if r.URL.Path == "/avatar3d.jpg" {
		if c, err := r.Cookie("cv_win"); err != nil || !s.tokenOK(c.Value) {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}
		b, err := fs.ReadFile(webFS, "web/avatar3d.jpg")
		if err != nil {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "image/jpeg")
		w.Header().Set("Cache-Control", "no-store")
		_, _ = w.Write(b)
		return
	}
	if r.URL.Path != "/" && r.URL.Path != "/index.html" {
		http.NotFound(w, r)
		return
	}
	authed := s.tokenOK(r.URL.Query().Get("t"))
	if !authed {
		if c, err := r.Cookie("cv_win"); err == nil && s.tokenOK(c.Value) {
			authed = true
		}
	}
	if !authed {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		w.WriteHeader(http.StatusUnauthorized)
		fmt.Fprintf(w, "CallVarsAI214 Windows v%s is running. Open it from the CallVarsAI214 window (double-click CallVarsAI214.exe or Start-CallVarsAI214.bat).\n", appVersion)
		return
	}
	http.SetCookie(w, &http.Cookie{Name: "cv_win", Value: s.token, Path: "/", HttpOnly: true, SameSite: http.SameSiteStrictMode})
	page, err := fs.ReadFile(webFS, "web/index.html")
	if err != nil {
		http.Error(w, "ui missing", 500)
		return
	}
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	html := strings.Replace(string(page), "CVWIN_TOKEN_PLACEHOLDER", s.token, 1)
	_, _ = w.Write([]byte(html))
}

func (s *server) serveAppIcon(w http.ResponseWriter, r *http.Request) {
	switch r.URL.Path {
	case "/favicon.ico":
		b, err := fs.ReadFile(webFS, "web/favicon.ico")
		if err != nil {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "image/x-icon")
		w.Header().Set("Cache-Control", "no-cache")
		_, _ = w.Write(b)
	case "/icon-192.png", "/icon-512.png":
		b, err := fs.ReadFile(webFS, "web"+r.URL.Path)
		if err != nil {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "image/png")
		w.Header().Set("Cache-Control", "no-cache")
		_, _ = w.Write(b)
	case "/manifest.json":
		w.Header().Set("Content-Type", "application/manifest+json")
		w.Header().Set("Cache-Control", "no-cache")
		_, _ = w.Write([]byte(`{"name":"CallVarsAI214","short_name":"CallVarsAI214","start_url":"/","display":"standalone","theme_color":"#0B1020","background_color":"#0B1020","icons":[{"src":"/icon-192.png","sizes":"192x192","type":"image/png"},{"src":"/icon-512.png","sizes":"512x512","type":"image/png"},{"src":"/favicon.ico","sizes":"256x256","type":"image/x-icon"}]}`))
	}
}

func (s *server) handleSession(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Cache-Control", "no-store")
	writeJSON(w, 200, map[string]any{"ok": true, "token": s.token, "version": appVersion})
}

func (s *server) handleHeartbeat(w http.ResponseWriter, r *http.Request) {
	life.beat()
	w.Header().Set("Cache-Control", "no-store")
	writeJSON(w, 200, map[string]any{"ok": true})
}

func (s *server) handleClosing(w http.ResponseWriter, r *http.Request) {
	life.markClosed()
	writeJSON(w, 200, map[string]any{"ok": true})
}

func (s *server) authCookieOrHeader(h http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if s.tokenOK(r.Header.Get("X-CV-Token")) {
			h(w, r)
			return
		}
		if c, err := r.Cookie("cv_win"); err == nil && s.tokenOK(c.Value) {
			h(w, r)
			return
		}
		http.Error(w, "unauthorized", http.StatusUnauthorized)
	}
}
