package com.company.ecommerce.orchestrator.entity;

/**
 * States of the order saga:
 * <pre>
 * INVENTORY_RESERVING -> PAYMENT_PENDING -> INVENTORY_CONFIRMING -> SHIPMENT_CREATING -> ORDER_CONFIRMING -> COMPLETED
 *                                                                        |  ^
 *                                                              SHIPMENT_RETRYING (backoff)  -> NEEDS_REVIEW
 * failures:  COMPENSATING_PAYMENT -> COMPENSATING_INVENTORY -> CANCELLING -> CANCELLED
 * </pre>
 */
public enum SagaState {
    INVENTORY_RESERVING,
    PAYMENT_PENDING,
    INVENTORY_CONFIRMING,
    SHIPMENT_CREATING,
    SHIPMENT_RETRYING,
    ORDER_CONFIRMING,
    COMPENSATING_PAYMENT,
    COMPENSATING_INVENTORY,
    CANCELLING,
    COMPLETED,
    CANCELLED,
    NEEDS_REVIEW;

    /** No automatic transition leaves these states (NEEDS_REVIEW waits for a human decision). */
    public boolean isFinal() {
        return this == COMPLETED || this == CANCELLED || this == NEEDS_REVIEW;
    }
}
