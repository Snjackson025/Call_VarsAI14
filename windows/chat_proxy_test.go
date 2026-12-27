package main

import (
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestProxyForwardsMockChatAnd401(t *testing.T) {
	t.Setenv("CALLVARS_PROXY_ALLOW_LOOPBACK", "1")
	mock := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		auth := r.Header.Get("Authorization")
		if auth != "Bearer good-key" {
			w.WriteHeader(401)
			_, _ = w.Write([]byte(`{"error":{"message":"Incorrect API key provided"}}`))
			return
		}
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{"choices":[{"message":{"role":"assistant","content":"Hello from mock"}}]}`))
	}))
	defer mock.Close()

	ts, _, _ := setup(t)
	call := func(key string) (*http.Response, []byte) {
		payload, _ := json.Marshal(map[string]any{
			"url": mock.URL + "/v1/chat/completions", "method": "POST",
			"headers":    map[string]string{"Authorization": "Bearer " + key, "Content-Type": "application/json"},
			"bodyBase64": "e30=",
		})
		return do(t, ts, "POST", "/api/win/proxy", "test-token-123", strings.NewReader(string(payload)), nil)
	}
	resp, body := call("good-key")
	if resp.StatusCode != 200 || resp.Header.Get("X-CV-Proxy-Status") != "200" || !strings.Contains(string(body), "Hello from mock") {
		t.Fatalf("good key: %d %s %s", resp.StatusCode, resp.Header.Get("X-CV-Proxy-Status"), body)
	}
	resp, body = call("bad-key")
	if resp.Header.Get("X-CV-Proxy-Status") != "401" || !strings.Contains(string(body), "Incorrect API key") {
		t.Fatalf("bad key: %d %s %s", resp.StatusCode, resp.Header.Get("X-CV-Proxy-Status"), body)
	}
	_ = io.Discard
}
