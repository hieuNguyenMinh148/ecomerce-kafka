package com.company.ecommerce.inventory.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventSerializationException;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.ProductPayload;
import com.company.ecommerce.common.observability.CorrelationContext;
import com.company.ecommerce.common.outbox.IdempotentConsumer;
import com.company.ecommerce.inventory.service.InventoryService;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/**
 * Creates a stock row when a product is created. The offset is committed only after the handler (and its inbox
 * row) committed, so a crash re-delivers the message and the inbox filters the duplicate. Failures are retried
 * on product.events-retry-0..2 and then parked in product.events-dlt.
 */
@Component
public class ProductEventsListener {

    static final String CONSUMER = "inventory-service.product-events";

    private final IdempotentConsumer idempotentConsumer;
    private final InventoryService inventoryService;

    public ProductEventsListener(IdempotentConsumer idempotentConsumer, InventoryService inventoryService) {
        this.idempotentConsumer = idempotentConsumer;
        this.inventoryService = inventoryService;
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.PRODUCT_EVENTS, groupId = CONSUMER)
    public void onMessage(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> envelope = EventJson.read(record.value());
        if (!EventTypes.PRODUCT_CREATED.equals(envelope.eventType())) {
            return;
        }
        try (CorrelationContext.Scope ignored = CorrelationContext.open(envelope.correlationId())) {
            ProductPayload payload = envelope.payloadAs(ProductPayload.class);
            idempotentConsumer.process(CONSUMER, envelope.eventId(),
                    () -> inventoryService.createStockIfAbsent(payload.productId(), payload.sku()));
        }
    }
}
