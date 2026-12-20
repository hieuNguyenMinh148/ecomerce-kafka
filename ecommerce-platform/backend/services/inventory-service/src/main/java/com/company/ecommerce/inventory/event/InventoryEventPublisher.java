package com.company.ecommerce.inventory.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.LowStockDetected;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class InventoryEventPublisher {

    private final OutboxPublisher outbox;

    public InventoryEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    public void publishLowStock(UUID productId, int available, int threshold, long version) {
        String id = productId.toString();
        EventEnvelope<LowStockDetected> envelope = EventEnvelope.create(
                EventTypes.LOW_STOCK_DETECTED, 1, id, version, OutboxPublisher.currentCorrelationId(), null, null,
                new LowStockDetected(productId, available, threshold));
        outbox.publish(new OutboxMessage(Topics.INVENTORY_ALERTS, "Stock", id, id, envelope));
    }
}
