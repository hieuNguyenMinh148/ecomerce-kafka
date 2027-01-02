package com.company.ecommerce.orchestrator.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.observability.CorrelationContext;
import com.company.ecommerce.common.outbox.IdempotentConsumer;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Component;

/**
 * Parses a Kafka record and runs the saga transition exactly once per event id: the inbox row, the saga change and
 * the outgoing command (outbox) commit together. A duplicate delivery is skipped by the inbox.
 */
@Component
public class SagaMessageRouter {

    private final IdempotentConsumer idempotentConsumer;
    private final SagaService sagaService;

    public SagaMessageRouter(IdempotentConsumer idempotentConsumer, SagaService sagaService) {
        this.idempotentConsumer = idempotentConsumer;
        this.sagaService = sagaService;
    }

    public void route(String consumerName, ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> envelope = EventJson.read(record.value());
        try (CorrelationContext.Scope ignored = CorrelationContext.open(envelope.correlationId())) {
            idempotentConsumer.process(consumerName, envelope.eventId(),
                    () -> sagaService.handle(envelope.eventType(), envelope));
        }
    }
}
