#!/bin/sh
# Runs once on first start of pg-primary (official postgres image entrypoint).
set -eu
# Allow the replica to connect for streaming replication.
echo "host replication replicator pg-replica scram-sha-256" >> "$PGDATA/pg_hba.conf"
echo "host replication replicator all scram-sha-256" >> "$PGDATA/pg_hba.conf"
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -c "SELECT set_config('callvars.repl_password', '$REPL_PASSWORD', false)" \
  -f /docker-entrypoint-initdb.d/sql/init-primary.sql
