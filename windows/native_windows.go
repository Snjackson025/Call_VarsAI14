//go:build windows

package main

// Native Windows desktop host: a real Win32 window (dark Windows 11 title bar,
// CallVars icon) hosting Microsoft WebView2 inside this same process. The local
// API server lives in this process too, so it is always alive while the window
// is open, and there is no console window and no Edge/Chrome browser window.

import (
	"fmt"
	"runtime"
	"syscall"
	"unsafe"

	"golang.org/x/sys/windows"
)

func init() {
	runtime.LockOSThread()
}

const appIconID = 1 // go-winres stores the application icon as resource id 1

var (
	user32                  = windows.NewLazySystemDLL("user32.dll")
	dwmapi                  = windows.NewLazySystemDLL("dwmapi.dll")
	kernel32                = windows.NewLazySystemDLL("kernel32.dll")
	procFindWindowW         = user32.NewProc("FindWindowW")
	procShowWindow          = user32.NewProc("ShowWindow")
	procSetForegroundWindow = user32.NewProc("SetForegroundWindow")
	procIsIconic            = user32.NewProc("IsIconic")
	procMessageBoxW         = user32.NewProc("MessageBoxW")
	procDwmSetWindowAttr    = dwmapi.NewProc("DwmSetWindowAttribute")
	procCreateMutexW        = kernel32.NewProc("CreateMutexW")
	procOpenClipboard       = user32.NewProc("OpenClipboard")
	procCloseClipboard      = user32.NewProc("CloseClipboard")
	procGetClipboardData    = user32.NewProc("GetClipboardData")
	procIsClipboardFormat   = user32.NewProc("IsClipboardFormatAvailable")
	procShellExecuteW       = windows.NewLazySystemDLL("shell32.dll").NewProc("ShellExecuteW")
	procGlobalLock          = kernel32.NewProc("GlobalLock")
	procGlobalUnlock        = kernel32.NewProc("GlobalUnlock")
	procSetDllDirectoryW    = kernel32.NewProc("SetDllDirectoryW")
	procLoadLibraryW        = kernel32.NewProc("LoadLibraryW")
)

const windowTitle = "CallVarsAI214"

func messageBox(text string) {
	t, _ := windows.UTF16PtrFromString(text)
	c, _ := windows.UTF16PtrFromString(windowTitle)
	procMessageBoxW.Call(0, uintptr(unsafe.Pointer(t)), uintptr(unsafe.Pointer(c)), 0x10)
}

// claimSingleInstance returns false when another CallVarsAI214 window is already running.
func claimSingleInstance() bool {
	name, _ := windows.UTF16PtrFromString("Local\\CallVarsAI214-Windows-SingleInstance")
	h, _, err := procCreateMutexW.Call(0, 0, uintptr(unsafe.Pointer(name)))
	if h == 0 {
		return true
	}
	if errno, ok := err.(syscall.Errno); ok && errno == windows.ERROR_ALREADY_EXISTS {
		return false
	}
	runtime.KeepAlive(h)
	return true
}

func focusExistingWindow() {
	title, _ := windows.UTF16PtrFromString("CallVarsAI214 Windows v4.9.36")
	hwnd, _, _ := procFindWindowW.Call(0, uintptr(unsafe.Pointer(title)))
	if hwnd == 0 {
		title2, _ := windows.UTF16PtrFromString(windowTitle)
		hwnd, _, _ = procFindWindowW.Call(0, uintptr(unsafe.Pointer(title2)))
	}
	if hwnd == 0 {
		return
	}
	if iconic, _, _ := procIsIconic.Call(hwnd); iconic != 0 {
		procShowWindow.Call(hwnd, 9) // SW_RESTORE
	} else {
		procShowWindow.Call(hwnd, 5) // SW_SHOW
	}
	procSetForegroundWindow.Call(hwnd)
}

func openExternalURL(u string) error {
	verb, _ := windows.UTF16PtrFromString("open")
	target, err := windows.UTF16PtrFromString(u)
	if err != nil {
		return err
	}
	r, _, e := procShellExecuteW.Call(0, uintptr(unsafe.Pointer(verb)), uintptr(unsafe.Pointer(target)), 0, 0, 1 /* SW_SHOWNORMAL */)
	if r <= 32 {
		return fmt.Errorf("Windows could not open the link (%v)", e)
	}
	return nil
}

// uintptrToPtr converts a handle address returned by Win32 (not Go memory) to a pointer.
func uintptrToPtr(u uintptr) unsafe.Pointer {
	return *(*unsafe.Pointer)(unsafe.Pointer(&u))
}

func readNativeClipboard() (string, error) {
	if ok, _, _ := procIsClipboardFormat.Call(13 /* CF_UNICODETEXT */); ok == 0 {
		return "", nil
	}
	if ok, _, _ := procOpenClipboard.Call(0); ok == 0 {
		return "", fmt.Errorf("clipboard busy")
	}
	defer procCloseClipboard.Call()
	h, _, _ := procGetClipboardData.Call(13)
	if h == 0 {
		return "", nil
	}
	p, _, _ := procGlobalLock.Call(h)
	if p == 0 {
		return "", fmt.Errorf("clipboard lock failed")
	}
	defer procGlobalUnlock.Call(h)
	return windows.UTF16PtrToString((*uint16)(uintptrToPtr(p))), nil
}
