-- CallVars Cloud Stack - primary database schema (PostgreSQL 16), shard-0 lives here.
CREATE TABLE IF NOT EXISTS tenants (
    id            TEXT PRIMARY KEY,
    name          TEXT NOT NULL,
    shard         TEXT NOT NULL DEFAULT 'shard-0',
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS compute_jobs (
    id            TEXT PRIMARY KEY,
    type          TEXT NOT NULL,
    status        TEXT NOT NULL,
    server_id     TEXT,
    duration_ms   INTEGER,
    input         JSONB,
    output        JSONB,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS compute_jobs_created_idx ON compute_jobs (created_at DESC);

CREATE TABLE IF NOT EXISTS agent_memory (
    id            BIGSERIAL PRIMARY KEY,
    tenant_id     TEXT REFERENCES tenants(id) ON DELETE CASCADE,
    kind          TEXT NOT NULL DEFAULT 'note',
    content       TEXT NOT NULL,
    source        TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS agent_memory_tenant_idx ON agent_memory (tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS shard_registry (
    shard         TEXT PRIMARY KEY,
    host          TEXT NOT NULL,
    role          TEXT NOT NULL,
    range_note    TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO shard_registry (shard, host, role, range_note) VALUES
    ('shard-0', 'pg-primary', 'shard primary (replicated to pg-replica)', 'keys where sha256(key) mod 2 = 0'),
    ('shard-1', 'pg-shard-1', 'independent horizontal shard', 'keys where sha256(key) mod 2 = 1')
ON CONFLICT (shard) DO NOTHING;

-- Replication role used by pg-replica. The password is read from the REPL_PASSWORD environment variable.
DO $$
DECLARE pw text := current_setting('callvars.repl_password', true);
BEGIN
  IF pw IS NULL OR pw = '' THEN
    RAISE EXCEPTION 'callvars.repl_password is not set (set REPL_PASSWORD in .env)';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'replicator') THEN
    EXECUTE format('CREATE ROLE replicator WITH REPLICATION LOGIN PASSWORD %L', pw);
  END IF;
END $$;
