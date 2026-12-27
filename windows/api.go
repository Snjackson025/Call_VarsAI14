package main

import (
	"bytes"
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"sort"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"
)

const (
	execTimeout   = 30 * time.Second
	chunkSize     = 1 << 20 // 1 MiB streaming chunks
	maxExecOutput = 64 << 20
)

// ---------------- exec ----------------

type execReq struct {
	Shell   string `json:"shell"`
	Command string `json:"command"`
}

type capBuf struct {
	b   bytes.Buffer
	max int
	cut bool
}

func (c *capBuf) Write(p []byte) (int, error) {
	if c.b.Len()+len(p) > c.max {
		room := c.max - c.b.Len()
		if room > 0 {
			c.b.Write(p[:room])
		}
		c.cut = true
		return len(p), nil
	}
	return c.b.Write(p)
}

func (s *server) handleExec(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "POST only", http.StatusMethodNotAllowed)
		return
	}
	var req execReq
	if err := json.NewDecoder(io.LimitReader(r.Body, 4<<20)).Decode(&req); err != nil {
		http.Error(w, "bad json", http.StatusBadRequest)
		return
	}
	if strings.TrimSpace(req.Command) == "" {
		http.Error(w, "empty command", http.StatusBadRequest)
		return
	}
	ctx, cancel := context.WithTimeout(r.Context(), execTimeout)
	defer cancel()
	var cmd *exec.Cmd
	shellName := strings.ToLower(req.Shell)
	if runtime.GOOS == "windows" {
		if shellName == "powershell" || shellName == "pwsh" {
			cmd = exec.CommandContext(ctx, "powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", "[Console]::OutputEncoding=[Text.Encoding]::UTF8; "+req.Command)
		} else {
			shellName = "cmd"
			cmd = exec.CommandContext(ctx, "cmd.exe", "/d", "/s", "/c", "chcp 65001>nul & "+req.Command)
		}
	} else {
		// Linux/macOS build used for development and tests.
		shellName = "sh"
		cmd = exec.CommandContext(ctx, "/bin/sh", "-c", req.Command)
	}
	cmd.Dir = s.ws
	out := &capBuf{max: maxExecOutput}
	errb := &capBuf{max: maxExecOutput}
	cmd.Stdout = out
	cmd.Stderr = errb
	start := time.Now()
	err := cmd.Run()
	code := 0
	timedOut := ctx.Err() == context.DeadlineExceeded
	if err != nil {
		code = -1
		var ee *exec.ExitError
		if errors.As(err, &ee) {
			code = ee.ExitCode()
		}
	}
	stdout := out.b.String()
	stderr := errb.b.String()
	if !utf8.ValidString(stdout) {
		stdout = strings.ToValidUTF8(stdout, "?")
	}
	if !utf8.ValidString(stderr) {
		stderr = strings.ToValidUTF8(stderr, "?")
	}
	writeJSON(w, 200, map[string]any{
		"shell": shellName, "exitCode": code, "stdout": stdout, "stderr": stderr,
		"timedOut": timedOut, "truncated": out.cut || errb.cut, "ms": time.Since(start).Milliseconds(),
		"cwd": s.ws,
	})
}

func writeJSON(w http.ResponseWriter, code int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(code)
	_ = json.NewEncoder(w).Encode(v)
}

// ---------------- files ----------------

// safePath resolves a workspace-relative path and refuses escapes.
func (s *server) safePath(rel string) (string, error) {
	rel = strings.ReplaceAll(rel, "\\", "/")
	rel = strings.TrimPrefix(rel, "/")
	if strings.ContainsRune(rel, 0) {
		return "", errors.New("bad path")
	}
	clean := filepath.Clean(filepath.Join(s.ws, filepath.FromSlash(rel)))
	base := filepath.Clean(s.ws)
	if clean != base && !strings.HasPrefix(clean, base+string(os.PathSeparator)) {
		return "", errors.New("path outside workspace")
	}
	return clean, nil
}

type fileEntry struct {
	Name  string `json:"name"`
	Path  string `json:"path"`
	Dir   bool   `json:"dir"`
	Size  int64  `json:"size"`
	Mtime int64  `json:"mtime"`
}

