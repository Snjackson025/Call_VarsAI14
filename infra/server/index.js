"use strict";
// CallVars Cloud Stack backend server (v4.9.25). Node.js 20+, built-in modules only.
const http = require("http");
const https = require("https");
const os = require("os");
const crypto = require("crypto");
const dns = require("dns").promises;
const net = require("net");
const { URL } = require("url");
const router = require("./shardRouter");

const VERSION = "4.9.25";
const ENV = process.env;
const SERVER_ID = ENV.SERVER_ID || os.hostname();
const PORT = parseInt(ENV.PORT || "8080", 10);
const TOKEN = ENV.CALLVARS_BACKEND_TOKEN || "";
const MAX_BODY = 1024 * 1024;
const startedAt = Date.now();

const stats = { requests: 0, byPath: {}, jobs: 0, jobsFailed: 0, proxyCalls: 0, proxyBlocked: 0, unauthorized: 0, shardRoutes: {}, startedAt: new Date(startedAt).toISOString() };
let lastCpu = process.cpuUsage();
let lastCpuAt = process.hrtime.bigint();

function count(path) { stats.requests++; stats.byPath[path] = (stats.byPath[path] || 0) + 1; }

function cors(res) {
  res.setHeader("Access-Control-Allow-Origin", ENV.CORS_ORIGIN || "*");
  res.setHeader("Access-Control-Allow-Methods", "GET,POST,OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Authorization,Content-Type");
  res.setHeader("Access-Control-Expose-Headers", "X-Upstream-Server,X-Load-Balancer,X-Served-By");
  res.setHeader("Access-Control-Max-Age", "600");
}

function send(res, code, obj, extra) {
  const body = JSON.stringify(obj, null, 2);
  cors(res);
  res.writeHead(code, Object.assign({ "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store", "X-Served-By": SERVER_ID }, extra || {}));
  res.end(body);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0; const chunks = [];
    req.on("data", c => { size += c.length; if (size > MAX_BODY) { reject(Object.assign(new Error("body too large"), { status: 413 })); req.destroy(); } else chunks.push(c); });
    req.on("end", () => resolve(Buffer.concat(chunks).toString("utf8")));
    req.on("error", reject);
  });
}

