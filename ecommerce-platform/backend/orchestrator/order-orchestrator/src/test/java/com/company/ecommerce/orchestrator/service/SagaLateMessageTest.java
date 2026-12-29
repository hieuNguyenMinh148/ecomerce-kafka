package com.company.ecommerce.orchestrator.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.InventoryMessages;
import com.company.ecommerce.common.events.payload.OrderCreated;
import com.company.ecommerce.common.events.payload.OrderMessages;
import com.company.ecommerce.common.events.payload.PaymentMessages;
import com.company.ecommerce.common.events.payload.ShippingMessages;
import com.company.ecommerce.orchestrator.config.SagaProperties;
import com.company.ecommerce.orchestrator.entity.Saga;
import com.company.ecommerce.orchestrator.entity.SagaState;
import com.company.ecommerce.orchestrator.repository.SagaRepository;
import com.company.ecommerce.orchestrator.repository.SagaStepHistoryRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/** Drives the saga through events with an in-memory repository: no Spring, no database, no Kafka. */
@ExtendWith(MockitoExtension.class)
/** Payment timeout, a payment that succeeds too late, and replies delivered twice. No Docker needed. */
class SagaLateMessageTest {

    @Mock SagaRepository sagas;
    @Mock SagaStepHistoryRepository history;
    @Mock SagaCommandSender commands;

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final SagaProperties props = new SagaProperties();
    private final Map<UUID, Saga> store = new HashMap<>();
    private final List<String> sent = new ArrayList<>();
    private final List<Integer> attempts = new ArrayList<>();

    private final UUID orderId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private SagaService service;

    @BeforeEach
    void setUp() {
        service = new SagaService(sagas, history, commands, props, clock, metrics);
        lenient().when(sagas.existsByOrderId(any())).thenAnswer(
                i -> store.values().stream().anyMatch(s -> s.getOrderId().equals(i.<UUID>getArgument(0))));
        lenient().when(sagas.save(any(Saga.class))).thenAnswer(i -> {
            Saga saga = i.getArgument(0);
            if (saga.getId() == null) {
                saga.setId(UUID.randomUUID());
            }
            store.put(saga.getOrderId(), saga);
            return saga;
        });
        lenient().when(sagas.findForUpdateByOrderId(any()))
                .thenAnswer(i -> Optional.ofNullable(store.get(i.<UUID>getArgument(0))));
        lenient().doAnswer(i -> {
            sent.add(i.getArgument(2));
            attempts.add(i.getArgument(5));
            return null;
        }).when(commands).send(any(), anyString(), anyString(), any(), anyString(), anyInt());
    }

    // ------------------------------------------------------------------ helpers

    private void fire(String type, Object payload) {
        service.handle(type, EventEnvelope.create(type, 1, orderId.toString(), 1, "corr-12345678",
                null, null, payload));
    }

    private OrderCreated order() {
        return new OrderCreated(orderId, userId, "VND", new BigDecimal("500000"), BigDecimal.ZERO,
                List.of(new OrderCreated.Item(UUID.randomUUID(), "SKU-1", "Shirt", 2, new BigDecimal("250000"))),
                new OrderCreated.ShippingAddress("An", "0901234567", "1 Main St", null, null, "HCM"));
    }

    private Saga saga() {
        return store.get(orderId);
    }

    private void startSaga() {
        fire(EventTypes.ORDER_CREATED, order());
    }

    private void reserve() {
        fire(EventTypes.INVENTORY_RESERVED, new InventoryMessages.InventoryReserved(orderId));
    }

    private void pay() {
        fire(EventTypes.PAYMENT_SUCCEEDED,
                new PaymentMessages.PaymentSucceeded(orderId, UUID.randomUUID(), new BigDecimal("500000"), "VND"));
    }

    private void confirmInventory() {
        fire(EventTypes.INVENTORY_CONFIRMED, new InventoryMessages.InventoryConfirmed(orderId));
    }

    private void shipmentFails(String reason) {
        fire(EventTypes.SHIPMENT_FAILED, new ShippingMessages.ShipmentFailed(orderId, reason));
    }

    // ------------------------------------------------------------------ tests

    @Test
    void paymentThatSucceedsAfterItsTimeoutIsRefundedAndTheOrderStillCancels() {
        startSaga();
        reserve();
        when(sagas.lockOverdue()).thenReturn(List.of(saga()));
        service.processTimeouts();
        assertThat(saga().getState()).isEqualTo(SagaState.COMPENSATING_INVENTORY);

        pay();
        fire(EventTypes.PAYMENT_REFUNDED, new PaymentMessages.PaymentRefunded(orderId, UUID.randomUUID()));
        fire(EventTypes.INVENTORY_RELEASED, new InventoryMessages.InventoryReleased(orderId));
        fire(EventTypes.ORDER_CANCELLED, new OrderMessages.OrderCancelled(orderId, userId, "Payment timed out"));

        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLED);
        assertThat(sent).containsExactly(EventTypes.RESERVE_INVENTORY, EventTypes.REQUEST_PAYMENT,
                EventTypes.RELEASE_INVENTORY, EventTypes.REFUND_PAYMENT, EventTypes.CANCEL_ORDER);
    }

    @Test
    void failedRefundOfALatePaymentIsCountedWithoutStoppingTheCancellation() {
        startSaga();
        reserve();
        when(sagas.lockOverdue()).thenReturn(List.of(saga()));
        service.processTimeouts();
        pay();

        fire(EventTypes.PAYMENT_REFUND_FAILED, new PaymentMessages.PaymentRefundFailed(orderId, "rejected"));
        assertThat(saga().getState()).isEqualTo(SagaState.COMPENSATING_INVENTORY);

        fire(EventTypes.INVENTORY_RELEASED, new InventoryMessages.InventoryReleased(orderId));
        fire(EventTypes.ORDER_CANCELLED, new OrderMessages.OrderCancelled(orderId, userId, "Payment timed out"));
        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLED);
        assertThat(metrics.counter("saga.late_refund_failed").count()).isEqualTo(1);
    }

    @Test
    void repliesDeliveredTwiceDoNotSendCommandsTwice() {
        startSaga();
        reserve();
        reserve();
        pay();
        pay();

        assertThat(saga().getState()).isEqualTo(SagaState.INVENTORY_CONFIRMING);
        assertThat(sent).containsExactly(EventTypes.RESERVE_INVENTORY, EventTypes.REQUEST_PAYMENT,
                EventTypes.CONFIRM_INVENTORY);
    }
}
