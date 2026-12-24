package com.company.ecommerce.notification.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventSerializationException;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.observability.CorrelationContext;
import com.company.ecommerce.notification.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/**
 * Reads the four topics that carry customer-visible news. A message that fails (for example an order whose
 * OrderCreated has not been processed yet) goes to the retry topics and finally to the dead-letter topic;
 * it never blocks the other notifications.
 */
@Component
public class NotificationEventsListener {

    static final String USER_GROUP = "notification-service.user-events";
    static final String ORDER_GROUP = "notification-service.order-events";
    static final String PAYMENT_GROUP = "notification-service.payment-events";
    static final String SHIPPING_GROUP = "notification-service.shipping-events";

    private final NotificationService notificationService;

    public NotificationEventsListener(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.USER_EVENTS, groupId = USER_GROUP)
    public void onUserEvent(ConsumerRecord<String, String> record) {
        handle(USER_GROUP, record);
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.ORDER_EVENTS, groupId = ORDER_GROUP)
    public void onOrderEvent(ConsumerRecord<String, String> record) {
        handle(ORDER_GROUP, record);
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = PAYMENT_GROUP)
    public void onPaymentEvent(ConsumerRecord<String, String> record) {
        handle(PAYMENT_GROUP, record);
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.SHIPPING_EVENTS, groupId = SHIPPING_GROUP)
    public void onShippingEvent(ConsumerRecord<String, String> record) {
        handle(SHIPPING_GROUP, record);
    }

    private void handle(String group, ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> event = EventJson.read(record.value());
        try (CorrelationContext.Scope ignored = CorrelationContext.open(event.correlationId())) {
            notificationService.onEvent(group, event);
        }
    }
}
