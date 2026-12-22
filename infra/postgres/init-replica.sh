#!/bin/bash
# Entrypoint for pg-replica: clone pg-primary with pg_basebackup, then start as a hot standby.
set -euo pipefail
DATA=/var/lib/postgresql/data
PRIMARY_HOST="\${PRIMARY_HOST:-pg-primary}"
PRIMARY_PORT="\${PRIMARY_PORT:-5432}"

if [ ! -s "$DATA/PG_VERSION" ]; then
  echo "pg-replica: waiting for $PRIMARY_HOST..."
  until pg_isready -h "$PRIMARY_HOST" -p "$PRIMARY_PORT" -U replicator >/dev/null 2>&1; do sleep 2; done
  echo "pg-replica: cloning $PRIMARY_HOST with pg_basebackup"
  rm -rf "$DATA"/*
  export PGPASSWORD="$REPL_PASSWORD"
  until pg_basebackup -h "$PRIMARY_HOST" -p "$PRIMARY_PORT" -U replicator -D "$DATA" -Fp -Xs -P -R; do
    echo "pg-replica: base backup failed, retrying in 5s"; rm -rf "$DATA"/*; sleep 5
  done
  # -R writes standby.signal and primary_conninfo into postgresql.auto.conf
  grep -q primary_conninfo "$DATA/postgresql.auto.conf" || echo "primary_conninfo = 'host=$PRIMARY_HOST port=$PRIMARY_PORT user=replicator password=$REPL_PASSWORD application_name=pg-replica'" >> "$DATA/postgresql.auto.conf"
  touch "$DATA/standby.signal"
  chmod 700 "$DATA"
  echo "pg-replica: clone finished, starting standby"
fi
exec docker-entrypoint.sh postgres -c hot_standby=on
