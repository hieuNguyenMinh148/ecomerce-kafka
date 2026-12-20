package com.company.ecommerce.common.events.payload;

import java.math.BigDecimal;
import java.util.UUID;

/** Commands to and events from payment-service (topics payment.commands / payment.events). */
public final class PaymentMessages {

    private PaymentMessages() {
    }

    // commands
    public record RequestPayment(UUID orderId, UUID userId, BigDecimal amount, String currency) {
    }

    public record RefundPayment(UUID orderId, String reason) {
    }

    // events
    public record PaymentSucceeded(UUID orderId, UUID paymentId, BigDecimal amount, String currency) {
    }

    public record PaymentFailed(UUID orderId, String reason) {
    }

    public record PaymentRefunded(UUID orderId, UUID paymentId) {
    }

    public record PaymentRefundFailed(UUID orderId, String reason) {
    }
}
