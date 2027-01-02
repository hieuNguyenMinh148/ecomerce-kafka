#!/usr/bin/env bash
# Stops local infrastructure. Pass --volumes to also delete all data.
set -euo pipefail
cd "$(dirname "$0")/.."
if [ "${1:-}" = "--volumes" ]; then
  docker compose --profile tools --profile observability down --volumes
else
  docker compose --profile tools --profile observability down
fi
