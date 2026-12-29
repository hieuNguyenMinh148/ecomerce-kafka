package com.company.ecommerce.orchestrator.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventJson;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.InventoryMessages;
import com.company.ecommerce.common.events.payload.OrderCreated;
import com.company.ecommerce.common.events.payload.OrderMessages;
import com.company.ecommerce.common.events.payload.PaymentMessages;
import com.company.ecommerce.common.events.payload.ShippingMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.orchestrator.config.SagaProperties;
import com.company.ecommerce.orchestrator.entity.Saga;
import com.company.ecommerce.orchestrator.entity.SagaState;
import com.company.ecommerce.orchestrator.entity.SagaStepHistory;
import com.company.ecommerce.orchestrator.repository.SagaRepository;
import com.company.ecommerce.orchestrator.repository.SagaStepHistoryRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static com.company.ecommerce.orchestrator.entity.SagaState.CANCELLED;
import static com.company.ecommerce.orchestrator.entity.SagaState.CANCEL_REFUND;
import static com.company.ecommerce.orchestrator.entity.SagaState.CANCEL_RESTOCK;
import static com.company.ecommerce.orchestrator.entity.SagaState.CANCEL_SHIPMENT;
import static com.company.ecommerce.orchestrator.entity.SagaState.CANCELLING;
import static com.company.ecommerce.orchestrator.entity.SagaState.COMPENSATING_INVENTORY;
import static com.company.ecommerce.orchestrator.entity.SagaState.COMPENSATING_PAYMENT;
import static com.company.ecommerce.orchestrator.entity.SagaState.COMPLETED;
import static com.company.ecommerce.orchestrator.entity.SagaState.INVENTORY_CONFIRMING;
import static com.company.ecommerce.orchestrator.entity.SagaState.INVENTORY_RESERVING;
import static com.company.ecommerce.orchestrator.entity.SagaState.NEEDS_REVIEW;
import static com.company.ecommerce.orchestrator.entity.SagaState.ORDER_CONFIRMING;
import static com.company.ecommerce.orchestrator.entity.SagaState.PAYMENT_PENDING;
import static com.company.ecommerce.orchestrator.entity.SagaState.SHIPMENT_CREATING;
import static com.company.ecommerce.orchestrator.entity.SagaState.SHIPMENT_RETRYING;

/**
 * The order saga (orchestration). It reacts to events, moves the persistent state machine, and sends the next
 * command through the outbox, all in one database transaction:
 *
 * <ul>
 *   <li>an event that does not fit the current state (duplicate, late, out of order) is ignored and recorded;</li>
 *   <li>nothing is kept in memory, so a restart resumes from the database (deadlines and retries are scanned);</li>
 *   <li>compensation order for failures: refund the payment, release the stock, cancel the order.</li>
 * </ul>
 */
@Service
public class SagaService {

    private static final Logger log = LoggerFactory.getLogger(SagaService.class);

    private static final String FORWARD = "FORWARD";
    private static final String COMPENSATE = "COMPENSATE";
    private static final String INFO = "INFO";

    private final SagaRepository sagas;
    private final SagaStepHistoryRepository history;
    private final SagaCommandSender commands;
    private final SagaProperties props;
    private final Clock clock;
    private final MeterRegistry metrics;

    public SagaService(SagaRepository sagas,
                       SagaStepHistoryRepository history,
                       SagaCommandSender commands,
                       SagaProperties props,
                       Clock clock,
                       MeterRegistry metrics) {
        this.sagas = sagas;
        this.history = history;
        this.commands = commands;
        this.props = props;
        this.clock = clock;
        this.metrics = metrics;
    }

