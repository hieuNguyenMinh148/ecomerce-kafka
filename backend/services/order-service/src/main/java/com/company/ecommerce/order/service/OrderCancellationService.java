package com.company.ecommerce.order.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.OrderMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ErrorCode;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import com.company.ecommerce.order.entity.Order;
import com.company.ecommerce.order.entity.OrderStatus;
import com.company.ecommerce.order.entity.OrderStatusHistory;
import com.company.ecommerce.order.repository.OrderRepository;
import com.company.ecommerce.order.repository.OrderStatusHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Accepts a cancellation of a CONFIRMED order. order-service does not change the status itself: the saga owns the
 * undo (stop the parcel, refund, restock) and finally sends CancelOrder, which turns the order CANCELLED.
 *
 * <p>Rules: a PENDING order is still being processed by the saga (try again in a moment); an order that was handed
 * to the carrier cannot be cancelled. Whether the parcel can really still be stopped is decided by shipping-service;
 * if it cannot, the saga refuses and the order stays as it is.</p>
 */
@Service
public class OrderCancellationService {

    private final OrderRepository orders;
    private final OrderStatusHistoryRepository history;
    private final OutboxPublisher outbox;

    public OrderCancellationService(OrderRepository orders,
                                    OrderStatusHistoryRepository history,
                                    OutboxPublisher outbox) {
        this.orders = orders;
        this.history = history;
        this.outbox = outbox;
    }

    /**
     * @param asStaff true for staff (any order), false for a customer (only their own; others look like 404)
     */
    @Transactional
    public void request(UUID orderId, UUID actorId, boolean asStaff, String reason) {
        Order order = orders.findById(orderId)
                .filter(found -> asStaff || found.getUserId().equals(actorId))
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));

        switch (order.getStatus()) {
            case CONFIRMED -> {
                // allowed
            }
            case PENDING -> throw new BusinessException(ErrorCode.CONFLICT,
                    "The order is still being processed; try again in a moment");
            case CANCELLED -> throw new BusinessException(ErrorCode.CONFLICT, "The order is already cancelled");
            default -> throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "An order cannot be cancelled once it has been handed to the carrier");
        }

        String requestedBy = asStaff ? "staff" : "customer";
        OrderStatusHistory entry = new OrderStatusHistory();
        entry.setOrderId(orderId);
        entry.setFromStatus(OrderStatus.CONFIRMED);
        entry.setToStatus(OrderStatus.CONFIRMED);
        entry.setReason(truncate("Cancellation requested by " + requestedBy
                + (reason == null || reason.isBlank() ? "" : ": " + reason)));
        entry.setActor(actorId.toString());
        history.save(entry);

        String id = orderId.toString();
        EventEnvelope<OrderMessages.OrderCancellationRequested> envelope = EventEnvelope.create(
                EventTypes.ORDER_CANCELLATION_REQUESTED, 1, id, order.getVersion(),
                OutboxPublisher.currentCorrelationId(), null, null,
                new OrderMessages.OrderCancellationRequested(orderId, order.getUserId(), reason, requestedBy));
        outbox.publish(new OutboxMessage(Topics.ORDER_EVENTS, "Order", id, id, envelope));
    }

    private static String truncate(String value) {
        return value.length() <= 255 ? value : value.substring(0, 255);
    }
}
