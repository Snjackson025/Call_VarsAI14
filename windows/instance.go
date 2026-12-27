package main

import (
	"encoding/json"
	"fmt"
	"net/http"
	"os"
	"path/filepath"
	"sync"
	"time"
)

var (
	quitCh   = make(chan struct{})
	quitOnce sync.Once
)

func requestQuit() {
	quitOnce.Do(func() { close(quitCh) })
}

type serverState struct {
	Port  int    `json:"port"`
	Token string `json:"token"`
	PID   int    `json:"pid"`
}

func serverStatePath() string {
	base := os.Getenv("LOCALAPPDATA")
	if base == "" {
		base, _ = os.UserCacheDir()
	}
	if base == "" {
		base = os.TempDir()
	}
	dir := filepath.Join(base, "CallVarsAI214")
	_ = os.MkdirAll(dir, 0o755)
	return filepath.Join(dir, "server.json")
}

func writeServerState(port int, token string) {
	b, _ := json.Marshal(serverState{Port: port, Token: token, PID: os.Getpid()})
	_ = os.WriteFile(serverStatePath(), b, 0o600)
}

func removeServerState() {
	_ = os.Remove(serverStatePath())
}

func readServerState() (serverState, bool) {
	b, err := os.ReadFile(serverStatePath())
	if err != nil {
		return serverState{}, false
	}
	var st serverState
	if json.Unmarshal(b, &st) != nil || st.Port == 0 {
		return serverState{}, false
	}
	return st, true
}

func pingServer(port int) bool {
	client := &http.Client{Timeout: 1500 * time.Millisecond}
	resp, err := client.Get(fmt.Sprintf("http://127.0.0.1:%d/api/win/ping", port))
	if err != nil {
		return false
	}
	defer resp.Body.Close()
	return resp.StatusCode == 200
}

func askServerQuit(st serverState) {
	req, err := http.NewRequest(http.MethodPost, fmt.Sprintf("http://127.0.0.1:%d/api/win/quit", st.Port), nil)
	if err != nil {
		return
	}
	req.Header.Set("X-CV-Token", st.Token)
	client := &http.Client{Timeout: 2 * time.Second}
	resp, err := client.Do(req)
	if err == nil {
		resp.Body.Close()
	}
}

func (s *server) handlePing(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, 200, map[string]any{"ok": true, "version": appVersion})
}

func (s *server) handleQuit(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "POST", 405)
		return
	}
	writeJSON(w, 200, map[string]any{"ok": true})
	go func() {
		time.Sleep(200 * time.Millisecond)
		requestQuit()
	}()
}

// replacePreviousInstance asks a previous CallVarsAI214 server to quit, then
// stops any leftover CallVarsAI214 process so this newer exe can start.
func replacePreviousInstance() {
	if st, ok := readServerState(); ok && st.PID != os.Getpid() {
		if pingServer(st.Port) {
			startupLog("asking previous CallVarsAI214 server to quit")
			askServerQuit(st)
			deadline := time.Now().Add(4 * time.Second)
			for time.Now().Before(deadline) && pingServer(st.Port) {
				time.Sleep(150 * time.Millisecond)
			}
		}
	}
	stopOtherCallVarsProcesses()
}
