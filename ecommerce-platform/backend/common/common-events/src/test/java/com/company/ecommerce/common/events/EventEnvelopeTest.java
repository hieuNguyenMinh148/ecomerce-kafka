package com.company.ecommerce.common.events;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EventEnvelopeTest {

    record OrderPayload(String orderId, int quantity) {
    }

    @Test
    void roundTripKeepsAllFields() {
        EventEnvelope<OrderPayload> original = EventEnvelope.create(
                "OrderCreated", 1, "order-1", 3L, "corr-12345678", "cause-1", "saga-1",
                new OrderPayload("order-1", 2));

        String json = EventJson.write(original);
        EventEnvelope<JsonNode> read = EventJson.read(json);

        assertThat(read.eventId()).isEqualTo(original.eventId());
        assertThat(read.eventType()).isEqualTo("OrderCreated");
        assertThat(read.eventVersion()).isEqualTo(1);
        assertThat(read.aggregateId()).isEqualTo("order-1");
        assertThat(read.aggregateVersion()).isEqualTo(3L);
        assertThat(read.correlationId()).isEqualTo("corr-12345678");
        assertThat(read.sagaId()).isEqualTo("saga-1");
        assertThat(read.occurredAt()).isEqualTo(original.occurredAt());
        assertThat(read.payloadAs(OrderPayload.class)).isEqualTo(new OrderPayload("order-1", 2));
    }

    @Test
    void unknownFieldsAreIgnored() {
        String json = """
                {"eventId":"11111111-1111-1111-1111-111111111111","eventType":"X","eventVersion":2,
                 "aggregateId":"a","aggregateVersion":1,"occurredAt":"2026-12-13T10:15:30Z",
                 "futureField":"ignored","payload":{"a":1}}
                """;

        EventEnvelope<JsonNode> read = EventJson.read(json);

        assertThat(read.eventVersion()).isEqualTo(2);
        assertThat(read.payload().get("a").asInt()).isEqualTo(1);
    }

    @Test
    void topicHelpersFollowNamingConvention() {
        assertThat(Topics.retryTopic(Topics.ORDER_EVENTS, 0)).isEqualTo("order.events-retry-0");
        assertThat(Topics.deadLetterTopic(Topics.ORDER_EVENTS)).isEqualTo("order.events-dlt");
    }
}
