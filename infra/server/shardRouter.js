"use strict";
// Deterministic shard router for the CallVars Cloud Stack.
// - Every key maps to exactly one owning shard (SHA-256 of the key, first 32 bits mod shard count).
// - Writes always go to the owning shard's primary (shard-0 lives on pg-primary, shard-1 on pg-shard-1).
// - Reads go to the streaming read replica (pg-replica), with the owning shard's primary as fallback.
const crypto = require("crypto");

function parseShards(env) {
  const raw = (env && env.DB_SHARDS) || "shard-0=pg-primary,shard-1=pg-shard-1";
  return raw.split(",").map(s => s.trim()).filter(Boolean).map(s => {
    const [name, host] = s.split("=").map(x => (x || "").trim());
    return { name, host: host || name };
  });
}

function hash32(key) {
  return crypto.createHash("sha256").update(String(key), "utf8").digest().readUInt32BE(0);
}

function shardFor(key, shards) {
  const h = hash32(key);
  const index = h % shards.length;
  return { index, hash: h, shard: shards[index] };
}

/**
 * @param {string} key  tenant or user id
 * @param {string} op   "read" | "write"
 * @param {object} env  process env (DB_PRIMARY, DB_REPLICA, DB_SHARDS)
 * @param {object} opts { replicaHealthy: boolean }  optional live replica state
 */
function route(key, op, env, opts) {
  env = env || {};
  opts = opts || {};
  const k = String(key == null ? "" : key).trim();
  if (!k) throw Object.assign(new Error("key is required"), { status: 400 });
  const o = String(op || "read").toLowerCase();
  if (o !== "read" && o !== "write") throw Object.assign(new Error("op must be read or write"), { status: 400 });
  const shards = parseShards(env);
  if (!shards.length) throw Object.assign(new Error("no shards configured"), { status: 500 });
  const { index, hash, shard } = shardFor(k, shards);
  const primary = env.DB_PRIMARY || "pg-primary";
  const replica = env.DB_REPLICA || "pg-replica";
  const replicaHealthy = opts.replicaHealthy !== false;
  const out = {
    key: k,
    op: o,
    hash: hash.toString(16).padStart(8, "0"),
    shard: shard.name,
    shardIndex: index,
    shardHost: shard.host,
    shardCount: shards.length,
    strategy: "sha256-modulo",
  };
  if (o === "write") {
    out.target = shard.host;
    out.targetRole = "shard-primary";
    out.fallback = null;
  } else if (replicaHealthy) {
    // Reads go to the streaming read replica, falling back to the owning shard's primary.
    out.target = replica;
    out.targetRole = "read-replica";
    out.fallback = shard.host;
  } else {
    out.target = shard.host || primary;
    out.targetRole = "primary-fallback";
    out.fallback = null;
  }
  return out;
}

module.exports = { route, shardFor, hash32, parseShards };