func (s *server) handleFiles(w http.ResponseWriter, r *http.Request) {
	q := r.URL.Query()
	op := q.Get("op")
	if op == "" {
		if r.Method == http.MethodPost || r.Method == http.MethodPut {
			op = "write"
		} else {
			op = "read"
		}
	}
	p, err := s.safePath(q.Get("path"))
	if err != nil {
		http.Error(w, err.Error(), http.StatusBadRequest)
		return
	}
	switch op {
	case "list":
		if q.Get("path") == "" {
			p = s.ws
		}
		entries, err := os.ReadDir(p)
		if err != nil {
			if os.IsNotExist(err) {
				writeJSON(w, 200, map[string]any{"files": []fileEntry{}, "workspace": s.ws})
				return
			}
			http.Error(w, err.Error(), 500)
			return
		}
		list := []fileEntry{}
		for _, e := range entries {
			info, err := e.Info()
			if err != nil {
				continue
			}
			rel, _ := filepath.Rel(s.ws, filepath.Join(p, e.Name()))
			list = append(list, fileEntry{Name: e.Name(), Path: filepath.ToSlash(rel), Dir: e.IsDir(), Size: info.Size(), Mtime: info.ModTime().UnixMilli()})
		}
		sort.Slice(list, func(i, j int) bool { return list[i].Name < list[j].Name })
		writeJSON(w, 200, map[string]any{"files": list, "workspace": s.ws})
	case "stat":
		info, err := os.Stat(p)
		if err != nil {
			http.NotFound(w, r)
			return
		}
		writeJSON(w, 200, fileEntry{Name: info.Name(), Size: info.Size(), Dir: info.IsDir(), Mtime: info.ModTime().UnixMilli()})
	case "read":
		f, err := os.Open(p)
		if err != nil {
			http.NotFound(w, r)
			return
		}
		defer f.Close()
		info, err := f.Stat()
		if err != nil || info.IsDir() {
			http.Error(w, "not a file", 400)
			return
		}
		size := info.Size()
		offset, _ := strconv.ParseInt(q.Get("offset"), 10, 64)
		if offset < 0 {
			offset = 0
		}
		limit, _ := strconv.ParseInt(q.Get("limit"), 10, 64)
		w.Header().Set("X-CV-Size", strconv.FormatInt(size, 10))
		w.Header().Set("X-CV-Offset", strconv.FormatInt(offset, 10))
		w.Header().Set("Content-Type", "application/octet-stream")
		if _, err := f.Seek(offset, io.SeekStart); err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		// Stream in chunks; limit<=0 means the rest of the file (any size).
		var src io.Reader = f
		if limit > 0 {
			src = io.LimitReader(f, limit)
		}
		buf := make([]byte, chunkSize)
		_, _ = io.CopyBuffer(w, src, buf)
	case "write", "append":
		if r.Method != http.MethodPost && r.Method != http.MethodPut {
			http.Error(w, "POST only", 405)
			return
		}
		if err := os.MkdirAll(filepath.Dir(p), 0o755); err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		offsetStr := q.Get("offset")
		var f *os.File
		if op == "append" {
			f, err = os.OpenFile(p, os.O_CREATE|os.O_WRONLY|os.O_APPEND, 0o644)
		} else if offsetStr != "" && offsetStr != "0" {
			f, err = os.OpenFile(p, os.O_CREATE|os.O_WRONLY, 0o644)
			if err == nil {
				off, _ := strconv.ParseInt(offsetStr, 10, 64)
				_, err = f.Seek(off, io.SeekStart)
			}
		} else {
			f, err = os.OpenFile(p, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o644)
		}
		if err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		n, err := io.CopyBuffer(f, r.Body, make([]byte, chunkSize))
		cerr := f.Close()
		if err == nil {
			err = cerr
		}
		if err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		info, _ := os.Stat(p)
		var size int64
		if info != nil {
			size = info.Size()
		}
		writeJSON(w, 200, map[string]any{"ok": true, "written": n, "size": size})
	case "delete":
		if r.Method != http.MethodPost && r.Method != http.MethodDelete {
			http.Error(w, "POST only", 405)
			return
		}
		if p == filepath.Clean(s.ws) {
			http.Error(w, "refusing to delete workspace root", 400)
			return
		}
		if err := os.RemoveAll(p); err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
	case "mkdir":
		if err := os.MkdirAll(p, 0o755); err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
	default:
		http.Error(w, "unknown op", 400)
	}
}

// ---------------- persistent state (localStorage + IndexedDB backup) ----------------

