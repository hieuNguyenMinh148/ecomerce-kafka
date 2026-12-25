package com.company.ecommerce.orchestrator.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.InventoryMessages;
import com.company.ecommerce.common.events.payload.OrderCreated;
import com.company.ecommerce.common.events.payload.OrderMessages;
import com.company.ecommerce.common.events.payload.PaymentMessages;
import com.company.ecommerce.common.events.payload.ShippingMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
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
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

/** Cancelling a completed order, and the staff decisions on a saga that needs review. */
@ExtendWith(MockitoExtension.class)
class SagaCancellationTest {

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

    private void fire(String type, Object payload) {
        service.handle(type, EventEnvelope.create(type, 1, orderId.toString(), 1, "corr-12345678",
                null, null, payload));
    }

    private Saga saga() {
        return store.get(orderId);
    }

    /** A saga that has finished successfully, with the command log cleared. */
    private void completedSaga() {
        fire(EventTypes.ORDER_CREATED, new OrderCreated(orderId, userId, "VND", new BigDecimal("500000"),
                BigDecimal.ZERO,
                List.of(new OrderCreated.Item(UUID.randomUUID(), "SKU-1", "Shirt", 2, new BigDecimal("250000"))),
                new OrderCreated.ShippingAddress("An", "0901234567", "1 Main St", null, null, "HCM")));
        saga().setState(SagaState.COMPLETED);
        sent.clear();
        attempts.clear();
    }

    private void requestCancellation() {
        fire(EventTypes.ORDER_CANCELLATION_REQUESTED,
                new OrderMessages.OrderCancellationRequested(orderId, userId, "changed my mind", "customer"));
    }

    // ------------------------------------------------------------------ cancelling a completed order

    @Test
    void cancellationUndoesEveryStepInReverseOrder() {
        completedSaga();

        requestCancellation();
        assertThat(saga().getState()).isEqualTo(SagaState.CANCEL_SHIPMENT);
        assertThat(saga().getFailureReason()).contains("customer").contains("changed my mind");

        fire(EventTypes.SHIPMENT_CANCELLED, new ShippingMessages.ShipmentCancelled(orderId));
        assertThat(saga().getState()).isEqualTo(SagaState.CANCEL_REFUND);

        fire(EventTypes.PAYMENT_REFUNDED, new PaymentMessages.PaymentRefunded(orderId, UUID.randomUUID()));
        assertThat(saga().getState()).isEqualTo(SagaState.CANCEL_RESTOCK);

        fire(EventTypes.INVENTORY_RESTOCKED, new InventoryMessages.InventoryRestocked(orderId));
        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLING);

