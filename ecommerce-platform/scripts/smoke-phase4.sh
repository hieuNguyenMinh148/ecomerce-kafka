#!/usr/bin/env bash
# End-to-end check of the whole order saga through the real HTTP APIs.
# All services except cart must be running (./scripts/run-all.sh) and this shell must have run:
#   source scripts/dev-env.sh
# Scenarios: A) order, confirm, cancel, refund, restock   B) card declined   C) ship, refused cancel, deliver
#            D) flaky carrier, shipment retried with backoff
set -euo pipefail

command -v jq >/dev/null || { echo "jq is required (apt install jq / brew install jq)"; exit 1; }
: "${BOOTSTRAP_ADMIN_EMAIL:?run: source scripts/dev-env.sh}"
: "${BOOTSTRAP_ADMIN_PASSWORD:?run: source scripts/dev-env.sh}"

USER_URL="${USER_URL:-http://localhost:8081}"
PRODUCT_URL="${PRODUCT_URL:-http://localhost:8082}"
INVENTORY_URL="${INVENTORY_URL:-http://localhost:8083}"
ORDER_URL="${ORDER_URL:-http://localhost:8085}"
PAYMENT_URL="${PAYMENT_URL:-http://localhost:8086}"
SHIPPING_URL="${SHIPPING_URL:-http://localhost:8087}"
NOTIFICATION_URL="${NOTIFICATION_URL:-http://localhost:8088}"
ORCHESTRATOR_URL="${ORCHESTRATOR_URL:-http://localhost:8089}"

SUFFIX="$(date +%s)"
CUSTOMER_EMAIL="e2e-$SUFFIX@example.test"
CUSTOMER_PASSWORD="Passw0rd123"