func (s *server) stateDir() string { return filepath.Join(s.ws, ".callvars-state") }

func (s *server) handleState(w http.ResponseWriter, r *http.Request) {
	p := filepath.Join(s.stateDir(), "localstorage.json")
	switch r.Method {
	case http.MethodGet:
		b, err := os.ReadFile(p)
		if err != nil {
			writeJSON(w, 200, map[string]any{})
			return
		}
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		_, _ = w.Write(b)
	case http.MethodPost:
		if err := os.MkdirAll(s.stateDir(), 0o700); err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		tmp := p + ".tmp"
		f, err := os.OpenFile(tmp, os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0o600)
		if err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		_, err = io.Copy(f, r.Body)
		_ = f.Close()
		if err == nil {
			err = os.Rename(tmp, p)
		}
		if err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
	default:
		http.Error(w, "GET or POST", 405)
	}
}

func blobFile(dir, key string) string {
	return filepath.Join(dir, "idb", base64.RawURLEncoding.EncodeToString([]byte(key)))
}

func (s *server) handleBlob(w http.ResponseWriter, r *http.Request) {
	q := r.URL.Query()
	dir := s.stateDir()
	if q.Get("op") == "list" {
		entries, _ := os.ReadDir(filepath.Join(dir, "idb"))
		keys := []string{}
		for _, e := range entries {
			if b, err := base64.RawURLEncoding.DecodeString(e.Name()); err == nil {
				keys = append(keys, string(b))
			}
		}
		writeJSON(w, 200, map[string]any{"keys": keys})
		return
	}
	key := q.Get("key")
	if key == "" {
		http.Error(w, "missing key", 400)
		return
	}
	p := blobFile(dir, key)
	switch r.Method {
	case http.MethodGet:
		f, err := os.Open(p)
		if err != nil {
			http.NotFound(w, r)
			return
		}
		defer f.Close()
		meta, _ := os.ReadFile(p + ".type")
		w.Header().Set("Content-Type", "application/octet-stream")
		w.Header().Set("X-CV-Type", strings.TrimSpace(string(meta)))
		_, _ = io.CopyBuffer(w, f, make([]byte, chunkSize))
	case http.MethodPost, http.MethodPut:
		if err := os.MkdirAll(filepath.Dir(p), 0o700); err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		f, err := os.OpenFile(p+".tmp", os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0o600)
		if err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		_, err = io.CopyBuffer(f, r.Body, make([]byte, chunkSize))
		_ = f.Close()
		if err == nil {
			err = os.Rename(p+".tmp", p)
		}
		if err == nil {
			_ = os.WriteFile(p+".type", []byte(r.Header.Get("X-CV-Type")), 0o600)
		}
		if err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true})
	case http.MethodDelete:
		_ = os.Remove(p)
		_ = os.Remove(p + ".type")
		writeJSON(w, 200, map[string]any{"ok": true})
	default:
		http.Error(w, "bad method", 405)
	}
}

// ---------------- CORS-free proxy with SSRF protection ----------------

func blockedIP(ip net.IP) bool {
	if ip == nil {
		return true
	}
	if os.Getenv("CALLVARS_PROXY_ALLOW_LOOPBACK") == "1" && ip.IsLoopback() {
		return false
	}
	if ip.IsLoopback() || ip.IsPrivate() || ip.IsLinkLocalUnicast() || ip.IsLinkLocalMulticast() ||
		ip.IsMulticast() || ip.IsUnspecified() || ip.IsInterfaceLocalMulticast() {
		return true
	}
	if v4 := ip.To4(); v4 != nil {
		// CGNAT 100.64.0.0/10
		if v4[0] == 100 && v4[1] >= 64 && v4[1] <= 127 {
			return true
		}
		if v4[0] == 0 || v4[0] >= 240 {
			return true
		}
	}
	return false
}

func checkProxyURL(u *url.URL) error {
	if u.Scheme != "http" && u.Scheme != "https" {
		return errors.New("only http and https URLs are allowed")
	}
	host := u.Hostname()
	if host == "" {
		return errors.New("missing host")
	}
	lh := strings.ToLower(host)
	if lh == "localhost" || strings.HasSuffix(lh, ".localhost") || strings.HasSuffix(lh, ".local") || lh == "metadata.google.internal" {
		return errors.New("blocked host")
	}
	if ip := net.ParseIP(host); ip != nil && blockedIP(ip) {
		return errors.New("blocked address (loopback/private/metadata)")
	}
	return nil
}

