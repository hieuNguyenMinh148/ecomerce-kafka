package com.company.ecommerce.common.events.payload;

import java.math.BigDecimal;
import java.util.UUID;

/** Commands to order-service (order.commands) and its outcome events (order.events). */
public final class OrderMessages {

    private OrderMessages() {
    }

    // commands
    public record MarkOrderConfirmed(UUID orderId) {
    }

    public record CancelOrder(UUID orderId, String reason) {
    }

    // events
    public record OrderConfirmed(UUID orderId, UUID userId, BigDecimal total, String currency) {
    }

    public record OrderCancelled(UUID orderId, UUID userId, String reason) {
    }

    public record OrderDelivered(UUID orderId, UUID userId) {
    }
}
