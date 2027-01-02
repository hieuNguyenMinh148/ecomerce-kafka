package com.company.ecommerce.inventory.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventSerializationException;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.observability.CorrelationContext;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/** Reads saga commands. Unexpected errors are retried on inventory.commands-retry-0..2, then parked in the DLT. */
@Component
public class InventoryCommandsListener {

    private final InventoryCommandHandler handler;

    public InventoryCommandsListener(InventoryCommandHandler handler) {
        this.handler = handler;
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.INVENTORY_COMMANDS, groupId = InventoryCommandHandler.CONSUMER)
    public void onCommand(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> command = EventJson.read(record.value());
        try (CorrelationContext.Scope ignored = CorrelationContext.open(command.correlationId())) {
            handler.handle(command);
        }
    }
}
