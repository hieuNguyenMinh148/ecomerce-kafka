package com.company.ecommerce.order.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.OrderMessages;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.order.entity.Order;
import com.company.ecommerce.order.entity.OrderStatus;
import com.company.ecommerce.order.entity.OrderStatusHistory;
import com.company.ecommerce.order.event.OrderEventPublisher;
import com.company.ecommerce.order.repository.OrderRepository;
import com.company.ecommerce.order.repository.OrderStatusHistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Order state changes ordered by the saga. order-service stays the only writer of its own data: the orchestrator
 * sends commands, this service changes the state, records the history and announces the outcome.
 * Both operations are idempotent, so a redelivered command changes nothing and publishes nothing.
 */
@Service
public class OrderLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(OrderLifecycleService.class);
    private static final String SAGA_ACTOR = "saga";

    private final OrderRepository orders;
    private final OrderStatusHistoryRepository history;
    private final OrderEventPublisher events;

    public OrderLifecycleService(OrderRepository orders,
                                 OrderStatusHistoryRepository history,
                                 OrderEventPublisher events) {
        this.orders = orders;
        this.history = history;
        this.events = events;
    }

    @Transactional
    public void confirm(UUID orderId, EventEnvelope<?> command) {
        Order order = find(orderId);
        if (order.getStatus() == OrderStatus.CONFIRMED) {
            log.info("Order {} is already confirmed", orderId);
            return;
        }
        if (!order.getStatus().canTransitionTo(OrderStatus.CONFIRMED)) {
            log.warn("Order {} cannot be confirmed from status {}", orderId, order.getStatus());
            return;
        }
        transition(order, OrderStatus.CONFIRMED, "Payment, stock and shipment confirmed");
        events.publish(EventTypes.ORDER_CONFIRMED, orderId, order.getVersion(),
                new OrderMessages.OrderConfirmed(orderId, order.getUserId(), order.getTotal(), order.getCurrency()),
                command);
    }

    @Transactional
    public void cancel(UUID orderId, String reason, EventEnvelope<?> command) {
        Order order = find(orderId);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            log.info("Order {} is already cancelled", orderId);
            return;
        }
        if (!order.getStatus().canTransitionTo(OrderStatus.CANCELLED)) {
            log.warn("Order {} cannot be cancelled from status {}", orderId, order.getStatus());
            return;
        }
        transition(order, OrderStatus.CANCELLED, reason);
        events.publish(EventTypes.ORDER_CANCELLED, orderId, order.getVersion(),
                new OrderMessages.OrderCancelled(orderId, order.getUserId(), reason), command);
    }

    private void transition(Order order, OrderStatus next, String reason) {
        OrderStatusHistory entry = new OrderStatusHistory();
        entry.setOrderId(order.getId());
        entry.setFromStatus(order.getStatus());
        entry.setToStatus(next);
        entry.setReason(reason != null && reason.length() > 255 ? reason.substring(0, 255) : reason);
        entry.setActor(SAGA_ACTOR);
        order.setStatus(next);
        history.save(entry);
    }

    private Order find(UUID orderId) {
        return orders.findById(orderId).orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    }
}
