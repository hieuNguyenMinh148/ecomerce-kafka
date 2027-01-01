package com.company.ecommerce.shipping.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Writes shipping events to the outbox. Key = orderId, so one order's events stay in order. */
@Component
public class ShippingEventPublisher {

    private final OutboxPublisher outbox;

    public ShippingEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    /** Answer to a saga command: keeps the command's saga and correlation ids. */
    public void reply(String eventType, UUID orderId, Object payload, EventEnvelope<?> command) {
        send(eventType, orderId, 0, command.correlationId(), command.eventId().toString(), command.sagaId(),
                payload);
    }

    /** Event raised by a tracking update (no command behind it). */
    public void publish(String eventType, UUID orderId, long version, Object payload) {
        send(eventType, orderId, version, OutboxPublisher.currentCorrelationId(), null, null, payload);
    }

    private void send(String eventType, UUID orderId, long version, String correlationId, String causationId,
                      String sagaId, Object payload) {
        String id = orderId.toString();
        EventEnvelope<Object> envelope = EventEnvelope.create(eventType, 1, id, version, correlationId,
                causationId, sagaId, payload);
        outbox.publish(new OutboxMessage(Topics.SHIPPING_EVENTS, "Shipment", id, id, envelope));
    }
}