    /** Entry point for every event the saga cares about. Unknown types are ignored. */
    @Transactional
    public void handle(String eventType, EventEnvelope<?> envelope) {
        switch (eventType) {
            case EventTypes.ORDER_CREATED -> onOrderCreated(envelope.payloadAs(OrderCreated.class));
            case EventTypes.INVENTORY_RESERVED ->
                    onInventoryReserved(envelope.payloadAs(InventoryMessages.InventoryReserved.class));
            case EventTypes.INVENTORY_RESERVATION_FAILED ->
                    onReservationFailed(envelope.payloadAs(InventoryMessages.InventoryReservationFailed.class));
            case EventTypes.PAYMENT_SUCCEEDED ->
                    onPaymentSucceeded(envelope.payloadAs(PaymentMessages.PaymentSucceeded.class));
            case EventTypes.PAYMENT_FAILED -> onPaymentFailed(envelope.payloadAs(PaymentMessages.PaymentFailed.class));
            case EventTypes.INVENTORY_CONFIRMED ->
                    onInventoryConfirmed(envelope.payloadAs(InventoryMessages.InventoryConfirmed.class));
            case EventTypes.INVENTORY_CONFIRMATION_FAILED ->
                    onConfirmationFailed(envelope.payloadAs(InventoryMessages.InventoryConfirmationFailed.class));
            case EventTypes.PAYMENT_REFUNDED ->
                    onPaymentRefunded(envelope.payloadAs(PaymentMessages.PaymentRefunded.class));
            case EventTypes.PAYMENT_REFUND_FAILED ->
                    onRefundFailed(envelope.payloadAs(PaymentMessages.PaymentRefundFailed.class));
            case EventTypes.INVENTORY_RELEASED ->
                    onInventoryReleased(envelope.payloadAs(InventoryMessages.InventoryReleased.class));
            case EventTypes.SHIPMENT_CREATED ->
                    onShipmentCreated(envelope.payloadAs(ShippingMessages.ShipmentCreated.class));
            case EventTypes.SHIPMENT_FAILED ->
                    onShipmentFailed(envelope.payloadAs(ShippingMessages.ShipmentFailed.class));
            case EventTypes.ORDER_CONFIRMED ->
                    onOrderConfirmed(envelope.payloadAs(OrderMessages.OrderConfirmed.class));
            case EventTypes.ORDER_CANCELLED ->
                    onOrderCancelled(envelope.payloadAs(OrderMessages.OrderCancelled.class));
            case EventTypes.ORDER_CANCELLATION_REQUESTED ->
                    onCancellationRequested(envelope.payloadAs(OrderMessages.OrderCancellationRequested.class));
            case EventTypes.SHIPMENT_CANCELLED ->
                    onShipmentCancelled(envelope.payloadAs(ShippingMessages.ShipmentCancelled.class));
            case EventTypes.SHIPMENT_CANCELLATION_FAILED ->
                    onShipmentCancellationFailed(envelope.payloadAs(ShippingMessages.ShipmentCancellationFailed.class));
            case EventTypes.INVENTORY_RESTOCKED ->
                    onInventoryRestocked(envelope.payloadAs(InventoryMessages.InventoryRestocked.class));
            default -> log.debug("Saga ignores event type {}", eventType);
        }
    }

    // ------------------------------------------------------------------ forward path

    private void onOrderCreated(OrderCreated order) {
        if (sagas.existsByOrderId(order.orderId())) {
            log.info("Saga for order {} already exists, ignoring duplicate OrderCreated", order.orderId());
            return;
        }
        Saga saga = new Saga();
        saga.setOrderId(order.orderId());
        saga.setUserId(order.userId());
        saga.setAmount(order.total());
        saga.setCurrency(order.currency());
        saga.setContext(EventJson.toJson(order));
        saga.setState(INVENTORY_RESERVING);
        saga.setDeadlineAt(now().plus(props.getInventoryTimeout()));
        sagas.save(saga);

        List<InventoryMessages.Item> items = order.items().stream()
                .map(i -> new InventoryMessages.Item(i.productId(), i.quantity())).toList();
        send(saga, Topics.INVENTORY_COMMANDS, EventTypes.RESERVE_INVENTORY,
                new InventoryMessages.ReserveInventory(order.orderId(), items), "RESERVE_INVENTORY", FORWARD, 1);
    }

    private void onInventoryReserved(InventoryMessages.InventoryReserved event) {
        Saga saga = expect(event.orderId(), EventTypes.INVENTORY_RESERVED, INVENTORY_RESERVING);
        if (saga == null) {
            return;
        }
        move(saga, PAYMENT_PENDING, props.getPaymentTimeout());
        send(saga, Topics.PAYMENT_COMMANDS, EventTypes.REQUEST_PAYMENT,
                new PaymentMessages.RequestPayment(saga.getOrderId(), saga.getUserId(), saga.getAmount(),
                        saga.getCurrency()), "REQUEST_PAYMENT", FORWARD, 1);
    }

