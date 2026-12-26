package main

import (
	"encoding/json"
	"os"
	"strings"
	"testing"
)

func TestExternalURLValidation(t *testing.T) {
	for _, ok := range []string{"https://platform.openai.com/api-keys", "http://example.com/x?y=1"} {
		if _, good := validExternalURL(ok); !good {
			t.Errorf("should allow %s", ok)
		}
	}
	for _, bad := range []string{"", "javascript:alert(1)", "file:///C:/Windows/notepad.exe", "ms-settings:", "ftp://example.com", "https://", "https://user:pw@example.com", "https://example.com/\r\nX: y", "cmd /c calc"} {
		if _, good := validExternalURL(bad); good {
			t.Errorf("should reject %q", bad)
		}
	}
}

func TestOpenExternalEndpoint(t *testing.T) {
	ts, _, _ := setup(t)
	var opened string
	old := openExternal
	openExternal = func(u string) error { opened = u; return nil }
	defer func() { openExternal = old }()
	resp, _ := do(t, ts, "POST", "/api/win/open-external", "", strings.NewReader("{\"url\":\"https://example.com\"}"), nil)
	if resp.StatusCode != 401 {
		t.Errorf("no token = %d", resp.StatusCode)
	}
	resp, b := do(t, ts, "POST", "/api/open-external", "test-token-123", strings.NewReader("{\"url\":\"https://platform.openai.com/api-keys\"}"), nil)
	if resp.StatusCode != 200 || opened != "https://platform.openai.com/api-keys" {
		t.Errorf("open = %d %s opened=%s", resp.StatusCode, b, opened)
	}
	opened = ""
	resp, _ = do(t, ts, "POST", "/api/win/open-external", "test-token-123", strings.NewReader("{\"url\":\"file:///C:/x.exe\"}"), nil)
	if resp.StatusCode != 400 || opened != "" {
		t.Errorf("file url should be refused: %d", resp.StatusCode)
	}
}

func TestClipboardEndpoint(t *testing.T) {
	ts, _, _ := setup(t)
	resp, _ := do(t, ts, "GET", "/api/win/clipboard", "", nil, nil)
	if resp.StatusCode != 401 {
		t.Errorf("no token = %d", resp.StatusCode)
	}
	resp, b := do(t, ts, "GET", "/api/clipboard", "test-token-123", nil, nil)
	var j map[string]any
	json.Unmarshal(b, &j)
	if resp.StatusCode != 200 || j["ok"] == nil {
		t.Errorf("clipboard = %d %s", resp.StatusCode, b)
	}
}

func TestPhoneSyncStartAliasAndLanIP(t *testing.T) {
	ts, _, _ := setup(t)
	resp, b := do(t, ts, "POST", "/api/phone-sync/start", "test-token-123", nil, nil)
	var st struct{ URL, Pin string }
	json.Unmarshal(b, &st)
	if resp.StatusCode != 200 || len(st.Pin) != 6 || !strings.HasPrefix(st.URL, "http://") {
		t.Errorf("phone-sync start = %d %s", resp.StatusCode, b)
	}
	do(t, ts, "POST", "/api/win/lan-sync/stop", "test-token-123", nil, nil)
	if ip := lanIP(); ip == "" {
		t.Errorf("lanIP empty")
	}
}

func TestIconResourceEmbedded(t *testing.T) {
	b, err := os.ReadFile("rsrc_windows_amd64.syso")
	if err != nil {
		t.Fatal(err)
	}
	if len(b) < 10000 {
		t.Errorf("icon resource too small: %d", len(b))
	}
	if !strings.Contains(string(b[:4096]), ".rsrc") {
		t.Errorf("no .rsrc section in syso")
	}
}
