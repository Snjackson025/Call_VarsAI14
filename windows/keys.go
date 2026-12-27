package main

// CallVarsAI214 Windows v4.9.34 - zero-hassle key loading.
// Discovers keys already on this PC (Workspace keys-backup.json, Workspace .env,
// Windows environment variables) and parses bulk key files (Android/iPhone
// CallVars backups, .env files, KEY=VALUE or "Service: key" text).
// Key values are only ever returned to the local token-protected UI; never logged.

import (
	"archive/zip"
	"bytes"
	"encoding/json"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"strings"
)

// canonical CallVars key id <- accepted names (lower-case, non-alphanumerics removed)
var keyAliases = map[string]string{}

func reg(id string, names ...string) {
	keyAliases[normName(id)] = id
	for _, n := range names {
		keyAliases[normName(n)] = id
	}
}

func normName(s string) string {
	var b strings.Builder
	for _, r := range strings.ToLower(s) {
		if (r >= 'a' && r <= 'z') || (r >= '0' && r <= '9') {
			b.WriteRune(r)
		}
	}
	return b.String()
}

func init() {
	reg("openai", "OPENAI_API_KEY", "openai_key", "openai api key", "openai key", "chatgpt")
	reg("anthropic", "ANTHROPIC_API_KEY", "anthropic_key", "claude", "claude api key", "anthropic api key")
	reg("gemini", "GEMINI_API_KEY", "GOOGLE_API_KEY", "gemini_key", "google gemini", "gemini api key")
	reg("xai", "XAI_API_KEY", "GROK_API_KEY", "xai_key", "grok", "xai api key", "grok api key")
	reg("groq", "GROQ_API_KEY", "groq_key", "groq api key")
	reg("elevenlabs", "ELEVENLABS_API_KEY", "ELEVEN_API_KEY", "XI_API_KEY", "elevenlabs_key", "eleven labs", "elevenlabs api key")
	reg("replicate", "REPLICATE_API_TOKEN", "REPLICATE_API_KEY", "replicate_token", "replicate api token")
	reg("openrouter", "OPENROUTER_API_KEY", "openrouter_key", "openrouter api key")
	reg("deepseek", "DEEPSEEK_API_KEY", "deepseek_key", "deepseek api key")
	reg("perplexity", "PERPLEXITY_API_KEY", "PPLX_API_KEY", "perplexity_key")
	reg("github", "GITHUB_TOKEN", "GH_TOKEN", "GITHUB_PAT", "github_token", "github token", "github pat")
	reg("cloudflare", "CLOUDFLARE_API_TOKEN", "CLOUDFLARE_API_KEY", "CF_API_TOKEN", "cloudflare_token", "cloudflare api token")
	reg("cloudflare_account", "CLOUDFLARE_ACCOUNT_ID", "CF_ACCOUNT_ID", "cloudflare account id")
	reg("porkbun_key", "PORKBUN_API_KEY", "porkbun api key")
	reg("porkbun_secret", "PORKBUN_SECRET_KEY", "PORKBUN_SECRET_API_KEY", "porkbun secret", "porkbun secret key")
	reg("cloudinary_cloud", "CLOUDINARY_CLOUD_NAME", "cloudinary cloud name")
	reg("cloudinary_preset", "CLOUDINARY_UPLOAD_PRESET", "CLOUDINARY_PRESET", "cloudinary upload preset")
	reg("stripe", "STRIPE_API_KEY", "STRIPE_SECRET_KEY", "stripe_key", "stripe secret key")
	reg("resend", "RESEND_API_KEY", "resend_key", "resend api key")
	reg("sendgrid", "SENDGRID_API_KEY", "sendgrid_key", "sendgrid api key")
	reg("hubspot", "HUBSPOT_ACCESS_TOKEN", "HUBSPOT_API_KEY", "HUBSPOT_TOKEN", "hubspot token")
	reg("salesforce_url", "SALESFORCE_URL", "SALESFORCE_INSTANCE_URL", "salesforce instance url")
	reg("salesforce_token", "SALESFORCE_ACCESS_TOKEN", "SALESFORCE_TOKEN", "salesforce access token")
	reg("twilio_sid", "TWILIO_ACCOUNT_SID", "TWILIO_SID", "twilio account sid")
	reg("twilio_token", "TWILIO_AUTH_TOKEN", "twilio auth token")
	reg("twilio_from", "TWILIO_PHONE_NUMBER", "TWILIO_FROM", "twilio phone number")
	reg("vapi", "VAPI_API_KEY", "VAPI_KEY", "vapi api key")
	reg("vapi_phone", "VAPI_PHONE_NUMBER_ID", "VAPI_PHONE_ID")
	reg("vapi_assistant", "VAPI_ASSISTANT_ID")
	reg("mercury", "MERCURY_API_TOKEN", "MERCURY_API_KEY", "mercury token")
	reg("plaid_client", "PLAID_CLIENT_ID")
	reg("plaid_secret", "PLAID_SECRET")
	reg("plaid_token", "PLAID_ACCESS_TOKEN")
	reg("n8n_url", "N8N_URL")
	reg("n8n_api_key", "N8N_API_KEY")
	reg("windy_api_key", "WINDY_API_KEY", "WINDY_WEBCAMS_API_KEY")
	reg("callvars_backend_url", "CALLVARS_BACKEND_URL")
	reg("callvars_backend_token", "CALLVARS_BACKEND_TOKEN")
	reg("kalshi_key_id", "KALSHI_KEY_ID", "KALSHI_API_KEY_ID", "KALSHI_ACCESS_KEY", "kalshi key id")
	reg("kalshi_private_key_pem", "KALSHI_PRIVATE_KEY_PEM", "KALSHI_PRIVATE_KEY", "kalshi private key", "kalshi private key pem")
	reg("odds_api_key", "ODDS_API_KEY", "THE_ODDS_API_KEY", "THERUNDOWN_API_KEY", "RUNDOWN_API_KEY", "therundown", "the odds api", "odds api key", "betmgm odds key")
}

