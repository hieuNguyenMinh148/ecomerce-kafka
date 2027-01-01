package com.company.ecommerce.orchestrator;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.InventoryMessages;
import com.company.ecommerce.common.events.payload.OrderCreated;
import com.company.ecommerce.orchestrator.entity.SagaState;
import com.company.ecommerce.orchestrator.repository.SagaRepository;
import com.company.ecommerce.orchestrator.service.SagaService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A saga keeps nothing in memory: the application is really stopped and started again against the same PostgreSQL.
 * Kafka is not involved; events are handed to the service directly and commands are read from the outbox.
 */
@Testcontainers
class SagaRestartIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private final UUID orderId = UUID.randomUUID();

    private static ConfigurableApplicationContext start(long scanIntervalMs) {
        return new SpringApplicationBuilder(OrchestratorApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--spring.kafka.listener.auto-startup=false",
                "--app.outbox.relay.enabled=false",
                "--app.saga.scan-interval-ms=" + scanIntervalMs);
    }

    private <T> EventEnvelope<T> event(String type, T payload) {
        return EventEnvelope.create(type, 1, orderId.toString(), 0, "test", null, null, payload);
    }

    private EventEnvelope<OrderCreated> orderCreated() {
        return event(EventTypes.ORDER_CREATED, new OrderCreated(orderId, UUID.randomUUID(), "VND",
                new BigDecimal("500000"), BigDecimal.ZERO,
                List.of(new OrderCreated.Item(UUID.randomUUID(), "SKU-1", "Shirt", 2, new BigDecimal("250000"))),
                new OrderCreated.ShippingAddress("An", "0901234567", "1 Main St", null, null, "HCM")));
    }

    private static void deliver(ConfigurableApplicationContext app, EventEnvelope<?> event) {
        app.getBean(SagaService.class).handle(event.eventType(), event);
    }

    private SagaState state(ConfigurableApplicationContext app) {
        return app.getBean(SagaRepository.class).findByOrderId(orderId).orElseThrow().getState();
    }

    private int commands(ConfigurableApplicationContext app) {
        return app.getBean(JdbcTemplate.class).queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = ?", Integer.class, orderId.toString());
    }

    @Test
    void anUnfinishedSagaContinuesAfterARestart() {
        EventEnvelope<OrderCreated> created = orderCreated();
        try (var first = start(3_600_000)) {
            deliver(first, created);
        }
        try (var second = start(3_600_000)) {
            assertThat(state(second)).isEqualTo(SagaState.INVENTORY_RESERVING);

            deliver(second, created); // redelivered because the offset was not committed before the stop
            deliver(second, event(EventTypes.INVENTORY_RESERVED, new InventoryMessages.InventoryReserved(orderId)));

            assertThat(state(second)).isEqualTo(SagaState.PAYMENT_PENDING);
            assertThat(commands(second)).isEqualTo(2); // reserve and payment, neither lost nor doubled
        }
    }

    @Test
    void aDeadlineThatPassedWhileStoppedIsHandledOnStartup() throws InterruptedException {
        try (var first = start(3_600_000)) {
            deliver(first, orderCreated());
            deliver(first, event(EventTypes.INVENTORY_RESERVED, new InventoryMessages.InventoryReserved(orderId)));
            first.getBean(JdbcTemplate.class).update(
                    "UPDATE saga_instance SET deadline_at = now() - interval '1 second' WHERE order_id = ?", orderId);
        }
        try (var second = start(200)) {
            long giveUpAt = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (state(second) == SagaState.PAYMENT_PENDING && System.nanoTime() < giveUpAt) {
                Thread.sleep(100);
            }
            assertThat(state(second)).isEqualTo(SagaState.COMPENSATING_INVENTORY);
            assertThat(commands(second)).isEqualTo(3); // plus the release of the stock
        }
    }
}
