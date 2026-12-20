#!/usr/bin/env bash
# Runs one service with the local development environment.
#   ./scripts/run-service.sh user-service
# First time (or after changing a common module) install the modules once:
#   mvn -f backend/pom.xml -DskipTests install
set -euo pipefail
SERVICE="${1:?usage: run-service.sh <user-service|product-service|inventory-service|cart-service|order-service>}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck disable=SC1091
source "$ROOT/scripts/dev-env.sh"
exec mvn -f "$ROOT/backend/pom.xml" -pl "services/$SERVICE" spring-boot:run