// envNames lists the Windows environment variables checked on startup.
var envNames = []string{
	"OPENAI_API_KEY", "ANTHROPIC_API_KEY", "GEMINI_API_KEY", "GOOGLE_API_KEY", "XAI_API_KEY", "GROQ_API_KEY",
	"ELEVENLABS_API_KEY", "REPLICATE_API_TOKEN", "OPENROUTER_API_KEY", "DEEPSEEK_API_KEY", "PERPLEXITY_API_KEY",
	"GITHUB_TOKEN", "GH_TOKEN", "KALSHI_KEY_ID", "KALSHI_PRIVATE_KEY_PEM", "KALSHI_PRIVATE_KEY", "ODDS_API_KEY",
	"THE_ODDS_API_KEY", "THERUNDOWN_API_KEY", "CLOUDFLARE_API_TOKEN", "CLOUDFLARE_ACCOUNT_ID", "PORKBUN_API_KEY",
	"PORKBUN_SECRET_KEY", "STRIPE_API_KEY", "STRIPE_SECRET_KEY", "TWILIO_ACCOUNT_SID", "TWILIO_AUTH_TOKEN",
	"TWILIO_PHONE_NUMBER", "CLOUDINARY_CLOUD_NAME", "CLOUDINARY_UPLOAD_PRESET", "RESEND_API_KEY", "SENDGRID_API_KEY",
	"HUBSPOT_ACCESS_TOKEN", "SALESFORCE_URL", "SALESFORCE_ACCESS_TOKEN", "VAPI_API_KEY", "MERCURY_API_TOKEN",
	"PLAID_CLIENT_ID", "PLAID_SECRET", "PLAID_ACCESS_TOKEN", "N8N_URL", "N8N_API_KEY", "WINDY_API_KEY",
	"CALLVARS_BACKEND_URL", "CALLVARS_BACKEND_TOKEN",
}

func cleanValue(v string) string {
	v = strings.TrimSpace(v)
	v = strings.TrimSuffix(v, ",")
	v = strings.TrimSpace(v)
	if len(v) >= 2 {
		if (v[0] == '"' && v[len(v)-1] == '"') || (v[0] == '\'' && v[len(v)-1] == '\'') {
			v = v[1 : len(v)-1]
		}
	}
	v = strings.ReplaceAll(v, "\\n", "\n")
	return strings.TrimSpace(v)
}

