#!/usr/bin/env bash
# Starts the local infrastructure. Creates .env with random passwords on first run.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ ! -f .env ]; then
  echo "Creating .env with random local passwords"
  rand() { LC_ALL=C tr -dc 'a-f0-9' </dev/urandom | head -c 24; }
  cat > .env <<ENV
POSTGRES_ADMIN_USER=postgres
POSTGRES_ADMIN_PASSWORD=$(rand)
SERVICE_DB_PASSWORD=$(rand)
REDIS_PASSWORD=$(rand)
GRAFANA_ADMIN_PASSWORD=$(rand)
ENV
fi

docker compose up -d --wait postgres redis kafka
docker compose up kafka-init
echo
echo "Infrastructure is up. Postgres :5432, Redis :6379, Kafka :9092"
echo "Optional: docker compose --profile tools up -d    (Kafka UI on :8090)"
echo "          docker compose --profile observability up -d  (Prometheus :9090, Grafana :3001, Jaeger :16686)"