        fire(EventTypes.ORDER_CANCELLED, new OrderMessages.OrderCancelled(orderId, userId, "x"));
        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLED);
        assertThat(saga().getCompletedAt()).isEqualTo(NOW);

        assertThat(sent).containsExactly(EventTypes.CANCEL_SHIPMENT, EventTypes.REFUND_PAYMENT,
                EventTypes.RESTOCK_INVENTORY, EventTypes.CANCEL_ORDER);
    }

    @Test
    void parcelAlreadyWithTheCarrierRejectsTheCancellationWithoutRefunding() {
        completedSaga();
        requestCancellation();

        fire(EventTypes.SHIPMENT_CANCELLATION_FAILED,
                new ShippingMessages.ShipmentCancellationFailed(orderId, "already PICKED_UP"));

        assertThat(saga().getState()).isEqualTo(SagaState.COMPLETED);
        assertThat(saga().getFailureReason()).contains("rejected").contains("PICKED_UP");
        assertThat(saga().getDeadlineAt()).isNull();
        assertThat(sent).containsExactly(EventTypes.CANCEL_SHIPMENT);
    }

    @Test
    void failedRefundDuringCancellationStopsForReconciliation() {
        completedSaga();
        requestCancellation();
        fire(EventTypes.SHIPMENT_CANCELLED, new ShippingMessages.ShipmentCancelled(orderId));

        fire(EventTypes.PAYMENT_REFUND_FAILED, new PaymentMessages.PaymentRefundFailed(orderId, "provider down"));

        assertThat(saga().getState()).isEqualTo(SagaState.NEEDS_REVIEW);
        assertThat(saga().getReviewCode()).isEqualTo("REFUND_FAILED");
        assertThat(sent).doesNotContain(EventTypes.RESTOCK_INVENTORY, EventTypes.CANCEL_ORDER);
    }

    @Test
    void cancellationOfASagaThatIsStillRunningIsIgnored() {
        fire(EventTypes.ORDER_CREATED, new OrderCreated(orderId, userId, "VND", BigDecimal.TEN, BigDecimal.ZERO,
                List.of(), null));
        sent.clear();

        requestCancellation();

        assertThat(saga().getState()).isEqualTo(SagaState.INVENTORY_RESERVING);
        assertThat(sent).isEmpty();
    }

    @Test
    void secondRequestWhileCancellingIsIgnored() {
        completedSaga();
        requestCancellation();

        requestCancellation();

        assertThat(sent).containsExactly(EventTypes.CANCEL_SHIPMENT);
        assertThat(saga().getState()).isEqualTo(SagaState.CANCEL_SHIPMENT);
    }

    @Test
    void everyCancellationStepThatTimesOutNeedsAHuman() {
        completedSaga();
        for (SagaState state : List.of(SagaState.CANCEL_SHIPMENT, SagaState.CANCEL_REFUND,
                SagaState.CANCEL_RESTOCK)) {
            saga().setState(state);
            saga().setReviewCode(null);

            service.onTimeout(saga());

            assertThat(saga().getState()).isEqualTo(SagaState.NEEDS_REVIEW);
            assertThat(saga().getReviewCode()).isEqualTo("CANCEL_FAILED");
        }
    }

    // ------------------------------------------------------------------ staff decisions

    private void stoppedBecauseOfShipment() {
        completedSaga();
        saga().setState(SagaState.NEEDS_REVIEW);
        saga().setReviewCode("SHIPMENT_FAILED");
        saga().setRetryCount(5);
    }

    @Test
    void retryingTheShipmentStartsAFreshRoundWithNewCommandIds() {
        stoppedBecauseOfShipment();

        service.retryShipment(orderId);

        assertThat(saga().getState()).isEqualTo(SagaState.SHIPMENT_CREATING);
        assertThat(saga().getResumeCount()).isEqualTo(1);
        assertThat(saga().getRetryCount()).isZero();
        assertThat(saga().getReviewCode()).isNull();
        assertThat(sent).containsExactly(EventTypes.CREATE_SHIPMENT);
        assertThat(attempts).containsExactly(101);
    }

    @Test
    void retryIsRefusedWhenTheSagaStoppedForAnotherReason() {
        completedSaga();
        saga().setState(SagaState.NEEDS_REVIEW);
        saga().setReviewCode("REFUND_FAILED");

        assertThatThrownBy(() -> service.retryShipment(orderId)).isInstanceOf(BusinessException.class);
        assertThat(saga().getState()).isEqualTo(SagaState.NEEDS_REVIEW);
        assertThat(sent).isEmpty();
    }

    @Test
    void retryIsRefusedWhenTheSagaIsNotWaitingForReview() {
        completedSaga();

        assertThatThrownBy(() -> service.retryShipment(orderId)).isInstanceOf(BusinessException.class);
    }

    @Test
    void cancellingAfterAFailedShipmentRefundsRestocksAndCancelsWithoutTouchingAParcel() {
        stoppedBecauseOfShipment();

        service.cancelAfterReview(orderId);
        assertThat(saga().getState()).isEqualTo(SagaState.CANCEL_REFUND);

        fire(EventTypes.PAYMENT_REFUNDED, new PaymentMessages.PaymentRefunded(orderId, UUID.randomUUID()));
        fire(EventTypes.INVENTORY_RESTOCKED, new InventoryMessages.InventoryRestocked(orderId));
        fire(EventTypes.ORDER_CANCELLED, new OrderMessages.OrderCancelled(orderId, userId, "x"));

        assertThat(saga().getState()).isEqualTo(SagaState.CANCELLED);
        assertThat(sent).containsExactly(EventTypes.REFUND_PAYMENT, EventTypes.RESTOCK_INVENTORY,
                EventTypes.CANCEL_ORDER);
    }

    @Test
    void staffActionOnAnUnknownOrderIsNotFound() {
        assertThatThrownBy(() -> service.retryShipment(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.cancelAfterReview(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
