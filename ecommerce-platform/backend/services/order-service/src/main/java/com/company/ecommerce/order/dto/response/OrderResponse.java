package com.company.ecommerce.order.dto.response;

import com.company.ecommerce.order.entity.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        UUID userId,
        OrderStatus status,
        BigDecimal subtotal,
        BigDecimal shippingFee,
        BigDecimal total,
        String currency,
        List<OrderItemResponse> items,
        ShippingAddressResponse shippingAddress,
        String note,
        Instant createdAt,
        Instant updatedAt) {
}
