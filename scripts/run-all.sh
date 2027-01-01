#!/usr/bin/env bash
# Starts the gateway and all services in the background (logs in .logs/, one file per service) and waits until they are healthy.
# Prerequisites: scripts/dev-up.sh (infrastructure) and "mvn -f backend/pom.xml -DskipTests install" (once).
#   ./scripts/run-all.sh        start
#   ./scripts/stop-all.sh       stop
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck disable=SC1091
source "$ROOT/scripts/dev-env.sh"
mkdir -p "$ROOT/.logs"

#Nhóm 1 – User service & Product development
#- user-service
#- product-service
#- inventory-service
#Nhóm 2 – Cart & Order
#- user-service
#- product-service
#- inventory-service
#- cart-service
#- order-service
#Nhóm 3 – Payment & Shipment
#- user-service
#- product-service
#- inventory-service
#- order-service
#- payment-service
#- shipping-service
#Nhóm 4 – E2E test & Integration tst
#Chỉ chạy khi cần
#- Cả 9 service
#- PostgreSQL
#- Kafka
#- Redis

# module path : name : port
SERVICES=(
  "api-gateway:api-gateway:8080"
  "services/user-service:user-service:8081"
  "services/product-service:product-service:8082"
  "services/inventory-service:inventory-service:8083"
#  "services/cart-service:cart-service:8084"
#  "services/order-service:order-service:8085"
#  "services/payment-service:payment-service:8086"
#  "services/shipping-service:shipping-service:8087"
#  "services/notification-service:notification-service:8088"
#  "orchestrator/order-orchestrator:order-orchestrator:8089"
)

for entry in "${SERVICES[@]}"; do
  IFS=: read -r module name port <<<"$entry"
  if [ -f "$ROOT/.logs/$name.pid" ] && kill -0 "$(cat "$ROOT/.logs/$name.pid")" 2>/dev/null; then
    echo "$name already running"
    continue
  fi
  echo "starting $name (port $port)"
  nohup mvn -q -f "$ROOT/backend/pom.xml" -pl "$module" spring-boot:run \
    > "$ROOT/.logs/$name.log" 2>&1 &
  echo $! > "$ROOT/.logs/$name.pid"
done

echo "waiting for the services to become healthy (up to 3 minutes)..."
deadline=$((SECONDS + 180))
for entry in "${SERVICES[@]}"; do
  IFS=: read -r module name port <<<"$entry"
  until curl -fsS "http://localhost:$port/actuator/health" >/dev/null 2>&1; do
    if [ $SECONDS -ge $deadline ]; then
      echo "TIMEOUT: $name did not become healthy. Last log lines:"
      tail -n 25 "$ROOT/.logs/$name.log"
      exit 1
    fi
    sleep 2
  done
  echo "  up: $name"
done
echo "All services are up. Logs: .logs/<service>.log"
