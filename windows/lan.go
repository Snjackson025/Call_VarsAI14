package main

// CallVarsAI214 Windows v4.9.33 - opt-in "Sync Keys from Phone (Same Wi-Fi)".
// Starts a temporary listener on the LAN with a one-time 6-digit PIN page where
// the phone browser can paste or upload a keys file. Closes after one successful
// upload, after 10 minutes, or when stopped. The LAN listener never exposes the
// desktop app, its token, or any saved keys.

import (
	"crypto/rand"
	"crypto/subtle"
	"fmt"
	"html"
	"io"
	"math/big"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
)

type lanSync struct {
	mu       sync.Mutex
	srv      *http.Server
	pin      string
	url      string
	expires  time.Time
	received map[string]string
	attempts int
	done     bool
}

func lanIP() string {
	ifaces, _ := net.Interfaces()
	var fallback string
	for _, ifc := range ifaces {
		if ifc.Flags&net.FlagUp == 0 || ifc.Flags&net.FlagLoopback != 0 {
			continue
		}
		addrs, _ := ifc.Addrs()
		for _, a := range addrs {
			ipn, ok := a.(*net.IPNet)
			if !ok {
				continue
			}
			ip := ipn.IP.To4()
			if ip == nil || ip.IsLoopback() || ip.IsLinkLocalUnicast() {
				continue
			}
			if ip.IsPrivate() {
				return ip.String()
			}
			if fallback == "" {
				fallback = ip.String()
			}
		}
	}
	if fallback != "" {
		return fallback
	}
	return "127.0.0.1"
}

func newPIN() string {
	n, err := rand.Int(rand.Reader, big.NewInt(1000000))
	if err != nil {
		return "000000"
	}
	return fmt.Sprintf("%06d", n.Int64())
}

func (s *server) stopLanLocked() {
	if s.lan.srv != nil {
		_ = s.lan.srv.Close()
		s.lan.srv = nil
	}
}

func (s *server) handleLanStart(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "POST", 405)
		return
	}
	s.lan.mu.Lock()
	defer s.lan.mu.Unlock()
	s.stopLanLocked()
	ln, err := net.Listen("tcp", "0.0.0.0:0")
	if err != nil {
		http.Error(w, "could not open LAN port", 500)
		return
	}
	port := ln.Addr().(*net.TCPAddr).Port
	s.lan.pin = newPIN()
	s.lan.url = fmt.Sprintf("http://%s:%d/", lanIP(), port)
	s.lan.expires = time.Now().Add(10 * time.Minute)
	s.lan.received = nil
	s.lan.attempts = 0
	s.lan.done = false
	mux := http.NewServeMux()
	mux.HandleFunc("/", s.lanPage)
	mux.HandleFunc("/upload", s.lanUpload)
	srv := &http.Server{Handler: mux, ReadHeaderTimeout: 10 * time.Second}
	s.lan.srv = srv
	go func() { _ = srv.Serve(ln) }()
	go func(mine *http.Server) {
		time.Sleep(10 * time.Minute)
		s.lan.mu.Lock()
		if s.lan.srv == mine {
			s.stopLanLocked()
		}
		s.lan.mu.Unlock()
	}(srv)
	writeJSON(w, 200, map[string]any{"url": s.lan.url, "pin": s.lan.pin, "expiresInSec": 600})
}

func (s *server) handleLanStatus(w http.ResponseWriter, r *http.Request) {
	s.lan.mu.Lock()
	defer s.lan.mu.Unlock()
	active := s.lan.srv != nil
	resp := map[string]any{"active": active, "done": s.lan.done, "url": s.lan.url}
	if s.lan.received != nil {
		resp["keys"] = s.lan.received
		s.lan.received = nil // deliver once
	}
	w.Header().Set("Cache-Control", "no-store")
	writeJSON(w, 200, resp)
}

func (s *server) handleLanStop(w http.ResponseWriter, r *http.Request) {
	s.lan.mu.Lock()
	s.stopLanLocked()
	s.lan.pin = ""
	s.lan.mu.Unlock()
	writeJSON(w, 200, map[string]any{"ok": true})
}

