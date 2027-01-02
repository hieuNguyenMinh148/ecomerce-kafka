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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderLifecycleServiceTest {

    @Mock OrderRepository orders;
    @Mock OrderStatusHistoryRepository history;
    @Mock OrderEventPublisher events;

    private OrderLifecycleService service;
    private final UUID orderId = UUID.randomUUID();
    private final EventEnvelope<Object> command = EventEnvelope.create(EventTypes.MARK_ORDER_CONFIRMED, 1,
            UUID.randomUUID().toString(), 0, "corr-12345678", null, UUID.randomUUID().toString(), new Object());

    @BeforeEach
    void setUp() {
        service = new OrderLifecycleService(orders, history, events);
    }

    private Order orderIn(OrderStatus status) {
        Order order = new Order();
        order.setId(orderId);
        order.setUserId(UUID.randomUUID());
        order.setStatus(status);
        order.setTotal(new BigDecimal("500000"));
        order.setCurrency("VND");
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        return order;
    }

    @Test
    void confirmMovesPendingToConfirmedRecordsHistoryAndAnnounces() {
        Order order = orderIn(OrderStatus.PENDING);

        service.confirm(orderId, command);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        ArgumentCaptor<OrderStatusHistory> entry = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(history).save(entry.capture());
        assertThat(entry.getValue().getFromStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(entry.getValue().getToStatus()).isEqualTo(OrderStatus.CONFIRMED);
        verify(events).publish(eq(EventTypes.ORDER_CONFIRMED), eq(orderId), anyLong(),
                any(OrderMessages.OrderConfirmed.class), eq(command));
    }

    @Test
    void confirmingTwiceChangesAndPublishesNothingTheSecondTime() {
        orderIn(OrderStatus.CONFIRMED);

        service.confirm(orderId, command);

        verify(history, never()).save(any());
        verify(events, never()).publish(any(), any(), anyLong(), any(), any());
    }

    @Test
    void cancelledOrderCannotBeConfirmed() {
        Order order = orderIn(OrderStatus.CANCELLED);

        service.confirm(orderId, command);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        verify(events, never()).publish(any(), any(), anyLong(), any(), any());
    }

    @Test
    void cancelMovesPendingToCancelledWithTheReason() {
        Order order = orderIn(OrderStatus.PENDING);

        service.cancel(orderId, "Out of stock", command);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        ArgumentCaptor<OrderStatusHistory> entry = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(history).save(entry.capture());
        assertThat(entry.getValue().getReason()).isEqualTo("Out of stock");
        verify(events).publish(eq(EventTypes.ORDER_CANCELLED), eq(orderId), anyLong(),
                any(OrderMessages.OrderCancelled.class), eq(command));
    }

    @Test
    void shippedOrderCannotBeCancelledBySaga() {
        Order order = orderIn(OrderStatus.SHIPPED);

        service.cancel(orderId, "late cancel", command);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        verify(events, never()).publish(any(), any(), anyLong(), any(), any());
    }

    @Test
    void unknownOrderFailsSoTheCommandIsRetried() {
        when(orders.findById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.confirm(orderId, command)).isInstanceOf(ResourceNotFoundException.class);
    }
}
