package com.company.ecommerce.orchestrator.dto.response;

import com.company.ecommerce.orchestrator.entity.SagaState;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SagaResponse(
        UUID id,
        UUID orderId,
        UUID userId,
        SagaState state,
        BigDecimal amount,
        String currency,
        int retryCount,
        Instant deadlineAt,
        Instant nextRetryAt,
        String failureReason,
        Instant createdAt,
        Instant updatedAt,
        Instant completedAt) {
}
