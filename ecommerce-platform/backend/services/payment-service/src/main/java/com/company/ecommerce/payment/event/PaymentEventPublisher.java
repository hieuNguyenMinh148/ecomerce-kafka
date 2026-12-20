package com.company.ecommerce.payment.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import com.company.ecommerce.payment.entity.Payment;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Writes payment events to the outbox. Key = orderId, so one order's events stay ordered. */
@Component
public class PaymentEventPublisher {

    private final OutboxPublisher outbox;

    public PaymentEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    /** Event about a stored payment: carries the saga and correlation ids saved with it. */
    public void publish(Payment payment, String eventType, Object payload) {
        send(eventType, payment.getOrderId(), payment.getVersion(), payment.getCorrelationId(), null,
                payment.getSagaId(), payload);
    }

    /** Answer to a command when there is no payment row to take the ids from. */
    public void reply(String eventType, UUID orderId, Object payload, EventEnvelope<?> command) {
        send(eventType, orderId, 0, command.correlationId(), command.eventId().toString(), command.sagaId(),
                payload);
    }

    private void send(String eventType, UUID orderId, long version, String correlationId, String causationId,
                      String sagaId, Object payload) {
        String id = orderId.toString();
        EventEnvelope<Object> envelope = EventEnvelope.create(eventType, 1, id, version, correlationId,
                causationId, sagaId, payload);
        outbox.publish(new OutboxMessage(Topics.PAYMENT_EVENTS, "Payment", id, id, envelope));
    }
}