    private void onPaymentSucceeded(PaymentMessages.PaymentSucceeded event) {
        Saga saga = sagas.findForUpdateByOrderId(event.orderId()).orElse(null);
        if (saga == null) {
            log.warn("PaymentSucceeded for unknown saga, order {}", event.orderId());
            return;
        }
        if (saga.getState() == PAYMENT_PENDING) {
            record(saga, "REQUEST_PAYMENT", FORWARD, "DONE", null);
            move(saga, INVENTORY_CONFIRMING, props.getConfirmTimeout());
            send(saga, Topics.INVENTORY_COMMANDS, EventTypes.CONFIRM_INVENTORY,
                    new InventoryMessages.ConfirmInventory(saga.getOrderId()), "CONFIRM_INVENTORY", FORWARD, 1);
        } else if (saga.getState() == COMPENSATING_INVENTORY || saga.getState() == CANCELLING
                || saga.getState() == CANCELLED) {
            // The payment arrived after we gave up on it (timeout, cancellation): the customer must get the money back.
            log.warn("Late payment for order {} in state {}: refunding", event.orderId(), saga.getState());
            record(saga, "LATE_PAYMENT", INFO, "DONE", "Payment arrived in state " + saga.getState());
            send(saga, Topics.PAYMENT_COMMANDS, EventTypes.REFUND_PAYMENT,
                    new PaymentMessages.RefundPayment(saga.getOrderId(),
                            "Payment arrived after the order was cancelled"), "REFUND_LATE_PAYMENT", COMPENSATE, 1);
        } else {
            ignore(saga, EventTypes.PAYMENT_SUCCEEDED);
        }
    }

    private void onInventoryConfirmed(InventoryMessages.InventoryConfirmed event) {
        Saga saga = expect(event.orderId(), EventTypes.INVENTORY_CONFIRMED, INVENTORY_CONFIRMING);
        if (saga == null) {
            return;
        }
        record(saga, "CONFIRM_INVENTORY", FORWARD, "DONE", null);
        startShipmentAttempt(saga);
    }

    private void onShipmentCreated(ShippingMessages.ShipmentCreated event) {
        Saga saga = expect(event.orderId(), EventTypes.SHIPMENT_CREATED, SHIPMENT_CREATING);
        if (saga == null) {
            return;
        }
        record(saga, "CREATE_SHIPMENT", FORWARD, "DONE", event.trackingNumber());
        move(saga, ORDER_CONFIRMING, props.getOrderTimeout());
        send(saga, Topics.ORDER_COMMANDS, EventTypes.MARK_ORDER_CONFIRMED,
                new OrderMessages.MarkOrderConfirmed(saga.getOrderId()), "MARK_ORDER_CONFIRMED", FORWARD, 1);
    }

    private void onOrderConfirmed(OrderMessages.OrderConfirmed event) {
        Saga saga = expect(event.orderId(), EventTypes.ORDER_CONFIRMED, ORDER_CONFIRMING);
        if (saga == null) {
            return;
        }
        record(saga, "MARK_ORDER_CONFIRMED", FORWARD, "DONE", null);
        move(saga, COMPLETED, null);
    }

    // ------------------------------------------------------------------ failure and compensation path

    private void onReservationFailed(InventoryMessages.InventoryReservationFailed event) {
        Saga saga = expect(event.orderId(), EventTypes.INVENTORY_RESERVATION_FAILED, INVENTORY_RESERVING);
        if (saga == null) {
            return;
        }
        record(saga, "RESERVE_INVENTORY", FORWARD, "FAILED", event.reason());
        cancel(saga, "Out of stock: " + event.reason());
    }

    private void onPaymentFailed(PaymentMessages.PaymentFailed event) {
        Saga saga = expect(event.orderId(), EventTypes.PAYMENT_FAILED, PAYMENT_PENDING);
        if (saga == null) {
            return;
        }
        record(saga, "REQUEST_PAYMENT", FORWARD, "FAILED", event.reason());
        releaseInventory(saga, "Payment failed: " + event.reason());
    }

