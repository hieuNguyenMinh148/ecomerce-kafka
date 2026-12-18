#!/usr/bin/env bash
# Builds all backend modules and runs unit tests.
# Pass --with-it to also run integration tests (needs Docker for Testcontainers).
set -euo pipefail
cd "$(dirname "$0")/../backend"
if [ "${1:-}" = "--with-it" ]; then
  mvn -B verify
else
  mvn -B test
fi
