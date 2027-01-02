#!/usr/bin/env bash
# Plays the payment provider calling our webhook (mock provider), with a valid HMAC signature.
#   source scripts/dev-env.sh
#   ./scripts/payment-webhook.sh <providerReference> <SUCCEEDED|FAILED> [reason]
# A payment stays PENDING when the amount ends in .99 (mock rule); its providerReference is on
#   GET /api/admin/payments/orders/{orderId}
set -euo pipefail
REFERENCE="${1:?usage: payment-webhook.sh <providerReference> <SUCCEEDED|FAILED> [reason]}"
STATUS="${2:?usage: payment-webhook.sh <providerReference> <SUCCEEDED|FAILED> [reason]}"
REASON="${3:-}"
: "${PAYMENT_WEBHOOK_SECRET:?run: source scripts/dev-env.sh (same shell that started payment-service)}"
URL="${PAYMENT_URL:-http://localhost:8086}/api/payments/webhook/mock"

BODY="{\"providerReference\":\"$REFERENCE\",\"status\":\"$STATUS\",\"reason\":\"$REASON\"}"
SIGNATURE="$(printf '%s' "$BODY" | openssl dgst -sha256 -hmac "$PAYMENT_WEBHOOK_SECRET" -hex | sed 's/^.* //')"

curl -sS -o /dev/null -w "HTTP %{http_code}\n" -X POST "$URL" \
  -H "Content-Type: application/json" \
  -H "X-Signature: sha256=$SIGNATURE" \
  --data "$BODY"
