//go:build windows

package main

// Native Windows desktop host: a real Win32 window (dark Windows 11 title bar,
// CallVars icon) hosting Microsoft WebView2 inside this same process. The local
// API server lives in this process too, so it is always alive while the window
// is open, and there is no console window and no Edge/Chrome browser window.

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"syscall"
	"unsafe"

	"github.com/jchv/go-webview2"
	"github.com/jchv/go-webview2/webviewloader"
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
	cls, _ := windows.UTF16PtrFromString("webview")
	title, _ := windows.UTF16PtrFromString(windowTitle)
	hwnd, _, _ := procFindWindowW.Call(uintptr(unsafe.Pointer(cls)), uintptr(unsafe.Pointer(title)))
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

func webviewDataDir() string {
	base := os.Getenv("LOCALAPPDATA")
	if base == "" {
		base, _ = os.UserCacheDir()
	}
	if base == "" {
		base = os.TempDir()
	}
	dir := filepath.Join(base, "CallVarsAI214", "WebView2")
	_ = os.MkdirAll(dir, 0o755)
	return dir
}

func enableDarkTitleBar(hwnd uintptr) {
	on := int32(1)
	// DWMWA_USE_IMMERSIVE_DARK_MODE = 20 (Windows 11 / 10 2004+), 19 on older Windows 10.
	if r, _, _ := procDwmSetWindowAttr.Call(hwnd, 20, uintptr(unsafe.Pointer(&on)), 4); r != 0 {
		procDwmSetWindowAttr.Call(hwnd, 19, uintptr(unsafe.Pointer(&on)), 4)
	}
	// Dark caption / border colors (Windows 11): DWMWA_CAPTION_COLOR = 35, DWMWA_BORDER_COLOR = 34.
	caption := uint32(0x0020100B) // COLORREF 0x00BBGGRR for #0B1020
	procDwmSetWindowAttr.Call(hwnd, 35, uintptr(unsafe.Pointer(&caption)), 4)
	procDwmSetWindowAttr.Call(hwnd, 34, uintptr(unsafe.Pointer(&caption)), 4)
}

// runNativeWindow opens the native window and blocks until it is closed.
func runNativeWindow(url string) error {
	runtime.LockOSThread()
	startupLog("preparing WebView2 loader")
	if err := prepareWebView2Loader(); err != nil {
		startupLog("WebView2 loader: " + err.Error())
		return err
	}
	data := webviewDataDir()
	startupLog("WebView2 data path " + data)
	startupLog("creating native window")
	w := webview2.NewWithOptions(webview2.WebViewOptions{
		DataPath:  data,
		AutoFocus: true,
		WindowOptions: webview2.WindowOptions{
			Title:  windowTitle,
			Width:  1280,
			Height: 860,
			IconId: appIconID,
		},
	})
	if w == nil {
		startupLog("WebView2 window was not created")
		return fmt.Errorf("Microsoft WebView2 Runtime is not available or failed to start")
	}
	startupLog("native window created")
	defer w.Destroy()
	enableDarkTitleBar(uintptr(w.Window()))
	startupLog("navigating to local UI")
	w.Navigate(url)
	startupLog("entering window message loop")
	w.Run()
	startupLog("window message loop ended")
	return nil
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

func localAppDir() string {
	base := os.Getenv("LOCALAPPDATA")
	if base == "" {
		base, _ = os.UserCacheDir()
	}
	if base == "" {
		base = os.TempDir()
	}
	dir := filepath.Join(base, "CallVarsAI214")
	_ = os.MkdirAll(dir, 0o755)
	return dir
}

// prepareWebView2Loader writes the embedded WebView2Loader.dll to disk and loads
// it with the normal Windows loader. go-webview2 otherwise maps the DLL from
// memory, which Windows 11 can kill under Control Flow Guard or Defender.
func prepareWebView2Loader() error {
	dir := localAppDir()
	path := filepath.Join(dir, "WebView2Loader.dll")
	data := webviewloader.WebView2Loader
	if len(data) < 1000 {
		return fmt.Errorf("embedded WebView2Loader.dll is missing")
	}
	old, err := os.ReadFile(path)
	if err != nil || len(old) != len(data) {
		if werr := os.WriteFile(path, data, 0o644); werr != nil {
			// Another running copy may already have the file open.
			if _, serr := os.Stat(path); serr != nil {
				return fmt.Errorf("could not write WebView2Loader.dll: %v", werr)
			}
		}
	}
	dirPtr, err := windows.UTF16PtrFromString(dir)
	if err != nil {
		return err
	}
	if r, _, e := procSetDllDirectoryW.Call(uintptr(unsafe.Pointer(dirPtr))); r == 0 {
		return fmt.Errorf("SetDllDirectory failed: %v", e)
	}
	pathPtr, err := windows.UTF16PtrFromString(path)
	if err != nil {
		return err
	}
	h, _, e := procLoadLibraryW.Call(uintptr(unsafe.Pointer(pathPtr)))
	if h == 0 {
		return fmt.Errorf("LoadLibrary WebView2Loader.dll failed: %v", e)
	}
	startupLog("WebView2Loader.dll loaded from disk: " + path)
	return nil
}
