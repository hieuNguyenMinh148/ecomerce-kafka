package com.company.ecommerce.payment.dto.response;

import com.company.ecommerce.payment.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Full view for staff (includes provider details). */
public record PaymentResponse(
        UUID id,
        UUID orderId,
        UUID userId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        String provider,
        String providerReference,
        String failureReason,
        int attempts,
        Instant createdAt,
        Instant updatedAt) {
}
