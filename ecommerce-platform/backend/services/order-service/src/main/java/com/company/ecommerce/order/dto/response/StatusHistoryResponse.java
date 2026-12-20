package com.company.ecommerce.order.dto.response;

import com.company.ecommerce.order.entity.OrderStatus;

import java.time.Instant;

public record StatusHistoryResponse(OrderStatus fromStatus, OrderStatus toStatus, String reason, Instant createdAt) {
}
