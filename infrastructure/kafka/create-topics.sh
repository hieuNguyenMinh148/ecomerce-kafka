#!/usr/bin/env bash
# Creates every topic with its non-blocking retry topics and dead letter topic.
# Naming matches common-events Topics: <topic>, <topic>-retry-0..2, <topic>-dlt.
set -euo pipefail

BOOTSTRAP="${KAFKA_BOOTSTRAP:-kafka:19092}"
PARTITIONS="${TOPIC_PARTITIONS:-3}"
REPLICATION="${TOPIC_REPLICATION_FACTOR:-1}"
KAFKA_TOPICS="/opt/kafka/bin/kafka-topics.sh"

DAY_MS=86400000

create() {
  local name="$1" retention_days="$2"
  "$KAFKA_TOPICS" --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
    --topic "$name" \
    --partitions "$PARTITIONS" \
    --replication-factor "$REPLICATION" \
    --config "retention.ms=$((retention_days * DAY_MS))"
}

# topic:retention-days
TOPICS=(
  "order.events:7"
  "order.commands:3"
  "inventory.commands:3"
  "inventory.events:7"
  "inventory.alerts:7"
  "payment.commands:3"
  "payment.events:7"
  "shipping.commands:3"
  "shipping.events:7"
  "product.events:7"
  "user.events:7"
  "audit.events:7"
)

for entry in "${TOPICS[@]}"; do
  topic="${entry%%:*}"
  days="${entry##*:}"
  create "$topic" "$days"
  for i in 0 1 2; do
    create "${topic}-retry-${i}" 1
  done
  create "${topic}-dlt" 14
done

echo "Topics ready:"
"$KAFKA_TOPICS" --bootstrap-server "$BOOTSTRAP" --list
