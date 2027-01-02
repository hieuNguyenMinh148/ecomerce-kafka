package com.company.ecommerce.common.outbox;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventHeaders;
import com.company.ecommerce.common.events.Topics;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(classes = OutboxRelayIT.TestApp.class)
@Testcontainers
class OutboxRelayIT {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {
    }

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.locations", () -> "classpath:db/outbox");
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.kafka.producer.acks", () -> "all");
        registry.add("spring.kafka.producer.properties.enable.idempotence", () -> "true");
        registry.add("app.outbox.relay.batch-size", () -> "50");
        // Only the test polls: a background poll could deliver the message before its row is marked published.
        registry.add("app.outbox.relay.poll-interval-ms", () -> "3600000");
    }

    @Autowired
    OutboxPublisher publisher;

    @Autowired
    OutboxRelay relay;

    @Autowired
    IdempotentConsumer idempotentConsumer;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    private OutboxMessage message(String orderId) {
        EventEnvelope<Map<String, Object>> envelope = EventEnvelope.create(
                "OrderCreated", 1, orderId, 1L, "corr-12345678", null, null, Map.of("total", 100));
        return new OutboxMessage(Topics.ORDER_EVENTS, "Order", orderId, orderId, envelope);
    }

    @Test
    void committedEventIsPublishedToKafkaWithHeaders() {
        OutboxMessage message = message("order-committed");
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> publisher.publish(message));

        List<ConsumerRecord<String, String>> received = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = newConsumer()) {
            consumer.subscribe(List.of(Topics.ORDER_EVENTS));
            long deadline = System.currentTimeMillis() + 30_000;
            while (received.isEmpty() && System.currentTimeMillis() < deadline) {
                relay.pollOnce();
                consumer.poll(Duration.ofMillis(300)).forEach(received::add);
            }
        }

        assertThat(received).hasSize(1);
        ConsumerRecord<String, String> record = received.get(0);
        assertThat(record.key()).isEqualTo("order-committed");
        assertThat(record.value()).contains(message.envelope().eventId().toString());
        assertThat(new String(record.headers().lastHeader(EventHeaders.EVENT_TYPE).value(), StandardCharsets.UTF_8))
                .isEqualTo("OrderCreated");
        assertThat(new String(record.headers().lastHeader(EventHeaders.CORRELATION_ID).value(), StandardCharsets.UTF_8))
                .isEqualTo("corr-12345678");

        Integer pending = jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = 'order-committed' AND published_at IS NULL",
                Integer.class);
        assertThat(pending).isZero();
    }

    @Test
    void rolledBackTransactionLeavesNoOutboxRow() {
        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            publisher.publish(message("order-rolled-back"));
            throw new IllegalStateException("business failure after publish");
        })).isInstanceOf(IllegalStateException.class);

        Integer rows = jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = 'order-rolled-back'", Integer.class);
        assertThat(rows).isZero();
    }

    @Test
    void publishOutsideTransactionIsRejected() {
        assertThatThrownBy(() -> publisher.publish(message("order-no-tx")))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void duplicateEventIsHandledOnlyOnce() {
        UUID eventId = UUID.randomUUID();
        AtomicInteger handled = new AtomicInteger();

        boolean first = idempotentConsumer.process("test-consumer", eventId, handled::incrementAndGet);
        boolean second = idempotentConsumer.process("test-consumer", eventId, handled::incrementAndGet);

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(handled.get()).isEqualTo(1);
    }

    @Test
    void failingHandlerRollsBackInboxSoRetryIsPossible() {
        UUID eventId = UUID.randomUUID();

        assertThatThrownBy(() -> idempotentConsumer.process("test-consumer-2", eventId, () -> {
            throw new IllegalStateException("handler failed");
        })).isInstanceOf(IllegalStateException.class);

        AtomicInteger handled = new AtomicInteger();
        boolean retried = idempotentConsumer.process("test-consumer-2", eventId, handled::incrementAndGet);

        assertThat(retried).isTrue();
        assertThat(handled.get()).isEqualTo(1);
    }

    private static KafkaConsumer<String, String> newConsumer() {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "outbox-it-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        return new KafkaConsumer<>(props);
    }
}
