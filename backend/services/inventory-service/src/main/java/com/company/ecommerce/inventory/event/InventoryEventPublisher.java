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

    /**
     * Answers a saga command on inventory.events. The reply keeps the command's saga and correlation ids and points
     * back to it (causation), so one order can be followed across services in the logs.
     */
    public void reply(String eventType, UUID orderId, Object payload, EventEnvelope<?> command) {
        String id = orderId.toString();
        EventEnvelope<Object> envelope = EventEnvelope.create(eventType, 1, id, 0, command.correlationId(),
                command.eventId().toString(), command.sagaId(), payload);
        outbox.publish(new OutboxMessage(Topics.INVENTORY_EVENTS, "Reservation", id, id, envelope));
    }
}
