#!/usr/bin/env bash
# Stop the CallVars phone server started by infra/termux-start.sh.
set -uo pipefail
INFRA="$(cd "$(dirname "$0")" && pwd)"
PIDS="$INFRA/.pids"
NGCONF="$INFRA/.termux-nginx.conf"

stop_pid() {
  local name="$1" pidf="$PIDS/$2.pid"
  if [ -f "$pidf" ]; then
    local pid; pid="$(cat "$pidf")"
    if kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null
      for i in $(seq 1 20); do kill -0 "$pid" 2>/dev/null || break; sleep 0.5; done
      kill -0 "$pid" 2>/dev/null && kill -9 "$pid" 2>/dev/null
      echo "Stopped $name (pid $pid)."
    else
      echo "$name was not running (stale pid $pid)."
    fi
    rm -f "$pidf"
  else
    echo "$name: no pid file."
  fi
}

stop_pid "Cloudflare tunnel" cloudflared

NGX_PID=""; [ -f "$PIDS/nginx.pid" ] && NGX_PID="$(cat "$PIDS/nginx.pid")"
if [ -n "$NGX_PID" ] && kill -0 "$NGX_PID" 2>/dev/null; then
  NGINX_BIN="$(command -v nginx || true)"; [ -z "$NGINX_BIN" ] && [ -x /usr/sbin/nginx ] && NGINX_BIN=/usr/sbin/nginx
  if [ -n "$NGINX_BIN" ] && [ -f "$NGCONF" ]; then "$NGINX_BIN" -c "$NGCONF" -p "$INFRA" -s quit 2>/dev/null; sleep 1; fi
  for i in $(seq 1 20); do kill -0 "$NGX_PID" 2>/dev/null || break; sleep 0.5; done
  if kill -0 "$NGX_PID" 2>/dev/null; then stop_pid "NGINX load balancer" nginx
  else echo "Stopped NGINX load balancer (pid $NGX_PID)."; fi
elif [ -n "$NGX_PID" ]; then
  echo "NGINX load balancer was not running (stale pid $NGX_PID)."
else
  echo "NGINX load balancer: no pid file."
fi
rm -f "$PIDS/nginx.pid"

stop_pid "callvars-server-1" callvars-server-1
stop_pid "callvars-server-2" callvars-server-2

rm -f "$PIDS"/*.pid
rm -rf "$PIDS/nginx-tmp"

if command -v termux-wake-unlock >/dev/null 2>&1; then termux-wake-unlock && echo "Wake lock released."; fi
echo "CallVars phone server stopped."
