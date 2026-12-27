package main

import (
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"sync"
	"time"
)

type windowLife struct {
	mu        sync.Mutex
	lastBeat  time.Time
	sawBeat   bool
	closed    bool
	startedAt time.Time
}

var life = &windowLife{startedAt: time.Now()}

func (l *windowLife) beat() {
	l.mu.Lock()
	l.lastBeat = time.Now()
	l.sawBeat = true
	l.closed = false // a reload can fire beforeunload, then the page starts beating again
	l.mu.Unlock()
}

func (l *windowLife) markClosed() {
	l.mu.Lock()
	l.closed = true
	l.mu.Unlock()
}

func (l *windowLife) snapshot() (saw bool, closed bool, idle time.Duration) {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.lastBeat.IsZero() {
		return l.sawBeat, l.closed, time.Since(l.startedAt)
	}
	return l.sawBeat, l.closed, time.Since(l.lastBeat)
}

func appProfileDir() string {
	base := os.Getenv("LOCALAPPDATA")
	if base == "" {
		base, _ = os.UserCacheDir()
	}
	if base == "" {
		base = os.TempDir()
	}
	dir := filepath.Join(base, "CallVarsAI214", "AppProfile")
	_ = os.MkdirAll(dir, 0o755)
	return dir
}

func browserCandidates() []string {
	var out []string
	if runtime.GOOS == "windows" {
		pf := os.Getenv("ProgramFiles")
		pfx86 := os.Getenv("ProgramFiles(x86)")
		local := os.Getenv("LOCALAPPDATA")
		for _, c := range []string{
			filepath.Join(pfx86, "Microsoft", "Edge", "Application", "msedge.exe"),
			filepath.Join(pf, "Microsoft", "Edge", "Application", "msedge.exe"),
			filepath.Join(local, "Microsoft", "Edge", "Application", "msedge.exe"),
			filepath.Join(pf, "Google", "Chrome", "Application", "chrome.exe"),
			filepath.Join(pfx86, "Google", "Chrome", "Application", "chrome.exe"),
			filepath.Join(local, "Google", "Chrome", "Application", "chrome.exe"),
		} {
			if c != "" && !filepath.IsAbs(c) {
				continue
			}
			if st, err := os.Stat(c); err == nil && !st.IsDir() {
				out = append(out, c)
			}
		}
		for _, name := range []string{"msedge", "chrome"} {
			if p, err := exec.LookPath(name); err == nil {
				out = append(out, p)
			}
		}
		return out
	}
	for _, name := range []string{"google-chrome", "chromium", "microsoft-edge"} {
		if p, err := exec.LookPath(name); err == nil {
			out = append(out, p)
		}
	}
	return out
}

func appArgs(url, profile string) []string {
	return []string{
		"--app=" + url,
		"--user-data-dir=" + profile,
		"--window-size=1280,820",
		"--no-first-run",
		"--no-default-browser-check",
		"--force-dark-mode",
		"--disable-features=msEdgeSidebarV2",
	}
}

// launchAppWindow starts a dedicated Edge/Chrome app window and waits for that
// process. waited is how long the process stayed alive. handedOff is true when
// no browser process could be waited on.
func launchAppWindow(url string) (waited time.Duration, handedOff bool, err error) {
	profile := appProfileDir()
	startupLog("app profile " + profile)
	for _, bin := range browserCandidates() {
		cmd := exec.Command(bin, appArgs(url, profile)...)
		hideChildWindow(cmd)
		start := time.Now()
		if err := cmd.Start(); err != nil {
			startupLog("could not start " + bin + ": " + err.Error())
			continue
		}
		startupLog("opened app window with " + bin)
		_ = cmd.Wait()
		return time.Since(start), false, nil
	}
	startupLog("no Edge or Chrome executable found; opening the default browser")
	if err := openExternalURL(url); err != nil {
		return 0, true, fmt.Errorf("could not open a browser window: %w", err)
	}
	return 0, true, nil
}

// keepServingAfterEarlyExit stays alive while the app window is still sending heartbeats.
// If the browser process returned in under 3 seconds it may have handed the window
// to another process, so the server must not stop yet.
func keepServingAfterEarlyExit() {
	startupLog("browser process ended; keeping the server alive while the window is open")
	deadline := time.Now().Add(45 * time.Second)
	var closedAt time.Time
	for {
		saw, closed, idle := life.snapshot()
		if closed {
			if closedAt.IsZero() {
				closedAt = time.Now()
			}
			// Give a reload time to start beating again before treating this as a real close.
			if time.Since(closedAt) >= 8*time.Second && (!saw || idle >= 8*time.Second) {
				startupLog("window reported closing")
				return
			}
		} else {
			closedAt = time.Time{}
		}
		if saw && idle >= 20*time.Second {
			startupLog("no window heartbeat for 20s; stopping")
			return
		}
		if !saw && time.Now().After(deadline) {
			startupLog("no window heartbeat arrived; stopping")
			return
		}
		time.Sleep(500 * time.Millisecond)
	}
}