    private void onConfirmationFailed(InventoryMessages.InventoryConfirmationFailed event) {
        Saga saga = expect(event.orderId(), EventTypes.INVENTORY_CONFIRMATION_FAILED, INVENTORY_CONFIRMING);
        if (saga == null) {
            return;
        }
        record(saga, "CONFIRM_INVENTORY", FORWARD, "FAILED", event.reason());
        refund(saga, "Inventory confirmation failed: " + event.reason());
    }

    private void onPaymentRefunded(PaymentMessages.PaymentRefunded event) {
        Saga saga = expect(event.orderId(), EventTypes.PAYMENT_REFUNDED, COMPENSATING_PAYMENT, CANCEL_REFUND);
        if (saga == null) {
            return;
        }
        if (saga.getState() == CANCEL_REFUND) {
            record(saga, "CANCEL_REFUND", COMPENSATE, "DONE", null);
            restockInventory(saga);
            return;
        }
        record(saga, "REFUND_PAYMENT", COMPENSATE, "DONE", null);
        releaseInventory(saga, saga.getFailureReason());
    }

    private void onRefundFailed(PaymentMessages.PaymentRefundFailed event) {
        Saga saga = expect(event.orderId(), EventTypes.PAYMENT_REFUND_FAILED, COMPENSATING_PAYMENT, CANCEL_REFUND,
                COMPENSATING_INVENTORY, CANCELLING, CANCELLED, NEEDS_REVIEW);
        if (saga == null) {
            return;
        }
        if (saga.getState() != COMPENSATING_PAYMENT && saga.getState() != CANCEL_REFUND) {
            lateRefundFailed(saga, event.reason());
            return;
        }
        record(saga, saga.getState() == CANCEL_REFUND ? "CANCEL_REFUND" : "REFUND_PAYMENT", COMPENSATE, "FAILED",
                event.reason());
        needsReview(saga, "Refund failed, reconcile manually: " + event.reason(), "REFUND_FAILED");
    }

    /**
     * The refund of a payment that arrived too late was rejected: the customer is charged for a cancelled order.
     * The state is left alone so that releasing the stock and cancelling the order still finish.
     */
    private void lateRefundFailed(Saga saga, String reason) {
        log.error("Saga {} (order {}): refund of a late payment failed in state {}, reconcile manually: {}",
                saga.getId(), saga.getOrderId(), saga.getState(), reason);
        record(saga, "REFUND_LATE_PAYMENT", COMPENSATE, "FAILED", reason);
        metrics.counter("saga.late_refund_failed").increment();
    }

    private void onInventoryReleased(InventoryMessages.InventoryReleased event) {
        Saga saga = expect(event.orderId(), EventTypes.INVENTORY_RELEASED, COMPENSATING_INVENTORY);
        if (saga == null) {
            return;
        }
        record(saga, "RELEASE_INVENTORY", COMPENSATE, "DONE", null);
        cancel(saga, saga.getFailureReason() != null ? saga.getFailureReason() : "Order cancelled");
    }

    private void onOrderCancelled(OrderMessages.OrderCancelled event) {
        Saga saga = expect(event.orderId(), EventTypes.ORDER_CANCELLED, CANCELLING);
        if (saga == null) {
            return;
        }
        record(saga, "CANCEL_ORDER", COMPENSATE, "DONE", null);
        move(saga, CANCELLED, null);
    }

    private void onShipmentFailed(ShippingMessages.ShipmentFailed event) {
        Saga saga = expect(event.orderId(), EventTypes.SHIPMENT_FAILED, SHIPMENT_CREATING);
        if (saga == null) {
            return;
        }
        shipmentFailed(saga, event.reason());
    }

    // ------------------------------------------------------------------ timers (called by SagaTimeoutJob)

    /** Handles every saga whose current step exceeded its deadline. */
    @Transactional
    public int processTimeouts() {
        List<Saga> overdue = sagas.lockOverdue();
        overdue.forEach(this::onTimeout);
        return overdue.size();
    }

    /** Starts the next shipment attempt for sagas whose backoff elapsed. */
    @Transactional
    public int processRetries() {
        List<Saga> due = sagas.lockRetryDue();
        due.forEach(this::startShipmentAttempt);
        return due.size();
    }

