package com.company.ecommerce.order.service;

import com.company.ecommerce.common.events.EventEnvelope;
import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.payload.OrderMessages;
import com.company.ecommerce.common.exception.BusinessException;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderShippingLifecycleTest {

    @Mock OrderRepository orders;
    @Mock OrderStatusHistoryRepository history;
    @Mock OrderEventPublisher events;

    private OrderLifecycleService service;
    private final UUID orderId = UUID.randomUUID();
    private final EventEnvelope<Object> cause = EventEnvelope.create(EventTypes.SHIPMENT_DELIVERED, 1,
            UUID.randomUUID().toString(), 0, "corr-12345678", null, null, new Object());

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
    void pickupMakesAConfirmedOrderShipped() {
        Order order = orderIn(OrderStatus.CONFIRMED);

        service.markShipped(orderId);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        verify(history).save(any(OrderStatusHistory.class));
    }

    @Test
    void pickupBeforeTheSagaConfirmedTheOrderFailsSoItIsRetried() {
        Order order = orderIn(OrderStatus.PENDING);

        assertThatThrownBy(() -> service.markShipped(orderId)).isInstanceOf(BusinessException.class);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        verify(history, never()).save(any());
    }

    @Test
    void repeatedPickupChangesNothing() {
        orderIn(OrderStatus.SHIPPED);

        service.markShipped(orderId);

        verify(history, never()).save(any());
    }

    @Test
    void deliveryOfAShippedOrderMarksItDeliveredAndAnnouncesIt() {
        Order order = orderIn(OrderStatus.SHIPPED);

        service.markDelivered(orderId, cause);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
        verify(events).publish(eq(EventTypes.ORDER_DELIVERED), eq(orderId), anyLong(),
                any(OrderMessages.OrderDelivered.class), eq(cause));
    }

    @Test
    void deliveryOfAConfirmedOrderRecordsTheImpliedShippingStep() {
        Order order = orderIn(OrderStatus.CONFIRMED);

        service.markDelivered(orderId, cause);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
        ArgumentCaptor<OrderStatusHistory> entries = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(history, times(2)).save(entries.capture());
        List<OrderStatusHistory> saved = entries.getAllValues();
        assertThat(saved.get(0).getToStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(saved.get(1).getToStatus()).isEqualTo(OrderStatus.DELIVERED);
    }

    @Test
    void repeatedDeliveryPublishesNothing() {
        orderIn(OrderStatus.DELIVERED);

        service.markDelivered(orderId, cause);

        verify(events, never()).publish(any(), any(), anyLong(), any(), any());
    }

    @Test
    void deliveryOfAnUnconfirmedOrderFailsSoItIsRetried() {
        orderIn(OrderStatus.PENDING);

        assertThatThrownBy(() -> service.markDelivered(orderId, cause)).isInstanceOf(BusinessException.class);
    }
}