function authorized(req) {
  if (!TOKEN) return false; // no token configured => protected endpoints stay closed
  const h = String(req.headers.authorization || "");
  const m = h.match(/^Bearer\s+(.+)$/i);
  if (!m) return false;
  const a = Buffer.from(m[1].trim()), b = Buffer.from(TOKEN);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

function cpuInfo() {
  const cpus = os.cpus();
  return { cores: cpus.length, model: cpus[0] ? cpus[0].model.trim() : "unknown", loadavg: os.loadavg().map(x => Math.round(x * 100) / 100) };
}

function topology() {
  return { primary: ENV.DB_PRIMARY || "pg-primary", replica: ENV.DB_REPLICA || "pg-replica", shards: router.parseShards(ENV) };
}

// ---------- optional Postgres access (only if the 'pg' package is installed and DB URLs are set) ----------
let pg = null;
try { pg = require("pg"); } catch (e) { pg = null; }
const pools = {};
function pool(url) {
  if (!pg || !url) return null;
  if (!pools[url]) pools[url] = new pg.Pool({ connectionString: url, max: 4, connectionTimeoutMillis: 4000 });
  return pools[url];
}
function dbUrlFor(host) {
  if (host === (ENV.DB_REPLICA || "pg-replica")) return ENV.DATABASE_REPLICA_URL;
  if (host === "pg-shard-1") return ENV.DATABASE_SHARD1_URL;
  return ENV.DATABASE_PRIMARY_URL;
}
async function recordJob(job) {
  const p = pool(ENV.DATABASE_PRIMARY_URL);
  if (!p) return false;
  try {
    await p.query("INSERT INTO compute_jobs (id, type, status, server_id, duration_ms, input, output) VALUES ($1,$2,$3,$4,$5,$6,$7)",
      [job.id, job.type, job.status, SERVER_ID, job.durationMs, JSON.stringify(job.input).slice(0, 100000), JSON.stringify(job.output).slice(0, 200000)]);
    return true;
  } catch (e) { return false; }
}
async function shardCounts() {
  const out = { source: "routing decisions since start", routed: stats.shardRoutes };
  const p = pool(ENV.DATABASE_PRIMARY_URL);
  if (p) {
    try { const r = await p.query("SELECT shard, count(*)::int AS n FROM shard_registry GROUP BY shard"); out.registry = {}; r.rows.forEach(x => { out.registry[x.shard] = x.n; }); out.source = "shard_registry table + routing decisions"; }
    catch (e) { out.registryError = e.message; }
  }
  return out;
}

// ---------- jobs ----------
function fetchJson(url, timeoutMs) {
  return new Promise((resolve) => {
    const req = https.get(url, { headers: { Accept: "application/rdap+json, application/dns-json, application/json", "User-Agent": "CallVarsCloudStack/4.9.25" }, timeout: timeoutMs || 10000 }, (res) => {
      let d = ""; res.on("data", c => { d += c; }); res.on("end", () => { let j = null; try { j = JSON.parse(d); } catch (e) {} resolve({ status: res.statusCode, json: j }); });
    });
    req.on("timeout", () => { req.destroy(new Error("timeout")); });
    req.on("error", (e) => resolve({ status: 0, error: e.message }));
  });
}
function rdapUrl(domain) {
  const tld = domain.slice(domain.lastIndexOf(".") + 1);
  if (tld === "com") return "https://rdap.verisign.com/com/v1/domain/" + domain;
  if (tld === "net") return "https://rdap.verisign.com/net/v1/domain/" + domain;
  if (tld === "org") return "https://rdap.publicinterestregistry.org/rdap/domain/" + domain;
  return "https://rdap.org/domain/" + domain;
}
function cleanDomain(d) {
  return String(d || "").trim().toLowerCase().replace(/^https?:\/\//, "").replace(/\/.*$/, "").replace(/^www\./, "").replace(/[^a-z0-9.\-]/g, "");
}
async function jobDomainCheck(input) {
  const domains = (Array.isArray(input.domains) ? input.domains : String(input.domains || "").split(/[\s,]+/)).map(cleanDomain).filter(Boolean).slice(0, 50);
  if (!domains.length) throw Object.assign(new Error("domains is required"), { status: 400 });
  const results = [];
  for (const d of domains) {
    const [rdap, ns] = await Promise.all([fetchJson(rdapUrl(d)), fetchJson("https://cloudflare-dns.com/dns-query?name=" + encodeURIComponent(d) + "&type=NS")]);
    const nsList = ns.json && Array.isArray(ns.json.Answer) ? ns.json.Answer.filter(a => a.type === 2).map(a => a.data) : [];
    const dnsOk = ns.status === 200 && ns.json && (ns.json.Status === 0 || ns.json.Status === 3);
    let verdict;
    if (rdap.status === 200 || nsList.length) verdict = "TAKEN";
    else if (rdap.status === 404 && dnsOk && !nsList.length) verdict = "AVAILABLE";
    else verdict = "VERIFY ON REGISTRAR";
    results.push({ domain: d, verdict, rdapStatus: rdap.status, dnsStatus: ns.json ? ns.json.Status : null, ns: nsList });
  }
  return { checked: results.length, results };
}
function jobSha256(input) {
  if (Array.isArray(input.items)) {
    return { algorithm: "sha256", count: input.items.length, hashes: input.items.slice(0, 10000).map((x, i) => ({ index: i, sha256: crypto.createHash("sha256").update(typeof x === "string" ? x : JSON.stringify(x)).digest("hex") })) };
  }
  const text = input.text != null ? String(input.text) : input.base64 ? Buffer.from(String(input.base64), "base64") : null;
  if (text == null) throw Object.assign(new Error("text, base64 or items is required"), { status: 400 });
  const buf = Buffer.isBuffer(text) ? text : Buffer.from(text, "utf8");
  return { algorithm: "sha256", bytes: buf.length, sha256: crypto.createHash("sha256").update(buf).digest("hex"), sha512: crypto.createHash("sha512").update(buf).digest("hex") };
}
function sortKeys(v) {
  if (Array.isArray(v)) return v.map(sortKeys);
  if (v && typeof v === "object") { const o = {}; Object.keys(v).sort().forEach(k => { o[k] = sortKeys(v[k]); }); return o; }
  return v;
}
function jobJsonTransform(input) {
  let v = input.json;
  if (typeof v === "string") { try { v = JSON.parse(v); } catch (e) { throw Object.assign(new Error("json is not valid JSON: " + e.message), { status: 400 }); } }
  if (v === undefined) throw Object.assign(new Error("json is required"), { status: 400 });
  const op = String(input.op || "pretty");
  if (op === "minify") return { op, output: JSON.stringify(v) };
  if (op === "sort_keys") return { op, output: JSON.stringify(sortKeys(v), null, 2) };
  if (op === "audit") {
    const s = { objects: 0, arrays: 0, strings: 0, numbers: 0, booleans: 0, nulls: 0, maxDepth: 0, keys: 0 };
    (function walk(x, d) { s.maxDepth = Math.max(s.maxDepth, d); if (x === null) s.nulls++; else if (Array.isArray(x)) { s.arrays++; x.forEach(y => walk(y, d + 1)); } else if (typeof x === "object") { s.objects++; Object.keys(x).forEach(k => { s.keys++; walk(x[k], d + 1); }); } else if (typeof x === "string") s.strings++; else if (typeof x === "number") s.numbers++; else if (typeof x === "boolean") s.booleans++; })(v, 1);
    return { op, output: s, sha256: crypto.createHash("sha256").update(JSON.stringify(sortKeys(v))).digest("hex") };
  }
  return { op: "pretty", output: JSON.stringify(v, null, 2) };
}
function jobCodeTransform(input) {
  const code = String(input.code == null ? "" : input.code);
  if (!code) throw Object.assign(new Error("code is required"), { status: 400 });
  const op = String(input.op || "stats");
  const lines = code.split("\n");
  if (op === "strip_trailing_whitespace") return { op, output: lines.map(l => l.replace(/[ \t]+$/, "")).join("\n") };
  if (op === "tabs_to_spaces") return { op, output: code.replace(/\t/g, "  ") };
  if (op === "minify_whitespace") return { op, output: lines.map(l => l.trim()).filter(Boolean).join("\n") };
  const blank = lines.filter(l => !l.trim()).length;
  const comments = lines.filter(l => /^\s*(\/\/|#|--|\/\*|\*)/.test(l)).length;
  return { op: "stats", output: { lines: lines.length, blankLines: blank, commentLines: comments, codeLines: lines.length - blank - comments, characters: code.length, bytes: Buffer.byteLength(code), sha256: crypto.createHash("sha256").update(code).digest("hex") } };
}
const JOBS = { domain_check: jobDomainCheck, sha256: jobSha256, json_transform: jobJsonTransform, code_transform: jobCodeTransform };

// ---------- SSRF-safe proxy ----------
const DEFAULT_ALLOW = ["api.openai.com", "api.elevenlabs.io", "api.stripe.com", "api.hubapi.com", "api.resend.com", "api.sendgrid.com", "api.twilio.com", "api.vapi.ai", "api.mercury.com", "production.plaid.com", "sandbox.plaid.com", "api.github.com", "api.anthropic.com", "generativelanguage.googleapis.com", "api.replicate.com"];
function allowlist() { return (ENV.PROXY_ALLOWLIST ? ENV.PROXY_ALLOWLIST.split(",") : DEFAULT_ALLOW).map(s => s.trim().toLowerCase()).filter(Boolean); }

function ipIsPrivate(ip) {
  if (net.isIPv4(ip)) {
    const p = ip.split(".").map(Number);
    return p[0] === 0 || p[0] === 10 || p[0] === 127 || (p[0] === 169 && p[1] === 254) || (p[0] === 172 && p[1] >= 16 && p[1] <= 31) ||
      (p[0] === 192 && p[1] === 168) || (p[0] === 100 && p[1] >= 64 && p[1] <= 127) || p[0] >= 224 || (p[0] === 192 && p[1] === 0 && p[2] === 0);
  }
  const s = ip.toLowerCase();
  if (s.startsWith("::ffff:")) return ipIsPrivate(s.slice(7));
  return s === "::1" || s === "::" || s.startsWith("fc") || s.startsWith("fd") || s.startsWith("fe8") || s.startsWith("fe9") || s.startsWith("fea") || s.startsWith("feb");
}
async function checkProxyTarget(raw) {
  let u;
  try { u = new URL(String(raw || "")); } catch (e) { throw Object.assign(new Error("invalid url"), { status: 400 }); }
  if (u.protocol !== "https:") throw Object.assign(new Error("only https:// targets are allowed"), { status: 400 });
  const host = u.hostname.toLowerCase().replace(/^\[|\]$/g, "");
  if (host === "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) throw Object.assign(new Error("blocked: local host"), { status: 403 });
  if (net.isIP(host) && ipIsPrivate(host)) throw Object.assign(new Error("blocked: private or loopback IP"), { status: 403 });
  if (!allowlist().includes(host)) throw Object.assign(new Error("blocked: host not on the proxy allowlist"), { status: 403 });
  const addrs = await dns.lookup(host, { all: true });
  if (!addrs.length || addrs.some(a => ipIsPrivate(a.address))) throw Object.assign(new Error("blocked: host resolves to a private or loopback IP"), { status: 403 });
  return u;
}
function proxyRequest(u, method, headers, body) {
  return new Promise((resolve, reject) => {
    const req = https.request(u, { method, headers, timeout: 30000 }, (res) => {
      const chunks = []; let n = 0;
      res.on("data", c => { n += c.length; if (n < 5 * 1024 * 1024) chunks.push(c); });
      res.on("end", () => resolve({ status: res.statusCode, headers: res.headers, body: Buffer.concat(chunks) }));
    });
    req.on("timeout", () => req.destroy(new Error("upstream timeout")));
    req.on("error", reject);
    if (body) req.write(body);
    req.end();
  });
}

// ---------- request handler ----------
async function handle(req, res) {
  const url = new URL(req.url, "http://localhost");
  const path = url.pathname.replace(/\/+$/, "") || "/";
  if (req.method === "OPTIONS") { cors(res); res.writeHead(204); return res.end(); }

  if (req.method === "GET" && (path === "/health" || path === "/")) {
    count("/health");
    return send(res, 200, {
      status: "ok", serverId: SERVER_ID, hostname: os.hostname(), uptimeSec: Math.round((Date.now() - startedAt) / 1000),
      cpu: cpuInfo(), memory: { totalBytes: os.totalmem(), freeBytes: os.freemem(), totalMB: Math.round(os.totalmem() / 1048576), freeMB: Math.round(os.freemem() / 1048576) },
      dbTopology: topology(), version: VERSION, time: new Date().toISOString(),
    });
  }
  if (req.method === "GET" && path === "/metrics") {
    count("/metrics");
    const now = process.hrtime.bigint();
    const diff = process.cpuUsage(lastCpu);
    const elapsedUs = Number(now - lastCpuAt) / 1000;
    const pct = elapsedUs > 0 ? Math.round(((diff.user + diff.system) / elapsedUs) * 1000) / 10 : 0;
    lastCpu = process.cpuUsage(); lastCpuAt = now;
    const mu = process.memoryUsage();
    return send(res, 200, {
      serverId: SERVER_ID, version: VERSION, uptimeSec: Math.round((Date.now() - startedAt) / 1000),
      cpu: Object.assign(cpuInfo(), { processPercentSinceLastMetricsCall: pct, processUserMs: Math.round(process.cpuUsage().user / 1000), processSystemMs: Math.round(process.cpuUsage().system / 1000) }),
      memory: { systemTotalBytes: os.totalmem(), systemFreeBytes: os.freemem(), processRssBytes: mu.rss, processHeapUsedBytes: mu.heapUsed },
      requests: { total: stats.requests, byPath: stats.byPath, unauthorized: stats.unauthorized },
      jobs: { completed: stats.jobs, failed: stats.jobsFailed, storedInPostgres: !!pool(ENV.DATABASE_PRIMARY_URL) },
      proxy: { calls: stats.proxyCalls, blocked: stats.proxyBlocked },
      shards: await shardCounts(),
      dbTopology: topology(),
    });
  }
  if (req.method === "GET" && path === "/api/shard/route") {
    count("/api/shard/route");
    try {
      const r = router.route(url.searchParams.get("key"), url.searchParams.get("op") || "read", ENV, {});
      stats.shardRoutes[r.shard] = (stats.shardRoutes[r.shard] || 0) + 1;
      r.serverId = SERVER_ID;
      return send(res, 200, r);
    } catch (e) { return send(res, e.status || 500, { error: e.message }); }
  }
  if (req.method === "POST" && path === "/api/jobs") {
    count("/api/jobs");
    if (!authorized(req)) { stats.unauthorized++; return send(res, 401, { error: TOKEN ? "unauthorized: send Authorization: Bearer <CALLVARS_BACKEND_TOKEN>" : "backend token not configured on the server" }); }
    let input;
    try { input = JSON.parse((await readBody(req)) || "{}"); } catch (e) { return send(res, 400, { error: "body must be JSON" }); }
    const type = String(input.type || "");
    if (!JOBS[type]) return send(res, 400, { error: "unknown job type", supported: Object.keys(JOBS) });
    const id = "job_" + crypto.randomBytes(8).toString("hex");
    const t0 = Date.now();
    try {
      const output = await JOBS[type](input);
      stats.jobs++;
      const job = { id, type, status: "completed", serverId: SERVER_ID, durationMs: Date.now() - t0, input: Object.assign({}, input, { type: undefined }), output, finishedAt: new Date().toISOString() };
      job.storedInPostgres = await recordJob(job);
      return send(res, 200, job);
    } catch (e) {
      stats.jobsFailed++;
      return send(res, e.status || 500, { id, type, status: "failed", serverId: SERVER_ID, durationMs: Date.now() - t0, error: e.message });
    }
  }
  if (req.method === "POST" && path === "/api/proxy") {
    count("/api/proxy");
    if (!authorized(req)) { stats.unauthorized++; return send(res, 401, { error: "unauthorized" }); }
    let input;
    try { input = JSON.parse((await readBody(req)) || "{}"); } catch (e) { return send(res, 400, { error: "body must be JSON" }); }
    let u;
    try { u = await checkProxyTarget(input.url); } catch (e) { stats.proxyBlocked++; return send(res, e.status || 400, { error: e.message }); }
    const method = String(input.method || "GET").toUpperCase();
    if (!["GET", "POST", "PUT", "PATCH", "DELETE"].includes(method)) return send(res, 400, { error: "method not allowed" });
    const headers = { "User-Agent": "CallVarsCloudStack/4.9.25", Accept: "*/*" };
    const src = input.headers && typeof input.headers === "object" ? input.headers : {};
    for (const k of Object.keys(src)) { if (!/^(host|content-length|connection|cookie)$/i.test(k)) headers[k] = String(src[k]); }
    let body = input.body;
    if (body != null && typeof body !== "string") { body = JSON.stringify(body); if (!headers["Content-Type"] && !headers["content-type"]) headers["Content-Type"] = "application/json"; }
    try {
      stats.proxyCalls++;
      const r = await proxyRequest(u, method, headers, body);
      cors(res);
      const ct = r.headers["content-type"] || "application/octet-stream";
      res.writeHead(r.status, { "Content-Type": ct, "Cache-Control": "no-store", "X-Served-By": SERVER_ID, "Access-Control-Allow-Origin": ENV.CORS_ORIGIN || "*", "Access-Control-Expose-Headers": "X-Upstream-Server,X-Load-Balancer,X-Served-By" });
      return res.end(r.body);
    } catch (e) { return send(res, 502, { error: "upstream error: " + e.message }); }
  }
  count("other");
  return send(res, 404, { error: "not found", endpoints: ["GET /health", "GET /metrics", "GET /api/shard/route?key=&op=", "POST /api/jobs", "POST /api/proxy"] });
}

function createServer() {
  return http.createServer((req, res) => { handle(req, res).catch(e => { try { send(res, 500, { error: e.message }); } catch (x) {} }); });
}

if (require.main === module) {
  const server = createServer();
  server.listen(PORT, "0.0.0.0", () => console.log(SERVER_ID + " v" + VERSION + " listening on " + PORT));
  const stop = () => { server.close(() => process.exit(0)); setTimeout(() => process.exit(0), 5000).unref(); };
  process.on("SIGTERM", stop); process.on("SIGINT", stop);
}

module.exports = { createServer, checkProxyTarget, ipIsPrivate, VERSION };
