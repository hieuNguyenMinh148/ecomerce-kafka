package com.company.ecommerce.payment.event;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventSerializationException;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.observability.CorrelationContext;
import com.company.ecommerce.payment.service.PaymentService;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/** Reads RequestPayment and RefundPayment. Idempotency is handled inside {@link PaymentService}. */
@Component
public class PaymentCommandsListener {

    private final PaymentService paymentService;

    public PaymentCommandsListener(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @RetryableTopic(attempts = "4", backoff = @Backoff(delay = 1000, multiplier = 5.0, maxDelay = 60000),
            autoCreateTopics = "false", topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            exclude = EventSerializationException.class)
    @KafkaListener(topics = Topics.PAYMENT_COMMANDS, groupId = PaymentService.CONSUMER)
    public void onCommand(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> command = EventJson.read(record.value());
        try (CorrelationContext.Scope ignored = CorrelationContext.open(command.correlationId())) {
            switch (command.eventType()) {
                case EventTypes.REQUEST_PAYMENT -> paymentService.handleRequestPayment(command);
                case EventTypes.REFUND_PAYMENT -> paymentService.handleRefund(command);
                default -> { /* not a payment command */ }
            }
        }
    }
}
