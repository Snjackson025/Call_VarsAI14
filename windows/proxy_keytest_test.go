package main

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
)

// v4.9.35: the Windows proxy must pass the provider's real status (e.g. OpenAI 401 for a bad key)
// back to the page, marked with X-CV-Proxy-Status, and must forward the credential header.
func TestProxyPassesProviderStatusAndAuthHeader(t *testing.T) {
	t.Setenv("CALLVARS_PROXY_ALLOW_LOOPBACK", "1")
	var gotAuth string
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotAuth = r.Header.Get("Authorization")
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusUnauthorized)
		_, _ = w.Write([]byte(`{"error":{"message":"Incorrect API key provided","code":"invalid_api_key"}}`))
	}))
	defer upstream.Close()

	s := newServer("tok", t.TempDir(), 21499)
	body, _ := json.Marshal(map[string]any{
		"url": upstream.URL + "/v1/models", "method": "GET",
		"headers": map[string]string{"authorization": "Bearer sk-proj-invalid"},
	})
	req := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:21499/api/win/proxy", bytes.NewReader(body))
	req.Host = "127.0.0.1:21499"
	req.Header.Set("X-CV-Token", "tok")
	rec := httptest.NewRecorder()
	s.ServeHTTP(rec, req)
	if rec.Code != http.StatusUnauthorized {
		t.Fatalf("proxy status = %d, want 401 (body %s)", rec.Code, rec.Body.String())
	}
	if rec.Header().Get("X-CV-Proxy-Status") != "401" {
		t.Fatalf("X-CV-Proxy-Status = %q, want 401", rec.Header().Get("X-CV-Proxy-Status"))
	}
	if gotAuth != "Bearer sk-proj-invalid" {
		t.Fatalf("upstream Authorization = %q", gotAuth)
	}
	if !strings.Contains(rec.Body.String(), "invalid_api_key") {
		t.Fatalf("provider body not passed through: %s", rec.Body.String())
	}
	_ = os.Getenv
}

func TestProxyRequiresToken(t *testing.T) {
	s := newServer("tok", t.TempDir(), 21499)
	req := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:21499/api/win/proxy", strings.NewReader("{}"))
	req.Host = "127.0.0.1:21499"
	rec := httptest.NewRecorder()
	s.ServeHTTP(rec, req)
	if rec.Code != http.StatusUnauthorized {
		t.Fatalf("proxy without token = %d, want 401", rec.Code)
	}
	if rec.Header().Get("X-CV-Proxy-Status") != "" {
		t.Fatalf("auth failure must not carry X-CV-Proxy-Status")
	}
}
