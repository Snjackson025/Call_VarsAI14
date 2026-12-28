package main

import (
	"bytes"
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func setup(t *testing.T) (*httptest.Server, *server, string) {
	ws := t.TempDir()
	s := newServer("test-token-123", ws, 0)
	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		// emulate the host check by rewriting Host to the expected loopback host
		r.Host = fmt.Sprintf("127.0.0.1:%d", s.port)
		s.ServeHTTP(w, r)
	}))
	t.Cleanup(ts.Close)
	return ts, s, ws
}

func do(t *testing.T, ts *httptest.Server, method, path, token string, body io.Reader, hdr map[string]string) (*http.Response, []byte) {
	req, _ := http.NewRequest(method, ts.URL+path, body)
	if token != "" {
		req.Header.Set("X-CV-Token", token)
	}
	for k, v := range hdr {
		req.Header.Set(k, v)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	b, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	return resp, b
}

func TestTokenRequired(t *testing.T) {
	ts, _, _ := setup(t)
	for _, p := range []string{"/api/win/exec", "/api/win/sysinfo", "/api/win/files", "/api/win/proxy", "/api/win/state"} {
		m := "GET"
		if p == "/api/win/exec" || p == "/api/win/proxy" {
			m = "POST"
		}
		resp, _ := do(t, ts, m, p, "", nil, nil)
		if resp.StatusCode != 401 {
			t.Errorf("%s without token: got %d want 401", p, resp.StatusCode)
		}
		resp, _ = do(t, ts, m, p, "wrong", nil, nil)
		if resp.StatusCode != 401 {
			t.Errorf("%s wrong token: got %d want 401", p, resp.StatusCode)
		}
	}
	resp, _ := do(t, ts, "GET", "/", "", nil, nil)
	if resp.StatusCode != 401 {
		t.Errorf("index without token: %d", resp.StatusCode)
	}
	resp, b := do(t, ts, "GET", "/?t=test-token-123", "", nil, nil)
	if resp.StatusCode != 200 || !strings.Contains(string(b), "<title>CallVarsAI214 Windows v4.9.35</title>") {
		t.Errorf("index with token failed: %d", resp.StatusCode)
	}
	if !strings.Contains(string(b), `window.__CV_WIN_TOKEN__="test-token-123"`) {
		t.Errorf("token not injected into UI")
	}
	if strings.Contains(string(b), "CVWIN_TOKEN_PLACEHOLDER") {
		t.Errorf("placeholder left in UI")
	}
}

func TestHostCheck(t *testing.T) {
	s := newServer("tok", t.TempDir(), 21400)
	req := httptest.NewRequest("GET", "http://evil.example:21400/?t=tok", nil)
	req.Host = "evil.example:21400"
	rec := httptest.NewRecorder()
	s.ServeHTTP(rec, req)
	if rec.Code != 403 {
		t.Errorf("DNS rebinding host accepted: %d", rec.Code)
	}
	req = httptest.NewRequest("POST", "http://127.0.0.1:21400/api/win/exec", strings.NewReader("{}"))
	req.Host = "127.0.0.1:21400"
	req.Header.Set("Origin", "https://evil.example")
	req.Header.Set("X-CV-Token", "tok")
	rec = httptest.NewRecorder()
	s.ServeHTTP(rec, req)
	if rec.Code != 403 {
		t.Errorf("cross origin accepted: %d", rec.Code)
	}
}

func TestExec(t *testing.T) {
	ts, s, ws := setup(t)
	body, _ := json.Marshal(execReq{Command: "echo hello-windows && pwd"})
	resp, b := do(t, ts, "POST", "/api/win/exec", "test-token-123", bytes.NewReader(body), nil)
	if resp.StatusCode != 200 {
		t.Fatalf("exec status %d %s", resp.StatusCode, b)
	}
	var res map[string]any
	json.Unmarshal(b, &res)
	out := res["stdout"].(string)
	if !strings.Contains(out, "hello-windows") {
		t.Errorf("stdout %q", out)
	}
	real, _ := filepath.EvalSymlinks(ws)
	if !strings.Contains(out, real) && !strings.Contains(out, ws) {
		t.Errorf("command did not run in workspace: %q vs %q", out, ws)
	}
	if res["exitCode"].(float64) != 0 {
		t.Errorf("exit code %v", res["exitCode"])
	}
	_ = s
	body, _ = json.Marshal(execReq{Command: "exit 3"})
	_, b = do(t, ts, "POST", "/api/win/exec", "test-token-123", bytes.NewReader(body), nil)
	json.Unmarshal(b, &res)
	if res["exitCode"].(float64) != 3 {
		t.Errorf("expected exit 3, got %v", res["exitCode"])
	}
}

func TestSysinfo(t *testing.T) {
	ts, _, ws := setup(t)
	resp, b := do(t, ts, "GET", "/api/win/sysinfo", "test-token-123", nil, nil)
	if resp.StatusCode != 200 {
		t.Fatal(resp.StatusCode)
	}
	var m map[string]any
	json.Unmarshal(b, &m)
	for _, k := range []string{"os", "arch", "cpuCores", "hostname", "memTotalBytes", "diskTotalBytes", "workspace", "version"} {
		if _, ok := m[k]; !ok {
			t.Errorf("sysinfo missing %s", k)
		}
	}
	if m["workspace"] != ws || m["version"] != "4.9.35" {
		t.Errorf("sysinfo %v", m)
	}
	if m["cpuCores"].(float64) < 1 || m["memTotalBytes"].(float64) <= 0 {
		t.Errorf("sysinfo values %v", m)
	}
}

func TestFilesUnlimitedChunked(t *testing.T) {
	ts, _, ws := setup(t)
	const size = 12<<20 + 12345 // > 12 MB, no size refusal
	data := make([]byte, size)
	rand.Read(data)
	want := sha256.Sum256(data)
	// write in 3 chunks
	chunk := 4 << 20
	for off := 0; off < size; off += chunk {
		end := off + chunk
		if end > size {
			end = size
		}
		resp, b := do(t, ts, "POST", fmt.Sprintf("/api/win/files?op=write&offset=%d&path=workspace/big.bin", off), "test-token-123", bytes.NewReader(data[off:end]), nil)
		if resp.StatusCode != 200 {
			t.Fatalf("write %d: %d %s", off, resp.StatusCode, b)
		}
	}
	st, _ := os.Stat(filepath.Join(ws, "workspace", "big.bin"))
	if st.Size() != size {
		t.Fatalf("disk size %d want %d", st.Size(), size)
	}
	// read back in 1 MiB chunks
	var got bytes.Buffer
	for off := 0; off < size; off += 1 << 20 {
		resp, b := do(t, ts, "GET", fmt.Sprintf("/api/win/files?op=read&offset=%d&limit=%d&path=workspace/big.bin", off, 1<<20), "test-token-123", nil, nil)
		if resp.StatusCode != 200 {
			t.Fatalf("read %d", resp.StatusCode)
		}
		if resp.Header.Get("X-CV-Size") != fmt.Sprint(size) {
			t.Fatalf("size header %s", resp.Header.Get("X-CV-Size"))
		}
		got.Write(b)
	}
	if sha256.Sum256(got.Bytes()) != want {
		t.Errorf("chunked read mismatch (%d bytes)", got.Len())
	}
	// whole-file read
	resp, b := do(t, ts, "GET", "/api/win/files?op=read&path=workspace/big.bin", "test-token-123", nil, nil)
	if resp.StatusCode != 200 || len(b) != size {
		t.Errorf("whole read %d len %d", resp.StatusCode, len(b))
	}
	resp, b = do(t, ts, "GET", "/api/win/files?op=list&path=workspace", "test-token-123", nil, nil)
	if !strings.Contains(string(b), "big.bin") {
		t.Errorf("list %s", b)
	}
	// traversal refused
	resp, _ = do(t, ts, "GET", "/api/win/files?op=read&path="+url.QueryEscape("../../etc/passwd"), "test-token-123", nil, nil)
	if resp.StatusCode != 400 {
		t.Errorf("traversal not refused: %d", resp.StatusCode)
	}
	resp, _ = do(t, ts, "GET", "/api/win/files?op=read&path="+url.QueryEscape("..\\..\\windows\\win.ini"), "test-token-123", nil, nil)
	if resp.StatusCode != 400 {
		t.Errorf("windows traversal not refused: %d", resp.StatusCode)
	}
}

func TestStateAndBlobBackup(t *testing.T) {
	ts, _, _ := setup(t)
	resp, b := do(t, ts, "GET", "/api/win/state", "test-token-123", nil, nil)
	if resp.StatusCode != 200 || strings.TrimSpace(string(b)) != "{}" {
		t.Errorf("empty state %d %s", resp.StatusCode, b)
	}
	do(t, ts, "POST", "/api/win/state", "test-token-123", strings.NewReader(`{"localStorage":{"cv_name":"\"Emma\""}}`), nil)
	_, b = do(t, ts, "GET", "/api/win/state", "test-token-123", nil, nil)
	if !strings.Contains(string(b), "cv_name") {
		t.Errorf("state not saved: %s", b)
	}
	big := make([]byte, 5<<20)
	rand.Read(big)
	do(t, ts, "POST", "/api/win/blob?key=ws_1", "test-token-123", bytes.NewReader(big), map[string]string{"X-CV-Type": "image/png"})
	resp, b = do(t, ts, "GET", "/api/win/blob?key=ws_1", "test-token-123", nil, nil)
	if resp.StatusCode != 200 || !bytes.Equal(b, big) || resp.Header.Get("X-CV-Type") != "image/png" {
		t.Errorf("blob roundtrip failed %d %d", resp.StatusCode, len(b))
	}
	_, b = do(t, ts, "GET", "/api/win/blob?op=list", "test-token-123", nil, nil)
	if !strings.Contains(string(b), "ws_1") {
		t.Errorf("blob list %s", b)
	}
}

func TestProxySSRF(t *testing.T) {
	ts, _, _ := setup(t)
	blocked := []string{"http://127.0.0.1/", "http://localhost:8080/", "http://169.254.169.254/latest/meta-data/", "http://10.0.0.1/",
		"http://192.168.1.1/", "http://172.16.0.5/", "http://[::1]/", "http://0.0.0.0/", "http://100.64.0.1/", "file:///etc/passwd", "ftp://example.com/", "http://metadata.google.internal/"}
	for _, u := range blocked {
		body, _ := json.Marshal(proxyReq{URL: u})
		resp, b := do(t, ts, "POST", "/api/win/proxy", "test-token-123", bytes.NewReader(body), nil)
		if resp.StatusCode != 403 {
			t.Errorf("proxy %s: got %d want 403 (%s)", u, resp.StatusCode, b)
		}
	}
	for _, ip := range []string{"8.8.8.8", "1.1.1.1", "2606:4700:4700::1111"} {
		if blockedIP(net.ParseIP(ip)) {
			t.Errorf("public IP %s blocked", ip)
		}
	}
}

func TestProxyPublicHTTPS(t *testing.T) {
	ts, _, _ := setup(t)
	body, _ := json.Marshal(proxyReq{URL: "https://export.arxiv.org/api/query?search_query=all:EUV+lithography&max_results=1"})
	resp, b := do(t, ts, "POST", "/api/win/proxy", "test-token-123", bytes.NewReader(body), nil)
	if resp.StatusCode != 200 {
		if os.Getenv("CV_OFFLINE") == "1" {
			t.Skip("offline")
		}
		t.Fatalf("public https proxy status %d: %s", resp.StatusCode, b[:min(len(b), 300)])
	}
	if resp.Header.Get("X-CV-Proxy-Status") != "200" || !strings.Contains(string(b), "<feed") {
		t.Errorf("unexpected arxiv response: %s", b[:min(len(b), 300)])
	}
}

func TestPortFallback(t *testing.T) {
	ln1, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer ln1.Close()
	busy := ln1.Addr().(*net.TCPAddr).Port
	ln2, err := listenPref(busy)
	if err != nil {
		t.Fatal(err)
	}
	defer ln2.Close()
	if ln2.Addr().(*net.TCPAddr).Port == busy {
		t.Errorf("fallback used busy port")
	}
	if h, _, _ := net.SplitHostPort(ln2.Addr().String()); h != "127.0.0.1" {
		t.Errorf("not loopback: %s", h)
	}
	_ = hex.EncodeToString
}
