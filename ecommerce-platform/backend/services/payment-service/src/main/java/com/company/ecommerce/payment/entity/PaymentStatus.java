package com.company.ecommerce.payment.entity;

/**
 * PENDING -> SUCCEEDED | FAILED;  SUCCEEDED -> REFUNDING -> REFUNDED | REFUND_FAILED.
 * PENDING means "asked the provider, no final answer yet"; REFUNDING means "refund requested, not confirmed".
 */
public enum PaymentStatus {
    PENDING,
    SUCCEEDED,
    FAILED,
    REFUNDING,
    REFUNDED,
    REFUND_FAILED
}
