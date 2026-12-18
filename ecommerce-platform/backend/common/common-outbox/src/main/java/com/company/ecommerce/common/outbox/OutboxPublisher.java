package com.company.ecommerce.common.outbox;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventHeaders;
import com.company.ecommerce.common.events.EventJson;
import org.slf4j.MDC;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes an event to the outbox table. Must be called inside the same transaction as the business change,
 * otherwise it fails fast (the whole point of the pattern).
 */
public class OutboxPublisher {

    private final OutboxRepository repository;

    public OutboxPublisher(OutboxRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(OutboxMessage message) {
        EventEnvelope<?> envelope = message.envelope();

        Map<String, String> headers = new LinkedHashMap<>();
        if (envelope.correlationId() != null) {
            headers.put(EventHeaders.CORRELATION_ID, envelope.correlationId());
        }
        if (envelope.sagaId() != null) {
            headers.put(EventHeaders.SAGA_ID, envelope.sagaId());
        }

        repository.insert(message, EventJson.write(envelope), EventJson.toJson(headers));
    }

    /** Correlation id of the current request/listener, to pass into {@link EventEnvelope#create}. */
    public static String currentCorrelationId() {
        return MDC.get(EventHeaders.MDC_CORRELATION_ID);
    }
}
