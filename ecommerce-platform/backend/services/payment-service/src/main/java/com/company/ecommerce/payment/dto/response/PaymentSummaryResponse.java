package com.company.ecommerce.payment.dto.response;

import com.company.ecommerce.payment.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** What a customer may see about their own payment: no provider references, no internal counters. */
public record PaymentSummaryResponse(
        UUID orderId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        String failureReason,
        Instant createdAt) {
}
