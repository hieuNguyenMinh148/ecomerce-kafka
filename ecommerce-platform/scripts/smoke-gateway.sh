#!/usr/bin/env bash
# Checks the front door (api-gateway on :8080) with the real stack running (./scripts/run-all.sh):
# authentication, role check, token revocation, CORS, correlation id, hidden actuator and rate limiting.
#   source scripts/dev-env.sh && ./scripts/smoke-gateway.sh
set -euo pipefail

command -v jq >/dev/null || { echo "jq is required"; exit 1; }
: "${BOOTSTRAP_ADMIN_EMAIL:?run: source scripts/dev-env.sh}"
: "${BOOTSTRAP_ADMIN_PASSWORD:?run: source scripts/dev-env.sh}"

GATEWAY="${GATEWAY:-http://localhost:8080}"
SUFFIX="$(date +%s)"
EMAIL="gw-$SUFFIX@example.test"
PASSWORD="Passw0rd123"

step() { printf '\n== %s\n' "$*"; }
ok()   { printf '  ok: %s\n' "$*"; }
fail() { printf '  FAILED: %s\n' "$*"; exit 1; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
expect_code() {  # <expected> <description> <curl args...>
  local expected="$1" what="$2"; shift 2
  local actual; actual="$(code "$@")"
  [ "$actual" = "$expected" ] && ok "$what ($actual)" || fail "$what: expected $expected, got $actual"
}
json() { curl -fsS -H "Content-Type: application/json" "$@"; }

step "1. The gateway is up and the catalog is public"
expect_code 200 "health" "$GATEWAY/actuator/health"
expect_code 200 "catalog without a token" "$GATEWAY/api/products"

step "2. Protected paths need a token; actuator is hidden"
expect_code 401 "orders without a token" "$GATEWAY/api/orders"
expect_code 401 "prometheus without a token" "$GATEWAY/actuator/prometheus"

step "3. Customer: allowed on the API, refused on admin paths (decided by the gateway)"
json -X POST "$GATEWAY/api/auth/register" \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PASSWORD\",\"fullName\":\"Gateway Test\"}" >/dev/null
LOGIN="$(json -X POST "$GATEWAY/api/auth/login" -d "{\"email\":\"$EMAIL\",\"password\":\"$PASSWORD\"}")"
TOKEN="$(echo "$LOGIN" | jq -r .accessToken)"
REFRESH="$(echo "$LOGIN" | jq -r .refreshToken)"
expect_code 200 "customer lists own orders" -H "Authorization: Bearer $TOKEN" "$GATEWAY/api/orders"
expect_code 403 "customer on /api/admin/orders" -H "Authorization: Bearer $TOKEN" "$GATEWAY/api/admin/orders"

step "4. Staff reach admin paths"
ADMIN_TOKEN="$(json -X POST "$GATEWAY/api/auth/login" \
  -d "{\"email\":\"$BOOTSTRAP_ADMIN_EMAIL\",\"password\":\"$BOOTSTRAP_ADMIN_PASSWORD\"}" | jq -r .accessToken)"
expect_code 200 "admin lists orders" -H "Authorization: Bearer $ADMIN_TOKEN" "$GATEWAY/api/admin/orders"

step "5. Correlation id and CORS"
HEADERS="$(curl -s -D - -o /dev/null -H 'X-Correlation-Id: smoke-12345678' "$GATEWAY/api/products")"
echo "$HEADERS" | grep -qi '^x-correlation-id: smoke-12345678' && ok "client correlation id echoed" || fail "correlation id not echoed"
HEADERS="$(curl -s -D - -o /dev/null "$GATEWAY/api/products")"
echo "$HEADERS" | grep -qi '^x-correlation-id: ' && ok "correlation id generated" || fail "no correlation id generated"
HEADERS="$(curl -s -D - -o /dev/null -X OPTIONS -H 'Origin: http://localhost:3000' \
  -H 'Access-Control-Request-Method: GET' "$GATEWAY/api/products")"
echo "$HEADERS" | grep -qi '^access-control-allow-origin: http://localhost:3000' && ok "CORS preflight allowed" \
  || fail "CORS preflight not answered"

step "6. Logout revokes the token at the gateway, for every service"
# order-service never looks at the denylist: only the gateway can make this request fail.
expect_code 204 "logout" -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d "{\"refreshToken\":\"$REFRESH\"}" "$GATEWAY/api/auth/logout"
expect_code 401 "revoked token on order-service" -H "Authorization: Bearer $TOKEN" "$GATEWAY/api/orders"

step "7. Rate limiting (run last: it exhausts the login budget of this client for a few seconds)"
LIMITED=0
for _ in $(seq 1 40); do
  [ "$(code -X POST -H 'Content-Type: application/json' -d '{"refreshToken":"x"}' "$GATEWAY/api/auth/refresh")" = "429" ] \
    && LIMITED=$((LIMITED + 1))
done
[ "$LIMITED" -gt 0 ] && ok "$LIMITED of 40 rapid requests were answered with 429" || fail "no request was rate limited"

printf '\nGATEWAY CHECKS OK\n'
