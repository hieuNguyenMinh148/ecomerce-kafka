package com.company.ecommerce.common.outbox;

import com.company.ecommerce.common.events.EventEnvelope;

/**
 * A message to publish through the outbox.
 *
 * @param partitionKey Kafka key; use the order id for saga topics so one order stays ordered
 */
public record OutboxMessage(
        String topic,
        String aggregateType,
        String aggregateId,
        String partitionKey,
        EventEnvelope<?> envelope) {
}
