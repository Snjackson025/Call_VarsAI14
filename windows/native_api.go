package main

// Native helpers exposed to the UI: open links in the real default browser
// (no pop-up blocker, no iframe blocks) and read the Windows clipboard directly.

import (
	"encoding/json"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"time"
)

// validExternalURL allows only absolute http/https URLs without credentials.
func validExternalURL(raw string) (string, bool) {
	raw = strings.TrimSpace(raw)
	if raw == "" || len(raw) > 4096 || strings.ContainsAny(raw, "\r\n\x00") {
		return "", false
	}
	u, err := url.Parse(raw)
	if err != nil {
		return "", false
	}
	scheme := strings.ToLower(u.Scheme)
	if (scheme != "http" && scheme != "https") || u.Host == "" || u.User != nil {
		return "", false
	}
	return u.String(), true
}

func (s *server) handleOpenExternal(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "POST", 405)
		return
	}
	var in struct {
		URL string `json:"url"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 16<<10)).Decode(&in); err != nil {
		http.Error(w, "bad json", 400)
		return
	}
	u, ok := validExternalURL(in.URL)
	if !ok {
		writeJSON(w, 400, map[string]any{"ok": false, "error": "only http:// and https:// links can be opened"})
		return
	}
	if err := openExternal(u); err != nil {
		writeJSON(w, 500, map[string]any{"ok": false, "error": err.Error()})
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true})
}

// openExternal is replaceable in tests.
var openExternal = openExternalURL

func (s *server) handleClipboard(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, "GET", 405)
		return
	}
	text, err := readNativeClipboard()
	w.Header().Set("Cache-Control", "no-store")
	if err != nil {
		writeJSON(w, 200, map[string]any{"ok": false, "text": "", "error": err.Error()})
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true, "text": text})
}

// logLine appends a diagnostic line to the Workspace log (GUI builds have no console).
func logLine(ws, msg string) {
	f, err := os.OpenFile(filepath.Join(ws, "callvars-windows.log"), os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o600)
	if err != nil {
		return
	}
	defer f.Close()
	_, _ = f.WriteString(time.Now().Format(time.RFC3339) + " " + msg + "\n")
}