var pemRe = regexp.MustCompile("(?s)-----BEGIN ([A-Z0-9 ]*PRIVATE KEY)-----.*?-----END [A-Z0-9 ]*PRIVATE KEY-----")

// detectByValue guesses the provider from a bare key's prefix.
func detectByValue(v string) string {
	switch {
	case strings.HasPrefix(v, "-----BEGIN") && strings.Contains(v, "PRIVATE KEY"):
		return "kalshi_private_key_pem"
	case strings.HasPrefix(v, "sk-ant-"):
		return "anthropic"
	case strings.HasPrefix(v, "sk-or-"):
		return "openrouter"
	case strings.HasPrefix(v, "sk-proj-"), strings.HasPrefix(v, "sk-svcacct-"):
		return "openai"
	case strings.HasPrefix(v, "sk_live_"), strings.HasPrefix(v, "sk_test_"), strings.HasPrefix(v, "rk_live_"), strings.HasPrefix(v, "rk_test_"):
		return "stripe"
	case strings.HasPrefix(v, "xai-"), strings.HasPrefix(v, "grok_"):
		return "xai"
	case strings.HasPrefix(v, "hf_"):
		return "huggingface"
	case strings.HasPrefix(v, "fw_"):
		return "fireworks"
	case strings.HasPrefix(v, "pat-"):
		return "hubspot"
	case strings.HasPrefix(v, "sk_") && len(v) >= 20:
		return "elevenlabs"
	case strings.HasPrefix(v, "gsk_"):
		return "groq"
	case strings.HasPrefix(v, "r8_"):
		return "replicate"
	case strings.HasPrefix(v, "ghp_"), strings.HasPrefix(v, "github_pat_"), strings.HasPrefix(v, "gho_"):
		return "github"
	case strings.HasPrefix(v, "AIza"):
		return "gemini"
	case strings.HasPrefix(v, "re_"):
		return "resend"
	case strings.HasPrefix(v, "SG."):
		return "sendgrid"
	case strings.HasPrefix(v, "pplx-"):
		return "perplexity"
	case strings.HasPrefix(v, "xoxb-"), strings.HasPrefix(v, "xoxp-"):
		return ""
	}
	return ""
}

func lookupName(name string) string {
	n := normName(name)
	if id, ok := keyAliases[n]; ok {
		return id
	}
	// tolerate suffixes like "openaiapikeyhere" -> no; try trimming common words
	for _, suf := range []string{"apikey", "key", "token", "secret"} {
		if strings.HasSuffix(n, suf) {
			if id, ok := keyAliases[strings.TrimSuffix(n, suf)]; ok {
				return id
			}
		}
	}
	return ""
}

// parseKeysText maps any supported text (JSON backup, .env, KEY=VALUE, "Service: key", bare keys) to key ids.
func parseKeysText(text string) map[string]string {
	out := map[string]string{}
	text = strings.TrimPrefix(text, "\ufeff")
	t := strings.TrimSpace(text)
	if t == "" {
		return out
	}
	if t[0] == '{' || t[0] == '[' {
		var j any
		if json.Unmarshal([]byte(t), &j) == nil {
			walkJSON(j, "", out)
			if len(out) > 0 {
				return out
			}
		}
	}
	parseLines(text, out)
	return out
}

func put(out map[string]string, id, v string) {
	v = cleanValue(v)
	if id == "" || v == "" || len(v) > 20000 {
		return
	}
	// v4.9.34: if a key's prefix unmistakably belongs to another provider (e.g. grok_ in openai),
	// route it to its real provider instead of polluting the wrong slot.
	if det := detectByValue(v); det != "" && det != id && id != "litellm" && id != "apimart" {
		id = det
	}
	if _, exists := out[id]; !exists {
		out[id] = v
	}
}

