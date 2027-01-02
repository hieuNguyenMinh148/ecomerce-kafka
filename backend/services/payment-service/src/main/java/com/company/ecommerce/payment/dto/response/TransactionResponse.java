package com.company.ecommerce.payment.dto.response;

import com.company.ecommerce.payment.entity.TransactionStatus;
import com.company.ecommerce.payment.entity.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionResponse(
        TransactionType type,
        TransactionStatus status,
        BigDecimal amount,
        String providerReference,
        String errorMessage,
        Instant createdAt) {
}
