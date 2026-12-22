-- CallVars Cloud Stack - horizontal shard 1 (independent PostgreSQL 16 database).
CREATE TABLE IF NOT EXISTS tenants (
    id            TEXT PRIMARY KEY,
    name          TEXT NOT NULL,
    shard         TEXT NOT NULL DEFAULT 'shard-1',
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

CREATE TABLE IF NOT EXISTS agent_memory (
    id            BIGSERIAL PRIMARY KEY,
    tenant_id     TEXT REFERENCES tenants(id) ON DELETE CASCADE,
    kind          TEXT NOT NULL DEFAULT 'note',
    content       TEXT NOT NULL,
    source        TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS shard_registry (
    shard         TEXT PRIMARY KEY,
    host          TEXT NOT NULL,
    role          TEXT NOT NULL,
    range_note    TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO shard_registry (shard, host, role, range_note) VALUES
    ('shard-1', 'pg-shard-1', 'independent horizontal shard', 'keys where sha256(key) mod 2 = 1')
ON CONFLICT (shard) DO NOTHING;
