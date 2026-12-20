package com.company.ecommerce.order.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventSerializationException;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.OrderMessages;
import com.company.ecommerce.common.observability.CorrelationContext;
import com.company.ecommerce.common.outbox.IdempotentConsumer;
import com.company.ecommerce.order.service.OrderLifecycleService;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/** Applies MarkOrderConfirmed / CancelOrder from the saga, once per command id. */
@Component
public class OrderCommandsListener {

    static final String CONSUMER = "order-service.order-commands";

    private final IdempotentConsumer idempotentConsumer;
    private final OrderLifecycleService lifecycle;

    public OrderCommandsListener(IdempotentConsumer idempotentConsumer, OrderLifecycleService lifecycle) {
        this.idempotentConsumer = idempotentConsumer;
        this.lifecycle = lifecycle;
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.ORDER_COMMANDS, groupId = CONSUMER)
    public void onCommand(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> command = EventJson.read(record.value());
        try (CorrelationContext.Scope ignored = CorrelationContext.open(command.correlationId())) {
            idempotentConsumer.process(CONSUMER, command.eventId(), () -> apply(command));
        }
    }

    private void apply(EventEnvelope<JsonNode> command) {
        switch (command.eventType()) {
            case EventTypes.MARK_ORDER_CONFIRMED -> lifecycle.confirm(
                    command.payloadAs(OrderMessages.MarkOrderConfirmed.class).orderId(), command);
            case EventTypes.CANCEL_ORDER -> {
                OrderMessages.CancelOrder cancel = command.payloadAs(OrderMessages.CancelOrder.class);
                lifecycle.cancel(cancel.orderId(), cancel.reason(), command);
            }
            default -> { /* not an order command */ }
        }
    }
}
