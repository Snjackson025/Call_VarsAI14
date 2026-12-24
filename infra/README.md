# CallVars Cloud Stack (v4.9.25)

This folder is the real backend for CallVars: an NGINX **load balancer**, **2 Node.js servers**, a PostgreSQL **primary**, a streaming **read replica**, a second **shard**, and a **Cloudflare CDN** configuration. Nothing runs until you deploy it on a host you choose. The apps never show made-up server numbers: until you paste your backend URL, the Control Plane says "Not Connected".

## What runs

| Container | What it is |
|---|---|
| `load-balancer` | NGINX 1.27. Sends requests to the two servers with `least_conn`, retries the other server if one fails (`max_fails=2 fail_timeout=10s`), adds `X-Upstream-Server` and `X-Load-Balancer: callvars-nginx`. `/api/*`, `/health` and `/metrics` are `no-store`; static files are cacheable for the CDN. |
| `callvars-server-1`, `callvars-server-2` | Node.js 20 servers (`SERVER_ID` set to each name), CPU and memory limits, health checks. |
| `pg-primary` | PostgreSQL 16 with WAL replication. Holds shard-0 and the schema: `tenants`, `compute_jobs`, `agent_memory`, `shard_registry`. |
| `pg-replica` | PostgreSQL 16 streaming read replica, cloned from the primary with `pg_basebackup` and `primary_conninfo`. |
| `pg-shard-1` | PostgreSQL 16, independent horizontal shard 1. |

Shard routing (`server/shardRouter.js`): SHA-256 of the key, modulo 2. Writes go to the owning shard (`pg-primary` for shard-0, `pg-shard-1` for shard-1). Reads go to `pg-replica`, and the answer names the owning shard as the fallback. Note: `pg-replica` streams `pg-primary`, so shard-1 rows are not on the replica; for shard-1 data use the fallback host in the answer.

## Server endpoints

- `GET /health`: serverId, hostname, uptime, CPU cores/model/load average, memory, DB topology, version.
- `GET /metrics`: process and system CPU/RAM, request counters, job counters, shard routing counts.
- `GET /api/shard/route?key=<id>&op=read|write`: the shard routing answer.
- `POST /api/jobs` (needs `Authorization: Bearer <CALLVARS_BACKEND_TOKEN>`): real jobs `domain_check` (live RDAP + DNS), `sha256`, `json_transform`, `code_transform`.
- `POST /api/proxy` (needs the Bearer token): HTTPS proxy for browser calls, limited to an allowlist of API hosts, and it refuses private, loopback and link-local addresses.

All endpoints send CORS headers, so the iPhone web app can call them.

## Deploy on DigitalOcean, Hetzner, AWS EC2, or a local Linux computer

1. Create an Ubuntu 22.04/24.04 or Debian 12 server (1-2 GB RAM is enough) and log in with SSH.
2. Copy this `infra/` folder to the server, for example:
   `git clone https://github.com/Snjackson025/Call_VarsAI14.git && cd Call_VarsAI14/infra`
3. Run: `sudo bash deploy.sh`
   It installs Docker if needed, creates `.env` with new random passwords and a random `CALLVARS_BACKEND_TOKEN`, starts all 6 containers, and prints the backend URL and token.
4. Check it: `curl -i http://YOUR_SERVER_IP/health` should return 200 and show `X-Load-Balancer: callvars-nginx`.
5. In CallVars open **UAI-EOS Hub > 1 Hosting > Compute & Infrastructure Control Plane**, paste the backend URL and token, and tap **Probe Live Cluster**.

On a local Linux computer the same steps work; the backend URL is then `http://localhost/`, which a phone cannot reach unless the computer is on the same network and you use its LAN address.

## Add the CDN and HTTPS (Cloudflare)

The iPhone web app is served over HTTPS, and Safari blocks plain `http://` calls from it, so use HTTPS for the backend.

1. Add your domain to Cloudflare.
2. Create an `A` record for `api` pointing at your server IP, with the proxy (orange cloud) ON.
3. SSL/TLS mode: **Full (strict)**. Create a Cloudflare Origin Certificate and save it as `nginx/certs/fullchain.pem` and `nginx/certs/privkey.pem`, then enable the 443 block in `nginx/nginx.conf` and run `docker compose restart load-balancer`.
4. Add the cache rules and security settings listed in `cdn/cloudflare-cdn.json`.
5. Use `https://api.your-domain.com` as the backend URL in CallVars.

## Run on an Old Android Phone (Termux — $0/month)

Any old Android phone can be your CallVars server: two Node servers plus an NGINX load balancer, with a free Cloudflare HTTPS tunnel so your Samsung and iPhone can reach it from anywhere.

1. Install **Termux** from F-Droid (the Play Store version is outdated): https://f-droid.org/packages/com.termux/ and open it.
2. Copy and paste these 3 commands into Termux, one at a time:

```
pkg update -y && pkg install -y git
git clone https://github.com/Snjackson025/Call_VarsAI14.git && cd Call_VarsAI14
./infra/termux-start.sh
```

The first run installs Node.js, NGINX, openssl, curl and (if available) cloudflared, creates a random backend token in `infra/.env.termux`, starts `callvars-server-1` (port 8081), `callvars-server-2` (port 8082) and the load balancer on port 8080, checks `/health`, and prints:
- the live HTTPS URL (`https://....trycloudflare.com`) - works from Android and iPhone anywhere,
- the local Wi-Fi URL (`http://<phone-ip>:8080`),
- where the Bearer token is stored (`cat infra/.env.termux` shows it).

In CallVars open **UAI-EOS Hub > 001 Hosting & Compute**, paste the HTTPS URL into **CallVars Backend URL** and the token into **Backend Bearer Token**, then tap **Save** and **Probe Live Cluster**.

- Stop: `./infra/termux-stop.sh`
- Options: `--no-tunnel` (no Cloudflare tunnel), `--no-install` (skip `pkg install`).
- Keep Termux open and the phone plugged in and on Wi-Fi. Turn off battery optimization for Termux in Android settings. The quick tunnel URL changes each time the tunnel restarts.
- `infra/.env.termux`, `infra/.pids/`, `infra/.logs/` and `infra/.termux-nginx.conf` are runtime files and are ignored by git.

## Useful commands

- Status: `docker compose ps`
- Logs: `docker compose logs -f callvars-server-1`
- Stop: `docker compose down` (add `-v` to also delete the databases)
- Test the servers without Docker: `node server/test.js`

`.env` holds your secrets. It is ignored by git; never commit it.
