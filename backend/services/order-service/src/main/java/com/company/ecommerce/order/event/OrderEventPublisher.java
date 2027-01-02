package com.company.ecommerce.order.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Writes order outcome events (OrderConfirmed, OrderCancelled) to the outbox. Key = orderId. */
@Component
public class OrderEventPublisher {

    private final OutboxPublisher outbox;

    public OrderEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    public void publish(String eventType, UUID orderId, long aggregateVersion, Object payload,
                        EventEnvelope<?> cause) {
        String id = orderId.toString();
        EventEnvelope<Object> envelope = EventEnvelope.create(eventType, 1, id, aggregateVersion,
                cause.correlationId(), cause.eventId().toString(), cause.sagaId(), payload);
        outbox.publish(new OutboxMessage(Topics.ORDER_EVENTS, "Order", id, id, envelope));
    }
}
