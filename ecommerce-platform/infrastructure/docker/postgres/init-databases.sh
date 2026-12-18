#!/usr/bin/env bash
# Runs once, on first start of the Postgres container (docker-entrypoint-initdb.d).
# Database per service, each with its own least-privilege role. Development only.
set -euo pipefail

: "${SERVICE_DB_PASSWORD:?SERVICE_DB_PASSWORD must be set}"

SERVICES=(user product inventory order orchestrator payment shipping notification)

for svc in "${SERVICES[@]}"; do
  echo "Creating database ${svc}_db with role ${svc}_svc"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<EOSQL
CREATE ROLE ${svc}_svc LOGIN PASSWORD '${SERVICE_DB_PASSWORD}';
CREATE DATABASE ${svc}_db OWNER ${svc}_svc;
REVOKE ALL ON DATABASE ${svc}_db FROM PUBLIC;
EOSQL
done
