package com.company.ecommerce.orchestrator.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import com.company.ecommerce.orchestrator.entity.Saga;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

/**
 * Writes saga commands to the outbox (same transaction as the state change). The envelope id is derived from
 * (saga, step, attempt), so building the same command twice yields the same id: a replayed handler cannot create
 * a second command, and participants can de-duplicate by that id.
 */
@Component
public class SagaCommandSender {

    private final OutboxPublisher outbox;

    public SagaCommandSender(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    public void send(Saga saga, String topic, String commandType, Object payload, String step, int attempt) {
        UUID commandId = UUID.nameUUIDFromBytes(
                (saga.getId() + ":" + step + ":" + attempt).getBytes(StandardCharsets.UTF_8));
        String orderId = saga.getOrderId().toString();
        String correlationId = OutboxPublisher.currentCorrelationId() != null
                ? OutboxPublisher.currentCorrelationId() : orderId;

        EventEnvelope<Object> envelope = new EventEnvelope<>(commandId, commandType, 1, orderId,
                saga.getVersion(), Instant.now(), correlationId, null, saga.getId().toString(), payload);
        outbox.publish(new OutboxMessage(topic, "Saga", orderId, orderId, envelope));
    }
}