    void onTimeout(Saga saga) {
        log.warn("Saga {} (order {}) timed out in state {}", saga.getId(), saga.getOrderId(), saga.getState());
        record(saga, "TIMEOUT " + saga.getState(), INFO, "TIMEOUT", null);
        switch (saga.getState()) {
            case INVENTORY_RESERVING -> cancel(saga, "Inventory reservation timed out");
            case PAYMENT_PENDING -> releaseInventory(saga, "Payment timed out");
            case INVENTORY_CONFIRMING -> refund(saga, "Inventory confirmation timed out");
            case SHIPMENT_CREATING -> shipmentFailed(saga, "Shipment creation timed out");
            // Stock that could not be released explicitly is released by the inventory expiry job anyway.
            case COMPENSATING_INVENTORY -> cancel(saga,
                    saga.getFailureReason() != null ? saga.getFailureReason() : "Order cancelled");
            case COMPENSATING_PAYMENT, CANCELLING, ORDER_CONFIRMING ->
                    needsReview(saga, "Timed out in state " + saga.getState());
            case CANCEL_SHIPMENT, CANCEL_REFUND, CANCEL_RESTOCK ->
                    needsReview(saga, "Cancellation timed out in state " + saga.getState(), "CANCEL_FAILED");
            default -> saga.setDeadlineAt(null);
        }
    }

    // ------------------------------------------------------------------ cancelling a completed order

    /**
     * Order-service accepted a cancellation of a CONFIRMED order. Undo in reverse: stop the parcel, give the money
     * back, put the goods back on the shelf, then mark the order cancelled. Only a COMPLETED saga can be cancelled;
     * a request for a saga that is still running or already finished is recorded and ignored.
     */
    private void onCancellationRequested(OrderMessages.OrderCancellationRequested request) {
        Saga saga = expect(request.orderId(), EventTypes.ORDER_CANCELLATION_REQUESTED, COMPLETED);
        if (saga == null) {
            return;
        }
        String reason = "Cancelled by " + request.requestedBy()
                + (request.reason() == null || request.reason().isBlank() ? "" : ": " + request.reason());
        saga.setFailureReason(truncate(reason));
        record(saga, "CANCELLATION_REQUESTED", INFO, "DONE", reason);
        cancelShipment(saga);
    }

    private void onShipmentCancelled(ShippingMessages.ShipmentCancelled event) {
        Saga saga = expect(event.orderId(), EventTypes.SHIPMENT_CANCELLED, CANCEL_SHIPMENT);
        if (saga == null) {
            return;
        }
        record(saga, "CANCEL_SHIPMENT", COMPENSATE, "DONE", null);
        cancelRefund(saga);
    }

    /** The parcel is already with the carrier: the cancellation is refused and the order stays as it was. */
    private void onShipmentCancellationFailed(ShippingMessages.ShipmentCancellationFailed event) {
        Saga saga = expect(event.orderId(), EventTypes.SHIPMENT_CANCELLATION_FAILED, CANCEL_SHIPMENT);
        if (saga == null) {
            return;
        }
        record(saga, "CANCEL_SHIPMENT", COMPENSATE, "FAILED", event.reason());
        record(saga, "CANCELLATION_REJECTED", INFO, "DONE", event.reason());
        saga.setState(COMPLETED);
        saga.setDeadlineAt(null);
        saga.setFailureReason(truncate("Cancellation rejected: " + event.reason()));
    }

    private void onInventoryRestocked(InventoryMessages.InventoryRestocked event) {
        Saga saga = expect(event.orderId(), EventTypes.INVENTORY_RESTOCKED, CANCEL_RESTOCK);
        if (saga == null) {
            return;
        }
        record(saga, "CANCEL_RESTOCK", COMPENSATE, "DONE", null);
        cancel(saga, saga.getFailureReason() != null ? saga.getFailureReason() : "Order cancelled");
    }

    private void cancelShipment(Saga saga) {
        move(saga, CANCEL_SHIPMENT, props.getCompensationTimeout());
        send(saga, Topics.SHIPPING_COMMANDS, EventTypes.CANCEL_SHIPMENT,
                new ShippingMessages.CancelShipment(saga.getOrderId(), saga.getFailureReason()),
                "CANCEL_SHIPMENT", COMPENSATE, 1);
    }

