package main

import (
	"encoding/json"
	"os"
	"strings"
	"testing"
	"time"
)

func TestPingAndQuit(t *testing.T) {
	ts, _, _ := setup(t)
	resp, b := do(t, ts, "GET", "/api/win/ping", "", nil, nil)
	if resp.StatusCode != 200 || !strings.Contains(string(b), "ok") {
		t.Fatalf("ping = %d %s", resp.StatusCode, b)
	}
	resp, _ = do(t, ts, "POST", "/api/win/quit", "", nil, nil)
	if resp.StatusCode != 401 {
		t.Fatalf("quit without token = %d", resp.StatusCode)
	}
	resp, b = do(t, ts, "POST", "/api/win/quit", "test-token-123", nil, nil)
	if resp.StatusCode != 200 {
		t.Fatalf("quit = %d %s", resp.StatusCode, b)
	}
	select {
	case <-quitCh:
	case <-time.After(2 * time.Second):
		t.Fatal("quit did not signal shutdown")
	}
}

func TestProxyUpstreamFailureIsJSON502(t *testing.T) {
	ts, _, _ := setup(t)
	payload, _ := json.Marshal(map[string]any{
		"url": "https://no-such-callvars-engine.invalid/v1/chat/completions", "method": "POST",
	})
	resp, b := do(t, ts, "POST", "/api/win/proxy", "test-token-123", strings.NewReader(string(payload)), nil)
	if resp.StatusCode != 502 {
		t.Fatalf("status %d %s", resp.StatusCode, b)
	}
	var j map[string]any
	if err := json.Unmarshal(b, &j); err != nil || j["error"] == nil {
		t.Fatalf("expected json error, got %s", b)
	}
}

func TestServerDoesNotDependOnHeartbeat(t *testing.T) {
	b, err := os.ReadFile("main.go")
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(b), "keepServingAfterEarlyExit()") {
		t.Fatal("heartbeat shutdown is still called")
	}
	if !strings.Contains(string(b), "<-quitCh") {
		t.Fatal("server does not wait for explicit quit")
	}
}