func walkJSON(j any, name string, out map[string]string) {
	switch x := j.(type) {
	case map[string]any:
		// Android SharedPreferences-style entry {"t":"str","v":"..."}
		if v, ok := x["v"].(string); ok && len(x) <= 3 {
			if id := lookupName(name); id != "" {
				put(out, id, v)
			}
			return
		}
		for k, v := range x {
			walkJSON(v, k, out)
		}
	case []any:
		for _, v := range x {
			walkJSON(v, name, out)
		}
	case string:
		if id := lookupName(name); id != "" {
			put(out, id, x)
			return
		}
		// nested JSON stored as a string (e.g. localStorage "cv_v424_keys")
		s := strings.TrimSpace(x)
		if strings.HasPrefix(s, "{") {
			var inner any
			if json.Unmarshal([]byte(s), &inner) == nil {
				walkJSON(inner, "", out)
				return
			}
		}
		n := normName(name)
		if n == "key" && strings.HasPrefix(s, "sk-") {
			put(out, "openai", s)
		} else if n == "gh" {
			put(out, "github", s)
		} else if (n == "localstorage" || n == "text" || n == "content") && strings.Contains(s, "=") {
			parseLines(s, out)
		}
	}
}

var kvRe = regexp.MustCompile(`^\s*(?:export\s+)?["']?([A-Za-z][A-Za-z0-9_ .\-/()]{0,60}?)["']?\s*(=|:)\s*(.*)$`)

func parseLines(text string, out map[string]string) {
	lines := strings.Split(strings.ReplaceAll(text, "\r\n", "\n"), "\n")
	for i := 0; i < len(lines); i++ {
		line := lines[i]
		trim := strings.TrimSpace(line)
		if trim == "" || strings.HasPrefix(trim, "#") || strings.HasPrefix(trim, "//") {
			continue
		}
		if strings.HasPrefix(trim, "-----BEGIN") && strings.Contains(trim, "PRIVATE KEY") {
			var b strings.Builder
			b.WriteString(trim)
			for i+1 < len(lines) {
				i++
				b.WriteString("\n")
				b.WriteString(strings.TrimSpace(lines[i]))
				if strings.HasPrefix(strings.TrimSpace(lines[i]), "-----END") {
					break
				}
			}
			put(out, "kalshi_private_key_pem", b.String())
			continue
		}
		if m := kvRe.FindStringSubmatch(line); m != nil {
			name, val := m[1], strings.TrimSpace(m[3])
			id := lookupName(name)
			if strings.HasPrefix(val, "-----BEGIN") {
				var b strings.Builder
				b.WriteString(val)
				for i+1 < len(lines) {
					i++
					b.WriteString("\n")
					b.WriteString(strings.TrimSpace(lines[i]))
					if strings.HasPrefix(strings.TrimSpace(lines[i]), "-----END") {
						break
					}
				}
				val = strings.Trim(b.String(), "\"'")
				if id == "" {
					id = "kalshi_private_key_pem"
				}
			} else if (strings.HasPrefix(val, "\"") && !strings.HasSuffix(val, "\"")) || (strings.HasPrefix(val, "'") && !strings.HasSuffix(val, "'")) {
				q := val[:1]
				for i+1 < len(lines) {
					i++
					val += "\n" + strings.TrimSpace(lines[i])
					if strings.HasSuffix(strings.TrimSpace(lines[i]), q) {
						break
					}
				}
			}
			if id == "" {
				id = detectByValue(cleanValue(val))
			}
			if id != "" {
				put(out, id, val)
			}
			continue
		}
		// bare key on its own line, or "Service   key"
		if fields := strings.Fields(trim); len(fields) >= 2 {
			last := fields[len(fields)-1]
			if id := lookupName(strings.Join(fields[:len(fields)-1], " ")); id != "" {
				put(out, id, last)
				continue
			}
		}
		if id := detectByValue(trim); id != "" {
			put(out, id, trim)
		}
	}
}

