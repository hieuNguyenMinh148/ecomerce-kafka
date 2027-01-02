package com.company.ecommerce.user.audit;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventSerializationException;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.security.AuditEntry;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

@Component
public class AuditEventsListener {

    static final String GROUP = "user-service.audit-events";

    private final AuditRepository audit;

    public AuditEventsListener(AuditRepository audit) {
        this.audit = audit;
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.AUDIT_EVENTS, groupId = GROUP)
    public void onAuditEvent(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> event = EventJson.read(record.value());
        AuditEntry entry = event.payloadAs(AuditEntry.class);
        audit.add(new AuditRecord(event.eventId(), entry.actorId(), entry.service(), entry.method(), entry.path(),
                entry.status(), event.correlationId(), event.occurredAt()));
    }
}
