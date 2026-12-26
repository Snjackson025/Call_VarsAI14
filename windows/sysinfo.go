package main

import (
	"net/http"
	"os"
	"runtime"
)

func (s *server) handleSysinfo(w http.ResponseWriter, r *http.Request) {
	host, _ := os.Hostname()
	mt, ma := memInfo()
	dt, df := diskInfo(s.ws)
	writeJSON(w, 200, map[string]any{
		"app":            "CallVarsAI214 Windows",
		"version":        appVersion,
		"os":             osName(),
		"goos":           runtime.GOOS,
		"arch":           runtime.GOARCH,
		"cpuCores":       runtime.NumCPU(),
		"hostname":       host,
		"memTotalBytes":  mt,
		"memAvailBytes":  ma,
		"diskTotalBytes": dt,
		"diskFreeBytes":  df,
		"workspace":      s.ws,
		"port":           s.port,
		"shell":          map[bool]string{true: "cmd.exe / PowerShell", false: "/bin/sh (dev build)"}[runtime.GOOS == "windows"],
	})
}