// parseKeysBytes handles text or a .zip backup (scans text entries inside).
func parseKeysBytes(b []byte) map[string]string {
	if len(b) > 3 && b[0] == 'P' && b[1] == 'K' {
		out := map[string]string{}
		zr, err := zip.NewReader(bytes.NewReader(b), int64(len(b)))
		if err != nil {
			return out
		}
		for _, f := range zr.File {
			if f.UncompressedSize64 > 8<<20 {
				continue
			}
			rc, err := f.Open()
			if err != nil {
				continue
			}
			data, _ := io.ReadAll(io.LimitReader(rc, 8<<20))
			rc.Close()
			for k, v := range parseKeysText(string(data)) {
				put(out, k, v)
			}
		}
		return out
	}
	return parseKeysText(string(b))
}

type autoKeysResult struct {
	Keys    map[string]string `json:"keys"`
	Sources map[string]string `json:"sources"`
	Counts  map[string]int    `json:"counts"`
}

func (s *server) discoverAutoKeys() autoKeysResult {
	res := autoKeysResult{Keys: map[string]string{}, Sources: map[string]string{}, Counts: map[string]int{}}
	add := func(src string, m map[string]string) {
		for k, v := range m {
			if v == "" {
				continue
			}
			if _, ok := res.Keys[k]; ok {
				continue
			}
			res.Keys[k] = v
			res.Sources[k] = src
			res.Counts[src]++
		}
	}
	if b, err := os.ReadFile(filepath.Join(s.ws, "keys-backup.json")); err == nil {
		add("Workspace keys-backup.json", parseKeysBytes(b))
	}
	if b, err := os.ReadFile(filepath.Join(s.ws, ".env")); err == nil {
		add("Workspace .env", parseKeysText(string(b)))
	}
	env := map[string]string{}
	for _, n := range envNames {
		if v := strings.TrimSpace(os.Getenv(n)); v != "" {
			if id := lookupName(n); id != "" {
				put(env, id, v)
			}
		}
	}
	add("Windows environment", env)
	return res
}

func (s *server) handleAutoKeys(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Cache-Control", "no-store")
	writeJSON(w, 200, s.discoverAutoKeys())
}

// POST text or file bytes -> {"keys": {...}}
func (s *server) handleParseKeys(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "POST", 405)
		return
	}
	b, err := io.ReadAll(io.LimitReader(r.Body, 32<<20))
	if err != nil {
		http.Error(w, "read error", 400)
		return
	}
	w.Header().Set("Cache-Control", "no-store")
	writeJSON(w, 200, map[string]any{"keys": parseKeysBytes(b)})
}

func (s *server) keysBackupPath() string { return filepath.Join(s.ws, "keys-backup.json") }

// GET returns the saved backup; POST {"keys":{...}} merges into keys-backup.json.
func (s *server) handleKeysBackup(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Cache-Control", "no-store")
	switch r.Method {
	case http.MethodGet:
		b, err := os.ReadFile(s.keysBackupPath())
		if err != nil {
			writeJSON(w, 200, map[string]any{"keys": map[string]string{}})
			return
		}
		writeJSON(w, 200, map[string]any{"keys": parseKeysBytes(b)})
	case http.MethodPost:
		var in struct {
			Keys map[string]string `json:"keys"`
		}
		if err := json.NewDecoder(io.LimitReader(r.Body, 4<<20)).Decode(&in); err != nil {
			http.Error(w, "bad json", 400)
			return
		}
		cur := map[string]string{}
		if b, err := os.ReadFile(s.keysBackupPath()); err == nil {
			cur = parseKeysBytes(b)
		}
		for k, v := range in.Keys {
			if strings.TrimSpace(v) != "" {
				cur[k] = strings.TrimSpace(v)
			}
		}
		data, _ := json.MarshalIndent(map[string]any{"app": "CallVarsAI214 Windows", "version": appVersion, "keys": cur}, "", "  ")
		tmp := s.keysBackupPath() + ".tmp"
		if err := os.WriteFile(tmp, data, 0o600); err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		if err := os.Rename(tmp, s.keysBackupPath()); err != nil {
			http.Error(w, err.Error(), 500)
			return
		}
		writeJSON(w, 200, map[string]any{"ok": true, "count": len(cur)})
	default:
		http.Error(w, "GET or POST", 405)
	}
}
