package com.company.ecommerce.common.outbox;

import java.util.UUID;

/** A row read back from the outbox table by the relay. */
public record OutboxRecord(
        long id,
        UUID eventId,
        String eventType,
        int eventVersion,
        String topic,
        String partitionKey,
        String payload,
        String headers,
        int attempts) {
}
