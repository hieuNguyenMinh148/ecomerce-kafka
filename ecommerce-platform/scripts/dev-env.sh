#!/usr/bin/env bash
# Loads local development settings into the CURRENT shell. Use "source", do not execute:
#   source scripts/dev-env.sh
# Requires .env (created by scripts/dev-up.sh) and openssl.
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

if [ ! -f "$ROOT/.env" ]; then
  echo "No .env found. Run scripts/dev-up.sh first." >&2
  return 1 2>/dev/null || exit 1
fi

set -a
# shellcheck disable=SC1091
. "$ROOT/.env"
set +a

export APP_ENV=local
# All local services share the development password of the per-service database roles.
export DB_PASSWORD="$SERVICE_DB_PASSWORD"

# Development JWT signing key. Stored outside git (*.pem is ignored). Production uses AWS Secrets Manager.
KEY_FILE="$ROOT/.dev-jwt-private.pem"
if [ ! -f "$KEY_FILE" ]; then
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$KEY_FILE" 2>/dev/null
  chmod 600 "$KEY_FILE"
fi
JWT_PRIVATE_KEY="$(cat "$KEY_FILE")"
export JWT_PRIVATE_KEY

# First SUPER_ADMIN (created by user-service on startup if it does not exist yet).
export BOOTSTRAP_ADMIN_EMAIL="${BOOTSTRAP_ADMIN_EMAIL:-admin@example.local}"
if [ -z "${BOOTSTRAP_ADMIN_PASSWORD:-}" ]; then
  BOOTSTRAP_ADMIN_PASSWORD="Adm1n-$(LC_ALL=C tr -dc 'a-f0-9' </dev/urandom | head -c 12)"
  export BOOTSTRAP_ADMIN_PASSWORD
  echo "Bootstrap admin: $BOOTSTRAP_ADMIN_EMAIL / $BOOTSTRAP_ADMIN_PASSWORD  (valid in this shell only)"
fi

# Shared secret that signs payment-provider webhooks (production: AWS Secrets Manager).
if [ -z "${PAYMENT_WEBHOOK_SECRET:-}" ]; then
  PAYMENT_WEBHOOK_SECRET="whsec-$(LC_ALL=C tr -dc 'a-f0-9' </dev/urandom | head -c 32)"
  export PAYMENT_WEBHOOK_SECRET
fi