    private void cancelRefund(Saga saga) {
        move(saga, CANCEL_REFUND, props.getCompensationTimeout());
        send(saga, Topics.PAYMENT_COMMANDS, EventTypes.REFUND_PAYMENT,
                new PaymentMessages.RefundPayment(saga.getOrderId(), saga.getFailureReason()),
                "CANCEL_REFUND", COMPENSATE, 1);
    }

    private void restockInventory(Saga saga) {
        move(saga, CANCEL_RESTOCK, props.getCompensationTimeout());
        send(saga, Topics.INVENTORY_COMMANDS, EventTypes.RESTOCK_INVENTORY,
                new InventoryMessages.RestockInventory(saga.getOrderId(), saga.getFailureReason()),
                "CANCEL_RESTOCK", COMPENSATE, 1);
    }

    // ------------------------------------------------------------------ staff decisions on NEEDS_REVIEW

    /** Staff fixed the carrier problem: start the shipment step again with a fresh set of attempts. */
    @Transactional
    public void retryShipment(UUID orderId) {
        Saga saga = loadForReview(orderId, "SHIPMENT_FAILED");
        saga.setResumeCount(saga.getResumeCount() + 1);
        saga.setRetryCount(0);
        saga.setReviewCode(null);
        saga.setFailureReason(null);
        record(saga, "MANUAL_RETRY_SHIPMENT", INFO, "DONE", null);
        startShipmentAttempt(saga);
    }

    /**
     * Staff gave up on shipping: the customer paid and nothing was shipped, so refund, restock and cancel
     * (no parcel exists to cancel).
     */
    @Transactional
    public void cancelAfterReview(UUID orderId) {
        Saga saga = loadForReview(orderId, "SHIPMENT_FAILED");
        saga.setReviewCode(null);
        saga.setFailureReason("Cancelled by staff after the shipment could not be created");
        record(saga, "MANUAL_CANCEL", INFO, "DONE", null);
        cancelRefund(saga);
    }

    private Saga loadForReview(UUID orderId, String expectedCode) {
        Saga saga = sagas.findForUpdateByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Saga for order", orderId));
        if (saga.getState() != NEEDS_REVIEW || !expectedCode.equals(saga.getReviewCode())) {
            throw new BusinessException(ErrorCode.CONFLICT, "This action needs a saga waiting for review with code "
                    + expectedCode + " (state " + saga.getState() + ", code " + saga.getReviewCode() + ")");
        }
        return saga;
    }

    // ------------------------------------------------------------------ building blocks

    private void startShipmentAttempt(Saga saga) {
        OrderCreated order = context(saga);
        int attempt = saga.getResumeCount() * 100 + saga.getRetryCount() + 1;
        move(saga, SHIPMENT_CREATING, props.getShipmentTimeout());
        send(saga, Topics.SHIPPING_COMMANDS, EventTypes.CREATE_SHIPMENT,
                new ShippingMessages.CreateShipment(saga.getOrderId(), saga.getUserId(),
                        order.shippingAddress(), order.items()), "CREATE_SHIPMENT", FORWARD, attempt);
    }

    /** Retry with exponential backoff; after the configured number of retries a human decides. */
    private void shipmentFailed(Saga saga, String reason) {
        record(saga, "CREATE_SHIPMENT", FORWARD, "FAILED", reason);
        if (saga.getRetryCount() >= props.getMaxShipmentRetries()) {
            needsReview(saga, "Shipment failed after " + (saga.getRetryCount() + 1) + " attempts: " + reason,
                    "SHIPMENT_FAILED");
            return;
        }
        saga.setRetryCount(saga.getRetryCount() + 1);
        saga.setFailureReason(truncate(reason));
        move(saga, SHIPMENT_RETRYING, null);
        saga.setNextRetryAt(now().plus(backoff(saga.getRetryCount())));
    }

    private Duration backoff(int retryNumber) {
        long factor = 1L << Math.min(Math.max(retryNumber - 1, 0), 20);
        Duration delay = props.getShipmentRetryBaseDelay().multipliedBy(factor);
        return delay.compareTo(props.getShipmentRetryMaxDelay()) > 0 ? props.getShipmentRetryMaxDelay() : delay;
    }

