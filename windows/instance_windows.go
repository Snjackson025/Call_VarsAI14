//go:build windows

package main

import (
	"os"
	"strings"
	"syscall"
	"unsafe"

	"golang.org/x/sys/windows"
)

func stopOtherCallVarsProcesses() {
	snap, err := windows.CreateToolhelp32Snapshot(windows.TH32CS_SNAPPROCESS, 0)
	if err != nil {
		return
	}
	defer windows.CloseHandle(snap)
	var pe windows.ProcessEntry32
	pe.Size = uint32(unsafe.Sizeof(pe))
	if err := windows.Process32First(snap, &pe); err != nil {
		return
	}
	self := uint32(os.Getpid())
	for {
		name := strings.ToLower(windows.UTF16ToString(pe.ExeFile[:]))
		if pe.ProcessID != self && strings.HasPrefix(name, "callvarsai214") && strings.HasSuffix(name, ".exe") {
			h, err := windows.OpenProcess(windows.PROCESS_TERMINATE, false, pe.ProcessID)
			if err == nil {
				_ = windows.TerminateProcess(h, 0)
				windows.CloseHandle(h)
				startupLog("stopped previous " + name)
			}
		}
		if err := windows.Process32Next(snap, &pe); err != nil {
			break
		}
	}
	_ = syscall.Errno(0)
}
