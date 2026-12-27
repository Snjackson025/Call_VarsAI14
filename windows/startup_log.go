package main

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"runtime/debug"
	"time"
)

func startupLogPath() string {
	base := os.Getenv("LOCALAPPDATA")
	if base == "" {
		base, _ = os.UserCacheDir()
	}
	if base == "" {
		base = os.TempDir()
	}
	dir := filepath.Join(base, "CallVarsAI214")
	_ = os.MkdirAll(dir, 0o755)
	return filepath.Join(dir, "startup.log")
}

func startupLog(msg string) {
	f, err := os.OpenFile(startupLogPath(), os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o644)
	if err != nil {
		return
	}
	defer f.Close()
	_, _ = fmt.Fprintf(f, "%s %s\n", time.Now().Format(time.RFC3339), msg)
}

func recoverStartup() {
	if rec := recover(); rec != nil {
		startupLog(fmt.Sprintf("panic: %v\n%s", rec, debug.Stack()))
		if runtime.GOOS == "windows" {
			messageBox(fmt.Sprintf("CallVarsAI214 hit an error and stayed open so you can read it.\n\n%v\n\nDetails were saved to:\n%s", rec, startupLogPath()))
		}
	}
}
