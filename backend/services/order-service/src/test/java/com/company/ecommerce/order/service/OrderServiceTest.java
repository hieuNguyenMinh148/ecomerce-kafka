package com.company.ecommerce.order.service;

import com.company.ecommerce.common.events.Topics;
import com.company.ecommerce.common.events.payload.OrderCreated;
import com.company.ecommerce.common.exception.BusinessException;
import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.common.outbox.OutboxMessage;
import com.company.ecommerce.common.outbox.OutboxPublisher;
import com.company.ecommerce.order.client.ProductClient;
import com.company.ecommerce.order.client.ProductInfo;
import com.company.ecommerce.order.dto.request.CreateOrderRequest;
import com.company.ecommerce.order.dto.request.OrderItemRequest;
import com.company.ecommerce.order.dto.request.ShippingAddressRequest;
import com.company.ecommerce.order.dto.response.OrderResponse;
import com.company.ecommerce.order.entity.Order;
import com.company.ecommerce.order.entity.OrderStatus;
import com.company.ecommerce.order.entity.OrderStatusHistory;
import com.company.ecommerce.order.entity.ShippingAddress;
import com.company.ecommerce.order.mapper.OrderMapper;
import com.company.ecommerce.order.repository.OrderRepository;
import com.company.ecommerce.order.repository.OrderStatusHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock OrderRepository orders;
    @Mock OrderStatusHistoryRepository history;
    @Mock ProductClient products;
    @Mock ShippingFeeCalculator shippingFees;
    @Mock OrderMapper mapper;
    @Mock OutboxPublisher outbox;

    private OrderService service;
    private final UUID userId = UUID.randomUUID();
    private final UUID shirt = UUID.randomUUID();
    private final UUID shoes = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        // A mock transaction manager is enough: TransactionTemplate just calls it around the callback.
        service = new OrderService(orders, history, products, shippingFees, mapper, outbox,
                mock(PlatformTransactionManager.class));
    }

    private CreateOrderRequest request(OrderItemRequest... items) {
        return new CreateOrderRequest(List.of(items),
                new ShippingAddressRequest("An", "0901234567", "1 Main St", null, null, "HCM"), null);
    }

    private ProductInfo product(UUID id, String name, String price) {
        return new ProductInfo(id, "SKU-" + name, name, new BigDecimal(price), "VND");
    }

    private OrderResponse emptyResponse(UUID id) {
        return new OrderResponse(id, userId, OrderStatus.PENDING, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, "VND", List.of(), null, null, null, null);
    }

    @Test
    void createSnapshotsPricesMergesDuplicateLinesAndWritesOutbox() {
        when(orders.findByUserIdAndIdempotencyKey(userId, "key-12345678")).thenReturn(Optional.empty());
        when(products.fetchActive(Set.of(shirt, shoes))).thenReturn(Map.of(
                shirt, product(shirt, "shirt", "100000"),
                shoes, product(shoes, "shoes", "500000")));
        when(mapper.toEntity(any(ShippingAddressRequest.class)))
                .thenReturn(new ShippingAddress("An", "0901234567", "1 Main St", null, null, "HCM"));
        when(shippingFees.calculate(any(), any(), any())).thenReturn(new BigDecimal("30000"));
        when(orders.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
        when(mapper.toResponse(any(Order.class))).thenReturn(emptyResponse(UUID.randomUUID()));

        service.create(userId, "key-12345678", request(
                new OrderItemRequest(shirt, 1),
                new OrderItemRequest(shoes, 1),
                new OrderItemRequest(shirt, 2)));

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orders).saveAndFlush(orderCaptor.capture());
        Order saved = orderCaptor.getValue();
        assertThat(saved.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(saved.getItems()).hasSize(2);
        assertThat(saved.getSubtotal()).isEqualByComparingTo("800000");
        assertThat(saved.getShippingFee()).isEqualByComparingTo("30000");
        assertThat(saved.getTotal()).isEqualByComparingTo("830000");

        verify(history).save(any(OrderStatusHistory.class));

        ArgumentCaptor<OutboxMessage> messageCaptor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outbox).publish(messageCaptor.capture());
        OutboxMessage message = messageCaptor.getValue();
        assertThat(message.topic()).isEqualTo(Topics.ORDER_EVENTS);
        assertThat(message.partitionKey()).isEqualTo(saved.getId().toString());
        OrderCreated payload = (OrderCreated) message.envelope().payload();
        assertThat(payload.items()).hasSize(2);
        assertThat(payload.total()).isEqualByComparingTo("830000");
    }

    @Test
    void createRejectsUnavailableProductWithoutSavingAnything() {
        when(orders.findByUserIdAndIdempotencyKey(userId, "key-12345678")).thenReturn(Optional.empty());
        when(products.fetchActive(Set.of(shirt))).thenReturn(Map.of());

        assertThatThrownBy(() -> service.create(userId, "key-12345678", request(new OrderItemRequest(shirt, 1))))
                .isInstanceOf(BusinessException.class);

        verify(orders, never()).saveAndFlush(any());
        verify(outbox, never()).publish(any());
    }

    @Test
    void retryWithSameKeyReturnsExistingOrderWithoutCallingCatalog() {
        Order existing = new Order();
        existing.setId(UUID.randomUUID());
        when(orders.findByUserIdAndIdempotencyKey(userId, "key-12345678")).thenReturn(Optional.of(existing));
        OrderResponse response = emptyResponse(existing.getId());
        when(mapper.toResponse(existing)).thenReturn(response);

        OrderResponse result = service.create(userId, "key-12345678", request(new OrderItemRequest(shirt, 1)));

        assertThat(result).isSameAs(response);
        verify(products, never()).fetchActive(any());
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    void racingDuplicateRequestReturnsTheWinnersOrder() {
        Order winner = new Order();
        winner.setId(UUID.randomUUID());
        when(orders.findByUserIdAndIdempotencyKey(userId, "key-12345678"))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(products.fetchActive(Set.of(shirt))).thenReturn(Map.of(shirt, product(shirt, "shirt", "100000")));
        when(mapper.toEntity(any(ShippingAddressRequest.class)))
                .thenReturn(new ShippingAddress("An", "0901234567", "1 Main St", null, null, "HCM"));
        when(shippingFees.calculate(any(), any(), any())).thenReturn(BigDecimal.ZERO);
        when(orders.saveAndFlush(any(Order.class))).thenThrow(new DataIntegrityViolationException("duplicate key"));
        OrderResponse response = emptyResponse(winner.getId());
        when(mapper.toResponse(winner)).thenReturn(response);

        OrderResponse result = service.create(userId, "key-12345678", request(new OrderItemRequest(shirt, 1)));

        assertThat(result).isSameAs(response);
        verify(outbox, never()).publish(any());
    }

    @Test
    void otherUsersOrderLooksLikeNotFound() {
        Order someoneElses = new Order();
        someoneElses.setId(UUID.randomUUID());
        someoneElses.setUserId(UUID.randomUUID());
        when(orders.findById(someoneElses.getId())).thenReturn(Optional.of(someoneElses));

        assertThatThrownBy(() -> service.getForUser(userId, someoneElses.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void statusTransitionsFollowTheLifecycle() {
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStatus.PENDING.canTransitionTo(OrderStatus.SHIPPED)).isFalse();
        assertThat(OrderStatus.SHIPPED.canTransitionTo(OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatus.DELIVERED.allowedNext()).isEmpty();
        assertThat(OrderStatus.CANCELLED.allowedNext()).isEmpty();
    }
}
