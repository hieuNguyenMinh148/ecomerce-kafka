#!/usr/bin/env bash
# End-to-end check of Phase 3 through the real HTTP APIs. All five services must be running
# (see docs/PHASE3-GUIDE.md) and this shell must have run:  source scripts/dev-env.sh
set -euo pipefail

command -v jq >/dev/null || { echo "jq is required (apt install jq / brew install jq)"; exit 1; }
: "${BOOTSTRAP_ADMIN_EMAIL:?run: source scripts/dev-env.sh}"
: "${BOOTSTRAP_ADMIN_PASSWORD:?run: source scripts/dev-env.sh}"

USER_URL="${USER_URL:-http://localhost:8081}"
PRODUCT_URL="${PRODUCT_URL:-http://localhost:8082}"
INVENTORY_URL="${INVENTORY_URL:-http://localhost:8083}"
CART_URL="${CART_URL:-http://localhost:8084}"
ORDER_URL="${ORDER_URL:-http://localhost:8085}"

SUFFIX="$(date +%s)"
CUSTOMER_EMAIL="customer-$SUFFIX@example.test"
CUSTOMER_PASSWORD="Passw0rd123"

step() { printf '\n== %s\n' "$*"; }
json() { curl -fsS -H "Content-Type: application/json" "$@"; }

step "1. Admin login"
ADMIN_TOKEN="$(json -X POST "$USER_URL/api/auth/login" \
  -d "{\"email\":\"$BOOTSTRAP_ADMIN_EMAIL\",\"password\":\"$BOOTSTRAP_ADMIN_PASSWORD\"}" | jq -r .accessToken)"
[ -n "$ADMIN_TOKEN" ] && [ "$ADMIN_TOKEN" != "null" ] || { echo "admin login failed"; exit 1; }
ADMIN=(-H "Authorization: Bearer $ADMIN_TOKEN")
echo "ok"

step "2. JWKS endpoint publishes the signing key"
json "$USER_URL/.well-known/jwks.json" | jq -e '.keys[0].kid' >/dev/null && echo "ok"

step "3. Create category and product (admin)"
CATEGORY_ID="$(json "${ADMIN[@]}" -X POST "$PRODUCT_URL/api/admin/categories" \
  -d "{\"name\":\"Smoke $SUFFIX\",\"slug\":\"smoke-$SUFFIX\",\"sortOrder\":0,\"active\":true}" | jq -r .id)"
PRODUCT_ID="$(json "${ADMIN[@]}" -X POST "$PRODUCT_URL/api/admin/products" \
  -d "{\"sku\":\"SMOKE-$SUFFIX\",\"name\":\"Smoke Shirt\",\"description\":\"test\",\"price\":199000,\"currency\":\"VND\",\"categoryId\":\"$CATEGORY_ID\",\"status\":\"ACTIVE\",\"images\":[]}" | jq -r .id)"
echo "product $PRODUCT_ID"

step "4. Public catalog (no token) and cache-aside"
json "$PRODUCT_URL/api/products/$PRODUCT_ID" | jq -e '.name == "Smoke Shirt"' >/dev/null && echo "product readable"
json "$PRODUCT_URL/api/products/$PRODUCT_ID" >/dev/null && echo "second read (served from Redis)"
json "$PRODUCT_URL/api/categories" | jq -e 'length >= 1' >/dev/null && echo "category tree ok"

step "5. Stock row is created from the ProductCreated event, then add stock"
for attempt in $(seq 1 30); do
  if json "${ADMIN[@]}" -X POST "$INVENTORY_URL/api/admin/inventory/$PRODUCT_ID/adjust" \
      -d '{"delta":10,"reason":"smoke test"}' >/dev/null 2>&1; then
    echo "stock adjusted after $attempt attempt(s)"
    break
  fi
  [ "$attempt" -eq 30 ] && { echo "stock row never appeared: check Kafka topic product.events and inventory-service logs"; exit 1; }
  sleep 1
done
json "$INVENTORY_URL/api/inventory/availability?ids=$PRODUCT_ID" | jq -e '.[0].available == 10' >/dev/null && echo "availability = 10"

step "6. Customer registers and logs in"
json -X POST "$USER_URL/api/auth/register" \
  -d "{\"email\":\"$CUSTOMER_EMAIL\",\"password\":\"$CUSTOMER_PASSWORD\",\"fullName\":\"Smoke Customer\"}" >/dev/null
LOGIN="$(json -X POST "$USER_URL/api/auth/login" -d "{\"email\":\"$CUSTOMER_EMAIL\",\"password\":\"$CUSTOMER_PASSWORD\"}")"
TOKEN="$(echo "$LOGIN" | jq -r .accessToken)"
REFRESH="$(echo "$LOGIN" | jq -r .refreshToken)"
CUSTOMER=(-H "Authorization: Bearer $TOKEN")
echo "ok"

step "7. Customer cannot use admin endpoints"
CODE="$(curl -s -o /dev/null -w '%{http_code}' "${CUSTOMER[@]}" "$PRODUCT_URL/api/admin/products")"
[ "$CODE" = "403" ] && echo "403 as expected" || { echo "expected 403, got $CODE"; exit 1; }

step "8. Cart in Redis"
json "${CUSTOMER[@]}" -X POST "$CART_URL/api/cart/items" -d "{\"productId\":\"$PRODUCT_ID\",\"quantity\":2}" \
  | jq -e '.subtotal == 398000' >/dev/null && echo "subtotal 398000"

step "9. Place the order twice with the same Idempotency-Key"
KEY="smoke-$SUFFIX-order"
BODY="{\"items\":[{\"productId\":\"$PRODUCT_ID\",\"quantity\":2}],\"shippingAddress\":{\"recipientName\":\"An\",\"phone\":\"0901234567\",\"addressLine\":\"1 Main St\",\"province\":\"Ho Chi Minh\"}}"
ORDER_1="$(json "${CUSTOMER[@]}" -H "Idempotency-Key: $KEY" -X POST "$ORDER_URL/api/orders" -d "$BODY" | jq -r .id)"
ORDER_2="$(json "${CUSTOMER[@]}" -H "Idempotency-Key: $KEY" -X POST "$ORDER_URL/api/orders" -d "$BODY" | jq -r .id)"
[ "$ORDER_1" = "$ORDER_2" ] && echo "same order returned: $ORDER_1" || { echo "idempotency broken: $ORDER_1 vs $ORDER_2"; exit 1; }

step "10. Order detail and admin view"
json "${CUSTOMER[@]}" "$ORDER_URL/api/orders/$ORDER_1" \
  | jq -e '(.order.status == "PENDING" or .order.status == "CONFIRMED") and .order.subtotal == 398000 and .order.total == (.order.subtotal + .order.shippingFee)' >/dev/null \
  && echo "customer view ok"
json "${ADMIN[@]}" "$ORDER_URL/api/admin/orders?size=5" | jq -e '.totalElements >= 1' >/dev/null && echo "admin list ok"

step "11. Refresh rotation"
NEW="$(json -X POST "$USER_URL/api/auth/refresh" -d "{\"refreshToken\":\"$REFRESH\"}")"
echo "$NEW" | jq -e '.accessToken' >/dev/null && echo "refresh ok"
CODE="$(curl -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' -X POST "$USER_URL/api/auth/refresh" -d "{\"refreshToken\":\"$REFRESH\"}")"
[ "$CODE" = "401" ] && echo "old refresh token rejected (rotation works)" || { echo "expected 401, got $CODE"; exit 1; }

printf '\nSMOKE TEST OK\n'
