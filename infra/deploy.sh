#!/usr/bin/env bash
# CallVars Cloud Stack v4.9.25 - one-command deploy on Ubuntu / Debian (VPS or local Linux).
# Usage:  cd infra && sudo bash deploy.sh
set -euo pipefail
cd "$(dirname "$0")"

if [ "$(id -u)" -ne 0 ]; then echo "Please run with sudo: sudo bash deploy.sh"; exit 1; fi

if ! command -v docker >/dev/null 2>&1; then
  echo "Installing Docker Engine and the Compose plugin..."
  apt-get update -y
  apt-get install -y ca-certificates curl openssl
  install -m 0755 -d /etc/apt/keyrings
  . /etc/os-release
  curl -fsSL "https://download.docker.com/linux/${ID}/gpg" -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/${ID} ${VERSION_CODENAME} stable" > /etc/apt/sources.list.d/docker.list
  apt-get update -y
  apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
fi
command -v openssl >/dev/null 2>&1 || apt-get install -y openssl

if [ ! -f .env ]; then
  echo "Creating .env with new random passwords and backend token..."
  cat > .env <<EOF2
POSTGRES_USER=callvars
POSTGRES_DB=callvars
POSTGRES_PASSWORD=$(openssl rand -hex 24)
REPL_PASSWORD=$(openssl rand -hex 24)
CALLVARS_BACKEND_TOKEN=$(openssl rand -hex 32)
HTTP_PORT=80
HTTPS_PORT=443
CORS_ORIGIN=*
PROXY_ALLOWLIST=
EOF2
  chmod 600 .env
fi

mkdir -p nginx/certs
echo "Building and starting the stack..."
docker compose up -d --build

echo "Waiting for the load balancer..."
for i in $(seq 1 60); do
  if curl -fsS http://127.0.0.1/health >/dev/null 2>&1; then break; fi
  sleep 3
done

echo
docker compose ps
echo
echo "Load balancer health:"
curl -sS -D - http://127.0.0.1/health -o /tmp/callvars-health.json | grep -iE '^(HTTP|x-upstream-server|x-load-balancer)' || true
cat /tmp/callvars-health.json || true
echo
IP=$(curl -fsS --max-time 5 https://api.ipify.org 2>/dev/null || hostname -I | awk '{print $1}')
echo "Backend URL for the CallVars Control Plane:  http://${IP}/"
echo "Backend Bearer Token (paste into CallVars > My Keys & Health):"
grep '^CALLVARS_BACKEND_TOKEN=' .env | cut -d= -f2
echo "Next: put Cloudflare in front (see cdn/cloudflare-cdn.json) to get HTTPS + CDN."