    private void releaseInventory(Saga saga, String reason) {
        saga.setFailureReason(truncate(reason));
        move(saga, COMPENSATING_INVENTORY, props.getCompensationTimeout());
        send(saga, Topics.INVENTORY_COMMANDS, EventTypes.RELEASE_INVENTORY,
                new InventoryMessages.ReleaseInventory(saga.getOrderId(), reason), "RELEASE_INVENTORY", COMPENSATE, 1);
    }

    private void refund(Saga saga, String reason) {
        saga.setFailureReason(truncate(reason));
        move(saga, COMPENSATING_PAYMENT, props.getCompensationTimeout());
        send(saga, Topics.PAYMENT_COMMANDS, EventTypes.REFUND_PAYMENT,
                new PaymentMessages.RefundPayment(saga.getOrderId(), reason), "REFUND_PAYMENT", COMPENSATE, 1);
    }

    private void cancel(Saga saga, String reason) {
        saga.setFailureReason(truncate(reason));
        move(saga, CANCELLING, props.getCompensationTimeout());
        send(saga, Topics.ORDER_COMMANDS, EventTypes.CANCEL_ORDER,
                new OrderMessages.CancelOrder(saga.getOrderId(), reason), "CANCEL_ORDER", COMPENSATE, 1);
    }

    private void needsReview(Saga saga, String reason) {
        needsReview(saga, reason, "OTHER");
    }

    private void needsReview(Saga saga, String reason, String reviewCode) {
        log.error("Saga {} (order {}) needs manual review [{}]: {}", saga.getId(), saga.getOrderId(), reviewCode,
                reason);
        saga.setFailureReason(truncate(reason));
        saga.setReviewCode(reviewCode);
        record(saga, "NEEDS_REVIEW", INFO, "FAILED", reason);
        move(saga, NEEDS_REVIEW, null);
    }

    private void move(Saga saga, SagaState next, Duration deadline) {
        saga.setState(next);
        saga.setDeadlineAt(deadline == null ? null : now().plus(deadline));
        saga.setNextRetryAt(null);
        if (next.isFinal()) {
            saga.setDeadlineAt(null);
            if (next != NEEDS_REVIEW) {
                saga.setCompletedAt(now());
            }
            metrics.counter("saga.finished", "state", next.name()).increment();
        }
    }

    private Saga expect(UUID orderId, String eventType, SagaState... expected) {
        Saga saga = sagas.findForUpdateByOrderId(orderId).orElse(null);
        if (saga == null) {
            log.warn("{} for unknown saga, order {}", eventType, orderId);
            return null;
        }
        if (!Arrays.asList(expected).contains(saga.getState())) {
            ignore(saga, eventType);
            return null;
        }
        return saga;
    }

    private void ignore(Saga saga, String eventType) {
        log.info("Ignoring {} for order {}: saga is in state {}", eventType, saga.getOrderId(), saga.getState());
        record(saga, eventType, INFO, "IGNORED", "Unexpected in state " + saga.getState());
    }

    private void send(Saga saga, String topic, String type, Object payload, String step, String direction,
                      int attempt) {
        commands.send(saga, topic, type, payload, step, attempt);
        record(saga, step, direction, "SENT", attempt > 1 ? "attempt " + attempt : null);
    }

    private void record(Saga saga, String step, String direction, String status, String detail) {
        SagaStepHistory entry = new SagaStepHistory();
        entry.setSagaId(saga.getId());
        entry.setStep(step.length() > 60 ? step.substring(0, 60) : step);
        entry.setDirection(direction);
        entry.setStatus(status);
        entry.setDetail(truncate(detail));
        history.save(entry);
    }

    private OrderCreated context(Saga saga) {
        try {
            return EventJson.mapper().readValue(saga.getContext(), OrderCreated.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupt saga context for order " + saga.getOrderId(), e);
        }
    }

    private Instant now() {
        return clock.instant();
    }

    private static String truncate(String value) {
        return value == null || value.length() <= 500 ? value : value.substring(0, 500);
    }
}
