package main

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
)

// v4.9.36 regression guard: passing 0 (NULL) to ntdll!RtlGetVersion causes an
// immediate unhandled STATUS_ACCESS_VIOLATION (0xC0000005) inside ntdll.dll on
// Windows, terminating the entire CallVarsAI214.exe process on the first
// /api/win/sysinfo request right after the window opens.
func TestSysinfoWindowsNeverCallsRtlGetVersionWithNull(t *testing.T) {
	b, err := os.ReadFile("sysinfo_windows.go")
	if err != nil {
		t.Fatalf("read sysinfo_windows.go: %v", err)
	}
	src := string(b)
	if strings.Contains(src, `NewProc("RtlGetVersion").Call(0)`) {
		t.Fatalf("sysinfo_windows.go must never call RtlGetVersion(0) (NULL pointer dereference on Windows)")
	}
	if !strings.Contains(src, "windows.RtlGetVersion()") {
		t.Fatalf("sysinfo_windows.go should use golang.org/x/sys/windows.RtlGetVersion()")
	}
}

func TestServerRecoversFromHandlerPanic(t *testing.T) {
	s := newServer("panic-tok", t.TempDir(), 21498)
	s.mux.HandleFunc("/api/win/test-panic", s.auth(func(w http.ResponseWriter, r *http.Request) {
		panic("boom")
	}))

	req := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:21498/api/win/test-panic", nil)
	req.Host = "127.0.0.1:21498"
	req.Header.Set("X-CV-Token", "panic-tok")
	rec := httptest.NewRecorder()
	s.ServeHTTP(rec, req)

	if rec.Code != http.StatusInternalServerError {
		t.Fatalf("status = %d, want 500", rec.Code)
	}

	// Server must still serve normal requests after recovering from a panic.
	pingReq := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:21498/api/win/ping", nil)
	pingReq.Host = "127.0.0.1:21498"
	pingRec := httptest.NewRecorder()
	s.ServeHTTP(pingRec, pingReq)
	if pingRec.Code != http.StatusOK {
		t.Fatalf("ping after panic status = %d, want 200", pingRec.Code)
	}
}

func TestSessionEndpointRefreshesTokenWithCookieAndRejectsUnauth(t *testing.T) {
	s := newServer("fresh-token-xyz", t.TempDir(), 21497)

	// Unauthenticated request must be rejected.
	unauthReq := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:21497/api/win/session", nil)
	unauthReq.Host = "127.0.0.1:21497"
	unauthRec := httptest.NewRecorder()
	s.ServeHTTP(unauthRec, unauthReq)
	if unauthRec.Code != http.StatusUnauthorized {
		t.Fatalf("unauth status = %d, want 401", unauthRec.Code)
	}

	// Valid cv_win HttpOnly cookie must refresh the token.
	cookieReq := httptest.NewRequest(http.MethodGet, "http://127.0.0.1:21497/api/win/session", nil)
	cookieReq.Host = "127.0.0.1:21497"
	cookieReq.AddCookie(&http.Cookie{Name: "cv_win", Value: "fresh-token-xyz"})
	cookieRec := httptest.NewRecorder()
	s.ServeHTTP(cookieRec, cookieReq)
	if cookieRec.Code != http.StatusOK {
		t.Fatalf("cookie status = %d, want 200", cookieRec.Code)
	}
	var out struct {
		OK      bool   `json:"ok"`
		Token   string `json:"token"`
		Version string `json:"version"`
	}
	if err := json.Unmarshal(cookieRec.Body.Bytes(), &out); err != nil {
		t.Fatalf("json: %v", err)
	}
	if !out.OK || out.Token != "fresh-token-xyz" || out.Version != appVersion {
		t.Fatalf("unexpected session payload: %+v", out)
	}
}
