package com.company.ecommerce.inventory.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.ProductPayload;
import com.company.ecommerce.common.observability.CorrelationContext;
import com.company.ecommerce.common.outbox.IdempotentConsumer;
import com.company.ecommerce.inventory.service.InventoryService;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Creates a stock row when a product is created. The offset is committed only after the handler (and its inbox
 * row) committed, so a crash re-delivers the message and the inbox filters the duplicate.
 * Retry topics and the dead-letter topic are added in Phase 4.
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
