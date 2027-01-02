package com.company.ecommerce.order.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventSerializationException;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.ShippingMessages;
import com.company.ecommerce.common.observability.CorrelationContext;
import com.company.ecommerce.common.outbox.IdempotentConsumer;
import com.company.ecommerce.order.service.OrderLifecycleService;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/**
 * Keeps the order status in step with the parcel: PICKED_UP makes the order SHIPPED, DELIVERED makes it DELIVERED.
 * An event that arrives too early (the saga has not confirmed the order yet) throws, so the whole message,
 * including its inbox row, rolls back and is retried on the retry topics.
 */
@Component
public class ShippingEventsListener {

    static final String CONSUMER = "order-service.shipping-events";

    private final IdempotentConsumer idempotentConsumer;
    private final OrderLifecycleService lifecycle;

    public ShippingEventsListener(IdempotentConsumer idempotentConsumer, OrderLifecycleService lifecycle) {
        this.idempotentConsumer = idempotentConsumer;
        this.lifecycle = lifecycle;
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.SHIPPING_EVENTS, groupId = CONSUMER)
    public void onEvent(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> event = EventJson.read(record.value());
        boolean relevant = EventTypes.SHIPMENT_STATUS_CHANGED.equals(event.eventType())
                || EventTypes.SHIPMENT_DELIVERED.equals(event.eventType());
        if (!relevant) {
            return;
        }
        try (CorrelationContext.Scope ignored = CorrelationContext.open(event.correlationId())) {
            idempotentConsumer.process(CONSUMER, event.eventId(), () -> apply(event));
        }
    }

    private void apply(EventEnvelope<JsonNode> event) {
        switch (event.eventType()) {
            case EventTypes.SHIPMENT_STATUS_CHANGED -> {
                ShippingMessages.ShipmentStatusChanged changed =
                        event.payloadAs(ShippingMessages.ShipmentStatusChanged.class);
                if ("PICKED_UP".equals(changed.status())) {
                    lifecycle.markShipped(changed.orderId());
                }
            }
            case EventTypes.SHIPMENT_DELIVERED -> lifecycle.markDelivered(
                    event.payloadAs(ShippingMessages.ShipmentDelivered.class).orderId(), event);
            default -> { /* other shipping events do not change the order */ }
        }
    }
}
