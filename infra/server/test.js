"use strict";
// Live integration test: boots 2 real server instances on free local ports and calls them over HTTP.
const { spawn } = require("child_process");
const http = require("http");
const net = require("net");
const path = require("path");
const assert = require("assert");

const TOKEN = "test-token-" + Math.random().toString(36).slice(2);
let passed = 0;
function ok(name) { passed++; console.log("  PASS " + name); }

function freePort() {
  return new Promise((res, rej) => { const s = net.createServer(); s.listen(0, "127.0.0.1", () => { const p = s.address().port; s.close(() => res(p)); }); s.on("error", rej); });
}
function req(port, method, p, body, headers) {
  return new Promise((resolve, reject) => {
    const data = body == null ? null : typeof body === "string" ? body : JSON.stringify(body);
    const r = http.request({ host: "127.0.0.1", port, method, path: p, headers: Object.assign(data ? { "Content-Type": "application/json", "Content-Length": Buffer.byteLength(data) } : {}, headers || {}) }, (res) => {
      let d = ""; res.on("data", c => d += c); res.on("end", () => { let j = null; try { j = JSON.parse(d); } catch (e) {} resolve({ status: res.statusCode, json: j, text: d, headers: res.headers }); });
    });
    r.on("error", reject);
    if (data) r.write(data);
    r.end();
  });
}
function start(id, port) {
  const child = spawn(process.execPath, [path.join(__dirname, "index.js")], { env: Object.assign({}, process.env, { SERVER_ID: id, PORT: String(port), CALLVARS_BACKEND_TOKEN: TOKEN, DB_PRIMARY: "pg-primary", DB_REPLICA: "pg-replica", DB_SHARDS: "shard-0=pg-primary,shard-1=pg-shard-1" }), stdio: ["ignore", "pipe", "pipe"] });
  child.logs = "";
  child.stdout.on("data", d => child.logs += d); child.stderr.on("data", d => child.logs += d);
  return child;
}
async function waitUp(port, child) {
  for (let i = 0; i < 50; i++) {
    try { const r = await req(port, "GET", "/health"); if (r.status === 200) return; } catch (e) {}
    if (child.exitCode != null) throw new Error("server exited early: " + child.logs);
    await new Promise(r => setTimeout(r, 100));
  }
  throw new Error("server did not start: " + child.logs);
}
function stop(child) { return new Promise(r => { if (child.exitCode != null) return r(); child.on("exit", () => r()); child.kill("SIGTERM"); setTimeout(() => { try { child.kill("SIGKILL"); } catch (e) {} r(); }, 6000).unref(); }); }

