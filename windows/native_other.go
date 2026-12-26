//go:build !windows

package main

import (
	"errors"
	"os/exec"
	"runtime"
)

func messageBox(text string) {}

func claimSingleInstance() bool { return true }

func focusExistingWindow() {}

func runNativeWindow(url string) error {
	return errors.New("native window is Windows-only")
}

func openExternalURL(u string) error {
	for _, c := range []string{"xdg-open", "open"} {
		if p, err := exec.LookPath(c); err == nil {
			return exec.Command(p, u).Start()
		}
	}
	_ = runtime.GOOS
	return errors.New("no opener")
}

func readNativeClipboard() (string, error) {
	for _, c := range [][]string{{"xclip", "-selection", "clipboard", "-o"}, {"wl-paste", "--no-newline"}, {"xsel", "--clipboard", "--output"}} {
		if p, err := exec.LookPath(c[0]); err == nil {
			b, err := exec.Command(p, c[1:]...).Output()
			return string(b), err
		}
	}
	return "", nil
}
