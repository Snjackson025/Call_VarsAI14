//go:build windows

package main

import (
	"fmt"
	"os"
	"runtime"
	"syscall"
	"unsafe"

	"golang.org/x/sys/windows"
)

type memoryStatusEx struct {
	Length               uint32
	MemoryLoad           uint32
	TotalPhys            uint64
	AvailPhys            uint64
	TotalPageFile        uint64
	AvailPageFile        uint64
	TotalVirtual         uint64
	AvailVirtual         uint64
	AvailExtendedVirtual uint64
}

func memInfo() (total, avail uint64) {
	var m memoryStatusEx
	m.Length = uint32(unsafe.Sizeof(m))
	k := syscall.NewLazyDLL("kernel32.dll").NewProc("GlobalMemoryStatusEx")
	r, _, _ := k.Call(uintptr(unsafe.Pointer(&m)))
	if r == 0 {
		return 0, 0
	}
	return m.TotalPhys, m.AvailPhys
}

func diskInfo(path string) (total, free uint64) {
	p, err := syscall.UTF16PtrFromString(path)
	if err != nil {
		return 0, 0
	}
	var freeAvail, totalBytes, totalFree uint64
	k := syscall.NewLazyDLL("kernel32.dll").NewProc("GetDiskFreeSpaceExW")
	r, _, _ := k.Call(uintptr(unsafe.Pointer(p)), uintptr(unsafe.Pointer(&freeAvail)), uintptr(unsafe.Pointer(&totalBytes)), uintptr(unsafe.Pointer(&totalFree)))
	if r == 0 {
		return 0, 0
	}
	return totalBytes, freeAvail
}

func osName() string {
	// Never call ntdll!RtlGetVersion(0): passing NULL causes an unhandled
	// STATUS_ACCESS_VIOLATION (0xC0000005) inside ntdll.dll and terminates the
	// entire Windows process on the very first /api/win/sysinfo call.
	if v := windows.RtlGetVersion(); v != nil && v.MajorVersion > 0 {
		label := "Windows"
		if v.MajorVersion == 10 && v.BuildNumber >= 22000 {
			label = "Windows 11"
		} else if v.MajorVersion == 10 {
			label = "Windows 10"
		}
		return fmt.Sprintf("%s (%d.%d build %d, %s)", label, v.MajorVersion, v.MinorVersion, v.BuildNumber, runtime.GOARCH)
	}
	if s := os.Getenv("OS"); s != "" {
		return "Windows (" + s + ", " + runtime.GOARCH + ")"
	}
	return "Windows"
}
