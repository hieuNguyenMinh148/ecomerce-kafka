package com.company.ecommerce.payment.provider;

import java.math.BigDecimal;
import java.util.UUID;

/** {@code idempotencyKey} is the payment id: the provider must treat a repeated key as the same charge. */
public record ChargeRequest(UUID paymentId, UUID orderId, BigDecimal amount, String currency, String idempotencyKey) {
}
