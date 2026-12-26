# CallVarsAI214 Windows v4.9.33

Self-contained Windows x64 desktop build (`CallVarsAI214.exe`). It embeds the full
v4.9.33 UI generated from `../iphone/index.html` plus the Windows bridge
(`web/head.js`, `web/bridge.js`) and serves it on `127.0.0.1:21400` (or any free
port) behind a per-launch random `X-CV-Token`. It opens in an Edge/Chrome app window.

Build: `python3 build.py` (needs Go). Outputs go to `dist/`:
`CallVarsAI214-Windows-v4.9.33.exe` and `CallVarsAI214-Windows-v4.9.33.zip`
(`CallVarsAI214.exe`, `Start-CallVarsAI214.bat`, `README-WINDOWS.txt`).

Local endpoints (token required):
- `POST /api/win/exec` - real cmd.exe / PowerShell in `%USERPROFILE%\CallVarsAI214-Workspace` (30 s timeout)
- `GET /api/win/sysinfo` - OS, arch, cores, hostname, RAM, disk, workspace
- `GET/POST /api/win/files` - list/stat/read/write/append/delete, chunked, any size
- `POST /api/win/proxy` - CORS-free fetch; blocks loopback/private/link-local/metadata addresses, including on redirects
- `GET/POST /api/win/state`, `/api/win/blob` - settings/keys and IndexedDB backup

Test: `go test ./...`