step() { printf '\n== %s\n' "$*" >&2; }
note() { printf '  %s\n' "$*" >&2; }
fail() { printf '  FAILED: %s\n' "$*" >&2; exit 1; }
json() { curl -fsS -H "Content-Type: application/json" "$@"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

# poll "<what>" <seconds> '<jq filter>' <curl args...>   succeeds as soon as the filter is true
poll() {
  local what="$1" timeout="$2" filter="$3"; shift 3
  local end=$((SECONDS + timeout))
  while [ "$SECONDS" -lt "$end" ]; do
    if curl -fsS "$@" 2>/dev/null | jq -e "$filter" >/dev/null 2>&1; then
      note "ok: $what"
      return 0
    fi
    sleep 1
  done
  fail "timed out waiting for: $what"
}

step "Setup: admin login, customer, category"
ADMIN_TOKEN="$(json -X POST "$USER_URL/api/auth/login" \
  -d "{\"email\":\"$BOOTSTRAP_ADMIN_EMAIL\",\"password\":\"$BOOTSTRAP_ADMIN_PASSWORD\"}" | jq -r .accessToken)"
ADMIN=(-H "Authorization: Bearer $ADMIN_TOKEN")
json -X POST "$USER_URL/api/auth/register" \
  -d "{\"email\":\"$CUSTOMER_EMAIL\",\"password\":\"$CUSTOMER_PASSWORD\",\"fullName\":\"E2E Customer\"}" >/dev/null
CUSTOMER_TOKEN="$(json -X POST "$USER_URL/api/auth/login" \
  -d "{\"email\":\"$CUSTOMER_EMAIL\",\"password\":\"$CUSTOMER_PASSWORD\"}" | jq -r .accessToken)"
CUSTOMER=(-H "Authorization: Bearer $CUSTOMER_TOKEN")
CATEGORY_ID="$(json "${ADMIN[@]}" -X POST "$PRODUCT_URL/api/admin/categories" \
  -d "{\"name\":\"E2E $SUFFIX\",\"slug\":\"e2e-$SUFFIX\",\"sortOrder\":0,\"active\":true}" | jq -r .id)"
note "customer $CUSTOMER_EMAIL"

create_product() {  # <sku-suffix> <price> -> prints the product id, after giving it 10 units of stock
  local id
  id="$(json "${ADMIN[@]}" -X POST "$PRODUCT_URL/api/admin/products" \
    -d "{\"sku\":\"E2E-$SUFFIX-$1\",\"name\":\"E2E $1\",\"price\":$2,\"currency\":\"VND\",\"categoryId\":\"$CATEGORY_ID\",\"status\":\"ACTIVE\",\"images\":[]}" \
    | jq -r .id)"
  local attempt
  for attempt in $(seq 1 30); do
    if json "${ADMIN[@]}" -X POST "$INVENTORY_URL/api/admin/inventory/$id/adjust" \
        -d '{"delta":10,"reason":"e2e"}' >/dev/null 2>&1; then
      break
    fi
    [ "$attempt" -eq 30 ] && fail "stock row for $id never appeared (is the product.events topic consumed?)"
    sleep 1
  done
  echo "$id"
}

place_order() {  # <productId> <quantity> <address line> -> prints the order id
  local body="{\"items\":[{\"productId\":\"$1\",\"quantity\":$2}],\"shippingAddress\":{\"recipientName\":\"An\",\"phone\":\"0901234567\",\"addressLine\":\"$3\",\"province\":\"Ho Chi Minh\"}}"
  json "${CUSTOMER[@]}" -H "Idempotency-Key: e2e-$SUFFIX-$RANDOM$RANDOM" -X POST "$ORDER_URL/api/orders" -d "$body" | jq -r .id
}

order_is()    { poll "order $1 is $2" "${3:-40}" ".order.status == \"$2\"" "${CUSTOMER[@]}" "$ORDER_URL/api/orders/$1"; }
saga_is()     { poll "saga of $1 is $2" "${3:-30}" ".saga.state == \"$2\"" "${ADMIN[@]}" "$ORCHESTRATOR_URL/api/admin/sagas/orders/$1"; }
payment_is()  { poll "payment of $1 is $2" 30 ".payment.status == \"$2\"" "${ADMIN[@]}" "$PAYMENT_URL/api/admin/payments/orders/$1"; }
shipment_is() { poll "shipment of $1 is $2" 30 ".shipment.status == \"$2\"" "${ADMIN[@]}" "$SHIPPING_URL/api/admin/shipments/orders/$1"; }
stock_is()    { poll "stock of $1: $2" 30 "$2" "${ADMIN[@]}" "$INVENTORY_URL/api/admin/inventory/$1"; }
notified()    { poll "customer got a $1 e-mail" 30 ".content | map(.type) | index(\"$1\") != null" "${CUSTOMER[@]}" "$NOTIFICATION_URL/api/notifications"; }

# ---------------------------------------------------------------------------------------------------------------
step "A. Order is confirmed, then cancelled: refund, parcel stopped, goods back on the shelf"
PRODUCT_A="$(create_product A 199000)"
ORDER_A="$(place_order "$PRODUCT_A" 2 "1 Main St")"
order_is "$ORDER_A" CONFIRMED
saga_is "$ORDER_A" COMPLETED
payment_is "$ORDER_A" SUCCEEDED
shipment_is "$ORDER_A" CREATED
stock_is "$PRODUCT_A" '.available == 8 and .reserved == 0'
notified ORDER_CONFIRMED

[ "$(code "${CUSTOMER[@]}" -X POST "$ORDER_URL/api/orders/$ORDER_A/cancel")" = "202" ] || fail "cancel was not accepted"
order_is "$ORDER_A" CANCELLED
saga_is "$ORDER_A" CANCELLED
payment_is "$ORDER_A" REFUNDED
shipment_is "$ORDER_A" CANCELLED
stock_is "$PRODUCT_A" '.available == 10 and .reserved == 0'
notified ORDER_CANCELLED

# ---------------------------------------------------------------------------------------------------------------
step "B. Card declined: stock is given back and the order is cancelled (amount ending .13 is declined by the mock)"
PRODUCT_B="$(create_product B 150000.13)"
ORDER_B="$(place_order "$PRODUCT_B" 1 "2 Main St")"
order_is "$ORDER_B" CANCELLED
saga_is "$ORDER_B" CANCELLED
payment_is "$ORDER_B" FAILED
stock_is "$PRODUCT_B" '.available == 10 and .reserved == 0'
notified PAYMENT_FAILED

# ---------------------------------------------------------------------------------------------------------------
step "C. Shipped order cannot be cancelled; delivery completes the order"
PRODUCT_C="$(create_product C 120000)"
ORDER_C="$(place_order "$PRODUCT_C" 1 "3 Main St")"
order_is "$ORDER_C" CONFIRMED
SHIPMENT_C="$(json "${ADMIN[@]}" "$SHIPPING_URL/api/admin/shipments/orders/$ORDER_C" | jq -r .shipment.id)"
TRACKING_C="$(json "${ADMIN[@]}" "$SHIPPING_URL/api/admin/shipments/orders/$ORDER_C" | jq -r .shipment.trackingNumber)"
ship() { json "${ADMIN[@]}" -X PATCH "$SHIPPING_URL/api/admin/shipments/$SHIPMENT_C/status" -d "{\"status\":\"$1\"}" >/dev/null; }
ship PICKED_UP
order_is "$ORDER_C" SHIPPED
[ "$(code "${CUSTOMER[@]}" -X POST "$ORDER_URL/api/orders/$ORDER_C/cancel")" = "422" ] \
  || fail "cancelling a shipped order should answer 422"
note "ok: cancelling a shipped order is refused (422)"
ship IN_TRANSIT
ship OUT_FOR_DELIVERY
ship DELIVERED
order_is "$ORDER_C" DELIVERED
notified ORDER_DELIVERED
poll "public tracking shows DELIVERED" 10 '.status == "DELIVERED"' "$SHIPPING_URL/api/shipping/track/$TRACKING_C"

# ---------------------------------------------------------------------------------------------------------------
step "D. Flaky carrier: the shipment is retried with backoff and the order still completes"
PRODUCT_D="$(create_product D 90000)"
ORDER_D="$(place_order "$PRODUCT_D" 1 "4 Main St [flaky]")"
order_is "$ORDER_D" CONFIRMED 120
poll "the saga needed two retries" 10 '.saga.retryCount == 2' "${ADMIN[@]}" "$ORCHESTRATOR_URL/api/admin/sagas/orders/$ORDER_D"

printf '\nPHASE 4 END-TO-END OK\n'