const lanStyle = "<style>body{margin:0;background:#0B1020;color:#F8FAFC;font:19px 'Segoe UI',Roboto,sans-serif;padding:18px}h1{color:#FDE047;font-size:26px}label{display:block;margin:14px 0 6px;font-weight:700;color:#38BDF8}input,textarea{width:100%;box-sizing:border-box;font-size:20px;padding:12px;background:#000;color:#fff;border:3px solid #22D3EE;border-radius:10px}textarea{min-height:180px}button{width:100%;margin-top:16px;font-size:21px;font-weight:700;padding:16px;border:0;border-radius:12px;background:#15803D;color:#fff}.msg{background:#162033;border:2px solid #38BDF8;border-radius:12px;padding:14px;margin-top:14px}</style>"

func (s *server) lanPage(w http.ResponseWriter, r *http.Request) {
	if r.URL.Path != "/" {
		http.NotFound(w, r)
		return
	}
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	fmt.Fprint(w, "<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>CallVarsAI214 - Send Keys to Windows</title>"+lanStyle+"</head><body>"+
		"<h1>&#128241; Send your keys to CallVarsAI214 on Windows</h1>"+
		"<p>Type the 6-digit PIN shown on your Windows PC, then paste your keys or pick your keys file. One upload, then this page closes.</p>"+
		"<form method='post' action='/upload' enctype='multipart/form-data'>"+
		"<label for='pin'>PIN from the Windows screen</label><input id='pin' name='pin' inputmode='numeric' pattern='[0-9]{6}' maxlength='6' autocomplete='off' required>"+
		"<label for='text'>Paste all keys (one per line, KEY=VALUE or Service: key)</label><textarea id='text' name='text' autocapitalize='off' spellcheck='false'></textarea>"+
		"<label for='file'>Or pick a keys file (.json backup, .env, .txt, .zip)</label><input id='file' name='file' type='file'>"+
		"<button type='submit'>&#128273; Send Keys to Windows</button></form></body></html>")
}

func lanMsg(w http.ResponseWriter, code int, msg string) {
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.WriteHeader(code)
	fmt.Fprint(w, "<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>CallVarsAI214</title>"+lanStyle+"</head><body><h1>CallVarsAI214</h1><div class='msg'>"+html.EscapeString(msg)+"</div></body></html>")
}

func (s *server) lanUpload(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "POST", 405)
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, 32<<20)
	if err := r.ParseMultipartForm(8 << 20); err != nil {
		_ = r.ParseForm()
	}
	pin := strings.TrimSpace(r.FormValue("pin"))
	s.lan.mu.Lock()
	ok := s.lan.pin != "" && subtle.ConstantTimeCompare([]byte(pin), []byte(s.lan.pin)) == 1 && time.Now().Before(s.lan.expires)
	if !ok {
		s.lan.attempts++
		tooMany := s.lan.attempts >= 8
		if tooMany {
			s.stopLanLocked()
			s.lan.pin = ""
		}
		s.lan.mu.Unlock()
		if tooMany {
			lanMsg(w, 403, "Too many wrong PINs. The sync was closed. Start it again on the Windows PC.")
		} else {
			lanMsg(w, 403, "Wrong PIN. Check the 6-digit PIN on the Windows screen and go back to try again.")
		}
		return
	}
	s.lan.mu.Unlock()

	found := map[string]string{}
	if f, _, err := r.FormFile("file"); err == nil {
		b, _ := io.ReadAll(io.LimitReader(f, 32<<20))
		f.Close()
		for k, v := range parseKeysBytes(b) {
			found[k] = v
		}
	}
	for k, v := range parseKeysText(r.FormValue("text")) {
		if _, exists := found[k]; !exists {
			found[k] = v
		}
	}
	if len(found) == 0 {
		lanMsg(w, 400, "No keys were recognized. Paste lines like OPENAI_API_KEY=... or pick your keys file, then try again.")
		return
	}
	s.lan.mu.Lock()
	s.lan.received = found
	s.lan.done = true
	s.lan.pin = ""
	srv := s.lan.srv
	s.lan.srv = nil
	s.lan.mu.Unlock()
	lanMsg(w, 200, fmt.Sprintf("Sent %d key(s) to CallVarsAI214 on your Windows PC. This page is now closed; you can close this tab.", len(found)))
	if srv != nil {
		go func() { time.Sleep(1500 * time.Millisecond); _ = srv.Close() }()
	}
}
