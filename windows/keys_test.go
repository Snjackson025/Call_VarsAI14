package main

import (
	"bytes"
	"encoding/json"
	"io"
	"mime/multipart"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestParseEnvAndText(t *testing.T) {
	env := "# comment\nexport OPENAI_API_KEY=\"test-openai-value\"\nANTHROPIC_API_KEY=test-ant\nELEVENLABS_API_KEY='test-eleven'\n" +
		"KALSHI_KEY_ID=11111111-2222-3333-4444-555555555555\n" +
		"KALSHI_PRIVATE_KEY_PEM=\"-----BEGIN PRIVATE KEY-----\nQUJD\n-----END PRIVATE KEY-----\"\n" +
		"THERUNDOWN_API_KEY=test-rundown\nUNKNOWN_THING=zzz\n"
	got := parseKeysText(env)
	want := map[string]string{"openai": "test-openai-value", "anthropic": "test-ant", "elevenlabs": "test-eleven",
		"kalshi_key_id": "11111111-2222-3333-4444-555555555555", "odds_api_key": "test-rundown"}
	for k, v := range want {
		if got[k] != v {
			t.Errorf("%s = %q want %q", k, got[k], v)
		}
	}
	if !strings.Contains(got["kalshi_private_key_pem"], "BEGIN PRIVATE KEY") || !strings.Contains(got["kalshi_private_key_pem"], "END PRIVATE KEY") {
		t.Errorf("pem not parsed: %q", got["kalshi_private_key_pem"])
	}
	if _, ok := got["unknownthing"]; ok {
		t.Errorf("unknown key should be ignored")
	}
	txt := "OpenAI: sk-proj-abcdefghijklmnopqrstuvwxyz\nGitHub token: ghp_abcdefghijklmnopqrstuvwxyz\nElevenLabs sk_abcdef1234567890abcdef\nre_abcdefghijklmnopqrstuvwx\n"
	got = parseKeysText(txt)
	if got["openai"] != "sk-proj-abcdefghijklmnopqrstuvwxyz" || got["github"] != "ghp_abcdefghijklmnopqrstuvwxyz" || got["resend"] != "re_abcdefghijklmnopqrstuvwx" {
		t.Errorf("service lines: %v", keysOf(got))
	}
}

func keysOf(m map[string]string) []string {
	var o []string
	for k := range m {
		o = append(o, k)
	}
	return o
}

func TestParseBackupJSON(t *testing.T) {
	backup := `{"app": "CallVarsAI214", "localStorage": {"cv_v424_keys": "{\"elevenlabs\": \"el-1\", \"kalshi_key_id\": \"kid-1\", \"odds_api_key\": \"odds-1\"}", "cv_cfg": "{\"key\": \"sk-proj-fromcfg\", \"gemini\": \"gem-1\", \"gh\": \"ghp_fromcfg\"}"}}`
	got := parseKeysText(backup)
	for k, v := range map[string]string{"elevenlabs": "el-1", "kalshi_key_id": "kid-1", "odds_api_key": "odds-1", "openai": "sk-proj-fromcfg", "gemini": "gem-1", "github": "ghp_fromcfg"} {
		if got[k] != v {
			t.Errorf("%s = %q want %q (have %v)", k, got[k], v, keysOf(got))
		}
	}
	android := `{"secure":{"OPENAI_API_KEY":{"t":"str","v":"oa-2"},"kalshi_private_key_pem":{"t":"str","v":"pem-2"}},"plain":{"theme":{"t":"str","v":"dark"}}}`
	got = parseKeysText(android)
	if got["openai"] != "oa-2" || got["kalshi_private_key_pem"] != "pem-2" {
		t.Errorf("android style: %v", keysOf(got))
	}
	flat := `{"keys":{"GROQ_API_KEY":"gsk_x","replicate_token":"r8_y"}}`
	got = parseKeysText(flat)
	if got["groq"] != "gsk_x" || got["replicate"] != "r8_y" {
		t.Errorf("flat: %v", keysOf(got))
	}
}

func TestAutoKeyDiscovery(t *testing.T) {
	ws := t.TempDir()
	os.WriteFile(filepath.Join(ws, "keys-backup.json"), []byte(`{"keys":{"openai":"backup-openai","stripe":"backup-stripe"}}`), 0o600)
	os.WriteFile(filepath.Join(ws, ".env"), []byte("OPENAI_API_KEY=envfile-openai\nGROQ_API_KEY=envfile-groq\n"), 0o600)
	t.Setenv("OPENAI_API_KEY", "environ-openai")
	t.Setenv("ELEVENLABS_API_KEY", "environ-eleven")
	t.Setenv("KALSHI_KEY_ID", "environ-kalshi")
	s := newServer("tok", ws, 0)
	res := s.discoverAutoKeys()
	if res.Keys["openai"] != "backup-openai" {
		t.Errorf("backup should win for openai, got source %s", res.Sources["openai"])
	}
	if res.Keys["groq"] != "envfile-groq" || res.Keys["elevenlabs"] != "environ-eleven" || res.Keys["kalshi_key_id"] != "environ-kalshi" || res.Keys["stripe"] != "backup-stripe" {
		t.Errorf("discovery mismatch: %v", res.Sources)
	}
	if len(res.Keys) != 5 {
		t.Errorf("want 5 keys, got %d %v", len(res.Keys), res.Sources)
	}
}

func TestKeyEndpointsAuthAndBackup(t *testing.T) {
	ts, s, ws := setup(t)
	resp, _ := do(t, ts, "GET", "/api/win/auto-keys", "", nil, nil)
	if resp.StatusCode != 401 {
		t.Fatalf("auto-keys without token = %d", resp.StatusCode)
	}
	body := `{"keys":{"openai":"saved-openai"}}`
	resp, _ = do(t, ts, "POST", "/api/win/keys-backup", "test-token-123", strings.NewReader(body), nil)
	if resp.StatusCode != 200 {
		t.Fatalf("backup post = %d", resp.StatusCode)
	}
	if _, err := os.Stat(filepath.Join(ws, "keys-backup.json")); err != nil {
		t.Fatal("keys-backup.json not written")
	}
	resp, b := do(t, ts, "GET", "/api/win/auto-keys", "test-token-123", nil, nil)
	var res autoKeysResult
	json.Unmarshal(b, &res)
	if res.Keys["openai"] != "saved-openai" {
		t.Errorf("auto-keys did not read backup: %v", res.Sources)
	}
	resp, b = do(t, ts, "POST", "/api/win/parse-keys", "test-token-123", strings.NewReader("XAI_API_KEY=xai-abc\n"), nil)
	if !strings.Contains(string(b), "xai-abc") {
		t.Errorf("parse-keys: %s", b)
	}
	_ = s
}

func TestLanSyncPINAndOneShot(t *testing.T) {
	ts, _, _ := setup(t)
	resp, _ := do(t, ts, "POST", "/api/win/lan-sync/start", "", nil, nil)
	if resp.StatusCode != 401 {
		t.Fatalf("lan start without token = %d", resp.StatusCode)
	}
	resp, b := do(t, ts, "POST", "/api/win/lan-sync/start", "test-token-123", nil, nil)
	var st struct{ URL, Pin string }
	json.Unmarshal(b, &st)
	if len(st.Pin) != 6 || st.URL == "" {
		t.Fatalf("bad start: %s", b)
	}
	u, _ := url.Parse(st.URL)
	base := "http://127.0.0.1:" + u.Port()
	page, err := http.Get(base + "/")
	if err != nil {
		t.Fatal(err)
	}
	pb, _ := io.ReadAll(page.Body)
	if !strings.Contains(string(pb), "PIN") || strings.Contains(string(pb), st.Pin) {
		t.Errorf("lan page missing form or leaking pin")
	}
	post := func(pin, text string) int {
		var buf bytes.Buffer
		mw := multipart.NewWriter(&buf)
		mw.WriteField("pin", pin)
		mw.WriteField("text", text)
		mw.Close()
		r, err := http.Post(base+"/upload", mw.FormDataContentType(), &buf)
		if err != nil {
			return -1
		}
		io.Copy(io.Discard, r.Body)
		return r.StatusCode
	}
	wrong := "000000"
	if wrong == st.Pin {
		wrong = "111111"
	}
	if c := post(wrong, "OPENAI_API_KEY=x"); c != 403 {
		t.Errorf("wrong pin = %d", c)
	}
	if c := post(st.Pin, "OPENAI_API_KEY=lan-openai\nELEVENLABS_API_KEY=lan-eleven"); c != 200 {
		t.Errorf("upload = %d", c)
	}
	_, b = do(t, ts, "GET", "/api/win/lan-sync/status", "test-token-123", nil, nil)
	var status struct {
		Done bool
		Keys map[string]string
	}
	json.Unmarshal(b, &status)
	if !status.Done || status.Keys["openai"] != "lan-openai" || status.Keys["elevenlabs"] != "lan-eleven" {
		t.Errorf("status: %s", b)
	}
}

func TestKeyMismatchRoutesToRealProvider(t *testing.T) {
	if got := detectByValue("grok_1234567890abcdefaf91"); got != "xai" {
		t.Fatalf("detectByValue(grok_) = %q want xai", got)
	}
	// A backup where OpenAI accidentally held a grok_ key should route to xai, not openai.
	got := parseKeysText(`{"keys":{"openai":"grok_1234567890abcdefaf91","replicate_token":"r8_1234567890abcdefghij"}}`)
	if got["openai"] != "" {
		t.Fatalf("openai should not receive grok_ key, got %q", got["openai"])
	}
	if got["xai"] != "grok_1234567890abcdefaf91" {
		t.Fatalf("xai should receive grok_ key, got %q", got["xai"])
	}
	if got["replicate"] != "r8_1234567890abcdefghij" {
		t.Fatalf("replicate = %q", got["replicate"])
	}
}
