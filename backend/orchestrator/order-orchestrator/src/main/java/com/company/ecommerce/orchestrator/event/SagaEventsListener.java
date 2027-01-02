package com.company.ecommerce.orchestrator.event;

import com.company.ecommerce.common.events.EventSerializationException;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.orchestrator.service.SagaMessageRouter;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/**
 * One listener per topic the saga reads. Failures are retried without blocking the partition on
 * {@code <topic>-retry-0..2} (1s, 5s, 25s) and then parked in {@code <topic>-dlt}; unreadable messages go
 * straight to the DLT. The offset is committed only after the saga transaction committed.
 */
@Component
public class SagaEventsListener {

    static final String ORDER_EVENTS_GROUP = "order-orchestrator.order-events";
    static final String INVENTORY_EVENTS_GROUP = "order-orchestrator.inventory-events";
    static final String PAYMENT_EVENTS_GROUP = "order-orchestrator.payment-events";
    static final String SHIPPING_EVENTS_GROUP = "order-orchestrator.shipping-events";

    private final SagaMessageRouter router;

    public SagaEventsListener(SagaMessageRouter router) {
        this.router = router;
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.ORDER_EVENTS, groupId = ORDER_EVENTS_GROUP)
    public void onOrderEvent(ConsumerRecord<String, String> record) {
        router.route(ORDER_EVENTS_GROUP, record);
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.INVENTORY_EVENTS, groupId = INVENTORY_EVENTS_GROUP)
    public void onInventoryEvent(ConsumerRecord<String, String> record) {
        router.route(INVENTORY_EVENTS_GROUP, record);
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = PAYMENT_EVENTS_GROUP)
    public void onPaymentEvent(ConsumerRecord<String, String> record) {
        router.route(PAYMENT_EVENTS_GROUP, record);
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.SHIPPING_EVENTS, groupId = SHIPPING_EVENTS_GROUP)
    public void onShippingEvent(ConsumerRecord<String, String> record) {
        router.route(SHIPPING_EVENTS_GROUP, record);
    }
}