func newProxyClient() *http.Client {
	dialer := &net.Dialer{Timeout: 15 * time.Second}
	tr := &http.Transport{
		Proxy: http.ProxyFromEnvironment,
		DialContext: func(ctx context.Context, network, addr string) (net.Conn, error) {
			host, port, err := net.SplitHostPort(addr)
			if err != nil {
				return nil, err
			}
			ips, err := net.DefaultResolver.LookupIPAddr(ctx, host)
			if err != nil {
				return nil, err
			}
			for _, ip := range ips {
				if blockedIP(ip.IP) {
					return nil, fmt.Errorf("blocked address %s (loopback/private/metadata)", ip.IP)
				}
			}
			var last error
			for _, ip := range ips {
				c, err := dialer.DialContext(ctx, network, net.JoinHostPort(ip.IP.String(), port))
				if err == nil {
					return c, nil
				}
				last = err
			}
			if last == nil {
				last = errors.New("no address")
			}
			return nil, last
		},
		TLSHandshakeTimeout:   15 * time.Second,
		ResponseHeaderTimeout: 120 * time.Second,
	}
	return &http.Client{
		Transport: tr,
		Timeout:   5 * time.Minute,
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			if len(via) >= 8 {
				return errors.New("too many redirects")
			}
			return checkProxyURL(req.URL)
		},
	}
}

type proxyReq struct {
	URL     string            `json:"url"`
	Method  string            `json:"method"`
	Headers map[string]string `json:"headers"`
	Body    string            `json:"body"`
	BodyB64 string            `json:"bodyBase64"`
}

var hopHeaders = map[string]bool{"host": true, "connection": true, "content-length": true, "transfer-encoding": true,
	"upgrade": true, "keep-alive": true, "proxy-authorization": true, "proxy-connection": true, "origin": true, "referer": true,
	"cookie": true, "accept-encoding": true, "x-cv-token": true}

func (s *server) handleProxy(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "POST only", 405)
		return
	}
	var pr proxyReq
	if err := json.NewDecoder(r.Body).Decode(&pr); err != nil {
		http.Error(w, "bad json", 400)
		return
	}
	u, err := url.Parse(strings.TrimSpace(pr.URL))
	if err != nil {
		http.Error(w, "bad url", 400)
		return
	}
	if err := checkProxyURL(u); err != nil {
		writeJSON(w, http.StatusForbidden, map[string]any{"error": err.Error()})
		return
	}
	method := strings.ToUpper(pr.Method)
	if method == "" {
		method = "GET"
	}
	var body io.Reader
	if pr.BodyB64 != "" {
		b, err := base64.StdEncoding.DecodeString(pr.BodyB64)
		if err != nil {
			http.Error(w, "bad bodyBase64", 400)
			return
		}
		body = bytes.NewReader(b)
	} else if pr.Body != "" {
		body = strings.NewReader(pr.Body)
	}
	req, err := http.NewRequestWithContext(r.Context(), method, u.String(), body)
	if err != nil {
		http.Error(w, err.Error(), 400)
		return
	}
	req.Header.Set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) CallVarsAI214/"+appVersion)
	for k, v := range pr.Headers {
		if hopHeaders[strings.ToLower(k)] {
			continue
		}
		req.Header.Set(k, v)
	}
	resp, err := s.client.Do(req)
	if err != nil {
		msg := err.Error()
		code := http.StatusBadGateway
		if strings.Contains(msg, "blocked") {
			code = http.StatusForbidden
		}
		writeJSON(w, code, map[string]any{"error": msg})
		return
	}
	defer resp.Body.Close()
	for k, vs := range resp.Header {
		lk := strings.ToLower(k)
		if lk == "content-length" || lk == "transfer-encoding" || lk == "connection" || lk == "content-encoding" || lk == "set-cookie" {
			continue
		}
		for _, v := range vs {
			w.Header().Add(k, v)
		}
	}
	w.Header().Set("X-CV-Proxy-Status", strconv.Itoa(resp.StatusCode))
	w.Header().Set("X-CV-Proxy-Url", resp.Request.URL.String())
	w.WriteHeader(resp.StatusCode)
	_, _ = io.CopyBuffer(w, resp.Body, make([]byte, chunkSize))
}
