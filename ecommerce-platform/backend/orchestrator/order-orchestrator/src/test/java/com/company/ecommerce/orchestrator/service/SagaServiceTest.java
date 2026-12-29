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
class SagaServiceTest {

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
    private SagaService service;

    @BeforeEach
    void setUp() {
        service = new SagaService(sagas, history, commands, props, clock, new SimpleMeterRegistry());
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
    void orderCreatedStartsTheSagaAndReservesInventory() {
        startSaga();

        assertThat(saga().getState()).isEqualTo(SagaState.INVENTORY_RESERVING);
        assertThat(saga().getDeadlineAt()).isEqualTo(NOW.plus(props.getInventoryTimeout()));
        assertThat(sent).containsExactly(EventTypes.RESERVE_INVENTORY);
    }

    @Test
    void duplicateOrderCreatedDoesNotStartASecondSaga() {
        startSaga();
        startSaga();

        assertThat(store).hasSize(1);
        assertThat(sent).containsExactly(EventTypes.RESERVE_INVENTORY);
    }

    @Test
    void happyPathCompletesWithTheCommandsInOrder() {
        startSaga();
        reserve();
        assertThat(saga().getState()).isEqualTo(SagaState.PAYMENT_PENDING);
        pay();
        assertThat(saga().getState()).isEqualTo(SagaState.INVENTORY_CONFIRMING);
        confirmInventory();
        assertThat(saga().getState()).isEqualTo(SagaState.SHIPMENT_CREATING);
        fire(EventTypes.SHIPMENT_CREATED, new ShippingMessages.ShipmentCreated(orderId, UUID.randomUUID(), "TRK1"));
        assertThat(saga().getState()).isEqualTo(SagaState.ORDER_CONFIRMING);
        fire(EventTypes.ORDER_CONFIRMED, new OrderMessages.OrderConfirmed(orderId, userId,
                new BigDecimal("500000"), "VND"));

        assertThat(saga().getState()).isEqualTo(SagaState.COMPLETED);
        assertThat(saga().getDeadlineAt()).isNull();
        assertThat(saga().getCompletedAt()).isEqualTo(NOW);
        assertThat(sent).containsExactly(EventTypes.RESERVE_INVENTORY, EventTypes.REQUEST_PAYMENT,
                EventTypes.CONFIRM_INVENTORY, EventTypes.CREATE_SHIPMENT, EventTypes.MARK_ORDER_CONFIRMED);
    }

    @Test
    void outOfStockRejectsTheOrder() {
        startSaga();
        fire(EventTypes.INVENTORY_RESERVATION_FAILED,
                new InventoryMessages.InventoryReservationFailed(orderId, UUID.randomUUID(), "insufficient"));
        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLING);

        fire(EventTypes.ORDER_CANCELLED, new OrderMessages.OrderCancelled(orderId, userId, "Out of stock"));

        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLED);
        assertThat(sent).containsExactly(EventTypes.RESERVE_INVENTORY, EventTypes.CANCEL_ORDER);
    }

    @Test
    void paymentFailureReleasesInventoryThenCancels() {
        startSaga();
        reserve();
        fire(EventTypes.PAYMENT_FAILED, new PaymentMessages.PaymentFailed(orderId, "card declined"));
        assertThat(saga().getState()).isEqualTo(SagaState.COMPENSATING_INVENTORY);

        fire(EventTypes.INVENTORY_RELEASED, new InventoryMessages.InventoryReleased(orderId));
        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLING);
        assertThat(saga().getFailureReason()).contains("card declined");

        fire(EventTypes.ORDER_CANCELLED, new OrderMessages.OrderCancelled(orderId, userId, "x"));
        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLED);
        assertThat(sent).containsExactly(EventTypes.RESERVE_INVENTORY, EventTypes.REQUEST_PAYMENT,
                EventTypes.RELEASE_INVENTORY, EventTypes.CANCEL_ORDER);
    }

    @Test
    void inventoryConfirmationFailureRefundsThenReleasesThenCancels() {
        startSaga();
        reserve();
        pay();
        fire(EventTypes.INVENTORY_CONFIRMATION_FAILED,
                new InventoryMessages.InventoryConfirmationFailed(orderId, "reservation expired"));
        assertThat(saga().getState()).isEqualTo(SagaState.COMPENSATING_PAYMENT);

        fire(EventTypes.PAYMENT_REFUNDED, new PaymentMessages.PaymentRefunded(orderId, UUID.randomUUID()));
        assertThat(saga().getState()).isEqualTo(SagaState.COMPENSATING_INVENTORY);

        fire(EventTypes.INVENTORY_RELEASED, new InventoryMessages.InventoryReleased(orderId));
        fire(EventTypes.ORDER_CANCELLED, new OrderMessages.OrderCancelled(orderId, userId, "x"));

        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLED);
        assertThat(sent).containsExactly(EventTypes.RESERVE_INVENTORY, EventTypes.REQUEST_PAYMENT,
                EventTypes.CONFIRM_INVENTORY, EventTypes.REFUND_PAYMENT, EventTypes.RELEASE_INVENTORY,
                EventTypes.CANCEL_ORDER);
    }

    @Test
    void failedRefundStopsForManualReconciliation() {
        startSaga();
        reserve();
        pay();
        fire(EventTypes.INVENTORY_CONFIRMATION_FAILED,
                new InventoryMessages.InventoryConfirmationFailed(orderId, "gone"));

        fire(EventTypes.PAYMENT_REFUND_FAILED, new PaymentMessages.PaymentRefundFailed(orderId, "provider down"));

        assertThat(saga().getState()).isEqualTo(SagaState.NEEDS_REVIEW);
        assertThat(saga().getFailureReason()).contains("provider down");
        assertThat(saga().getDeadlineAt()).isNull();
        assertThat(saga().getCompletedAt()).isNull();
    }

    @Test
    void shipmentFailuresRetryWithGrowingBackoffThenNeedManualReview() {
        startSaga();
        reserve();
        pay();
        confirmInventory();

        long[] expectedDelaySeconds = {5, 10, 20, 40, 80};
        for (int retry = 1; retry <= 5; retry++) {
            shipmentFails("carrier unavailable");
            assertThat(saga().getState()).isEqualTo(SagaState.SHIPMENT_RETRYING);
            assertThat(saga().getRetryCount()).isEqualTo(retry);
            assertThat(saga().getNextRetryAt()).isEqualTo(NOW.plusSeconds(expectedDelaySeconds[retry - 1]));

            when(sagas.lockRetryDue()).thenReturn(List.of(saga()));
            assertThat(service.processRetries()).isEqualTo(1);
            assertThat(saga().getState()).isEqualTo(SagaState.SHIPMENT_CREATING);
            assertThat(attempts.get(attempts.size() - 1)).isEqualTo(retry + 1);
        }

        shipmentFails("carrier unavailable");

        assertThat(saga().getState()).isEqualTo(SagaState.NEEDS_REVIEW);
        assertThat(saga().getFailureReason()).contains("6 attempts");
        assertThat(sent.stream().filter(EventTypes.CREATE_SHIPMENT::equals).count()).isEqualTo(6);
    }

    @Test
    void eventsThatDoNotFitTheCurrentStateAreIgnored() {
        startSaga();
        reserve();
        reserve();
        assertThat(sent).containsExactly(EventTypes.RESERVE_INVENTORY, EventTypes.REQUEST_PAYMENT);

        confirmInventory();

        assertThat(saga().getState()).isEqualTo(SagaState.PAYMENT_PENDING);
        assertThat(sent).hasSize(2);
    }

    @Test
    void unknownOrderIsIgnoredWithoutFailing() {
        reserve();

        assertThat(store).isEmpty();
        assertThat(sent).isEmpty();
    }

    @Test
    void paymentThatArrivesAfterCancellationIsRefunded() {
        startSaga();
        reserve();
        service.onTimeout(saga());
        assertThat(saga().getState()).isEqualTo(SagaState.COMPENSATING_INVENTORY);
        fire(EventTypes.INVENTORY_RELEASED, new InventoryMessages.InventoryReleased(orderId));
        fire(EventTypes.ORDER_CANCELLED, new OrderMessages.OrderCancelled(orderId, userId, "timeout"));
        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLED);

        pay();

        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLED);
        assertThat(sent).endsWith(EventTypes.REFUND_PAYMENT);
    }

    @Test
    void timeoutPolicyDependsOnTheStep() {
        startSaga();
        saga().setState(SagaState.INVENTORY_RESERVING);
        service.onTimeout(saga());
        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLING);

        saga().setState(SagaState.PAYMENT_PENDING);
        service.onTimeout(saga());
        assertThat(saga().getState()).isEqualTo(SagaState.COMPENSATING_INVENTORY);

        saga().setState(SagaState.INVENTORY_CONFIRMING);
        service.onTimeout(saga());
        assertThat(saga().getState()).isEqualTo(SagaState.COMPENSATING_PAYMENT);

        saga().setState(SagaState.COMPENSATING_PAYMENT);
        service.onTimeout(saga());
        assertThat(saga().getState()).isEqualTo(SagaState.NEEDS_REVIEW);

        saga().setState(SagaState.SHIPMENT_CREATING);
        service.onTimeout(saga());
        assertThat(saga().getState()).isEqualTo(SagaState.SHIPMENT_RETRYING);
        assertThat(saga().getRetryCount()).isEqualTo(1);
    }

    @Test
    void backoffNeverExceedsTheConfiguredMaximum() {
        props.setMaxShipmentRetries(50);
        props.setShipmentRetryMaxDelay(Duration.ofMinutes(5));
        startSaga();
        reserve();
        pay();
        confirmInventory();
        saga().setRetryCount(30);

        shipmentFails("still down");

        assertThat(saga().getNextRetryAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
    }

    @Test
    void paymentThatArrivesWhileStockIsBeingReleasedAfterATimeoutIsRefunded() {
        startSaga();
        reserve();
        service.onTimeout(saga());

        pay();

        assertThat(sent).containsSubsequence(EventTypes.RELEASE_INVENTORY, EventTypes.REFUND_PAYMENT);
        assertThat(sent).doesNotContain(EventTypes.CONFIRM_INVENTORY);
        assertThat(saga().getState()).isEqualTo(com.company.ecommerce.orchestrator.entity.SagaState.COMPENSATING_INVENTORY);
    }

    @Test
    void redeliveredInventoryReservedRequestsPaymentOnlyOnce() {
        startSaga();
        reserve();
        reserve();

        assertThat(sent).filteredOn(EventTypes.REQUEST_PAYMENT::equals).hasSize(1);
        assertThat(saga().getState()).isEqualTo(com.company.ecommerce.orchestrator.entity.SagaState.PAYMENT_PENDING);
    }

    @Test
    void redeliveredPaymentSucceededConfirmsStockOnlyOnce() {
        startSaga();
        reserve();
        pay();
        pay();

        assertThat(sent).filteredOn(EventTypes.CONFIRM_INVENTORY::equals).hasSize(1);
        assertThat(sent).doesNotContain(EventTypes.REFUND_PAYMENT);
        assertThat(saga().getState()).isEqualTo(com.company.ecommerce.orchestrator.entity.SagaState.INVENTORY_CONFIRMING);
    }
}