(async () => {
  const p1 = await freePort(), p2 = await freePort();
  const s1 = start("callvars-server-1", p1), s2 = start("callvars-server-2", p2);
  let failed = false;
  try {
    await Promise.all([waitUp(p1, s1), waitUp(p2, s2)]);
    console.log("Booted callvars-server-1 on :" + p1 + " and callvars-server-2 on :" + p2);

    for (const [id, port] of [["callvars-server-1", p1], ["callvars-server-2", p2]]) {
      const h = await req(port, "GET", "/health");
      assert.equal(h.status, 200);
      assert.equal(h.json.serverId, id);
      assert.equal(h.json.version, "4.9.25");
      assert.ok(h.json.hostname && h.json.cpu.cores >= 1 && Array.isArray(h.json.cpu.loadavg));
      assert.ok(h.json.memory.totalBytes > 0 && h.json.memory.freeBytes > 0);
      assert.equal(h.json.dbTopology.primary, "pg-primary");
      assert.equal(h.json.dbTopology.replica, "pg-replica");
      assert.equal(h.json.dbTopology.shards.length, 2);
      assert.equal(h.headers["access-control-allow-origin"], "*");
      ok(id + " GET /health returns real server, CPU, memory and DB topology");
    }

    const m = await req(p1, "GET", "/metrics");
    assert.equal(m.status, 200);
    assert.ok(m.json.requests.total >= 1);
    assert.ok(m.json.memory.processRssBytes > 0);
    assert.ok(m.json.shards && m.json.shards.routed);
    ok("GET /metrics returns real process telemetry and counters");

    const pre = await req(p1, "OPTIONS", "/api/jobs");
    assert.equal(pre.status, 204);
    ok("CORS preflight answered");

    const keys = [];
    for (let i = 0; i < 40; i++) keys.push("tenant-" + i);
    const writes = {};
    for (const k of keys) {
      const a = await req(p1, "GET", "/api/shard/route?key=" + k + "&op=write");
      const b = await req(p2, "GET", "/api/shard/route?key=" + encodeURIComponent(k) + "&op=write");
      assert.equal(a.status, 200);
      assert.deepEqual([a.json.shard, a.json.target], [b.json.shard, b.json.target], "same key routes the same on both servers");
      assert.equal(a.json.target, a.json.shardHost);
      assert.ok(["pg-primary", "pg-shard-1"].includes(a.json.target));
      writes[a.json.shard] = (writes[a.json.shard] || 0) + 1;
      const rd = await req(p1, "GET", "/api/shard/route?key=" + k + "&op=read");
      assert.equal(rd.json.target, "pg-replica");
      assert.equal(rd.json.fallback, a.json.shardHost);
      assert.equal(rd.json.shard, a.json.shard);
    }
    assert.ok(writes["shard-0"] > 0 && writes["shard-1"] > 0, "keys spread over both shards: " + JSON.stringify(writes));
    ok("shard routing is deterministic across servers; writes -> owning shard (" + JSON.stringify(writes) + "), reads -> pg-replica");
    const bad = await req(p1, "GET", "/api/shard/route?op=read");
    assert.equal(bad.status, 400);
    const badOp = await req(p1, "GET", "/api/shard/route?key=x&op=delete");
    assert.equal(badOp.status, 400);
    ok("shard route rejects missing key and bad op");

    const noAuth = await req(p1, "POST", "/api/jobs", { type: "sha256", text: "abc" });
    assert.equal(noAuth.status, 401);
    const wrong = await req(p1, "POST", "/api/jobs", { type: "sha256", text: "abc" }, { Authorization: "Bearer wrong" });
    assert.equal(wrong.status, 401);
    ok("POST /api/jobs without / wrong token -> 401");

    const auth = { Authorization: "Bearer " + TOKEN };
    const j = await req(p2, "POST", "/api/jobs", { type: "sha256", text: "abc" }, auth);
    assert.equal(j.status, 200);
    assert.equal(j.json.status, "completed");
    assert.equal(j.json.output.sha256, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    assert.ok(/^job_/.test(j.json.id) && typeof j.json.durationMs === "number");
    assert.equal(j.json.serverId, "callvars-server-2");
    ok("POST /api/jobs sha256 authorized -> 200 with real hash");

    const jt = await req(p1, "POST", "/api/jobs", { type: "json_transform", json: "{\"b\":1,\"a\":{\"d\":2,\"c\":[1,2]}}", op: "sort_keys" }, auth);
    assert.equal(jt.status, 200);
    assert.equal(jt.json.output.output, JSON.stringify({ a: { c: [1, 2], d: 2 }, b: 1 }, null, 2));
    const jc = await req(p1, "POST", "/api/jobs", { type: "code_transform", code: "a\n\n// c\nb  \n", op: "stats" }, auth);
    assert.equal(jc.json.output.output.lines, 5); assert.equal(jc.json.output.output.blankLines, 2); assert.equal(jc.json.output.output.commentLines, 1);
    ok("POST /api/jobs json_transform and code_transform run real transforms");

    const jd = await req(p1, "POST", "/api/jobs", { type: "domain_check", domains: ["google.com", "zzqx-callvars-definitely-free-4925.com"] }, auth);
    if (jd.status === 200 && jd.json.output.results[0].rdapStatus !== 0) {
      assert.equal(jd.json.output.results[0].verdict, "TAKEN");
      console.log("    live RDAP: " + jd.json.output.results.map(r => r.domain + "=" + r.verdict + " (rdap " + r.rdapStatus + ")").join(", "));
      ok("POST /api/jobs domain_check returns live RDAP/DNS verdicts");
    } else {
      console.log("    SKIP live RDAP check (no outbound network): HTTP " + jd.status);
    }
    const ju = await req(p1, "POST", "/api/jobs", { type: "nope" }, auth);
    assert.equal(ju.status, 400);
    ok("unknown job type -> 400");

    const pxNo = await req(p1, "POST", "/api/proxy", { url: "https://api.github.com" });
    assert.equal(pxNo.status, 401);
    ok("POST /api/proxy without token -> 401");
    for (const u of ["https://127.0.0.1/", "https://localhost/", "https://10.0.0.5/", "https://169.254.169.254/latest/meta-data/", "https://192.168.1.1/", "https://172.16.0.1/", "https://[::1]/", "http://api.github.com/", "https://example.com/"]) {
      const r = await req(p1, "POST", "/api/proxy", { url: u }, auth);
      assert.ok(r.status === 403 || r.status === 400, u + " should be blocked, got " + r.status);
    }
    ok("POST /api/proxy blocks loopback, private, link-local, non-HTTPS and non-allowlisted targets (SSRF)");
    const px = await req(p1, "POST", "/api/proxy", { url: "https://api.github.com/", method: "GET" }, auth);
    if (px.status === 200) { assert.ok(/github/i.test(px.text)); ok("POST /api/proxy forwards to an allowlisted HTTPS host (api.github.com -> 200)"); }
    else console.log("    SKIP live proxy forward (network unavailable or rate limited): HTTP " + px.status);

    const nf = await req(p1, "GET", "/nope");
    assert.equal(nf.status, 404);
    ok("unknown path -> 404");

    const m2 = await req(p1, "GET", "/metrics");
    assert.ok(m2.json.jobs.completed >= 2 && m2.json.proxy.blocked >= 9 && m2.json.requests.unauthorized >= 3);
    ok("metrics count completed jobs, blocked proxy calls and unauthorized requests");
  } catch (e) {
    failed = true;
    console.error("  FAIL " + (e && e.stack || e));
  } finally {
    await Promise.all([stop(s1), stop(s2)]);
    console.log("Stopped both servers (exit codes " + s1.exitCode + ", " + s2.exitCode + ")");
  }
  console.log(failed ? "FAILED after " + passed + " passes" : "ALL PASSED: " + passed + " checks");
  process.exit(failed ? 1 : 0);
})();
