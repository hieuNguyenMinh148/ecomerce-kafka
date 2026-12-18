package com.company.ecommerce.common.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.UUID;

/**
 * Envelope wrapped around every event and command published to Kafka.
 *
 * <p>Compatibility rule: inside one {@code eventVersion} only optional fields may be added.
 * Consumers must ignore unknown fields. A breaking change requires a new {@code eventVersion}.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventEnvelope<T>(
        UUID eventId,
        String eventType,
        int eventVersion,
        String aggregateId,
        long aggregateVersion,
        Instant occurredAt,
        String correlationId,
        String causationId,
        String sagaId,
        T payload) {

    public static <T> EventEnvelope<T> create(String eventType,
                                              int eventVersion,
                                              String aggregateId,
                                              long aggregateVersion,
                                              String correlationId,
                                              String causationId,
                                              String sagaId,
                                              T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, eventVersion, aggregateId,
                aggregateVersion, Instant.now(), correlationId, causationId, sagaId, payload);
    }

    /** Converts the payload (a JsonNode after {@link EventJson#read}) to a typed object. */
    public <P> P payloadAs(Class<P> type) {
        return EventJson.mapper().convertValue(payload, type);
    }
}
