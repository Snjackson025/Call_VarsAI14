package main

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

// v4.9.37: the Windows proxy must forward OpenAI's openai-organization / openai-project
// headers and the 429 insufficient_quota body, so the key test can show NO CREDIT and
// which organization the key bills to.
func TestProxyForwardsOpenAIBillingHeadersAndQuotaBody(t *testing.T) {
	t.Setenv("CALLVARS_PROXY_ALLOW_LOOPBACK", "1")
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		w.Header().Set("Openai-Organization", "user-test-org")
		w.Header().Set("Openai-Project", "proj_test123")
		if r.URL.Path == "/v1/models" {
			_, _ = w.Write([]byte(`{"data":[]}`))
			return
		}
		w.WriteHeader(http.StatusTooManyRequests)
		_, _ = w.Write([]byte(`{"error":{"message":"You have no credits remaining.","type":"insufficient_quota","code":"insufficient_quota"}}`))
	}))
	defer upstream.Close()

	s := newServer("tok", t.TempDir(), 21499)
	call := func(path, method string) *httptest.ResponseRecorder {
		body, _ := json.Marshal(map[string]any{
			"url": upstream.URL + path, "method": method,
			"headers": map[string]string{"authorization": "Bearer sk-proj-synthetic"},
		})
		req := httptest.NewRequest(http.MethodPost, "http://127.0.0.1:21499/api/win/proxy", bytes.NewReader(body))
		req.Host = "127.0.0.1:21499"
		req.Header.Set("X-CV-Token", "tok")
		rec := httptest.NewRecorder()
		s.ServeHTTP(rec, req)
		return rec
	}

	models := call("/v1/models", "GET")
	if models.Header().Get("Openai-Organization") != "user-test-org" || models.Header().Get("Openai-Project") != "proj_test123" {
		t.Fatalf("models headers not forwarded: org=%q project=%q", models.Header().Get("Openai-Organization"), models.Header().Get("Openai-Project"))
	}

	chat := call("/v1/chat/completions", "POST")
	if chat.Code != http.StatusTooManyRequests || chat.Header().Get("X-CV-Proxy-Status") != "429" {
		t.Fatalf("chat status = %d (%s), want 429", chat.Code, chat.Header().Get("X-CV-Proxy-Status"))
	}
	if chat.Header().Get("Openai-Organization") != "user-test-org" || chat.Header().Get("Openai-Project") != "proj_test123" {
		t.Fatalf("chat headers not forwarded: org=%q project=%q", chat.Header().Get("Openai-Organization"), chat.Header().Get("Openai-Project"))
	}
	if !strings.Contains(chat.Body.String(), "insufficient_quota") {
		t.Fatalf("quota body not passed through: %s", chat.Body.String())
	}
}
