package com.company.ecommerce.order.service;

import com.company.ecommerce.common.events.EventTypes;
import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.OrderMessages;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import com.company.ecommerce.order.entity.Order;
import com.company.ecommerce.order.entity.OrderStatus;
import com.company.ecommerce.order.entity.OrderStatusHistory;
import com.company.ecommerce.order.repository.OrderRepository;
import com.company.ecommerce.order.repository.OrderStatusHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderCancellationServiceTest {

    @Mock OrderRepository orders;
    @Mock OrderStatusHistoryRepository history;
    @Mock OutboxPublisher outbox;

    private OrderCancellationService service;
    private final UUID orderId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new OrderCancellationService(orders, history, outbox);
    }

    private Order orderIn(OrderStatus status) {
        Order order = new Order();
        order.setId(orderId);
        order.setUserId(ownerId);
        order.setStatus(status);
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        return order;
    }

    @Test
    void ownerCancelsAConfirmedOrderByAskingTheSaga() {
        Order order = orderIn(OrderStatus.CONFIRMED);

        service.request(orderId, ownerId, false, "changed my mind");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        ArgumentCaptor<OrderStatusHistory> entry = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(history).save(entry.capture());
        assertThat(entry.getValue().getReason()).contains("customer").contains("changed my mind");

        ArgumentCaptor<OutboxMessage> message = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outbox).publish(message.capture());
        assertThat(message.getValue().topic()).isEqualTo(Topics.ORDER_EVENTS);
        assertThat(message.getValue().envelope().eventType()).isEqualTo(EventTypes.ORDER_CANCELLATION_REQUESTED);
        OrderMessages.OrderCancellationRequested payload =
                (OrderMessages.OrderCancellationRequested) message.getValue().envelope().payload();
        assertThat(payload.requestedBy()).isEqualTo("customer");
        assertThat(payload.reason()).isEqualTo("changed my mind");
    }

    @Test
    void staffCanCancelSomeoneElsesOrder() {
        orderIn(OrderStatus.CONFIRMED);

        service.request(orderId, UUID.randomUUID(), true, null);

        ArgumentCaptor<OutboxMessage> message = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outbox).publish(message.capture());
        assertThat(((OrderMessages.OrderCancellationRequested) message.getValue().envelope().payload())
                .requestedBy()).isEqualTo("staff");
    }

    @Test
    void anotherCustomersOrderLooksLikeNotFound() {
        orderIn(OrderStatus.CONFIRMED);

        assertThatThrownBy(() -> service.request(orderId, UUID.randomUUID(), false, null))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(outbox, never()).publish(any());
    }

    @Test
    void anOrderStillBeingProcessedAsksTheCustomerToTryAgain() {
        orderIn(OrderStatus.PENDING);

        assertThatThrownBy(() -> service.request(orderId, ownerId, false, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("try again");
        verify(outbox, never()).publish(any());
    }

    @Test
    void shippedAndDeliveredOrdersCannotBeCancelled() {
        orderIn(OrderStatus.SHIPPED);

        assertThatThrownBy(() -> service.request(orderId, ownerId, false, null))
                .isInstanceOf(BusinessException.class);
        verify(outbox, never()).publish(any());
    }

    @Test
    void anAlreadyCancelledOrderIsAConflict() {
        orderIn(OrderStatus.CANCELLED);

        assertThatThrownBy(() -> service.request(orderId, ownerId, false, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("already cancelled");
    }
}
