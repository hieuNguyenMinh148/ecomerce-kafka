package com.company.ecommerce.shipping.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventSerializationException;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.observability.CorrelationContext;
import com.company.ecommerce.shipping.service.ShipmentService;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/** Reads CreateShipment and CancelShipment from the saga. */
@Component
public class ShippingCommandsListener {

    private final ShipmentService shipmentService;

    public ShippingCommandsListener(ShipmentService shipmentService) {
        this.shipmentService = shipmentService;
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.SHIPPING_COMMANDS, groupId = ShipmentService.CONSUMER)
    public void onCommand(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> command = EventJson.read(record.value());
        try (CorrelationContext.Scope ignored = CorrelationContext.open(command.correlationId())) {
            switch (command.eventType()) {
                case EventTypes.CREATE_SHIPMENT -> shipmentService.handleCreateShipment(command);
                case EventTypes.CANCEL_SHIPMENT -> shipmentService.handleCancelShipment(command);
                default -> { /* not a shipping command */ }
            }
        }
    }
}
